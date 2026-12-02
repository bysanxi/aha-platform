package com.kitaha.platform.iam.tenant.repository;

import com.kitaha.framework.db.mybatisplus.ext.SuperMapper;
import com.kitaha.platform.iam.tenant.domain.entity.Tenant;
import org.springframework.stereotype.Repository;

@Repository
public interface TenantMapper extends SuperMapper<Tenant> {
}
