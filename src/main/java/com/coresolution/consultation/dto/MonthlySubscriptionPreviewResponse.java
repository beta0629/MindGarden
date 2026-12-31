package com.coresolution.consultation.dto;

import java.time.LocalDate;

import com.coresolution.consultation.util.MonthlySubscriptionPlan;

/**
 * 월 정액 배정 미리보기. 배정 생성과 같은 서버 산식의 결과다.
 *
 * @param usagePeriodStart    이용 시작일
 * @param usagePeriodEnd      이용 종료일(포함)
 * @param consultationWeekday 상담 요일. ISO 1=월 .. 7=일
 * @param totalSessions       회기 수
 * @author CoreSolution
 * @since 2026-12-29
 */
public record MonthlySubscriptionPreviewResponse(
        LocalDate usagePeriodStart, LocalDate usagePeriodEnd, int consultationWeekday, int totalSessions) {

    /**
     * @param plan 서버 계산 결과
     * @return 응답
     */
    public static MonthlySubscriptionPreviewResponse from(MonthlySubscriptionPlan plan) {
        return new MonthlySubscriptionPreviewResponse(
                plan.periodStart(), plan.periodEnd(), plan.weekday().getValue(), plan.totalSessions());
    }
}
