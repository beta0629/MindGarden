package com.coresolution.consultation.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.coresolution.consultation.constant.ConsultationStatus;
import com.coresolution.consultation.constant.NotificationSchedulerFlagKeys;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.Consultation;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.repository.ConsultationRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultationMessageService;
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.ScheduleNotificationEligibility;
import com.coresolution.consultation.service.StatisticsService;
import com.coresolution.consultation.service.SystemConfigService;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.service.TenantService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 1시간·30분 리마인더가 목록 조회 이후 취소·삭제·상담 취소를 다시 읽는지 검증한다.
 * 판정 시각은 고정 Clock 으로 낮·자정 직전·자정 직후를 결정적으로 다룬다.
 *
 * @author MindGarden
 * @since 2026-10-23
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("워크플로우 리마인더 — 발송 직전 일정 재조회")
class WorkflowAutomationServiceImplReminderEligibilityTest {

    private static final String TENANT_ID = "tenant-eligibility";
    private static final Long SCHEDULE_ID = 8_810_301L;
    private static final Long CLIENT_ID = 8_810_302L;
    private static final Long CONSULTANT_ID = 8_810_303L;
    private static final Long CONSULTATION_ID = 8_810_304L;
    private static final ZoneId ZONE = ReservationSmsBusinessHours.ZONE_SEOUL;
    private static final LocalDate DAYTIME_DATE = LocalDate.of(2026, 6, 15);

    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private ConsultationRepository consultationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ConsultationMessageService consultationMessageService;
    @Mock
    private StatisticsService statisticsService;
    @Mock
    private CommonCodeService commonCodeService;
    @Mock
    private MobilePushDispatchService mobilePushDispatchService;
    @Mock
    private SystemConfigService systemConfigService;
    @Mock
    private TenantService tenantService;

    private WorkflowAutomationServiceImpl service;

    @BeforeEach
    void setUp() {
        ScheduleNotificationEligibility eligibility =
                new ScheduleNotificationEligibility(scheduleRepository, consultationRepository);
        service = new WorkflowAutomationServiceImpl(
                scheduleRepository, userRepository, consultationMessageService,
                statisticsService, commonCodeService, mobilePushDispatchService,
                systemConfigService, tenantService, eligibility);
        when(systemConfigService.getGlobalBoolean(
                eq(NotificationSchedulerFlagKeys.WORKFLOW_AUTOMATION_ENABLED), anyBoolean()))
                .thenReturn(true);
        when(commonCodeService.getCodeValue(anyString(), anyString()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(tenantService.getAllActiveTenantIds()).thenReturn(List.of(TENANT_ID));
        pinClock(DAYTIME_DATE.atTime(14, 0));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Nested
    @DisplayName("낮 시간 기준")
    class Daytime {

        @Test
        @DisplayName("1시간 전 — 재조회 일정이 취소면 인앱·푸시를 보내지 않는다")
        void t60_rereadCancelled_doesNotNotify() {
            Schedule listed = listedSchedule(DAYTIME_DATE, LocalTime.of(15, 0));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
                    .thenReturn(Optional.of(blockedCopy(listed, ScheduleStatus.CANCELLED)));

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndId(TENANT_ID, SCHEDULE_ID);
            verifyNoReminder();
        }

        @Test
        @DisplayName("30분 전 — 재조회 일정이 취소면 인앱·푸시를 보내지 않는다")
        void t30_rereadCancelled_doesNotNotify() {
            Schedule listed = listedSchedule(DAYTIME_DATE, LocalTime.of(14, 30));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
                    .thenReturn(Optional.of(blockedCopy(listed, ScheduleStatus.CANCELLED)));

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndId(TENANT_ID, SCHEDULE_ID);
            verifyNoReminder();
        }

        @Test
        @DisplayName("1시간 전 — 재조회 일정이 없으면 인앱·푸시를 보내지 않는다")
        void t60_rereadMissing_doesNotNotify() {
            Schedule listed = listedSchedule(DAYTIME_DATE, LocalTime.of(15, 0));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.empty());

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndId(TENANT_ID, SCHEDULE_ID);
            verifyNoReminder();
        }

        @Test
        @DisplayName("30분 전 — 재조회 일정이 없으면 인앱·푸시를 보내지 않는다")
        void t30_rereadMissing_doesNotNotify() {
            Schedule listed = listedSchedule(DAYTIME_DATE, LocalTime.of(14, 30));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.empty());

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndId(TENANT_ID, SCHEDULE_ID);
            verifyNoReminder();
        }

        @Test
        @DisplayName("1시간 전 — 재조회가 같은 예약 일정이면 푸시를 한 번 보낸다")
        void t60_rereadBooked_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(DAYTIME_DATE, LocalTime.of(15, 0));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T60"));
        }

        @Test
        @DisplayName("30분 전 — 재조회가 같은 예약 일정이면 푸시를 한 번 보낸다")
        void t30_rereadBooked_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(DAYTIME_DATE, LocalTime.of(14, 30));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T30"));
        }

        @Test
        @DisplayName("1시간 전 — 일정은 예약인데 연결 상담이 취소면 인앱·푸시를 보내지 않는다")
        void t60_consultationCancelled_doesNotNotify() {
            Schedule listed = listedSchedule(DAYTIME_DATE, LocalTime.of(15, 0));
            listed.setConsultationId(CONSULTATION_ID);
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));
            Consultation consultation = new Consultation();
            consultation.setId(CONSULTATION_ID);
            consultation.setStatus(ConsultationStatus.CANCELLED);
            when(consultationRepository.findByTenantIdAndId(TENANT_ID, CONSULTATION_ID))
                    .thenReturn(Optional.of(consultation));

            service.sendScheduleReminders();

            verify(consultationRepository).findByTenantIdAndId(TENANT_ID, CONSULTATION_ID);
            verifyNoReminder();
        }
    }

    @Nested
    @DisplayName("자정 직전(23:40) — 다음날 새벽 일정")
    class JustBeforeMidnight {

        private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 30);
        private static final LocalDate APPOINTMENT_DATE = LocalDate.of(2026, 12, 31);

        @BeforeEach
        void pinNearMidnight() {
            pinClock(RUN_DATE.atTime(23, 40));
        }

        @Test
        @DisplayName("1시간 전 — 다음날 00:40 예약이면 푸시를 한 번 보낸다")
        void t60_nextDayMorning_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(APPOINTMENT_DATE, LocalTime.of(0, 40));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndDateAndStatusIn(
                    eq(TENANT_ID), eq(APPOINTMENT_DATE), anyList());
            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T60"));
        }

        @Test
        @DisplayName("30분 전 — 다음날 00:10 예약이면 푸시를 한 번 보낸다")
        void t30_nextDayMorning_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(APPOINTMENT_DATE, LocalTime.of(0, 10));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T30"));
        }

        @Test
        @DisplayName("1시간 전 — 다음날 일정이 취소면 인앱·푸시를 보내지 않는다")
        void t60_nextDayCancelled_doesNotNotify() {
            Schedule listed = listedSchedule(APPOINTMENT_DATE, LocalTime.of(0, 40));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
                    .thenReturn(Optional.of(blockedCopy(listed, ScheduleStatus.CANCELLED)));

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndId(TENANT_ID, SCHEDULE_ID);
            verifyNoReminder();
        }
    }

    @Nested
    @DisplayName("허용창 자정 래핑 — CI 실패 재현(23:58)")
    class ToleranceWindowCrossesMidnight {

        private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 30);
        private static final LocalDate APPOINTMENT_DATE = LocalDate.of(2026, 12, 31);

        @BeforeEach
        void pinCiFailureInstant() {
            // LocalTime upperBound(23:58+5→00:03) 래핑으로 누락되던 시각
            pinClock(RUN_DATE.atTime(23, 58));
        }

        @Test
        @DisplayName("30분 전 — 다음날 00:28 예약이면 푸시를 한 번 보낸다")
        void t30_nextDay0028_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(APPOINTMENT_DATE, LocalTime.of(0, 28));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndDateAndStatusIn(
                    eq(TENANT_ID), eq(APPOINTMENT_DATE), anyList());
            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T30"));
        }

        @Test
        @DisplayName("1시간 전 — 다음날 00:58 예약이면 푸시를 한 번 보낸다")
        void t60_nextDay0058_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(APPOINTMENT_DATE, LocalTime.of(0, 58));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndDateAndStatusIn(
                    eq(TENANT_ID), eq(APPOINTMENT_DATE), anyList());
            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T60"));
        }
    }

    @Nested
    @DisplayName("자정 직후(00:10) — 같은 날 새벽 일정")
    class JustAfterMidnight {

        private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 31);

        @BeforeEach
        void pinJustAfterMidnight() {
            pinClock(RUN_DATE.atTime(0, 10));
        }

        @Test
        @DisplayName("1시간 전 — 00:10 실행 시 01:10 예약이면 푸시를 한 번 보낸다")
        void t60_sameDayMorning_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(RUN_DATE, LocalTime.of(1, 10));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T60"));
        }

        @Test
        @DisplayName("30분 전 — 00:10 실행 시 00:40 예약이면 푸시를 한 번 보낸다")
        void t30_sameDayMorning_dispatchesReminderOnce() {
            Schedule listed = listedSchedule(RUN_DATE, LocalTime.of(0, 40));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(listed));

            service.sendScheduleReminders();

            verify(mobilePushDispatchService, times(1)).dispatchBookingReminder(
                    eq(TENANT_ID), eq(listed), any(String.class), eq("T30"));
        }

        @Test
        @DisplayName("1시간 전 — 재조회 일정이 없으면 인앱·푸시를 보내지 않는다")
        void t60_rereadMissing_doesNotNotify() {
            Schedule listed = listedSchedule(RUN_DATE, LocalTime.of(1, 10));
            stubList(listed);
            when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.empty());

            service.sendScheduleReminders();

            verify(scheduleRepository).findByTenantIdAndId(TENANT_ID, SCHEDULE_ID);
            verifyNoReminder();
        }
    }

    private void pinClock(LocalDateTime localNow) {
        Instant instant = localNow.atZone(ZONE).toInstant();
        service.useClock(Clock.fixed(instant, ZONE));
    }

    private void stubList(Schedule schedule) {
        when(scheduleRepository.findByTenantIdAndDateAndStatusIn(
                eq(TENANT_ID), eq(schedule.getDate()), anyList()))
                .thenReturn(List.of(schedule));
    }

    private Schedule listedSchedule(LocalDate date, LocalTime startTime) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setDate(date);
        schedule.setStartTime(startTime);
        schedule.setEndTime(startTime.plusHours(1));
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setIsDeleted(false);
        return schedule;
    }

    private Schedule blockedCopy(Schedule listed, ScheduleStatus status) {
        Schedule blocked = listedSchedule(listed.getDate(), listed.getStartTime());
        blocked.setStatus(status);
        return blocked;
    }

    private void verifyNoReminder() {
        verify(mobilePushDispatchService, never()).dispatchBookingReminder(any(), any(), any(), any());
        verify(consultationMessageService, never()).sendSystemThreadMessage(
                any(), any(), any(), any(), any(), any(), any(), any(), any());
    }
}
