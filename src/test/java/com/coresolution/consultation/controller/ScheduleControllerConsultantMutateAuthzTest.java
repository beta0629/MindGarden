package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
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
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
 * PUT·DELETE /schedules/consultant/{cid}/{sid} — ADMIN/STAFF 전용·소유 일치·테넌트 스코프.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleController — consultant PUT/DELETE 권한")
class ScheduleControllerConsultantMutateAuthzTest {

    private static final String TENANT_ID = "tenant-consultant-mutate-authz";
    private static final Long CONSULTANT_ID = 30L;
    private static final Long OTHER_CONSULTANT_ID = 31L;
    private static final Long SCHEDULE_ID = 4001L;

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
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("CONSULTANT 본인 cid PUT → 403, update 없음")
    void consultantPutOwn_forbidden() {
        assertThatThrownBy(() -> controller.updateConsultantSchedule(
                CONSULTANT_ID, SCHEDULE_ID, new HashMap<>(),
                sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)))
                .isInstanceOf(AccessDeniedException.class);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
        verify(scheduleService, never()).findById(anyLong());
    }

    @Test
    @DisplayName("CONSULTANT 본인 cid DELETE → 403, delete 없음")
    void consultantDeleteOwn_forbidden() {
        assertThatThrownBy(() -> controller.deleteConsultantSchedule(
                CONSULTANT_ID, SCHEDULE_ID, sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)))
                .isInstanceOf(AccessDeniedException.class);
        verify(scheduleService, never()).deleteSchedule(anyLong());
        verify(scheduleService, never()).findById(anyLong());
    }

    @Test
    @DisplayName("STAFF PUT — 소유 일치 시 성공")
    void staffPut_matchingConsultant_success() {
        stubOwnedSchedule(CONSULTANT_ID);
        Schedule updated = ownedSchedule(CONSULTANT_ID);
        when(scheduleService.updateSchedule(eq(SCHEDULE_ID), any(Schedule.class))).thenReturn(updated);

        ResponseEntity<ApiResponse<Schedule>> response = controller.updateConsultantSchedule(
                CONSULTANT_ID, SCHEDULE_ID, Map.of("title", "t"),
                sessionOf(2L, UserRole.STAFF));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).updateSchedule(eq(SCHEDULE_ID), any(Schedule.class));
    }

    @Test
    @DisplayName("ADMIN DELETE — 소유 일치 시 성공")
    void adminDelete_matchingConsultant_success() {
        stubOwnedSchedule(CONSULTANT_ID);

        ResponseEntity<ApiResponse<Void>> response = controller.deleteConsultantSchedule(
                CONSULTANT_ID, SCHEDULE_ID, sessionOf(1L, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).deleteSchedule(SCHEDULE_ID);
    }

    @Test
    @DisplayName("sid가 다른 cid 소유 → EntityNotFoundException(404 경로)")
    void put_scheduleOwnedByOtherConsultant_notFound() {
        stubOwnedSchedule(OTHER_CONSULTANT_ID);

        assertThatThrownBy(() -> controller.updateConsultantSchedule(
                CONSULTANT_ID, SCHEDULE_ID, new HashMap<>(),
                sessionOf(1L, UserRole.ADMIN)))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
    }

    @Test
    @DisplayName("타 테넌트 schedule → findById EntityNotFound 전파")
    void delete_otherTenant_notFound() {
        doThrow(new EntityNotFoundException(ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND))
                .when(scheduleService).findById(SCHEDULE_ID);

        assertThatThrownBy(() -> controller.deleteConsultantSchedule(
                CONSULTANT_ID, SCHEDULE_ID, sessionOf(1L, UserRole.ADMIN)))
                .isInstanceOf(EntityNotFoundException.class);
        verify(scheduleService, never()).deleteSchedule(anyLong());
    }

    private void stubOwnedSchedule(Long consultantId) {
        when(scheduleService.findById(SCHEDULE_ID)).thenReturn(ownedSchedule(consultantId));
    }

    private Schedule ownedSchedule(Long consultantId) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setConsultantId(consultantId);
        schedule.setStatus(ScheduleStatus.BOOKED);
        return schedule;
    }

    private MockHttpSession sessionOf(Long userId, UserRole role) {
        User user = new User();
        user.setId(userId);
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }
}
