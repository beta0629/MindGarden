package com.coresolution.consultation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 회기권 소진 후 월 정액 시작일 확정.
 *
 * @author CoreSolution
 * @since 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("MonthlySubscriptionDeferredStartService")
class MonthlySubscriptionDeferredStartServiceTest {

    private static final String TENANT = "tenant-deferred";
    private static final Long CLIENT_ID = 21L;
    private static final Long CONSULTANT_ID = 11L;
    private static final ZoneId SEOUL = ReservationSmsBusinessHours.ZONE_SEOUL;

    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private ScheduleRepository scheduleRepository;
    @InjectMocks private MonthlySubscriptionDeferredStartService service;

    @BeforeEach
    void setUp() {
        when(mappingRepository.findByUsagePeriodEnd(anyString(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(mappingRepository.findOverlappingUsagePeriodForUpdate(
                anyString(), any(), any(), any(), anyCollection(), any(), any()))
                .thenReturn(List.of());
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("회기권 잔여가 있으면 시작일을 확정하지 않는다")
    void doesNotConfirmWhileSessionPassRemaining() {
        when(mappingRepository.sumActiveSessionPassRemainingSessions(TENANT, CLIENT_ID)).thenReturn(2L);
        ConsultantClientMapping deferred = deferredMonthly(100L, 1);

        int confirmed = service.confirmDeferredStarts(TENANT, CLIENT_ID, LocalDate.of(2027, 3, 16));

        assertThat(confirmed).isZero();
        assertThat(deferred.getUsagePeriodStart()).isNull();
        verify(mappingRepository, never()).save(any());
    }

    @Test
    @DisplayName("잔여 0이어도 미완료 회기권 일정이 있으면 확정하지 않는다")
    void doesNotConfirmWhileOpenOccupying() {
        when(mappingRepository.sumActiveSessionPassRemainingSessions(TENANT, CLIENT_ID)).thenReturn(0L);
        when(mappingRepository.findSessionPassMappingIdsByTenantIdAndClientId(TENANT, CLIENT_ID))
                .thenReturn(List.of(50L));
        when(scheduleRepository.countByMappingIdsAndStatuses(
                eq(TENANT), eq(List.of(50L)), eq(ScheduleStatus.occupyingStatusesForProvisionalMapping())))
                .thenReturn(1L);

        assertThat(service.confirmDeferredStartsFromTomorrow(TENANT, CLIENT_ID)).isZero();
        verify(mappingRepository, never()).save(any());
    }

    @Test
    @DisplayName("마지막 회기 완료일 다음 날로 시작일을 확정하고 종료일·회기 수를 계산한다")
    void confirmsStartDayAfterCompletion() {
        when(mappingRepository.sumActiveSessionPassRemainingSessions(TENANT, CLIENT_ID)).thenReturn(0L);
        when(mappingRepository.findSessionPassMappingIdsByTenantIdAndClientId(TENANT, CLIENT_ID))
                .thenReturn(List.of(50L));
        when(scheduleRepository.countByMappingIdsAndStatuses(anyString(), any(), any())).thenReturn(0L);
        ConsultantClientMapping deferred = deferredMonthly(100L, 1); // Monday
        when(mappingRepository.findDeferredMonthlySubscriptions(eq(TENANT), eq(CLIENT_ID), any()))
                .thenReturn(List.of(deferred));

        LocalDate completedOn = LocalDate.of(2027, 3, 15);
        int confirmed = service.confirmDeferredStartsAfterCompletion(TENANT, CLIENT_ID, completedOn);

        assertThat(confirmed).isEqualTo(1);
        assertThat(deferred.getUsagePeriodStart()).isEqualTo(LocalDate.of(2027, 3, 16));
        assertThat(deferred.getUsagePeriodEnd()).isEqualTo(LocalDate.of(2027, 4, 15));
        assertThat(deferred.getConsultationWeekday()).isEqualTo(1);
        // 2027-03-16(화) ~ 2027-04-15, 월요일 4회 (3/22·3/29·4/5·4/12)
        assertThat(deferred.getTotalSessions()).isEqualTo(4);
        assertThat(deferred.getRemainingSessions()).isEqualTo(4);
        assertThat(deferred.getStatus()).isEqualTo(MappingStatus.ACTIVE);
    }

    @Test
    @DisplayName("환불·취소 확정은 Asia/Seoul 자정 전후 Clock 기준으로 내일을 쓴다")
    void confirmsFromTomorrowWithFixedClockAroundMidnight() {
        // 2027-03-15 23:30 KST
        Clock beforeMidnight = Clock.fixed(Instant.parse("2027-03-15T14:30:00Z"), SEOUL);
        service.useClock(beforeMidnight);
        when(mappingRepository.sumActiveSessionPassRemainingSessions(TENANT, CLIENT_ID)).thenReturn(0L);
        when(mappingRepository.findSessionPassMappingIdsByTenantIdAndClientId(TENANT, CLIENT_ID))
                .thenReturn(List.of());
        ConsultantClientMapping deferred = deferredMonthly(101L, 4);
        when(mappingRepository.findDeferredMonthlySubscriptions(eq(TENANT), eq(CLIENT_ID), any()))
                .thenReturn(List.of(deferred));

        assertThat(service.confirmDeferredStartsFromTomorrow(TENANT, CLIENT_ID)).isEqualTo(1);
        assertThat(deferred.getUsagePeriodStart()).isEqualTo(LocalDate.of(2027, 3, 16));

        // 2027-03-16 00:30 KST → 내일은 17일
        ConsultantClientMapping deferred2 = deferredMonthly(102L, 4);
        when(mappingRepository.findDeferredMonthlySubscriptions(eq(TENANT), eq(CLIENT_ID), any()))
                .thenReturn(List.of(deferred2));
        Clock afterMidnight = Clock.fixed(Instant.parse("2027-03-15T15:30:00Z"), SEOUL);
        service.useClock(afterMidnight);

        assertThat(service.confirmDeferredStartsFromTomorrow(TENANT, CLIENT_ID)).isEqualTo(1);
        assertThat(deferred2.getUsagePeriodStart()).isEqualTo(LocalDate.of(2027, 3, 17));
    }

    @Test
    @DisplayName("회기권이 없는 내담자는 shouldDefer 가 false")
    void noSessionPass_notDeferred() {
        when(mappingRepository.sumActiveSessionPassRemainingSessions(TENANT, CLIENT_ID)).thenReturn(0L);
        assertThat(service.shouldDeferPeriodStart(TENANT, CLIENT_ID)).isFalse();
    }

    private static ConsultantClientMapping deferredMonthly(Long id, int weekday) {
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTenantId(TENANT);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setConsultationWeekday(weekday);
        mapping.setTotalSessions(0);
        mapping.setUsedSessions(0);
        mapping.setRemainingSessions(0);
        return mapping;
    }
}
