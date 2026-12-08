package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.NotificationBatchSendLogRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.ImmediateReservationSmsDeferralService;
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.ReservationReminderRescheduleService;
import com.coresolution.consultation.service.ScheduleChangeNotificationDebounceService;
import com.coresolution.consultation.service.ScheduleCreatedNotificationHelper;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.TenantAccessControlService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link ScheduleServiceImpl#updateSchedule} 일정 변경 시 SCHEDULE_CHANGED
 * 외부 채널은 즉시 발송하지 않고 디바운스 pending 등록만 한다.
 * 슬롯 변경 시 D-2/D-1 지연 PENDING 만 취소하고, 발송 이력(send_log)은 삭제하지 않으며
 * (리마인드 멱등 키가 스케줄 + 시작 일시 슬롯 단위) 즉시 리마인드 dispatch 는 하지 않는다.
 *
 * @author MindGarden
 * @since 2026-06-02
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleServiceImpl updateSchedule SCHEDULE_CHANGED 디바운스 pending")
class ScheduleServiceImplUpdateScheduleChangedNotificationTest {

    private static final String TENANT_ID = "tenant-incheon-counseling-001";
    private static final Long SCHEDULE_ID = 999L;
    private static final Long CLIENT_ID = 11L;
    private static final Long CONSULTANT_ID = 22L;

    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private TenantAccessControlService accessControlService;
    @Mock
    private ConsultantClientMappingRepository mappingRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;
    @Mock
    private MobilePushDispatchService mobilePushDispatchService;
    @Mock
    private ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper;
    @Mock
    private ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService;
    @Mock
    private NotificationBatchSendLogRepository notificationBatchSendLogRepository;
    @Mock
    private ImmediateReservationSmsDeferralService immediateReservationSmsDeferralService;
    @Mock
    private BatchNotificationDispatchService batchNotificationDispatchService;

    @Mock
    private ReservationReminderRescheduleService reservationReminderRescheduleService;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        org.springframework.test.util.ReflectionTestUtils.setField(
                scheduleService, "reservationReminderRescheduleService", reservationReminderRescheduleService);
        // CANCELLED 전이 시 매칭 동기 경로 — 알림 단언에만 집중하도록 매핑 없음으로 stub
        lenient().when(mappingRepository.findByTenantIdAndId(anyString(), anyLong()))
                .thenReturn(Optional.empty());
        lenient().when(mappingRepository
                        .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                                anyString(), anyLong(), anyLong()))
                .thenReturn(Collections.emptyList());
        lenient().when(mappingRepository
                        .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                                anyString(), anyLong(), anyLong()))
                .thenReturn(Collections.emptyList());
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private Schedule existingConfirmed() {
        Schedule s = new Schedule();
        s.setId(SCHEDULE_ID);
        s.setTenantId(TENANT_ID);
        s.setClientId(CLIENT_ID);
        s.setConsultantId(CONSULTANT_ID);
        s.setStatus(ScheduleStatus.CONFIRMED);
        LocalDate baseDate = LocalDate.now(com.coresolution.consultation.util.ReservationSmsBusinessHours.ZONE_SEOUL)
                .plusDays(10);
        s.setDate(baseDate);
        s.setStartTime(LocalTime.of(10, 0));
        s.setEndTime(LocalTime.of(11, 0));
        return s;
    }

    @Test
    @DisplayName("date/time 변경 시 enqueueScheduleChanged 호출 — sendScheduleChanged 즉시 미호출")
    void slotChange_enqueuesDebounce_doesNotSendImmediately() {
        Schedule existing = existingConfirmed();
        LocalDate previousDate = existing.getDate();
        Schedule patch = new Schedule();
        patch.setDate(previousDate.plusDays(1));
        patch.setStartTime(LocalTime.of(14, 0));
        patch.setEndTime(LocalTime.of(15, 0));

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(scheduleChangeNotificationDebounceService).enqueueScheduleChanged(
                eq(TENANT_ID),
                any(Schedule.class),
                eq(previousDate),
                eq(LocalTime.of(10, 0)));
        verify(notificationService, never())
                .sendScheduleChanged(any(), any(), any(), any(), any());
        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService)
                .cancelPendingReservationReminders(
                        eq(TENANT_ID),
                        eq(SCHEDULE_ID),
                        eq(BatchNotificationTemplateCodes.RESERVATION_REMINDER_DN_CODES));
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
    }

    @Test
    @DisplayName("CANCELLED 로 변경 시 enqueue 및 sendScheduleChanged 미호출")
    void cancellingNow_doesNotEnqueue() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate().plusDays(1));
        patch.setStartTime(LocalTime.of(14, 0));
        patch.setEndTime(LocalTime.of(15, 0));
        patch.setStatus(ScheduleStatus.CANCELLED);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(scheduleChangeNotificationDebounceService, never())
                .enqueueScheduleChanged(any(), any(), any(), any());
        verify(notificationService, never())
                .sendScheduleChanged(any(), any(), any(), any(), any());
        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService, never())
                .cancelPendingReservationReminders(any(), any(), any());
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
    }

    @Test
    @DisplayName("clientId 가 null 인 개인 일정의 경우 enqueue 미호출")
    void personalSchedule_doesNotEnqueue() {
        Schedule existing = existingConfirmed();
        existing.setClientId(null);
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate().plusDays(1));
        patch.setStartTime(LocalTime.of(14, 0));
        patch.setEndTime(LocalTime.of(15, 0));

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(scheduleChangeNotificationDebounceService, never())
                .enqueueScheduleChanged(any(), any(), any(), any());
    }

    @Test
    @DisplayName("slot 변경 없음 (status 만 변경) — enqueue 미호출")
    void noSlotChange_doesNotEnqueue() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate());
        patch.setStartTime(existing.getStartTime());
        patch.setEndTime(existing.getEndTime());
        patch.setTitle("상태만 변경");

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(scheduleChangeNotificationDebounceService, never())
                .enqueueScheduleChanged(any(), any(), any(), any());
        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService, never())
                .cancelPendingReservationReminders(any(), any(), any());
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
    }

    @Test
    @DisplayName("시간만 변경 — SCHEDULE_CHANGED enqueue, D2/LATE PENDING 취소, send_log 보존, 즉시 dispatch 없음")
    void timeOnlyChange_enqueuesDebounce_cancelsReminderPending() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate());
        patch.setStartTime(LocalTime.of(14, 0));
        patch.setEndTime(LocalTime.of(15, 0));

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(scheduleChangeNotificationDebounceService).enqueueScheduleChanged(
                eq(TENANT_ID),
                any(Schedule.class),
                eq(existing.getDate()),
                eq(LocalTime.of(10, 0)));
        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService)
                .cancelPendingReservationReminders(
                        eq(TENANT_ID),
                        eq(SCHEDULE_ID),
                        eq(BatchNotificationTemplateCodes.RESERVATION_REMINDER_DN_CODES));
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
    }

    @Test
    @DisplayName("날짜 변경 시 send_log 삭제 없음 — D2·LATE PENDING 만 취소(SINGLE 제외), 즉시 dispatch 없음")
    void slotChange_keepsSendLogs_cancelsD2AndLatePendingOnly_noImmediateDispatch() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate().plusDays(12));
        patch.setStartTime(LocalTime.of(9, 0));
        patch.setEndTime(LocalTime.of(10, 0));

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> codesCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(immediateReservationSmsDeferralService)
                .cancelPendingReservationReminders(
                        eq(TENANT_ID),
                        eq(SCHEDULE_ID),
                        codesCaptor.capture());
        assertThat(codesCaptor.getValue())
                .containsExactlyInAnyOrder(
                        BatchNotificationTemplateCodes.RESERVATION_REMINDER_D2,
                        BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_LATE)
                .doesNotContain(BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_SINGLE);
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateSingle(any());
        verify(notificationService, never())
                .sendScheduleChanged(any(), any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService)
                .cancelPendingReservationReminders(
                        eq(TENANT_ID),
                        eq(SCHEDULE_ID),
                        eq(BatchNotificationTemplateCodes.RESERVATION_REMINDER_DN_CODES));
    }

    @Test
    @DisplayName("슬롯 미변경 PUT — D2/LATE send_log 유지")
    void noSlotChange_doesNotInvalidateReminderLogs() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate());
        patch.setStartTime(existing.getStartTime());
        patch.setEndTime(existing.getEndTime());
        patch.setDescription("메모만 변경");

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService, never())
                .cancelPendingReservationReminders(any(), any(), any());
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
    }

    @Test
    @DisplayName("status 만 변경(슬롯 동일) — D2/LATE 로그 삭제·pending 취소 미호출")
    void statusOnlyChange_doesNotResetReminderMarks() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate());
        patch.setStartTime(existing.getStartTime());
        patch.setEndTime(existing.getEndTime());
        patch.setStatus(ScheduleStatus.IN_PROGRESS);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(scheduleChangeNotificationDebounceService, never())
                .enqueueScheduleChanged(any(), any(), any(), any());
        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService, never())
                .cancelPendingReservationReminders(any(), any(), any());
        verify(notificationService, never())
                .sendScheduleChanged(any(), any(), any(), any(), any());
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
    }

    @Test
    @DisplayName("취소만(슬롯 동일) — 리마인드 로그 무효화 분기 미진입")
    void cancellingWithoutSlotChange_doesNotResetReminderMarks() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate());
        patch.setStartTime(existing.getStartTime());
        patch.setEndTime(existing.getEndTime());
        patch.setStatus(ScheduleStatus.CANCELLED);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(scheduleChangeNotificationDebounceService, never())
                .enqueueScheduleChanged(any(), any(), any(), any());
        verify(notificationBatchSendLogRepository, never())
                .deleteByTenantIdAndTargetTypeAndTargetIdAndTemplateCodeIn(
                        any(), any(), any(), any());
        verify(immediateReservationSmsDeferralService, never())
                .cancelPendingReservationReminders(any(), any(), any());
        verify(notificationService, never())
                .sendScheduleChanged(any(), any(), any(), any(), any());
        verify(batchNotificationDispatchService, never()).dispatchReservationReminderD2(any());
        verify(batchNotificationDispatchService, never()).dispatchReservationImmediateLate(any());
    }

    @Test
    @DisplayName("2026-11-11 — 드래그·수정으로 날짜 변경 → 공통 새 슬롯 D-1 리마인드 모듈 호출")
    void slotChange_notifiesCommonRescheduleModule() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate().plusDays(1));
        patch.setStartTime(LocalTime.of(14, 0));
        patch.setEndTime(LocalTime.of(15, 0));
        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(reservationReminderRescheduleService).onSlotChanged(eq(TENANT_ID), any(Schedule.class));
    }

    @Test
    @DisplayName("2026-11-11 — 일시 그대로 재저장 → 새 슬롯 리마인드 모듈 미호출(중복 없음)")
    void sameSlotResave_doesNotNotifyRescheduleModule() {
        Schedule existing = existingConfirmed();
        Schedule patch = new Schedule();
        patch.setDate(existing.getDate());
        patch.setStartTime(existing.getStartTime());
        patch.setEndTime(existing.getEndTime());
        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(existing));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.updateSchedule(SCHEDULE_ID, patch);

        verify(reservationReminderRescheduleService, never()).onSlotChanged(any(), any());
    }
}
