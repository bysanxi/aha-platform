package com.kitaha.platform.iam.system.repository;

import com.kitaha.framework.db.mybatisplus.ext.SuperMapper;
import com.kitaha.platform.iam.auth.domain.entity.RegisteredClient;
import org.springframework.stereotype.Repository;

@Repository
public interface RegisteredClientMapper extends SuperMapper<RegisteredClient> {
}
