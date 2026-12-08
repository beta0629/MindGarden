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
import com.coresolution.core.constants.SecurityRoleConstants;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.dto.TenantRoleRequest;
import com.coresolution.core.dto.TenantRoleResponse;
import com.coresolution.core.repository.RoleTemplateRepository;
import com.coresolution.core.service.TenantRoleService;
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
 * 테넌트 역할 API RBAC — {@link SecurityRoleConstants#ROLE_ADMIN} 전용.
 *
 * <p>{@code addFilters = false} 로 메서드 보안(@PreAuthorize)만 검증한다.
 * 미인증 401 은 {@link TenantRoleManagementUnauthenticatedMvcTest} 가 담당한다.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("TenantRoleManagement — 역할×엔드포인트 RBAC")
class TenantRoleManagementRbacMvcTest {

    private static final String TENANT_HEADER = "tenant-role-rbac";
    private static final String ROLE_ID = "role-staff-rbac";
    private static final String BASE_PATH = "/api/v1/tenant/roles";
    private static final String WRITE_BODY =
            "{\"nameKo\":\"스태프\",\"nameEn\":\"Staff\",\"isActive\":true,\"displayOrder\":1}";

    private static final String EXPECTED_ADMIN_AUTHORITY = SecurityRoleConstants.ROLE_ADMIN;

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TenantRoleService tenantRoleService;

    @MockBean
    private RoleTemplateRepository roleTemplateRepository;

    @BeforeEach
    void stubServices() {
        assertThat(EXPECTED_ADMIN_AUTHORITY).isEqualTo(SecurityRoleConstants.ROLE_ADMIN);

        TenantContextHolder.setTenantId(TENANT_HEADER);
        TenantRoleResponse sample = TenantRoleResponse.builder()
                .tenantRoleId(ROLE_ID)
                .tenantId(TENANT_HEADER)
                .nameKo("스태프")
                .isActive(true)
                .build();
        when(tenantRoleService.getRolesByTenant(eq(TENANT_HEADER))).thenReturn(List.of(sample));
        when(tenantRoleService.getRole(eq(TENANT_HEADER), eq(ROLE_ID))).thenReturn(sample);
        when(tenantRoleService.createRole(eq(TENANT_HEADER), any(TenantRoleRequest.class), anyString()))
                .thenReturn(sample);
        when(tenantRoleService.createRoleFromTemplate(eq(TENANT_HEADER), anyString(), anyString()))
                .thenReturn(sample);
        when(tenantRoleService.updateRole(eq(TENANT_HEADER), eq(ROLE_ID),
                any(TenantRoleRequest.class), anyString()))
                .thenReturn(sample);
        doNothing().when(tenantRoleService)
                .deleteRole(eq(TENANT_HEADER), eq(ROLE_ID), anyString());
        when(roleTemplateRepository.findAllActive()).thenReturn(List.of());
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("ADMIN — GET list/templates/by-id + POST/PUT/DELETE 모두 2xx")
    @WithMockUser(roles = {"ADMIN"})
    void admin_allMethods_return2xx() throws Exception {
        assertAllMethods2xx();
    }

    @Test
    @DisplayName("ADMIN — nonexistent id → 404 (not 500)")
    @WithMockUser(roles = {"ADMIN"})
    void admin_nonexistentId_returns404() throws Exception {
        doThrow(new EntityNotFoundException("TenantRole", "missing-role"))
                .when(tenantRoleService).getRole(eq(TENANT_HEADER), eq("missing-role"));
        doThrow(new EntityNotFoundException("TenantRole", "missing-role"))
                .when(tenantRoleService)
                .deleteRole(eq(TENANT_HEADER), eq("missing-role"), anyString());

        assertThat(mockMvc.perform(get(BASE_PATH + "/missing-role").header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).as("GET missing → 404").isEqualTo(404);
        assertThat(mockMvc.perform(delete(BASE_PATH + "/missing-role").header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).as("DELETE missing → 404").isEqualTo(404);
    }

    @Test
    @DisplayName("CLIENT — 모든 메서드 403")
    @WithMockUser(roles = {"CLIENT"})
    void client_allMethods_return403() throws Exception {
        assertForbiddenForAllMethods();
    }

    @Test
    @DisplayName("CONSULTANT — 모든 메서드 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void consultant_allMethods_return403() throws Exception {
        assertForbiddenForAllMethods();
    }

    @Test
    @DisplayName("STAFF — 모든 메서드 403")
    @WithMockUser(roles = {"STAFF"})
    void staff_allMethods_return403() throws Exception {
        assertForbiddenForAllMethods();
    }

    private void assertAllMethods2xx() throws Exception {
        assertThat(mockMvc.perform(get(BASE_PATH).header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mockMvc.perform(get(BASE_PATH + "/templates").header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mockMvc.perform(get(BASE_PATH + "/" + ROLE_ID).header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).isEqualTo(200);

        assertThat(mockMvc.perform(post(BASE_PATH)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn().getResponse().getStatus()).isIn(200, 201);

        assertThat(mockMvc.perform(post(BASE_PATH + "/from-template/tpl-1")
                        .header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).isIn(200, 201);

        assertThat(mockMvc.perform(put(BASE_PATH + "/" + ROLE_ID)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn().getResponse().getStatus()).isEqualTo(200);

        assertThat(mockMvc.perform(delete(BASE_PATH + "/" + ROLE_ID)
                        .header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).isIn(200, 204);
    }

    private void assertForbiddenForAllMethods() throws Exception {
        for (MvcResult result : List.of(
                mockMvc.perform(get(BASE_PATH).header("X-Tenant-Id", TENANT_HEADER)).andReturn(),
                mockMvc.perform(get(BASE_PATH + "/templates").header("X-Tenant-Id", TENANT_HEADER)).andReturn(),
                mockMvc.perform(get(BASE_PATH + "/" + ROLE_ID).header("X-Tenant-Id", TENANT_HEADER)).andReturn(),
                mockMvc.perform(post(BASE_PATH)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY)).andReturn(),
                mockMvc.perform(post(BASE_PATH + "/from-template/tpl-1")
                        .header("X-Tenant-Id", TENANT_HEADER)).andReturn(),
                mockMvc.perform(put(BASE_PATH + "/" + ROLE_ID)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY)).andReturn(),
                mockMvc.perform(delete(BASE_PATH + "/" + ROLE_ID)
                        .header("X-Tenant-Id", TENANT_HEADER)).andReturn())) {
            assertThat(result.getResponse().getStatus()).isEqualTo(403);
        }
    }
}
