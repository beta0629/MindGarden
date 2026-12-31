package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import com.coresolution.consultation.dto.ConsultantPackageAllocationResponse;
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
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.DashboardIntegrationService;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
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

/**
 * C5: 배분받은 회기권이 월 정액과 공존하면 명시 mappingId 없이 회기권을 자동 선택한다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleServiceImpl — 배분 회기권·월 정액 공존")
class ScheduleServiceImplAllocatedCoexistenceTest {

    private static final String TENANT_ID = "tenant-c5";
    private static final Long CONSULTANT_ID = 511L;
    private static final Long OWNER_ID = 900L;
    private static final Long CLIENT_ID = 622L;
    private static final Long MONTHLY_ID = 10L;
    private static final Long ALLOCATED_PASS_ID = 20L;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 20);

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
                .thenReturn(Collections.emptyList());
        when(mappingRepository.findByTenantIdAndStatus(any(), any())).thenReturn(Collections.emptyList());
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("본인 월 정액 + 배분 회기권 공존 → 명시 mappingId 없으면 배분 회기권으로 예약")
    void allocatedPassWithOwnMonthly_autoSelectsAllocatedPass() {
        ConsultantClientMapping monthly = mapping(MONTHLY_ID, CONSULTANT_ID, true, 4);
        ConsultantClientMapping allocatedPass = mapping(ALLOCATED_PASS_ID, OWNER_ID, false, 5);
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID))
                .thenReturn(List.of(monthly));
        when(packageSessionAllocationService.getAllocationsForConsultant(CONSULTANT_ID))
                .thenReturn(List.of(ConsultantPackageAllocationResponse.builder()
                        .mappingId(ALLOCATED_PASS_ID)
                        .clientId(CLIENT_ID)
                        .remainingSessions(5)
                        .assignedSessions(5)
                        .usedSessions(0)
                        .build()));
        when(packageSessionAllocationService.resolveBookingMappingId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID, DATE))
                .thenReturn(Optional.of(ALLOCATED_PASS_ID));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, ALLOCATED_PASS_ID))
                .thenReturn(Optional.of(allocatedPass));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> {
            Schedule s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(999L);
            }
            return s;
        });

        Schedule saved = scheduleService.createConsultantSchedule(
                CONSULTANT_ID, CLIENT_ID, DATE,
                LocalTime.of(10, 0), LocalTime.of(11, 0),
                "제목", "설명", "VIDEO", null, false);

        assertThat(saved.getMappingId()).isEqualTo(ALLOCATED_PASS_ID);
        assertThat(allocatedPass.getRemainingSessions()).isEqualTo(4);
        assertThat(monthly.getRemainingSessions()).isEqualTo(4);
    }

    private static ConsultantClientMapping mapping(Long id, Long consultantId, boolean monthly, int remaining) {
        User consultant = new User();
        consultant.setId(consultantId);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping m = new ConsultantClientMapping();
        m.setId(id);
        m.setTenantId(TENANT_ID);
        m.setConsultant(consultant);
        m.setClient(client);
        m.setStatus(MappingStatus.ACTIVE);
        m.setUsageType(monthly
                ? ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION
                : ConsultationPackageUsageType.SESSION_PASS);
        if (monthly) {
            m.setUsagePeriodStart(DATE.minusDays(1));
            m.setUsagePeriodEnd(DATE.plusDays(20));
        }
        m.setTotalSessions(remaining);
        m.setUsedSessions(0);
        m.setRemainingSessions(remaining);
        return m;
    }
}
