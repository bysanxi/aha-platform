package com.kitaha.platform.iam.auth.session;

import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import com.kitaha.framework.security.domain.UserInfoDetails;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessions.Result.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessionsTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Separate JVMs sharing only the test Redis. No application bootstrap or live credentials. */
final class SessionProcessFixture {
    private static final String WEB = ManagedDeviceAccess.ACCESS_TOKEN_PREFIX + "w".repeat(43);
    private static final String DESKTOP = ManagedDeviceAccess.ACCESS_TOKEN_PREFIX + "d".repeat(43);
    private static final String WEB_REF = "b".repeat(43);
    private static final String BROWSER = InstallationProof.digest(WEB);
    private static final Digests NEXT = new Digests(InstallationProof.digest(DESKTOP), digest(800));
    private static final Capacity TWO_SLOTS = new Capacity(true, 2);
    private final StringRedisTemplate redis;

    private SessionProcessFixture(StringRedisTemplate redis) {
        this.redis = redis;
    }

    private RedisDeviceSessionStore store(String scope) {
        return new RedisDeviceSessionStore(redis, Policy.defaults(), Clock.systemUTC(), scope);
    }

    static void verify(StringRedisTemplate redis, int port, String secret) throws Exception {
        var fixture = new SessionProcessFixture(redis);
        var race = fixture.store("race");
        assertEquals(PREPARED, race.update(100, s -> s.prepare(FIRST)));
        try (var a = new Peer(port, secret, "desktop"); var b = new Peer(port, secret, "web")) {
            a.await();
            b.await();
        }
        assertEquals(Set.of("COMMITTED", "LIMIT_REACHED"), Set.of(
                redis.opsForValue().get("result:desktop"), redis.opsForValue().get("result:web")));
        assertEquals(1, race.update(100, DeviceSessions::count).intValue());

        var state = fixture.store("handoff");
        assertEquals(COMMITTED, state.update(100, s -> s.publishWeb(OWNER, STOCK, WEB_REF, BROWSER,
                600, null, null, digest(11), digest(12), TWO_SLOTS)));
        assertEquals(PREPARED, state.update(100, s -> s.prepare(FIRST)));
        try (var issuer = new Peer(port, secret, "issue")) {
            issuer.await();
        }
        // The issuer is gone. Recover a lost reply without advancing the refresh sequence twice.
        assertEquals(RETRIED, state.update(100, s -> s.rotate(ONE, FIRST.ref(), id(41), INITIAL.refresh(), pair(8))));
        assertEquals(1L, state.update(100, DeviceSessions::snapshot).active().get(FIRST.ref()).sequence());
        fixture.checkAccess(true);
        try (var cold = new Peer(port, secret, "revoke")) {
            cold.await();
        }
        fixture.checkAccess(false);
        assertEquals(STALE_SESSION, state.update(100, s -> s.rotate(ONE, FIRST.ref(), id(42), NEXT.refresh(), pair(9))));
        assertEquals(1, state.update(100, DeviceSessions::count).intValue());
    }

    private void checkAccess(boolean desktop) {
        var identity = new UserInfoDetails();
        identity.setEnabled(true);
        identity.setTenantId(OWNER.tenantId());
        identity.setUserId(OWNER.userId());
        assertEquals(ManagedDeviceAccess.Terminal.WEB,
                ManagedDeviceAccess.terminal(WEB, identity, "handoff", redis, Clock.systemUTC()));
        assertEquals(desktop ? ManagedDeviceAccess.Terminal.DESKTOP : null,
                ManagedDeviceAccess.terminal(DESKTOP, identity, "handoff", redis, Clock.systemUTC()));
    }

    private void run(String role) throws InterruptedException {
        var state = store("handoff");
        switch (role) {
            case "web", "desktop" -> {
                redis.opsForValue().increment("ready");
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
                while (!"2".equals(redis.opsForValue().get("ready"))) {
                    if (System.nanoTime() > end) fail("Peer did not reach start barrier");
                    Thread.sleep(10);
                }
                var result = store("race").update(100, s -> role.equals("desktop")
                        ? s.commit(FIRST, INITIAL, ONE_SLOT)
                        : s.publishWeb(OWNER, STOCK, WEB_REF, BROWSER, 600, null, null, digest(21), digest(22), ONE_SLOT));
                redis.opsForValue().set("result:" + role, result.name());
            }
            case "issue" -> {
                assertEquals(COMMITTED, state.update(100, s -> s.commit(FIRST, INITIAL, TWO_SLOTS)));
                assertEquals(ROTATED, state.update(100, s -> s.rotate(ONE, FIRST.ref(), id(41), INITIAL.refresh(), NEXT)));
            }
            case "revoke" -> {
                checkAccess(true);
                assertEquals(2, state.update(100, s -> s.list(OWNER, BROWSER, STOCK)).size());
                assertEquals(REVOKED, state.update(100, s -> s.revokeOther(OWNER, WEB_REF, BROWSER, FIRST.ref())));
            }
            default -> throw new IllegalArgumentException("Unknown test role");
        }
    }

    public static void main(String[] args) throws Exception {
        var input = new DataInputStream(System.in);
        var config = new RedisStandaloneConfiguration("127.0.0.1", input.readInt());
        config.setPassword(input.readUTF());
        var connection = new LettuceConnectionFactory(config);
        try {
            connection.afterPropertiesSet();
            new SessionProcessFixture(new StringRedisTemplate(connection)).run(args[0]);
        } finally {
            connection.destroy();
        }
    }

    private static final class Peer implements AutoCloseable {
        private final Process process;
        private final String role;

        Peer(int port, String secret, String role) throws IOException {
            this.role = role;
            // Surefire puts its manifest classpath in java.class.path. Keep secrets out of process arguments.
            var java = Path.of(System.getProperty("java.home"), "bin", "java");
            process = new ProcessBuilder(java.toString(), "-cp", System.getProperty("java.class.path"),
                    SessionProcessFixture.class.getName(), role)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try (var output = new DataOutputStream(process.getOutputStream())) {
                output.writeInt(port);
                output.writeUTF(secret);
            } catch (IOException error) {
                process.destroyForcibly();
                throw error;
            }
        }

        void await() throws InterruptedException {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), role + " timed out");
            assertEquals(0, process.exitValue(), role);
        }

        @Override public void close() throws InterruptedException {
            if (process.isAlive()) assertTrue(process.destroyForcibly().waitFor(5, TimeUnit.SECONDS));
        }
    }
}
