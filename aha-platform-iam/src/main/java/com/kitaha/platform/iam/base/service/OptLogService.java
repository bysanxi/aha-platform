package com.kitaha.platform.iam.base.service;

import com.kitaha.framework.boot.log.AccessLogInfo;
import com.kitaha.framework.db.mybatisplus.ext.SuperService;
import com.kitaha.platform.iam.base.domain.entity.OptLog;

public interface OptLogService extends SuperService<OptLog> {
    
    /**
     * 保存操作日志
     *
     * @param logInfo logInfo
     */
    void listener(AccessLogInfo logInfo);
}
