package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.security.PermissionManagementAuthzMvcTestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * setRolePermissions — STAFF 에 운영재무·AdminOnly(권한관리) 부여 금지 MockMvc.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = PermissionManagementAuthzMvcTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("PermissionManagement — setRolePermissions STAFF 제한 코드 403")
class PermissionManagementRolePermissionsForbiddenMvcTest {

    private static final String TENANT = "tenant-role-perm-forbidden";
    private static final String PATH = "/api/v1/permissions/role-permissions";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamicPermissionService dynamicPermissionService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT);
        SecurityContextHolder.clearContext();
        reset(dynamicPermissionService);
        lenient().when(dynamicPermissionService.hasPermission(any(User.class), anyString()))
                .thenAnswer(inv -> AdminRoleUtils.isAdmin(inv.getArgument(0, User.class)));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("ADMIN setRolePermissions STAFF+ERP_ACCESS → 403 · DPS 미호출")
    void admin_setStaff_erpAccess_forbidden() throws Exception {
        authenticate(UserRole.ADMIN);

        MvcResult result = mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"STAFF\",\"permissionCodes\":[\""
                                + ErpRestrictedPermissions.ERP_ACCESS + "\"]}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never()).setRolePermissions(anyString(), any());
    }

    @Test
    @DisplayName("ADMIN setRolePermissions ADMIN+OPS_SYSTEM_CONFIG → 403 (OpsExclusive 전역 거부)")
    void admin_setAdmin_opsSystemConfig_forbidden() throws Exception {
        authenticate(UserRole.ADMIN);

        MvcResult result = mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"ADMIN\",\"permissionCodes\":[\""
                                + OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG + "\"]}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never()).setRolePermissions(anyString(), any());
    }

    @Test
    @DisplayName("ADMIN setRolePermissions STAFF+PERMISSION_MANAGEMENT → 403")
    void admin_setStaff_permissionManagement_forbidden() throws Exception {
        authenticate(UserRole.ADMIN);

        MvcResult result = mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"STAFF\",\"permissionCodes\":[\""
                                + AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT + "\"]}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never()).setRolePermissions(anyString(), any());
    }

    @Test
    @DisplayName("ADMIN setRolePermissions STAFF+USER_ROLE_MANAGEMENT → 403")
    void admin_setStaff_userRoleManagement_forbidden() throws Exception {
        authenticate(UserRole.ADMIN);

        MvcResult result = mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"STAFF\",\"permissionCodes\":[\""
                                + AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT + "\"]}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never()).setRolePermissions(anyString(), any());
    }

    @Test
    @DisplayName("DPS setRolePermissions 가드도 AccessDenied 전파")
    void dps_guard_propagates_whenControllerBypass() throws Exception {
        authenticate(UserRole.ADMIN);
        doThrow(new AccessDeniedException("STAFF restricted"))
                .when(dynamicPermissionService)
                .setRolePermissions(anyString(), any());

        // 컨트롤러 가드 통과용 일반 코드 — DPS 가드 stub 으로 403
        MvcResult result = mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"STAFF\",\"permissionCodes\":[\"MAPPING_MANAGE\"]}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    private static void authenticate(UserRole role) {
        User user = new User();
        user.setId(role == UserRole.ADMIN ? 1L : 900L + role.ordinal());
        user.setUserId("role-perm-" + role.name().toLowerCase());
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
