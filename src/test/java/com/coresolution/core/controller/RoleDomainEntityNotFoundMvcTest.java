package com.coresolution.core.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.Optional;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.BranchRepository;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.RolePermission;
import com.coresolution.core.domain.TenantRole;
import com.coresolution.core.domain.UserRoleAssignment;
import com.coresolution.core.repository.RolePermissionRepository;
import com.coresolution.core.repository.RoleTemplateRepository;
import com.coresolution.core.repository.TenantRoleRepository;
import com.coresolution.core.repository.UserRoleAssignmentRepository;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.impl.RolePermissionServiceImpl;
import com.coresolution.core.service.impl.TenantRoleServiceImpl;
import com.coresolution.core.service.impl.UserRoleAssignmentServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 역할·권한 도메인 미존재 입력 → 500(RUNTIME_ERROR) 이 아닌 404 ENTITY_NOT_FOUND.
 *
 * <p>실 컨트롤러 + 실 서비스 구현(리포지토리만 mock) + {@link GlobalExceptionHandler}.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("역할·권한 도메인 — 미존재 엔티티 404 ENTITY_NOT_FOUND")
class RoleDomainEntityNotFoundMvcTest {

    private static final String TENANT = "tenant-entity-404";
    private static final String ROLE_ID = "role-in-tenant";
    private static final String ENTITY_NOT_FOUND = "ENTITY_NOT_FOUND";
    private static final long OWNER_USER_ID = 10L;
    private static final long OTHER_USER_ID = 11L;

    private MockMvc mockMvc;
    private MockHttpSession adminSession;

    private RolePermissionRepository rolePermissionRepository;
    private TenantRoleRepository tenantRoleRepository;
    private RoleTemplateRepository roleTemplateRepository;
    private UserRoleAssignmentRepository assignmentRepository;
    private DynamicPermissionService dynamicPermissionService;

    @BeforeEach
    void setUp() {
        rolePermissionRepository = mock(RolePermissionRepository.class);
        tenantRoleRepository = mock(TenantRoleRepository.class);
        roleTemplateRepository = mock(RoleTemplateRepository.class);
        assignmentRepository = mock(UserRoleAssignmentRepository.class);
        dynamicPermissionService = mock(DynamicPermissionService.class);
        TenantAccessControlService accessControlService = mock(TenantAccessControlService.class);

        RolePermissionServiceImpl rolePermissionService = new RolePermissionServiceImpl(
                rolePermissionRepository, tenantRoleRepository, accessControlService,
                dynamicPermissionService);
        TenantRoleServiceImpl tenantRoleService = new TenantRoleServiceImpl(
                tenantRoleRepository, roleTemplateRepository, rolePermissionRepository,
                assignmentRepository, accessControlService);
        UserRoleAssignmentServiceImpl assignmentService = new UserRoleAssignmentServiceImpl(
                assignmentRepository, tenantRoleRepository, mock(BranchRepository.class),
                accessControlService);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new TenantPermissionManagementController(rolePermissionService),
                        new TenantRoleManagementController(tenantRoleService, roleTemplateRepository),
                        new UserRoleAssignmentController(assignmentService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        User admin = new User();
        admin.setId(1L);
        admin.setUserId("admin-entity-404");
        admin.setRole(UserRole.ADMIN);
        admin.setTenantId(TENANT);
        adminSession = new MockHttpSession();
        adminSession.setAttribute(SessionConstants.USER_OBJECT, admin);
        TenantContextHolder.setTenantId(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("addPermission 모르는 permissionCode → 404 ENTITY_NOT_FOUND · 저장 없음")
    void addPermission_unknownCode_returns404() throws Exception {
        TenantRole role = TenantRole.builder().tenantRoleId(ROLE_ID).tenantId(TENANT).build();
        when(tenantRoleRepository.findByTenantRoleIdAndIsDeletedFalse(ROLE_ID))
                .thenReturn(Optional.of(role));
        when(dynamicPermissionService.permissionExists("NOT_A_REAL_CODE")).thenReturn(false);

        MvcResult result = mockMvc.perform(post("/api/v1/tenant/roles/" + ROLE_ID + "/permissions")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"NOT_A_REAL_CODE\",\"scope\":\"TENANT\"}"))
                .andExpect(jsonPath("$.errorCode").value(ENTITY_NOT_FOUND))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        verify(rolePermissionRepository, never()).save(any(RolePermission.class));
    }

    @Test
    @DisplayName("addPermission 카탈로그에 있는 코드는 정상 201")
    void addPermission_knownCode_returns201() throws Exception {
        // USER_MANAGE 는 AdminOnly — rejectRestrictedPermissionCode 가 403.
        // CLIENT_MANAGE 는 Erp/AdminOnly/OpsExclusive 밖 일반 운영 코드.
        TenantRole role = TenantRole.builder().tenantRoleId(ROLE_ID).tenantId(TENANT).build();
        when(tenantRoleRepository.findByTenantRoleIdAndIsDeletedFalse(ROLE_ID))
                .thenReturn(Optional.of(role));
        when(dynamicPermissionService.permissionExists("CLIENT_MANAGE")).thenReturn(true);
        when(rolePermissionRepository.save(any(RolePermission.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        MvcResult result = mockMvc.perform(post("/api/v1/tenant/roles/" + ROLE_ID + "/permissions")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permissionCode\":\"CLIENT_MANAGE\",\"scope\":\"TENANT\"}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
    }

    @Test
    @DisplayName("createRoleFromTemplate 가짜 roleTemplateId → 404 ENTITY_NOT_FOUND")
    void createRoleFromTemplate_unknownTemplate_returns404() throws Exception {
        when(roleTemplateRepository.findByRoleTemplateIdAndIsDeletedFalse("fake-template"))
                .thenReturn(Optional.empty());

        MvcResult result = mockMvc.perform(post("/api/v1/tenant/roles/from-template/fake-template")
                        .session(adminSession))
                .andExpect(jsonPath("$.errorCode").value(ENTITY_NOT_FOUND))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        verify(tenantRoleRepository, never()).save(any(TenantRole.class));
    }

    @Test
    @DisplayName("revokeRole 가짜 assignmentId → 404 ENTITY_NOT_FOUND")
    void revokeRole_unknownAssignment_returns404() throws Exception {
        when(assignmentRepository.findByAssignmentIdAndIsDeletedFalse(anyString()))
                .thenReturn(Optional.empty());

        MvcResult result = mockMvc.perform(
                        delete("/api/v1/users/" + OWNER_USER_ID + "/roles/fake-assignment")
                                .session(adminSession))
                .andExpect(jsonPath("$.errorCode").value(ENTITY_NOT_FOUND))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    @DisplayName("revokeRole userId 불일치 → 404 ENTITY_NOT_FOUND · 삭제 없음")
    void revokeRole_userMismatch_returns404() throws Exception {
        UserRoleAssignment assignment = UserRoleAssignment.builder()
                .assignmentId("assign-1")
                .userId(OWNER_USER_ID)
                .tenantId(TENANT)
                .tenantRoleId(ROLE_ID)
                .build();
        when(assignmentRepository.findByAssignmentIdAndIsDeletedFalse("assign-1"))
                .thenReturn(Optional.of(assignment));

        MvcResult result = mockMvc.perform(
                        delete("/api/v1/users/" + OTHER_USER_ID + "/roles/assign-1")
                                .session(adminSession))
                .andExpect(jsonPath("$.errorCode").value(ENTITY_NOT_FOUND))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        verify(assignmentRepository, never()).save(any(UserRoleAssignment.class));
    }
}
