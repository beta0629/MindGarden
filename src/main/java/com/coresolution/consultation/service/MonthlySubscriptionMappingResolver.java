package com.coresolution.consultation.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.coresolution.consultation.entity.ConsultantClientMapping;

/**
 * 상담일에 맞는 월 정액 매핑 선택.
 *
 * <p>같은 상담사·내담자에게 이번 기간과 다음 기간의 월 정액이 함께 ACTIVE 일 수 있다. 월 정액 회기는 상담일이
 * 이용 기간 안일 때만 쓰고, 회기권 선택 규칙({@link ScheduleMappingContextResolver})은 바꾸지 않는다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionMappingResolver {

    /** 기간이 겹치면 먼저 끝나는(먼저 소멸할) 쪽부터 쓴다. */
    private static final Comparator<ConsultantClientMapping> EARLIEST_EXPIRY_FIRST = Comparator
            .comparing(ConsultantClientMapping::getUsagePeriodEnd)
            .thenComparing(ConsultantClientMapping::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private MonthlySubscriptionMappingResolver() {
    }

    /**
     * 상담일에 이 매핑의 회기를 쓸 수 있는지. 회기권은 날짜 제한이 없어 항상 true.
     *
     * @param mapping          매핑
     * @param consultationDate 상담일
     * @return 쓸 수 있으면 true. 월 정액인데 상담일이나 이용 기간이 없으면 false
     */
    public static boolean isUsableOn(ConsultantClientMapping mapping, LocalDate consultationDate) {
        if (!mapping.isMonthlySubscription()) {
            return true;
        }
        LocalDate start = mapping.getUsagePeriodStart();
        LocalDate end = mapping.getUsagePeriodEnd();
        return consultationDate != null && start != null && end != null
                && !consultationDate.isBefore(start) && !consultationDate.isAfter(end);
    }

    /**
     * 후보 중 월 정액이 하나라도 있는지.
     *
     * @param candidates 후보 (null 허용)
     * @return 있으면 true
     */
    public static boolean hasMonthlySubscription(List<ConsultantClientMapping> candidates) {
        return candidates != null && candidates.stream().anyMatch(ConsultantClientMapping::isMonthlySubscription);
    }

    /**
     * 상담일에 쓸 수 없는 월 정액을 뺀 후보.
     *
     * @param candidates       후보 (null 허용)
     * @param consultationDate 상담일
     * @return 상담일에 쓸 수 있는 후보 (순서 유지)
     */
    public static List<ConsultantClientMapping> usableOn(
            List<ConsultantClientMapping> candidates, LocalDate consultationDate) {
        if (candidates == null) {
            return List.of();
        }
        return candidates.stream().filter(m -> isUsableOn(m, consultationDate)).toList();
    }

    /**
     * 이용 기간에 상담일이 드는 월 정액. 회기가 남았는지는 보지 않는다.
     *
     * @param candidates       후보 (null 허용)
     * @param consultationDate 상담일
     * @return 해당 월 정액, 없으면 empty
     */
    public static Optional<ConsultantClientMapping> coveringDate(
            List<ConsultantClientMapping> candidates, LocalDate consultationDate) {
        return usableOn(candidates, consultationDate).stream()
                .filter(ConsultantClientMapping::isMonthlySubscription)
                .min(EARLIEST_EXPIRY_FIRST);
    }

    /**
     * 이용 기간에 상담일이 들고 회기가 남은 월 정액.
     *
     * @param candidates       회기를 쓸 수 있는 상태의 후보 (null 허용)
     * @param consultationDate 상담일
     * @return 해당 월 정액, 없으면 empty
     */
    public static Optional<ConsultantClientMapping> resolveForDate(
            List<ConsultantClientMapping> candidates, LocalDate consultationDate) {
        return usableOn(candidates, consultationDate).stream()
                .filter(ConsultantClientMapping::isMonthlySubscription)
                .filter(m -> m.getRemainingSessions() > 0)
                .min(EARLIEST_EXPIRY_FIRST);
    }

    /**
     * 상담일에 회기를 차감할 매핑.
     *
     * <p>회기권 잔여가 있으면 회기권을 먼저 쓰고, 없으면 상담일에 맞는 월 정액을 쓴다.
     * 둘 다 없으면 기존 회기권 선택 규칙을 따른다.</p>
     *
     * @param candidates       ACTIVE/SESSIONS_EXHAUSTED 후보 (null 허용)
     * @param consultationDate 상담일
     * @return 선택된 매핑, 없으면 empty
     */
    public static Optional<ConsultantClientMapping> selectForSessionUse(
            List<ConsultantClientMapping> candidates, LocalDate consultationDate) {
        List<ConsultantClientMapping> usable = usableOn(candidates, consultationDate);
        Optional<ConsultantClientMapping> sessionPass = ScheduleMappingContextResolver
                .selectLatestActiveWithRemainingSessions(usable.stream()
                        .filter(m -> !m.isMonthlySubscription())
                        .toList());
        if (sessionPass.isPresent()
                && sessionPass.get().getRemainingSessions() != null
                && sessionPass.get().getRemainingSessions() > 0) {
            return sessionPass;
        }
        return resolveForDate(usable, consultationDate)
                .or(() -> ScheduleMappingContextResolver.selectLatestActiveWithRemainingSessions(usable));
    }
}
