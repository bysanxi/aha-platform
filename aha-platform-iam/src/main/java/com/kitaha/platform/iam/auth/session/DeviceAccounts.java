package com.kitaha.platform.iam.auth.session;

import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.kitaha.framework.db.utils.TenantHelper;
import com.kitaha.framework.security.domain.UserInfoDetails;
import com.kitaha.platform.iam.auth.listener.WpTokenListener;
import com.kitaha.platform.iam.auth.support.domain.UserTenantAuthentication;
import com.kitaha.platform.iam.system.repository.UserMapper;
import com.kitaha.platform.iam.system.service.UserService;
import com.kitaha.platform.iam.tenant.repository.TenantMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
@RequiredArgsConstructor
final class DeviceAccounts implements SaDeviceAuthority.Accounts {
    private final TenantMapper tenants;
    private final UserMapper users;
    private final UserService service;
    private final WpTokenListener listener;

    @Override
    public UserInfoDetails current(DeviceSessions.Owner owner) {
        return current(owner, null);
    }

    UserInfoDetails current(DeviceSessions.Owner owner, String passwordHash) {
        var tenant = TenantHelper.executeWithMaster(() -> tenants.selectById(owner.tenantId()));
        if (tenant == null || !Boolean.TRUE.equals(tenant.getStatus()) || !Objects.equals(owner.tenantId(), tenant.getId()))
            throw new SaDeviceAuthority.DisabledAccount();
        var user = TenantHelper.executeWithTenantDb(tenant.getCode(), () -> users.selectById(owner.userId()));
        if (user == null || !Boolean.TRUE.equals(user.getStatus()) || !Objects.equals(user.getTenantId(), owner.tenantId())
                || !Objects.equals(user.getId(), owner.userId())) throw new SaDeviceAuthority.DisabledAccount();
        if (passwordHash != null && !Objects.equals(passwordHash, user.getPassword())) throw new SaDeviceAuthority.DisabledAccount();
        return service.userinfo(new UserTenantAuthentication(user, tenant));
    }

    @Override
    public void audit(UserInfoDetails info, String token, SaLoginParameter parameters) {
        audit(info, token, parameters, "desktop");
    }

    void audit(UserInfoDetails info, String token, SaLoginParameter parameters, String method) {
        TenantHelper.executeWithTenantDb(info.getTenantCode(), () -> {
            listener.recordLogin(info, token, parameters, method);
            return true;
        });
    }
}
