package com.coresolution.consultation.service.support;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.util.MonthlySubscriptionPeriodCalculator;
import com.coresolution.consultation.util.MonthlySubscriptionPlan;

/**
 * 월 정액 배정의 이용 기간 결정. 배정 생성과 미리보기가 같은 결과를 내도록 함께 쓴다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionPlanResolver {

    /** 새 월 정액과 기간이 겹치면 안 되는 상태. 환불 종료(결제 REFUNDED)는 리포지토리 쿼리에서 제외된다. */
    private static final Set<MappingStatus> OVERLAP_STATUSES = Set.of(
            MappingStatus.PENDING_PAYMENT, MappingStatus.PAYMENT_CONFIRMED, MappingStatus.DEPOSIT_PENDING,
            MappingStatus.DEPOSIT_CONFIRMED, MappingStatus.ACTIVE, MappingStatus.INACTIVE, MappingStatus.SUSPENDED,
            MappingStatus.SESSIONS_EXHAUSTED);

    private MonthlySubscriptionPlanResolver() {
    }

    /**
     * 이용 기간과 회기 수를 정한다.
     *
     * <p>같은 상담사·내담자의 직전 월 정액이 끝난 다음 날 바로 이어지면 직전 기간의 기준일을 잇고, 요일을 고르지
     * 않았으면 직전 상담 요일을 쓴다. 이어지지 않으면 새 시작일이 기준일이다.</p>
     *
     * @param mappingRepository   매핑 저장소
     * @param tenantId            테넌트 ID
     * @param consultantId        상담사 사용자 ID (null 이면 이어지는 기간을 찾지 않음)
     * @param clientId            내담자 사용자 ID (null 이면 이어지는 기간을 찾지 않음)
     * @param periodStart         이용 시작일
     * @param consultationWeekday 고른 상담 요일. 고르지 않았으면 null
     * @return 계산 결과
     * @throws IllegalArgumentException 시작일이 없거나 요일이 범위를 벗어난 경우
     */
    public static MonthlySubscriptionPlan resolve(
            ConsultantClientMappingRepository mappingRepository,
            String tenantId,
            Long consultantId,
            Long clientId,
            LocalDate periodStart,
            Integer consultationWeekday) {
        if (periodStart == null || consultantId == null || clientId == null) {
            return MonthlySubscriptionPlan.of(periodStart, consultationWeekday);
        }
        return mappingRepository.findByUsagePeriodEnd(tenantId, consultantId, clientId,
                        ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, periodStart.minusDays(1))
                .stream()
                .filter(previous -> continuesAt(previous, periodStart))
                .findFirst()
                .map(previous -> MonthlySubscriptionPlan.ofContinuing(
                        periodStart,
                        previous.getUsagePeriodAnchorDay(),
                        consultationWeekday != null ? consultationWeekday : previous.getConsultationWeekday()))
                .orElseGet(() -> MonthlySubscriptionPlan.of(periodStart, consultationWeekday));
    }

    /**
     * 같은 상담사·내담자에게 기간이 겹치는 월 정액이 없는지 확인한다. 내담자 행을 잠근 뒤 호출해야 동시 등록도 막는다.
     *
     * <p>회기를 모두 쓴(SESSIONS_EXHAUSTED) 월 정액도 기간이 겹치면 거절한다. 환불로 종료된 매핑만 겹쳐도 등록·
     * 이전을 허용한다.</p>
     *
     * @param mappingRepository 매핑 저장소
     * @param tenantId          테넌트 ID
     * @param consultantId      상담사 사용자 ID
     * @param clientId          내담자 사용자 ID
     * @param plan              확인할 이용 기간
     * @throws IllegalArgumentException 겹치는 월 정액이 있는 경우
     */
    public static void requireNoOverlap(
            ConsultantClientMappingRepository mappingRepository,
            String tenantId,
            Long consultantId,
            Long clientId,
            MonthlySubscriptionPlan plan) {
        requireNoOverlap(mappingRepository, tenantId, consultantId, clientId, plan, Set.of());
    }

    /**
     * {@link #requireNoOverlap(ConsultantClientMappingRepository, String, Long, Long, MonthlySubscriptionPlan)}
     * 와 같으나, 제외할 매핑 ID(상담사 이전 중인 원 매핑 등)를 넘길 수 있다.
     *
     * @param excludeMappingIds 겹침 검사에서 제외할 매핑 ID (null 이면 없음)
     */
    public static void requireNoOverlap(
            ConsultantClientMappingRepository mappingRepository,
            String tenantId,
            Long consultantId,
            Long clientId,
            MonthlySubscriptionPlan plan,
            Set<Long> excludeMappingIds) {
        List<ConsultantClientMapping> overlapping =
                findOverlapping(mappingRepository, tenantId, consultantId, clientId, plan, excludeMappingIds);
        if (!overlapping.isEmpty()) {
            ConsultantClientMapping mapping = overlapping.get(0);
            throw new IllegalArgumentException(String.format(MonthlySubscriptionMessages.MSG_PERIOD_OVERLAP_FMT,
                    mapping.getUsagePeriodStart(), mapping.getUsagePeriodEnd()));
        }
    }

    /**
     * {@link #requireNoOverlap} 과 같은 기준으로 기간이 겹치는 월 정액을 찾는다.
     *
     * @return 겹치는 매핑 (시작일 순). 없으면 빈 목록
     */
    public static List<ConsultantClientMapping> findOverlapping(
            ConsultantClientMappingRepository mappingRepository,
            String tenantId,
            Long consultantId,
            Long clientId,
            MonthlySubscriptionPlan plan,
            Set<Long> excludeMappingIds) {
        List<ConsultantClientMapping> overlapping = mappingRepository.findOverlappingUsagePeriodForUpdate(
                tenantId, consultantId, clientId, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                OVERLAP_STATUSES, plan.periodStart(), plan.periodEnd());
        Set<Long> excluded = excludeMappingIds != null ? excludeMappingIds : Set.of();
        return overlapping.stream()
                .filter(mapping -> mapping.getId() == null || !excluded.contains(mapping.getId()))
                .toList();
    }

    private static boolean continuesAt(ConsultantClientMapping previous, LocalDate periodStart) {
        return previous.getUsagePeriodAnchorDay() != null
                && periodStart.equals(MonthlySubscriptionPeriodCalculator.nextPeriodStart(
                        previous.getUsagePeriodStart(), previous.getUsagePeriodAnchorDay()));
    }
}
