package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.RolePermission;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.LegacyRolePermissionRepository;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.consultation.security.PermissionCacheKeySupport;
import com.coresolution.core.context.TenantContextHolder;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.Environment;

/**
 * {@link DynamicPermissionServiceImpl} 테넌트 격리·캐시 키 검증.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DynamicPermissionServiceImpl — 테넌트 격리")
class DynamicPermissionServiceImplTenantIsolationTest {

    private static final String TENANT_A = "tenant-iso-a";
    private static final String TENANT_B = "tenant-iso-b";
    private static final String PERMISSION = "MAPPING_MANAGE";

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
    @DisplayName("tenant A 부여가 tenant B 판정에 영향 없음")
    void tenantAGrant_doesNotAffectTenantB() {
        RolePermission grantA = RolePermission.grant(TENANT_A, "STAFF", PERMISSION, "admin");

        TenantContextHolder.setTenantId(TENANT_A);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(PERMISSION)))
                .thenReturn(Optional.of(grantA));
        assertThat(service.hasPermission(staff(TENANT_A), PERMISSION)).isTrue();

        TenantContextHolder.setTenantId(TENANT_B);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_B), eq("STAFF"), eq(PERMISSION)))
                .thenReturn(Optional.empty());
        when(rolePermissionRepository.findBaselineByRoleNameAndPermissionCode(
                        eq("STAFF"), eq(PERMISSION)))
                .thenReturn(Optional.empty());
        assertThat(service.hasPermission(staff(TENANT_B), PERMISSION)).isFalse();

        verify(rolePermissionRepository, never())
                .findByRoleNameAndPermissionCodeAndIsActiveTrue(eq("STAFF"), eq(PERMISSION));
    }

    @Test
    @DisplayName("캐시 키에 tenantId 포함")
    void cacheKey_includesTenantId() {
        TenantContextHolder.setTenantId(TENANT_A);
        assertThat(PermissionCacheKeySupport.userPermissionKey("STAFF", PERMISSION))
                .isEqualTo(TENANT_A + "_STAFF_" + PERMISSION);

        TenantContextHolder.setTenantId(TENANT_B);
        assertThat(PermissionCacheKeySupport.userPermissionKey("STAFF", PERMISSION))
                .isEqualTo(TENANT_B + "_STAFF_" + PERMISSION);
        assertThat(PermissionCacheKeySupport.rolePermissionsKey("STAFF"))
                .isEqualTo(TENANT_B + "_STAFF");
    }

    @Test
    @DisplayName("TenantContext 없고 user.tenantId 도 없으면 fail-closed")
    void missingTenant_failClosed() {
        TenantContextHolder.clear();
        User staff = staff(null);
        assertThat(service.hasPermission(staff, PERMISSION)).isFalse();
        verify(rolePermissionRepository, never())
                .findByTenantIdAndRoleNameAndPermissionCode(any(), any(), any());
    }

    @Test
    @DisplayName("테넌트 오버라이드 비활성 → 베이스라인 폴백 없이 false")
    void tenantOverrideInactive_noBaselineFallback() {
        RolePermission inactiveOverride = RolePermission.builder()
                .tenantId(TENANT_A)
                .roleName("STAFF")
                .permissionCode(PERMISSION)
                .isActive(false)
                .build();
        RolePermission baselineActive = RolePermission.grant(null, "STAFF", PERMISSION, "seed");

        TenantContextHolder.setTenantId(TENANT_A);
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_A), eq("STAFF"), eq(PERMISSION)))
                .thenReturn(Optional.of(inactiveOverride));

        assertThat(service.hasPermission(staff(TENANT_A), PERMISSION)).isFalse();
        verify(rolePermissionRepository, never())
                .findBaselineByRoleNameAndPermissionCode(eq("STAFF"), eq(PERMISSION));
        assertThat(baselineActive.getIsActive()).isTrue();
    }

    private static User staff(String tenantId) {
        User user = new User();
        user.setUserId("staff-iso");
        user.setEmail("staff-iso@example.com");
        user.setName("스태프");
        user.setPassword("encoded-password-1234");
        user.setRole(UserRole.STAFF);
        user.setTenantId(tenantId);
        return user;
    }
}
