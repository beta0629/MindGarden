package com.coresolution.consultation.dto;

import java.time.LocalDate;

import com.coresolution.consultation.util.MonthlySubscriptionPlan;

/**
 * 월 정액 배정 미리보기. 배정 생성과 같은 서버 산식의 결과다.
 *
 * @param usagePeriodStart              이용 시작일. 회기권 소진 대리면 null
 * @param usagePeriodEnd                이용 종료일(포함). 대리면 null
 * @param consultationWeekday           상담 요일. ISO 1=월 .. 7=일. 대리면 고른 요일 또는 0
 * @param totalSessions                 회기 수. 대리면 0
 * @param deferredStart                 회기권 소진 후 시작이면 true
 * @param remainingSessionPassSessions  대기 원인이 된 회기권 잔여. 대리면 0 이상, 아니면 null
 * @author CoreSolution
 * @since 2026-12-29
 */
public record MonthlySubscriptionPreviewResponse(
        LocalDate usagePeriodStart,
        LocalDate usagePeriodEnd,
        int consultationWeekday,
        int totalSessions,
        boolean deferredStart,
        Integer remainingSessionPassSessions) {

    /**
     * @param plan 서버 계산 결과
     * @return 즉시 시작 미리보기
     */
    public static MonthlySubscriptionPreviewResponse from(MonthlySubscriptionPlan plan) {
        return new MonthlySubscriptionPreviewResponse(
                plan.periodStart(),
                plan.periodEnd(),
                plan.weekday().getValue(),
                plan.totalSessions(),
                false,
                null);
    }

    /**
     * 회기권 잔여가 남아 시작일을 미루는 미리보기.
     *
     * @param consultationWeekday          고른 상담 요일 (없으면 0)
     * @param remainingSessionPassSessions 남은 회기권 회기 수
     * @return 대기 미리보기
     */
    public static MonthlySubscriptionPreviewResponse deferred(
            Integer consultationWeekday, int remainingSessionPassSessions) {
        return new MonthlySubscriptionPreviewResponse(
                null,
                null,
                consultationWeekday != null ? consultationWeekday : 0,
                0,
                true,
                remainingSessionPassSessions);
    }
}
