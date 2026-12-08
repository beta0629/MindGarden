package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.List;
import java.util.stream.Stream;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.security.PermissionManagementAuthzMvcTestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

/**
 * 비관리자 GET /api/v1/permissions/codes · /role/STAFF → 403
 * (PERMISSION_MANAGEMENT AdminOnly 분류).
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = PermissionManagementAuthzMvcTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("PermissionManagement — codes/role 조회 비관리자 403")
class PermissionCodesRoleReadForbiddenMvcTest {

    private static final String TENANT = "tenant-perm-codes-read";
    private static final String CODES_PATH = "/api/v1/permissions/codes";
    private static final String ROLE_STAFF_PATH = "/api/v1/permissions/role/STAFF";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamicPermissionService dynamicPermissionService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT);
        SecurityContextHolder.clearContext();
        // STAFF DB 시드 true stub 이어도 AdminOnly 단락으로 DENY 되어야 함
        lenient().when(dynamicPermissionService.hasPermission(any(User.class), anyString()))
                .thenReturn(true);
        lenient().when(dynamicPermissionService.getRolePermissions(anyString()))
                .thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    static Stream<Arguments> nonAdminReadCases() {
        return Stream.of(
                Arguments.of(UserRole.STAFF, CODES_PATH),
                Arguments.of(UserRole.STAFF, ROLE_STAFF_PATH),
                Arguments.of(UserRole.CONSULTANT, CODES_PATH),
                Arguments.of(UserRole.CONSULTANT, ROLE_STAFF_PATH),
                Arguments.of(UserRole.CLIENT, CODES_PATH),
                Arguments.of(UserRole.CLIENT, ROLE_STAFF_PATH)
        );
    }

    static Stream<Arguments> adminReadPaths() {
        return Stream.of(
                Arguments.of(CODES_PATH),
                Arguments.of(ROLE_STAFF_PATH)
        );
    }

    @ParameterizedTest(name = "{0} GET {1} → 403")
    @MethodSource("nonAdminReadCases")
    void nonAdmin_read_returns403(UserRole role, String path) throws Exception {
        authenticate(role);
        assertThat(AdminRoleUtils.isAdmin(role)).isFalse();

        MvcResult result = mockMvc.perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "ADMIN GET {0} → not 401/403")
    @MethodSource("adminReadPaths")
    void admin_read_notForbidden(String path) throws Exception {
        authenticate(UserRole.ADMIN);

        MvcResult result = mockMvc.perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    private static void authenticate(UserRole role) {
        User user = new User();
        user.setId(role == UserRole.ADMIN ? 1L : 910L + role.ordinal());
        user.setUserId("codes-read-" + role.name().toLowerCase());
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
