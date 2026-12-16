package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import com.kitaha.framework.security.domain.UserInfoDetails;
import com.kitaha.platform.iam.contract.account.WebLoginProof;
import com.kitaha.platform.iam.contract.session.DeviceSessionView;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.redisson.api.RedissonClient;

import static com.kitaha.platform.iam.auth.session.DeviceSessions.*;
import static com.kitaha.platform.iam.auth.session.InstallationProof.digest;
import static com.kitaha.platform.iam.auth.session.InstallationProof.randomId;

/** User-facing management always starts from an authenticated Sa token. */
final class SessionRegistry {
    private final StpLogic logic;
    private final RedissonClient locks;
    private final RedisDeviceSessionStore store;
    private final String scope;
    private final String infoKey;

    SessionRegistry(StpLogic logic, RedissonClient locks, RedisDeviceSessionStore store, String scope, String infoKey) {
        this.logic = logic;
        this.locks = locks;
        this.store = store;
        this.scope = scope;
        this.infoKey = infoKey;
    }

    interface Audit {
        void record(UserInfoDetails info, String token, SaLoginParameter params);
    }

    String login(Owner owner, String clientId, String app, WebLoginProof request,
                 Supplier<UserInfoDetails> load, Audit audit) {
        String previous = request == null ? null : request.previousToken();
        String secret = request == null ? randomId() : request.operationSecret();
        if (secret == null || !secret.matches("[a-zA-Z0-9_-]{43}")
                || previous != null && !ManagedDeviceAccess.isAccessToken(previous)) throw conflict();
        String operation = digest(secret);
        String proof = previous == null ? null : digest(previous);
        String binding = digest(owner.tenantId() + ":" + app.length() + ":" + app + ":" + clientId + ":" + proof);
        return SubjectGuard.execute(locks, scope, owner.userId(), () -> {
            if (logic.isDisable(owner.userId())) throw CheckedException.badRequest("用户已被禁用");
            UserInfoDetails info = load.get();
            if (!Boolean.TRUE.equals(info.getEnabled()) || !Objects.equals(owner.userId(), info.getUserId())
                    || !Objects.equals(owner.tenantId(), info.getTenantId())) throw conflict();
            var receipt = store.update(owner.userId(), state -> state.receipt(operation));
            if (receipt != null) return recover(owner, app, receipt, binding);
            String priorRef = null;
            if (previous != null) {
                Owner priorOwner = requireOwner(previous);
                String prior = logic.getLoginDeviceIdByToken(previous);
                if (prior == null || !store.update(priorOwner.userId(),
                        state -> state.matchesBrowser(priorOwner, app, prior, proof))) throw conflict();
                if (owner.equals(priorOwner)) priorRef = prior;
            }
            var capacity = SubjectGuard.capacity(logic);
            String replace = priorRef;
            String ref = randomId();
            String token = ManagedDeviceAccess.ACCESS_TOKEN_PREFIX + randomId();
            var params = logic.createSaLoginParameter().setDeviceType(clientId).setDeviceId(ref)
                    .setToken(token).setIsShare(false).setIsWriteHeader(false)
                    .setRightNowCreateTokenSession(true).setMaxLoginCount(-1);
            if (!capacity.concurrent()) throw CheckedException.badRequest("不允许并发登录");
            // Never remove a possibly committed credential on an ambiguous Redis response.
            // An unpublished candidate cannot pass the access projection.
            boolean discard = true;
            try {
                if (!token.equals(logic.createLoginSession(owner.userId(), params))) throw conflict();
                logic.getTokenSessionByToken(token, false).set(infoKey, info);
                long ttl = logic.getTokenTimeout(token);
                String access = digest(token);
                discard = false;
                Result result = store.update(owner.userId(), state -> state.publishWeb(owner, app, ref,
                        access, ttl, replace, proof, operation, binding, capacity));
                discard = result != Result.COMMITTED;
                if (result == Result.LIMIT_REACHED) throw CheckedException.badRequest("登录设备数量已达上限");
                if (result != Result.COMMITTED) throw conflict();
                if (replace != null) logic.logoutByTokenValue(previous);
                audit.record(info, token, params);
                return token;
            } finally {
                if (discard) logic.logoutByTokenValue(token);
            }
        });
    }

    private String recover(Owner owner, String app, Receipt receipt, String binding) {
        if (!receipt.binding().equals(binding)) throw conflict();
        for (String token : SubjectGuard.terminals(logic, owner.userId())) {
            if (!receipt.ref().equals(logic.getLoginDeviceIdByToken(token)) || !owner.equals(ownerOf(token))) continue;
            if (store.update(owner.userId(), s -> s.matchesBrowser(owner, app, receipt.ref(), digest(token)))) return token;
        }
        throw conflict();
    }

    private static CheckedException conflict() {
        return CheckedException.badRequest("登录状态已变化，请重新登录");
    }

    List<DeviceSessionView> list(String caller) {
        var owner = requireOwner(caller);
        String ref = logic.getLoginDeviceIdByToken(caller);
        String access = digest(caller);
        return store.update(owner.userId(), state -> {
            String app = state.application(owner, ref, access);
            if (app == null) throw conflict();
            return state.list(owner, access, app);
        });
    }

    void revoke(String caller, String ref) {
        if (ref == null || !ref.matches("[A-Za-z0-9_-]{43}")) throw CheckedException.badRequest("请选择有效的设备会话");
        var owner = requireOwner(caller);
        SubjectGuard.execute(locks, scope, owner.userId(), () -> {
            String current = logic.getLoginDeviceIdByToken(caller);
            if (ref.equals(current)) throw CheckedException.badRequest("当前登录请使用退出登录");
            Result result = store.update(owner.userId(), state -> state.revokeOther(owner, current, digest(caller), ref));
            if (result == Result.INVALID) throw conflict();
            // A previous call may have committed before Sa terminal cleanup. Never remove a live foreign row.
            if (result == Result.REVOKED || store.update(owner.userId(), state -> !state.registered(ref))) {
                for (String token : SubjectGuard.terminals(logic, owner.userId())) {
                    if (ref.equals(logic.getLoginDeviceIdByToken(token)) && owner.equals(ownerOf(token)))
                        logic.logoutByTokenValue(token);
                }
            }
            return null;
        });
    }

    void logout(String caller) {
        var owner = ownerOf(caller);
        if (owner == null) {
            logic.logout();
            return;
        }
        SubjectGuard.execute(locks, scope, owner.userId(), () -> {
            String ref = logic.getLoginDeviceIdByToken(caller);
            store.update(owner.userId(), state -> state.logout(owner, ref, digest(caller)));
            logic.logout();
            return null;
        });
    }

    void invalidate(Owner owner) {
        SubjectGuard.execute(locks, scope, owner.userId(), () -> {
            store.update(owner.userId(), state -> {
                state.invalidate(owner);
                return null;
            });
            for (String token : SubjectGuard.terminals(logic, owner.userId())) {
                if (owner.equals(ownerOf(token))) logic.logoutByTokenValue(token);
            }
            return null;
        });
    }

    private Owner requireOwner(String token) {
        var owner = ownerOf(token);
        if (owner == null || logic.isDisable(owner.userId())) throw CheckedException.badRequest("登录已失效");
        return owner;
    }

    private Owner ownerOf(String token) {
        if (token == null || token.isBlank()) return null;
        Object id = logic.getLoginIdByToken(token);
        if (id == null) return null;
        var session = logic.getTokenSessionByToken(token, false);
        if (session == null || !(session.get(infoKey) instanceof UserInfoDetails info)
                || !Boolean.TRUE.equals(info.getEnabled()) || info.getUserId() == null || info.getTenantId() == null
                || !Objects.equals(id.toString(), info.getUserId().toString())) return null;
        return new Owner(info.getTenantId(), info.getUserId());
    }
}
