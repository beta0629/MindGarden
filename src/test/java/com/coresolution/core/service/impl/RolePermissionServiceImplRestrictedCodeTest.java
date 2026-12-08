package com.coresolution.core.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.domain.TenantRole;
import com.coresolution.core.dto.RolePermissionRequest;
import com.coresolution.core.repository.RolePermissionRepository;
import com.coresolution.core.repository.TenantRoleRepository;
import com.coresolution.core.security.TenantAccessControlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/**
 * 테넌트 역할 add/updatePermission — ErpRestricted/AdminOnly 코드 거부.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RolePermissionServiceImpl — 제한 코드 부여 거부")
class RolePermissionServiceImplRestrictedCodeTest {

    private static final String TENANT = "tenant-restricted-add";
    private static final String ROLE_ID = "role-staff-local";

    @Mock
    private RolePermissionRepository permissionRepository;
    @Mock
    private TenantRoleRepository tenantRoleRepository;
    @Mock
    private TenantAccessControlService accessControlService;
    @Mock
    private DynamicPermissionService dynamicPermissionService;

    private RolePermissionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new RolePermissionServiceImpl(
                permissionRepository, tenantRoleRepository, accessControlService,
                dynamicPermissionService);
    }

    @Test
    @DisplayName("addPermission ERP_ACCESS → AccessDeniedException · DB 미저장")
    void addPermission_erpAccess_denied() {
        stubRolePresent();
        RolePermissionRequest request = RolePermissionRequest.builder()
                .permissionCode(ErpRestrictedPermissions.ERP_ACCESS)
                .scope("TENANT")
                .build();

        assertThatThrownBy(() -> service.addPermission(TENANT, ROLE_ID, request, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(permissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("addPermission PERMISSION_MANAGEMENT → AccessDeniedException")
    void addPermission_permissionManagement_denied() {
        stubRolePresent();
        RolePermissionRequest request = RolePermissionRequest.builder()
                .permissionCode(AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT)
                .scope("TENANT")
                .build();

        assertThatThrownBy(() -> service.addPermission(TENANT, ROLE_ID, request, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(permissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("addPermission USER_ROLE_MANAGEMENT → AccessDeniedException")
    void addPermission_userRoleManagement_denied() {
        stubRolePresent();
        RolePermissionRequest request = RolePermissionRequest.builder()
                .permissionCode(AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT)
                .scope("TENANT")
                .build();

        assertThatThrownBy(() -> service.addPermission(TENANT, ROLE_ID, request, "1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(permissionRepository, never()).save(any());
    }

    private void stubRolePresent() {
        doNothing().when(accessControlService).validateTenantAccess(TENANT);
        TenantRole role = TenantRole.builder()
                .tenantRoleId(ROLE_ID)
                .tenantId(TENANT)
                .nameKo("스태프")
                .isActive(true)
                .build();
        when(tenantRoleRepository.findByTenantRoleIdAndIsDeletedFalse(ROLE_ID))
                .thenReturn(Optional.of(role));
    }
}
