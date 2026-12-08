package com.coresolution.core.controller;

import com.coresolution.core.domain.enums.ApprovalStatus;
import com.coresolution.core.domain.enums.PgConfigurationStatus;
import com.coresolution.core.domain.enums.PgProvider;
import com.coresolution.core.dto.*;
import com.coresolution.consultation.health.DeploySlotReadinessProbe;
import com.coresolution.core.service.TenantPgConfigurationDecryptionService;
import com.coresolution.core.service.TenantPgConfigurationService;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.integrationtest.support.IntegrationTestTenantSync;
import com.coresolution.integrationtest.support.WithMockAdminSecurityContext;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.springframework.security.access.AccessDeniedException;

/**
 * TenantPgConfigurationController 통합 테스트
 * 
 * @author CoreSolution
 * @version 1.0.0
 * @since 2025-01-XX
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc(addFilters = false)  // Security 필터 비활성화 (테스트용)
@ActiveProfiles("test")
@Transactional
@DisplayName("TenantPgConfigurationController 통합 테스트")
class TenantPgConfigurationControllerIntegrationTest {
    
    @Autowired
    private MockMvc mockMvc;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    @MockBean
    private TenantPgConfigurationService pgConfigurationService;

    @MockBean
    private TenantPgConfigurationDecryptionService decryptionService;

    /**
     * 본 브랜치의 idle-pool DeploySlotReadinessProbe 는 SpringBootTest 컨텍스트에서
     * 생성자 매칭이 깨지므로 IT 범위에서 mock 한다 (#1259 무관 선행 이슈).
     */
    @MockBean
    private DeploySlotReadinessProbe deploySlotReadinessProbe;

    @MockBean
    private TenantAccessControlService tenantAccessControlService;
    
    private String testTenantId;
    private String testConfigId;
    private TenantPgConfigurationResponse testResponse;
    
    @BeforeEach
    void setUp() {
        testTenantId = "test-tenant-id";
        testConfigId = UUID.randomUUID().toString();
        
        testResponse = TenantPgConfigurationResponse.builder()
                .configId(testConfigId)
                .tenantId(testTenantId)
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠")
                .status(PgConfigurationStatus.PENDING)
                .approvalStatus(ApprovalStatus.PENDING)
                .testMode(false)
                .requestedAt(LocalDateTime.now())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        
        // TenantContext + SecurityContext User.tenantId 정합 (CatalogPermissionEvaluator)
        IntegrationTestTenantSync.syncSecurityContextUserTenant(testTenantId);

        doNothing().when(tenantAccessControlService).validateTenantAccess(anyString());
        when(tenantAccessControlService.getCurrentUserId()).thenReturn("test-user");
    }
    
    @Test
    @DisplayName("PG 설정 목록 조회 - ADMIN 성공 · 시크릿 평문 미포함")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testGetConfigurations_Success() throws Exception {
        // Given
        TenantPgConfigurationResponse masked = TenantPgConfigurationResponse.builder()
                .configId(testConfigId)
                .tenantId(testTenantId)
                .pgProvider(PgProvider.IAMPORT)
                .pgName("포트원")
                .status(PgConfigurationStatus.ACTIVE)
                .approvalStatus(ApprovalStatus.APPROVED)
                .testMode(true)
                .portoneWebhookSecretConfigured(true)
                .apiSecretConfigured(true)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(pgConfigurationService.getConfigurations(testTenantId, null, null))
                .thenReturn(Arrays.asList(masked));
        
        // When & Then
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/pg-configurations", testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].configId").value(testConfigId))
                .andExpect(jsonPath("$.data[0].tenantId").value(testTenantId))
                .andExpect(jsonPath("$.data[0].pgProvider").value("IAMPORT"))
                .andExpect(jsonPath("$.data[0].portoneWebhookSecretConfigured").value(true))
                .andExpect(jsonPath("$.data[0].apiSecretConfigured").value(true))
                .andExpect(jsonPath("$.data[0].secretKey").doesNotExist())
                .andExpect(jsonPath("$.data[0].apiKey").doesNotExist())
                .andExpect(jsonPath("$.data[0].webhookSecret").doesNotExist())
                .andExpect(jsonPath("$.data[0].portoneWebhookSecret").doesNotExist())
                .andExpect(content().string(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("whsec_"))))
                .andExpect(content().string(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("sk_live"))));
    }
    
    @Test
    @DisplayName("PG 설정 상세 조회 - ADMIN 성공")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testGetConfigurationDetail_Success() throws Exception {
        // Given
        TenantPgConfigurationDetailResponse detailResponse = TenantPgConfigurationDetailResponse.detailBuilder()
                .configId(testConfigId)
                .tenantId(testTenantId)
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠")
                .status(PgConfigurationStatus.PENDING)
                .approvalStatus(ApprovalStatus.PENDING)
                .history(Arrays.asList())
                .build();
        
        when(pgConfigurationService.getConfigurationDetail(testTenantId, testConfigId))
                .thenReturn(detailResponse);
        
        // When & Then
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/pg-configurations/{configId}", 
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configId").value(testConfigId))
                .andExpect(jsonPath("$.data.tenantId").value(testTenantId))
                .andExpect(jsonPath("$.data.history").isArray());
    }
    
    @Test
    @DisplayName("PG 설정 생성 - 성공")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testCreateConfiguration_Success() throws Exception {
        // Given
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠")
                .apiKey("test-api-key")
                .secretKey("test-secret-key")
                .testMode(false)
                .build();
        
        when(pgConfigurationService.createConfiguration(eq(testTenantId), any(), any()))
                .thenReturn(testResponse);
        
        // When & Then
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations", testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.configId").value(testConfigId))
                .andExpect(jsonPath("$.data.pgProvider").value("TOSS"));
    }
    
    @Test
    @DisplayName("PG 설정 생성 - 필수 필드 누락(서비스 검증, DTO @NotBlank 없음)")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testCreateConfiguration_MissingRequiredFields() throws Exception {
        // Given — apiKey/secretKey 는 update 를 위해 DTO optional.
        // create 는 서비스 validateConfigurationRequest 에서 거부한다.
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                // apiKey, secretKey 누락
                .build();

        when(pgConfigurationService.createConfiguration(eq(testTenantId), any(), any()))
                .thenThrow(new IllegalArgumentException("API Key는 필수입니다"));
        
        // When & Then
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations", testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PG 설정 수정 - apiKey/secretKey 생략 시 Bean Validation 통과(서비스까지 위임)")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testUpdateConfiguration_BlankSecrets_PassesBeanValidation() throws Exception {
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠 수정")
                .testMode(false)
                .build();

        when(pgConfigurationService.updateConfiguration(eq(testTenantId), eq(testConfigId), any()))
                .thenReturn(testResponse);

        mockMvc.perform(put("/api/v1/tenants/{tenantId}/pg-configurations/{configId}",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configId").value(testConfigId));

        verify(pgConfigurationService).updateConfiguration(eq(testTenantId), eq(testConfigId), any());
    }
    
    @Test
    @DisplayName("PG 설정 수정 - 성공")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testUpdateConfiguration_Success() throws Exception {
        // Given
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠 수정")
                .apiKey("new-api-key")
                .secretKey("new-secret-key")
                .testMode(false)
                .build();
        
        when(pgConfigurationService.updateConfiguration(testTenantId, testConfigId, request))
                .thenReturn(testResponse);
        
        // When & Then
        mockMvc.perform(put("/api/v1/tenants/{tenantId}/pg-configurations/{configId}", 
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configId").value(testConfigId));
    }
    
    @Test
    @DisplayName("PG 설정 삭제 - 성공")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testDeleteConfiguration_Success() throws Exception {
        // Given
        // 삭제는 void 반환이므로 Mockito.doNothing() 사용
        org.mockito.Mockito.doNothing()
                .when(pgConfigurationService)
                .deleteConfiguration(eq(testTenantId), eq(testConfigId),
                        org.mockito.ArgumentMatchers.anyBoolean());
        
        // When & Then
        mockMvc.perform(delete("/api/v1/tenants/{tenantId}/pg-configurations/{configId}", 
                        testTenantId, testConfigId)
                        .param("confirm", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
    
    @Test
    @DisplayName("PG 연결 테스트 - 성공")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testTestConnection_Success() throws Exception {
        // Given
        ConnectionTestResponse testResponse = ConnectionTestResponse.builder()
                .success(true)
                .result("SUCCESS")
                .message("연결 성공")
                .testedAt(LocalDateTime.now())
                .details("{\"status\":\"ok\",\"provider\":\"TOSS\"}")
                .build();
        
        when(pgConfigurationService.testConnection(testTenantId, testConfigId))
                .thenReturn(testResponse);
        
        // When & Then
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-connection", 
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.success").value(true))
                .andExpect(jsonPath("$.data.result").value("SUCCESS"))
                .andExpect(jsonPath("$.data.message").value("연결 성공"))
                .andExpect(jsonPath("$.data.details").exists());
    }
    
    @Test
    @DisplayName("PG 연결 테스트 - 실패")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testTestConnection_Failed() throws Exception {
        // Given
        ConnectionTestResponse testResponse = ConnectionTestResponse.builder()
                .success(false)
                .result("FAILED")
                .message("연결 실패: API Key가 유효하지 않습니다")
                .testedAt(LocalDateTime.now())
                .build();
        
        when(pgConfigurationService.testConnection(testTenantId, testConfigId))
                .thenReturn(testResponse);
        
        // When & Then
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-connection", 
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.success").value(false))
                .andExpect(jsonPath("$.data.result").value("FAILED"))
                .andExpect(jsonPath("$.data.message").exists());
    }
    
    @Test
    @DisplayName("PG 연결 테스트 - PG 설정 없음")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testTestConnection_NotFound() throws Exception {
        // Given
        when(pgConfigurationService.testConnection(testTenantId, testConfigId))
                .thenThrow(new IllegalArgumentException("PG 설정을 찾을 수 없습니다: " + testConfigId));
        
        // When & Then
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-connection", 
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PG 설정 키 복호화 - 테넌트 경로 엔드포인트 제거 (ADMIN 도 평문 키 불가)")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testDecryptKeys_EndpointRemoved() throws Exception {
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/decrypt-keys",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isNotFound());

        verify(decryptionService, never())
                .decryptKeys(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("웹훅 시크릿 PATCH - 센터 ADMIN → 403 (OPS-only)")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testPatchWebhookSecret_CenterAdminForbidden() throws Exception {
        PgConfigurationWebhookSecretPatchRequest request = PgConfigurationWebhookSecretPatchRequest.builder()
                .webhookSecret("whsec_patch")
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchWebhookSecret(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("웹훅 시크릿 PATCH - ROLE_OPS 성공, 평문 시크릿 미응답")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testPatchWebhookSecret_OpsAllowed() throws Exception {
        doNothing().when(tenantAccessControlService).validateTenantAccess(eq(testTenantId));

        TenantPgConfigurationResponse patched = TenantPgConfigurationResponse.builder()
                .configId(testConfigId)
                .tenantId(testTenantId)
                .pgProvider(PgProvider.IAMPORT)
                .status(PgConfigurationStatus.ACTIVE)
                .approvalStatus(ApprovalStatus.APPROVED)
                .portoneWebhookSecretConfigured(true)
                .testMode(false)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(pgConfigurationService.patchWebhookSecret(eq(testTenantId), eq(testConfigId), eq("whsec_patch")))
                .thenReturn(patched);

        PgConfigurationWebhookSecretPatchRequest request = PgConfigurationWebhookSecretPatchRequest.builder()
                .webhookSecret("whsec_patch")
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.portoneWebhookSecretConfigured").value(true))
                .andExpect(content().string(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("whsec_patch"))));

        verify(pgConfigurationService).patchWebhookSecret(eq(testTenantId), eq(testConfigId), eq("whsec_patch"));
    }

    @Test
    @DisplayName("웹훅 시크릿 PATCH - ROLE_OPS + 타 테넌트 validateTenantAccess → 403")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testPatchWebhookSecret_OtherTenantForbidden() throws Exception {
        doThrow(new AccessDeniedException("해당 테넌트에 대한 접근 권한이 없습니다"))
                .when(tenantAccessControlService).validateTenantAccess(eq(testTenantId));

        PgConfigurationWebhookSecretPatchRequest request = PgConfigurationWebhookSecretPatchRequest.builder()
                .webhookSecret("whsec_patch")
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchWebhookSecret(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("PG GET 목록 - 타 테넌트 ADMIN validateTenantAccess → 403")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testGetConfigurations_OtherTenantForbidden() throws Exception {
        doThrow(new AccessDeniedException("해당 테넌트에 대한 접근 권한이 없습니다"))
                .when(tenantAccessControlService).validateTenantAccess(eq(testTenantId));

        mockMvc.perform(get("/api/v1/tenants/{tenantId}/pg-configurations", testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .getConfigurations(anyString(), any(), any());
    }

    @Test
    @DisplayName("웹훅 시크릿 PATCH - 없는 configId → 404 ENTITY_NOT_FOUND")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testPatchWebhookSecret_MissingConfigId_EntityNotFound() throws Exception {
        doNothing().when(tenantAccessControlService).validateTenantAccess(eq(testTenantId));
        when(pgConfigurationService.patchWebhookSecret(eq(testTenantId), eq(testConfigId), anyString()))
                .thenThrow(new com.coresolution.consultation.exception.EntityNotFoundException(
                        "PG 설정", testConfigId));

        PgConfigurationWebhookSecretPatchRequest request = PgConfigurationWebhookSecretPatchRequest.builder()
                .webhookSecret("whsec_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("ENTITY_NOT_FOUND"));
    }

    @Test
    @DisplayName("테스트모드 PATCH - 없는 configId → 404 ENTITY_NOT_FOUND")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testPatchTestMode_MissingConfigId_EntityNotFound() throws Exception {
        doNothing().when(tenantAccessControlService).validateTenantAccess(eq(testTenantId));
        when(pgConfigurationService.patchTestMode(eq(testTenantId), eq(testConfigId), eq(true)))
                .thenThrow(new com.coresolution.consultation.exception.EntityNotFoundException(
                        "PG 설정", testConfigId));

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-mode",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content("{\"testMode\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("ENTITY_NOT_FOUND"));
    }

    @Test
    @DisplayName("웹훅 시크릿 PATCH - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testPatchWebhookSecret_ClientForbidden() throws Exception {
        PgConfigurationWebhookSecretPatchRequest request = PgConfigurationWebhookSecretPatchRequest.builder()
                .webhookSecret("whsec_patch")
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchWebhookSecret(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("웹훅 시크릿 PATCH - CONSULTANT 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void testPatchWebhookSecret_ConsultantForbidden() throws Exception {
        PgConfigurationWebhookSecretPatchRequest request = PgConfigurationWebhookSecretPatchRequest.builder()
                .webhookSecret("whsec_patch")
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchWebhookSecret(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("웹훅 시크릿 PATCH - STAFF 403")
    @WithMockUser(roles = {"STAFF"})
    void testPatchWebhookSecret_StaffForbidden() throws Exception {
        PgConfigurationWebhookSecretPatchRequest request = PgConfigurationWebhookSecretPatchRequest.builder()
                .webhookSecret("whsec_patch")
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchWebhookSecret(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("테스트 모드 PATCH - 센터 ADMIN → 403 (OPS-only)")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testPatchTestMode_CenterAdminForbidden() throws Exception {
        PgConfigurationTestModePatchRequest request = PgConfigurationTestModePatchRequest.builder()
                .testMode(false)
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-mode",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchTestMode(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("테스트 모드 PATCH - ROLE_OPS 성공")
    @WithMockUser(authorities = {"ROLE_OPS"})
    void testPatchTestMode_OpsAllowed() throws Exception {
        doNothing().when(tenantAccessControlService).validateTenantAccess(eq(testTenantId));

        TenantPgConfigurationResponse patched = TenantPgConfigurationResponse.builder()
                .configId(testConfigId)
                .tenantId(testTenantId)
                .pgProvider(PgProvider.IAMPORT)
                .status(PgConfigurationStatus.ACTIVE)
                .approvalStatus(ApprovalStatus.APPROVED)
                .testMode(false)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(pgConfigurationService.patchTestMode(eq(testTenantId), eq(testConfigId), eq(false)))
                .thenReturn(patched);

        PgConfigurationTestModePatchRequest request = PgConfigurationTestModePatchRequest.builder()
                .testMode(false)
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-mode",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.testMode").value(false));

        verify(pgConfigurationService).patchTestMode(eq(testTenantId), eq(testConfigId), eq(false));
    }

    @Test
    @DisplayName("테스트 모드 PATCH - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testPatchTestMode_ClientForbidden() throws Exception {
        PgConfigurationTestModePatchRequest request = PgConfigurationTestModePatchRequest.builder()
                .testMode(true)
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-mode",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchTestMode(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("테스트 모드 PATCH - CONSULTANT 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void testPatchTestMode_ConsultantForbidden() throws Exception {
        PgConfigurationTestModePatchRequest request = PgConfigurationTestModePatchRequest.builder()
                .testMode(true)
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-mode",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchTestMode(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("테스트 모드 PATCH - STAFF 403")
    @WithMockUser(roles = {"STAFF"})
    void testPatchTestMode_StaffForbidden() throws Exception {
        PgConfigurationTestModePatchRequest request = PgConfigurationTestModePatchRequest.builder()
                .testMode(true)
                .build();

        mockMvc.perform(patch("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-mode",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .patchTestMode(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("PG 설정 생성 - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testCreateConfiguration_ClientForbidden() throws Exception {
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠")
                .apiKey("test-api-key")
                .secretKey("test-secret-key")
                .testMode(false)
                .build();

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations", testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .createConfiguration(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("포트원 클라이언트 설정 GET - ADMIN(SYSTEM_CONFIGURATION) 허용")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testGetActivePortOneClientConfig_AdminAllowed() throws Exception {
        PortOneClientConfigResponse clientConfig = PortOneClientConfigResponse.builder()
                .storeId("store-1")
                .channelKey("channel-key-1")
                .testMode(true)
                .build();
        when(pgConfigurationService.getActivePortOneClientConfig(testTenantId))
                .thenReturn(clientConfig);

        mockMvc.perform(get("/api/v1/tenants/{tenantId}/pg-configurations/active/portone-client-config",
                        testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.storeId").value("store-1"));
    }

    @Test
    @DisplayName("포트원 클라이언트 설정 GET - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testGetActivePortOneClientConfig_ClientForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/pg-configurations/active/portone-client-config",
                        testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never()).getActivePortOneClientConfig(anyString());
    }

    @Test
    @DisplayName("포트원 클라이언트 설정 GET - STAFF 403")
    @WithMockUser(roles = {"STAFF"})
    void testGetActivePortOneClientConfig_StaffForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/pg-configurations/active/portone-client-config",
                        testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never()).getActivePortOneClientConfig(anyString());
    }

    @Test
    @DisplayName("포트원 클라이언트 설정 GET - 미인증 401")
    void testGetActivePortOneClientConfig_Unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/tenants/{tenantId}/pg-configurations/active/portone-client-config",
                        testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isUnauthorized());

        verify(pgConfigurationService, never()).getActivePortOneClientConfig(anyString());
    }

    @Test
    @DisplayName("PG 설정 생성 - CONSULTANT 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void testCreateConfiguration_ConsultantForbidden() throws Exception {
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠")
                .apiKey("test-api-key")
                .secretKey("test-secret-key")
                .testMode(false)
                .build();

        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations", testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .createConfiguration(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("PG 설정 수정 - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testUpdateConfiguration_ClientForbidden() throws Exception {
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠")
                .apiKey("test-api-key")
                .secretKey("test-secret-key")
                .testMode(false)
                .build();

        mockMvc.perform(put("/api/v1/tenants/{tenantId}/pg-configurations/{configId}",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .updateConfiguration(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("PG 설정 수정 - CONSULTANT 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void testUpdateConfiguration_ConsultantForbidden() throws Exception {
        TenantPgConfigurationRequest request = TenantPgConfigurationRequest.builder()
                .pgProvider(PgProvider.TOSS)
                .pgName("토스페이먼츠")
                .apiKey("test-api-key")
                .secretKey("test-secret-key")
                .testMode(false)
                .build();

        mockMvc.perform(put("/api/v1/tenants/{tenantId}/pg-configurations/{configId}",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .updateConfiguration(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("PG 설정 삭제 - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testDeleteConfiguration_ClientForbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/tenants/{tenantId}/pg-configurations/{configId}",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .deleteConfiguration(anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    @DisplayName("PG 설정 삭제 - CONSULTANT 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void testDeleteConfiguration_ConsultantForbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/tenants/{tenantId}/pg-configurations/{configId}",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .deleteConfiguration(anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    @DisplayName("PG 연결 테스트 - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testTestConnection_ClientForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-connection",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .testConnection(anyString(), anyString());
    }

    @Test
    @DisplayName("PG 연결 테스트 - CONSULTANT 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void testTestConnection_ConsultantForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-connection",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isForbidden());

        verify(pgConfigurationService, never())
                .testConnection(anyString(), anyString());
    }

    @Test
    @DisplayName("PG 키 복호화 - CLIENT 403")
    @WithMockUser(roles = {"CLIENT"})
    void testDecryptKeys_ClientForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/decrypt-keys",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isNotFound());

        verify(decryptionService, never())
                .decryptKeys(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("PG 키 복호화 - CONSULTANT 403")
    @WithMockUser(roles = {"CONSULTANT"})
    void testDecryptKeys_ConsultantForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations/{configId}/decrypt-keys",
                        testTenantId, testConfigId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId))
                .andExpect(status().isNotFound());

        verify(decryptionService, never())
                .decryptKeys(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("PG 설정 생성 - ADMIN + malformed JSON → 400 고정 문구")
    @WithMockAdminSecurityContext(tenantId = "test-tenant-id")
    void testCreateConfiguration_MalformedJson_BadRequestFixedMessage() throws Exception {
        mockMvc.perform(post("/api/v1/tenants/{tenantId}/pg-configurations", testTenantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Tenant-Id", testTenantId)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        com.coresolution.consultation.constant.ApiRequestErrorMessages.INVALID_REQUEST_BODY))
                .andExpect(jsonPath("$.errorCode").value(
                        com.coresolution.consultation.constant.ApiRequestErrorMessages.CODE_INVALID_REQUEST_BODY))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Unexpected"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("JSON parse"))));

        verify(pgConfigurationService, never())
                .createConfiguration(anyString(), any(), anyString());
    }


}

