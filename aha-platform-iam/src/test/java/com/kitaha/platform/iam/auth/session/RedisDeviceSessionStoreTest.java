package com.kitaha.platform.iam.auth.session;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import com.kitaha.framework.security.domain.UserInfoDetails;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessions.Result.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessionsTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Opt in with -Dsession.test.redisExecutable pointing at a local redis-server binary.
 * The fixture has a private directory, random password and no persistence or external listener.
 */
@EnabledIfSystemProperty(named = "session.test.redisExecutable", matches = ".+")
class RedisDeviceSessionStoreTest {
    @TempDir Path dir;

    @Test
    void racesOnIndependentConnections() throws Exception {
        runIsolated(Scenario.COMPETITION);
    }

    @Test
    void signedHandoffAndRefreshRecovery() throws Exception {
        runIsolated(Scenario.EXCHANGE);
    }

    @Test
    void saTokenTerminalsAndAudit() throws Exception {
        runIsolated(Scenario.SA_TOKEN);
    }

    @Test
    void authenticationDatabaseIsIndependentOfBusinessRedis() throws Exception {
        runIsolated(Scenario.SPLIT_REDIS);
    }

    @Test
    void independentProcessesShareCapacityRefreshAndRevocation() throws Exception {
        runIsolated(Scenario.PROCESSES);
    }

    @Test
    void rejectsMissingMalformedAndExpiredTerminalMetadata() throws Exception {
        runIsolated(Scenario.PROJECTION);
    }

    private enum Scenario { COMPETITION, EXCHANGE, SA_TOKEN, SPLIT_REDIS, PROCESSES, PROJECTION }

    private static void verifyProjection(StringRedisTemplate redis) {
        var identity = new UserInfoDetails();
        identity.setEnabled(true);
        identity.setTenantId(OWNER.tenantId());
        identity.setUserId(OWNER.userId());
        var now = Clock.systemUTC();
        long expired = now.instant().getEpochSecond();
        long future = expired + 300;
        String scope = "projection";
        String key = ManagedDeviceAccess.accountKey(scope, OWNER.userId());
        assertEquals("aha:iam:session:projection:100", key);
        String token = ManagedDeviceAccess.ACCESS_TOKEN_PREFIX + InstallationProof.randomId();
        String field = ManagedDeviceAccess.field(OWNER.tenantId(), InstallationProof.digest(token));
        assertFalse(ManagedDeviceAccess.permits(token, identity, scope, redis, now));
        for (String entry : Set.of(Long.toString(future), "OTHER:" + future, "WEB:bad", "DESKTOP:" + expired)) {
            redis.opsForHash().put(key, field, entry);
            assertFalse(ManagedDeviceAccess.permits(token, identity, scope, redis, now));
        }
        redis.opsForHash().put(key, field, ManagedDeviceAccess.Terminal.WEB.projection(future));
        assertEquals(ManagedDeviceAccess.Terminal.WEB,
                ManagedDeviceAccess.terminal(token, identity, scope, redis, now));
        String malformed = "unexpected_" + InstallationProof.randomId();
        redis.opsForHash().put(key, ManagedDeviceAccess.field(OWNER.tenantId(), InstallationProof.digest(malformed)),
                ManagedDeviceAccess.Terminal.DESKTOP.projection(future));
        assertFalse(ManagedDeviceAccess.permits(malformed, identity, scope, redis, now));
    }

    private void runIsolated(Scenario scenario) throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        var config = new RedisStandaloneConfiguration("127.0.0.1", port);
        String secret = UUID.randomUUID().toString();
        config.setPassword(secret);
        Path conf = dir.resolve("session.conf");
        Files.writeString(conf, "bind 127.0.0.1\nport " + port + "\nsave \"\"\nappendonly no\nrequirepass " + secret + "\n");
        Process server = new ProcessBuilder(System.getProperty("session.test.redisExecutable"), conf.toString())
                .directory(dir.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            var a = new LettuceConnectionFactory(config);
            var second = new RedisStandaloneConfiguration("127.0.0.1", port);
            second.setPassword(secret);
            if (scenario == Scenario.SPLIT_REDIS) second.setDatabase(1);
            var b = new LettuceConnectionFactory(second);
            try {
                a.afterPropertiesSet();
                b.afterPropertiesSet();
                var redis = new StringRedisTemplate(a);
                awaitReady(server, redis);
                if (scenario == Scenario.PROJECTION) {
                    verifyProjection(redis);
                    return;
                }
                if (scenario == Scenario.PROCESSES) {
                    SessionProcessFixture.verify(redis, port, secret);
                    return;
                }
                if (scenario == Scenario.SPLIT_REDIS) {
                    var dao = new SaTokenDaoForRedisTemplate();
                    assertThrows(IllegalStateException.class, () -> ManagedDeviceAccess.authenticationRedis(dao));
                    dao.init(b);
                    var authentication = ManagedDeviceAccess.authenticationRedis(dao);
                    String key = ManagedDeviceAccess.accountKey("separate", 42);
                    redis.opsForHash().put(key, "access", "stale");
                    assertNull(authentication.opsForHash().get(key, "access"));
                    authentication.opsForHash().put(key, "access", "current");
                    assertEquals("current", new StringRedisTemplate(b).opsForHash().get(key, "access"));
                    assertEquals("stale", redis.opsForHash().get(key, "access"));
                    return;
                }
                if (scenario == Scenario.SA_TOKEN) {
                    new SaDeviceFixture(redis).verify(port, secret, new StringRedisTemplate(b));
                    return;
                }
                if (scenario == Scenario.EXCHANGE) {
                    new DeviceExchangeFixture(redis).checkExchange(redis);
                    return;
                }
                var left = new RedisDeviceSessionStore(redis, Policy.defaults(), Clock.systemUTC(), "fixture");
                var right = new RedisDeviceSessionStore(new StringRedisTemplate(b), Policy.defaults(), Clock.systemUTC(), "fixture");
                assertEquals(PREPARED, left.update(100, s -> s.prepare(FIRST)));
                assertEquals(COMMITTED, right.update(100, s -> s.commit(FIRST, INITIAL, ONE_SLOT)));
                var rival = grant(ONE, 11);
                var next = grant(ONE, 12);
                left.update(100, s -> s.prepare(rival));
                right.update(100, s -> s.prepare(next));
                assertEquals(Set.of(COMMITTED, SUPERSEDED), race(left, right,
                        s -> s.commit(rival, pair(2), ONE_SLOT), s -> s.commit(next, pair(3), ONE_SLOT)));
                var snapshot = left.update(100, DeviceSessions::snapshot);
                assertEquals(1, snapshot.active().size());
                assertFalse(snapshot.active().containsKey(FIRST.ref()));
                var current = snapshot.active().entrySet().iterator().next();
                String ref = current.getKey();
                String old = current.getValue().digests().refresh();
                assertEquals(Set.of(ROTATED, RETRIED), race(left, right,
                        s -> s.rotate(ONE, ref, id(44), old, pair(4)), s -> s.rotate(ONE, ref, id(44), old, pair(5))));
                assertEquals(1L, left.update(100, DeviceSessions::snapshot).active().get(ref).sequence());
                String key = ManagedDeviceAccess.accountKey("fixture", 100);
                assertTrue(redis.getExpire(key) > 0);
                right.update(100, s -> { s.invalidate(OWNER); return REVOKED; });
                assertFalse(redis.hasKey(key));
                left.update(100, s -> s.prepare(FIRST));
                var other = grant(TWO, 30);
                right.update(100, s -> s.prepare(other));
                assertEquals(Set.of(COMMITTED, LIMIT_REACHED), race(left, right,
                        s -> s.commit(FIRST, INITIAL, ONE_SLOT), s -> s.commit(other, pair(6), ONE_SLOT)));
                assertEquals(1, right.update(100, DeviceSessions::snapshot).active().size());
                var otherScope = new RedisDeviceSessionStore(redis, Policy.defaults(), Clock.systemUTC(), "mixed");
                var peerScope = new RedisDeviceSessionStore(new StringRedisTemplate(b), Policy.defaults(), Clock.systemUTC(), "mixed");
                assertEquals(Set.of(COMMITTED, LIMIT_REACHED), race(otherScope, peerScope,
                        s -> s.publishWeb(OWNER, STOCK, digest(10), digest(11), 300, null, null, digest(12), digest(13), ONE_SLOT),
                        s -> {
                            s.prepare(FIRST);
                            return s.commit(FIRST, INITIAL, ONE_SLOT);
                        }));
                assertEquals(1, peerScope.update(100, DeviceSessions::count).intValue());
                otherScope.update(100, s -> { s.invalidate(OWNER); return null; });
                assertEquals(COMMITTED, otherScope.update(100, s -> s.publishWeb(OWNER, STOCK,
                        digest(20), digest(21), 300, null, null, digest(22), digest(23), ONE_SLOT)));
                assertEquals(Set.of(COMMITTED, STALE_SESSION), race(otherScope, peerScope,
                        s -> s.publishWeb(OWNER, STOCK, digest(30), digest(31), 300, digest(20), digest(21),
                                digest(32), digest(33), ONE_SLOT),
                        s -> s.publishWeb(OWNER, STOCK, digest(40), digest(41), 300, digest(20), digest(21),
                                digest(42), digest(43), ONE_SLOT)));
                assertEquals(1, otherScope.update(100, DeviceSessions::count).intValue());
                redis.opsForHash().put(key, "snapshot", "corrupt-state");
                assertThrows(IllegalStateException.class, () -> left.update(100, DeviceSessions::snapshot));
                assertEquals("corrupt-state", redis.opsForHash().get(key, "snapshot"));
            } finally {
                a.destroy();
                b.destroy();
            }
        } finally {
            server.destroy();
            if (!server.waitFor(5, TimeUnit.SECONDS)) {
                assertTrue(server.destroyForcibly().waitFor(5, TimeUnit.SECONDS));
            }
            // Windows may keep the working directory open briefly after the process handle signals.
            // Remove only this fixture's own config and empty directory. Never mask a persistent leak.
            for (int attempt = 0; ; attempt++) {
                try {
                    Files.deleteIfExists(conf);
                    Files.deleteIfExists(dir);
                    break;
                } catch (java.nio.file.FileSystemException busy) {
                    if (attempt == 50) throw busy;
                    Thread.sleep(50);
                }
            }
        }
    }

    private void awaitReady(Process server, StringRedisTemplate client) throws Exception {
        for (int i = 0; i < 60; i++) {
            if (!server.isAlive()) throw new IOException("Isolated Redis exited early");
            try {
                client.hasKey("session-test");
                return;
            } catch (org.springframework.dao.DataAccessException notReady) {
                Thread.sleep(100);
            }
        }
        fail("Isolated Redis did not become ready");
    }

    private static Set<Result> race(RedisDeviceSessionStore a, RedisDeviceSessionStore b,
                                    Function<DeviceSessions, Result> f, Function<DeviceSessions, Result> g) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> a.update(100, concurrent(barrier, f)));
            var second = executor.submit(() -> b.update(100, concurrent(barrier, g)));
            return Set.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
    }

    private static Function<DeviceSessions, Result> concurrent(CyclicBarrier barrier, Function<DeviceSessions, Result> fn) {
        var initial = new AtomicBoolean(true);
        return state -> {
            if (initial.getAndSet(false)) {
                try {
                    barrier.await(5, TimeUnit.SECONDS);
                } catch (Exception error) {
                    throw new AssertionError(error);
                }
            }
            return fn.apply(state);
        };
    }
}
