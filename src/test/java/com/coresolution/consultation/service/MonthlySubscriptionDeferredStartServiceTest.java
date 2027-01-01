package com.coresolution.consultation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.util.MonthlySubscriptionPlan;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * {@link MonthlySubscriptionDeferredStartService} 날짜 경계·무동작 조건.
 *
 * @author CoreSolution
 * @since 2026-12-31
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("대기 월 정액 시작일 확정")
class MonthlySubscriptionDeferredStartServiceTest {

    private static final String TENANT = "tenant-deferred";
    private static final Long CLIENT_ID = 21L;

    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private ScheduleRepository scheduleRepository;
    @InjectMocks private MonthlySubscriptionDeferredStartService service;

    private ConsultantClientMapping pass;
    private ConsultantClientMapping deferred;

    @BeforeEach
    void setUp() {
        pass = mapping(1L);
        pass.setStatus(MappingStatus.CANCELLED);
        deferred = mapping(2L);
        MonthlySubscriptionDeferredStartService.applyDeferredAssignment(
                deferred, MonthlySubscriptionPlan.of(LocalDate.of(2027, 1, 4), 4));
        deferred.setAssignedAt(LocalDate.of(2027, 1, 3).atTime(10, 0));
        when(mappingRepository.findDeferredUsagePeriodMappings(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION), anyCollection()))
                .thenReturn(List.of(deferred));
        when(mappingRepository.findAllByTenantIdAndClientIdWithDetails(TENANT, CLIENT_ID))
                .thenReturn(List.of(pass, deferred));
    }

    @ParameterizedTest
    @CsvSource({
            "2027-03-15T14:59:59Z, 2027-03-16",
            "2027-03-15T15:00:00Z, 2027-03-17",
            "2027-12-31T14:59:59Z, 2028-01-01"
    })
    @DisplayName("UTC 시계여도 KST 자정을 경계로 다음 날을 정한다")
    void closureUsesKstDate(String instant, String expected) {
        service.useClock(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));

        assertThat(service.confirmAfterSessionPassClosed(TENANT, pass)).isEqualTo(1);

        assertThat(deferred.getUsagePeriodStart()).isEqualTo(LocalDate.parse(expected));
        assertThat(deferred.getConsultationWeekday()).isEqualTo(4);
    }

    @Test
    @DisplayName("배정 전 상담을 뒤늦게 완료하면 배정일 다음 날보다 앞서지 않는다")
    void completionBeforeAssignmentIsFloored() {
        pass.setStatus(MappingStatus.SESSIONS_EXHAUSTED);
        Schedule old = new Schedule();
        old.setId(9L);
        old.setClientId(CLIENT_ID);
        old.setMappingId(1L);
        old.setDate(LocalDate.of(2026, 12, 1));

        service.confirmAfterCompletion(TENANT, old);

        assertThat(deferred.getUsagePeriodStart()).isEqualTo(LocalDate.of(2027, 1, 4));
    }

    @Test
    @DisplayName("대기 월 정액이 없거나 테넌트가 없으면 아무것도 읽거나 쓰지 않는다")
    void noOpWithoutDeferred() {
        assertThat(service.reconcile(TENANT, 99L)).isZero();
        assertThat(service.reconcile(null, CLIENT_ID)).isZero();

        verify(mappingRepository, never()).findAllByTenantIdAndClientIdWithDetails(any(), any());
        verify(mappingRepository, never()).save(any());
        verifyNoInteractions(scheduleRepository);
    }

    @Test
    @DisplayName("요일도 기간도 없는 월 정액과 회기권은 대기가 아니다")
    void onlyDeferredShapeIsDeferred() {
        ConsultantClientMapping bare = mapping(3L);
        bare.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        assertThat(bare.isUsagePeriodDeferred()).isFalse();
        assertThat(pass.isUsagePeriodDeferred()).isFalse();
        assertThat(deferred.isUsagePeriodDeferred()).isTrue();
    }

    private static ConsultantClientMapping mapping(Long id) {
        User consultant = new User();
        consultant.setId(11L);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTenantId(TENANT);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setTotalSessions(4);
        mapping.setUsedSessions(0);
        mapping.setRemainingSessions(id == 1L ? 0 : 4);
        return mapping;
    }
}
