package com.coresolution.consultation.service.impl;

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
import java.util.Optional;
import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.service.PackageSessionAllocationService;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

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
 * 패키지 회기 배분 — 배분 상담사 예약·차감·취소 복원, 배분 없는 패키지는 기존 경로.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleServiceImpl — 패키지 회기 배분 예약 바인딩")
class ScheduleServiceImplPackageSessionAllocationTest {

    private static final LocalDate CONSULTATION_DATE = LocalDate.of(2026, 12, 20);
    private static final String TENANT_ID = "tenant-mapwire-1";
    private static final Long CONSULTANT_ID = 511L;
    private static final Long CLIENT_ID = 622L;
    private static final String PAYMENT_TIMING_SAME_DAY_CARD = "SAME_DAY_CARD";
    private static final String PAYMENT_TIMING_ADVANCE = "ADVANCE";

    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private TenantAccessControlService accessControlService;
    @Mock
    private ConsultantClientMappingRepository mappingRepository;
    @Mock
    private ConsultantRepository consultantRepository;
    @Mock
    private ClientRepository clientRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private VacationRepository vacationRepository;
    @Mock
    private BranchRepository branchRepository;
    @Mock
    private CommonCodeService commonCodeService;
    @Mock
    private ConsultantAvailabilityService consultantAvailabilityService;
    @Mock
    private SessionSyncService sessionSyncService;
    @Mock
    private StatisticsService statisticsService;
    @Mock
    private ConsultationMessageService consultationMessageService;
    @Mock
    private DashboardIntegrationService dashboardIntegrationService;
    @Mock
    private ConsultationRecordRepository consultationRecordRepository;
    @Mock
    private PlSqlScheduleValidationService plSqlScheduleValidationService;
    @Mock
    private UserPersonalDataCacheService userPersonalDataCacheService;
    @Mock
    private NotificationService notificationService;
    @Mock
    private ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper;
    @Mock
    private ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService;
    @Mock
    private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @Mock
    private PackageSessionAllocationService packageSessionAllocationService;

    private static final Long MAPPING_ID = 900L;
    private static final Long OWNER_ID = 900_011L;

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
        when(mappingRepository.findByTenantIdAndStatus(anyString(), any())).thenReturn(Collections.emptyList());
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

    /** 원 상담사(OWNER) 소유 패키지. 배분 상담사(CONSULTANT_ID)는 이 내담자 매핑이 없다. */
    private ConsultantClientMapping ownerPackage(int total, int used) {
        User owner = new User();
        owner.setId(OWNER_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping m = new ConsultantClientMapping();
        m.setId(MAPPING_ID);
        m.setTenantId(TENANT_ID);
        m.setConsultant(owner);
        m.setClient(client);
        m.setStatus(MappingStatus.ACTIVE);
        m.setTotalSessions(total);
        m.setUsedSessions(used);
        m.setRemainingSessions(total - used);
        return m;
    }

    private Schedule book() {
        return scheduleService.createConsultantSchedule(
                CONSULTANT_ID, CLIENT_ID,
                CONSULTATION_DATE,
                LocalTime.of(10, 0), LocalTime.of(11, 0),
                "제목", "설명", "VIDEO", null, false);
    }

    @Test
    @DisplayName("배분 상담사 예약 → 원 패키지 매핑에 묶이고 그 매핑에서 1회 차감")
    void allocatedConsultant_booking_bindsOriginalAndDeducts() {
        ConsultantClientMapping pkg = ownerPackage(30, 20);
        when(packageSessionAllocationService.resolveBookingMappingId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID, CONSULTATION_DATE))
                .thenReturn(Optional.of(MAPPING_ID));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID)).thenReturn(Optional.of(pkg));

        Schedule saved = book();

        assertThat(saved.getMappingId()).isEqualTo(MAPPING_ID);
        assertThat(saved.getConsultantId()).isEqualTo(CONSULTANT_ID);
        assertThat(pkg.getRemainingSessions()).isEqualTo(9);
        assertThat(pkg.getUsedSessions()).isEqualTo(21);
        verify(mappingRepository).save(pkg);
    }

    @Test
    @DisplayName("배분 상담사 몫 카드 명시 mappingId 예약 → 원 패키지에서 1회 차감")
    void allocatedConsultant_explicitMappingId_booksAndDeducts() {
        ConsultantClientMapping pkg = ownerPackage(30, 20);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID)).thenReturn(Optional.of(pkg));

        Schedule saved = scheduleService.createConsultantSchedule(
                CONSULTANT_ID, CLIENT_ID,
                CONSULTATION_DATE,
                LocalTime.of(10, 0), LocalTime.of(11, 0),
                "제목", "설명", "VIDEO", null, false, MAPPING_ID);

        assertThat(saved.getMappingId()).isEqualTo(MAPPING_ID);
        assertThat(saved.getConsultantId()).isEqualTo(CONSULTANT_ID);
        assertThat(pkg.getRemainingSessions()).isEqualTo(9);
        assertThat(pkg.getUsedSessions()).isEqualTo(21);
        verify(packageSessionAllocationService).requireRecipientShareAvailable(
                TENANT_ID, CONSULTANT_ID, MAPPING_ID);
        verify(mappingRepository).save(pkg);
    }

    @Test
    @DisplayName("배분받지 않은 상담사 명시 mappingId → 거절")
    void unallocatedConsultant_explicitMappingId_rejected() {
        ConsultantClientMapping pkg = ownerPackage(30, 20);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID)).thenReturn(Optional.of(pkg));
        org.mockito.Mockito.doThrow(new IllegalStateException(
                        com.coresolution.consultation.constant.PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED))
                .when(packageSessionAllocationService)
                .requireRecipientShareAvailable(TENANT_ID, CONSULTANT_ID, MAPPING_ID);

        assertThatThrownBy(() -> scheduleService.createConsultantSchedule(
                CONSULTANT_ID, CLIENT_ID,
                CONSULTATION_DATE,
                LocalTime.of(10, 0), LocalTime.of(11, 0),
                "제목", "설명", "VIDEO", null, false, MAPPING_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(com.coresolution.consultation.constant.PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED);
        verify(scheduleRepository, never()).save(any(Schedule.class));
    }

    @Test
    @DisplayName("배분 상담사 몫 소진 → 4xx, 일정 저장 없음")
    void allocatedConsultant_shareExhausted_blocked() {
        when(packageSessionAllocationService.resolveBookingMappingId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID, CONSULTATION_DATE))
                .thenThrow(new IllegalStateException("이 상담사에게 배분된 회기가 남아 있지 않습니다."));

        assertThatThrownBy(this::book).isInstanceOf(IllegalStateException.class);
        verify(scheduleRepository, never()).save(any(Schedule.class));
    }

    @Test
    @DisplayName("배분 없음 → 기존 가드 그대로 (매핑 없으면 MSG_NO_VALID_MAPPING)")
    void unallocated_keepsExistingGuard() {
        when(packageSessionAllocationService.resolveBookingMappingId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID, CONSULTATION_DATE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(this::book)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);

        ReflectionTestUtils.setField(scheduleService, "packageSessionAllocationService", null);
        assertThatThrownBy(this::book)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);
        verify(scheduleRepository, never()).save(any(Schedule.class));
    }

    @Test
    @DisplayName("배분 상담사 일정 취소 → 원 패키지 매핑 회기 1회 복원")
    void allocatedConsultant_cancel_restoresOriginal() {
        ConsultantClientMapping pkg = ownerPackage(30, 21);
        Schedule schedule = new Schedule();
        schedule.setId(777L);
        schedule.setTenantId(TENANT_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setMappingId(MAPPING_ID);
        schedule.setSessionSequence(21);
        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(777L))).thenReturn(Optional.of(schedule));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID)).thenReturn(Optional.of(pkg));

        Schedule result = scheduleService.cancelSchedule(777L, "취소");

        assertThat(result.getStatus()).isEqualTo(ScheduleStatus.CANCELLED);
        assertThat(pkg.getRemainingSessions()).isEqualTo(10);
        assertThat(pkg.getUsedSessions()).isEqualTo(20);
    }
}
