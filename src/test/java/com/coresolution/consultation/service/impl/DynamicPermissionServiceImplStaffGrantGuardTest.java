package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.RolePermission;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.LegacyRolePermissionRepository;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.Environment;
import org.springframework.security.access.AccessDeniedException;

/**
 * {@link DynamicPermissionServiceImpl#grantPermission} / {@code revokePermission}
 * STAFF 쓰기 가드·테넌트 격리·판정 효과.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DynamicPermissionServiceImpl — STAFF grant/revoke 가드")
class DynamicPermissionServiceImplStaffGrantGuardTest {

    private static final String TENANT_A = "tenant-grant-a";
    private static final String TENANT_B = "tenant-grant-b";
    /** AdminOnly/ErpRestricted 가 아닌 STAFF 부여 가능 코드 */
    private static final String GRANTABLE = "MAPPING_MANAGE";

    @Mock
    private PermissionRepository permissionRepository;

    @Mock
    private LegacyRolePermissionRepository rolePermissionRepository;

    @Mock
    private Environment environment;

    @Mock
    private CommonCodeRepository commonCodeRepository;

    @Mock
    private CacheManager cacheManager;

    @InjectMocks
    private DynamicPermissionServiceImpl service;

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("STAFF + ERP_ACCESS 부여 → AccessDeniedException, DB 미기록")
    void grant_staff_erpAccess_denied() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThatThrownBy(() ->
                service.grantPermission("STAFF", ErpRestrictedPermissions.ERP_ACCESS, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(rolePermissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("STAFF + OPS_SYSTEM_CONFIG 부여 → AccessDeniedException")
    void grant_staff_opsSystemConfig_denied() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThatThrownBy(() ->
                service.grantPermission("STAFF",
                        OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(rolePermissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("ADMIN 역할에도 OPS_SYSTEM_CONFIG 부여 → AccessDeniedException (OpsExclusive)")
    void grant_admin_opsSystemConfig_denied() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThatThrownBy(() ->
                service.grantPermission("ADMIN",
                        OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(rolePermissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("STAFF + PERMISSION_MANAGEMENT 부여 → AccessDeniedException")
    void grant_staff_permissionManagement_denied() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThatThrownBy(() ->
                service.grantPermission("STAFF",
                        AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(rolePermissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("STAFF + USER_ROLE_MANAGEMENT 부여 → AccessDeniedException")
    void grant_staff_userRoleManagement_denied() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThatThrownBy(() ->
                service.grantPermission("STAFF",
                        AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(rolePermissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("revokePermissionIfPresent — 오버라이드 없음 → false · DB 미저장")
    void revokeIfPresent_missing_returnsFalse_noSave() {
        TenantContextHolder.setTenantId(TENANT_A);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(GRANTABLE)))
                .thenReturn(Optional.empty());

        assertThat(service.revokePermissionIfPresent("STAFF", GRANTABLE)).isFalse();
        verify(rolePermissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("revokePermissionIfPresent — 오버라이드 있음 → 비활성 저장")
    void revokeIfPresent_existing_deactivates() {
        TenantContextHolder.setTenantId(TENANT_A);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(GRANTABLE)))
                .thenReturn(Optional.of(RolePermission.grant(TENANT_A, "STAFF", GRANTABLE, "1")));
        when(rolePermissionRepository.save(any(RolePermission.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.revokePermissionIfPresent("STAFF", GRANTABLE)).isTrue();
        ArgumentCaptor<RolePermission> captor = ArgumentCaptor.forClass(RolePermission.class);
        verify(rolePermissionRepository).save(captor.capture());
        assertThat(captor.getValue().getIsActive()).isFalse();
    }

    @Test
    @DisplayName("STAFF + MAPPING_MANAGE 부여 → tenant 오버라이드 저장, 판정 true")
    void grant_staff_grantable_persistsTenantOverride() {
        TenantContextHolder.setTenantId(TENANT_A);
        when(permissionRepository.existsByPermissionCode(GRANTABLE)).thenReturn(true);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(GRANTABLE)))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(RolePermission.grant(TENANT_A, "STAFF", GRANTABLE, "1")));
        when(rolePermissionRepository.save(any(RolePermission.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.grantPermission("STAFF", GRANTABLE, "1")).isTrue();

        ArgumentCaptor<RolePermission> captor = ArgumentCaptor.forClass(RolePermission.class);
        verify(rolePermissionRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT_A);
        assertThat(captor.getValue().getRoleName()).isEqualTo("STAFF");
        assertThat(captor.getValue().getPermissionCode()).isEqualTo(GRANTABLE);
        assertThat(captor.getValue().getIsActive()).isTrue();

        assertThat(service.hasPermission(staff(TENANT_A), GRANTABLE)).isTrue();
    }

    @Test
    @DisplayName("회수 후 동일 테넌트 판정 false · 다른 테넌트 미영향")
    void revoke_thenHasPermissionFalse_otherTenantUnaffected() {
        TenantContextHolder.setTenantId(TENANT_A);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(GRANTABLE)))
                .thenReturn(Optional.of(RolePermission.grant(TENANT_A, "STAFF", GRANTABLE, "1")));
        when(rolePermissionRepository.save(any(RolePermission.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.revokePermission("STAFF", GRANTABLE)).isTrue();

        ArgumentCaptor<RolePermission> captor = ArgumentCaptor.forClass(RolePermission.class);
        verify(rolePermissionRepository).save(captor.capture());
        assertThat(captor.getValue().getTenantId()).isEqualTo(TENANT_A);
        assertThat(captor.getValue().getIsActive()).isFalse();

        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(GRANTABLE)))
                .thenReturn(Optional.of(captor.getValue()));
        assertThat(service.hasPermission(staff(TENANT_A), GRANTABLE)).isFalse();

        TenantContextHolder.setTenantId(TENANT_B);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_B), eq("STAFF"), eq(GRANTABLE)))
                .thenReturn(Optional.empty());
        when(rolePermissionRepository.findBaselineByRoleNameAndPermissionCode(
                        eq("STAFF"), eq(GRANTABLE)))
                .thenReturn(Optional.empty());
        assertThat(service.hasPermission(staff(TENANT_B), GRANTABLE)).isFalse();
    }

    @Test
    @DisplayName("STAFF ErpRestricted 회수는 허용(오부여 정리)")
    void revoke_staff_erpAccess_allowed() {
        TenantContextHolder.setTenantId(TENANT_A);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(ErpRestrictedPermissions.ERP_ACCESS)))
                .thenReturn(Optional.of(RolePermission.grant(
                        TENANT_A, "STAFF", ErpRestrictedPermissions.ERP_ACCESS, "1")));
        when(rolePermissionRepository.save(any(RolePermission.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.revokePermission("STAFF", ErpRestrictedPermissions.ERP_ACCESS))
                .isTrue();
        verify(rolePermissionRepository).save(any(RolePermission.class));
    }

    @Test
    @DisplayName("tenant 없으면 grant → IllegalStateException")
    void grant_withoutTenant_throws() {
        TenantContextHolder.clear();
        when(permissionRepository.existsByPermissionCode(GRANTABLE)).thenReturn(true);

        assertThatThrownBy(() -> service.grantPermission("STAFF", GRANTABLE, "1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("tenantId");
    }

    private static User staff(String tenantId) {
        User user = new User();
        user.setId(42L);
        user.setUserId("staff-user");
        user.setRole(UserRole.STAFF);
        user.setTenantId(tenantId);
        return user;
    }
}
