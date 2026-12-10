package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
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
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.dto.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * ADMIN|STAFF 가 date / date-range 에 userRole=CLIENT·미지원 역할을 넘길 때 500 금지(4xx) 회귀.
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("date/date-range — unsupported query role → 4xx")
class ScheduleControllerDateQueryUnsupportedRoleAuthzTest {

    private static final String TENANT_ID = "tenant-date-unsupported-role";
    private static final Long ADMIN_ID = 1L;
    private static final Long STAFF_ID = 2L;
    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);
    private static final String UNSUPPORTED_ROLE_MESSAGE = "지원하지 않는 조회 역할입니다.";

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

    private final GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler();

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.ADMIN))
                .thenReturn(true);
        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(UserRole.STAFF))
                .thenReturn(true);
        when(scheduleService.getScheduleStatisticsForAdmin(null, null))
                .thenReturn(new HashMap<>(Map.of("totalSchedules", 3L)));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    static Stream<Arguments> managerWithUnsupportedQueryRole() {
        return Stream.of(
                Arguments.of(UserRole.ADMIN, ADMIN_ID, UserRole.CLIENT.name()),
                Arguments.of(UserRole.ADMIN, ADMIN_ID, "FOO"),
                Arguments.of(UserRole.STAFF, STAFF_ID, UserRole.CLIENT.name()),
                Arguments.of(UserRole.STAFF, STAFF_ID, "UNKNOWN_ROLE"));
    }

    @ParameterizedTest(name = "session {0} date userRole={2} → IllegalArgumentException")
    @MethodSource("managerWithUnsupportedQueryRole")
    @DisplayName("date — CLIENT/미지원 역할은 4xx(IllegalArgument), 500 아님")
    void date_unsupportedRole_is4xx(UserRole sessionRole, Long userId, String queryRole) {
        when(scheduleService.findScheduleResponsesByUserRoleAndDate(eq(userId), eq(queryRole), eq(DAY)))
                .thenThrow(new IllegalArgumentException(UNSUPPORTED_ROLE_MESSAGE));

        IllegalArgumentException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> controller.getSchedulesByUserRoleAndDate(
                        userId, queryRole, DAY, sessionOf(userId, sessionRole)));
        assertThat(thrown.getMessage()).isEqualTo(UNSUPPORTED_ROLE_MESSAGE);
        assertThat(thrown.getClass()).isEqualTo(IllegalArgumentException.class);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/schedules/date/" + DAY);
        ResponseEntity<ErrorResponse> error = exceptionHandler.handleIllegalArgument(thrown, request);
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getBody()).isNotNull();
        assertThat(error.getBody().getErrorCode()).isEqualTo("ILLEGAL_ARGUMENT");
        assertThat(error.getBody().getMessage()).isEqualTo(UNSUPPORTED_ROLE_MESSAGE);
        assertThat(error.getBody().getErrorCode()).isNotEqualTo("RUNTIME_ERROR");
    }

    @ParameterizedTest(name = "session {0} date-range userRole={2} → IllegalArgumentException")
    @MethodSource("managerWithUnsupportedQueryRole")
    @DisplayName("date-range — CLIENT/미지원 역할은 4xx(IllegalArgument), 500 아님")
    void dateRange_unsupportedRole_is4xx(UserRole sessionRole, Long userId, String queryRole) {
        when(scheduleService.findScheduleResponsesByUserRoleAndDateBetween(
                        eq(userId), eq(queryRole), eq(DAY), eq(DAY)))
                .thenThrow(new IllegalArgumentException(UNSUPPORTED_ROLE_MESSAGE));

        IllegalArgumentException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> controller.getSchedulesByUserRoleAndDateRange(
                        userId, queryRole, DAY, DAY, sessionOf(userId, sessionRole)));
        assertThat(thrown.getMessage()).isEqualTo(UNSUPPORTED_ROLE_MESSAGE);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/schedules/date-range");
        ResponseEntity<ErrorResponse> error = exceptionHandler.handleIllegalArgument(thrown, request);
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getBody()).isNotNull();
        assertThat(error.getBody().getErrorCode()).isEqualTo("ILLEGAL_ARGUMENT");
        assertThat(error.getBody().getMessage()).isEqualTo(UNSUPPORTED_ROLE_MESSAGE);
        assertThat(error.getBody().getErrorCode()).isNotEqualTo("RUNTIME_ERROR");
    }

    @Test
    @DisplayName("admin/statistics — 날짜 생략 시 ADMIN 200 (날짜 필수로 400 만들지 않음)")
    void adminStatistics_withoutDates_ok() {
        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.getScheduleStatisticsForAdmin(
                        "ADMIN", null, null, null, null, null, sessionOf(ADMIN_ID, UserRole.ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(scheduleService).getScheduleStatisticsForAdmin(null, null);
        verify(scheduleService, never()).findScheduleResponsesByUserRoleAndDate(anyLong(), anyString(), any());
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
