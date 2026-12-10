package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.PermissionGrantUserFacingMessages;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * STAFF 부여 시 ErpRestricted ∪ AdminOnly 가드가 권한 존재 검사보다 먼저 실행되는지,
 * 거부 감사 저장 실패에도 403(AccessDeniedException)이 유지되는지 검증.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TenantStaffPermissionServiceImpl — 제한 코드 가드 순서·거부 감사 fail-closed")
class TenantStaffPermissionServiceImplRestrictedGuardOrderTest {

    private static final String TENANT = "tenant-guard-order";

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

    @ParameterizedTest(name = "{0} → AccessDenied, permissionExists 미호출")
    @ValueSource(strings = {
            OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG,
            AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT,
            ErpRestrictedPermissions.ERP_ACCESS
    })
    @DisplayName("ADMIN 이 제한 코드 부여 → 존재검사 전에 403 + GRANT_DENIED 감사")
    void restrictedCode_deniedBeforeExistenceCheck(String code) {
        String expectedMessage = OpsExclusiveCatalogPermissions.isOpsExclusive(code)
                ? PermissionGrantUserFacingMessages.MSG_OPS_EXCLUSIVE_NOT_GRANTABLE_TO_TENANT_ROLE
                : PermissionGrantUserFacingMessages.MSG_ADMIN_ONLY_NOT_GRANTABLE_TO_NON_ADMIN_ROLE;
        assertThatThrownBy(() -> service.grantStaffPermission(admin(), TENANT, code))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(expectedMessage);

        verify(dynamicPermissionService, never()).permissionExists(anyString());
        verify(dynamicPermissionService, never()).grantPermission(anyString(), anyString(), anyString());
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService, times(1)).record(captor.capture());
        assertThat(captor.getValue().getAction()).isEqualTo(AuditAction.PERMISSION_GRANT);
        assertThat(captor.getValue().getMetadataJson())
                .contains("\"action\":\"GRANT_DENIED\"")
                .contains(code);
    }

    @Test
    @DisplayName("제한 코드 거부 감사 실패 → 그래도 AccessDenied(500·부여 없음)")
    void restrictedCode_auditFailure_stillAccessDenied() {
        when(auditLogService.record(any(AuditLog.class)))
                .thenThrow(new IllegalStateException("audit-down"));

        assertThatThrownBy(() -> service.grantStaffPermission(
                admin(), TENANT, OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                .isInstanceOf(AccessDeniedException.class);

        verify(dynamicPermissionService, never()).grantPermission(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("비관리자 revoke 거부 감사 실패 → 그래도 AccessDenied(회수 없음)")
    void nonAdminRevoke_auditFailure_stillAccessDenied() {
        when(auditLogService.record(any(AuditLog.class)))
                .thenThrow(new IllegalStateException("audit-down"));

        assertThatThrownBy(() -> service.revokeStaffPermission(
                user(UserRole.STAFF), TENANT, ErpRestrictedPermissions.ERP_ACCESS))
                .isInstanceOf(AccessDeniedException.class);

        verify(dynamicPermissionService, never()).revokePermissionIfPresent(anyString(), anyString());
    }

    @Test
    @DisplayName("일반 코드는 기존대로 존재검사 후 미존재 → IllegalArgumentException(400)")
    void unknownGrantableCode_stillChecksExistence() {
        when(dynamicPermissionService.permissionExists("UNKNOWN_CODE")).thenReturn(false);

        assertThatThrownBy(() -> service.grantStaffPermission(admin(), TENANT, "UNKNOWN_CODE"))
                .isInstanceOf(IllegalArgumentException.class);

        verify(auditLogService, never()).record(any(AuditLog.class));
    }

    private static User admin() {
        return user(UserRole.ADMIN);
    }

    private static User user(UserRole role) {
        User user = new User();
        user.setId(role == UserRole.ADMIN ? 1L : 900L);
        user.setUserId("guard-" + role.name().toLowerCase());
        user.setRole(role);
        user.setTenantId(TENANT);
        return user;
    }
}
