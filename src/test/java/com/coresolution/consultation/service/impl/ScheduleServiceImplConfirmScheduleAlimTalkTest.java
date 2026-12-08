package com.coresolution.consultation.service.impl;

import com.coresolution.consultation.constant.ScheduleStatus;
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
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.ScheduleChangeNotificationDebounceService;
import com.coresolution.consultation.service.ScheduleCreatedNotificationHelper;
import com.coresolution.consultation.service.PlSqlScheduleValidationService;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.consultation.service.SessionSyncService;
import com.coresolution.consultation.service.StatisticsService;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.consultation.service.support.DeferredExternalCalls;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.DashboardIntegrationService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 관리자 예약 확정 시 NotificationService(알림톡→SMS 폴백) 비차단 호출 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-04-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleServiceImpl confirmSchedule 알림 연동")
class ScheduleServiceImplConfirmScheduleAlimTalkTest {

    private static final String TENANT_ID = "tenant-alim-1";
    private static final Long SCHEDULE_ID = 50L;
    private static final Long CONSULTANT_USER_ID = 11L;
    private static final Long CLIENT_USER_ID = 22L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    /** 서버 시계 고정: 2026-12-07 12:00 KST. */
    private static final Instant NOW = Instant.parse("2026-12-07T03:00:00Z");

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
    private MobilePushDispatchService mobilePushDispatchService;
    @Mock
    private ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper;
    @Mock
    private ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService;

    @Mock
    private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        scheduleService.useSessionStartClock(Clock.fixed(NOW, ZONE));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("confirmSchedule 성공 시 시작 전 일정이면 sendConsultationConfirmed 호출")
    void confirmSchedule_dispatchesNotificationWhenClientUserExists() {
        Schedule schedule = bookedSchedule(LocalDate.of(2026, 12, 10), LocalTime.of(10, 0));

        User consultantUser = new User();
        consultantUser.setId(CONSULTANT_USER_ID);
        consultantUser.setName("enc-name-c");

        User clientUser = new User();
        clientUser.setId(CLIENT_USER_ID);
        clientUser.setName("enc-name-cl");

        when(scheduleRepository.findByTenantIdAndIdForUpdate(eq(TENANT_ID), eq(SCHEDULE_ID)))
            .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CLIENT_USER_ID)))
            .thenReturn(Optional.of(clientUser));
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CONSULTANT_USER_ID)))
            .thenReturn(Optional.of(consultantUser));

        Map<String, String> consultantDecrypted = new HashMap<>();
        consultantDecrypted.put("name", "이상담");
        when(userPersonalDataCacheService.getDecryptedUserData(eq(consultantUser))).thenReturn(consultantDecrypted);

        scheduleService.confirmSchedule(SCHEDULE_ID, "관리자 확인", null);

        verify(notificationService).sendConsultationConfirmed(
            eq(clientUser),
            eq("이상담"),
            eq(""),
            eq("2026-12-10"),
            eq("10:00-11:00"));
        verify(mobilePushDispatchService).dispatchBookingConfirmed(
                eq(TENANT_ID), any(Schedule.class), isNull());
    }

    @Test
    @DisplayName("confirmSchedule — 시작 경과 일정이면 SMS 미발송·푸시는 유지·CONFIRMED")
    void confirmSchedule_pastSchedule_skipsSmsButKeepsPush() {
        Schedule schedule = bookedSchedule(LocalDate.of(2026, 12, 6), LocalTime.of(10, 0));

        User consultantUser = new User();
        consultantUser.setId(CONSULTANT_USER_ID);
        consultantUser.setName("enc-name-c");
        User clientUser = new User();
        clientUser.setId(CLIENT_USER_ID);
        clientUser.setName("enc-name-cl");

        when(scheduleRepository.findByTenantIdAndIdForUpdate(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CLIENT_USER_ID)))
                .thenReturn(Optional.of(clientUser));
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CONSULTANT_USER_ID)))
                .thenReturn(Optional.of(consultantUser));
        Map<String, String> consultantDecrypted = new HashMap<>();
        consultantDecrypted.put("name", "이상담");
        when(userPersonalDataCacheService.getDecryptedUserData(eq(consultantUser))).thenReturn(consultantDecrypted);

        var result = scheduleService.confirmSchedule(SCHEDULE_ID, "관리자 확인", null);

        assertThat(result.schedule().getStatus()).isEqualTo(ScheduleStatus.CONFIRMED);
        assertThat(result.transitioned()).isTrue();
        verify(notificationService, never()).sendConsultationConfirmed(any(), any(), any(), any(), any());
        verify(mobilePushDispatchService).dispatchBookingConfirmed(
                eq(TENANT_ID), any(Schedule.class), isNull());
    }

    @Test
    @DisplayName("confirmSchedule — clientId 없으면 알림 미호출")
    void confirmSchedule_skipsNotificationWithoutClient() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_USER_ID);
        schedule.setClientId(null);

        when(scheduleRepository.findByTenantIdAndIdForUpdate(eq(TENANT_ID), eq(SCHEDULE_ID)))
            .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.confirmSchedule(SCHEDULE_ID, "메모", null);

        verify(notificationService, never()).sendConsultationConfirmed(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("DeferredExternalCalls 구간이면 확정 반환 뒤에 알림을 보낸다")
    void confirmSchedule_defersNotificationUntilAfterActionReturns() {
        Schedule schedule = bookedSchedule(LocalDate.of(2026, 12, 10), LocalTime.of(10, 0));
        User consultantUser = new User();
        consultantUser.setId(CONSULTANT_USER_ID);
        consultantUser.setName("enc-name-c");
        User clientUser = new User();
        clientUser.setId(CLIENT_USER_ID);
        clientUser.setName("enc-name-cl");

        when(scheduleRepository.findByTenantIdAndIdForUpdate(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CLIENT_USER_ID)))
                .thenReturn(Optional.of(clientUser));
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CONSULTANT_USER_ID)))
                .thenReturn(Optional.of(consultantUser));
        Map<String, String> consultantDecrypted = new HashMap<>();
        consultantDecrypted.put("name", "이상담");
        when(userPersonalDataCacheService.getDecryptedUserData(eq(consultantUser))).thenReturn(consultantDecrypted);

        List<String> events = new ArrayList<>();
        org.mockito.Mockito.doAnswer(inv -> {
            events.add("notify");
            return true;
        }).when(notificationService).sendConsultationConfirmed(any(), any(), any(), any(), any());

        DeferredExternalCalls.run(() -> {
            scheduleService.confirmSchedule(SCHEDULE_ID, "관리자 확인", null);
            events.add("after-confirm");
        });

        assertThat(events).containsExactly("after-confirm", "notify");
    }

    private Schedule bookedSchedule(LocalDate date, LocalTime start) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_USER_ID);
        schedule.setClientId(CLIENT_USER_ID);
        schedule.setDate(date);
        schedule.setStartTime(start);
        schedule.setEndTime(start.plusHours(1));
        return schedule;
    }
}
