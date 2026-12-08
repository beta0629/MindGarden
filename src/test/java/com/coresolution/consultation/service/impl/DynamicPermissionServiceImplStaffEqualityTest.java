package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.coresolution.core.context.TenantContextHolder;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.Environment;

/**
 * {@link DynamicPermissionServiceImpl} STAFF 동적 권한 SSOT 검증.
 *
 * <p>STAFF 비-ERP 자동 허용을 제거하고 DB {@code role_permissions} 조회로 판정한다.
 * ErpRestricted 는 DB 시드와 무관 fail-closed. 조회는 테넌트 스코프.</p>
 *
 * @author MindGarden
 * @since 2026-06-03
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DynamicPermissionServiceImpl — STAFF 동적 권한 SSOT (ERP fail-closed)")
class DynamicPermissionServiceImplStaffEqualityTest {

    private static final String TENANT_ID = "tenant-staff-equality";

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

    @BeforeEach
    void setTenant() {
        TenantContextHolder.clear();
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    private User staff() {
        User user = new User();
        user.setUserId("staff-equality");
        user.setEmail("staff-equality@example.com");
        user.setName("스태프");
        user.setPassword("encoded-password-1234");
        user.setRole(UserRole.STAFF);
        user.setTenantId(TENANT_ID);
        return user;
    }

    private void stubStaffPermission(String permissionCode, boolean granted) {
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_ID), eq("STAFF"), eq(permissionCode)))
                .thenReturn(granted
                        ? Optional.of(RolePermission.grant(TENANT_ID, "STAFF", permissionCode, "t"))
                        : Optional.empty());
        if (!granted) {
            when(rolePermissionRepository.findBaselineByRoleNameAndPermissionCode(
                            eq("STAFF"), eq(permissionCode)))
                    .thenReturn(Optional.empty());
        }
    }

    @Test
    @DisplayName("STAFF + USER_MANAGE 미부여 → false")
    void staffUserManage_falseWithoutDbGrant() {
        stubStaffPermission("USER_MANAGE", false);
        assertThat(service.hasPermission(staff(), "USER_MANAGE")).isFalse();
    }

    @Test
    @DisplayName("STAFF + USER_MANAGE DB 부여 → true")
    void staffUserManage_trueWithDbGrant() {
        stubStaffPermission("USER_MANAGE", true);
        assertThat(service.hasPermission(staff(), "USER_MANAGE")).isTrue();
    }

    @Test
    @DisplayName("STAFF + MAPPING_MANAGE 미부여 → false")
    void staffMappingManage_falseWithoutDbGrant() {
        stubStaffPermission("MAPPING_MANAGE", false);
        assertThat(service.hasPermission(staff(), "MAPPING_MANAGE")).isFalse();
    }

    @Test
    @DisplayName("STAFF + MAPPING_MANAGE DB 부여 → true")
    void staffMappingManage_trueWithDbGrant() {
        stubStaffPermission("MAPPING_MANAGE", true);
        assertThat(service.hasPermission(staff(), "MAPPING_MANAGE")).isTrue();
    }

    @Test
    @DisplayName("STAFF + SCHEDULE_MANAGE 미부여 → false")
    void staffScheduleManage_falseWithoutDbGrant() {
        stubStaffPermission("SCHEDULE_MANAGE", false);
        assertThat(service.hasPermission(staff(), "SCHEDULE_MANAGE")).isFalse();
    }

    @Test
    @DisplayName("STAFF + ERP_ACCESS — fail-closed (DB 조회 없음)")
    void staffErpAccess_failClosed() {
        assertThat(service.hasPermission(staff(), "ERP_ACCESS")).isFalse();
        verify(rolePermissionRepository, never())
                .findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_ID), eq("STAFF"), eq("ERP_ACCESS"));
        verify(rolePermissionRepository, never())
                .findByRoleNameAndPermissionCodeAndIsActiveTrue(eq("STAFF"), eq("ERP_ACCESS"));
    }

    @Test
    @DisplayName("STAFF + FINANCIAL_VIEW — fail-closed")
    void staffFinancialView_false() {
        assertThat(service.hasPermission(staff(), "FINANCIAL_VIEW")).isFalse();
    }

    @Test
    @DisplayName("STAFF + INTEGRATED_FINANCE_VIEW — fail-closed")
    void staffIntegratedFinanceView_false() {
        assertThat(service.hasPermission(staff(), "INTEGRATED_FINANCE_VIEW")).isFalse();
    }

    @Test
    @DisplayName("STAFF + SALARY_MANAGE — fail-closed")
    void staffSalaryManage_failClosed() {
        assertThat(service.hasPermission(staff(), "SALARY_MANAGE")).isFalse();
        verify(rolePermissionRepository, never())
                .findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_ID), eq("STAFF"), eq("SALARY_MANAGE"));
    }

    @Test
    @DisplayName("STAFF + REFUND_MANAGE — fail-closed")
    void staffRefundManage_failClosed() {
        assertThat(service.hasPermission(staff(), "REFUND_MANAGE")).isFalse();
    }

    @Test
    @DisplayName("ADMIN 역할명 + ERP_ACCESS — 단락 통과(회귀)")
    void adminRoleName_erpAccess_true() {
        assertThat(service.hasPermission("ADMIN", "ERP_ACCESS")).isTrue();
    }

    @Test
    @DisplayName("STAFF 역할명 + MAPPING_MANAGE DB 부여 → true")
    void staffRoleName_mappingManage_trueWithDb() {
        stubStaffPermission("MAPPING_MANAGE", true);
        assertThat(service.hasPermission("STAFF", "MAPPING_MANAGE")).isTrue();
    }

    @Test
    @DisplayName("STAFF 역할명 + MAPPING_MANAGE 미부여 → false")
    void staffRoleName_mappingManage_falseWithoutDb() {
        stubStaffPermission("MAPPING_MANAGE", false);
        assertThat(service.hasPermission("STAFF", "MAPPING_MANAGE")).isFalse();
    }

    @Test
    @DisplayName("STAFF 역할명 + ERP_ACCESS — fail-closed")
    void staffRoleName_erpAccess_failClosed() {
        assertThat(service.hasPermission("STAFF", "ERP_ACCESS")).isFalse();
        verify(rolePermissionRepository, never())
                .findByTenantIdAndRoleNameAndPermissionCode(
                        eq(TENANT_ID), eq("STAFF"), eq("ERP_ACCESS"));
    }
}
