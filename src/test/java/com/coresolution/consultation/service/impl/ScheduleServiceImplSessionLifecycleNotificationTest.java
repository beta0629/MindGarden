package com.coresolution.consultation.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.ConsultationLogExistenceSsot;
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.SalaryLateSessionAutoSyncService;
import com.coresolution.consultation.service.SessionSyncService;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 회기 라이프사이클 알림(SESSION_ENDING_SOON / SESSION_RENEW_PROMPT) 호출 시점 단위 검증.
 *
 * <p>정책(2026-12-07): 예약·가예약·회기 차감 경로에서는 호출하지 않고, 일정 COMPLETED 저장 후
 * {@code afterCommit} 에서만 평가한다. 실제 발송 여부(실측 잔여·임계값)는
 * {@code BatchNotificationDispatchServiceImpl} 가 판정한다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleServiceImpl — 회기 라이프사이클 알림은 COMPLETED afterCommit 에서만")
class ScheduleServiceImplSessionLifecycleNotificationTest {

    private static final String TENANT_ID = "tenant-lifecycle-1";
    private static final Long MAPPING_ID = 4242L;
    private static final Long SCHEDULE_ID = 9001L;
    private static final Long CONSULTANT_ID = 11L;
    private static final Long CLIENT_ID = 22L;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    @Mock private ScheduleRepository scheduleRepository;
    @Mock private com.coresolution.core.security.TenantAccessControlService accessControlService;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private SessionSyncService sessionSyncService;
    @Mock private BatchNotificationDispatchService batchNotificationDispatchService;
    @Mock private MobilePushDispatchService mobilePushDispatchService;
    @Mock private ConsultationLogExistenceSsot consultationLogExistenceSsot;
    @Mock private SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService;
    @Mock private com.coresolution.consultation.service.CommonCodeService commonCodeService;
    @Mock private com.coresolution.consultation.service.StatisticsService statisticsService;
    @Mock private com.coresolution.consultation.service.ConsultationMessageService consultationMessageService;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        scheduleService.useSessionStartClock(
            Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZONE));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("잔여 1 차감 직후(예약 시점)에도 ending/renew 호출 0 — 조기 발송 회귀 방지")
    void deductionToRemainingOne_doesNotDispatchEndingSoon() {
        ConsultantClientMapping mapping = mapping(4, 2);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.of(mapping));
        Schedule schedule = schedule(ScheduleStatus.BOOKED);

        scheduleService.useSessionForSpecificMapping(
            TENANT_ID, MAPPING_ID, CONSULTANT_ID, CLIENT_ID, schedule);

        assertThat(mapping.getRemainingSessions()).isEqualTo(1);
        verify(batchNotificationDispatchService, never()).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, never()).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("마지막 회차 예약 차감(remaining=0)에도 renew 호출 0")
    void deductionToRemainingZero_doesNotDispatchRenewPrompt() {
        ConsultantClientMapping mapping = mapping(4, 1);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.of(mapping));

        scheduleService.useSessionForSpecificMapping(
            TENANT_ID, MAPPING_ID, CONSULTANT_ID, CLIENT_ID, schedule(ScheduleStatus.BOOKED));

        assertThat(mapping.getRemainingSessions()).isZero();
        verifyNoInteractions(batchNotificationDispatchService);
    }

    @Test
    @DisplayName("트랜잭션 없음 — COMPLETED 훅은 즉시 ending/renew 평가를 1회씩 호출")
    void completionHook_withoutTransaction_dispatchesImmediately() {
        scheduleService.dispatchSessionLifecycleAfterCompletion(schedule(ScheduleStatus.COMPLETED));

        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("트랜잭션 활성 — afterCommit 전에는 호출 0, afterCommit 에서만 호출")
    void completionHook_withTransaction_dispatchesOnlyAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();

        scheduleService.dispatchSessionLifecycleAfterCompletion(schedule(ScheduleStatus.COMPLETED));

        verifyNoInteractions(batchNotificationDispatchService);
        List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
        assertThat(syncs).hasSize(1);

        syncs.forEach(TransactionSynchronization::afterCommit);

        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("트랜잭션 롤백 — afterCommit 이 불리지 않으면 호출 0")
    void completionHook_whenRolledBack_neverDispatches() {
        TransactionSynchronizationManager.initSynchronization();

        scheduleService.dispatchSessionLifecycleAfterCompletion(schedule(ScheduleStatus.COMPLETED));
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verifyNoInteractions(batchNotificationDispatchService);
    }

    @Test
    @DisplayName("mappingId 없는 일정 — 훅 skip")
    void completionHook_withoutMappingId_skips() {
        Schedule schedule = schedule(ScheduleStatus.COMPLETED);
        schedule.setMappingId(null);

        scheduleService.dispatchSessionLifecycleAfterCompletion(schedule);

        verifyNoInteractions(batchNotificationDispatchService);
    }

    @Test
    @DisplayName("ENDING_SOON 예외 시에도 RENEW_PROMPT 는 별도 try 로 호출 — 한쪽 실패가 다른 쪽을 막지 않음")
    void completionHook_endingSoonFailure_stillDispatchesRenewPrompt() {
        doThrow(new IllegalStateException("ending-soon-boom"))
            .when(batchNotificationDispatchService).dispatchSessionEndingSoon(MAPPING_ID);

        scheduleService.dispatchSessionLifecycleAfterCompletion(schedule(ScheduleStatus.COMPLETED));

        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("RENEW_PROMPT 예외는 swallow — ENDING_SOON 호출은 유지, 완료 흐름을 막지 않음")
    void completionHook_renewPromptFailure_stillCalledEndingSoon() {
        doThrow(new IllegalStateException("renew-boom"))
            .when(batchNotificationDispatchService).dispatchSessionRenewPrompt(MAPPING_ID);

        scheduleService.dispatchSessionLifecycleAfterCompletion(schedule(ScheduleStatus.COMPLETED));

        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("afterCommit 시점 테넌트 컨텍스트가 비어 있어도 일정의 tenantId 로 호출 후 컨텍스트 복원")
    void completionHook_restoresTenantContext() {
        TransactionSynchronizationManager.initSynchronization();
        scheduleService.dispatchSessionLifecycleAfterCompletion(schedule(ScheduleStatus.COMPLETED));
        TenantContextHolder.clear();
        org.mockito.Mockito.doAnswer(inv -> {
            assertThat(TenantContextHolder.getTenantId()).isEqualTo(TENANT_ID);
            return null;
        }).when(batchNotificationDispatchService).dispatchSessionEndingSoon(MAPPING_ID);

        TransactionSynchronizationManager.getSynchronizations()
            .forEach(TransactionSynchronization::afterCommit);

        verify(batchNotificationDispatchService).dispatchSessionEndingSoon(MAPPING_ID);
        assertThat(TenantContextHolder.getTenantId()).isNull();
    }

    @Test
    @DisplayName("markCompletedAfterConsultationLogIfOpen — COMPLETED 저장 후 훅 호출")
    void markCompletedAfterConsultationLog_triggersHook() {
        Schedule schedule = schedule(ScheduleStatus.BOOKED);
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(schedule));
        when(consultationLogExistenceSsot.existsActiveForSchedule(TENANT_ID, SCHEDULE_ID))
            .thenReturn(true);
        ScheduleServiceImpl spied = spy(scheduleService);
        doNothing().when(spied).deductSessionAtCompletionIfNeeded(any(Schedule.class));

        spied.markCompletedAfterConsultationLogIfOpen(TENANT_ID, SCHEDULE_ID);

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("updateSchedule BOOKED→COMPLETED — COMPLETED 저장 후 훅 호출")
    void updateSchedule_toCompleted_triggersHook() {
        Schedule booked = schedule(ScheduleStatus.BOOKED);
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(booked));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(consultationLogExistenceSsot.existsActiveForSchedule(TENANT_ID, SCHEDULE_ID))
            .thenReturn(true);
        ScheduleServiceImpl spied = spy(scheduleService);
        doNothing().when(spied).deductSessionAtCompletionIfNeeded(any(Schedule.class));
        Schedule update = new Schedule();
        update.setStatus(ScheduleStatus.COMPLETED);

        Schedule saved = spied.updateSchedule(SCHEDULE_ID, update);

        assertThat(saved.getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("completeSchedule — COMPLETED 저장 후 훅 호출")
    void completeSchedule_triggersHook() {
        Schedule schedule = schedule(ScheduleStatus.BOOKED);
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(consultationLogExistenceSsot.existsActiveForSchedule(TENANT_ID, SCHEDULE_ID))
            .thenReturn(true);
        ScheduleServiceImpl spied = spy(scheduleService);
        doNothing().when(spied).deductSessionAtCompletionIfNeeded(any(Schedule.class));

        Schedule completed = spied.completeSchedule(SCHEDULE_ID);

        assertThat(completed.getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("autoCompleteExpiredSchedules — 오늘 만료 CONFIRMED 경로 훅 호출")
    void autoComplete_todayExpiredConfirmed_triggersHook() {
        Schedule schedule = schedule(ScheduleStatus.CONFIRMED);
        when(scheduleRepository.findExpiredConfirmedSchedules(any(), any(), any()))
            .thenReturn(List.of(schedule));
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(schedule));
        when(consultationLogExistenceSsot.existsActiveForSchedule(TENANT_ID, SCHEDULE_ID))
            .thenReturn(true);
        ScheduleServiceImpl spied = spy(scheduleService);
        doNothing().when(spied).deductSessionAtCompletionIfNeeded(any(Schedule.class));

        spied.autoCompleteExpiredSchedules();

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("autoCompleteExpiredSchedules — 지난 BOOKED 경로 훅 호출")
    void autoComplete_pastBooked_triggersHook() {
        Schedule schedule = schedule(ScheduleStatus.BOOKED);
        when(scheduleRepository.findExpiredConfirmedSchedules(any(), any(), any()))
            .thenReturn(List.of());
        when(scheduleRepository.findByDateBeforeAndStatus(eq(TENANT_ID), any(), eq(ScheduleStatus.BOOKED)))
            .thenReturn(List.of(schedule));
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(schedule));
        when(consultationLogExistenceSsot.existsActiveForSchedule(TENANT_ID, SCHEDULE_ID))
            .thenReturn(true);
        ScheduleServiceImpl spied = spy(scheduleService);
        doNothing().when(spied).deductSessionAtCompletionIfNeeded(any(Schedule.class));

        spied.autoCompleteExpiredSchedules();

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("autoCompleteExpiredSchedules — 지난 CONFIRMED 경로 훅 호출")
    void autoComplete_pastConfirmed_triggersHook() {
        Schedule schedule = schedule(ScheduleStatus.CONFIRMED);
        when(scheduleRepository.findExpiredConfirmedSchedules(any(), any(), any()))
            .thenReturn(List.of());
        when(scheduleRepository.findByDateBeforeAndStatus(eq(TENANT_ID), any(), eq(ScheduleStatus.CONFIRMED)))
            .thenReturn(List.of(schedule));
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(schedule));
        when(consultationLogExistenceSsot.existsActiveForSchedule(TENANT_ID, SCHEDULE_ID))
            .thenReturn(true);
        ScheduleServiceImpl spied = spy(scheduleService);
        doNothing().when(spied).deductSessionAtCompletionIfNeeded(any(Schedule.class));

        spied.autoCompleteExpiredSchedules();

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("autoCompleteExpiredSchedules — 지난 IN_PROGRESS 경로 훅 호출")
    void autoComplete_pastInProgress_triggersHook() {
        Schedule schedule = schedule(ScheduleStatus.IN_PROGRESS);
        when(scheduleRepository.findExpiredConfirmedSchedules(any(), any(), any()))
            .thenReturn(List.of());
        when(scheduleRepository.findByDateBeforeAndStatus(eq(TENANT_ID), any(), eq(ScheduleStatus.IN_PROGRESS)))
            .thenReturn(List.of(schedule));
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(schedule));
        when(consultationLogExistenceSsot.existsActiveForSchedule(TENANT_ID, SCHEDULE_ID))
            .thenReturn(true);
        ScheduleServiceImpl spied = spy(scheduleService);
        doNothing().when(spied).deductSessionAtCompletionIfNeeded(any(Schedule.class));

        spied.autoCompleteExpiredSchedules();

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionEndingSoon(MAPPING_ID);
        verify(batchNotificationDispatchService, times(1)).dispatchSessionRenewPrompt(MAPPING_ID);
    }

    @Test
    @DisplayName("마지막 회차 예약 후 취소(updateSchedule BOOKED→CANCELLED) — ending/renew 평가 호출 0")
    void cancelBookedSchedule_doesNotDispatchLifecycle() {
        Schedule booked = schedule(ScheduleStatus.BOOKED);
        booked.setSessionSequence(null);
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(booked));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        Schedule cancel = new Schedule();
        cancel.setStatus(ScheduleStatus.CANCELLED);

        scheduleService.updateSchedule(SCHEDULE_ID, cancel);

        assertThat(booked.getStatus()).isEqualTo(ScheduleStatus.CANCELLED);
        verifyNoInteractions(batchNotificationDispatchService);
    }

    @Test
    @DisplayName("일정 일시만 변경(updateSchedule, 상태 불변) — ending/renew 평가 호출 0 (중복 발송 방지)")
    void changeScheduleSlotOnly_doesNotDispatchLifecycle() {
        Schedule booked = schedule(ScheduleStatus.BOOKED);
        booked.setDate(LocalDate.of(2026, 12, 10));
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(booked));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        Schedule move = new Schedule();
        move.setStatus(ScheduleStatus.BOOKED);
        move.setDate(LocalDate.of(2026, 12, 20));
        move.setStartTime(LocalTime.of(15, 0));
        move.setEndTime(LocalTime.of(16, 0));

        scheduleService.updateSchedule(SCHEDULE_ID, move);

        assertThat(booked.getDate()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(booked.getStatus()).isEqualTo(ScheduleStatus.BOOKED);
        verifyNoInteractions(batchNotificationDispatchService);
    }

    private ConsultantClientMapping mapping(int total, int remaining) {
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(MAPPING_ID);
        mapping.setTenantId(TENANT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setTotalSessions(total);
        mapping.setRemainingSessions(remaining);
        mapping.setUsedSessions(total - remaining);
        return mapping;
    }

    private Schedule schedule(ScheduleStatus status) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setMappingId(MAPPING_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setDate(LocalDate.of(2026, 12, 1));
        schedule.setStartTime(LocalTime.of(10, 0));
        schedule.setEndTime(LocalTime.of(11, 0));
        schedule.setStatus(status);
        schedule.setIsDeleted(false);
        return schedule;
    }
}
