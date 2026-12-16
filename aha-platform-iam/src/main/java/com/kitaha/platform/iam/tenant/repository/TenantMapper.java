package com.kitaha.platform.iam.tenant.repository;

import com.kitaha.framework.db.mybatisplus.ext.SuperMapper;
import com.kitaha.platform.iam.tenant.domain.dto.resp.TenantInitialization;
import com.kitaha.platform.iam.tenant.domain.entity.Tenant;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.springframework.stereotype.Repository;

@Repository
public interface TenantMapper extends SuperMapper<Tenant> {

    // Platform operators can verify the target tenant without receiving account details.
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            SELECT (SELECT COUNT(*) FROM sys_org WHERE tenant_id=#{id} AND parent_id=0 AND deleted=0) AS roots,
                   (SELECT COUNT(DISTINCT u.id) FROM t_user u
                    JOIN sys_user_role ur ON ur.user_id=u.id AND ur.deleted=0
                    JOIN sys_role r ON r.id=ur.role_id AND r.tenant_id=u.tenant_id AND r.code='TENANT-ADMIN'
                    WHERE u.tenant_id=#{id} AND u.type='1' AND u.deleted=0) AS admins,
                   (SELECT COUNT(*) FROM sys_role WHERE tenant_id=#{id} AND code='TENANT-ADMIN') AS roles,
                   (SELECT COUNT(DISTINCT rr.res_id) FROM sys_role_res rr
                    JOIN sys_role r ON r.id=rr.role_id
                    WHERE r.tenant_id=#{id} AND r.code='TENANT-ADMIN' AND rr.deleted=0) AS grants,
                   (SELECT COUNT(*) FROM t_user WHERE tenant_id=#{id} AND deleted=0) AS users
            """)
    TenantInitialization initialization(@Param("id") Long id);
}
