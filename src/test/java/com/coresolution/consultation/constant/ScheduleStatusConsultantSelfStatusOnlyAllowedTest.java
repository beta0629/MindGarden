package com.coresolution.consultation.constant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 상담사 self status-only 화이트리스트 SSOT.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@DisplayName("ScheduleStatus.isConsultantSelfStatusOnlyAllowed")
class ScheduleStatusConsultantSelfStatusOnlyAllowedTest {

    @ParameterizedTest
    @EnumSource(value = ScheduleStatus.class, names = {"IN_PROGRESS", "COMPLETED"})
    @DisplayName("진행·완료만 허용")
    void allowedStatuses_returnTrue(ScheduleStatus status) {
        assertThat(status.isConsultantSelfStatusOnlyAllowed()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(
            value = ScheduleStatus.class,
            names = {
                "AVAILABLE",
                "BOOKED",
                "TENTATIVE_PENDING_PAYMENT",
                "CONFIRMED",
                "VACATION",
                "CANCELLED"
            })
    @DisplayName("그 외 상태는 비허용")
    void disallowedStatuses_returnFalse(ScheduleStatus status) {
        assertThat(status.isConsultantSelfStatusOnlyAllowed()).isFalse();
    }
}
