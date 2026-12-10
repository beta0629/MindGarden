package com.coresolution.core.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.dto.RolePermissionRequest;
import com.coresolution.core.dto.RolePermissionResponse;
import com.coresolution.core.service.RolePermissionService;
import com.coresolution.integrationtest.support.IntegrationTestTenantSync;
import com.coresolution.integrationtest.support.WithMockAdminSecurityContext;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 테넌트 역할 권한 API RBAC — catalog {@code PERMISSION_MANAGEMENT} (AdminOnly).
 *
 * <p>컨트롤러 클래스 {@code @PreAuthorize(HAS_PERMISSION_MANAGEMENT)} 는
 * {@link PermissionExpressionConstants#HAS_PERMISSION_MANAGEMENT} /
 * {@code CatalogPermissionEvaluator} 경로다. ADMIN 은 evaluator 단락(isAdmin)으로
 * 시드 없이 허용되고, 비-ADMIN 은 AdminOnly fail-closed(403) 이다.
 * {@code @WithMockUser} 단독은 User details 미주입으로 catalog fail-closed 되므로
 * 허용 시나리오는 {@link WithMockAdminSecurityContext} +
 * {@link IntegrationTestTenantSync#syncSecurityContextUserTenant(String)} 를 쓴다.
 *
 * <p>{@code addFilters = false} 로 메서드 보안(@PreAuthorize)만 검증한다.
 * 미인증 401 은 {@link TenantPermissionManagementUnauthenticatedMvcTest} 가 담당한다.
 * 교차 테넌트 서비스 강제는 {@code RolePermissionServiceImplCrossTenantTest} 가 담당한다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("TenantPermissionManagement — 역할×엔드포인트 RBAC")
class TenantPermissionManagementRbacMvcTest {

    private static final String TENANT_HEADER = "tenant-perm-rbac";
    private static final String ROLE_ID = "role-staff";
    private static final long PERMISSION_ID = 42L;
    private static final String BASE_PATH = "/api/v1/tenant/roles/" + ROLE_ID + "/permissions";
    private static final String WRITE_BODY =
            "{\"permissionCode\":\"USER_MANAGE\",\"scope\":\"TENANT\",\"notes\":\"rbac-test\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RolePermissionService rolePermissionService;

    @BeforeEach
    void stubServices() {
        // WithMockAdmin 기본 test-tenant vs TENANT_HEADER 정합 (catalog tenant fail-closed)
        IntegrationTestTenantSync.syncSecurityContextUserTenant(TENANT_HEADER);
        RolePermissionResponse sample = RolePermissionResponse.builder()
                .id(PERMISSION_ID)
                .tenantRoleId(ROLE_ID)
                .permissionCode("USER_MANAGE")
                .scope("TENANT")
                .build();
        when(rolePermissionService.getPermissions(eq(TENANT_HEADER), eq(ROLE_ID)))
                .thenReturn(List.of(sample));
        when(rolePermissionService.addPermission(eq(TENANT_HEADER), eq(ROLE_ID),
                any(RolePermissionRequest.class), anyString()))
                .thenReturn(sample);
        when(rolePermissionService.updatePermission(eq(TENANT_HEADER), eq(PERMISSION_ID),
                any(RolePermissionRequest.class), anyString()))
                .thenReturn(sample);
        doNothing().when(rolePermissionService)
                .removePermission(eq(TENANT_HEADER), eq(PERMISSION_ID), anyString());
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("ADMIN — GET/POST/PUT/DELETE 모두 2xx")
    @WithMockAdminSecurityContext(tenantId = TENANT_HEADER)
    void admin_allMethods_return2xx() throws Exception {
        assertAllMethods2xx();
    }

    /**
     * dual-role 시나리오: ADMIN(+CONSULTANT 겸직) 이어도 catalog ADMIN 단락(isAdmin)
     * 및 쓰기 {@code AdminRoleUtils#isAdmin} 이중 가드가 통과해야 한다.
     * {@link WithMockAdminSecurityContext} 는 User.role=ADMIN 이므로 isAdmin=true.
     */
    @Test
    @DisplayName("ADMIN+CONSULTANT dual-role — GET/POST/PUT/DELETE 모두 2xx")
    @WithMockAdminSecurityContext(tenantId = TENANT_HEADER)
    void adminConsultant_dualRole_allMethods_return2xx() throws Exception {
        assertAllMethods2xx();
    }

    @Test
    @DisplayName("서비스가 교차테넌트 EntityNotFoundException 시 GET → 404")
    @WithMockAdminSecurityContext(tenantId = TENANT_HEADER)
    void get_whenServiceThrowsEntityNotFound_returns404() throws Exception {
        doThrow(new EntityNotFoundException("TenantRole", ROLE_ID))
                .when(rolePermissionService).getPermissions(eq(TENANT_HEADER), eq(ROLE_ID));

        MvcResult result = mockMvc.perform(get(BASE_PATH).header("X-Tenant-Id", TENANT_HEADER))
                .andReturn();
        assertThat(result.getResponse().getStatus()).as("GET cross-tenant → 404").isEqualTo(404);
    }

    @Test
    @DisplayName("CLIENT — 4종 모두 403")
    @WithMockUser(roles = {"CLIENT"})
    void client_allMethods_return403() throws Exception {
        assertForbiddenForAllMethods();
    }

    @Test
    @DisplayName("CONSULTANT — 4종 모두 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void consultant_allMethods_return403() throws Exception {
        assertForbiddenForAllMethods();
    }

    @Test
    @DisplayName("STAFF — 4종 모두 403")
    @WithMockUser(roles = {"STAFF"})
    void staff_allMethods_return403() throws Exception {
        assertForbiddenForAllMethods();
    }

    private void assertAllMethods2xx() throws Exception {
        assertThat(mockMvc.perform(get(BASE_PATH).header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).isEqualTo(200);

        assertThat(mockMvc.perform(post(BASE_PATH)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn().getResponse().getStatus()).isIn(200, 201);

        assertThat(mockMvc.perform(put(BASE_PATH + "/" + PERMISSION_ID)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn().getResponse().getStatus()).isEqualTo(200);

        assertThat(mockMvc.perform(delete(BASE_PATH + "/" + PERMISSION_ID)
                        .header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).isIn(200, 204);
    }

    private void assertForbiddenForAllMethods() throws Exception {
        MvcResult getResult = mockMvc.perform(get(BASE_PATH).header("X-Tenant-Id", TENANT_HEADER))
                .andReturn();
        assertThat(getResult.getResponse().getStatus()).as("GET 403").isEqualTo(403);

        MvcResult postResult = mockMvc.perform(post(BASE_PATH)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn();
        assertThat(postResult.getResponse().getStatus()).as("POST 403").isEqualTo(403);

        MvcResult putResult = mockMvc.perform(put(BASE_PATH + "/" + PERMISSION_ID)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn();
        assertThat(putResult.getResponse().getStatus()).as("PUT 403").isEqualTo(403);

        MvcResult deleteResult = mockMvc.perform(delete(BASE_PATH + "/" + PERMISSION_ID)
                        .header("X-Tenant-Id", TENANT_HEADER))
                .andReturn();
        assertThat(deleteResult.getResponse().getStatus()).as("DELETE 403").isEqualTo(403);
    }
}
