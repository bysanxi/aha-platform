package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.stp.StpLogic;
import com.kitaha.platform.iam.contract.account.WebLoginProof;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.kitaha.framework.security.domain.UserInfoDetails;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.platform.iam.contract.session.DeviceSessionApi.Authorization;
import com.kitaha.platform.iam.contract.session.DeviceSessionApi.Request;
import com.kitaha.platform.iam.contract.session.DeviceSessionView;
import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.security.KeyPairGenerator;
import java.time.Clock;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.DeviceSessions.Result.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.Action.*;
import static com.kitaha.platform.iam.auth.session.InstallationProofTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Actual Sa-Token terminal bookkeeping, isolated login type and synthetic permission source. */
final class SaDeviceFixture {
    private static final String INFO = "test-info";
    private final StringRedisTemplate redis;
    private final Owner owner = new Owner(5, 99);
    private final String type = "isolated-" + UUID.randomUUID();
    private final StpLogic logic = new StpLogic(type).setConfig(new SaTokenConfig().setMaxLoginCount(3)
            .setIsConcurrent(true).setIsShare(true).setIsLog(false));
    private final AtomicInteger audits = new AtomicInteger();
    private final AtomicInteger loads = new AtomicInteger();
    private final RedisDeviceSessionStore store;
    private final InstallationProof proofs;
    private final RefreshRecovery recovery;
    private final Desktop desktop = new Desktop();
    private final Installation installation = new Installation(owner, CLIENT, desktop.jkt);

    SaDeviceFixture(StringRedisTemplate redis) throws Exception {
        this.redis = redis;
        store = new RedisDeviceSessionStore(redis, Policy.defaults(), Clock.systemUTC(), "sa");
        proofs = new InstallationProof(CLOCK, new RedisProofChallenges(redis, "sa"), ORIGIN);
        recovery = new RefreshRecovery(redis, "sa", Policy.defaults());
    }

    private UserInfoDetails identity() {
        var result = new UserInfoDetails();
        result.setEnabled(true);
        result.setTenantId(owner.tenantId());
        result.setUserId(owner.userId());
        return result;
    }

    private DeviceSessionExchange api(RedissonClient locks, String auth, String browser, Installation target) {
        var source = new SaDeviceAuthority.Accounts() {
            @Override public UserInfoDetails current(Owner subject) {
                assertEquals(owner, subject);
                var info = identity();
                info.setNickname("snapshot-" + loads.incrementAndGet());
                return info;
            }
            @Override public void audit(UserInfoDetails info, String token, SaLoginParameter params) {
                assertEquals(CLIENT, params.getDeviceType());
                audits.incrementAndGet();
            }
        };
        var authority = new SaDeviceAuthority(logic, locks, "sa", INFO, source, store, Policy.defaults(),
                new SaDeviceAuthority.BrowserAuthorization(target, auth, digest(browser)));
        return new DeviceSessionExchange(store, proofs, recovery, authority);
    }

    private DeviceSessionExchange.Response login(RedissonClient locks, String browser, Desktop device) throws Exception {
        String auth = digest(randomId()), operation = randomId();
        var target = new Installation(owner, CLIENT, device.jkt);
        var api = api(locks, auth, browser, target);
        var prepare = new Binding(PREPARE, operation, null, auth, device.jkt);
        var first = api.prepare(target, operation, auth, device.sign(device.claims(prepare, proofs.challenge())));
        assertEquals(PREPARED, first.result());
        var grant = new Grant(target, operation, auth, first.ref());
        String staged = encode(HexFormat.of().parseHex(digest(first.refresh())));
        var request = new Binding(COMMIT, operation, first.ref(), auth, device.jkt);
        var signed = device.sign(device.claims(request, proofs.challenge()).put("stagedDigest", staged));
        var response = api.commit(grant, staged, signed);
        return new DeviceSessionExchange.Response(response.result(), first.ref(), response.access(),
                first.refresh(), null, response.sequence(), response.expiresAt());
    }

    private void verifyProtocol(RedissonClient locks, RedissonClient peerLocks,
                                StringRedisTemplate second) throws Exception {
        var registry = new SessionRegistry(logic, locks,
                new RedisDeviceSessionStore(redis, Policy.defaults(), CLOCK, "protocol"), "protocol", INFO);
        String browser = web(registry, null);
        var props = new com.kitaha.framework.security.configuration.SecurityExtProperties();
        var desktop = new Desktop(java.net.URI.create("http://127.0.0.1"));
        props.getServer().setDeviceSessionScope("protocol");
        props.getServer().setTokenInfoKey(INFO);
        var blocked = new java.util.concurrent.atomic.AtomicBoolean();
        var source = new SaDeviceAuthority.Accounts() {
            public UserInfoDetails current(Owner user) {
                if (blocked.get()) throw new SaDeviceAuthority.DisabledAccount();
                return identity();
            }
            public void audit(UserInfoDetails info, String token, SaLoginParameter p) { audits.incrementAndGet(); }
        };
        var api = new SessionProtocol(props, redis, locks, source, logic, CLOCK, desktop.origin);
        var peer = new SessionProtocol(props, second, peerLocks, source, logic, CLOCK, desktop.origin);
        var id = randomId();
        var auth = new Authorization(owner.tenantId(), owner.userId(), CLIENT,
                encode(HexFormat.of().parseHex(desktop.jkt)), encode(HexFormat.of().parseHex(AUTH)), digest(browser), id);
        var begin = new Binding(PREPARE, id, null, AUTH, desktop.jkt);
        var request = new Request(auth, null, null, desktop.sign(desktop.claims(begin, api.challenge().nonce())));
        var mismatched = new SessionProtocol(props, second, peerLocks, source, logic, CLOCK, ORIGIN);
        assertEquals("PROOF_INVALID", mismatched.prepare(request).state());
        var pending = peer.prepare(request);
        assertEquals("PREPARED", pending.state());
        assertNull(pending.accessToken());
        assertEquals("PROOF_INVALID", api.prepare(request).state());
        String ref = pending.sessionRef();
        var commit = new Binding(COMMIT, id, ref, AUTH, desktop.jkt);
        String staged = encode(HexFormat.of().parseHex(digest(pending.refreshToken())));
        var body = new Request(auth, ref, staged, desktop.sign(desktop.claims(commit, peer.challenge().nonce())
                .put("stagedDigest", staged)));
        var published = api.commit(body);
        assertEquals("COMMITTED", published.state());
        assertTrue(published.expiresIn() > 0);
        assertNull(published.refreshToken());
        var status = new Binding(STATUS, id, ref, AUTH, desktop.jkt);
        var observed = peer.status(new Request(auth, ref, null, desktop.sign(desktop.claims(status, api.challenge().nonce()))));
        assertEquals("COMMITTED", observed.state());
        assertNull(observed.accessToken());
        assertNull(observed.refreshToken());
        var key = KeyPairGenerator.getInstance("RSA");
        key.initialize(3072);
        var recoveryKey = key.generateKeyPair();
        var renewal = new Binding(REFRESH, randomId(), ref, digest(pending.refreshToken()), desktop.jkt);
        var reply = peer.refresh(ref, renewal.operationId(), pending.refreshToken(),
                desktop.refresh(renewal, api.challenge().nonce(), recoveryKey));
        assertEquals("ROTATED", reply.state());
        assertNotNull(reply.refreshToken());
        assertFalse(ManagedDeviceAccess.permits(published.accessToken(), identity(), "protocol", redis, CLOCK));
        assertTrue(ManagedDeviceAccess.permits(reply.accessToken(), identity(), "protocol", redis, CLOCK));
        var retry = api.refresh(ref, renewal.operationId(), pending.refreshToken(),
                desktop.refresh(renewal, peer.challenge().nonce(), recoveryKey));
        assertEquals("RETRIED", retry.state());
        assertNotNull(retry.encryptedRefresh());
        assertNull(retry.refreshToken());
        assertNull(retry.accessToken());
        assertEquals("PROOF_INVALID", api.refresh(ref, randomId(), pending.refreshToken(), null).state());
        var managed = new SessionRegistry(logic, peerLocks,
                new RedisDeviceSessionStore(second, Policy.defaults(), CLOCK, "protocol"),
                "protocol", INFO);
        managed.revoke(browser, ref);
        assertFalse(ManagedDeviceAccess.permits(reply.accessToken(), identity(), "protocol", redis, CLOCK));
        var stale = new Binding(REFRESH, randomId(), ref, digest(reply.refreshToken()), desktop.jkt);
        assertEquals("STALE_SESSION", api.refresh(ref, stale.operationId(), reply.refreshToken(),
                desktop.refresh(stale, api.challenge().nonce(), recoveryKey)).state());
        assertFalse(ManagedDeviceAccess.permits(reply.accessToken(), identity(), "protocol", redis, CLOCK));
        assertEquals(5, audits.get());
        String blockedOp = randomId(), anotherDigest = digest("separate-authorization");
        var secondAuth = new Authorization(owner.tenantId(), owner.userId(), CLIENT, auth.installationJkt(),
                encode(HexFormat.of().parseHex(anotherDigest)), digest(browser), blockedOp);
        var another = new Binding(PREPARE, blockedOp, null, anotherDigest, desktop.jkt);
        var held = api.prepare(new Request(secondAuth, null, null, desktop.sign(desktop.claims(another, api.challenge().nonce()))));
        assertEquals("PREPARED", held.state());
        String stagedHash = encode(HexFormat.of().parseHex(digest(held.refreshToken())));
        var confirm = new Binding(COMMIT, blockedOp, held.sessionRef(), anotherDigest, desktop.jkt);
        blocked.set(true);
        assertEquals("REVOKED", api.commit(new Request(secondAuth, held.sessionRef(), stagedHash, desktop.sign(
                desktop.claims(confirm, api.challenge().nonce()).put("stagedDigest", stagedHash)))).state());
        blocked.set(false);
        assertEquals("STALE_SESSION", api.commit(new Request(secondAuth, held.sessionRef(), stagedHash, desktop.sign(
                desktop.claims(confirm, api.challenge().nonce()).put("stagedDigest", stagedHash)))).state());
        assertEquals(5, audits.get());
    }

    private String web(SessionRegistry registry, String prior) {
        return registry.login(owner, "pc-web", STOCK, new WebLoginProof(randomId(), prior),
                this::identity, (info, token, params) -> {});
    }

    void verify(int port, String password, StringRedisTemplate second) throws Exception {
        var config = new Config();
        config.setThreads(2).setNettyThreads(2);
        config.useSingleServer().setAddress("redis://127.0.0.1:" + port).setPassword(password)
                .setConnectionMinimumIdleSize(1).setConnectionPoolSize(3);
        RedissonClient locks = Redisson.create(config);
        try {
            var registry = new SessionRegistry(logic, locks, store, "sa", INFO);
            String first = web(registry, null);
            String secondWeb = web(registry, null);
            assertNotEquals(first, secondWeb);
            var retry = new WebLoginProof(randomId(), first);
            var webAudits = new AtomicInteger();
            SessionRegistry.Audit audit = (info, token, params) -> webAudits.incrementAndGet();
            String browser = registry.login(owner, "mobile", STOCK, retry, this::identity, audit);
            var peer = new SessionRegistry(logic, locks,
                    new RedisDeviceSessionStore(second, Policy.defaults(), Clock.systemUTC(), "sa"), "sa", INFO);
            assertEquals(browser, peer.login(owner, "mobile", STOCK, retry, this::identity, audit));
            assertEquals(1, webAudits.get());
            assertThrows(CheckedException.class, () -> peer.login(owner, "mobile", STOCK,
                    new WebLoginProof(retry.operationSecret(), secondWeb), this::identity, audit));
            assertNull(logic.getLoginIdByToken(first));
            assertThrows(CheckedException.class, () -> web(peer, first));
            assertTrue(ManagedDeviceAccess.permits(browser, identity(), "sa", redis, Clock.systemUTC()));
            assertFalse(ManagedDeviceAccess.permits(first, identity(), "sa", redis, Clock.systemUTC()));
            var initial = login(locks, browser, desktop);
            assertEquals(COMMITTED, initial.result());
            assertTrue(browser.startsWith("aha_at_"));
            assertTrue(initial.access().startsWith("aha_at_"));
            assertEquals(ManagedDeviceAccess.Terminal.WEB,
                    ManagedDeviceAccess.terminal(browser, identity(), "sa", redis, Clock.systemUTC()));
            assertEquals(ManagedDeviceAccess.Terminal.DESKTOP,
                    ManagedDeviceAccess.terminal(initial.access(), identity(), "sa", redis, Clock.systemUTC()));
            assertThrows(CheckedException.class, () -> web(peer, initial.access()));
            assertThrows(IllegalStateException.class, () -> login(locks, initial.access(), desktop));
            assertEquals(3, logic.getTokenValueListByLoginId(owner.userId()).size());
            assertEquals(LIMIT_REACHED, login(locks, browser, new Desktop()).result());
            assertEquals(1, loads.get());
            assertThrows(CheckedException.class, () -> web(registry, null));
            var webRows = registry.list(browser);
            assertEquals(3, webRows.size());
            assertTrue(webRows.getFirst().current());
            assertEquals(2, webRows.stream().filter(DeviceSessionView::revocable).count());
            assertEquals(2, webRows.stream().filter(v -> v.kind() == DeviceSessionView.Kind.WEB).count());
            assertThrows(CheckedException.class, () -> registry.revoke(initial.access(), initial.ref()));
            assertThrows(CheckedException.class, () -> registry.revoke(browser, null));
            logic.getConfig().setMaxLoginCount(-1);
            String admin = registry.login(owner, "aha-admin-web", "client:aha-admin-web", null,
                    this::identity, audit);
            assertThrows(CheckedException.class, () -> web(peer, admin));
            assertEquals(1, registry.list(admin).size());
            assertEquals(3, registry.list(browser).size());
            registry.revoke(admin, initial.ref());
            registry.revoke(browser, registry.list(admin).getFirst().sessionRef());
            assertEquals(1, registry.list(admin).size());
            assertEquals(3, registry.list(initial.access()).size());
            assertThrows(IllegalStateException.class, () -> login(locks, admin, desktop));

            logic.getConfig().setMaxLoginCount(1);
            String replacement = web(peer, secondWeb);
            assertFalse(ManagedDeviceAccess.permits(secondWeb, identity(), "sa", redis, Clock.systemUTC()));
            assertEquals(4, logic.getTokenValueListByLoginId(owner.userId()).size());
            assertThrows(CheckedException.class, () -> web(registry, null));
            assertEquals(LIMIT_REACHED, login(locks, browser, new Desktop()).result());
            var next = login(locks, browser, desktop);
            registry.revoke(browser, initial.ref());
            assertNotNull(logic.getLoginIdByToken(next.access()));
            assertEquals(COMMITTED, next.result());
            assertEquals(2, audits.get());
            Clock now = Clock.systemUTC();
            assertFalse(ManagedDeviceAccess.permits(browser, null, null, null, now));
            assertTrue(ManagedDeviceAccess.permits(admin, identity(), "sa", redis, now));
            assertFalse(ManagedDeviceAccess.permits(initial.access(), identity(), "sa", redis, now));
            assertTrue(ManagedDeviceAccess.permits(next.access(), identity(), "sa", redis, now));
            assertFalse(ManagedDeviceAccess.permits(next.access(), identity(), null, redis, now));
            assertFalse(ManagedDeviceAccess.permits(next.access(), identity(), "other", redis, now));
            UserInfoDetails otherTenant = identity();
            otherTenant.setTenantId(7L);
            assertFalse(ManagedDeviceAccess.permits(next.access(), otherTenant, "sa", redis, now));
            assertNull(logic.getLoginIdByToken(initial.access()));
            assertEquals(next.ref(), logic.getLoginDeviceIdByToken(next.access()));
            var api = api(locks, AUTH, browser, installation);
            var binding = new Binding(REFRESH, randomId(), next.ref(), digest(next.refresh()), desktop.jkt);
            var key = KeyPairGenerator.getInstance("RSA");
            key.initialize(3072);
            var response = api.refresh(installation, next.ref(), binding.operationId(), next.refresh(),
                    desktop.refresh(binding, proofs.challenge(), key.generateKeyPair()));
            assertEquals(ROTATED, response.result());
            assertEquals(2, audits.get());
            assertEquals(3, loads.get());
            assertNull(logic.getLoginIdByToken(next.access()));
            assertEquals("snapshot-3", ((UserInfoDetails) logic.getTokenSessionByToken(response.access(), false)
                    .get(INFO)).getNickname());
            var active = logic.getTokenValueListByLoginId(owner.userId());
            assertEquals(4, active.size());
            assertTrue(active.contains(browser) && active.contains(replacement) && active.contains(response.access()));
            String webRef = peer.list(replacement).getFirst().sessionRef();
            String ownRef = registry.list(browser).getFirst().sessionRef();
            assertThrows(CheckedException.class, () -> registry.revoke(browser, ownRef));
            registry.revoke(response.access(), webRef);
            assertFalse(ManagedDeviceAccess.permits(replacement, identity(), "sa", redis, now));
            assertThrows(CheckedException.class, () -> peer.list(replacement));
            assertThrows(IllegalStateException.class, () -> login(locks, replacement, desktop));
            assertTrue(ManagedDeviceAccess.permits(browser, identity(), "sa", redis, now));
            logic.getConfig().setMaxLoginCount(3);
            assertTrue(registry.list(response.access()).stream().anyMatch(v -> v.current()
                    && v.kind() == DeviceSessionView.Kind.DESKTOP && !v.revocable()));
            assertFalse(ManagedDeviceAccess.permits(next.access(), identity(), "sa", redis, now));
            assertTrue(ManagedDeviceAccess.permits(response.access(), identity(), "sa", redis, now));
            store.update(owner.userId(), s -> s.revoke(owner, response.ref()));
            // Even if Sa cleanup is delayed, a revoked terminal must no longer pass the downstream check.
            assertNotNull(logic.getLoginIdByToken(response.access()));
            assertFalse(ManagedDeviceAccess.permits(response.access(), identity(), "sa", redis, now));
            assertThrows(CheckedException.class, () -> registry.list(response.access()));
            registry.revoke(browser, response.ref());
            registry.revoke(browser, response.ref());
            assertNull(logic.getLoginIdByToken(response.access()));
            logic.getConfig().setMaxLoginCount(4);
            var another = login(locks, browser, desktop);
            registry.revoke(browser, another.ref());
            assertNull(logic.getLoginIdByToken(another.access()));
            assertNotNull(logic.getLoginIdByToken(browser));
            var beforeReset = login(locks, browser, desktop);
            var inFlight = new Grant(installation, randomId(), digest("pending"), randomId());
            assertEquals(PREPARED, store.update(owner.userId(), state -> state.prepare(inFlight)));
            registry.invalidate(new Owner(100, owner.userId()));
            assertTrue(ManagedDeviceAccess.permits(beforeReset.access(), identity(), "sa", redis, now));
            registry.invalidate(owner);
            assertFalse(ManagedDeviceAccess.permits(beforeReset.access(), identity(), "sa", redis, now));
            assertEquals(STALE_SESSION, store.update(owner.userId(), state -> state.status(inFlight)));
            assertNull(logic.getLoginIdByToken(browser));
            assertTrue(logic.getTokenValueListByLoginId(owner.userId()).isEmpty());
            assertThrows(IllegalStateException.class, () -> login(locks, browser, desktop));
            assertEquals(4, audits.get());
            var peerLocks = Redisson.create(config);
            try {
                verifyProtocol(locks, peerLocks, second);
            } finally {
                peerLocks.shutdown();
            }
        } finally {
            locks.shutdown();
            for (String token : logic.getTokenValueListByLoginId(owner.userId())) logic.logoutByTokenValue(token);
            SaManager.stpLogicMap.remove(type);
        }
    }
}
