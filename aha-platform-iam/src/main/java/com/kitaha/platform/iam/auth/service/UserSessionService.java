package com.kitaha.platform.iam.auth.service;

import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.stp.StpUtil;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.framework.db.utils.TenantHelper;
import com.kitaha.platform.iam.auth.session.SessionLifecycle;
import com.kitaha.platform.iam.contract.account.LoginResp;
import com.kitaha.platform.iam.contract.account.WebLoginProof;
import com.kitaha.platform.iam.system.domain.entity.User;
import com.kitaha.platform.iam.tenant.domain.entity.Tenant;
import com.kitaha.platform.iam.tenant.repository.TenantMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserSessionService {
    private final SessionLifecycle lifecycle;
    private final TenantMapper tenants;
    private final SaTokenConfig tokenConfig;

    public Tenant requireEnabledTenant(String code) {
        Tenant tenant = TenantHelper.executeWithMaster(() -> tenants.selectOne(Tenant::getCode, code));
        if (tenant == null) {
            throw CheckedException.notFound("租户不存在");
        }
        if (!Boolean.TRUE.equals(tenant.getStatus())) {
            throw CheckedException.badRequest("租户已被禁用");
        }
        return tenant;
    }

    public LoginResp login(Tenant tenant, User user, String clientId, String method, WebLoginProof proof) {
        if (!Boolean.TRUE.equals(user.getStatus())) {
            throw CheckedException.badRequest("用户已被禁用");
        }
        String token = lifecycle.login(tenant.getId(), user.getId(), clientId, method,
                "password".equals(method) ? user.getPassword() : null, proof);
        return LoginResp.builder().accessToken(token).expiresIn(StpUtil.getStpLogic().getTokenTimeout(token))
                .clientId(clientId).tokenType(tokenConfig.getTokenPrefix()).build();
    }
}
