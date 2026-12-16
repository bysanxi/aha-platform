package com.kitaha.platform.iam.auth.service;

import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.framework.db.mybatisplus.wrap.Wraps;
import com.kitaha.framework.db.utils.TenantHelper;
import com.kitaha.framework.security.utils.PasswordEncoderHelper;
import com.kitaha.platform.iam.auth.domain.dto.req.LoginReq;
import com.kitaha.platform.iam.auth.domain.entity.RegisteredClient;
import com.kitaha.platform.iam.contract.account.LoginResp;
import com.kitaha.platform.iam.system.domain.entity.User;
import com.kitaha.platform.iam.system.repository.RegisteredClientMapper;
import com.kitaha.platform.iam.system.repository.UserMapper;
import com.kitaha.platform.iam.tenant.domain.entity.Tenant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class PasswordLoginService {

    public static final String LOGIN_TYPE = "password";

    private final RegisteredClientMapper clientMapper;
    private final UserSessionService sessions;
    private final UserMapper userMapper;

    public LoginResp login(LoginReq req) {
        if (!LOGIN_TYPE.equalsIgnoreCase(req.getLoginType())) {
            throw CheckedException.badRequest("不支持的登录类型");
        }
        String registeredId = validateClient(req);
        Tenant tenant = sessions.requireEnabledTenant(req.getTenantCode());
        User user = TenantHelper.executeWithTenantDb(tenant.getCode(),
                () -> userMapper.selectUserByTenantId(req.getUsername(), tenant.getId()));
        if (user == null || !PasswordEncoderHelper.matches(req.getPassword(), user.getPassword())) {
            throw CheckedException.badRequest("用户名或密码错误");
        }
        return sessions.login(tenant, user, registeredId, LOGIN_TYPE, req.getWebLogin());
    }

    private String validateClient(LoginReq req) {
        RegisteredClient client = clientMapper.selectOne(Wraps.<RegisteredClient>lbQ()
                .eq(RegisteredClient::getClientId, req.getClientId()));
        validateRegistration(client, req.getClientSecret(), Instant.now());
        return client.getClientId();
    }

    static void validateRegistration(RegisteredClient client, String secret, Instant now) {
        if (client == null || !client.allowsGrant(LOGIN_TYPE) || !Boolean.TRUE.equals(client.getStatus())) {
            throw CheckedException.badRequest("无效的登录客户端");
        }
        // Only a dedicated password-only registration may omit client authentication.
        if ("none".equals(client.getClientAuthenticationMethods())) {
            if (!LOGIN_TYPE.equals(client.getGrantTypes()) || client.getClientSecret() != null || secret != null) {
                throw CheckedException.badRequest("无效的登录客户端");
            }
        } else if (secret == null || secret.isBlank() || !secret.equals(client.getClientSecret())) {
            throw CheckedException.badRequest("无效的登录客户端");
        }
        if (client.getClientIdIssuedAt() != null && client.getClientIdIssuedAt().isAfter(now)) {
            throw CheckedException.badRequest("客户端密钥未生效");
        }
        if (client.getClientSecretExpiresAt() != null && !client.getClientSecretExpiresAt().isAfter(now)) {
            throw CheckedException.badRequest("客户端密钥已失效");
        }
    }
}
