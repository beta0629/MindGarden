package com.coresolution.consultation.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.service.TenantService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * ScheduleAutoCompleteService 지난 일정 COMPLETED 경로의 회기 라이프사이클 훅 검증.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleAutoCompleteService — 지난 일정 완료 후 라이프사이클 훅")
class ScheduleAutoCompleteServiceLifecycleHookTest {

    private static final Long SCHEDULE_ID = 461L;
    private static final Long CONSULTANT_ID = 10L;
    private static final Long CLIENT_ID = 27L;
    private static final Long MAPPING_ID = 276L;

    @Mock private ScheduleService scheduleService;
    @Mock private ScheduleRepository scheduleRepository;
    @Mock private ConsultationLogExistenceSsot consultationLogExistenceSsot;
    @Mock private RealTimeStatisticsService realTimeStatisticsService;
    @Mock private PlSqlScheduleValidationService plSqlScheduleValidationService;
    @Mock private SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService;
    @Mock private TenantService tenantService;
    @Mock private ConfigurableApplicationContext applicationContext;

    @InjectMocks
    private ScheduleAutoCompleteService autoCompleteService;

    private String tenantId;

    @BeforeEach
    void setUp() {
        tenantId = "tenant-lifecycle-hook-" + UUID.randomUUID();
        TenantContextHolder.setTenantId(tenantId);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("지난 BOOKED + 상담일지 있음 → COMPLETED 전환 후 dispatchSessionLifecycleAfterCompletion 호출")
    void pastBooked_withConsultationLog_dispatchesLifecycleHook() {
        when(applicationContext.isActive()).thenReturn(true);
        when(tenantService.getAllActiveTenantIds()).thenReturn(List.of(tenantId));
        when(scheduleRepository.findExpiredConfirmedSchedules(eq(tenantId), any(LocalDate.class), any(LocalTime.class)))
            .thenReturn(List.of());

        Schedule past = pastBookedSchedule();
        when(scheduleRepository.findByDateBeforeAndStatus(eq(tenantId), any(LocalDate.class), eq(ScheduleStatus.BOOKED)))
            .thenReturn(List.of(past));
        when(scheduleRepository.findByDateBeforeAndStatus(eq(tenantId), any(LocalDate.class), eq(ScheduleStatus.CONFIRMED)))
            .thenReturn(List.of());
        when(consultationLogExistenceSsot.existsActiveForSchedule(tenantId, SCHEDULE_ID)).thenReturn(true);
        when(scheduleRepository.findByTenantIdAndId(tenantId, SCHEDULE_ID)).thenReturn(Optional.of(past));
        when(scheduleService.isBeforeSessionStart(past)).thenReturn(false);
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        autoCompleteService.autoCompleteExpiredSchedules();

        verify(scheduleService).deductSessionAtCompletionIfNeeded(past);
        verify(salaryLateSessionAutoSyncService).syncAfterScheduleCompleted(past);
        verify(scheduleService).dispatchSessionLifecycleAfterCompletion(past);
    }

    @Test
    @DisplayName("지난 BOOKED + 상담일지 없음 → 라이프사이클 훅 미호출")
    void pastBooked_withoutConsultationLog_skipsLifecycleHook() {
        when(applicationContext.isActive()).thenReturn(true);
        when(tenantService.getAllActiveTenantIds()).thenReturn(List.of(tenantId));
        when(scheduleRepository.findExpiredConfirmedSchedules(eq(tenantId), any(LocalDate.class), any(LocalTime.class)))
            .thenReturn(List.of());

        Schedule past = pastBookedSchedule();
        when(scheduleRepository.findByDateBeforeAndStatus(eq(tenantId), any(LocalDate.class), eq(ScheduleStatus.BOOKED)))
            .thenReturn(List.of(past));
        when(scheduleRepository.findByDateBeforeAndStatus(eq(tenantId), any(LocalDate.class), eq(ScheduleStatus.CONFIRMED)))
            .thenReturn(List.of());
        when(consultationLogExistenceSsot.existsActiveForSchedule(tenantId, SCHEDULE_ID)).thenReturn(false);
        when(plSqlScheduleValidationService.createConsultationRecordReminder(
            any(), any(), any(), any(), any())).thenReturn(java.util.Map.of("success", false));

        autoCompleteService.autoCompleteExpiredSchedules();

        verify(scheduleService, never()).dispatchSessionLifecycleAfterCompletion(any());
        verify(scheduleService, never()).deductSessionAtCompletionIfNeeded(any());
    }

    private Schedule pastBookedSchedule() {
        Schedule s = new Schedule();
        s.setId(SCHEDULE_ID);
        s.setTenantId(tenantId);
        s.setConsultantId(CONSULTANT_ID);
        s.setClientId(CLIENT_ID);
        s.setMappingId(MAPPING_ID);
        s.setStatus(ScheduleStatus.BOOKED);
        s.setScheduleType("CONSULTATION");
        s.setDate(LocalDate.now().minusDays(2));
        s.setStartTime(LocalTime.of(9, 0));
        s.setEndTime(LocalTime.of(10, 0));
        s.setTitle("상담");
        return s;
    }
}
