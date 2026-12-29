package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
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
import com.coresolution.core.dto.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * PUT /schedules/{id} — 상담사 status-only 화이트리스트(IN_PROGRESS/COMPLETED) 및 ADMIN CANCELLED 회귀.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleController — 상담사 status-only 화이트리스트")
class ScheduleControllerConsultantStatusWhitelistTest {

    private static final String TENANT_ID = "tenant-consultant-status-whitelist";
    private static final Long SCHEDULE_ID = 6201L;
    private static final Long CONSULTANT_ID = 17L;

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

    @InjectMocks
    private ScheduleController controller;

    @BeforeEach
    void setUp() {
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.ADMIN))
                .thenReturn(true);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.STAFF))
                .thenReturn(true);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.CONSULTANT))
                .thenReturn(false);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.CLIENT))
                .thenReturn(false);
        stubOwnedBookedSchedule();
        when(scheduleService.updateSchedule(eq(SCHEDULE_ID), any(Schedule.class)))
                .thenAnswer(inv -> {
                    Schedule arg = inv.getArgument(1);
                    if (arg.getId() == null) {
                        arg.setId(SCHEDULE_ID);
                    }
                    return arg;
                });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("CONSULTANT PUT status=IN_PROGRESS → SCHEDULE_MODIFY 우회로 허용")
    void consultantPutInProgress_allowed() {
        ResponseEntity<ApiResponse<Map<String, Object>>> response = controller.updateSchedule(
                SCHEDULE_ID,
                Map.of("status", ScheduleStatus.IN_PROGRESS.name()),
                sessionOf(CONSULTANT_ID, UserRole.CONSULTANT));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).updateSchedule(eq(SCHEDULE_ID), any(Schedule.class));
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("CONSULTANT PUT status=COMPLETED → SCHEDULE_MODIFY 우회로 허용")
    void consultantPutCompleted_allowed() {
        ResponseEntity<ApiResponse<Map<String, Object>>> response = controller.updateSchedule(
                SCHEDULE_ID,
                Map.of("status", ScheduleStatus.COMPLETED.name()),
                sessionOf(CONSULTANT_ID, UserRole.CONSULTANT));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).updateSchedule(eq(SCHEDULE_ID), any(Schedule.class));
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @ParameterizedTest(name = "CONSULTANT PUT status={0} → 403")
    @EnumSource(
            value = ScheduleStatus.class,
            names = {
                "CANCELLED",
                "BOOKED",
                "AVAILABLE",
                "TENTATIVE_PENDING_PAYMENT",
                "VACATION"
            })
    @DisplayName("CONSULTANT status-only 화이트리스트 외 → 403")
    void consultantPutNonWhitelisted_forbidden(ScheduleStatus status) {
        assertThatThrownBy(() -> controller.updateSchedule(
                SCHEDULE_ID,
                Map.of("status", status.name()),
                sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ScheduleServiceUserFacingMessages
                        .MSG_CONSULTANT_STATUS_ONLY_IN_PROGRESS_OR_COMPLETED);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    @Test
    @DisplayName("ADMIN PUT status=CANCELLED → SCHEDULE_MODIFY 경로로 허용(회귀)")
    void adminPutCancelled_allowedViaScheduleModify() {
        ResponseEntity<ApiResponse<Map<String, Object>>> response = controller.updateSchedule(
                SCHEDULE_ID,
                Map.of("status", ScheduleStatus.CANCELLED.name()),
                sessionOf(1L, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).updateSchedule(eq(SCHEDULE_ID), any(Schedule.class));
    }

    @Test
    @DisplayName("STAFF PUT status=BOOKED → SCHEDULE_MODIFY 경로로 허용(회귀)")
    void staffPutBooked_allowedViaScheduleModify() {
        // STAFF는 ADMIN과 달리 자동 허용 없음 — DB role_permissions SSOT mock
        when(dynamicPermissionService.hasPermission(any(User.class), eq("SCHEDULE_MODIFY")))
                .thenReturn(true);

        ResponseEntity<ApiResponse<Map<String, Object>>> response = controller.updateSchedule(
                SCHEDULE_ID,
                Map.of("status", ScheduleStatus.BOOKED.name()),
                sessionOf(2L, UserRole.STAFF));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).updateSchedule(eq(SCHEDULE_ID), any(Schedule.class));
        verify(dynamicPermissionService).hasPermission(any(User.class), eq("SCHEDULE_MODIFY"));
    }

    @Test
    @DisplayName("ADMIN PUT CANCELLED — 취소 구분을 전달하고, 없으면 미기록(null)으로 둔다")
    void adminPutCancelled_passesCancellationCategory() {
        controller.updateSchedule(SCHEDULE_ID,
                Map.of("status", ScheduleStatus.CANCELLED.name(), "cancellationCategory", "CENTER"),
                sessionOf(1L, UserRole.ADMIN));
        stubOwnedBookedSchedule();
        controller.updateSchedule(SCHEDULE_ID,
                Map.of("status", ScheduleStatus.CANCELLED.name(), "description", "센터 사정"),
                sessionOf(1L, UserRole.ADMIN));

        ArgumentCaptor<Schedule> saved = ArgumentCaptor.forClass(Schedule.class);
        verify(scheduleService, times(2)).updateSchedule(eq(SCHEDULE_ID), saved.capture());
        assertThat(saved.getAllValues()).extracting(Schedule::getCancellationCategory)
                .containsExactly(ScheduleCancellationCategory.CENTER, null);
    }

    @Test
    @DisplayName("정해지지 않은 취소 구분은 400 사유로 거절한다")
    void unknownCancellationCategory_rejected() {
        assertThatThrownBy(() -> controller.updateSchedule(SCHEDULE_ID,
                Map.of("status", ScheduleStatus.CANCELLED.name(), "cancellationCategory", "HOLIDAY"),
                sessionOf(1L, UserRole.ADMIN)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_CANCELLATION_CATEGORY_INVALID);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    @Test
    @DisplayName("CONSULTANT 는 취소 구분을 함께 보내도 status-only 취소 거절(403)을 피할 수 없다")
    void consultantCancelWithCategory_forbidden() {
        assertThatThrownBy(() -> controller.updateSchedule(SCHEDULE_ID,
                Map.of("status", ScheduleStatus.CANCELLED.name(), "cancellationCategory", "CENTER"),
                sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)))
                .isInstanceOf(AccessDeniedException.class);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    private void stubOwnedBookedSchedule() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(88L);
        schedule.setDate(LocalDate.now().plusDays(1));
        schedule.setStartTime(LocalTime.of(10, 0));
        schedule.setEndTime(LocalTime.of(11, 0));
        schedule.setStatus(ScheduleStatus.BOOKED);
        when(scheduleService.findById(SCHEDULE_ID)).thenReturn(schedule);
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
