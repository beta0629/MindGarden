package com.coresolution.core.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.domain.TenantRole;
import com.coresolution.core.dto.RolePermissionRequest;
import com.coresolution.core.repository.RolePermissionRepository;
import com.coresolution.core.repository.TenantRoleRepository;
import com.coresolution.core.security.TenantAccessControlService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 교차 테넌트 역할/권한 조회 fail-closed — {@link EntityNotFoundException}(404).
 *
 * <p>TenantContext ≠ requested tenantId 는 {@link TenantAccessControlService} 의
 * AccessDeniedException(403). 본 테스트는 컨텍스트 일치 후, 역할·권한이 타 테넌트 소속일 때
 * 존재 누설 없이 404 로 닫는지 검증한다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RolePermissionServiceImpl — 교차 테넌트 fail-closed")
class RolePermissionServiceImplCrossTenantTest {

    private static final String TENANT_A = "tenant-a";
    private static final String TENANT_B = "tenant-b";
    private static final String ROLE_OF_B = "role-belongs-to-b";
    private static final long PERMISSION_OF_B = 99L;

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
    @DisplayName("getPermissions — tenant-A 요청 + tenant-B 역할 → EntityNotFoundException")
    void getPermissions_crossTenantRole_throwsEntityNotFound() {
        doNothing().when(accessControlService).validateTenantAccess(TENANT_A);
        when(tenantRoleRepository.findByTenantRoleIdAndIsDeletedFalse(ROLE_OF_B))
                .thenReturn(Optional.of(roleOfTenant(ROLE_OF_B, TENANT_B)));

        assertThatThrownBy(() -> service.getPermissions(TENANT_A, ROLE_OF_B))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining(ROLE_OF_B);

        verify(accessControlService).validateTenantAccess(TENANT_A);
    }

    @Test
    @DisplayName("addPermission — tenant-A 요청 + tenant-B 역할 → EntityNotFoundException")
    void addPermission_crossTenantRole_throwsEntityNotFound() {
        doNothing().when(accessControlService).validateTenantAccess(TENANT_A);
        when(tenantRoleRepository.findByTenantRoleIdAndIsDeletedFalse(ROLE_OF_B))
                .thenReturn(Optional.of(roleOfTenant(ROLE_OF_B, TENANT_B)));

        RolePermissionRequest request = RolePermissionRequest.builder()
                .permissionCode("USER_MANAGE")
                .scope("TENANT")
                .build();

        assertThatThrownBy(() -> service.addPermission(TENANT_A, ROLE_OF_B, request, "tester"))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining(ROLE_OF_B);

        verify(accessControlService).validateTenantAccess(TENANT_A);
    }

    @Test
    @DisplayName("getPermissions — 역할 미존재도 EntityNotFoundException (교차와 동일)")
    void getPermissions_missingRole_throwsEntityNotFound() {
        doNothing().when(accessControlService).validateTenantAccess(TENANT_A);
        when(tenantRoleRepository.findByTenantRoleIdAndIsDeletedFalse(ROLE_OF_B))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getPermissions(TENANT_A, ROLE_OF_B))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    @DisplayName("updatePermission — findByIdAndTenantId empty → EntityNotFoundException")
    void updatePermission_permissionNotInTenant_throwsEntityNotFound() {
        doNothing().when(accessControlService).validateTenantAccess(TENANT_A);
        when(permissionRepository.findByIdAndTenantId(PERMISSION_OF_B, TENANT_A))
                .thenReturn(Optional.empty());

        RolePermissionRequest request = RolePermissionRequest.builder()
                .permissionCode("USER_MANAGE")
                .scope("TENANT")
                .build();

        assertThatThrownBy(() ->
                        service.updatePermission(TENANT_A, PERMISSION_OF_B, request, "tester"))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining(String.valueOf(PERMISSION_OF_B));
    }

    @Test
    @DisplayName("removePermission — findByIdAndTenantId empty → EntityNotFoundException")
    void removePermission_permissionNotInTenant_throwsEntityNotFound() {
        doNothing().when(accessControlService).validateTenantAccess(TENANT_A);
        when(permissionRepository.findByIdAndTenantId(PERMISSION_OF_B, TENANT_A))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                        service.removePermission(TENANT_A, PERMISSION_OF_B, "tester"))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining(String.valueOf(PERMISSION_OF_B));
    }

    private static TenantRole roleOfTenant(String tenantRoleId, String tenantId) {
        return TenantRole.builder()
                .tenantRoleId(tenantRoleId)
                .tenantId(tenantId)
                .nameKo("타테넌트역할")
                .isActive(true)
                .build();
    }
}
