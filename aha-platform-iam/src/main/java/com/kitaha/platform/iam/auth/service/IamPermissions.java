package com.kitaha.platform.iam.auth.service;

import cn.dev33.satoken.stp.StpInterface;
import com.kitaha.framework.commons.security.AuthenticationContext;
import com.kitaha.platform.iam.system.domain.entity.Role;
import com.kitaha.platform.iam.system.repository.ResourceMapper;
import com.kitaha.platform.iam.system.repository.RoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.List;

/** IAM owns the grant tables. Recheck them on each protected request, including on other replicas. */
@Component
@Primary
@RequiredArgsConstructor
public class IamPermissions implements StpInterface {
    private final AuthenticationContext context;
    private final ResourceMapper resources;
    private final RoleMapper roles;

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        Long userId = context.userId();
        return matches(userId, loginId) ? resources.selectPermissionByUserId(userId) : List.of();
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        Long userId = context.userId();
        return matches(userId, loginId)
                ? roles.findRoleByUserId(userId).stream().map(Role::getCode).toList() : List.of();
    }

    private static boolean matches(Long userId, Object loginId) {
        return userId != null && userId.toString().equals(String.valueOf(loginId));
    }
}
