package com.coresolution.consultation.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link MonthlySubscriptionPlan} — 첫 기간과 이어지는 기간의 기준일·요일.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@DisplayName("MonthlySubscriptionPlan")
class MonthlySubscriptionPlanTest {

    @Test
    @DisplayName("첫 기간은 시작일의 일이 기준일이고 요일을 고르지 않으면 시작일의 요일이다")
    void firstPeriodUsesStartDay() {
        assertThat(MonthlySubscriptionPlan.of(LocalDate.of(2027, 2, 28), null)).isEqualTo(new MonthlySubscriptionPlan(
                LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 27), 28, DayOfWeek.SUNDAY, 4));
    }

    @Test
    @DisplayName("이어지는 기간은 받은 기준일을 써서 1/31 → 2/28 → 3/31 → 4/30 으로 돌아온다")
    void continuingPeriodKeepsAnchorDay() {
        MonthlySubscriptionPlan january = MonthlySubscriptionPlan.of(LocalDate.of(2027, 1, 31), 1);
        MonthlySubscriptionPlan february = MonthlySubscriptionPlan.ofContinuing(
                january.periodEnd().plusDays(1), january.anchorDay(), 1);
        MonthlySubscriptionPlan march = MonthlySubscriptionPlan.ofContinuing(
                february.periodEnd().plusDays(1), february.anchorDay(), 1);

        assertThat(february.periodStart()).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(february.periodEnd()).isEqualTo(LocalDate.of(2027, 3, 30));
        assertThat(february.totalSessions()).isEqualTo(5);
        assertThat(march.periodStart()).isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(march.periodEnd()).isEqualTo(LocalDate.of(2027, 4, 29));
        assertThat(march.anchorDay()).isEqualTo(31);
    }

    @Test
    @DisplayName("기준일과 맞지 않는 시작일은 거절한다")
    void mismatchedAnchorIsRejected() {
        assertThatThrownBy(() -> MonthlySubscriptionPlan.ofContinuing(LocalDate.of(2027, 3, 28), 31, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_START_ANCHOR_MISMATCH);
        assertThatThrownBy(() -> MonthlySubscriptionPlan.ofContinuing(null, 31, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
    }
}
