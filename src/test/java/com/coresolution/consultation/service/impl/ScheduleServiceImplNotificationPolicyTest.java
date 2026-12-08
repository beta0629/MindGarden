package com.coresolution.consultation.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.ImmediateReservationSmsDeferralService;
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.ScheduleCreatedNotificationHelper;
import com.coresolution.consultation.service.SessionSyncService;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.core.context.TenantContextHolder;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 입금 확정(가예약 → BOOKED) 경로의 알림 정책 단위 테스트 (mock, 실제 SMS 없음).
 *
 * <p>「잘못 보내지 않음」: 일정 시작이 이미 지났으면 CONSULTATION_CONFIRMED·INITIAL_GUIDE 를 보내지 않는다,
 * 즉시 예약 SMS 템플릿은 일정의 mappingId 매핑(totalSessions)으로 고른다.
 * 「값이 실데이터와 일치」: 확정 안내의 일자·시각은 일정 데이터와 같다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleServiceImpl 입금 확정 알림 정책 — 과거 일정 가드·mappingId 템플릿")
class ScheduleServiceImplNotificationPolicyTest {

    private static final String TENANT_ID = "tenant-deposit-guard";
    private static final Long MAPPING_ID = 600L;
    private static final Long DISTRACTOR_MAPPING_ID = 601L;
    private static final Long CONSULTANT_USER_ID = 11L;
    private static final Long CLIENT_USER_ID = 22L;
    private static final Long SCHEDULE_ID = 31L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    /** 서버 시계 고정: 2026-12-07 12:00 KST. */
    private static final Instant NOW = Instant.parse("2026-12-07T03:00:00Z");

    @Mock private ScheduleRepository scheduleRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private UserRepository userRepository;
    @Mock private SessionSyncService sessionSyncService;
    @Mock private NotificationService notificationService;
    @Mock private MobilePushDispatchService mobilePushDispatchService;
    @Mock private ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper;
    @Mock private BatchNotificationDispatchService batchNotificationDispatchService;
    @Mock private ImmediateReservationSmsDeferralService immediateReservationSmsDeferralService;
    @Mock private UserPersonalDataCacheService userPersonalDataCacheService;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    private User consultant;
    private User client;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        scheduleService.useSessionStartClock(Clock.fixed(NOW, ZONE));
        consultant = new User();
        consultant.setId(CONSULTANT_USER_ID);
        consultant.setName("김상담");
        client = new User();
        client.setId(CLIENT_USER_ID);
        when(userRepository.findByTenantIdAndId(TENANT_ID, CLIENT_USER_ID)).thenReturn(Optional.of(client));
        when(userRepository.findByTenantIdAndId(TENANT_ID, CONSULTANT_USER_ID))
                .thenReturn(Optional.of(consultant));
        when(immediateReservationSmsDeferralService.resolveDeferredFireAt()).thenReturn(Optional.empty());
        when(userPersonalDataCacheService.getDecryptedUserData(consultant))
                .thenReturn(java.util.Map.of("name", "김상담"));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    // ------------------------------------------------------------------ P1: 입금 확정 과거 일정 가드

    @Test
    @DisplayName("입금 확정 시 일정 시작이 이미 지났으면 CONSULTATION_CONFIRMED·INITIAL_GUIDE·푸시 발송 0")
    void depositConfirm_pastSchedule_doesNotSendConfirmedOrInitialGuide() {
        Schedule past = tentative(LocalDate.of(2026, 12, 6), LocalTime.of(10, 0));
        stubFinalize(past, 10, 5);

        scheduleService.finalizeTentativeSchedulesAfterDepositConfirmed(inputMapping());

        verify(notificationService, never()).sendConsultationConfirmed(
                any(User.class), anyString(), anyString(), anyString(), anyString());
        verify(batchNotificationDispatchService, never()).dispatchInitialGuide(anyLong());
        verify(mobilePushDispatchService, never()).dispatchBookingConfirmed(
                anyString(), any(Schedule.class), any());
    }

    @Test
    @DisplayName("입금 확정 시 시작 시각이 서버 시계와 같은 순간이면 이미 시작으로 보고 SMS·푸시 발송 0")
    void depositConfirm_scheduleStartingNow_isTreatedAsPast() {
        Schedule startingNow = tentative(LocalDate.of(2026, 12, 7), LocalTime.of(12, 0));
        stubFinalize(startingNow, 10, 5);

        scheduleService.finalizeTentativeSchedulesAfterDepositConfirmed(inputMapping());

        verify(notificationService, never()).sendConsultationConfirmed(
                any(User.class), anyString(), anyString(), anyString(), anyString());
        verify(batchNotificationDispatchService, never()).dispatchInitialGuide(anyLong());
        verify(mobilePushDispatchService, never()).dispatchBookingConfirmed(
                anyString(), any(Schedule.class), any());
    }

    @Test
    @DisplayName("입금 확정 시 시작 전 일정이면 확정 안내·첫 상담 안내·푸시 발송 — 일자·시각이 일정 데이터와 일치")
    void depositConfirm_futureSchedule_sendsConfirmedAndInitialGuideWithMatchingValues() {
        Schedule future = tentative(LocalDate.of(2026, 12, 10), LocalTime.of(10, 0));
        stubFinalize(future, 10, 5);

        scheduleService.finalizeTentativeSchedulesAfterDepositConfirmed(inputMapping());

        verify(notificationService, times(1)).sendConsultationConfirmed(
                eq(client), eq("김상담"), eq(""), eq("2026-12-10"), eq("10:00-10:50"));
        verify(batchNotificationDispatchService, times(1)).dispatchInitialGuide(SCHEDULE_ID);
        verify(mobilePushDispatchService, times(1)).dispatchBookingConfirmed(
                eq(TENANT_ID), any(Schedule.class), any());
    }

    // ------------------------------------------------------------------ P2: mappingId 로 템플릿 판정

    @Test
    @DisplayName("즉시 SMS 템플릿: 일정 mappingId 매핑이 단회기면 SINGLE — 최신 매핑이 다회기여도 영향 없음")
    void immediateSms_usesScheduleMappingId_singleSession() {
        Schedule future = tentative(LocalDate.now().plusDays(10), LocalTime.of(10, 0));
        stubFinalize(future, 1, 1);
        ConsultantClientMapping latestMultiSession = mapping(DISTRACTOR_MAPPING_ID, 10, 10);
        when(mappingRepository
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        TENANT_ID, CONSULTANT_USER_ID, CLIENT_USER_ID))
                .thenReturn(List.of(latestMultiSession));

        scheduleService.finalizeTentativeSchedulesAfterDepositConfirmed(inputMapping());

        verify(batchNotificationDispatchService, times(1)).dispatchReservationImmediateSingle(SCHEDULE_ID);
        verify(mappingRepository, never())
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("즉시 SMS 템플릿: 일정 mappingId 매핑이 다회기(D-3 이상)면 즉시 발송 0 — 최신 매핑이 단회기여도 SINGLE 아님")
    void immediateSms_usesScheduleMappingId_multiSession() {
        Schedule future = tentative(LocalDate.now().plusDays(10), LocalTime.of(10, 0));
        stubFinalize(future, 10, 5);
        ConsultantClientMapping latestSingleSession = mapping(DISTRACTOR_MAPPING_ID, 1, 1);
        when(mappingRepository
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        TENANT_ID, CONSULTANT_USER_ID, CLIENT_USER_ID))
                .thenReturn(List.of(latestSingleSession));

        scheduleService.finalizeTentativeSchedulesAfterDepositConfirmed(inputMapping());

        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateSingle(anyLong());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(anyLong());
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(anyLong());
    }

    @Test
    @DisplayName("즉시 SMS 템플릿: mappingId 가 있는데 현재 테넌트에 매핑이 없으면 추측하지 않고 빈 결과, 타 테넌트 미조회")
    void immediateSms_scheduleMappingNotInTenant_doesNotGuess() {
        Schedule schedule = tentative(LocalDate.now().plusDays(10), LocalTime.of(10, 0));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID)).thenReturn(Optional.empty());
        when(mappingRepository
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        TENANT_ID, CONSULTANT_USER_ID, CLIENT_USER_ID))
                .thenReturn(List.of(mapping(DISTRACTOR_MAPPING_ID, 1, 1)));

        Optional<ConsultantClientMapping> resolved = org.springframework.test.util.ReflectionTestUtils
                .invokeMethod(scheduleService, "resolveMappingForImmediateReservationSms",
                        TENANT_ID, schedule, ScheduleStatus.BOOKED);

        org.assertj.core.api.Assertions.assertThat(resolved).isEmpty();
        verify(mappingRepository, never()).findByTenantIdAndId(
                org.mockito.ArgumentMatchers.argThat(tenant -> !TENANT_ID.equals(tenant)), anyLong());
    }

    @Test
    @DisplayName("즉시 SMS 템플릿: mappingId 없는 일정만 상담사·내담자 쌍 최신 매핑으로 폴백")
    void immediateSms_withoutMappingId_fallsBackToLatestMapping() {
        Schedule schedule = tentative(LocalDate.now().plusDays(10), LocalTime.of(10, 0));
        schedule.setMappingId(null);
        ConsultantClientMapping latest = mapping(DISTRACTOR_MAPPING_ID, 4, 4);
        latest.setStatus(MappingStatus.ACTIVE);
        when(mappingRepository
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        TENANT_ID, CONSULTANT_USER_ID, CLIENT_USER_ID))
                .thenReturn(List.of(latest));

        Optional<ConsultantClientMapping> resolved = org.springframework.test.util.ReflectionTestUtils
                .invokeMethod(scheduleService, "resolveMappingForImmediateReservationSms",
                        TENANT_ID, schedule, ScheduleStatus.BOOKED);

        org.assertj.core.api.Assertions.assertThat(resolved).containsSame(latest);
    }

    // ------------------------------------------------------------------ helpers

    private ConsultantClientMapping inputMapping() {
        ConsultantClientMapping input = new ConsultantClientMapping();
        input.setId(MAPPING_ID);
        input.setTenantId(TENANT_ID);
        input.setConsultant(consultant);
        input.setClient(client);
        return input;
    }

    private ConsultantClientMapping mapping(Long id, int total, int remaining) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTenantId(TENANT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStatus(MappingStatus.DEPOSIT_PENDING);
        mapping.setTotalSessions(total);
        mapping.setRemainingSessions(remaining);
        mapping.setUsedSessions(total - remaining);
        return mapping;
    }

    private Schedule tentative(LocalDate date, LocalTime start) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setConsultantId(CONSULTANT_USER_ID);
        schedule.setClientId(CLIENT_USER_ID);
        schedule.setMappingId(MAPPING_ID);
        schedule.setDate(date);
        schedule.setStartTime(start);
        schedule.setEndTime(start.plusMinutes(50));
        schedule.setStatus(ScheduleStatus.TENTATIVE_PENDING_PAYMENT);
        schedule.setIsDeleted(false);
        return schedule;
    }

    private void stubFinalize(Schedule tentative, int total, int remaining) {
        when(scheduleRepository.findByTenantIdAndMappingIdAndStatusIn(
                eq(TENANT_ID), eq(MAPPING_ID), eq(List.of(ScheduleStatus.TENTATIVE_PENDING_PAYMENT))))
                .thenReturn(List.of(tentative));
        List<Schedule> labeledForMapping = new ArrayList<>();
        when(scheduleRepository.findDeductedConsultationSchedulesForMapping(
                eq(TENANT_ID), eq(MAPPING_ID), eq(CONSULTANT_USER_ID), eq(CLIENT_USER_ID), any()))
                .thenAnswer(inv -> new ArrayList<>(labeledForMapping));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> {
            Schedule saved = inv.getArgument(0);
            if (saved.getSessionSequence() != null) {
                labeledForMapping.removeIf(existing -> saved.getId() != null
                        && saved.getId().equals(existing.getId()));
                labeledForMapping.add(saved);
            }
            return saved;
        });
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(mapping(MAPPING_ID, total, remaining)));
        when(mappingRepository.save(any(ConsultantClientMapping.class))).thenAnswer(inv -> inv.getArgument(0));
    }
}
