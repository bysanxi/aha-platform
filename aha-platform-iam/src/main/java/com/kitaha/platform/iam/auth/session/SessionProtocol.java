package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import com.kitaha.framework.security.configuration.SecurityExtProperties;
import com.kitaha.platform.iam.contract.session.DeviceSessionApi.*;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.Supplier;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.Action.*;

@Service
public class SessionProtocol {
    private final StringRedisTemplate redis;
    private final RedissonClient locks;
    private final String scope;
    private final String infoKey;
    private final Clock clock;
    private final InstallationProof proofs;
    private final RedisDeviceSessionStore store;
    private final SaDeviceAuthority.Accounts accounts;
    private final Policy policy = Policy.defaults();
    private final StpLogic logic;

    @Autowired
    SessionProtocol(SecurityExtProperties properties, SaTokenDao tokens, RedissonClient locks,
                    DeviceAccounts accounts, Environment environment) {
        this(properties, ManagedDeviceAccess.authenticationRedis(tokens), locks,
                accounts,
                StpUtil.getStpLogic(), Clock.systemUTC(), deploymentOrigin(environment));
    }

    static URI deploymentOrigin(Environment environment) {
        String value = environment.getProperty("extend.public-api-origin", "").trim();
        if (value.isEmpty()) return null;
        if (LOCAL_API.toString().equals(value)) return LOCAL_API;
        URI origin = URI.create(value);
        if (!"https".equals(origin.getScheme())) {
            throw new IllegalArgumentException("extend.public-api-origin requires HTTPS outside the fixed local API");
        }
        return origin;
    }

    SessionProtocol(SecurityExtProperties properties, StringRedisTemplate redis, RedissonClient locks,
                    SaDeviceAuthority.Accounts accounts, StpLogic logic, Clock clock, URI origin) {
        var config = properties.getServer();
        this.scope = config.getDeviceSessionScope();
        this.infoKey = config.getTokenInfoKey();
        this.redis = redis;
        this.locks = locks;
        this.clock = clock;
        this.accounts = accounts;
        this.logic = logic;
        this.store = new RedisDeviceSessionStore(redis, policy, clock, scope);
        this.proofs = origin == null ? null : new InstallationProof(clock, new RedisProofChallenges(redis, scope), origin);
    }

    // A Web-only installation can start without an external API origin. Never infer it from request headers.
    public Challenge challenge() {
        if (proofs == null) throw new IllegalStateException("Missing extend.public-api-origin");
        return new Challenge(proofs.challenge(), 120);
    }
    public Reply prepare(Request request) { return process(PREPARE, request); }
    public Reply commit(Request request) { return process(COMMIT, request); }
    public Reply status(Request request) { return process(STATUS, request); }
    public Reply cancel(Request request) { return process(CANCEL, request); }

    private Reply process(Action action, Request request) {
        return execute(() -> {
            if (request == null || request.authorization() == null) throw new InvalidProof();
            Authorization verified = request.authorization();
            if (verified.userId() <= 0 || verified.tenantId() <= 0) throw new InvalidProof();
            decode(verified.operationId(), 32);
            if (action != PREPARE) decode(request.sessionRef(), 32);
            if (!CLIENT.equals(verified.clientId()) || verified.browserDigest() == null
                    || !verified.browserDigest().matches("[a-f0-9]{64}")) throw new InvalidProof();
            Owner owner = new Owner(verified.tenantId(), verified.userId());
            var installation = new Installation(owner, CLIENT, hex(verified.installationJkt()));
            String authDigest = hex(verified.authorizationDigest());
            var browser = new SaDeviceAuthority.BrowserAuthorization(installation, authDigest, verified.browserDigest());
            var exchange = exchange(browser);
            if (action == PREPARE) {
                if (request.sessionRef() != null || request.stagedDigest() != null) throw new InvalidProof();
                var result = exchange.prepare(installation, verified.operationId(), authDigest, request.proof());
                if (result.result() == Result.PREPARED) {
                    // Routing only. Authorization is always checked against the live account snapshot.
                    String route = owner.tenantId() + ":" + owner.userId() + ":" + installation.thumbprint();
                    if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(routeKey(result.ref()), route,
                            Duration.ofSeconds(policy.candidate() + policy.recovery()))))
                        throw new IllegalStateException("Cannot index candidate");
                }
                return result;
            }
            var grant = new Grant(installation, verified.operationId(), authDigest, request.sessionRef());
            if (action == COMMIT) {
                var outcome = exchange.commit(grant, request.stagedDigest(), request.proof());
                if (outcome.result() == Result.COMMITTED && !Boolean.TRUE.equals(redis.expire(
                        routeKey(grant.ref()), Duration.ofSeconds(policy.absolute())))) {
                    throw new IllegalStateException("Missing device index");
                }
                return outcome;
            }
            var inspected = exchange.inspect(grant, action, request.proof());
            if (inspected.result() == Result.COMMITTED) {
                // A commit response can be lost between the atomic switch and routing TTL extension.
                if (!Boolean.TRUE.equals(redis.expire(routeKey(grant.ref()), Duration.ofSeconds(policy.absolute()))))
                    throw new IllegalStateException("Missing device index");
            }
            return inspected;
        });
    }

    public Reply refresh(String ref, String operation, String refreshToken, String proof) {
        return execute(() -> {
            String raw = redis.opsForValue().get(routeKey(ref));
            if (raw == null) return DeviceSessionExchange.Response.status(Result.STALE_SESSION);
            String[] fields = raw.split(":", -1);
            if (fields.length != 3) throw new IllegalStateException("Invalid device index");
            var owner = new Owner(Long.parseLong(fields[0]), Long.parseLong(fields[1]));
            var installation = new Installation(owner, CLIENT, fields[2]);
            return exchange(null).refresh(installation, ref, operation, refreshToken, proof);
        });
    }

    private String routeKey(String ref) {
        decode(ref, 32);
        return "aha:iam:device:route:" + scope + ":" + digest(ref);
    }

    private DeviceSessionExchange exchange(SaDeviceAuthority.BrowserAuthorization browser) {
        return new DeviceSessionExchange(store, proofs, new RefreshRecovery(redis, scope, policy),
                new SaDeviceAuthority(logic, locks, scope, infoKey, accounts, store, policy, browser));
    }

    private static String hex(String url) { return HexFormat.of().formatHex(decode(url, 32)); }

    private Reply execute(Supplier<DeviceSessionExchange.Response> command) {
        if (proofs == null) return error("PROOF_INVALID");
        try {
            var result = command.get();
            Long seconds = result.expiresAt() == null ? null : Math.max(0, result.expiresAt() - clock.instant().getEpochSecond());
            return new Reply(result.result().name(), result.ref(), result.access(), result.refresh(),
                    result.encryptedRefresh(), result.sequence(), seconds);
        } catch (SaDeviceAuthority.DisabledAccount disabled) {
            return error("REVOKED");
        } catch (InvalidProof rejected) {
            return error("PROOF_INVALID");
        } catch (RuntimeException failure) {
            if (failure instanceof SaDeviceAuthority.ExpiredBrowser) return error("BROWSER_EXPIRED");
            return error("RESULT_UNKNOWN");
        }
    }

    private static Reply error(String state) { return new Reply(state, null, null, null, null, null, null); }
}
