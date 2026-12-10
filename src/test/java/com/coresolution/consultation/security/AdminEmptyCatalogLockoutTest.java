package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.PaymentSelfPermissions;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.core.constants.SecurityRoleConstants;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.LegacyRolePermissionRepository;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.impl.DynamicPermissionServiceImpl;
import com.coresolution.core.context.TenantContextHolder;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * D-1 시드 유실(empty catalog / missing role_permissions) 시 ADMIN 잠금 방지 증명.
 *
 * <p>운영재무({@link ErpRestrictedPermissions})는 evaluator 단 {@link com.coresolution.consultation.util.AdminRoleUtils}
 * 단락으로 DB 없이 허용. 비-ErpRestricted(예: {@code PAYMENT_VIEW_OWN})는 DPS 위임이며,
 * {@link DynamicPermissionServiceImpl} 의 isAdmin 단락이 empty repo 에서도 true 를 보장한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("ADMIN empty-catalog lockout 방지 (D-1 시드 유실 시나리오)")
class AdminEmptyCatalogLockoutTest {

    private static final String TENANT_ID = "tenant-admin-lockout";

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("CatalogPermissionEvaluator — DPS always-false(empty catalog 시뮬레이션)")
    class EvaluatorLayer {

        @Mock
        private DynamicPermissionService dynamicPermissionService;

        @InjectMocks
        private CatalogPermissionEvaluator evaluator;

        @BeforeEach
        void setUp() {
            TenantContextHolder.clear();
            TenantContextHolder.setTenantId(TENANT_ID);
            // empty catalog / missing seed: DPS 가 항상 false 라고 가정
            // ErpRestricted 단락 테스트는 DPS 를 호출하지 않으므로 lenient
            lenient().when(dynamicPermissionService.hasPermission(any(User.class), anyString()))
                    .thenReturn(false);
        }

        @AfterEach
        void tearDown() {
            TenantContextHolder.clear();
        }

        @Test
        @DisplayName("ADMIN + ErpRestricted(ERP_ACCESS/SALARY_MANAGE/FINANCIAL_MANAGE) → true (DPS 미호출)")
        void admin_erpRestricted_true_withoutDps() {
            Authentication auth = authOf(user(UserRole.ADMIN));

            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                    .isTrue();
            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.SALARY_MANAGE))
                    .isTrue();
            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.FINANCIAL_MANAGE))
                    .isTrue();

            verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
        }

        @Test
        @DisplayName("STAFF + ErpRestricted → false (DPS 미호출·fail-closed)")
        void staff_erpRestricted_false() {
            Authentication auth = authOf(user(UserRole.STAFF));

            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                    .isFalse();
            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.SALARY_MANAGE))
                    .isFalse();
            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.FINANCIAL_MANAGE))
                    .isFalse();

            verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
        }

        @Test
        @DisplayName("ADMIN(no ROLE_OPS) + OPS_SYSTEM_CONFIG → false (OpsExclusive)")
        void admin_opsSystemConfig_false_withoutOpsAuthority() {
            Authentication auth = authOf(user(UserRole.ADMIN));
            assertThat(evaluator.hasPermission(auth, null, OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                    .isFalse();
            verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
        }

        @Test
        @DisplayName("ROLE_OPS + OPS_SYSTEM_CONFIG → true (DPS 미호출)")
        void ops_opsSystemConfig_true_withoutDps() {
            User admin = user(UserRole.ADMIN);
            UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                    admin.getEmail(),
                    null,
                    List.of(new SimpleGrantedAuthority(SecurityRoleConstants.ROLE_OPS)));
            token.setDetails(admin);
            assertThat(evaluator.hasPermission(token, null, OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                    .isTrue();
            verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
        }

        @Test
        @DisplayName("STAFF + OPS_SYSTEM_CONFIG + DPS stub true → false (OpsExclusive 단락)")
        void staff_opsSystemConfig_false_evenIfDpsWouldGrant() {
            User staff = user(UserRole.STAFF);
            lenient().when(dynamicPermissionService.hasPermission(staff,
                    OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG)).thenReturn(true);

            Authentication auth = authOf(staff);
            assertThat(evaluator.hasPermission(auth, null, OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                    .isFalse();
            verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
        }

        @Test
        @DisplayName("STAFF + PERMISSION_MANAGEMENT/USER_ROLE_MANAGEMENT + DPS stub true → false")
        void staff_permissionManagement_false_evenIfDpsWouldGrant() {
            User staff = user(UserRole.STAFF);
            lenient().when(dynamicPermissionService.hasPermission(staff,
                    AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT)).thenReturn(true);
            lenient().when(dynamicPermissionService.hasPermission(staff,
                    AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT)).thenReturn(true);

            Authentication auth = authOf(staff);
            assertThat(evaluator.hasPermission(auth, null,
                    AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT)).isFalse();
            assertThat(evaluator.hasPermission(auth, null,
                    AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT)).isFalse();
            verify(dynamicPermissionService, never()).hasPermission(any(User.class), any());
        }

        @Test
        @DisplayName("STAFF + PAYMENT_VIEW_OWN + DPS false → false")
        void staff_paymentViewOwn_falseWhenDpsFalse() {
            User staff = user(UserRole.STAFF);
            Authentication auth = authOf(staff);

            assertThat(evaluator.hasPermission(auth, null, PaymentSelfPermissions.PAYMENT_VIEW_OWN))
                    .isFalse();
            verify(dynamicPermissionService).hasPermission(staff, PaymentSelfPermissions.PAYMENT_VIEW_OWN);
        }

        @Test
        @DisplayName("ADMIN + PAYMENT_VIEW_OWN + DPS stub false → false (비-ErpRestricted는 DPS 의존·Impl 단락 필요)")
        void admin_paymentViewOwn_dependsOnDpsIsAdminPath() {
            User admin = user(UserRole.ADMIN);
            Authentication auth = authOf(admin);

            // evaluator 단에서는 비-ErpRestricted 를 DPS 에 위임. stub 이 false 면 false.
            // 실제 empty-catalog 허용은 DynamicPermissionServiceImpl.isAdmin 단락이 담당.
            assertThat(evaluator.hasPermission(auth, null, PaymentSelfPermissions.PAYMENT_VIEW_OWN))
                    .isFalse();
            verify(dynamicPermissionService).hasPermission(admin, PaymentSelfPermissions.PAYMENT_VIEW_OWN);
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("DynamicPermissionServiceImpl — empty role_permissions repo")
    class DynamicPermissionServiceLayer {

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
        void setUp() {
            TenantContextHolder.clear();
            TenantContextHolder.setTenantId(TENANT_ID);
            stubEmptyRolePermissions();
        }

        @AfterEach
        void tearDown() {
            TenantContextHolder.clear();
        }

        /**
         * tenant/baseline 모든 조회 empty — D-1 시드 유실 시뮬레이션.
         * ADMIN isAdmin 단락은 repo 를 호출하지 않으므로 lenient.
         */
        private void stubEmptyRolePermissions() {
            lenient().when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                            anyString(), anyString(), anyString()))
                    .thenReturn(Optional.empty());
            lenient().when(rolePermissionRepository.findBaselineByRoleNameAndPermissionCode(
                            anyString(), anyString()))
                    .thenReturn(Optional.empty());
            lenient().when(rolePermissionRepository.findBaselineByRoleNameAndIsActiveTrue(anyString()))
                    .thenReturn(Collections.emptyList());
            lenient().when(rolePermissionRepository.findByTenantIdAndRoleName(anyString(), anyString()))
                    .thenReturn(Collections.emptyList());
        }

        @Test
        @DisplayName("ADMIN + ERP_ACCESS — empty repo 여도 true (isAdmin 단락, DB 미조회)")
        void admin_erpAccess_trueWithoutDbRows() {
            User admin = user(UserRole.ADMIN);
            assertThat(service.hasPermission(admin, ErpRestrictedPermissions.ERP_ACCESS)).isTrue();
            verify(rolePermissionRepository, never())
                    .findByTenantIdAndRoleNameAndPermissionCode(anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("ADMIN + PAYMENT_VIEW_OWN — empty repo 여도 true (isAdmin 단락)")
        void admin_paymentViewOwn_trueWithoutDbRows() {
            User admin = user(UserRole.ADMIN);
            assertThat(service.hasPermission(admin, PaymentSelfPermissions.PAYMENT_VIEW_OWN)).isTrue();
            verify(rolePermissionRepository, never())
                    .findByTenantIdAndRoleNameAndPermissionCode(anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("STAFF + ERP_ACCESS — empty repo → false (ErpRestricted fail-closed)")
        void staff_erpAccess_false() {
            assertThat(service.hasPermission(user(UserRole.STAFF), ErpRestrictedPermissions.ERP_ACCESS))
                    .isFalse();
        }

        @Test
        @DisplayName("STAFF + PAYMENT_VIEW_OWN — empty repo → false")
        void staff_paymentViewOwn_false() {
            assertThat(service.hasPermission(user(UserRole.STAFF),
                    PaymentSelfPermissions.PAYMENT_VIEW_OWN)).isFalse();
        }

        @Test
        @DisplayName("STAFF + USER_MANAGE — empty repo → false")
        void staff_userManage_false() {
            assertThat(service.hasPermission(user(UserRole.STAFF), "USER_MANAGE")).isFalse();
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("통합: Evaluator + 실제 DynamicPermissionServiceImpl(empty repo)")
    class EvaluatorWithRealDpsEmptyCatalog {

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
        private DynamicPermissionServiceImpl dynamicPermissionService;

        private CatalogPermissionEvaluator evaluator;

        @BeforeEach
        void setUp() {
            TenantContextHolder.clear();
            TenantContextHolder.setTenantId(TENANT_ID);
            evaluator = new CatalogPermissionEvaluator(dynamicPermissionService);

            lenient().when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                            anyString(), anyString(), anyString()))
                    .thenReturn(Optional.empty());
            lenient().when(rolePermissionRepository.findBaselineByRoleNameAndPermissionCode(
                            anyString(), anyString()))
                    .thenReturn(Optional.empty());
        }

        @AfterEach
        void tearDown() {
            TenantContextHolder.clear();
        }

        @Test
        @DisplayName("ADMIN + matching tenant + PAYMENT_VIEW_OWN → true (DPS isAdmin, empty catalog)")
        void admin_paymentViewOwn_trueViaDpsIsAdmin() {
            Authentication auth = authOf(user(UserRole.ADMIN));
            assertThat(evaluator.hasPermission(auth, null, PaymentSelfPermissions.PAYMENT_VIEW_OWN))
                    .isTrue();
        }

        @Test
        @DisplayName("ADMIN + matching tenant + ErpRestricted → true (evaluator 단락)")
        void admin_erpRestricted_trueViaEvaluatorShortCircuit() {
            Authentication auth = authOf(user(UserRole.ADMIN));
            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.ERP_ACCESS))
                    .isTrue();
            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.SALARY_MANAGE))
                    .isTrue();
            assertThat(evaluator.hasPermission(auth, null, ErpRestrictedPermissions.FINANCIAL_MANAGE))
                    .isTrue();
            verify(rolePermissionRepository, never())
                    .findByTenantIdAndRoleNameAndPermissionCode(anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("STAFF + PAYMENT_VIEW_OWN empty catalog → false")
        void staff_paymentViewOwn_false() {
            Authentication auth = authOf(user(UserRole.STAFF));
            assertThat(evaluator.hasPermission(auth, null, PaymentSelfPermissions.PAYMENT_VIEW_OWN))
                    .isFalse();
        }
    }

    private static User user(UserRole role) {
        User user = new User();
        user.setUserId("admin-lockout-" + role.name().toLowerCase());
        user.setEmail(role.name().toLowerCase() + "-lockout@example.com");
        user.setName(role.name());
        user.setPassword("encoded-password-1234");
        user.setRole(role);
        user.setTenantId(TENANT_ID);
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
}
