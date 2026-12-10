package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.LegacyRolePermissionRepository;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.Environment;
import org.springframework.security.access.AccessDeniedException;

/**
 * 비관리자(CONSULTANT/CLIENT/STAFF) ErpRestricted·AdminOnly 부여·판정 fail-closed.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DynamicPermissionServiceImpl — 비관리자 제한 코드 가드")
class DynamicPermissionServiceImplNonAdminRestrictedGuardTest {

    private static final String TENANT = "tenant-non-admin-guard";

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

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTANT", "CLIENT", "STAFF"})
    @DisplayName("grantPermission FINANCIAL_VIEW → AccessDenied · DB 미저장")
    void grant_financialView_denied(String roleName) {
        TenantContextHolder.setTenantId(TENANT);

        assertThatThrownBy(() ->
                service.grantPermission(roleName, ErpRestrictedPermissions.FINANCIAL_VIEW, "1"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("관리자가 아닌 역할에는");

        verify(rolePermissionRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTANT", "CLIENT", "STAFF"})
    @DisplayName("grantPermission USER_MANAGE/SYSTEM_CONFIGURATION/SYSTEM_NOTIFICATION_MANAGE → 403")
    void grant_newAdminOnly_denied(String roleName) {
        TenantContextHolder.setTenantId(TENANT);

        for (String code : List.of(
                AdminOnlyCatalogPermissions.USER_MANAGE,
                AdminOnlyCatalogPermissions.SYSTEM_CONFIGURATION,
                AdminOnlyCatalogPermissions.SYSTEM_NOTIFICATION_MANAGE)) {
            assertThatThrownBy(() -> service.grantPermission(roleName, code, "1"))
                    .isInstanceOf(AccessDeniedException.class);
        }
        verify(rolePermissionRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTANT", "CLIENT", "STAFF"})
    @DisplayName("setRolePermissions FINANCIAL_VIEW → AccessDenied · DB 미저장")
    void setRolePermissions_financialView_denied(String roleName) {
        TenantContextHolder.setTenantId(TENANT);

        assertThatThrownBy(() ->
                service.setRolePermissions(roleName,
                        List.of(ErpRestrictedPermissions.FINANCIAL_VIEW)))
                .isInstanceOf(AccessDeniedException.class);

        verify(rolePermissionRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTANT", "CLIENT", "STAFF"})
    @DisplayName("hasPermission(User, FINANCIAL_VIEW) → false (DB 미조회)")
    void hasPermission_user_financialView_false(String roleName) {
        TenantContextHolder.setTenantId(TENANT);
        User user = user(UserRole.valueOf(roleName));

        assertThat(service.hasPermission(user, ErpRestrictedPermissions.FINANCIAL_VIEW)).isFalse();
        verify(rolePermissionRepository, never())
                .findByTenantIdAndRoleNameAndPermissionCode(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTANT", "CLIENT", "STAFF"})
    @DisplayName("hasPermission(roleName, FINANCIAL_VIEW) → false")
    void hasPermission_roleName_financialView_false(String roleName) {
        TenantContextHolder.setTenantId(TENANT);

        assertThat(service.hasPermission(roleName, ErpRestrictedPermissions.FINANCIAL_VIEW))
                .isFalse();
    }

    private static User user(UserRole role) {
        User user = new User();
        user.setId(10L + role.ordinal());
        user.setUserId("non-admin-" + role.name().toLowerCase());
        user.setRole(role);
        user.setTenantId(TENANT);
        return user;
    }
}
