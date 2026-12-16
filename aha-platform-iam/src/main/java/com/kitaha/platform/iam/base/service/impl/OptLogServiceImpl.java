package com.kitaha.platform.iam.base.service.impl;

import com.kitaha.framework.boot.log.AccessLogInfo;
import com.kitaha.framework.db.mybatisplus.ext.SuperServiceImpl;
import com.kitaha.framework.db.utils.TenantHelper;
import com.kitaha.platform.iam.base.domain.entity.OptLog;
import com.kitaha.platform.iam.base.repository.OptLogMapper;
import com.kitaha.platform.iam.base.service.OptLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class OptLogServiceImpl extends SuperServiceImpl<OptLogMapper, OptLog> implements OptLogService {
    
    private final OptLogMapper optLogMapper;
    
    @Override
    public void listener(AccessLogInfo info) {
        TenantHelper.executeWithTenantDb(info.getTenantCode(), () -> {
            var row = new OptLog();
            BeanUtils.copyProperties(info, row, "token", "request", "response", "message", "uri");
            row.setStatus(info.getStatus());
            return this.optLogMapper.insert(row);
        });
    }
    
}
