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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;

/**
 * {@link ScheduleController#confirmSchedule} 권한 회귀 테스트.
 *
 * <p>ADMIN/STAFF 는 기존과 동일하게 허용. CONSULTANT 는 본인 배정 일정만 허용.
 * 역할은 세션 사용자에서만 읽는다. 요청 파라미터 {@code userRole} 로 위장해도 판정이 바뀌지 않는다.</p>
 *
 * @author MindGarden
 * @since 2026-06-03
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleController — 예약 확정 권한 분기(세션 역할·담당 상담사)")
class ScheduleControllerStaffPermissionTest {

    private static final String TENANT_ID = "tenant-staff-permission-1";
    private static final Long OWN_CONSULTANT_ID = 3L;
    private static final Long OTHER_CONSULTANT_ID = 99L;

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
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("STAFF 가 PUT /schedules/{id}/confirm — 200")
    void staffConfirmSchedule_200() {
        stubScheduleLookup(42L, OTHER_CONSULTANT_ID);
        stubConfirm(42L);
        Map<String, Object> body = new HashMap<>();
        body.put("adminNote", "테스트 확정");

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(42L, body, sessionOf(2L, UserRole.STAFF));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService, times(1)).confirmSchedule(eq(42L), anyString(), eq(UserRole.STAFF));
        verify(auditLogService, times(1)).log(
                eq(TENANT_ID),
                eq(2L),
                eq(UserRole.STAFF.name()),
                isNull(),
                eq(AuditAction.SCHEDULE_CONFIRMED),
                eq("SCHEDULE"),
                eq(42L));
    }

    @Test
    @DisplayName("ADMIN 이 PUT /schedules/{id}/confirm — 200 (회귀)")
    void adminConfirmSchedule_200() {
        stubScheduleLookup(43L, OTHER_CONSULTANT_ID);
        stubConfirm(43L);

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(43L, new HashMap<>(), sessionOf(1L, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService, times(1)).confirmSchedule(eq(43L), anyString(), eq(UserRole.ADMIN));
        verify(auditLogService, times(1)).log(
                eq(TENANT_ID),
                eq(1L),
                eq(UserRole.ADMIN.name()),
                isNull(),
                eq(AuditAction.SCHEDULE_CONFIRMED),
                eq("SCHEDULE"),
                eq(43L));
    }

    @Test
    @DisplayName("CONSULTANT 가 본인 배정 일정 PUT /schedules/{id}/confirm — 200")
    void consultantConfirmOwnSchedule_200() {
        stubScheduleLookup(44L, OWN_CONSULTANT_ID);
        stubConfirm(44L);

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.confirmSchedule(
                        44L, new HashMap<>(), sessionOf(OWN_CONSULTANT_ID, UserRole.CONSULTANT));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService, times(1)).confirmSchedule(
                eq(44L), anyString(), eq(UserRole.CONSULTANT));
        verify(auditLogService, times(1)).log(
                eq(TENANT_ID),
                eq(OWN_CONSULTANT_ID),
                eq(UserRole.CONSULTANT.name()),
                isNull(),
                eq(AuditAction.SCHEDULE_CONFIRMED),
                eq("SCHEDULE"),
                eq(44L));
    }

    @Test
    @DisplayName("CONSULTANT 가 타 상담사 일정 PUT /schedules/{id}/confirm — 403, 확정 없음")
    void consultantConfirmOtherSchedule_forbidden() {
        stubScheduleLookup(45L, OTHER_CONSULTANT_ID);

        assertThatThrownBy(() -> controller.confirmSchedule(
                45L, new HashMap<>(), sessionOf(OWN_CONSULTANT_ID, UserRole.CONSULTANT)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ASSIGNED_CONSULTANT_ONLY);
        verify(scheduleService, never()).confirmSchedule(anyLong(), anyString(), any());
        verify(auditLogService, never()).log(
                anyString(), any(), anyString(), any(), any(), anyString(), any());
    }

    @Test
    @DisplayName("반례(권한) — CLIENT 는 403, 확정 없음")
    void clientConfirm_forbidden() {
        stubScheduleLookup(46L, OWN_CONSULTANT_ID);

        assertThatThrownBy(() -> controller.confirmSchedule(
                46L, new HashMap<>(), sessionOf(4L, UserRole.CLIENT)))
                .isInstanceOf(AccessDeniedException.class);
        verify(scheduleService, never()).confirmSchedule(anyLong(), anyString(), any());
        verify(auditLogService, never()).log(
                anyString(), any(), anyString(), any(), any(), anyString(), any());
    }

    @Test
    @DisplayName("반례(테넌트) — 다른 기관 관리자는 403, 확정 없음")
    void adminOfOtherTenant_forbidden() {
        stubScheduleLookup(47L, OTHER_CONSULTANT_ID);
        MockHttpSession session = sessionOf(5L, UserRole.ADMIN);
        ((User) session.getAttribute(SessionConstants.USER_OBJECT)).setTenantId("tenant-other");

        assertThatThrownBy(() -> controller.confirmSchedule(47L, new HashMap<>(), session))
                .isInstanceOf(AccessDeniedException.class);
        verify(scheduleService, never()).confirmSchedule(anyLong(), anyString(), any());
        verify(auditLogService, never()).log(
                anyString(), any(), anyString(), any(), any(), anyString(), any());
    }

    // POST /schedules/auto-complete 의 역할·테넌트 분기는 ScheduleControllerAutoCompleteAuthTest 가 담당한다.
    // create/update/delete 일정 API 의 관리자 전용·본인 스코프는 기존 컨트롤러 권한·PreAuthorize 테스트가 담당한다.

    @Test
    @DisplayName("PR-O STAFF — GET /today/statistics 서비스 도달 (STATISTICS_VIEW)")
    void staffTodayStatistics_reachesService() {
        when(dynamicPermissionService.hasPermission(any(User.class), eq("STATISTICS_VIEW")))
                .thenReturn(true);
        when(scheduleService.getTodayScheduleStatistics()).thenReturn(new HashMap<>());

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.getTodayScheduleStatistics(UserRole.STAFF.name(), null, sessionOf(2L, UserRole.STAFF));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).getTodayScheduleStatistics();
    }

    @Test
    @DisplayName("PR-O CLIENT — GET /today/statistics 권한 없으면 DENIAL_MANAGER_READ_ONLY")
    void clientTodayStatistics_readDenialCopy() {
        when(dynamicPermissionService.hasPermission(any(User.class), eq("STATISTICS_VIEW")))
                .thenReturn(false);

        assertThatThrownBy(() -> controller.getTodayScheduleStatistics(
                        UserRole.CLIENT.name(), null, sessionOf(4L, UserRole.CLIENT)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
        verify(scheduleService, never()).getTodayScheduleStatistics();
    }

    private void stubScheduleLookup(Long scheduleId, Long consultantId) {
        Schedule schedule = new Schedule();
        schedule.setId(scheduleId);
        schedule.setConsultantId(consultantId);
        schedule.setStatus(ScheduleStatus.BOOKED);
        when(scheduleService.findById(eq(scheduleId))).thenReturn(schedule);
    }

    private void stubConfirm(Long id) {
        Schedule confirmed = new Schedule();
        confirmed.setId(id);
        confirmed.setStatus(ScheduleStatus.CONFIRMED);
        lenient().when(scheduleService.confirmSchedule(eq(id), anyString(), any(UserRole.class)))
                .thenReturn(new ScheduleConfirmResult(confirmed, true));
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
