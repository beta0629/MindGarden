package com.coresolution.consultation.service.impl;

import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.ScheduleChangeNotificationDebounceService;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.TenantAccessControlService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ScheduleServiceImpl - 예약 취소 시 회기 복원 단위 테스트
 *
 * @author MindGarden
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleServiceImpl 예약 취소 시 회기 복원 단위 테스트")
class ScheduleServiceImplCancelRestoreSessionTest {

    private static final String TENANT_ID = "test-tenant";
    private static final Long SCHEDULE_ID = 1L;
    private static final Long CONSULTANT_ID = 10L;
    private static final Long CLIENT_ID = 20L;

    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private TenantAccessControlService accessControlService;
    @Mock
    private ConsultantClientMappingRepository mappingRepository;
    @Mock
    private com.coresolution.consultation.repository.UserRepository userRepository;
    @Mock
    private com.coresolution.consultation.repository.VacationRepository vacationRepository;
    @Mock
    private com.coresolution.consultation.repository.BranchRepository branchRepository;
    @Mock
    private com.coresolution.consultation.service.CommonCodeService commonCodeService;
    @Mock
    private com.coresolution.consultation.service.ConsultantAvailabilityService consultantAvailabilityService;
    @Mock
    private com.coresolution.consultation.service.SessionSyncService sessionSyncService;
    @Mock
    private com.coresolution.consultation.service.StatisticsService statisticsService;
    @Mock
    private com.coresolution.consultation.service.ConsultationMessageService consultationMessageService;
    @Mock
    private com.coresolution.core.service.DashboardIntegrationService dashboardIntegrationService;

    @Mock
    private NotificationService notificationService;
    @Mock
    private com.coresolution.consultation.service.ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper;

    @Mock
    private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;

    @Mock
    private ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService;
    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("cancelSchedule - BOOKED 예약 취소 시 매핑 회기 1회 복원")
    void cancelSchedule_booked_restoresSession() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(1);

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(100L);
        mapping.setTotalSessions(10);
        mapping.setRemainingSessions(9);
        mapping.setUsedSessions(1);
        mapping.setStatus(MappingStatus.ACTIVE);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                eq(TENANT_ID), eq(CONSULTANT_ID), eq(CLIENT_ID)))
                .thenReturn(List.of(mapping));

        Schedule result = scheduleService.cancelSchedule(SCHEDULE_ID, "테스트 취소");

        assertThat(result.getStatus()).isEqualTo(ScheduleStatus.CANCELLED);
        assertThat(result.getSessionSequence()).isNull();

        ArgumentCaptor<ConsultantClientMapping> mappingCaptor = ArgumentCaptor.forClass(ConsultantClientMapping.class);
        verify(mappingRepository).save(mappingCaptor.capture());
        ConsultantClientMapping savedMapping = mappingCaptor.getValue();
        assertThat(savedMapping.getRemainingSessions()).isEqualTo(10);
        assertThat(savedMapping.getUsedSessions()).isEqualTo(0);

        ArgumentCaptor<Schedule> scheduleCaptor = ArgumentCaptor.forClass(Schedule.class);
        verify(scheduleRepository, atLeastOnce()).save(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getAllValues())
                .anySatisfy(s -> assertThat(s.getSessionSequence()).isNull());
    }

    @Test
    @DisplayName("cancelSchedule - CONFIRMED 예약 취소 시에도 회기 복원")
    void cancelSchedule_confirmed_restoresSession() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.CONFIRMED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(5);

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(100L);
        mapping.setRemainingSessions(5);
        mapping.setUsedSessions(5);
        mapping.setStatus(MappingStatus.ACTIVE);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                eq(TENANT_ID), eq(CONSULTANT_ID), eq(CLIENT_ID)))
                .thenReturn(List.of(mapping));

        Schedule result = scheduleService.cancelSchedule(SCHEDULE_ID, "사유");

        assertThat(result.getSessionSequence()).isNull();
        ArgumentCaptor<ConsultantClientMapping> mappingCaptor = ArgumentCaptor.forClass(ConsultantClientMapping.class);
        verify(mappingRepository).save(mappingCaptor.capture());
        assertThat(mappingCaptor.getValue().getRemainingSessions()).isEqualTo(6);
        assertThat(mappingCaptor.getValue().getUsedSessions()).isEqualTo(4);
    }

    @Test
    @DisplayName("cancelSchedule - COMPLETED 예약은 취소해도 회기 복원 안 함")
    void cancelSchedule_completed_doesNotRestoreSession() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.COMPLETED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.cancelSchedule(SCHEDULE_ID, "테스트");

        verify(scheduleRepository).save(any(Schedule.class));
        verify(mappingRepository, never()).findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(any(), any(), any());
        verify(mappingRepository, never()).save(any(ConsultantClientMapping.class));
    }

    @Test
    @DisplayName("cancelSchedule - sessionSequence null이면 회기 복원 안 함")
    void cancelSchedule_nullSessionSequence_doesNotRestoreSession() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(null);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        Schedule result = scheduleService.cancelSchedule(SCHEDULE_ID, "백필만 된 일정 취소");

        assertThat(result.getSessionSequence()).isNull();
        verify(mappingRepository, never()).findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(any(), any(), any());
        verify(mappingRepository, never()).save(any(ConsultantClientMapping.class));
        // 복원 스킵이므로 sessionSequence 해제 save 추가 호출 없음 (상태 저장 1회만)
        verify(scheduleRepository, times(1)).save(any(Schedule.class));
    }

    @Test
    @DisplayName("cancelSchedule - schedule.mappingId 우선으로 회기 복원, ACTIVE rem>0이면 매칭은 열어둠")
    void cancelSchedule_usesScheduleMappingId_first() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(2);
        schedule.setMappingId(200L);
        schedule.setDate(LocalDate.now().plusDays(1));

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(200L);
        mapping.setRemainingSessions(3);
        mapping.setUsedSessions(7);
        mapping.setStatus(MappingStatus.ACTIVE);
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(200L)))
                .thenReturn(Optional.of(mapping));
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        scheduleService.cancelSchedule(SCHEDULE_ID, "mappingId 우선");

        verify(mappingRepository, atLeastOnce()).findByTenantIdAndId(eq(TENANT_ID), eq(200L));
        verify(mappingRepository, never()).findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(any(), any(), any());
        // ACTIVE rem>0 보호: 형제 점유 일정 일괄 취소 조회 없음
        verify(scheduleRepository, never())
                .findByTenantIdAndConsultantIdAndClientIdAndDateGreaterThanEqual(
                        any(), any(), any(), any(LocalDate.class));

        ArgumentCaptor<ConsultantClientMapping> mappingCaptor = ArgumentCaptor.forClass(ConsultantClientMapping.class);
        verify(mappingRepository, atLeastOnce()).save(mappingCaptor.capture());
        ConsultantClientMapping lastSaved = mappingCaptor.getValue();
        assertThat(lastSaved.getId()).isEqualTo(200L);
        // 회기 복원(+1) 유지, rem>0이므로 매칭 CANCELLED 금지(남은 회기 배정 큐 유지)
        assertThat(lastSaved.getRemainingSessions()).isEqualTo(4);
        assertThat(lastSaved.getUsedSessions()).isEqualTo(6);
        assertThat(lastSaved.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(schedule.getSessionSequence()).isNull();
    }

    @Test
    @DisplayName("cancelSchedule - 복수 ACTIVE 매핑 시 최신 1건으로 회기 복원")
    void cancelSchedule_multipleActiveMappings_picksLatestActive() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(1);

        ConsultantClientMapping olderMapping = new ConsultantClientMapping();
        olderMapping.setId(100L);
        olderMapping.setRemainingSessions(5);
        olderMapping.setUsedSessions(5);
        olderMapping.setStatus(MappingStatus.ACTIVE);
        olderMapping.setUpdatedAt(LocalDateTime.of(2026, 1, 1, 10, 0));

        ConsultantClientMapping newerMapping = new ConsultantClientMapping();
        newerMapping.setId(101L);
        newerMapping.setRemainingSessions(8);
        newerMapping.setUsedSessions(2);
        newerMapping.setStatus(MappingStatus.ACTIVE);
        newerMapping.setUpdatedAt(LocalDateTime.of(2026, 6, 1, 10, 0));

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                eq(TENANT_ID), eq(CONSULTANT_ID), eq(CLIENT_ID)))
                .thenReturn(List.of(olderMapping, newerMapping));

        scheduleService.cancelSchedule(SCHEDULE_ID, "복수 매핑");

        ArgumentCaptor<ConsultantClientMapping> mappingCaptor = ArgumentCaptor.forClass(ConsultantClientMapping.class);
        verify(mappingRepository).save(mappingCaptor.capture());
        assertThat(mappingCaptor.getValue().getId()).isEqualTo(101L);
        assertThat(mappingCaptor.getValue().getRemainingSessions()).isEqualTo(9);
    }

    @Test
    @DisplayName("cancelSchedule - 매핑 조회 예외 시 롤백(예외 전파), 회기/매핑 불변")
    void cancelSchedule_mappingLookupFails_throwsAndLeavesSessionUnchanged() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(1);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                eq(TENANT_ID), eq(CONSULTANT_ID), eq(CLIENT_ID)))
                .thenThrow(new RuntimeException("DB lookup failed"));

        assertThatThrownBy(() -> scheduleService.cancelSchedule(SCHEDULE_ID, "조회 실패"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("DB lookup failed");

        // 단위테스트: 예외 전파. @Transactional 환경에서는 CANCELLED save 도 롤백 대상.
        // 메모리 객체는 save 이후 시점의 CANCELLED 일 수 있으나, sessionSequence·매핑은 불변.
        assertThat(schedule.getSessionSequence()).isEqualTo(1);
        verify(mappingRepository, never()).save(any(ConsultantClientMapping.class));
    }

    @Test
    @DisplayName("cancelSchedule - mapping.save 실패 시 예외 전파, 회기 복원 없음")
    void cancelSchedule_mappingSaveFails_throwsAndDoesNotClearSequence() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(1);
        schedule.setMappingId(200L);

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(200L);
        mapping.setTotalSessions(10);
        mapping.setRemainingSessions(9);
        mapping.setUsedSessions(1);
        mapping.setStatus(MappingStatus.ACTIVE);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(200L)))
                .thenReturn(Optional.of(mapping));
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenThrow(new RuntimeException("mapping save failed"));

        assertThatThrownBy(() -> scheduleService.cancelSchedule(SCHEDULE_ID, "복원 저장 실패"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("mapping save failed");

        // save 실패로 clearScheduleSessionSequence 미실행 → sessionSequence 유지(TX 롤백 대상)
        assertThat(schedule.getSessionSequence()).isEqualTo(1);
        verify(mappingRepository).save(any(ConsultantClientMapping.class));
    }

    @Test
    @DisplayName("cancelSchedule - 복원 성공 시 해당 스케줄 sessionSequence만 null, rem>0이면 매칭 ACTIVE 유지")
    void cancelSchedule_clearsOnlyCancelledScheduleSessionSequence() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(3);
        schedule.setMappingId(200L);
        schedule.setDate(LocalDate.now().plusDays(1));

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(200L);
        mapping.setTotalSessions(10);
        mapping.setRemainingSessions(7);
        mapping.setUsedSessions(3);
        mapping.setStatus(MappingStatus.ACTIVE);
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(200L)))
                .thenReturn(Optional.of(mapping));
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Schedule result = scheduleService.cancelSchedule(SCHEDULE_ID, "해당 스케줄만 해제");

        assertThat(result.getSessionSequence()).isNull();
        assertThat(result.getId()).isEqualTo(SCHEDULE_ID);

        ArgumentCaptor<Schedule> scheduleCaptor = ArgumentCaptor.forClass(Schedule.class);
        verify(scheduleRepository, atLeastOnce()).save(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getAllValues())
                .allMatch(s -> SCHEDULE_ID.equals(s.getId()));
        assertThat(scheduleCaptor.getAllValues())
                .anySatisfy(s -> assertThat(s.getSessionSequence()).isNull());
        verify(scheduleRepository, never())
                .findByTenantIdAndConsultantIdAndClientIdAndDateGreaterThanEqual(
                        any(), any(), any(), any(LocalDate.class));

        ArgumentCaptor<ConsultantClientMapping> mappingCaptor = ArgumentCaptor.forClass(ConsultantClientMapping.class);
        verify(mappingRepository, atLeastOnce()).save(mappingCaptor.capture());
        ConsultantClientMapping lastSaved = mappingCaptor.getValue();
        assertThat(lastSaved.getUsedSessions()).isEqualTo(2);
        assertThat(lastSaved.getRemainingSessions()).isEqualTo(8);
        assertThat(lastSaved.getStatus()).isEqualTo(MappingStatus.ACTIVE);
    }

    @Test
    @DisplayName("cancelSchedule - sessionSequence 해제 후 동일 스케줄은 재차감 가능 상태(이중차감 게이트 해제)")
    void cancelSchedule_clearsSequence_enablesSingleRedeductionOnRebook() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(2);
        schedule.setMappingId(200L);
        schedule.setDate(LocalDate.now().plusDays(1));

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(200L);
        mapping.setTotalSessions(10);
        mapping.setRemainingSessions(8);
        mapping.setUsedSessions(2);
        mapping.setStatus(MappingStatus.ACTIVE);
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(200L)))
                .thenReturn(Optional.of(mapping));
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Schedule cancelled = scheduleService.cancelSchedule(SCHEDULE_ID, "재예약 대비");

        // 멱등 차감 게이트(sessionSequence != null)가 해제되어 재BOOKED 시 1회만 차감 가능
        assertThat(cancelled.getSessionSequence()).isNull();
        assertThat(cancelled.getStatus()).isEqualTo(ScheduleStatus.CANCELLED);
        assertThat(mapping.getUsedSessions()).isEqualTo(1);
        assertThat(mapping.getRemainingSessions()).isEqualTo(9);
        // rem>0 보호: 매칭은 ACTIVE 유지(남은 회기 재배정·재예약 가능)
        assertThat(mapping.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        verify(scheduleRepository, never())
                .findByTenantIdAndConsultantIdAndClientIdAndDateGreaterThanEqual(
                        any(), any(), any(), any(LocalDate.class));
    }

    @Test
    @DisplayName("재귀속된 일정 취소는 타깃 ACTIVE에서 1회만 원복")
    void cancelSchedule_reassignedToTarget_restoresTargetOnce() {
        Long targetId = 3150L;
        Schedule schedule = bookedOnMapping(targetId, 4);
        ConsultantClientMapping target = activeMapping(targetId, 18, 4, 14);
        ConsultantClientMapping other = activeMapping(999L, 10, 3, 7);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(targetId)))
                .thenReturn(Optional.of(target));
        when(mappingRepository.save(any(ConsultantClientMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.cancelSchedule(SCHEDULE_ID, "재귀속 일정 취소");

        assertThat(target.getUsedSessions()).isEqualTo(3);
        assertThat(target.getRemainingSessions()).isEqualTo(15);
        assertThat(other.getUsedSessions()).isEqualTo(3);
        assertThat(schedule.getSessionSequence()).isNull();
        assertThat(schedule.getMappingId()).isEqualTo(targetId);
        verify(mappingRepository, never()).findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                any(), any(), any());
    }

    @Test
    @DisplayName("차감된 적 없는 추가 패키지 일정 취소는 타깃 사용 회기를 원복하지 않음")
    void cancelSchedule_neverDeductedAdditionalLabel_doesNotRestoreTarget() {
        Long additionalId = 3200L;
        Long targetId = 3150L;
        Schedule schedule = bookedOnMapping(additionalId, 1);
        ConsultantClientMapping additional = activeMapping(additionalId, 3, 3, 0);
        additional.setStatus(MappingStatus.TERMINATED);
        ConsultantClientMapping target = activeMapping(targetId, 15, 3, 12);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(additionalId)))
                .thenReturn(Optional.of(additional));

        scheduleService.cancelSchedule(SCHEDULE_ID, "미차감 일정 취소");

        assertThat(target.getUsedSessions()).isEqualTo(3);
        assertThat(target.getRemainingSessions()).isEqualTo(12);
        assertThat(additional.getUsedSessions()).isEqualTo(3);
        assertThat(additional.getRemainingSessions()).isZero();
        assertThat(schedule.getSessionSequence()).isNull();
        verify(mappingRepository, never()).save(any(ConsultantClientMapping.class));
        verify(mappingRepository, never()).findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                any(), any(), any());
    }

    @Test
    @DisplayName("같은 일정 이중 취소는 타깃 회기를 1회만 원복")
    void cancelSchedule_twice_restoresOnlyOnce() {
        Long targetId = 3150L;
        Schedule schedule = bookedOnMapping(targetId, 4);
        ConsultantClientMapping target = activeMapping(targetId, 18, 4, 14);

        when(scheduleRepository.findByTenantIdAndId(eq(TENANT_ID), eq(SCHEDULE_ID)))
                .thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(targetId)))
                .thenReturn(Optional.of(target));
        when(mappingRepository.save(any(ConsultantClientMapping.class))).thenAnswer(inv -> inv.getArgument(0));

        scheduleService.cancelSchedule(SCHEDULE_ID, "첫 취소");
        schedule.setStatus(ScheduleStatus.BOOKED);
        scheduleService.cancelSchedule(SCHEDULE_ID, "재취소");

        assertThat(target.getUsedSessions()).isEqualTo(3);
        assertThat(target.getRemainingSessions()).isEqualTo(15);
        assertThat(schedule.getSessionSequence()).isNull();
    }

    @Test
    @DisplayName("없는 일정 id 확정은 EntityNotFoundException")
    void confirmSchedule_missingId_throwsEntityNotFound() {
        Long missingId = 9999L;
        when(scheduleRepository.findByTenantIdAndIdForUpdate(eq(TENANT_ID), eq(missingId)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> scheduleService.confirmSchedule(missingId, "확정", null))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND);
    }

    private Schedule bookedOnMapping(Long mappingId, int sequence) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setSessionSequence(sequence);
        schedule.setMappingId(mappingId);
        schedule.setDate(LocalDate.now().plusDays(1));
        return schedule;
    }

    private ConsultantClientMapping activeMapping(Long id, int total, int used, int remaining) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(remaining);
        mapping.setStatus(MappingStatus.ACTIVE);
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        return mapping;
    }
}
