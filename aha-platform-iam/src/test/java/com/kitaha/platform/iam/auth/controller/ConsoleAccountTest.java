package com.kitaha.platform.iam.auth.controller;

import cn.hutool.extra.spring.SpringUtil;
import com.kitaha.framework.boot.log.AccessLogInfo;
import com.kitaha.framework.commons.JacksonUtils;
import com.kitaha.framework.commons.exception.CheckedException;
import com.kitaha.framework.commons.security.AuthenticationContext;
import com.kitaha.framework.db.properties.DatabaseProperties;
import com.kitaha.framework.security.domain.UserInfoDetails;
import com.kitaha.platform.iam.auth.service.LoginLogService;
import com.kitaha.platform.iam.base.controller.OptLogController;
import com.kitaha.platform.iam.base.domain.dto.req.LoginLogPageReq;
import com.kitaha.platform.iam.base.domain.dto.req.OptLogPageReq;
import com.kitaha.platform.iam.base.domain.entity.OptLog;
import com.kitaha.platform.iam.base.repository.OptLogMapper;
import com.kitaha.platform.iam.base.service.OptLogService;
import com.kitaha.platform.iam.base.service.impl.OptLogServiceImpl;
import com.kitaha.platform.iam.system.domain.entity.User;
import com.kitaha.platform.iam.system.service.UserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConsoleAccountTest {
    @Test
    void refusesAuditQueriesWithoutTenant() {
        var context = mock(AuthenticationContext.class);
        when(context.tenantId()).thenReturn(null);
        var logins = mock(LoginLogService.class);
        var operations = mock(OptLogService.class);
        var loginController = new LoginLogController(logins, context);
        var operationController = new OptLogController(operations, context);
        assertThrows(CheckedException.class, () -> loginController.pageList(new LoginLogPageReq()));
        assertThrows(CheckedException.class, () -> operationController.page(new OptLogPageReq()));
        verifyNoInteractions(logins, operations);
    }

    @Test
    void dropsRawDataBeforeWritingTheAuditRecord() {
        var mapper = mock(OptLogMapper.class);
        var info = new AccessLogInfo();
        info.setTenantId(7L);
        info.setTenantCode("0007");
        info.setCreateBy(42L);
        info.setMessage("failure");
        info.setUri("private");
        info.setToken("private");
        info.setRequest("private");
        info.setResponse("private");
        try (var spring = mockStatic(SpringUtil.class)) {
            spring.when(() -> SpringUtil.getBean(DatabaseProperties.class)).thenReturn(new DatabaseProperties());
            new OptLogServiceImpl(mapper).listener(info);
        }
        var capture = ArgumentCaptor.forClass(OptLog.class);
        verify(mapper).insert(capture.capture());
        var row = capture.getValue();
        assertEquals(7L, row.getTenantId());
        assertEquals(42L, row.getCreateBy());
        assertFalse(row.getStatus());
        assertNull(row.getToken());
        assertNull(row.getUri());
        assertNull(row.getRequest());
        assertNull(row.getResponse());
        assertNull(row.getMessage());
    }

    @Test
    void readsCurrentProfileWithoutMutatingLoginSnapshot() {
        var context = mock(AuthenticationContext.class);
        var users = mock(UserService.class);
        var session = UserInfoDetails.builder().userId(42L).tenantId(1L).nickname("before").build();
        when(context.getContext()).thenReturn(session);
        when(users.getById(42L)).thenReturn(User.builder().tenantId(1L).nickname("after").description("profile").build(),
                User.builder().tenantId(2L).build());
        var controller = new TokenController(null, context, users, null);
        var profile = controller.userinfo();
        assertEquals("after", profile.getNickname());
        assertEquals("profile", profile.getDescription());
        assertEquals("before", session.getNickname());
        assertThrows(CheckedException.class, controller::userinfo);
    }

    @Test
    void hidesRawOperationLogFieldsAndKeepsFailureFlag() {
        var row = new OptLog();
        row.setStatus(false);
        row.setToken("sensitive");
        row.setUri("sensitive");
        row.setRequest("sensitive");
        row.setResponse("sensitive");
        assertFalse(row.getStatus());
        row.setMessage("sensitive");
        String json = JacksonUtils.toJson(row);
        assertFalse(json.contains("sensitive"));
        assertTrue(json.contains("\"status\":false"));
    }
}
