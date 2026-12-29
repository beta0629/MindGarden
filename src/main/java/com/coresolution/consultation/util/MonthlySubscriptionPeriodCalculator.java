package com.coresolution.consultation.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;

/**
 * 월 정액 이용 기간·회기 수 산식.
 *
 * <p>기준일(anchorDay)은 최초 시작일의 '일'이며 이후 기간에도 유지한다. 기준일이 없는 달은 말일에
 * 시작하고, 그다음 달에는 다시 기준일로 돌아온다. 오늘 날짜·시간대 판단은 호출측 책임이다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionPeriodCalculator {

    private static final int DAYS_PER_WEEK = DayOfWeek.values().length;

    private MonthlySubscriptionPeriodCalculator() {
    }

    /**
     * 다음 이용 기간의 시작일.
     *
     * @param periodStart 현재 기간 시작일
     * @param anchorDay   기준일 (1~31)
     * @return 다음 달의 기준일. 그 달에 없는 날짜면 말일
     * @throws IllegalArgumentException 시작일이 없거나, 기준일이 범위를 벗어나거나, 둘이 맞지 않는 경우
     */
    public static LocalDate nextPeriodStart(LocalDate periodStart, int anchorDay) {
        if (periodStart == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        }
        if (anchorDay < MonthlySubscriptionConstants.MIN_ANCHOR_DAY
                || anchorDay > MonthlySubscriptionConstants.MAX_ANCHOR_DAY) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_ANCHOR_DAY_INVALID);
        }
        YearMonth startMonth = YearMonth.from(periodStart);
        if (!periodStart.equals(atAnchorDay(startMonth, anchorDay))) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_START_ANCHOR_MISMATCH);
        }
        return atAnchorDay(startMonth.plusMonths(1), anchorDay);
    }

    /**
     * 이용 기간 종료일(포함). 다음 기간 시작일의 전날이다.
     *
     * @param periodStart 기간 시작일
     * @param anchorDay   기준일 (1~31)
     * @return 종료일
     * @throws IllegalArgumentException {@link #nextPeriodStart} 와 같은 조건
     */
    public static LocalDate periodEnd(LocalDate periodStart, int anchorDay) {
        return nextPeriodStart(periodStart, anchorDay).minusDays(1);
    }

    /**
     * 기간(양 끝 포함)에 상담 요일이 나오는 횟수.
     *
     * @param periodStart 시작일
     * @param periodEnd   종료일
     * @param weekday     상담 요일
     * @return 회기 수
     * @throws IllegalArgumentException 값이 없거나 종료일이 시작일보다 빠른 경우
     */
    public static int countSessions(LocalDate periodStart, LocalDate periodEnd, DayOfWeek weekday) {
        if (periodStart == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        }
        if (periodEnd == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PERIOD_END_REQUIRED);
        }
        if (weekday == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_WEEKDAY_REQUIRED);
        }
        if (periodEnd.isBefore(periodStart)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PERIOD_RANGE_INVALID);
        }
        LocalDate first = periodStart.with(TemporalAdjusters.nextOrSame(weekday));
        if (first.isAfter(periodEnd)) {
            return 0;
        }
        return Math.toIntExact(ChronoUnit.DAYS.between(first, periodEnd) / DAYS_PER_WEEK) + 1;
    }

    /**
     * 상담일이 든 주의 월요일. 주는 월요일부터 일요일까지다.
     *
     * @param date 상담일
     * @return 그 주의 월요일
     */
    public static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * 상담일이 든 주의 일요일.
     *
     * @param date 상담일
     * @return 그 주의 일요일
     */
    public static LocalDate weekEnd(LocalDate date) {
        return date.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    private static LocalDate atAnchorDay(YearMonth month, int anchorDay) {
        return month.atDay(Math.min(anchorDay, month.lengthOfMonth()));
    }
}
