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
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.health.DeploySlotReadinessProbe;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.MappingUpdateService;
import com.coresolution.core.constants.SecurityRoleConstants;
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

    @MockBean
    private MappingUpdateService mappingUpdateService;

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
    @DisplayName("STAFF — PG PUT 403")
    @WithMockUser(roles = "STAFF")
    void staff_pgPut_forbidden() throws Exception {
        performPgPut().andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CONSULTANT — PG PUT 403")
    @WithMockUser(roles = "CONSULTANT")
    void consultant_pgPut_forbidden() throws Exception {
        performPgPut().andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CLIENT — PG PUT 403")
    @WithMockUser(roles = "CLIENT")
    void client_pgPut_forbidden() throws Exception {
        performPgPut().andExpect(status().isForbidden());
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
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/decision", 99L)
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
    @DisplayName("retry-initialization — ADMIN 바디 없이 → 403 (400 아님)")
    @WithMockUser(roles = "ADMIN")
    void retryInitialization_admin_emptyBody_403() throws Exception {
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/retry-initialization", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(onboardingService, never()).retryInitializationTask(any(), any(), any());
    }

    @Test
    @DisplayName("retry-initialization — STAFF → 403")
    @WithMockUser(roles = "STAFF")
    void retryInitialization_staff_403() throws Exception {
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/retry-initialization", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(onboardingService, never()).retryInitializationTask(any(), any(), any());
    }

    @Test
    @DisplayName("retry-initialization — CONSULTANT → 403")
    @WithMockUser(roles = "CONSULTANT")
    void retryInitialization_consultant_403() throws Exception {
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/retry-initialization", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("retry-initialization — CLIENT → 403")
    @WithMockUser(roles = "CLIENT")
    void retryInitialization_client_403() throws Exception {
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/retry-initialization", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("공개 alias decision/retry-initialization → 404 (미매핑)")
    @WithMockUser(roles = "ADMIN")
    void publicOnboardingOpsAlias_unmapped_404() throws Exception {
        mockMvc.perform(post("/api/v1/onboarding/requests/{id}/decision", 99L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/onboarding/requests/{id}/retry-initialization", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/onboarding/requests/{id}", 99L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantName\":\"x\"}"))
                .andExpect(status().isNotFound());
        verify(onboardingService, never()).decide(any(), any(), any(), any());
        verify(onboardingService, never()).retryInitializationTask(any(), any(), any());
    }

    @Test
    @DisplayName("OPS — 가짜 onboarding id retry/retry-initialization → 404")
    @WithMockUser(authorities = "ROLE_OPS")
    void ops_fakeOnboardingId_retry_404() throws Exception {
        doThrow(new EntityNotFoundException("온보딩 요청을 찾을 수 없습니다: 999001"))
                .when(onboardingService).retryApproval(eq(999_001L), any(), any());
        doThrow(new EntityNotFoundException("온보딩 요청을 찾을 수 없습니다: 999001"))
                .when(onboardingService)
                .retryInitializationTask(eq(999_001L), eq("commonCodes"), any());

        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/retry", 999_001L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/retry-initialization", 999_001L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskType\":\"commonCodes\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("onboarding PUT — ADMIN 바디 없이 → 403 (400 아님)")
    @WithMockUser(roles = "ADMIN")
    void onboardingUpdate_admin_emptyBody_403() throws Exception {
        mockMvc.perform(put("/api/v1/ops/onboarding/requests/{id}", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(onboardingService, never()).update(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("onboarding PUT — STAFF 바디 없이 → 403")
    @WithMockUser(roles = "STAFF")
    void onboardingUpdate_staff_emptyBody_403() throws Exception {
        mockMvc.perform(put("/api/v1/ops/onboarding/requests/{id}", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(onboardingService, never()).update(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("onboarding PUT — CLIENT 바디 없이 → 403")
    @WithMockUser(roles = "CLIENT")
    void onboardingUpdate_client_emptyBody_403() throws Exception {
        mockMvc.perform(put("/api/v1/ops/onboarding/requests/{id}", 99L)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(onboardingService, never()).update(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("OPS — 가짜 onboarding id GET/PUT/decision → 404")
    @WithMockUser(authorities = "ROLE_OPS")
    void ops_fakeOnboardingId_getPutDecision_404() throws Exception {
        doThrow(new EntityNotFoundException("온보딩 요청을 찾을 수 없습니다: 999001"))
                .when(onboardingService).getById(eq(999_001L));
        doThrow(new EntityNotFoundException("온보딩 요청을 찾을 수 없습니다: 999001"))
                .when(onboardingService)
                .update(eq(999_001L), any(), any(), any(), any(), any());
        doThrow(new EntityNotFoundException("온보딩 요청을 찾을 수 없습니다: 999001"))
                .when(onboardingService)
                .decide(eq(999_001L), any(), any(), any());

        mockMvc.perform(get("/api/v1/ops/onboarding/requests/{id}", 999_001L))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/ops/onboarding/requests/{id}", 999_001L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantName\":\"x\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/decision", 999_001L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"actorId\":\"ops-1\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("OPS — 가짜 PG configId test-connection → 404")
    @WithMockUser(authorities = "ROLE_OPS")
    void ops_fakePgConfig_testConnection_404() throws Exception {
        doThrow(new EntityNotFoundException("PG 설정을 찾을 수 없습니다: fake-cfg"))
                .when(pgConfigurationService).testConnection(eq(TENANT), eq("fake-cfg"));

        mockMvc.perform(post("/api/v1/tenants/{t}/pg-configurations/{c}/test-connection", TENANT, "fake-cfg")
                        .header("X-Tenant-Id", TENANT))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("카피 상수 — MSG_MAPPING_NOT_FOUND 는 배정 문구")
    void mappingNotFoundCopy_usesAssignmentWording() {
        org.assertj.core.api.Assertions.assertThat(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND)
                .isEqualTo("배정을 찾을 수 없습니다.");
        org.assertj.core.api.Assertions.assertThat(
                        String.format(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND_WITH_ID_FMT, 1L))
                .isEqualTo("배정을 찾을 수 없습니다: 1");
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

        performPgPut().andExpect(status().isOk());
    }

    @Test
    @DisplayName("mappings PUT 가짜 id → 404 + 한글 메시지")
    @WithMockAdminSecurityContext(tenantId = TENANT)
    void mappingsPut_missingId_404Korean() throws Exception {
        doThrow(new EntityNotFoundException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND))
                .when(mappingUpdateService)
                .update(eq(999_001L), any(), anyString());

        mockMvc.perform(put("/api/v1/admin/mappings/{id}", 999_001L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", TENANT)
                        .content("{\"packageName\":\"x\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("ENTITY_NOT_FOUND"))
                .andExpect(jsonPath("$.message")
                        .value(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
    }

    @Test
    @DisplayName("ROLE_CLIENT_EVENT_BACKFILL — onboarding decision 403 (OPS 가드, 401 아님)")
    @WithMockUser(authorities = SecurityRoleConstants.ROLE_CLIENT_EVENT_BACKFILL)
    void backfillAuthority_onboardingDecision_403() throws Exception {
        mockMvc.perform(post("/api/v1/ops/onboarding/requests/{id}/decision", 99L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        verify(onboardingService, never()).decide(any(Long.class), any(), any(), any());
    }

    @Test
    @DisplayName("ROLE_CLIENT_EVENT_BACKFILL — ops plans POST 403 (OPS 가드, 401 아님)")
    @WithMockUser(authorities = SecurityRoleConstants.ROLE_CLIENT_EVENT_BACKFILL)
    void backfillAuthority_plansPost_403() throws Exception {
        mockMvc.perform(post("/api/v1/ops/plans").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(pricingPlanService, never()).createPlan(any(), anyString());
    }

    @Test
    @DisplayName("미인증 — ops plans GET 401 (requireOps; 백필 authority 403 과 구분)")
    void unauthenticated_plansGet_401() throws Exception {
        // POST createPlan 은 @PreAuthorize 로 미인증도 403 이 될 수 있음.
        // requireOps() 전용 GET 은 AuthenticationCredentialsNotFoundException → 401.
        IntegrationTestTenantSync.clearSecurityAndTenantContext();
        mockMvc.perform(get("/api/v1/ops/plans"))
                .andExpect(status().isUnauthorized());
        verify(pricingPlanService, never()).findAllPlans();
    }

    private org.springframework.test.web.servlet.ResultActions performPgPut() throws Exception {
        return mockMvc.perform(put("/api/v1/tenants/{t}/pg-configurations/{c}", TENANT, CONFIG)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Tenant-Id", TENANT)
                .content("{\"pgProvider\":\"TOSS\",\"pgName\":\"t\",\"apiKey\":\"k\",\"secretKey\":\"s\"}"));
    }
}
