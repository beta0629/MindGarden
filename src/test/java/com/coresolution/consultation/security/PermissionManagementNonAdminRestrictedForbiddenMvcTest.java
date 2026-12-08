package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * setRolePermissions — CONSULTANT/CLIENT/STAFF 에 제한 코드 부여 금지 MockMvc.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = PermissionManagementAuthzMvcTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("PermissionManagement — 비관리자 제한 코드 setRolePermissions 403")
class PermissionManagementNonAdminRestrictedForbiddenMvcTest {

    private static final String TENANT = "tenant-non-admin-role-perm";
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

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTANT", "CLIENT", "STAFF"})
    @DisplayName("ADMIN → 비관리자+FINANCIAL_VIEW → 403 · DPS 미호출")
    void admin_setNonAdmin_financialView_forbidden(String targetRole) throws Exception {
        authenticate(UserRole.ADMIN);

        MvcResult result = mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"" + targetRole + "\",\"permissionCodes\":[\""
                                + ErpRestrictedPermissions.FINANCIAL_VIEW + "\"]}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never()).setRolePermissions(anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONSULTANT", "CLIENT", "STAFF"})
    @DisplayName("ADMIN → 비관리자+USER_MANAGE → 403")
    void admin_setNonAdmin_userManage_forbidden(String targetRole) throws Exception {
        authenticate(UserRole.ADMIN);

        MvcResult result = mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleName\":\"" + targetRole + "\",\"permissionCodes\":[\""
                                + AdminOnlyCatalogPermissions.USER_MANAGE + "\"]}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never()).setRolePermissions(anyString(), any());
    }

    private static void authenticate(UserRole role) {
        User user = new User();
        user.setId(1L);
        user.setUserId("non-admin-role-perm-" + role.name().toLowerCase());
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
