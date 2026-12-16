package com.kitaha.platform.iam.auth.service;

import com.kitaha.framework.commons.security.AuthenticationContext;
import com.kitaha.platform.iam.system.repository.ResourceMapper;
import com.kitaha.platform.iam.system.repository.RoleMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IamPermissionsTest {
    private final AuthenticationContext context = mock(AuthenticationContext.class);
    private final ResourceMapper resources = mock(ResourceMapper.class);
    private final RoleMapper roles = mock(RoleMapper.class);
    private final IamPermissions permissions = new IamPermissions(context, resources, roles);

    @Test
    void rechecksGrantsAndDoesNotFallBackToLoginSnapshot() {
        when(context.userId()).thenReturn(8L);
        when(resources.selectPermissionByUserId(8L)).thenReturn(List.of("sys:user:edit"))
                .thenReturn(List.of()).thenThrow(new IllegalStateException("unavailable"));
        assertEquals(List.of("sys:user:edit"), permissions.getPermissionList("8", "login"));
        assertTrue(permissions.getPermissionList(8L, "login").isEmpty());
        assertThrows(IllegalStateException.class, () -> permissions.getPermissionList(8L, "login"));
        verify(context, never()).funcPermissionList();
    }

    @Test
    void doesNotReadAnotherIdentity() {
        when(context.userId()).thenReturn(8L);
        assertTrue(permissions.getPermissionList("9", "login").isEmpty());
        assertTrue(permissions.getRoleList("9", "login").isEmpty());
        verifyNoInteractions(resources, roles);
    }
}
