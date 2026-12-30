package com.coresolution.consultation.service.impl;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.BranchRepository;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultantRepository;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.VacationRepository;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultantAvailabilityService;
import com.coresolution.consultation.service.ConsultationMessageService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.PackageSessionAllocationService;
import com.coresolution.consultation.service.PlSqlScheduleValidationService;
import com.coresolution.consultation.service.ScheduleChangeNotificationDebounceService;
import com.coresolution.consultation.service.ScheduleCreatedNotificationHelper;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.consultation.service.SessionSyncService;
import com.coresolution.consultation.service.StatisticsService;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.DashboardIntegrationService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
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
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 예약 생성 시 명시 mappingId — 월 정액·회기권 공존 및 검증.
 *
 * @author CoreSolution
 * @since 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleServiceImpl — 명시 bookingMappingId")
class ScheduleServiceImplExplicitBookingMappingIdTest {

    private static final LocalDate CONSULTATION_DATE = LocalDate.of(2026, 12, 20);
    private static final String TENANT_ID = "tenant-explicit-map-1";
    private static final Long CONSULTANT_ID = 511L;
    private static final Long CLIENT_ID = 622L;
    private static final Long MONTHLY_MAPPING_ID = 801L;
    private static final Long SESSION_MAPPING_ID = 802L;

    @Mock private ScheduleRepository scheduleRepository;
    @Mock private TenantAccessControlService accessControlService;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private ConsultantRepository consultantRepository;
    @Mock private ClientRepository clientRepository;
    @Mock private UserRepository userRepository;
    @Mock private VacationRepository vacationRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private CommonCodeService commonCodeService;
    @Mock private ConsultantAvailabilityService consultantAvailabilityService;
    @Mock private SessionSyncService sessionSyncService;
    @Mock private StatisticsService statisticsService;
    @Mock private ConsultationMessageService consultationMessageService;
    @Mock private DashboardIntegrationService dashboardIntegrationService;
    @Mock private ConsultationRecordRepository consultationRecordRepository;
    @Mock private PlSqlScheduleValidationService plSqlScheduleValidationService;
    @Mock private UserPersonalDataCacheService userPersonalDataCacheService;
    @Mock private NotificationService notificationService;
    @Mock private ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper;
    @Mock private ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService;
    @Mock private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;
    @Mock private PackageSessionAllocationService packageSessionAllocationService;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        ScheduleSessionClockFixtures.pinBeforeFixtures(scheduleService);
        ReflectionTestUtils.setField(scheduleService, "packageSessionAllocationService", packageSessionAllocationService);
        when(consultantAvailabilityService.isConsultantOnVacation(
                eq(CONSULTANT_ID), any(LocalDate.class), any(LocalTime.class), any(LocalTime.class)))
                .thenReturn(false);
        when(scheduleRepository.findByTenantIdAndConsultantIdAndDate(
                eq(TENANT_ID), eq(CONSULTANT_ID), any(LocalDate.class)))
                .thenReturn(List.of());
        when(mappingRepository.findByTenantIdAndStatus(anyString(), any())).thenReturn(List.of());
        when(packageSessionAllocationService.resolveBookingMappingId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID, CONSULTATION_DATE))
                .thenReturn(Optional.empty());
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(invocation -> {
            Schedule s = invocation.getArgument(0);
            if (s.getId() == null) {
                s.setId(999L);
            }
            return s;
        });
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private ConsultantClientMapping mapping(
            Long id, ConsultationPackageUsageType usageType, int total, int used) {
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping m = new ConsultantClientMapping();
        m.setId(id);
        m.setTenantId(TENANT_ID);
        m.setConsultant(consultant);
        m.setClient(client);
        m.setStatus(MappingStatus.ACTIVE);
        m.setUsageType(usageType);
        m.setTotalSessions(total);
        m.setUsedSessions(used);
        m.setRemainingSessions(total - used);
        if (usageType == ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
            m.setUsagePeriodStart(CONSULTATION_DATE.minusDays(5));
            m.setUsagePeriodEnd(CONSULTATION_DATE.plusDays(30));
        }
        return m;
    }

    private Schedule book(Long bookingMappingId) {
        return scheduleService.createConsultantSchedule(
                CONSULTANT_ID, CLIENT_ID,
                CONSULTATION_DATE,
                LocalTime.of(10, 0), LocalTime.of(11, 0),
                "제목", "설명", false, bookingMappingId);
    }

    @Test
    @DisplayName("월 정액·회기권 공존 시 mappingId 없으면 선택을 요구한다")
    void ambiguousMonthlyAndSessionPass_requiresExplicitChoice() {
        ConsultantClientMapping monthly = mapping(MONTHLY_MAPPING_ID,
                ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, 4, 0);
        ConsultantClientMapping session = mapping(SESSION_MAPPING_ID,
                ConsultationPackageUsageType.SESSION_PASS, 10, 0);
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID))
                .thenReturn(List.of(monthly, session));

        assertThatThrownBy(() -> book(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_MAPPING_BOOKING_CHOICE_REQUIRED);

        verify(scheduleRepository, never()).save(any(Schedule.class));
    }

    @Test
    @DisplayName("공존 시 지정한 회기권 매핑만 차감한다")
    void explicitSessionPassId_deductsOnlySessionPass() {
        ConsultantClientMapping monthly = mapping(MONTHLY_MAPPING_ID,
                ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, 4, 0);
        ConsultantClientMapping session = mapping(SESSION_MAPPING_ID,
                ConsultationPackageUsageType.SESSION_PASS, 10, 0);
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID))
                .thenReturn(List.of(monthly, session));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, SESSION_MAPPING_ID))
                .thenReturn(Optional.of(session));

        Schedule saved = book(SESSION_MAPPING_ID);

        assertThat(saved.getMappingId()).isEqualTo(SESSION_MAPPING_ID);
        assertThat(session.getRemainingSessions()).isEqualTo(9);
        assertThat(monthly.getRemainingSessions()).isEqualTo(4);
        verify(mappingRepository).save(session);
    }

    @Test
    @DisplayName("다른 내담자 매핑 ID는 거절한다")
    void wrongClientMappingId_rejected() {
        ConsultantClientMapping session = mapping(SESSION_MAPPING_ID,
                ConsultationPackageUsageType.SESSION_PASS, 10, 0);
        User otherClient = new User();
        otherClient.setId(999L);
        session.setClient(otherClient);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, SESSION_MAPPING_ID))
                .thenReturn(Optional.of(session));

        assertThatThrownBy(() -> book(SESSION_MAPPING_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);
    }
}