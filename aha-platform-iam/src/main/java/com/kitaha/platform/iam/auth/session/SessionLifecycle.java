package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.stp.StpUtil;
import com.kitaha.framework.security.configuration.ManagedDeviceAccess;
import com.kitaha.framework.security.configuration.SecurityExtProperties;
import com.kitaha.platform.iam.contract.account.WebLoginProof;
import com.kitaha.platform.iam.contract.session.DeviceSessionView;
import jakarta.annotation.PostConstruct;

import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SessionLifecycle {
    private final SecurityExtProperties security;
    private final ObjectProvider<RedissonClient> locks;
    private final SaTokenDao tokens;
    private final SaTokenConfig tokenConfig;
    private final ObjectProvider<DeviceAccounts> accounts;

    @PostConstruct
    void validateLoginLimit() {
        DeviceSessions.Capacity.validateMaximum(tokenConfig.getMaxLoginCount());
    }

    private SessionRegistry registry() {
        String scope = security.getServer().getDeviceSessionScope();
        var store = new RedisDeviceSessionStore(ManagedDeviceAccess.authenticationRedis(tokens),
                DeviceSessions.Policy.defaults(), Clock.systemUTC(), scope);
        return new SessionRegistry(StpUtil.getStpLogic(), locks.getObject(), store, scope, security.getServer().getTokenInfoKey());
    }

    // SMS is a trusted account endpoint. A client merely named "mobile" is not that endpoint.
    static String application(String clientId, String method) {
        return "sms".equals(method) || "pc-web".equals(clientId) ? DeviceSessions.STOCK : "client:" + clientId;
    }

    public String login(long tenant, long user, String clientId, String method, String passwordHash,
                        WebLoginProof proof) {
        var owner = new DeviceSessions.Owner(tenant, user);
        String app = application(clientId, method);
        var source = accounts.getObject();
        return registry().login(owner, clientId, app, proof, () -> source.current(owner, passwordHash),
                (identity, token, params) -> source.audit(identity, token, params, method));
    }

    public void logout() {
        registry().logout(StpUtil.getTokenValue());
    }

    public void reset(long tenant, long user) {
        registry().invalidate(new DeviceSessions.Owner(tenant, user));
    }

    public void disabled(long tenant, long user) {
        registry().invalidate(new DeviceSessions.Owner(tenant, user));
    }

    public List<DeviceSessionView> list() {
        return registry().list(StpUtil.getTokenValue());
    }

    public void revoke(String ref) {
        registry().revoke(StpUtil.getTokenValue(), ref);
    }
}
