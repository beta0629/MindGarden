package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.exception.UnauthorizedException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.AmountManagementService;
import com.coresolution.consultation.service.BusinessTimeService;
import com.coresolution.consultation.service.ConsultantStatsService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.PlSqlMappingSyncService;
import com.coresolution.consultation.service.PlSqlStatisticsService;
import com.coresolution.consultation.service.StatisticsSchedulerService;
import com.coresolution.consultation.service.WellnessTemplateService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PR L — 관리자 API 권한 가드 핫픽스 역할 매트릭스.
 *
 * <p>amount-management·plsql-mapping-sync·statistics-management·business-time·wellness/test·
 * duplicate-check·consultants wrong-id 404 회귀.</p>
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR L admin API authz hotfix — 역할 가드")
class AdminApiAuthzHotfixRoleGuardTest {

    private static final String TENANT_ID = "tenant-pr-l-authz";
    private static final Long MAPPING_ID = 501L;
    private static final Long CLIENT_AS_CONSULTANT_ID = 777L;

    @Mock private AmountManagementService amountManagementService;
    @Mock private PlSqlMappingSyncService plSqlMappingSyncService;
    @Mock private PlSqlStatisticsService plSqlStatisticsService;
    @Mock private StatisticsSchedulerService statisticsSchedulerService;
    @Mock private BusinessTimeService businessTimeService;
    @Mock private WellnessTemplateService wellnessTemplateService;
    @Mock private AdminService adminService;
    @Mock private ConsultantStatsService consultantStatsService;
    @Mock private DynamicPermissionService dynamicPermissionService;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private UserRepository userRepository;
    @Mock private com.coresolution.consultation.repository.AiUsageLogRepository usageLogRepository;
    @Mock private com.coresolution.consultation.service.SystemConfigService systemConfigService;
    @Mock private com.coresolution.consultation.service.ExchangeRateService exchangeRateService;

    @Spy
    private ClientPathAccessGuard clientPathAccessGuard =
            new ClientPathAccessGuard(mock(ConsultantClientMappingRepository.class), mock(UserRepository.class));

    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    @InjectMocks private AmountManagementController amountManagementController;
    @InjectMocks private PlSqlMappingSyncController plSqlMappingSyncController;
    @InjectMocks private StatisticsManagementController statisticsManagementController;
    @InjectMocks private BusinessTimeController businessTimeController;
    @InjectMocks private AdminController adminController;

    private WellnessAdminController wellnessAdminController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        ReflectionTestUtils.setField(resourceOwnerAccessGuard, "clientPathAccessGuard", clientPathAccessGuard);
        ReflectionTestUtils.setField(resourceOwnerAccessGuard, "mappingRepository", mappingRepository);

        wellnessAdminController = new WellnessAdminController(
                wellnessTemplateService, usageLogRepository, systemConfigService, exchangeRateService);

        when(dynamicPermissionService.hasPermission(any(User.class), eq("MAPPING_VIEW")))
                .thenReturn(true);

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(MAPPING_ID);
        mapping.setTenantId(TENANT_ID);
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(mapping));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("amount-management — CLIENT·CONSULTANT 403, STAFF·ADMIN 허용, record-change 는 body changedBy 무시")
    void amountManagement_managerOnly_andIgnoresBodyChangedBy() {
        for (UserRole denied : new UserRole[] {UserRole.CLIENT, UserRole.CONSULTANT}) {
            MockHttpSession session = sessionOf(denied);
            assertDenied(() -> amountManagementController.getIntegratedAmountInfo(MAPPING_ID, session));
            assertDenied(() -> amountManagementController.checkAmountConsistency(MAPPING_ID, session));
            assertDenied(() -> amountManagementController.validateAmount(
                    MAPPING_ID, Map.of("amount", 1000), session));
            assertDenied(() -> amountManagementController.recordAmountChange(
                    MAPPING_ID, Map.of("oldAmount", 1, "newAmount", 2, "changedBy", "attacker"), session));
        }
        verifyNoInteractions(amountManagementService);

        when(amountManagementService.getIntegratedAmountInfo(MAPPING_ID)).thenReturn(Map.of("ok", true));
        when(amountManagementService.checkAmountConsistency(MAPPING_ID))
                .thenReturn(new AmountManagementService.AmountConsistencyResult(true, null, Map.of(), null));
        when(amountManagementService.validateAmount(any(), any()))
                .thenReturn(new AmountManagementService.AmountValidationResult(true, "ok", null, Map.of()));

        MockHttpSession staff = sessionOf(UserRole.STAFF);
        ((User) staff.getAttribute(SessionConstants.USER_OBJECT)).setName("staff-actor");
        amountManagementController.getIntegratedAmountInfo(MAPPING_ID, staff);
        amountManagementController.checkAmountConsistency(MAPPING_ID, staff);
        amountManagementController.validateAmount(MAPPING_ID, Map.of("amount", 1000), staff);
        amountManagementController.recordAmountChange(
                MAPPING_ID,
                Map.of("oldAmount", 1, "newAmount", 2, "changeReason", "adj", "changedBy", "attacker-body"),
                staff);

        MockHttpSession admin = sessionOf(UserRole.ADMIN);
        ((User) admin.getAttribute(SessionConstants.USER_OBJECT)).setName("admin-actor");
        amountManagementController.recordAmountChange(
                MAPPING_ID,
                Map.of("oldAmount", 3, "newAmount", 4, "changeReason", "adj2", "changedBy", "forged"),
                admin);

        verify(amountManagementService).getIntegratedAmountInfo(MAPPING_ID);
        verify(amountManagementService).checkAmountConsistency(MAPPING_ID);
        verify(amountManagementService).validateAmount(any(), eq(1000L));
        verify(amountManagementService).recordAmountChange(
                eq(MAPPING_ID), eq(1L), eq(2L), eq("adj"), eq("staff-actor"));
        verify(amountManagementService).recordAmountChange(
                eq(MAPPING_ID), eq(3L), eq(4L), eq("adj2"), eq("admin-actor"));
        verify(amountManagementService, never()).recordAmountChange(
                anyLong(), any(), any(), any(), eq("attacker-body"));
        verify(amountManagementService, never()).recordAmountChange(
                anyLong(), any(), any(), any(), eq("forged"));
        verify(amountManagementService, never()).recordAmountChange(
                anyLong(), any(), any(), any(), eq("attacker"));
    }

    @Test
    @DisplayName("plsql-mapping-sync — STAFF·CONSULTANT·CLIENT 403, ADMIN 허용")
    void plSqlMappingSync_adminOnly() {
        when(plSqlMappingSyncService.isProcedureAvailable()).thenReturn(true);
        when(plSqlMappingSyncService.validateMappingIntegrity(MAPPING_ID)).thenReturn(Map.of("ok", true));
        when(plSqlMappingSyncService.syncAllMappings()).thenReturn(Map.of("ok", true));
        when(plSqlMappingSyncService.getRefundStatistics(any(), anyString(), anyString()))
                .thenReturn(Map.of("ok", true));

        for (UserRole denied : new UserRole[] {UserRole.STAFF, UserRole.CONSULTANT, UserRole.CLIENT}) {
            MockHttpSession session = sessionOf(denied);
            assertDenied(() -> plSqlMappingSyncController.getStatus(session));
            assertDenied(() -> plSqlMappingSyncController.validateMappingIntegrity(MAPPING_ID, session));
            assertDenied(() -> plSqlMappingSyncController.syncAllMappings(session));
            assertDenied(() -> plSqlMappingSyncController.getRefundStatistics(null, "2026-01-01", "2026-01-31", session));
        }
        verifyNoInteractions(plSqlMappingSyncService);

        MockHttpSession admin = sessionOf(UserRole.ADMIN);
        plSqlMappingSyncController.getStatus(admin);
        plSqlMappingSyncController.validateMappingIntegrity(MAPPING_ID, admin);
        plSqlMappingSyncController.syncAllMappings(admin);
        plSqlMappingSyncController.getRefundStatistics(null, "2026-01-01", "2026-01-31", admin);
        verify(plSqlMappingSyncService).isProcedureAvailable();
        verify(plSqlMappingSyncService).validateMappingIntegrity(MAPPING_ID);
        verify(plSqlMappingSyncService).syncAllMappings();
        verify(plSqlMappingSyncService).getRefundStatistics(isNull(), eq("2026-01-01"), eq("2026-01-31"));
    }

    @Test
    @DisplayName("statistics-management — STAFF·CONSULTANT·CLIENT 403(읽기 포함), ADMIN 허용")
    void statisticsManagement_adminOnly() {
        when(plSqlStatisticsService.isProcedureAvailable()).thenReturn(true);
        when(statisticsSchedulerService.getSchedulerStatus()).thenReturn("OK");

        for (UserRole denied : new UserRole[] {UserRole.STAFF, UserRole.CONSULTANT, UserRole.CLIENT}) {
            MockHttpSession session = sessionOf(denied);
            assertDenied(() -> statisticsManagementController.checkPlSqlStatus(session));
            assertDenied(() -> statisticsManagementController.getSchedulerStatus(session));
            assertDenied(() -> statisticsManagementController.updateYesterdayStatistics(session));
            assertDenied(() -> statisticsManagementController.updateStatisticsForDate("2026-01-01", session));
            assertDenied(() -> statisticsManagementController.updateDailyStats(null, null, session));
            assertDenied(() -> statisticsManagementController.updateConsultantPerformance(null, null, session));
            assertDenied(() -> statisticsManagementController.runPerformanceMonitoring(null, session));
            assertDenied(() -> statisticsManagementController.validateConsistency(null, null, session));
        }
        verifyNoInteractions(plSqlStatisticsService, statisticsSchedulerService);

        MockHttpSession admin = sessionOf(UserRole.ADMIN);
        statisticsManagementController.checkPlSqlStatus(admin);
        statisticsManagementController.getSchedulerStatus(admin);
        verify(plSqlStatisticsService).isProcedureAvailable();
        verify(statisticsSchedulerService).getSchedulerStatus();
    }

    @Test
    @DisplayName("business-time — GET settings/check-time 는 ADMIN·STAFF, POST settings 는 ADMIN만; CONSULTANT·CLIENT 403")
    void businessTime_adminOnly() {
        when(businessTimeService.getAllBusinessTimeSettings()).thenReturn(Map.of("businessStartTime", "10:00"));
        when(businessTimeService.isBusinessTime(any())).thenReturn(true);
        when(businessTimeService.isLunchTime(any())).thenReturn(false);

        for (UserRole denied : new UserRole[] {UserRole.CONSULTANT, UserRole.CLIENT}) {
            MockHttpSession session = sessionOf(denied);
            assertDenied(() -> businessTimeController.getBusinessTimeSettings(session));
            assertDenied(() -> businessTimeController.checkBusinessTime("10:00", session));
            assertDenied(() -> businessTimeController.updateBusinessTimeSettings(validBusinessSettings(), session));
        }
        verifyNoInteractions(businessTimeService);

        MockHttpSession staff = sessionOf(UserRole.STAFF);
        businessTimeController.getBusinessTimeSettings(staff);
        businessTimeController.checkBusinessTime("10:00", staff);
        assertDenied(() -> businessTimeController.updateBusinessTimeSettings(validBusinessSettings(), staff));
        verify(businessTimeService, times(1)).getAllBusinessTimeSettings();
        verify(businessTimeService).isBusinessTime(any());
        verify(businessTimeService, never()).updateBusinessTimeSettings(any());

        MockHttpSession admin = sessionOf(UserRole.ADMIN);
        businessTimeController.getBusinessTimeSettings(admin);
        businessTimeController.checkBusinessTime("10:00", admin);
        businessTimeController.updateBusinessTimeSettings(validBusinessSettings(), admin);
        // GET×2 + POST 응답용 재조회 1
        verify(businessTimeService, times(3)).getAllBusinessTimeSettings();
        verify(businessTimeService, times(2)).isBusinessTime(any());
        verify(businessTimeService).updateBusinessTimeSettings(any());
    }

    @Test
    @DisplayName("wellness — 비관리자 AccessDeniedException(403), test 엔드포인트도 ADMIN 가드")
    void wellness_adminOnly_accessDeniedNotRuntime() {
        for (UserRole denied : new UserRole[] {UserRole.STAFF, UserRole.CONSULTANT, UserRole.CLIENT}) {
            MockHttpSession session = sessionOf(denied);
            assertThatThrownBy(() -> wellnessAdminController.getTemplates(session))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
            assertThatThrownBy(() -> wellnessAdminController.testWellnessContent(Map.of(), session))
                    .isInstanceOf(AccessDeniedException.class);
        }
        verifyNoInteractions(wellnessTemplateService);

        when(wellnessTemplateService.getAllActiveTemplates()).thenReturn(java.util.List.of());
        wellnessAdminController.getTemplates(sessionOf(UserRole.ADMIN));
        verify(wellnessTemplateService).getAllActiveTemplates();
    }

    @Test
    @DisplayName("duplicate-check email/phone — CONSULTANT·CLIENT 403, STAFF·ADMIN 허용")
    void duplicateCheck_managerOnly() {
        ReflectionTestUtils.setField(adminController, "clientPathAccessGuard", clientPathAccessGuard);
        ReflectionTestUtils.setField(adminController, "userRepository", userRepository);
        when(userRepository.existsByTenantIdAndEmail(eq(TENANT_ID), anyString())).thenReturn(false);

        for (UserRole denied : new UserRole[] {UserRole.CONSULTANT, UserRole.CLIENT}) {
            MockHttpSession session = sessionOf(denied);
            assertDenied(() -> adminController.checkEmailDuplicate("a@example.com", session));
            assertDenied(() -> adminController.checkPhoneDuplicate("01012345678", null, session));
        }

        adminController.checkEmailDuplicate("a@example.com", sessionOf(UserRole.STAFF));
        adminController.checkEmailDuplicate("b@example.com", sessionOf(UserRole.ADMIN));
        verify(userRepository, times(2)).existsByTenantIdAndEmail(eq(TENANT_ID), anyString());
    }

    @Test
    @DisplayName("consultants with-stats / deletion-status — CLIENT id 는 EntityNotFoundException(404 경로)")
    void consultantsWrongId_returnsNotFound() {
        ReflectionTestUtils.setField(adminController, "resourceOwnerAccessGuard", resourceOwnerAccessGuard);
        ReflectionTestUtils.setField(adminController, "consultantStatsService", consultantStatsService);
        ReflectionTestUtils.setField(adminController, "adminService", adminService);

        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CLIENT_AS_CONSULTANT_ID)))
                .thenReturn(Optional.of(clientUser(CLIENT_AS_CONSULTANT_ID)));
        ReflectionTestUtils.setField(clientPathAccessGuard, "userRepository", userRepository);

        when(consultantStatsService.getConsultantWithStats(CLIENT_AS_CONSULTANT_ID))
                .thenThrow(new EntityNotFoundException(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND));
        when(adminService.checkConsultantDeletionStatus(CLIENT_AS_CONSULTANT_ID))
                .thenThrow(new EntityNotFoundException(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND));

        MockHttpSession admin = sessionOf(UserRole.ADMIN);
        assertThatThrownBy(() -> adminController.getConsultantWithStats(CLIENT_AS_CONSULTANT_ID, admin))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND);
        assertThatThrownBy(() -> adminController.checkConsultantDeletionStatus(CLIENT_AS_CONSULTANT_ID, admin))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND);
    }

    @Test
    @DisplayName("getAllMappings 거부 문구는 조회용(DENIAL_MANAGER_READ_ONLY)")
    void getAllMappings_readDenialMessage() {
        ReflectionTestUtils.setField(adminController, "clientPathAccessGuard", clientPathAccessGuard);
        MockHttpSession client = sessionOf(UserRole.CLIENT);
        assertThatThrownBy(() -> adminController.getAllMappings(client, null, null))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
    }

    @Test
    @DisplayName("STAFF — ADMIN 전용 조회(GET) 거부 문구는 DENIAL_ADMIN_READ_ONLY 로 통일")
    void staffAdminOnlyReads_useAdminReadDenialCopy() {
        MockHttpSession staff = sessionOf(UserRole.STAFF);
        assertThatThrownBy(() -> wellnessAdminController.getTemplates(staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        assertThatThrownBy(() -> wellnessAdminController.getUsageStats(null, null, staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        assertThatThrownBy(() -> wellnessAdminController.getExchangeRate(staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        assertThatThrownBy(() -> adminController.getSessions(staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        assertThatThrownBy(() -> adminController.getSessionStatistics(staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        assertThatThrownBy(() -> adminController.getAllConsultants(staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
    }

    @Test
    @DisplayName("미인증 — amount / plsql / business-time 401 UnauthorizedException")
    void unauthenticated_unauthorized() {
        MockHttpSession empty = new MockHttpSession();
        assertThatThrownBy(() -> amountManagementController.getIntegratedAmountInfo(MAPPING_ID, empty))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> plSqlMappingSyncController.getStatus(empty))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> businessTimeController.getBusinessTimeSettings(empty))
                .isInstanceOf(UnauthorizedException.class);
    }

    private static void assertDenied(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(AccessDeniedException.class);
    }

    private MockHttpSession sessionOf(UserRole role) {
        User user = new User();
        user.setId(role.isAdmin() ? 1L : 20L + role.ordinal());
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        user.setName(role.name().toLowerCase() + "-user");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }

    private static User clientUser(Long id) {
        User user = new User();
        user.setId(id);
        user.setRole(UserRole.CLIENT);
        user.setTenantId(TENANT_ID);
        return user;
    }

    private static Map<String, Object> validBusinessSettings() {
        Map<String, Object> settings = new HashMap<>();
        settings.put("businessStartTime", "10:00");
        settings.put("businessEndTime", "20:00");
        settings.put("lunchStartTime", "12:00");
        settings.put("lunchEndTime", "13:00");
        settings.put("slotIntervalMinutes", 50);
        settings.put("minNoticeHours", 2);
        settings.put("maxAdvanceBookingDays", 30);
        settings.put("breakTimeMinutes", 10);
        return settings;
    }
}
