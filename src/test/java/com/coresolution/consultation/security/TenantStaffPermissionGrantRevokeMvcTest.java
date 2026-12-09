package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.stream.Stream;
import com.coresolution.consultation.constant.AdminCatalogPermissions;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.PermissionGrantUserFacingMessages;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.security.TenantStaffPermissionMvcTestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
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
 * 센터 STAFF 단일 권한 grant/revoke MockMvc.
 *
 * <p>ADMIN 200 · STAFF/CONSULTANT/CLIENT 403(+ GRANT_DENIED/REVOKE_DENIED 감사) · 미인증 401 ·
 * ErpRestricted/AdminOnly 부여 403(존재검사 전 가드) · 교차 테넌트 미호출.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = TenantStaffPermissionMvcTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("Tenant STAFF 단일 권한 grant/revoke")
class TenantStaffPermissionGrantRevokeMvcTest {

    private static final String TENANT_A = "tenant-staff-perm-a";
    private static final String TENANT_B = "tenant-staff-perm-b";
    private static final String GRANT_PATH = "/api/v1/permissions/staff/grant";
    private static final String REVOKE_PATH = "/api/v1/permissions/staff/revoke";
    private static final String GRANTABLE = "MAPPING_MANAGE";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamicPermissionService dynamicPermissionService;

    @Autowired
    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_A);
        SecurityContextHolder.clearContext();
        org.mockito.Mockito.reset(dynamicPermissionService, auditLogService);

        // CatalogPermissionEvaluator: ADMIN 단락(PERMS 게이트). 비-ADMIN fail-closed.
        lenient().when(dynamicPermissionService.hasPermission(any(User.class), anyString()))
                .thenAnswer(inv -> AdminRoleUtils.isAdmin(inv.getArgument(0, User.class)));

        lenient().when(dynamicPermissionService.permissionExists(anyString())).thenReturn(true);
        lenient().when(dynamicPermissionService.revokePermissionIfPresent(eq("STAFF"), anyString()))
                .thenReturn(true);

        // 실 DPS 와 동일: OpsExclusive / ErpRestricted·AdminOnly 부여 → AccessDeniedException
        doAnswer(inv -> {
            String code = inv.getArgument(1);
            if (OpsExclusiveCatalogPermissions.isOpsExclusive(code)) {
                throw new AccessDeniedException(
                        PermissionGrantUserFacingMessages.MSG_OPS_EXCLUSIVE_NOT_GRANTABLE_TO_TENANT_ROLE);
            }
            if (ErpRestrictedPermissions.isErpRestricted(code)
                    || AdminOnlyCatalogPermissions.isAdminOnlyRestricted(code)) {
                throw new AccessDeniedException(
                        PermissionGrantUserFacingMessages.MSG_ADMIN_ONLY_NOT_GRANTABLE_TO_NON_ADMIN_ROLE);
            }
            return true;
        }).when(dynamicPermissionService).grantPermission(eq("STAFF"), anyString(), anyString());

        lenient().when(auditLogService.record(any(AuditLog.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("ADMIN grant → 200 + DPS grant + audit PERMISSION_GRANT")
    void admin_grant_returns200() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + GRANTABLE + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        verify(dynamicPermissionService)
                .grantPermission(eq("STAFF"), eq(GRANTABLE), anyString());
        verify(dynamicPermissionService).clearPermissionCache();

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).record(auditCaptor.capture());
        AuditLog logged = auditCaptor.getValue();
        assertThat(logged.getAction()).isEqualTo(AuditAction.PERMISSION_GRANT);
        assertThat(logged.getTenantId()).isEqualTo(TENANT_A);
        assertThat(logged.getActorUserId()).isEqualTo(1L);
        assertThat(logged.getMetadataJson()).contains("\"action\":\"GRANT\"");
        assertThat(logged.getMetadataJson()).doesNotContain("@");
    }

    @Test
    @DisplayName("ADMIN revoke → 200 + DPS revoke + audit PERMISSION_REVOKE")
    void admin_revoke_returns200() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);

        MvcResult result = mockMvc.perform(post(REVOKE_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + GRANTABLE + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        verify(dynamicPermissionService).revokePermissionIfPresent(eq("STAFF"), eq(GRANTABLE));
        verify(dynamicPermissionService).clearPermissionCache();

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getAction()).isEqualTo(AuditAction.PERMISSION_REVOKE);
        assertThat(auditCaptor.getValue().getMetadataJson()).contains("\"action\":\"REVOKE\"");
    }

    @Test
    @DisplayName("미인증 grant → 401")
    void unauthenticated_grant_returns401() throws Exception {
        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + GRANTABLE + "\"}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        verify(dynamicPermissionService, never())
                .grantPermission(anyString(), anyString(), anyString());
    }

    static Stream<Arguments> nonAdminDenials() {
        return Stream.of(
                Arguments.of(UserRole.STAFF, GRANT_PATH, AuditAction.PERMISSION_GRANT, "GRANT_DENIED"),
                Arguments.of(UserRole.STAFF, REVOKE_PATH, AuditAction.PERMISSION_REVOKE, "REVOKE_DENIED"),
                Arguments.of(UserRole.CONSULTANT, GRANT_PATH, AuditAction.PERMISSION_GRANT, "GRANT_DENIED"),
                Arguments.of(UserRole.CONSULTANT, REVOKE_PATH, AuditAction.PERMISSION_REVOKE,
                        "REVOKE_DENIED"),
                Arguments.of(UserRole.CLIENT, GRANT_PATH, AuditAction.PERMISSION_GRANT, "GRANT_DENIED"),
                Arguments.of(UserRole.CLIENT, REVOKE_PATH, AuditAction.PERMISSION_REVOKE, "REVOKE_DENIED")
        );
    }

    @ParameterizedTest(name = "{0} {1} → 403 + {3} 감사 1행")
    @MethodSource("nonAdminDenials")
    @DisplayName("비관리자 grant/revoke → 403 + 거부 감사 1행 (PII 없음, DPS 쓰기 미호출)")
    void nonAdmin_returns403_withDenialAudit(UserRole role, String path,
            AuditAction expectedAction, String expectedLabel) throws Exception {
        authenticate(role, TENANT_A);

        MvcResult result = mockMvc.perform(post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + GRANTABLE + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never())
                .grantPermission(anyString(), anyString(), anyString());
        verify(dynamicPermissionService, never()).revokePermissionIfPresent(anyString(), anyString());
        verify(dynamicPermissionService, never()).clearPermissionCache();

        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService, times(1)).record(auditCaptor.capture());
        AuditLog logged = auditCaptor.getValue();
        assertThat(logged.getAction()).isEqualTo(expectedAction);
        assertThat(logged.getTenantId()).isEqualTo(TENANT_A);
        assertThat(logged.getActorUserId()).isEqualTo(800L + role.ordinal());
        assertThat(logged.getActorRole()).isEqualTo(role.getValue());
        assertThat(logged.getMetadataJson())
                .contains("\"action\":\"" + expectedLabel + "\"")
                .contains("\"permissionCode\":\"" + GRANTABLE + "\"")
                .contains("\"roleName\":\"STAFF\"")
                .doesNotContain("@");
    }

    @Test
    @DisplayName("비관리자 거부 감사 저장 실패해도 403 유지(fail-closed, 500·권한 상승 없음)")
    void nonAdmin_denialAuditFailure_stillReturns403() throws Exception {
        authenticate(UserRole.STAFF, TENANT_A);
        org.mockito.Mockito.when(auditLogService.record(any(AuditLog.class)))
                .thenThrow(new IllegalStateException("audit-down"));

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + GRANTABLE + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(auditLogService, times(1)).record(any(AuditLog.class));
        verify(dynamicPermissionService, never())
                .grantPermission(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("ADMIN grant ERP_ACCESS → 403")
    void admin_grant_erpAccess_returns403() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\""
                                + ErpRestrictedPermissions.ERP_ACCESS + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("ADMIN grant OPS_SYSTEM_CONFIG → 403(400 아님) · 존재검사 전 가드 + GRANT_DENIED 감사")
    void admin_grant_opsSystemConfig_returns403() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);

        // 존재검사가 먼저면 400 이 나는 조건 — 가드가 우선이면 403
        org.mockito.Mockito.when(dynamicPermissionService
                        .permissionExists(OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG))
                .thenReturn(false);

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\""
                                + OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains(PermissionGrantUserFacingMessages.MSG_OPS_EXCLUSIVE_NOT_GRANTABLE_TO_TENANT_ROLE);
        verify(dynamicPermissionService, never()).permissionExists(anyString());
        verify(dynamicPermissionService, never())
                .grantPermission(anyString(), anyString(), anyString());
        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService, times(1)).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getAction()).isEqualTo(AuditAction.PERMISSION_GRANT);
        assertThat(auditCaptor.getValue().getMetadataJson())
                .contains("\"action\":\"GRANT_DENIED\"")
                .contains(OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG);
    }

    @Test
    @DisplayName("ADMIN grant PERMISSION_MANAGEMENT → 403 + GRANT_DENIED audit")
    void admin_grant_permissionManagement_returns403() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\""
                                + AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().getMetadataJson()).contains("GRANT_DENIED");
        assertThat(auditCaptor.getValue().getMetadataJson())
                .contains(AdminOnlyCatalogPermissions.PERMISSION_MANAGEMENT);
    }

    @Test
    @DisplayName("ADMIN grant USER_ROLE_MANAGEMENT → 403")
    void admin_grant_userRoleManagement_returns403() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\""
                                + AdminOnlyCatalogPermissions.USER_ROLE_MANAGEMENT + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("ADMIN revoke ERP_ACCESS(오부여 정리) → 200")
    void admin_revoke_restrictedOverride_returns200() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);

        MvcResult result = mockMvc.perform(post(REVOKE_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\""
                                + ErpRestrictedPermissions.ERP_ACCESS + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        verify(dynamicPermissionService)
                .revokePermissionIfPresent(eq("STAFF"), eq(ErpRestrictedPermissions.ERP_ACCESS));
    }

    @Test
    @DisplayName("ADMIN revoke 없는 코드 → 404 · revokePermission(미싱 insert) 미호출")
    void admin_revoke_missing_returns404_noInsert() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);
        org.mockito.Mockito.when(dynamicPermissionService
                        .revokePermissionIfPresent(eq("STAFF"), eq("MISSING_CODE")))
                .thenReturn(false);

        MvcResult result = mockMvc.perform(post(REVOKE_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"MISSING_CODE\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        verify(dynamicPermissionService, never())
                .revokePermission(anyString(), anyString());
        verify(dynamicPermissionService, never()).clearPermissionCache();
    }

    @Test
    @DisplayName("교차 테넌트: tenant A admin 이 tenant B context 이면 거부(DPS grant 미호출)")
    void crossTenant_contextMismatch_denies() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);
        TenantContextHolder.setTenantId(TENANT_B);

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + GRANTABLE + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        verify(dynamicPermissionService, never())
                .grantPermission(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("grant 시 TenantContext 가 actor 테넌트로 유지된 채 DPS 호출")
    void grant_keepsTenantContext_beforeDps() throws Exception {
        authenticate(UserRole.ADMIN, TENANT_A);
        TenantContextHolder.setTenantId(TENANT_A);

        doAnswer(inv -> {
            assertThat(TenantContextHolder.getTenantId()).isEqualTo(TENANT_A);
            return true;
        }).when(dynamicPermissionService).grantPermission(eq("STAFF"), eq(GRANTABLE), anyString());

        MvcResult result = mockMvc.perform(post(GRANT_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"" + GRANTABLE + "\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        verify(dynamicPermissionService, atLeastOnce())
                .grantPermission(eq("STAFF"), eq(GRANTABLE), anyString());
    }

    private static void authenticate(UserRole role, String tenantId) {
        User user = new User();
        user.setId(role == UserRole.ADMIN ? 1L : 800L + role.ordinal());
        user.setUserId("staff-perm-" + role.name().toLowerCase());
        user.setEmail(role.name().toLowerCase() + "@example.com");
        user.setName(role.name());
        user.setPassword("encoded-password-1234");
        user.setRole(role);
        user.setTenantId(tenantId);
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                user.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        token.setDetails(user);
        SecurityContextHolder.getContext().setAuthentication(token);
    }
}
