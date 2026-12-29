package com.coresolution.consultation.entity;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 월 정액 매핑 판별·잔여 회기 소멸 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@DisplayName("ConsultantClientMapping 월 정액")
class ConsultantClientMappingMonthlySubscriptionTest {

    @Test
    @DisplayName("이용 방식이 없는 기존 매핑은 월 정액이 아니다")
    void legacyMappingIsNotMonthly() {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        assertThat(mapping.isMonthlySubscription()).isFalse();
        assertThat(mapping.getExpiredSessions()).isNull();

        mapping.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        assertThat(mapping.isMonthlySubscription()).isFalse();
    }

    @Test
    @DisplayName("남은 회기만 소멸로 옮기고 사용 회기·상태·결제 상태는 그대로 둔다")
    void expireMovesRemainingToExpired() {
        ConsultantClientMapping mapping = monthlyMapping(5, 3, 2);

        assertThat(mapping.expireRemainingSessionsWithoutRefund()).isEqualTo(2);

        assertThat(mapping.getExpiredSessions()).isEqualTo(2);
        assertThat(mapping.getRemainingSessions()).isZero();
        assertThat(mapping.getUsedSessions()).isEqualTo(3);
        assertThat(mapping.getTotalSessions()).isEqualTo(5);
        assertThat(mapping.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(mapping.getPaymentStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    @DisplayName("다시 호출해도 소멸 회기가 늘지 않는다")
    void expireIsIdempotent() {
        ConsultantClientMapping mapping = monthlyMapping(5, 3, 2);
        mapping.expireRemainingSessionsWithoutRefund();

        assertThat(mapping.expireRemainingSessionsWithoutRefund()).isZero();
        assertThat(mapping.getExpiredSessions()).isEqualTo(2);
    }

    @Test
    @DisplayName("남은 회기가 없으면 소멸 0회를 기록한다")
    void expireRecordsZeroWhenNothingRemains() {
        ConsultantClientMapping mapping = monthlyMapping(4, 4, 0);

        assertThat(mapping.expireRemainingSessionsWithoutRefund()).isZero();
        assertThat(mapping.getExpiredSessions()).isZero();
    }

    @Test
    @DisplayName("소멸 후 기간 만료 사유로 종료하면 환불 종료(CANCELLED·REFUNDED)와 구분된다")
    void expireThenTerminateIsDistinctFromRefund() {
        ConsultantClientMapping mapping = monthlyMapping(5, 3, 2);

        mapping.expireRemainingSessionsWithoutRefund();
        mapping.terminate(MonthlySubscriptionConstants.TERMINATION_REASON_PERIOD_EXPIRED, "SYSTEM");

        assertThat(mapping.getStatus()).isEqualTo(MappingStatus.TERMINATED);
        assertThat(mapping.getTerminationReason())
                .isEqualTo(MonthlySubscriptionConstants.TERMINATION_REASON_PERIOD_EXPIRED);
        assertThat(mapping.getPaymentStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(mapping.getExpiredSessions()).isEqualTo(2);
    }

    @Test
    @DisplayName("소멸 처리가 끝나면 회기 복원이 아무것도 바꾸지 않고, 그 전에는 복원된다")
    void restoreSessionDoesNotReviveExpired() {
        ConsultantClientMapping mapping = monthlyMapping(5, 3, 2);
        mapping.restoreSession();
        assertThat(mapping.getRemainingSessions()).isEqualTo(3);
        mapping.expireRemainingSessionsWithoutRefund();

        mapping.restoreSession();

        assertThat(mapping.getUsedSessions()).isEqualTo(2);
        assertThat(mapping.getRemainingSessions()).isZero();
        assertThat(mapping.getExpiredSessions()).isEqualTo(3);
    }

    @Test
    @DisplayName("회기권은 소멸 처리할 수 없고 회기 수도 바뀌지 않는다")
    void sessionPassCannotExpire() {
        ConsultantClientMapping mapping = monthlyMapping(10, 3, 7);
        mapping.setUsageType(null);

        assertThatThrownBy(mapping::expireRemainingSessionsWithoutRefund)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_EXPIRE_NOT_MONTHLY);
        assertThat(mapping.getRemainingSessions()).isEqualTo(7);
        assertThat(mapping.getExpiredSessions()).isNull();
    }

    @Test
    @DisplayName("월 정액에는 회기를 더할 수 없고 회기권은 기존처럼 더해진다")
    void addSessionsIsBlockedOnlyForMonthly() {
        ConsultantClientMapping mapping = monthlyMapping(5, 3, 2);

        assertThatThrownBy(() -> mapping.addSessions(1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        assertThat(mapping.getTotalSessions()).isEqualTo(5);
        assertThat(mapping.getRemainingSessions()).isEqualTo(2);

        mapping.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        mapping.addSessions(1);
        assertThat(mapping.getTotalSessions()).isEqualTo(6);
        assertThat(mapping.getRemainingSessions()).isEqualTo(3);
    }

    private static ConsultantClientMapping monthlyMapping(int total, int used, int remaining) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(remaining);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        return mapping;
    }
}
