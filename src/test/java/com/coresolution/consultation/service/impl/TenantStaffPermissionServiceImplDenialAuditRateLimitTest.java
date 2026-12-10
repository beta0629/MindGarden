package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.DynamicPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * 거부 감사 per-(userId, code, action) 60s 중복 억제.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TenantStaffPermissionServiceImpl — denial audit rate-limit")
class TenantStaffPermissionServiceImplDenialAuditRateLimitTest {

    private static final String TENANT = "tenant-denial-audit-rl";
    private static final String CODE = "MAPPING_MANAGE";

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
    }

    @Test
    @DisplayName("동일 거부 연속 호출 → 감사 record 1회, 둘 다 AccessDenied")
    void duplicateDenial_suppressesSecondAuditWrite() {
        User staff = staff();

        assertThatThrownBy(() -> service.grantStaffPermission(staff, TENANT, CODE))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.grantStaffPermission(staff, TENANT, CODE))
                .isInstanceOf(AccessDeniedException.class);

        verify(auditLogService, times(1)).record(any(AuditLog.class));
    }

    private static User staff() {
        User user = new User();
        user.setId(77L);
        user.setUserId("staff-denial-rl");
        user.setRole(UserRole.STAFF);
        user.setTenantId(TENANT);
        return user;
    }
}
