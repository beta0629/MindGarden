package com.coresolution.consultation.dto;

import java.time.LocalDate;

import com.coresolution.consultation.util.MonthlySubscriptionPlan;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 월 정액 배정 미리보기. 배정 생성과 같은 서버 산식의 결과다.
 *
 * @param usagePeriodStart    이용 시작일
 * @param usagePeriodEnd      이용 종료일(포함)
 * @param consultationWeekday 상담 요일. ISO 1=월 .. 7=일
 * @param totalSessions       회기 수
 * @param deferredStart       회기권을 다 쓴 뒤 시작하면 true. 아니면 응답에 싣지 않는다
 * @param remainingSessionPassSessions 먼저 써야 하는 회기권 잔여. 대기가 아니면 응답에 싣지 않는다
 * @author CoreSolution
 * @since 2026-12-29
 */
public record MonthlySubscriptionPreviewResponse(
        LocalDate usagePeriodStart, LocalDate usagePeriodEnd, int consultationWeekday, int totalSessions,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean deferredStart,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer remainingSessionPassSessions) {

    public MonthlySubscriptionPreviewResponse(
            LocalDate usagePeriodStart, LocalDate usagePeriodEnd, int consultationWeekday, int totalSessions) {
        this(usagePeriodStart, usagePeriodEnd, consultationWeekday, totalSessions, null, null);
    }

    /**
     * 회기권을 다 쓴 뒤 시작하는 배정의 미리보기. 기간과 회기 수는 아직 정해지지 않았다.
     *
     * @param consultationWeekday 고른 상담 요일. 고르지 않았으면 null
     * @param remainingSessions   먼저 써야 하는 회기권 잔여
     * @return 응답
     */
    public static MonthlySubscriptionPreviewResponse deferred(Integer consultationWeekday, int remainingSessions) {
        return new MonthlySubscriptionPreviewResponse(
                null, null, consultationWeekday != null ? consultationWeekday : 0, 0, true, remainingSessions);
    }

    /**
     * @param plan 서버 계산 결과
     * @return 응답
     */
    public static MonthlySubscriptionPreviewResponse from(MonthlySubscriptionPlan plan) {
        return new MonthlySubscriptionPreviewResponse(
                plan.periodStart(), plan.periodEnd(), plan.weekday().getValue(), plan.totalSessions());
    }
}
