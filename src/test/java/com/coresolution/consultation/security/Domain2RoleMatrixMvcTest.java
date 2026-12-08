package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.List;
import java.util.stream.Stream;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.security.Domain2AuthzMvcTestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Domain-2 역할×엔드포인트 MockMvc 매트릭스.
 *
 * <p>미인증 401 · CLIENT/CONSULTANT/STAFF 403 · ADMIN 비(401/403).
 * STAFF 단일 권한 grant/revoke 는 서비스 강제(거부 감사)라 실 컨트롤러로
 * {@code TenantStaffPermissionGrantRevokeMvcTest} 에서 검증한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = Domain2AuthzMvcTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("Domain-2 — 역할×엔드포인트 권한 매트릭스")
class Domain2RoleMatrixMvcTest {

    private static final String TENANT = "tenant-domain2-matrix";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamicPermissionService dynamicPermissionService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT);
        SecurityContextHolder.clearContext();
        // 실 DPS 와 동일: ADMIN 단락. 비-ADMIN 은 시드 없이 fail-closed.
        lenient().when(dynamicPermissionService.hasPermission(any(User.class), anyString()))
                .thenAnswer(inv -> {
                    User user = inv.getArgument(0, User.class);
                    return AdminRoleUtils.isAdmin(user);
                });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    static Stream<Arguments> adminDomain2Endpoints() {
        return Stream.of(
                Arguments.of(Named.of("MenuPermissions list",
                        get("/api/v1/admin/menu-permissions/roles/ADMIN"))),
                Arguments.of(Named.of("MenuPermissions grant",
                        post("/api/v1/admin/menu-permissions/grant"))),
                Arguments.of(Named.of("Tenant roles", get("/api/v1/tenant/roles"))),
                Arguments.of(Named.of("User manage sample",
                        get("/api/v1/admin/user-management"))),
                Arguments.of(Named.of("Users by email",
                        get("/api/v1/users/email/sample@example.com"))),
                Arguments.of(Named.of("Tenant common-codes",
                        get("/api/v1/tenant/common-codes/groups"))),
                Arguments.of(Named.of("PG config GET",
                        get("/api/v1/tenants/tenant-domain2/pg-configurations"))),
                Arguments.of(Named.of("PG portone-client-config GET",
                        get("/api/v1/tenants/tenant-domain2/pg-configurations/active/portone-client-config"))),
                Arguments.of(Named.of("SMS settings GET",
                        get("/api/v1/admin/tenant-sms-settings"))),
                Arguments.of(Named.of("Permission group grant",
                        post("/api/v1/permissions/groups/grant"))),
                Arguments.of(Named.of("Permission codes",
                        get("/api/v1/permissions/codes"))),
                Arguments.of(Named.of("Role STAFF permissions",
                        get("/api/v1/permissions/role/STAFF"))),
                Arguments.of(Named.of("setRolePermissions",
                        post("/api/v1/permissions/role-permissions")))
        );
    }

    @ParameterizedTest(name = "미인증 → 401 · {0}")
    @MethodSource("adminDomain2Endpoints")
    void unauthenticated_returns401(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
    }

    @ParameterizedTest(name = "CLIENT → 403 · {0}")
    @MethodSource("adminDomain2Endpoints")
    void client_returns403(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CLIENT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "CONSULTANT → 403 · {0}")
    @MethodSource("adminDomain2Endpoints")
    void consultant_returns403(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CONSULTANT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "STAFF → 403 · {0}")
    @MethodSource("adminDomain2Endpoints")
    void staff_returns403(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.STAFF);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "ADMIN → not 401/403 · {0}")
    @MethodSource("adminDomain2Endpoints")
    void admin_notForbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.ADMIN);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    /**
     * ① 플랫폼 OPS-only — 센터 ADMIN/STAFF/CONSULTANT/CLIENT → 403, ROLE_OPS → not 401/403.
     */
    static Stream<Arguments> opsOnlyPlatformEndpoints() {
        return Stream.of(
                Arguments.of(Named.of("PG test-mode PATCH",
                        patch("/api/v1/tenants/tenant-domain2/pg-configurations/cfg-1/test-mode"))),
                Arguments.of(Named.of("PG webhook-secret PATCH",
                        patch("/api/v1/tenants/tenant-domain2/pg-configurations/cfg-1/webhook-secret"))),
                Arguments.of(Named.of("Ops onboarding PUT",
                        put("/api/v1/ops/onboarding/requests/req-1"))),
                Arguments.of(Named.of("PricingPlanOps GET",
                        get("/api/v1/ops/plans")))
        );
    }

    @ParameterizedTest(name = "센터 ADMIN → 403 · {0}")
    @MethodSource("opsOnlyPlatformEndpoints")
    void centerAdmin_opsOnly_forbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.ADMIN);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "STAFF → 403 · {0}")
    @MethodSource("opsOnlyPlatformEndpoints")
    void staff_opsOnly_forbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.STAFF);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "CONSULTANT → 403 · {0}")
    @MethodSource("opsOnlyPlatformEndpoints")
    void consultant_opsOnly_forbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CONSULTANT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "CLIENT → 403 · {0}")
    @MethodSource("opsOnlyPlatformEndpoints")
    void client_opsOnly_forbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CLIENT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "ROLE_OPS → not 401/403 · {0}")
    @MethodSource("opsOnlyPlatformEndpoints")
    void ops_opsOnly_allowed(MockHttpServletRequestBuilder request) throws Exception {
        authenticateOps();
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    private static void authenticateOps() {
        User user = new User();
        user.setId(2L);
        user.setUserId("domain2-ops");
        user.setEmail("ops@example.com");
        user.setName("OPS");
        user.setPassword("encoded-password-1234");
        user.setRole(UserRole.ADMIN);
        user.setTenantId(TENANT);
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                user.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_OPS")));
        token.setDetails(user);
        SecurityContextHolder.getContext().setAuthentication(token);
    }

    private static void authenticate(UserRole role) {
        User user = new User();
        user.setId(role == UserRole.ADMIN ? 1L : 700L + role.ordinal());
        user.setUserId("domain2-" + role.name().toLowerCase());
        user.setEmail(role.name().toLowerCase() + "@example.com");
        user.setName(role.name());
        user.setPassword("encoded-password-1234");
        user.setRole(role);
        user.setTenantId(TENANT);
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                user.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        token.setDetails(user);
        SecurityContextHolder.getContext().setAuthentication(token);
    }
}
