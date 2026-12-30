package com.coresolution.consultation.service;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.ScheduleMappingContextResolver.ScheduleMappingResponseContext;
import com.coresolution.core.context.TenantContextHolder;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 김민선(client 14)·단회기→10회기 전환 시 캘린더 회기 응답 컨텍스트 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-05-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleMappingContextResolver")
class ScheduleMappingContextResolverTest {

    private static final String TENANT_ID = "tenant-kim-minseon";
    private static final Long CONSULTANT_ID = 3L;
    private static final Long CLIENT_ID = 14L;
    private static final LocalDateTime BOOKED_AT = LocalDateTime.of(2027, 2, 20, 10, 0);

    @Mock
    private ConsultantClientMappingRepository mappingRepository;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("4/4 단회기 일정 — totalSessions=1, sessionSequence=1 (표기 없음은 프론트)")
    void singleSessionSchedule_usesHistoricalMappingTotal() {
        ConsultantClientMapping singleMapping = mapping(11L, 1, 0, MappingStatus.TERMINATED,
                LocalDateTime.of(2026, 4, 3, 10, 0),
                LocalDateTime.of(2026, 4, 17, 17, 22));
        ConsultantClientMapping tenPackMapping = mapping(32L, 10, 5, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 4, 17, 17, 22), null);

        Schedule schedule = schedule(2L, 11L, 1,
                LocalDateTime.of(2026, 4, 3, 9, 0),
                LocalDate.of(2026, 4, 4));

        when(mappingRepository.findByTenantIdAndId(TENANT_ID, 11L)).thenReturn(Optional.of(singleMapping));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID)).thenReturn(List.of(tenPackMapping));

        ScheduleMappingResponseContext context = ScheduleMappingContextResolver.resolveForScheduleResponse(
                schedule, TENANT_ID, mappingRepository, Map.of());

        assertThat(context.getMappingId()).isEqualTo(11L);
        assertThat(context.getTotalSessions()).isEqualTo(1);
        assertThat(context.getRemainingSessions()).isEqualTo(5);
        assertThat(schedule.getSessionSequence()).isEqualTo(1);
    }

    @Test
    @DisplayName("4/22 10회기 1회차 — totalSessions=10, sessionSequence=1")
    void tenPackFirstSession_usesTenPackMappingTotal() {
        ConsultantClientMapping tenPackMapping = mapping(32L, 10, 9, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 4, 17, 17, 22), null);

        Schedule schedule = schedule(31L, 32L, 1,
                LocalDateTime.of(2026, 4, 21, 10, 0),
                LocalDate.of(2026, 4, 22));

        when(mappingRepository.findByTenantIdAndId(TENANT_ID, 32L)).thenReturn(Optional.of(tenPackMapping));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID)).thenReturn(List.of(tenPackMapping));

        ScheduleMappingResponseContext context = ScheduleMappingContextResolver.resolveForScheduleResponse(
                schedule, TENANT_ID, mappingRepository, Map.of());

        assertThat(context.getMappingId()).isEqualTo(32L);
        assertThat(context.getTotalSessions()).isEqualTo(10);
        assertThat(context.getRemainingSessions()).isEqualTo(9);
        assertThat(schedule.getSessionSequence()).isEqualTo(1);
    }

    @Test
    @DisplayName("mapping_id 없을 때 created_at 기준 TERMINATED 단회기 매칭 역산")
    void resolvesMappingAtBookingTimeWhenMappingIdMissing() {
        ConsultantClientMapping singleMapping = mapping(17L, 1, 0, MappingStatus.TERMINATED,
                LocalDateTime.of(2026, 4, 7, 8, 0),
                LocalDateTime.of(2026, 4, 17, 17, 22));
        ConsultantClientMapping tenPackMapping = mapping(32L, 10, 8, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 4, 17, 17, 22), null);

        Schedule schedule = schedule(14L, null, 1,
                LocalDateTime.of(2026, 4, 7, 12, 0),
                LocalDate.of(2026, 4, 8));

        when(mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                eq(TENANT_ID), eq(CONSULTANT_ID), eq(CLIENT_ID)))
                .thenReturn(List.of(tenPackMapping, singleMapping));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID)).thenReturn(List.of(tenPackMapping));

        ScheduleMappingResponseContext context = ScheduleMappingContextResolver.resolveForScheduleResponse(
                schedule, TENANT_ID, mappingRepository, Map.of());

        assertThat(context.getMappingId()).isEqualTo(17L);
        assertThat(context.getTotalSessions()).isEqualTo(1);
    }

    @Test
    @DisplayName("복수 ACTIVE/SESSIONS_EXHAUSTED 매핑 — ACTIVE 최신 1건 선택 (NonUnique 방지)")
    void selectLatestActiveOrExhaustedMapping_prefersLatestActive() {
        ConsultantClientMapping olderActive = mapping(10L, 5, 2, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 4, 1, 9, 0), null);
        olderActive.setUpdatedAt(LocalDateTime.of(2026, 4, 1, 9, 0));
        ConsultantClientMapping newerActive = mapping(11L, 10, 8, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 4, 10, 9, 0), null);
        newerActive.setUpdatedAt(LocalDateTime.of(2026, 4, 10, 9, 0));

        var selected = ScheduleMappingContextResolver.selectLatestActiveOrExhaustedMapping(
                List.of(olderActive, newerActive));

        assertThat(selected).isPresent();
        assertThat(selected.get().getId()).isEqualTo(11L);
    }

    @Test
    @DisplayName("selectLatestActiveWithRemainingSessions — 최신 소진 ACTIVE보다 rem>0 ACTIVE 우선")
    void selectLatestActiveWithRemainingSessions_prefersRemainingOverNewerExhausted() {
        ConsultantClientMapping remaining = mapping(32L, 10, 10, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 11, 1, 10, 0), null);
        remaining.setUpdatedAt(LocalDateTime.of(2026, 11, 1, 10, 0));
        remaining.setPaymentTiming(PaymentTimingConstants.ADVANCE);

        ConsultantClientMapping exhaustedNewer = mapping(11L, 1, 0, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 11, 10, 18, 0), null);
        exhaustedNewer.setUpdatedAt(LocalDateTime.of(2026, 11, 10, 18, 0));
        exhaustedNewer.setPaymentTiming(PaymentTimingConstants.SAME_DAY_CARD);

        var selected = ScheduleMappingContextResolver.selectLatestActiveWithRemainingSessions(
                List.of(exhaustedNewer, remaining));

        assertThat(selected).isPresent();
        assertThat(selected.get().getId()).isEqualTo(32L);
    }

    @Test
    @DisplayName("selectLatestActiveWithRemainingSessions — rem=0이면 INSTITUTION_LINK ACTIVE 우선")
    void selectLatestActiveWithRemainingSessions_prefersInstitutionLinkWhenNoRemaining() {
        ConsultantClientMapping exhausted = mapping(11L, 1, 0, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 11, 10, 18, 0), null);
        exhausted.setUpdatedAt(LocalDateTime.of(2026, 11, 10, 18, 0));
        exhausted.setPaymentTiming(PaymentTimingConstants.ADVANCE);

        ConsultantClientMapping institutionLink = mapping(44L, 0, 0, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 11, 5, 9, 0), null);
        institutionLink.setUpdatedAt(LocalDateTime.of(2026, 11, 5, 9, 0));
        institutionLink.setPaymentTiming(PaymentTimingConstants.INSTITUTION_LINK);

        var selected = ScheduleMappingContextResolver.selectLatestActiveWithRemainingSessions(
                List.of(exhausted, institutionLink));

        assertThat(selected).isPresent();
        assertThat(selected.get().getId()).isEqualTo(44L);
    }

    @Test
    @DisplayName("selectLatestMappingForReservationSms — PENDING_PAYMENT만 있으면 선택")
    void selectLatestMappingForReservationSms_selectsPendingPaymentWhenOnly() {
        ConsultantClientMapping pending = mapping(50L, 1, 1, MappingStatus.PENDING_PAYMENT,
                LocalDateTime.of(2026, 7, 19, 10, 0), null);
        pending.setUpdatedAt(LocalDateTime.of(2026, 7, 19, 10, 0));

        var selected = ScheduleMappingContextResolver.selectLatestMappingForReservationSms(
                List.of(pending), false);

        assertThat(selected).isPresent();
        assertThat(selected.get().getId()).isEqualTo(50L);
    }

    @Test
    @DisplayName("selectLatestMappingForReservationSms — preferPendingPayment 시 PENDING_PAYMENT 우선")
    void selectLatestMappingForReservationSms_prefersPendingWhenRequested() {
        ConsultantClientMapping active = mapping(10L, 10, 8, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 7, 1, 9, 0), null);
        active.setUpdatedAt(LocalDateTime.of(2026, 7, 1, 9, 0));
        ConsultantClientMapping pending = mapping(50L, 1, 1, MappingStatus.PENDING_PAYMENT,
                LocalDateTime.of(2026, 7, 19, 10, 0), null);
        pending.setUpdatedAt(LocalDateTime.of(2026, 7, 19, 10, 0));

        var selected = ScheduleMappingContextResolver.selectLatestMappingForReservationSms(
                List.of(active, pending), true);

        assertThat(selected).isPresent();
        assertThat(selected.get().getId()).isEqualTo(50L);
    }

    @Test
    @DisplayName("buildActiveOrExhaustedMappingLookup — 복수 ACTIVE merge 시 최신 1건 유지")
    void buildActiveOrExhaustedMappingLookup_mergesMultipleActiveToLatest() {
        ConsultantClientMapping olderActive = mapping(10L, 5, 2, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 4, 1, 9, 0), null);
        olderActive.setUpdatedAt(LocalDateTime.of(2026, 4, 1, 9, 0));
        ConsultantClientMapping newerActive = mapping(11L, 10, 8, MappingStatus.ACTIVE,
                LocalDateTime.of(2026, 4, 10, 9, 0), null);
        newerActive.setUpdatedAt(LocalDateTime.of(2026, 4, 10, 9, 0));
        olderActive.getConsultant().setId(CONSULTANT_ID);
        olderActive.getClient().setId(CLIENT_ID);
        newerActive.getConsultant().setId(CONSULTANT_ID);
        newerActive.getClient().setId(CLIENT_ID);

        when(mappingRepository.findActiveOrExhaustedByTenantId(TENANT_ID))
                .thenReturn(List.of(olderActive, newerActive));

        var lookup = ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(
                TENANT_ID, mappingRepository);

        assertThat(lookup).containsKey(CONSULTANT_ID + ":" + CLIENT_ID);
        assertThat(lookup.get(CONSULTANT_ID + ":" + CLIENT_ID).getId()).isEqualTo(11L);
    }

    @Test
    @DisplayName("월 정액 일정은 다른 기간 매핑이 아니라 자기 매핑의 잔여를 보여 준다")
    void monthlySchedule_usesOwnMappingRemaining() {
        ConsultantClientMapping march = monthly(71L, 1, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31));
        ConsultantClientMapping april = monthly(72L, 4, LocalDate.of(2027, 4, 1), LocalDate.of(2027, 4, 30));
        when(mappingRepository.findActiveOrExhaustedByTenantId(TENANT_ID)).thenReturn(List.of(march, april));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, 71L)).thenReturn(Optional.of(march));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, 72L)).thenReturn(Optional.of(april));
        var lookup = ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(TENANT_ID, mappingRepository);

        assertThat(remainingOf(schedule(1L, 71L, 1, BOOKED_AT, LocalDate.of(2027, 3, 8)), lookup)).isEqualTo(1);
        assertThat(remainingOf(schedule(2L, 72L, 1, BOOKED_AT, LocalDate.of(2027, 4, 5)), lookup)).isEqualTo(4);
    }

    @Test
    @DisplayName("매핑에 묶이지 않은 일정은 상담일이 드는 월 정액의 매핑과 잔여를 쓴다")
    void unlinkedSchedule_usesMonthlyCoveringDate() {
        ConsultantClientMapping march = monthly(71L, 1, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31));
        ConsultantClientMapping april = monthly(72L, 4, LocalDate.of(2027, 4, 1), LocalDate.of(2027, 4, 30));
        when(mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID)).thenReturn(List.of(april, march));

        ScheduleMappingResponseContext context = ScheduleMappingContextResolver.resolveForScheduleResponse(
                schedule(1L, null, 1, BOOKED_AT, LocalDate.of(2027, 3, 8)), TENANT_ID, mappingRepository, Map.of());

        assertThat(context.getMappingId()).isEqualTo(71L);
        assertThat(context.getRemainingSessions()).isEqualTo(1);
    }

    @Test
    @DisplayName("월 정액을 함께 쓰는 내담자의 회기권 일정은 회기권 잔여를 그대로 보여 준다")
    void sessionPassSchedule_ignoresMonthlyRemaining() {
        ConsultantClientMapping pass = mapping(61L, 10, 7, MappingStatus.SESSIONS_EXHAUSTED, BOOKED_AT, null);
        ConsultantClientMapping march = monthly(71L, 1, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31));
        when(mappingRepository.findActiveOrExhaustedByTenantId(TENANT_ID)).thenReturn(List.of(march, pass));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, 61L)).thenReturn(Optional.of(pass));
        var lookup = ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(TENANT_ID, mappingRepository);
        Schedule schedule = schedule(1L, 61L, 1, BOOKED_AT, LocalDate.of(2027, 3, 8));

        assertThat(remainingOf(schedule, lookup)).isEqualTo(7);
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID)).thenReturn(List.of(march, pass), List.of(march));
        assertThat(remainingOf(schedule, Map.of())).isEqualTo(7);
        assertThat(remainingOf(schedule, Map.of())).isNull();
    }

    private Integer remainingOf(Schedule schedule, Map<String, ConsultantClientMapping> lookup) {
        return ScheduleMappingContextResolver.resolveForScheduleResponse(
                schedule, TENANT_ID, mappingRepository, lookup).getRemainingSessions();
    }

    private static ConsultantClientMapping monthly(Long id, int remaining, LocalDate start, LocalDate end) {
        ConsultantClientMapping mapping = mapping(id, 4, remaining, MappingStatus.ACTIVE, BOOKED_AT, null);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(start);
        mapping.setUsagePeriodEnd(end);
        return mapping;
    }

    private static Schedule schedule(
            Long id,
            Long mappingId,
            int sessionSequence,
            LocalDateTime createdAt,
            LocalDate date) {
        Schedule schedule = new Schedule();
        schedule.setId(id);
        schedule.setTenantId(TENANT_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setMappingId(mappingId);
        schedule.setSessionSequence(sessionSequence);
        schedule.setCreatedAt(createdAt);
        schedule.setDate(date);
        schedule.setStartTime(LocalTime.of(17, 0));
        schedule.setEndTime(LocalTime.of(18, 0));
        schedule.setScheduleType("CONSULTATION");
        return schedule;
    }

    private static ConsultantClientMapping mapping(
            Long id,
            int total,
            int remaining,
            MappingStatus status,
            LocalDateTime createdAt,
            LocalDateTime terminatedAt) {
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTenantId(TENANT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setTotalSessions(total);
        mapping.setRemainingSessions(remaining);
        mapping.setStatus(status);
        mapping.setCreatedAt(createdAt);
        mapping.setTerminatedAt(terminatedAt);
        return mapping;
    }
}
