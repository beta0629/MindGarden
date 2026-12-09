package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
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
 * PR-P — GET /api/v1/schedules/today/statistics 세션 역할 스코프·위조 userRole 무시 회귀.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-P today/statistics — 세션 역할 스코프·위조 userRole")
class ScheduleControllerTodayStatisticsSessionRoleAuthzTest {

    private static final String TENANT_ID = "tenant-pr-p-today-stats";
    private static final Long CONSULTANT_ID = 30L;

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
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        when(scheduleService.getTodayScheduleStatisticsByConsultant(anyLong()))
                .thenReturn(new HashMap<>(Map.of("scope", "consultant")));
        when(scheduleService.getConsultantWeeklyTrend(anyLong(), anyInt()))
                .thenReturn(new ArrayList<>());
        when(scheduleService.getTodayScheduleStatistics())
                .thenReturn(new HashMap<>(Map.of("scope", "center")));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("STATISTICS_VIEW")))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    static Stream<String> forgedUserRoles() {
        return Stream.of(
                UserRole.STAFF.name(),
                UserRole.CLIENT.name(),
                UserRole.ADMIN.name(),
                UserRole.CONSULTANT.name(),
                "",
                "FOO",
                null);
    }

    @ParameterizedTest(name = "session CONSULTANT + forged userRole={0} → consultant self scope")
    @MethodSource("forgedUserRoles")
    @DisplayName("세션 CONSULTANT — 위조 userRole 무시, 본인 통계만")
    void sessionConsultant_ignoresForgedUserRole(String forgedUserRole) {
        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.getTodayScheduleStatistics(
                        forgedUserRole, null, sessionOf(CONSULTANT_ID, UserRole.CONSULTANT));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).getTodayScheduleStatisticsByConsultant(CONSULTANT_ID);
        verify(scheduleService, never()).getTodayScheduleStatistics();
        verify(scheduleService, never()).getTodayScheduleStatisticsByTenant(any());
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), eq("STATISTICS_VIEW"));
    }

    @ParameterizedTest(name = "session CLIENT + forged userRole={0} → DENIAL_MANAGER_READ_ONLY")
    @MethodSource("forgedUserRoles")
    @DisplayName("세션 CLIENT — 위조 userRole 무시, 항상 DENIAL_MANAGER_READ_ONLY")
    void sessionClient_alwaysDenied(String forgedUserRole) {
        when(dynamicPermissionService.hasPermission(any(User.class), eq("STATISTICS_VIEW")))
                .thenReturn(false);

        assertThatThrownBy(() -> controller.getTodayScheduleStatistics(
                        forgedUserRole, null, sessionOf(40L, UserRole.CLIENT)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);

        verify(scheduleService, never()).getTodayScheduleStatisticsByConsultant(anyLong());
        verify(scheduleService, never()).getTodayScheduleStatistics();
        verify(scheduleService, never()).getTodayScheduleStatisticsByTenant(any());
    }

    @ParameterizedTest(name = "session ADMIN + forged userRole={0} → center-wide")
    @MethodSource("forgedUserRoles")
    @DisplayName("세션 ADMIN — 위조 userRole 무시, 센터 전체 통계")
    void sessionAdmin_centerWide(String forgedUserRole) {
        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.getTodayScheduleStatistics(
                        forgedUserRole, null, sessionOf(1L, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).getTodayScheduleStatistics();
        verify(scheduleService, never()).getTodayScheduleStatisticsByConsultant(anyLong());
    }

    @ParameterizedTest(name = "session STAFF + forged userRole={0} → center-wide when STATISTICS_VIEW")
    @MethodSource("forgedUserRoles")
    @DisplayName("세션 STAFF — STATISTICS_VIEW 있으면 센터 전체 (위조 userRole 무시)")
    void sessionStaff_centerWideWithStatisticsView(String forgedUserRole) {
        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.getTodayScheduleStatistics(
                        forgedUserRole, null, sessionOf(2L, UserRole.STAFF));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).getTodayScheduleStatistics();
        verify(scheduleService, never()).getTodayScheduleStatisticsByConsultant(anyLong());
        verify(dynamicPermissionService, times(1))
                .hasPermission(any(User.class), eq("STATISTICS_VIEW"));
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
