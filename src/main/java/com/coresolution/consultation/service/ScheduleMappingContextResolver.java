package com.coresolution.consultation.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.coresolution.consultation.constant.ClientEngagementTypeConstants;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.entity.Client;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import java.util.Collections;
import java.util.function.Supplier;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.support.MergedPackageDisplayResolver;
import com.coresolution.consultation.service.support.MergedPackageDisplayResolver.MergedPackageDisplay;
import com.coresolution.core.context.TenantContextHolder;
import lombok.Value;

/**
 * 스케줄 응답용 매칭 컨텍스트: 일정 시점 매칭(total·mappingId)과 현재 ACTIVE 매칭(remaining) 분리.
 *
 * @author CoreSolution
 * @since 2026-05-20
 */
public final class ScheduleMappingContextResolver {

    private ScheduleMappingContextResolver() {
    }

    /**
     * @param scheduleMappingForDisplay 일정 시점 매칭 (totalSessions·응답 mappingId·paymentTiming)
     * @param currentActiveMapping      현재 ACTIVE/SESSIONS_EXHAUSTED (remainingSessions)
     * @param paymentTiming             일정 시점 매칭 paymentTiming
     * @param engagementType            내담자 engagementType (없으면 paymentTiming 에서 파생)
     */
    @Value
    public static class ScheduleMappingResponseContext {
        Long mappingId;
        Integer totalSessions;
        Integer remainingSessions;
        String paymentTiming;
        String engagementType;
        String packageName;
        String displayPackageName;
        List<String> mergedPackageNames;

        public ScheduleMappingResponseContext(
                Long mappingId,
                Integer totalSessions,
                Integer remainingSessions,
                String paymentTiming,
                String engagementType) {
            this(mappingId, totalSessions, remainingSessions, paymentTiming, engagementType,
                    null, null, Collections.emptyList());
        }

        public ScheduleMappingResponseContext(
                Long mappingId,
                Integer totalSessions,
                Integer remainingSessions,
                String paymentTiming,
                String engagementType,
                String packageName,
                String displayPackageName,
                List<String> mergedPackageNames) {
            this.mappingId = mappingId;
            this.totalSessions = totalSessions;
            this.remainingSessions = remainingSessions;
            this.paymentTiming = paymentTiming;
            this.engagementType = engagementType;
            this.packageName = packageName;
            this.displayPackageName = displayPackageName;
            this.mergedPackageNames = mergedPackageNames != null
                    ? mergedPackageNames
                    : Collections.emptyList();
        }

        /** 매핑 컨텍스트 없음 — 필드 전부 null */
        public static ScheduleMappingResponseContext empty() {
            return new ScheduleMappingResponseContext(null, null, null, null, null);
        }
    }

    public static ScheduleMappingResponseContext resolveForScheduleResponse(
            Schedule schedule,
            String tenantId,
            ConsultantClientMappingRepository mappingRepository,
            Map<String, ConsultantClientMapping> activeOrExhaustedLookup) {
        return resolveForScheduleResponse(schedule, tenantId, mappingRepository, activeOrExhaustedLookup, null);
    }

    /**
     * 일정 응답용 매칭 컨텍스트. {@code client} 가 있으면 engagementType 을 내담자에서 읽는다.
     *
     * @param schedule 일정
     * @param tenantId 테넌트
     * @param mappingRepository 매핑 저장소
     * @param activeOrExhaustedLookup ACTIVE/소진 룩업
     * @param client 내담자 엔티티(배치 로드 결과, null 허용)
     * @return 매칭 컨텍스트
     */
    public static ScheduleMappingResponseContext resolveForScheduleResponse(
            Schedule schedule,
            String tenantId,
            ConsultantClientMappingRepository mappingRepository,
            Map<String, ConsultantClientMapping> activeOrExhaustedLookup,
            Client client) {
        if (schedule == null || mappingRepository == null) {
            return emptyContext();
        }
        String resolvedTenantId = resolveTenantId(schedule, tenantId);
        ConsultantClientMapping scheduleMapping = resolveScheduleMapping(schedule, resolvedTenantId, mappingRepository);
        ConsultantClientMapping currentMapping = selectRemainingSource(scheduleMapping,
                () -> resolveActiveOrExhaustedMapping(
                        resolvedTenantId,
                        schedule.getConsultantId(),
                        schedule.getClientId(),
                        activeOrExhaustedLookup,
                        mappingRepository),
                schedule.getDate());

        Long mappingId = schedule.getMappingId();
        if (mappingId == null && scheduleMapping != null) {
            mappingId = scheduleMapping.getId();
        }
        Integer totalSessions = scheduleMapping != null ? scheduleMapping.getTotalSessions() : null;
        Integer remainingSessions = currentMapping != null ? currentMapping.getRemainingSessions() : null;
        String paymentTiming = scheduleMapping != null ? scheduleMapping.getPaymentTiming() : null;
        if (paymentTiming == null && currentMapping != null) {
            paymentTiming = currentMapping.getPaymentTiming();
        }
        String engagementType = resolveEngagementType(client, paymentTiming);
        ConsultantClientMapping packageTarget = scheduleMapping != null ? scheduleMapping : currentMapping;
        MergedPackageDisplay mergedDisplay = packageTarget != null
                ? MergedPackageDisplayResolver.resolveSingle(
                        resolvedTenantId, packageTarget, schedule.getClientId(), mappingRepository)
                : MergedPackageDisplay.plain(null);

        return new ScheduleMappingResponseContext(
                mappingId,
                totalSessions,
                remainingSessions,
                paymentTiming,
                engagementType,
                mergedDisplay.rawPackageName(),
                mergedDisplay.displayPackageName(),
                mergedDisplay.mergedPackageNames());
    }

    /**
     * 내담자 engagementType 우선, 없으면 paymentTiming 파생(기관연계·바우처).
     *
     * @param client 내담자(null 허용)
     * @param paymentTiming 매핑 paymentTiming
     * @return engagementType 또는 null
     */
    public static String resolveEngagementType(Client client, String paymentTiming) {
        if (client != null && client.getEngagementType() != null && !client.getEngagementType().isBlank()) {
            return client.getEngagementType().trim().toUpperCase();
        }
        if (PaymentTimingConstants.isInstitutionLink(paymentTiming)) {
            return ClientEngagementTypeConstants.INSTITUTION_LINK;
        }
        if (PaymentTimingConstants.isVoucher(paymentTiming)) {
            return PaymentTimingConstants.VOUCHER;
        }
        return null;
    }

    /**
     * 일정 {@code created_at} 기준 당시 유효 매칭 (TERMINATED 포함). 복수 후보 시 가장 최근 생성 매칭.
     */
    public static ConsultantClientMapping resolveMappingForScheduleAtBookingTime(
            Schedule schedule,
            String tenantId,
            ConsultantClientMappingRepository mappingRepository) {
        if (schedule == null
                || mappingRepository == null
                || schedule.getConsultantId() == null
                || schedule.getClientId() == null) {
            return null;
        }
        String resolvedTenantId = resolveTenantId(schedule, tenantId);
        if (resolvedTenantId == null || resolvedTenantId.isEmpty()) {
            return null;
        }
        LocalDateTime bookingAt = schedule.getCreatedAt();
        if (bookingAt == null) {
            return null;
        }
        List<ConsultantClientMapping> mappings = mappingRepository
                .findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        resolvedTenantId, schedule.getConsultantId(), schedule.getClientId());
        return selectEffectiveMapping(mappings, bookingAt, schedule.getDate());
    }

    /**
     * 매핑에 묶이지 않은 일정의 매핑. 예약 당시 유효한 매핑 중 상담일이 이용 기간에 드는 월 정액이 있으면 그 매핑,
     * 없으면 가장 최근에 만든 회기권이다.
     *
     * @param candidates 같은 상담사·내담자의 매핑 (null 허용)
     * @param bookingAt 예약 시각
     * @param consultationDate 상담일
     * @return 매핑, 없으면 null
     */
    static ConsultantClientMapping selectEffectiveMapping(
            List<ConsultantClientMapping> candidates, LocalDateTime bookingAt, LocalDate consultationDate) {
        if (candidates == null || bookingAt == null) {
            return null;
        }
        List<ConsultantClientMapping> effective = candidates.stream()
                .filter(mapping -> isMappingEffectiveAt(mapping, bookingAt))
                .toList();
        return MonthlySubscriptionMappingResolver.coveringDate(effective, consultationDate)
                .or(() -> effective.stream()
                        .filter(mapping -> !mapping.isMonthlySubscription())
                        .max(Comparator.comparing(ConsultantClientMapping::getCreatedAt,
                                Comparator.nullsLast(Comparator.naturalOrder()))))
                .orElse(null);
    }

    /**
     * 잔여 회기를 읽을 매핑. 월 정액은 기간마다 매핑이 따로이므로 일정이 속한 매핑을 보고, 회기권은 현재 이용 중인
     * 매핑을 본다. 다른 매핑에 속하거나 이용 기간 밖인 일정에는 월 정액의 잔여를 보이지 않는다.
     *
     * @param scheduleMapping 일정이 속한 매핑 (null 허용)
     * @param current 현재 이용 중인 매핑 조회
     * @param consultationDate 상담일
     * @return 잔여 회기를 읽을 매핑, 없으면 null
     */
    static ConsultantClientMapping selectRemainingSource(ConsultantClientMapping scheduleMapping,
            Supplier<ConsultantClientMapping> current, LocalDate consultationDate) {
        if (scheduleMapping != null && scheduleMapping.isMonthlySubscription()) {
            return scheduleMapping;
        }
        ConsultantClientMapping active = current.get();
        if (active == null || !active.isMonthlySubscription()) {
            return active;
        }
        return scheduleMapping == null && MonthlySubscriptionMappingResolver.isUsableOn(active, consultationDate)
                ? active : null;
    }

    private static ConsultantClientMapping resolveScheduleMapping(
            Schedule schedule,
            String tenantId,
            ConsultantClientMappingRepository mappingRepository) {
        if (schedule.getMappingId() != null && tenantId != null && !tenantId.isEmpty()) {
            return mappingRepository.findByTenantIdAndId(tenantId, schedule.getMappingId()).orElse(null);
        }
        return resolveMappingForScheduleAtBookingTime(schedule, tenantId, mappingRepository);
    }

    private static boolean isMappingEffectiveAt(ConsultantClientMapping mapping, LocalDateTime instant) {
        if (mapping == null || instant == null) {
            return false;
        }
        LocalDateTime mappingCreatedAt = mapping.getCreatedAt();
        if (mappingCreatedAt != null && instant.isBefore(mappingCreatedAt)) {
            return false;
        }
        LocalDateTime terminatedAt = mapping.getTerminatedAt();
        return terminatedAt == null || instant.isBefore(terminatedAt);
    }

    public static Map<String, ConsultantClientMapping> buildActiveOrExhaustedMappingLookup(
            String tenantId,
            ConsultantClientMappingRepository mappingRepository) {
        if (tenantId == null || tenantId.isEmpty() || mappingRepository == null) {
            return Map.of();
        }
        List<ConsultantClientMapping> mappings = mappingRepository.findActiveOrExhaustedByTenantId(tenantId);
        Map<String, ConsultantClientMapping> lookup = new HashMap<>();
        for (ConsultantClientMapping mapping : mappings) {
            if (mapping.getConsultant() == null || mapping.getClient() == null) {
                continue;
            }
            Long consultantId = mapping.getConsultant().getId();
            Long clientId = mapping.getClient().getId();
            if (consultantId == null || clientId == null) {
                continue;
            }
            String key = mappingLookupKey(consultantId, clientId);
            lookup.merge(key, mapping, ScheduleMappingContextResolver::preferActiveMapping);
        }
        return lookup;
    }

    public static ConsultantClientMapping resolveActiveOrExhaustedMapping(
            String tenantId,
            Long consultantId,
            Long clientId,
            Map<String, ConsultantClientMapping> mappingLookup,
            ConsultantClientMappingRepository mappingRepository) {
        if (consultantId == null || clientId == null || tenantId == null || tenantId.isEmpty()) {
            return null;
        }
        if (mappingLookup != null && !mappingLookup.isEmpty()) {
            ConsultantClientMapping fromLookup = mappingLookup.get(mappingLookupKey(consultantId, clientId));
            if (fromLookup != null) {
                return fromLookup;
            }
        }
        if (mappingRepository == null) {
            return null;
        }
        List<ConsultantClientMapping> candidates = mappingRepository
                .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(tenantId, consultantId, clientId);
        return selectLatestActiveOrExhaustedMapping(preferSessionPasses(candidates)).orElse(null);
    }

    /**
     * ACTIVE/SESSIONS_EXHAUSTED 복수 매핑 중 최신 1건 선택 (NonUniqueResult 방지).
     */
    public static java.util.Optional<ConsultantClientMapping> selectLatestActiveOrExhaustedMapping(
            List<ConsultantClientMapping> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return java.util.Optional.empty();
        }
        Comparator<ConsultantClientMapping> recency = mappingRecencyComparator();
        java.util.Optional<ConsultantClientMapping> active = candidates.stream()
                .filter(m -> m.getStatus() == MappingStatus.ACTIVE)
                .max(recency);
        if (active.isPresent()) {
            return active;
        }
        return candidates.stream()
                .filter(m -> m.getStatus() == MappingStatus.SESSIONS_EXHAUSTED)
                .max(recency);
    }

    /**
     * 회기 소비에 쓸 ACTIVE 매핑 선택 — 잔여 회기·기관연계를 우선한다.
     *
     * <ol>
     *   <li>{@code remainingSessions &gt; 0} 인 ACTIVE 중 최신</li>
     *   <li>없으면 INSTITUTION_LINK ACTIVE 중 최신</li>
     *   <li>없으면 {@link #selectLatestActiveOrExhaustedMapping} fallback</li>
     * </ol>
     *
     * @param candidates ACTIVE/SESSIONS_EXHAUSTED 후보
     * @return 선택된 매핑
     * @author CoreSolution
     * @since 2026-11-11
     */
    public static java.util.Optional<ConsultantClientMapping> selectLatestActiveWithRemainingSessions(
            List<ConsultantClientMapping> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return java.util.Optional.empty();
        }
        Comparator<ConsultantClientMapping> recency = mappingRecencyComparator();
        java.util.Optional<ConsultantClientMapping> withRemaining = candidates.stream()
                .filter(m -> m.getStatus() == MappingStatus.ACTIVE)
                .filter(m -> m.getRemainingSessions() != null && m.getRemainingSessions() > 0)
                .max(recency);
        if (withRemaining.isPresent()) {
            return withRemaining;
        }
        java.util.Optional<ConsultantClientMapping> institutionLink = candidates.stream()
                .filter(m -> m.getStatus() == MappingStatus.ACTIVE)
                .filter(m -> PaymentTimingConstants.isInstitutionLink(m.getPaymentTiming()))
                .max(recency);
        if (institutionLink.isPresent()) {
            return institutionLink;
        }
        return selectLatestActiveOrExhaustedMapping(candidates);
    }

    /**
     * 예약 즉시/리마인더 SMS 전용 매핑 선택.
     *
     * <p>우선순위: ACTIVE → SESSIONS_EXHAUSTED → PENDING_PAYMENT (현장결제 가예약).
     * {@code preferPendingPayment=true} 이면 PENDING_PAYMENT(SAME_DAY) 를 ACTIVE 보다 우선한다.
     *
     * @param candidates           후보 목록
     * @param preferPendingPayment 가예약(TENTATIVE) 분기 시 true
     * @return 선택된 매핑
     * @since 2026-07-19
     */
    public static java.util.Optional<ConsultantClientMapping> selectLatestMappingForReservationSms(
            List<ConsultantClientMapping> candidates, boolean preferPendingPayment) {
        if (candidates == null || candidates.isEmpty()) {
            return java.util.Optional.empty();
        }
        Comparator<ConsultantClientMapping> recency = mappingRecencyComparator();
        if (preferPendingPayment) {
            java.util.Optional<ConsultantClientMapping> pending = candidates.stream()
                    .filter(m -> m.getStatus() == MappingStatus.PENDING_PAYMENT)
                    .max(recency);
            if (pending.isPresent()) {
                return pending;
            }
        }
        java.util.Optional<ConsultantClientMapping> activeOrExhausted =
                selectLatestActiveOrExhaustedMapping(candidates);
        if (activeOrExhausted.isPresent()) {
            return activeOrExhausted;
        }
        return candidates.stream()
                .filter(m -> m.getStatus() == MappingStatus.PENDING_PAYMENT)
                .max(recency);
    }

    private static Comparator<ConsultantClientMapping> mappingRecencyComparator() {
        return Comparator
                .comparing(ConsultantClientMapping::getUpdatedAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(ConsultantClientMapping::getCreatedAt, Comparator.nullsFirst(Comparator.naturalOrder()));
    }

    private static List<ConsultantClientMapping> preferSessionPasses(List<ConsultantClientMapping> candidates) {
        if (candidates == null || candidates.stream().allMatch(ConsultantClientMapping::isMonthlySubscription)) {
            return candidates;
        }
        return candidates.stream().filter(mapping -> !mapping.isMonthlySubscription()).toList();
    }

    private static ConsultantClientMapping preferActiveMapping(
            ConsultantClientMapping existing,
            ConsultantClientMapping incoming) {
        // 월 정액 일정은 자기 매핑의 잔여를 쓰므로, 쌍 단위 룩업은 회기권 일정이 볼 회기권을 우선한다.
        if (existing.isMonthlySubscription() != incoming.isMonthlySubscription()) {
            return existing.isMonthlySubscription() ? incoming : existing;
        }
        if (existing.getStatus() == MappingStatus.ACTIVE
                && incoming.getStatus() == MappingStatus.ACTIVE) {
            return selectLatestActiveOrExhaustedMapping(List.of(existing, incoming)).orElse(existing);
        }
        if (existing.getStatus() == MappingStatus.ACTIVE) {
            return existing;
        }
        if (incoming.getStatus() == MappingStatus.ACTIVE) {
            return incoming;
        }
        return selectLatestActiveOrExhaustedMapping(List.of(existing, incoming)).orElse(existing);
    }

    private static String mappingLookupKey(Long consultantId, Long clientId) {
        return consultantId + ":" + clientId;
    }

    private static String resolveTenantId(Schedule schedule, String tenantId) {
        if (tenantId != null && !tenantId.isEmpty()) {
            return tenantId;
        }
        if (schedule.getTenantId() != null && !schedule.getTenantId().isEmpty()) {
            return schedule.getTenantId();
        }
        return TenantContextHolder.getTenantId();
    }

    private static ScheduleMappingResponseContext emptyContext() {
        return ScheduleMappingResponseContext.empty();
    }
}
