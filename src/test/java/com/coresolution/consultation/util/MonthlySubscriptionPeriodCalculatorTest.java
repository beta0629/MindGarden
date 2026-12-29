package com.coresolution.consultation.util;

import java.time.DayOfWeek;
import java.time.LocalDate;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 월 정액 이용 기간·회기 수 산식 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@DisplayName("MonthlySubscriptionPeriodCalculator")
class MonthlySubscriptionPeriodCalculatorTest {

    @ParameterizedTest(name = "{0} 시작(기준일 {1}) → {2} 종료, 다음 {3}")
    @CsvSource({
            "2027-01-15, 15, 2027-02-14, 2027-02-15",
            "2026-12-15, 15, 2027-01-14, 2027-01-15",
            "2027-03-01,  1, 2027-03-31, 2027-04-01",
            // 평년 말일 체인
            "2027-01-31, 31, 2027-02-27, 2027-02-28",
            "2027-02-28, 31, 2027-03-30, 2027-03-31",
            "2027-03-31, 31, 2027-04-29, 2027-04-30",
            "2027-04-30, 31, 2027-05-30, 2027-05-31",
            // 윤년 말일 체인
            "2028-01-31, 31, 2028-02-28, 2028-02-29",
            "2028-02-29, 31, 2028-03-30, 2028-03-31",
            // 30일 기준은 2월 이후 30일로 돌아온다
            "2027-01-30, 30, 2027-02-27, 2027-02-28",
            "2027-02-28, 30, 2027-03-29, 2027-03-30",
            // 같은 2/28 시작이라도 기준일이 28일이면 28일을 유지한다
            "2027-02-28, 28, 2027-03-27, 2027-03-28"
    })
    void periodEndAndNextStart(LocalDate start, int anchorDay, LocalDate expectedEnd, LocalDate expectedNextStart) {
        assertThat(MonthlySubscriptionPeriodCalculator.periodEnd(start, anchorDay)).isEqualTo(expectedEnd);
        assertThat(MonthlySubscriptionPeriodCalculator.nextPeriodStart(start, anchorDay))
                .isEqualTo(expectedNextStart);
    }

    @ParameterizedTest(name = "{0} ~ {1} {2} → {3}회")
    @CsvSource({
            "2027-01-15, 2027-02-14, FRIDAY,   5",
            "2027-01-15, 2027-02-14, SUNDAY,   5",
            "2027-01-15, 2027-02-14, MONDAY,   4",
            "2027-01-15, 2027-02-14, THURSDAY, 4",
            "2027-01-31, 2027-02-27, SUNDAY,   4",
            "2027-01-31, 2027-02-27, SATURDAY, 4",
            "2027-01-15, 2027-01-15, FRIDAY,   1",
            "2027-01-15, 2027-01-15, SATURDAY, 0"
    })
    void countSessions(LocalDate start, LocalDate end, DayOfWeek weekday, int expected) {
        assertThat(MonthlySubscriptionPeriodCalculator.countSessions(start, end, weekday)).isEqualTo(expected);
    }

    @Test
    @DisplayName("모든 시작일·요일에서 기간이 이어지고 회기 수는 날짜를 직접 센 값(4 또는 5)과 같다")
    void everyStartDate_periodsAreContiguousAndSessionsAreFourOrFive() {
        LocalDate lastFirstStart = LocalDate.of(2028, 12, 31);
        for (LocalDate first = LocalDate.of(2027, 1, 1); !first.isAfter(lastFirstStart); first = first.plusDays(1)) {
            int anchorDay = first.getDayOfMonth();
            LocalDate start = first;
            for (int period = 0; period < 12; period++) {
                LocalDate end = MonthlySubscriptionPeriodCalculator.periodEnd(start, anchorDay);
                for (DayOfWeek weekday : DayOfWeek.values()) {
                    long expected = start.datesUntil(end.plusDays(1))
                            .filter(date -> date.getDayOfWeek() == weekday)
                            .count();
                    assertThat(MonthlySubscriptionPeriodCalculator.countSessions(start, end, weekday))
                            .as("%s ~ %s %s", start, end, weekday)
                            .isEqualTo((int) expected)
                            .isBetween(4, 5);
                }
                LocalDate next = MonthlySubscriptionPeriodCalculator.nextPeriodStart(start, anchorDay);
                assertThat(next).isEqualTo(end.plusDays(1));
                assertThat(next.getDayOfMonth()).isEqualTo(Math.min(anchorDay, next.lengthOfMonth()));
                start = next;
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 32})
    void rejectsAnchorDayOutOfRange(int anchorDay) {
        assertThatThrownBy(() -> MonthlySubscriptionPeriodCalculator.periodEnd(LocalDate.of(2027, 1, 15), anchorDay))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_ANCHOR_DAY_INVALID);
    }

    @Test
    @DisplayName("시작일과 기준일이 맞지 않으면 한 달을 넘는 기간을 만들지 않고 거부한다")
    void rejectsStartNotOnAnchorDay() {
        assertThatThrownBy(() -> MonthlySubscriptionPeriodCalculator.periodEnd(LocalDate.of(2027, 1, 15), 31))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_START_ANCHOR_MISMATCH);
    }

    @Test
    void rejectsMissingOrReversedInput() {
        LocalDate day = LocalDate.of(2027, 1, 15);
        assertThatThrownBy(() -> MonthlySubscriptionPeriodCalculator.nextPeriodStart(null, 15))
                .hasMessage(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        assertThatThrownBy(() -> MonthlySubscriptionPeriodCalculator.countSessions(null, day, DayOfWeek.MONDAY))
                .hasMessage(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        assertThatThrownBy(() -> MonthlySubscriptionPeriodCalculator.countSessions(day, null, DayOfWeek.MONDAY))
                .hasMessage(MonthlySubscriptionMessages.MSG_PERIOD_END_REQUIRED);
        assertThatThrownBy(() -> MonthlySubscriptionPeriodCalculator.countSessions(day, day, null))
                .hasMessage(MonthlySubscriptionMessages.MSG_WEEKDAY_REQUIRED);
        assertThatThrownBy(() -> MonthlySubscriptionPeriodCalculator.countSessions(
                day, day.minusDays(1), DayOfWeek.MONDAY))
                .hasMessage(MonthlySubscriptionMessages.MSG_PERIOD_RANGE_INVALID);
    }

    @Test
    @DisplayName("한 주는 월요일부터 일요일까지이고 해가 바뀌어도 이어진다")
    void weekRunsMondayToSunday() {
        LocalDate monday = LocalDate.of(2026, 12, 28);
        LocalDate sunday = LocalDate.of(2027, 1, 3);
        for (LocalDate date = monday; !date.isAfter(sunday); date = date.plusDays(1)) {
            assertThat(MonthlySubscriptionPeriodCalculator.weekStart(date)).isEqualTo(monday);
            assertThat(MonthlySubscriptionPeriodCalculator.weekEnd(date)).isEqualTo(sunday);
        }
        assertThat(MonthlySubscriptionPeriodCalculator.weekStart(sunday.plusDays(1))).isEqualTo(sunday.plusDays(1));
    }
}
