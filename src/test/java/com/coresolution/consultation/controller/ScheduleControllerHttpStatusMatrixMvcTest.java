package com.coresolution.consultation.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ScheduleConfirmResult;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.ClientScheduleNoteRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultantAvailabilityService;
import com.coresolution.consultation.service.ConsultantDashboardService;
import com.coresolution.consultation.service.ConsultationRecordDraftService;
import com.coresolution.consultation.service.ConsultationRecordService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.InstitutionLinkConsultationLogWriteRouter;
import com.coresolution.consultation.service.RoleCommonCodeAuthorizationService;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * ScheduleController HTTP 상태코드 매트릭스 — PUT CONFIRMED 거부·/confirm 권한·실측 고정.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleController — HTTP 상태 매트릭스")
class ScheduleControllerHttpStatusMatrixMvcTest {

    private static final String TENANT_A = "tenant-schedule-http-a";
    private static final String TENANT_B = "tenant-schedule-http-b";
    private static final Long SCHEDULE_ID = 6101L;
    private static final Long CONSULTANT_ID = 30L;
    private static final Long OTHER_CONSULTANT_ID = 31L;
    private static final String UPDATE_URL = "/api/v1/schedules/" + SCHEDULE_ID;
    private static final String CONFIRM_URL = UPDATE_URL + "/confirm";
    private static final String CONFIRMED_BODY = "{\"status\":\"CONFIRMED\"}";
    private static final String CONFIRM_BODY = "{\"adminNote\":\"입금 확인\"}";

    @Mock private ScheduleService scheduleService;
    @Mock private AdminService adminService;
    @Mock private ConsultationRecordService consultationRecordService;
    @Mock private InstitutionLinkConsultationLogWriteRouter institutionLinkConsultationLogWriteRouter;
    @Mock private ConsultationRecordDraftService consultationRecordDraftService;
    @Mock private CommonCodeService commonCodeService;
    @Mock private RoleCommonCodeAuthorizationService roleCommonCodeAuthorizationService;
    @Mock private ConsultantAvailabilityService consultantAvailabilityService;
    @Mock private DynamicPermissionService dynamicPermissionService;
    @Mock private UserRepository userRepository;
    @Mock private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;
    @Mock private ObjectMapper objectMapper;
    @Mock private ConsultantDashboardService consultantDashboardService;
    @Mock private ClientScheduleNoteRepository clientScheduleNoteRepository;
    @Mock private ConsultantClientMappingRepository consultantClientMappingRepository;
    @Mock private AuditLogService auditLogService;

    @Spy
    private ClientPathAccessGuard clientPathAccessGuard = new ClientPathAccessGuard(
            mock(ConsultantClientMappingRepository.class), mock(UserRepository.class));

    @InjectMocks
    private ScheduleController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
        TenantContextHolder.setTenantId(TENANT_A);

        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.ADMIN))
                .thenReturn(true);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.STAFF))
                .thenReturn(true);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.CONSULTANT))
                .thenReturn(false);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.CLIENT))
                .thenReturn(false);

        stubBookedSchedule();

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    // ------------------------------------------------ PUT /{id} status=CONFIRMED
    @Test
    @DisplayName("PUT CONFIRMED — 비로그인 → AccessDenied GEH 403 (ownership/auth 선차단)")
    void putConfirmed_anonymous_forbidden() throws Exception {
        mockMvc.perform(put(UPDATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRMED_BODY))
                .andExpect(status().isForbidden());
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("putConfirmedForbiddenCallers")
    @DisplayName("PUT CONFIRMED — ownership/auth 선차단 → 403 (CONFIRMED 게이트 미도달)")
    void putConfirmed_roleDenied_forbidden(String label, User caller) throws Exception {
        mockMvc.perform(put(UPDATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRMED_BODY)
                        .session(sessionOf(caller)))
                .andExpect(status().isForbidden());
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    static Stream<Arguments> putConfirmedForbiddenCallers() {
        return Stream.of(
                Arguments.of("CLIENT", user(99L, UserRole.CLIENT, TENANT_A)),
                Arguments.of("비배정 CONSULTANT", user(OTHER_CONSULTANT_ID, UserRole.CONSULTANT, TENANT_A)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("putConfirmedBadRequestCallers")
    @DisplayName("PUT CONFIRMED — 권한 통과 가능 역할 → IllegalState GEH 400 (confirm 전용)")
    void putConfirmed_authorizedRoles_badRequest(String label, User caller) throws Exception {
        mockMvc.perform(put(UPDATE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRMED_BODY)
                        .session(sessionOf(caller)))
                .andExpect(status().isBadRequest());
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    static Stream<Arguments> putConfirmedBadRequestCallers() {
        return Stream.of(
                Arguments.of("ADMIN", user(1L, UserRole.ADMIN, TENANT_A)),
                Arguments.of("STAFF", user(2L, UserRole.STAFF, TENANT_A)),
                Arguments.of("배정 CONSULTANT(본인 일정)", user(CONSULTANT_ID, UserRole.CONSULTANT, TENANT_A)));
    }

    // ----------------------------------------------------------- PUT /{id}/confirm
    @Test
    @DisplayName("confirm — 비로그인 → UnauthorizedException GEH 401 [의도 403과 다름·구멍]")
    void confirm_anonymous_unauthorized() throws Exception {
        // ClientPathAccessGuard.requireCaller → UnauthorizedException → 401
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY))
                .andExpect(status().isUnauthorized());
        verify(scheduleService, never()).confirmSchedule(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("confirm — CLIENT → 403")
    void confirm_client_forbidden() throws Exception {
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY)
                        .session(sessionOf(user(99L, UserRole.CLIENT, TENANT_A))))
                .andExpect(status().isForbidden());
        verify(scheduleService, never()).confirmSchedule(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("confirm — 비배정 CONSULTANT → 403")
    void confirm_otherConsultant_forbidden() throws Exception {
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY)
                        .session(sessionOf(user(OTHER_CONSULTANT_ID, UserRole.CONSULTANT, TENANT_A))))
                .andExpect(status().isForbidden());
        verify(scheduleService, never()).confirmSchedule(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("confirm — ADMIN 200")
    void confirm_admin_ok() throws Exception {
        stubConfirm(true);
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY)
                        .session(sessionOf(user(1L, UserRole.ADMIN, TENANT_A))))
                .andExpect(status().isOk());
        verify(scheduleService).confirmSchedule(eq(SCHEDULE_ID), anyString(), eq(UserRole.ADMIN));
    }

    @Test
    @DisplayName("confirm — STAFF 200")
    void confirm_staff_ok() throws Exception {
        stubConfirm(true);
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY)
                        .session(sessionOf(user(2L, UserRole.STAFF, TENANT_A))))
                .andExpect(status().isOk());
        verify(scheduleService).confirmSchedule(eq(SCHEDULE_ID), anyString(), eq(UserRole.STAFF));
    }

    @Test
    @DisplayName("confirm — 배정 CONSULTANT 본인 200 (#1991)")
    void confirm_assignedConsultant_ok() throws Exception {
        stubConfirm(true);
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY)
                        .session(sessionOf(user(CONSULTANT_ID, UserRole.CONSULTANT, TENANT_A))))
                .andExpect(status().isOk());
        verify(scheduleService).confirmSchedule(eq(SCHEDULE_ID), anyString(), eq(UserRole.CONSULTANT));
    }

    @Test
    @DisplayName("confirm — transitioned=false → 200 + audit never")
    void confirm_transitionedFalse_noAudit() throws Exception {
        stubConfirm(false);
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY)
                        .session(sessionOf(user(1L, UserRole.ADMIN, TENANT_A))))
                .andExpect(status().isOk());
        verify(auditLogService, never()).log(
                anyString(), any(), anyString(), any(), any(), anyString(), any());
    }

    @Test
    @DisplayName("confirm — 다른 테넌트 ADMIN + TenantContext 불일치 → 403")
    void confirm_otherTenantAdmin_forbidden() throws Exception {
        User adminB = user(900L, UserRole.ADMIN, TENANT_B);
        // TenantContextHolder=TENANT_A, caller.tenant=TENANT_B → resolveTenantId deny
        mockMvc.perform(put(CONFIRM_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CONFIRM_BODY)
                        .session(sessionOf(adminB)))
                .andExpect(status().isForbidden());
        verify(scheduleService, never()).confirmSchedule(anyLong(), anyString(), any());
    }

    private void stubBookedSchedule() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setTenantId(TENANT_A);
        when(scheduleService.findById(SCHEDULE_ID)).thenReturn(schedule);
    }

    private void stubConfirm(boolean transitioned) {
        Schedule confirmed = new Schedule();
        confirmed.setId(SCHEDULE_ID);
        confirmed.setConsultantId(CONSULTANT_ID);
        confirmed.setStatus(ScheduleStatus.CONFIRMED);
        confirmed.setTenantId(TENANT_A);
        lenient().when(scheduleService.confirmSchedule(eq(SCHEDULE_ID), anyString(), any(UserRole.class)))
                .thenReturn(new ScheduleConfirmResult(confirmed, transitioned));
    }

    private static MockHttpSession sessionOf(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        session.setAttribute(SessionConstants.TENANT_ID, user.getTenantId());
        return session;
    }

    private static User user(long id, UserRole role, String tenantId) {
        User u = new User();
        u.setId(id);
        u.setUserId("u-" + id);
        u.setRole(role);
        u.setTenantId(tenantId);
        return u;
    }
}
