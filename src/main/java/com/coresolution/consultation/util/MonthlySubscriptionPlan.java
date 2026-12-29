package com.coresolution.consultation.util;

import java.time.DayOfWeek;
import java.time.LocalDate;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.entity.ConsultantClientMapping;

/**
 * 월 정액 배정 한 기간의 서버 계산 결과. 회기 수는 요청값을 받지 않고 이용 기간과 상담 요일로만 정한다.
 *
 * @param periodStart   이용 시작일
 * @param periodEnd     이용 종료일(포함)
 * @param anchorDay     기준일 (이어지지 않는 첫 기간 시작일의 '일')
 * @param weekday       상담 요일
 * @param totalSessions 기간 안에 상담 요일이 나오는 횟수
 * @author CoreSolution
 * @since 2026-12-29
 */
public record MonthlySubscriptionPlan(
        LocalDate periodStart, LocalDate periodEnd, int anchorDay, DayOfWeek weekday, int totalSessions) {

    /**
     * 첫 이용 기간을 계산한다.
     *
     * @param periodStart         이용 시작일 (필수)
     * @param consultationWeekday 상담 요일 (ISO 1=월 .. 7=일). null 이면 시작일의 요일
     * @return 계산 결과
     * @throws IllegalArgumentException 시작일이 없거나 요일이 범위를 벗어난 경우
     */
    public static MonthlySubscriptionPlan of(LocalDate periodStart, Integer consultationWeekday) {
        if (periodStart == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        }
        return ofContinuing(periodStart, periodStart.getDayOfMonth(), consultationWeekday);
    }

    /**
     * 직전 기간에 이어지는 이용 기간을 계산한다. 1/31 → 2/28 → 3/31 처럼 말일로 당겨진 기간 뒤에도 원래 기준일로
     * 돌아오도록 직전 기간의 기준일을 그대로 쓴다.
     *
     * @param periodStart         이용 시작일 (필수)
     * @param anchorDay           직전 기간의 기준일 (1~31)
     * @param consultationWeekday 상담 요일 (ISO 1=월 .. 7=일). null 이면 시작일의 요일
     * @return 계산 결과
     * @throws IllegalArgumentException 시작일이 없거나, 기준일과 맞지 않거나, 요일이 범위를 벗어난 경우
     */
    public static MonthlySubscriptionPlan ofContinuing(
            LocalDate periodStart, int anchorDay, Integer consultationWeekday) {
        if (periodStart == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        }
        DayOfWeek weekday = resolveWeekday(periodStart, consultationWeekday);
        LocalDate periodEnd = MonthlySubscriptionPeriodCalculator.periodEnd(periodStart, anchorDay);
        int totalSessions = MonthlySubscriptionPeriodCalculator.countSessions(periodStart, periodEnd, weekday);
        return new MonthlySubscriptionPlan(periodStart, periodEnd, anchorDay, weekday, totalSessions);
    }

    /**
     * 이용 방식·기간·총 회기 수를 매핑에 적용한다. 사용·잔여 회기는 건드리지 않는다.
     *
     * @param mapping 새 매핑
     */
    public void applyTo(ConsultantClientMapping mapping) {
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(periodStart);
        mapping.setUsagePeriodEnd(periodEnd);
        mapping.setUsagePeriodAnchorDay(anchorDay);
        mapping.setConsultationWeekday(weekday.getValue());
        mapping.setTotalSessions(totalSessions);
    }

    private static DayOfWeek resolveWeekday(LocalDate periodStart, Integer consultationWeekday) {
        if (consultationWeekday == null) {
            return periodStart.getDayOfWeek();
        }
        if (consultationWeekday < MonthlySubscriptionConstants.MIN_CONSULTATION_WEEKDAY
                || consultationWeekday > MonthlySubscriptionConstants.MAX_CONSULTATION_WEEKDAY) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_WEEKDAY_INVALID);
        }
        return DayOfWeek.of(consultationWeekday);
    }
}
