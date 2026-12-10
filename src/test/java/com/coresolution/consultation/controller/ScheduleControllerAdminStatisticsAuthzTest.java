package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * GET /api/v1/schedules/admin/statistics — 세션 ADMIN|STAFF 전용·위조 userRole 무시 회귀.
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("admin/statistics — ADMIN|STAFF gate · forged userRole")
class ScheduleControllerAdminStatisticsAuthzTest {

    private static final String TENANT_ID = "tenant-admin-stats-authz";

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
        when(scheduleService.getScheduleStatisticsForAdmin(any(), any()))
                .thenReturn(new HashMap<>(Map.of("totalSchedules", 1L)));
        when(scheduleService.getScheduleStatisticsForAdmin(isNull(), isNull()))
                .thenReturn(new HashMap<>(Map.of("totalSchedules", 1L)));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    static Stream<Arguments> managerRoles() {
        return Stream.of(
                Arguments.of(UserRole.ADMIN, "ADMIN"),
                Arguments.of(UserRole.ADMIN, "CONSULTANT"),
                Arguments.of(UserRole.ADMIN, null),
                Arguments.of(UserRole.STAFF, "STAFF"),
                Arguments.of(UserRole.STAFF, "ADMIN"),
                Arguments.of(UserRole.STAFF, null));
    }

    static Stream<Arguments> deniedRolesWithForgedUserRole() {
        return Stream.of(
                Arguments.of(UserRole.CONSULTANT, "ADMIN"),
                Arguments.of(UserRole.CONSULTANT, "STAFF"),
                Arguments.of(UserRole.CONSULTANT, null),
                Arguments.of(UserRole.CLIENT, "ADMIN"),
                Arguments.of(UserRole.CLIENT, "STAFF"),
                Arguments.of(UserRole.CLIENT, null));
    }

    @ParameterizedTest(name = "session {0} + forged userRole={1} → 200")
    @MethodSource("managerRoles")
    @DisplayName("세션 ADMIN|STAFF — 위조 userRole 무시, 통계 200 (날짜 생략 포함)")
    void manager_allowed(UserRole sessionRole, String forgedUserRole) {
        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.getScheduleStatisticsForAdmin(
                        forgedUserRole, null, null, null, null, null,
                        sessionOf(10L + sessionRole.ordinal(), sessionRole));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).getScheduleStatisticsForAdmin(null, null);
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @ParameterizedTest(name = "session {0} + forged userRole={1} → DENIAL_MANAGER_READ_ONLY")
    @MethodSource("deniedRolesWithForgedUserRole")
    @DisplayName("세션 CONSULTANT|CLIENT — 위조 userRole 무시, DENIAL_MANAGER_READ_ONLY")
    void consultantOrClient_denied(UserRole sessionRole, String forgedUserRole) {
        assertThatThrownBy(() -> controller.getScheduleStatisticsForAdmin(
                        forgedUserRole, null, null, null, null, null,
                        sessionOf(40L + sessionRole.ordinal(), sessionRole)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);

        verify(scheduleService, never()).getScheduleStatisticsForAdmin(any(), any());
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
