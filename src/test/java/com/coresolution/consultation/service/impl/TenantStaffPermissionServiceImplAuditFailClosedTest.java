package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.AdminCatalogPermissions;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * STAFF grant 감사 실패 시 예외 전파(삼키지 않음) — 호출 TX 롤백 전제.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TenantStaffPermissionServiceImpl — 감사 fail-closed")
class TenantStaffPermissionServiceImplAuditFailClosedTest {

    private static final String TENANT = "tenant-audit-fail";
    private static final String CODE = AdminCatalogPermissions.USER_MANAGE;

    @Mock
    private DynamicPermissionService dynamicPermissionService;
    @Mock
    private AuditLogService auditLogService;

    private TenantStaffPermissionServiceImpl service;

    @BeforeEach
    void setUp() {
        PlatformTransactionManager txManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() {
                return new Object();
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
                // no-op
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
                // no-op
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
                // no-op
            }
        };
        service = new TenantStaffPermissionServiceImpl(
                dynamicPermissionService, auditLogService, txManager);
        TenantContextHolder.setTenantId(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("grant 성공 후 audit 실패 → 예외 전파(삼키지 않음)")
    void grant_auditFailure_propagates() {
        User admin = admin();
        when(dynamicPermissionService.permissionExists(CODE)).thenReturn(true);
        when(dynamicPermissionService.grantPermission(eq("STAFF"), eq(CODE), eq("1")))
                .thenReturn(true);
        doThrow(new RuntimeException("audit-down")).when(auditLogService).record(any(AuditLog.class));

        assertThatThrownBy(() -> service.grantStaffPermission(admin, TENANT, CODE))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("audit-down");

        verify(dynamicPermissionService).grantPermission(eq("STAFF"), eq(CODE), eq("1"));
        verify(auditLogService).record(any(AuditLog.class));
    }

    private static User admin() {
        User user = new User();
        user.setId(1L);
        user.setUserId("admin-audit");
        user.setRole(UserRole.ADMIN);
        user.setTenantId(TENANT);
        return user;
    }
}
