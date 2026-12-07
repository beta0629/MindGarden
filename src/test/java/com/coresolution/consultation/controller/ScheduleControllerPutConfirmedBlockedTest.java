package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.dto.ScheduleConfirmResult;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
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
import com.coresolution.core.dto.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * PUT /schedules/{id} 의 CONFIRMED 우회 차단 및 /confirm 회귀·재확정 감사로그.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleController — PUT CONFIRMED 차단·confirm 감사")
class ScheduleControllerPutConfirmedBlockedTest {

    private static final String TENANT_ID = "tenant-put-confirmed-block";
    private static final Long SCHEDULE_ID = 5101L;
    private static final Long CONSULTANT_ID = 7L;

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

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.ADMIN))
                .thenReturn(true);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.STAFF))
                .thenReturn(true);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.CONSULTANT))
                .thenReturn(false);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.CLIENT))
                .thenReturn(false);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("CONSULTANT PUT status=CONFIRMED → IllegalStateException, update 없음")
    void consultantPutConfirmed_rejected() {
        stubBookedSchedule();

        assertThatThrownBy(() -> controller.updateSchedule(
                SCHEDULE_ID, Map.of("status", ScheduleStatus.CONFIRMED.name()),
                sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_CONFIRM_VIA_CONFIRM_ENDPOINT_ONLY);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    @Test
    @DisplayName("CLIENT PUT status=CONFIRMED → 본인 일정 아님 403 또는 확정 거부")
    void clientPutConfirmed_denied() {
        stubBookedSchedule();

        assertThatThrownBy(() -> controller.updateSchedule(
                SCHEDULE_ID, Map.of("status", ScheduleStatus.CONFIRMED.name()),
                sessionOf(99L, UserRole.CLIENT)))
                .isInstanceOf(AccessDeniedException.class);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    @Test
    @DisplayName("ADMIN PUT status=CONFIRMED → 거부(confirm 경로 사용)")
    void adminPutConfirmed_rejected() {
        stubBookedSchedule();

        assertThatThrownBy(() -> controller.updateSchedule(
                SCHEDULE_ID, Map.of("status", ScheduleStatus.CONFIRMED.name()),
                sessionOf(1L, UserRole.ADMIN)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_CONFIRM_VIA_CONFIRM_ENDPOINT_ONLY);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    @Test
    @DisplayName("STAFF PUT status=CONFIRMED → 거부")
    void staffPutConfirmed_rejected() {
        stubBookedSchedule();

        assertThatThrownBy(() -> controller.updateSchedule(
                SCHEDULE_ID, Map.of("status", ScheduleStatus.CONFIRMED.name()),
                sessionOf(2L, UserRole.STAFF)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_CONFIRM_VIA_CONFIRM_ENDPOINT_ONLY);
    }

    @Test
    @DisplayName("/confirm — ADMIN 성공 + 역할 전달")
    void confirm_admin_passesRole() {
        stubBookedSchedule();
        stubConfirmResult(ScheduleStatus.CONFIRMED);

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(SCHEDULE_ID, new HashMap<>(), sessionOf(1L, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).confirmSchedule(eq(SCHEDULE_ID), anyString(), eq(UserRole.ADMIN));
        verify(auditLogService, times(1)).log(
                eq(TENANT_ID), eq(1L), eq(UserRole.ADMIN.name()), isNull(),
                eq(AuditAction.SCHEDULE_CONFIRMED), eq("SCHEDULE"), eq(SCHEDULE_ID));
    }

    @Test
    @DisplayName("/confirm — STAFF 성공")
    void confirm_staff_success() {
        stubBookedSchedule();
        stubConfirmResult(ScheduleStatus.CONFIRMED);

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(SCHEDULE_ID, new HashMap<>(), sessionOf(2L, UserRole.STAFF));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).confirmSchedule(eq(SCHEDULE_ID), anyString(), eq(UserRole.STAFF));
    }

    @Test
    @DisplayName("/confirm — 배정 CONSULTANT 성공 (PR #1991 회귀)")
    void confirm_assignedConsultant_success() {
        stubBookedSchedule();
        stubConfirmResult(ScheduleStatus.CONFIRMED);

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(
                        SCHEDULE_ID, new HashMap<>(), sessionOf(CONSULTANT_ID, UserRole.CONSULTANT));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).confirmSchedule(
                eq(SCHEDULE_ID), anyString(), eq(UserRole.CONSULTANT));
        verify(auditLogService, times(1)).log(
                eq(TENANT_ID), eq(CONSULTANT_ID), eq(UserRole.CONSULTANT.name()), isNull(),
                eq(AuditAction.SCHEDULE_CONFIRMED), eq("SCHEDULE"), eq(SCHEDULE_ID));
    }

    @Test
    @DisplayName("이미 CONFIRMED 재confirm → auditLog 0회")
    void confirm_alreadyConfirmed_noAudit() {
        Schedule already = new Schedule();
        already.setId(SCHEDULE_ID);
        already.setConsultantId(CONSULTANT_ID);
        already.setStatus(ScheduleStatus.CONFIRMED);
        when(scheduleService.findById(SCHEDULE_ID)).thenReturn(already);
        when(scheduleService.confirmSchedule(eq(SCHEDULE_ID), anyString(), any(UserRole.class)))
                .thenReturn(new ScheduleConfirmResult(already, false));

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(SCHEDULE_ID, new HashMap<>(), sessionOf(1L, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(auditLogService, never()).log(
                anyString(), any(), anyString(), any(), any(), anyString(), any());
    }


    @Test
    @DisplayName("confirm 서비스 transitioned=false → auditLog never (TOCTOU 제거 회귀)")
    void confirm_transitionedFalse_noAudit() {
        stubBookedSchedule();
        Schedule confirmed = new Schedule();
        confirmed.setId(SCHEDULE_ID);
        confirmed.setStatus(ScheduleStatus.CONFIRMED);
        when(scheduleService.confirmSchedule(eq(SCHEDULE_ID), anyString(), any(UserRole.class)))
                .thenReturn(new ScheduleConfirmResult(confirmed, false));

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(SCHEDULE_ID, new HashMap<>(), sessionOf(1L, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(auditLogService, never()).log(
                anyString(), any(), anyString(), any(), any(), anyString(), any());
    }

    private void stubBookedSchedule() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setTenantId(TENANT_ID);
        when(scheduleService.findById(SCHEDULE_ID)).thenReturn(schedule);
    }

    private void stubConfirmResult(ScheduleStatus status) {
        Schedule confirmed = new Schedule();
        confirmed.setId(SCHEDULE_ID);
        confirmed.setStatus(status);
        confirmed.setConsultantId(CONSULTANT_ID);
        lenient().when(scheduleService.confirmSchedule(eq(SCHEDULE_ID), anyString(), any(UserRole.class)))
                .thenReturn(new ScheduleConfirmResult(confirmed, true));
    }

    private MockHttpSession sessionOf(Long userId, UserRole role) {
        User user = new User();
        user.setId(userId);
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        session.setAttribute(SessionConstants.TENANT_ID, TENANT_ID);
        return session;
    }
}
