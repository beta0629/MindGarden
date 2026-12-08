package com.coresolution.core.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.health.DeploySlotReadinessProbe;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.enums.PgProvider;
import com.coresolution.core.dto.TenantPgConfigurationRequest;
import com.coresolution.core.dto.TenantPgConfigurationResponse;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.OnboardingService;
import com.coresolution.core.service.TenantPgConfigurationDecryptionService;
import com.coresolution.core.service.TenantPgConfigurationService;
import com.coresolution.core.service.ops.PricingPlanService;
import com.coresolution.integrationtest.support.IntegrationTestTenantSync;
import com.coresolution.integrationtest.support.WithMockAdminSecurityContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * PR-F 인가 정리 — 역할별 PG mutating / onboarding decision / plans / my-permissions.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("PR-F authz cleanup MVC")
class PrfAuthzCleanupMvcTest {

    private static final String TENANT = "tenant-prf-authz";
    private static final String CONFIG = "cfg-prf-1";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private TenantPgConfigurationService pgConfigurationService;

    @MockBean
    private TenantPgConfigurationDecryptionService decryptionService;

    @MockBean
    private DeploySlotReadinessProbe deploySlotReadinessProbe;

    @MockBean
    private TenantAccessControlService tenantAccessControlService;

    @MockBean
    private OnboardingService onboardingService;

    @MockBean
    private PricingPlanService pricingPlanService;

    @MockBean
    private DynamicPermissionService dynamicPermissionService;

    @BeforeEach
    void setUp() {
        IntegrationTestTenantSync.syncSecurityContextUserTenant(TENANT);
        org.mockito.Mockito.doNothing().when(tenantAccessControlService).validateTenantAccess(anyString());
        when(tenantAccessControlService.getCurrentUserId()).thenReturn("tester");
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("ADMIN — PG PUT/DELETE/POST/test-connection 403")
    @WithMockAdminSecurityContext(tenantId = TENANT)
    void admin_pgMutations_forbidden() throws Exception {
        TenantPgConfigurationRequest body = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("t")
                .apiKey("k")
                .secretKey("s")
                .build();
        String json = objectMapper.writeValueAsString(body);

        mockMvc.perform(post("/api/v1/tenants/{t}/pg-configurations", TENANT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", TENANT)
                        .content(json))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, CONFIG)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", TENANT)
                        .content(json))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, CONFIG)
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/tenants/{t}/pg-configurations/{c}/test-connection", TENANT, CONFIG)
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never()).createConfiguration(anyString(), any(), any());
        verify(pgConfigurationService, never()).deleteConfiguration(anyString(), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("ADMIN — PG GET 허용")
    @WithMockAdminSecurityContext(tenantId = TENANT)
    void admin_pgGet_ok() throws Exception {
        when(pgConfigurationService.getConfigurations(TENANT, null, null)).thenReturn(List.of());
        mockMvc.perform(get("/api/v1/tenants/{t}/pg-configurations", TENANT)
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("STAFF/CONSULTANT/CLIENT — PG PUT 403")
    @WithMockUser(roles = "STAFF")
    void staff_pgPut_forbidden() throws Exception {
        mockMvc.perform(put("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, CONFIG)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", TENANT)
                        .content("{\"pgProvider\":\"TOSS\",\"pgName\":\"t\",\"apiKey\":\"k\",\"secretKey\":\"s\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("OPS — 가짜 configId DELETE → 404")
    @WithMockUser(authorities = "ROLE_OPS")
    void ops_fakeConfig_404() throws Exception {
        doThrow(new EntityNotFoundException("PG 설정", "fake-id"))
                .when(pgConfigurationService)
                .deleteConfiguration(eq(TENANT), eq("fake-id"), anyBoolean());

        mockMvc.perform(delete("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, "fake-id")
                        .param("confirm", "true")
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("비OPS(ADMIN) — 가짜 configId 도 403 (존재 확인 전)")
    @WithMockAdminSecurityContext(tenantId = TENANT)
    void nonOps_fakeConfig_403() throws Exception {
        mockMvc.perform(delete("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, "fake-id")
                        .param("confirm", "true")
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isForbidden());
        verify(pgConfigurationService, never())
                .deleteConfiguration(anyString(), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("OPS — ACTIVE DELETE confirm 없음 → 400")
    @WithMockUser(authorities = "ROLE_OPS")
    void ops_deleteActive_withoutConfirm_400() throws Exception {
        doThrow(new IllegalStateException("ACTIVE 상태의 PG 설정은 확인 없이 삭제할 수 없습니다."))
                .when(pgConfigurationService)
                .deleteConfiguration(eq(TENANT), eq(CONFIG), eq(false));

        mockMvc.perform(delete("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, CONFIG)
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("OPS — ACTIVE DELETE confirm=true → soft delete 호출")
    @WithMockUser(authorities = "ROLE_OPS")
    void ops_deleteActive_withConfirm_ok() throws Exception {
        org.mockito.Mockito.doNothing()
                .when(pgConfigurationService)
                .deleteConfiguration(eq(TENANT), eq(CONFIG), eq(true));

        mockMvc.perform(delete("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, CONFIG)
                        .param("confirm", "true")
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isOk());

        verify(pgConfigurationService).deleteConfiguration(TENANT, CONFIG, true);
    }

    @Test
    @DisplayName("onboarding decision — ADMIN 빈 바디 → 403 (400 아님)")
    @WithMockUser(roles = "ADMIN")
    void onboardingDecision_admin_403() throws Exception {
        mockMvc.perform(post("/api/v1/onboarding/requests/{id}/decision", 99L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        verify(onboardingService, never()).decide(
                any(Long.class),
                any(),
                any(),
                any());
    }

    @Test
    @DisplayName("plans POST/PUT — 비OPS 바디 없어도 403")
    @WithMockUser(roles = "ADMIN")
    void plans_admin_403_withoutBody() throws Exception {
        mockMvc.perform(post("/api/v1/ops/plans").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/ops/plans/{id}", "plan-x").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(pricingPlanService, never()).createPlan(any(), anyString());
        verify(pricingPlanService, never()).updatePlan(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("my-permissions — STAFF 에 AdminOnly/ErpRestricted 미표시")
    void myPermissions_staff_filtersRestricted() throws Exception {
        User staff = new User();
        staff.setId(121L);
        staff.setUserId("staff-prf");
        staff.setRole(UserRole.STAFF);
        staff.setTenantId(TENANT);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, staff);

        when(dynamicPermissionService.getUserPermissionsAsStringList(any(User.class)))
                .thenReturn(new ArrayList<>(List.of(
                        "MESSAGE_VIEW",
                        AdminOnlyCatalogPermissions.SYSTEM_NOTIFICATION_MANAGE,
                        ErpRestrictedPermissions.ERP_ACCESS)));

        mockMvc.perform(get("/api/v1/permissions/my-permissions").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.permissions.length()").value(1))
                .andExpect(jsonPath("$.data.permissions[0]").value("MESSAGE_VIEW"));
    }

    @Test
    @DisplayName("OPS PUT 성공 스모크")
    @WithMockUser(authorities = "ROLE_OPS")
    void ops_put_ok() throws Exception {
        when(pgConfigurationService.updateConfiguration(eq(TENANT), eq(CONFIG), any()))
                .thenReturn(TenantPgConfigurationResponse.builder().configId(CONFIG).build());

        mockMvc.perform(put("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, CONFIG)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", TENANT)
                        .content("{\"pgProvider\":\"TOSS\",\"pgName\":\"t\",\"apiKey\":\"k\",\"secretKey\":\"s\"}"))
                .andExpect(status().isOk());
    }
}
