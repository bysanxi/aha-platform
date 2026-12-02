package com.kitaha.platform.iam.system.repository;

import com.kitaha.framework.db.mybatisplus.ext.SuperMapper;
import com.kitaha.platform.iam.system.domain.entity.UserRole;
import org.springframework.stereotype.Repository;

/**
 * <p>
 * Mapper 接口
 * 角色分配
 * 账号角色绑定
 * </p>
 *
 * @since 2019-07-03
 */

@Repository
public interface UserRoleMapper extends SuperMapper<UserRole> {
    
}
