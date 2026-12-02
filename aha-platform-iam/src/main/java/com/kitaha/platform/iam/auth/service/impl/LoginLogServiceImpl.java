package com.kitaha.platform.iam.auth.service.impl;

import com.kitaha.framework.db.mybatisplus.ext.SuperServiceImpl;
import com.kitaha.platform.iam.auth.domain.entity.LoginLog;
import com.kitaha.platform.iam.auth.repository.LoginLogMapper;
import com.kitaha.platform.iam.auth.service.LoginLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 登录日志
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginLogServiceImpl extends SuperServiceImpl<LoginLogMapper, LoginLog> implements LoginLogService {
    
}
