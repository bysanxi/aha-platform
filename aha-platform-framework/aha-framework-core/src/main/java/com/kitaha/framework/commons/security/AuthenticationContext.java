package com.kitaha.framework.commons.security;

import com.kitaha.framework.commons.entity.enums.UserType;

import java.util.List;

/**
 * 认证上下文接口
 */
public interface AuthenticationContext {

    /**
     * 租户编码
     *
     * @return 租户编码
     */
    default String tenantCode() {
        return null;
    }

    default AuthenticationDetails getContext() {
        return null;
    }

    UserType userType();
    /**
     * 登录的客户端ID
     *
     * @return id
     */
    String clientId();

    /**
     * 租户ID
     *
     * @return id
     */
    Long tenantId();

    /**
     * 租户名称
     *
     * @return 租户名称
     */
    String tenantName();

    /**
     * 用户ID
     *
     * @return id
     */
    Long userId();

    /**
     * 名称
     *
     * @return 名称
     */
    String nickname();

    /**
     * 手机号
     *
     * @return 手机号
     */
    String mobile();

    /**
     * 匿名用户
     *
     * @return 是否为匿名
     */
    boolean anonymous();

    /**
     * 功能权限
     *
     * @return 功能权限
     */
    List<String> funcPermissionList();

    /**
     * 角色权限
     *
     * @return 角色权限
     */
    List<String> rolePermissionList();

    /** 当前会话持有平台管理员角色时返回 true。 */
    default boolean isPlatformAdmin() {
        if (anonymous()) {
            return false;
        }
        List<String> roles = rolePermissionList();
        return roles != null && roles.contains("PLATFORM-ADMIN");
    }

    /**
     * 数据权限
     *
     * @return 数据权限范围
     */
    DataPermission dataPermission();
}
