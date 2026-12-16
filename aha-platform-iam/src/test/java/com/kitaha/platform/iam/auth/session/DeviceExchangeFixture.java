package com.kitaha.platform.iam.auth.session;

import org.springframework.data.redis.core.StringRedisTemplate;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.security.KeyPairGenerator;
import java.security.spec.MGF1ParameterSpec;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessions.Result.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.Action.*;
import static com.kitaha.platform.iam.auth.session.InstallationProofTest.*;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.*;

final class DeviceExchangeFixture {
    private final Owner owner = new Owner(7, 42);
    private final Desktop desktop = new Desktop();
    private final Installation installation = new Installation(owner, CLIENT, desktop.jkt);
    private final AtomicInteger reservations = new AtomicInteger();
    private final InstallationProof proof;
    private final RedisDeviceSessionStore store;
    private final DeviceSessionExchange api;
    private boolean browserActive = true;

    DeviceExchangeFixture(StringRedisTemplate redis) throws Exception {
        proof = new InstallationProof(CLOCK, new RedisProofChallenges(redis, "exchange"), ORIGIN);
        store = new RedisDeviceSessionStore(redis, Policy.defaults(), CLOCK, "exchange");
        api = new DeviceSessionExchange(store, proof, new RefreshRecovery(redis, "exchange", Policy.defaults()),
                new DeviceSessionExchange.Authority() {
                    @Override public <T> T guarded(Owner subject, Supplier<T> command) {
                        assertEquals(owner, subject);
                        return command.get();
                    }
                    @Override public void checkGrant(Installation client, String auth) {
                        if (!browserActive) throw new IllegalStateException("BROWSER_EXPIRED");
                        assertEquals(installation, client);
                    }
                    @Override public void verifyBrowser(DeviceSessions state, Owner owner) {
                        if (!browserActive) throw new IllegalStateException("BROWSER_EXPIRED");
                    }
                    @Override public Capacity capacity(Owner subject) { return new Capacity(true, 1); }
                    @Override public DeviceSessionExchange.Reservation reserve(Installation client, String ref, boolean renewal) {
                        reservations.incrementAndGet();
                        return new DeviceSessionExchange.Reservation() {
                            final String token = randomId();
                            public String token() { return token; }
                            public void published() {}
                            public void close() {}
                        };
                    }
                });
    }

    private String sign(Action action, Grant grant) throws Exception {
        var binding = new Binding(action, grant.operationId(), action == PREPARE ? null : grant.ref(),
                grant.authorizationDigest(), desktop.jkt);
        return desktop.sign(desktop.claims(binding, proof.challenge()));
    }

    private DeviceSessionExchange.Response commit(Grant grant, String material) throws Exception {
        String staged = encode(HexFormat.of().parseHex(digest(material)));
        Binding binding = new Binding(COMMIT, grant.operationId(), grant.ref(), grant.authorizationDigest(), desktop.jkt);
        String signed = desktop.sign(desktop.claims(binding, proof.challenge()).put("stagedDigest", staged));
        return api.commit(grant, staged, signed);
    }

    void checkExchange(StringRedisTemplate redis) throws Exception {
        var nonce = proof.challenge();
        var second = new RedisProofChallenges(redis, "exchange");
        var jti = randomId();
        assertTrue(second.consume(nonce, desktop.jkt, jti));
        assertFalse(second.consume(nonce, desktop.jkt, randomId()));
        assertFalse(second.consume(proof.challenge(), desktop.jkt, jti));

        String op = randomId();
        var prepare = new Binding(PREPARE, op, null, AUTH, desktop.jkt);
        String signed = desktop.sign(desktop.claims(prepare, proof.challenge()));
        var staged = api.prepare(installation, op, AUTH, signed);
        assertEquals(PREPARED, staged.result());
        assertNull(staged.access());
        assertThrows(InvalidProof.class, () -> api.prepare(installation, op, AUTH, signed));
        var grant = new Grant(installation, op, AUTH, staged.ref());
        assertEquals(PREPARED, api.inspect(grant, STATUS, sign(STATUS, grant)).result());
        assertEquals(INVALID, commit(grant, randomId()).result());
        browserActive = false;
        assertThrows(IllegalStateException.class, () -> commit(grant, staged.refresh()));
        assertEquals(0, reservations.get());
        browserActive = true;
        var issued = commit(grant, staged.refresh());
        assertEquals(COMMITTED, issued.result());
        assertNotNull(issued.access());
        assertNull(issued.refresh());
        assertNull(commit(grant, staged.refresh()).access());
        assertEquals(COMMITTED, api.inspect(grant, CANCEL, sign(CANCEL, grant)).result());
        assertEquals(1, reservations.get());

        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        var key = generator.generateKeyPair();
        var rotation = new Binding(REFRESH, randomId(), grant.ref(), digest(staged.refresh()), desktop.jkt);
        var fresh = api.refresh(installation, grant.ref(), rotation.operationId(), staged.refresh(),
                desktop.refresh(rotation, proof.challenge(), key));
        assertEquals(ROTATED, fresh.result());
        assertFalse(store.update(42, state -> state.accepts(owner, grant.ref(), digest(issued.access()))).booleanValue());
        assertTrue(store.update(42, state -> state.accepts(owner, grant.ref(), digest(fresh.access()))).booleanValue());
        var wrong = api.refresh(installation, grant.ref(), rotation.operationId(), staged.refresh(),
                desktop.refresh(rotation, proof.challenge(), generator.generateKeyPair()));
        assertEquals(STALE_SESSION, wrong.result());
        assertNull(wrong.encryptedRefresh());
        var retry = api.refresh(installation, grant.ref(), rotation.operationId(), staged.refresh(),
                desktop.refresh(rotation, proof.challenge(), key));
        assertEquals(RETRIED, retry.result());
        assertNull(retry.access());
        assertNull(retry.refresh());
        assertEquals(2, reservations.get());
        var cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        cipher.init(Cipher.DECRYPT_MODE, key.getPrivate(), new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256,
                new PSource.PSpecified((rotation.operationId() + "." + grant.ref()).getBytes(US_ASCII))));
        assertEquals(fresh.refresh(), new String(cipher.doFinal(decode(retry.encryptedRefresh(), 384)), US_ASCII));
        for (String redisKey : redis.keys("aha:iam:*")) {
            String value = redis.type(redisKey) == org.springframework.data.redis.connection.DataType.HASH
                    ? redis.opsForHash().entries(redisKey).toString() : redis.opsForValue().get(redisKey);
            for (String sensitive : new String[]{fresh.refresh(), fresh.access(), issued.access(), staged.refresh()}) {
                assertFalse(value.contains(sensitive));
                assertFalse(redisKey.contains(sensitive));
                assertFalse(fresh.toString().contains(sensitive));
            }
        }

        String replace = randomId(), authorization = digest("second-code");
        var next = new Binding(PREPARE, replace, null, authorization, desktop.jkt);
        var candidate = api.prepare(installation, replace, authorization, desktop.sign(desktop.claims(next, proof.challenge())));
        var replacement = new Grant(installation, replace, authorization, candidate.ref());
        assertEquals(CANCELLED, api.inspect(replacement, CANCEL, sign(CANCEL, replacement)).result());
        assertEquals(CANCELLED, commit(replacement, candidate.refresh()).result());
        assertTrue(store.update(42, state -> state.accepts(owner, grant.ref(), digest(fresh.access()))).booleanValue());
        var reuse = new Binding(REFRESH, randomId(), grant.ref(), digest(staged.refresh()), desktop.jkt);
        assertEquals(REPLAY, api.refresh(installation, grant.ref(), reuse.operationId(), staged.refresh(),
                desktop.refresh(reuse, proof.challenge(), key)).result());
        assertTrue(store.update(42, DeviceSessions::snapshot).active().isEmpty());
        assertEquals(2, reservations.get());
    }
}
