package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.PaymentSelfPermissions;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.constants.SecurityRoleConstants;
import com.coresolution.core.context.TenantContextHolder;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * {@link CatalogPermissionEvaluator} 단위 테스트 — Foundation PR(0).
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CatalogPermissionEvaluator — 카탈로그 hasPermission 판정")
class CatalogPermissionEvaluatorTest {

    private static final String TENANT_A = "tenant-foundation-a";
    private static final String TENANT_B = "tenant-foundation-b";

    @Mock
    private DynamicPermissionService dynamicPermissionService;

    @InjectMocks
    private CatalogPermissionEvaluator evaluator;

    @BeforeEach
    void setUpTenant() {
        TenantContextHolder.clear();
        TenantContextHolder.setTenantId(TENANT_A);
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("미인증 → false")
    void unauthenticated_false() {
        assertThat(evaluator.hasPermission(null, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();
    }

    @Test
    @DisplayName("익명 principal → false")
    void anonymousPrincipal_false() {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                "anonymousUser", null, List.of());
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();
    }

    @Test
    @DisplayName("ADMIN + ERP_ACCESS → true (DynamicPermissionService 미호출)")
    void admin_erpAccess_true() {
        Authentication auth = authOf(user(UserRole.ADMIN));
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isTrue();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("STAFF + ERP_ACCESS → false (DynamicPermissionService 미호출·DB 부여 우회 불가)")
    void staff_erpAccess_deniedEvenIfServiceWouldGrant() {
        User staff = user(UserRole.STAFF);
        Authentication auth = authOf(staff);
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();
        // 운영재무는 evaluator 단락 — 서비스/레포 부여와 무관
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("CONSULTANT + ERP_ACCESS → false")
    void consultant_erpAccess_denied() {
        Authentication auth = authOf(user(UserRole.CONSULTANT));
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("blank TenantContext + user.tenantId 있음 + ADMIN + ERP_ACCESS → false")
    void blankContext_userTenantSet_adminErpAccess_false() {
        TenantContextHolder.clear();
        User admin = user(UserRole.ADMIN);
        Authentication auth = authOf(admin);
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("TenantContext 있음 + user.tenantId blank/null + ADMIN + ERP_ACCESS → false")
    void contextSet_userTenantBlank_adminErpAccess_false() {
        User admin = user(UserRole.ADMIN);
        admin.setTenantId(null);
        Authentication auth = authOf(admin);
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();

        admin.setTenantId("   ");
        assertThat(evaluator.hasPermission(authOf(admin), null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("blank context + blank user tenant + 비-money → false")
    void blankContext_blankUserTenant_nonMoney_false() {
        TenantContextHolder.clear();
        User staff = user(UserRole.STAFF);
        staff.setTenantId(null);

        Authentication auth = authOf(staff);
        assertThat(evaluator.hasPermission(auth, null, "USER_MANAGE")).isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("비-AdminOnly·비-Erp 권한은 DynamicPermissionService 위임")
    void nonRestricted_delegatesToDynamicPermissionService() {
        User staff = user(UserRole.STAFF);
        when(dynamicPermissionService.hasPermission(eq(staff), eq("MAPPING_MANAGE"))).thenReturn(true);

        Authentication auth = authOf(staff);
        assertThat(evaluator.hasPermission(auth, null, "MAPPING_MANAGE")).isTrue();
        verify(dynamicPermissionService).hasPermission(staff, "MAPPING_MANAGE");
    }

    @Test
    @DisplayName("hasPermission(null, 'ERP_ACCESS') 형태 — targetId 오버로드도 ADMIN 허용")
    void targetIdOverload_adminErpAccess_true() {
        Authentication auth = authOf(user(UserRole.ADMIN));
        assertThat(evaluator.hasPermission(auth, 1L, "RolePermission",
                ErpRestrictedPermissions.ERP_ACCESS)).isTrue();
    }

    @Test
    @DisplayName("ADMIN+상담 이중역할도 isAdmin 경로로 ERP_ACCESS 허용")
    void dualRoleAdminCounselor_erpAccess_true() {
        User admin = user(UserRole.ADMIN);
        admin.setCounselingEnabled(true);
        Authentication auth = authOf(admin);
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isTrue();
    }

    @Test
    @DisplayName("User 미해결 + ROLE_ADMIN + ErpRestricted → false (authority fallback 제거)")
    void missingUser_roleAdmin_erpRestricted_false() {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                "admin@example.com",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.REFUND_MANAGE))
                .isFalse();
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.SALARY_MANAGE))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("User 미해결 + ROLE_CLIENT + ErpRestricted → false (fail-closed)")
    void missingUser_nonAdmin_erpRestricted_false() {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                "client@example.com",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_CLIENT")));
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.REFUND_MANAGE))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("User 미해결 + ROLE_ADMIN + 비-money → false")
    void missingUser_roleAdmin_nonMoney_false() {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                "admin@example.com",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        assertThat(evaluator.hasPermission(auth, null, "USER_MANAGE")).isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("cross-tenant: TenantContext≠User.tenantId → ErpRestricted false")
    void crossTenant_erpRestricted_false() {
        TenantContextHolder.setTenantId(TENANT_B);
        User admin = user(UserRole.ADMIN); // TENANT_A
        Authentication auth = authOf(admin);
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("cross-tenant: TenantContext≠User.tenantId → PAYMENT_VIEW_OWN false")
    void crossTenant_paymentViewOwn_false() {
        TenantContextHolder.setTenantId(TENANT_B);
        User client = user(UserRole.CLIENT);
        Authentication auth = authOf(client);
        assertThat(evaluator.hasPermission(auth, null, PaymentSelfPermissions.PAYMENT_VIEW_OWN))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("same-tenant ADMIN + ErpRestricted → true")
    void sameTenant_admin_erpRestricted_true() {
        Authentication auth = authOf(user(UserRole.ADMIN));
        assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.SALARY_MANAGE))
                .isTrue();
    }

    @Test
    @DisplayName("ADMIN(no ROLE_OPS) + OPS_SYSTEM_CONFIG → false (OpsExclusive · isAdmin 아님)")
    void admin_opsSystemConfig_false_withoutOpsAuthority() {
        Authentication auth = authOf(user(UserRole.ADMIN));
        assertThat(evaluator.hasPermission(auth, null, OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("ROLE_OPS + OPS_SYSTEM_CONFIG → true (DPS 미호출)")
    void ops_opsSystemConfig_true_withoutDps() {
        Authentication auth = authOps(user(UserRole.ADMIN));
        assertThat(evaluator.hasPermission(auth, null, OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                .isTrue();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("STAFF + OPS_SYSTEM_CONFIG → false even if DPS would grant")
    void staff_opsSystemConfig_false_ignoresDpsGrant() {
        User staff = user(UserRole.STAFF);
        Authentication auth = authOf(staff);
        assertThat(evaluator.hasPermission(auth, null, OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                .isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
        when(dynamicPermissionService.hasPermission(eq(staff), eq("MAPPING_MANAGE"))).thenReturn(true);
        assertThat(evaluator.hasPermission(auth, null, "MAPPING_MANAGE")).isTrue();
        verify(dynamicPermissionService).hasPermission(staff, "MAPPING_MANAGE");
    }

    @Test
    @DisplayName("CLIENT/CONSULTANT + OPS_SYSTEM_CONFIG → false")
    void nonAdmin_opsSystemConfig_false() {
        assertThat(evaluator.hasPermission(authOf(user(UserRole.CLIENT)), null,
                OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG)).isFalse();
        assertThat(evaluator.hasPermission(authOf(user(UserRole.CONSULTANT)), null,
                OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG)).isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("STAFF + PERMISSION_MANAGEMENT → false even if DPS would grant (권한관리 AdminOnly)")
    void staff_permissionManagement_false_ignoresDpsGrant() {
        User staff = user(UserRole.STAFF);
        Authentication auth = authOf(staff);
        assertThat(evaluator.hasPermission(auth, null,
                AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT)).isFalse();
        assertThat(evaluator.hasPermission(auth, null,
                AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT)).isFalse();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    @Test
    @DisplayName("ADMIN + PERMISSION_MANAGEMENT/USER_ROLE_MANAGEMENT → true (DPS 미호출)")
    void admin_permissionManagement_true_withoutDps() {
        Authentication auth = authOf(user(UserRole.ADMIN));
        assertThat(evaluator.hasPermission(auth, null,
                AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT)).isTrue();
        assertThat(evaluator.hasPermission(auth, null,
                AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT)).isTrue();
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
    }

    private static User user(UserRole role) {
        User user = new User();
        user.setUserId("catalog-eval-" + role.name().toLowerCase());
        user.setEmail(role.name().toLowerCase() + "@example.com");
        user.setName(role.name());
        user.setPassword("encoded-password-1234");
        user.setRole(role);
        user.setTenantId(TENANT_A);
        return user;
    }

    private static Authentication authOf(User user) {
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                user.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
        token.setDetails(user);
        return token;
    }

    private static Authentication authOps(User user) {
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                user.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority(SecurityRoleConstants.ROLE_OPS)));
        token.setDetails(user);
        return token;
    }
}
