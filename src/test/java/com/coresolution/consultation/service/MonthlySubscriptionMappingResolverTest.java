package com.coresolution.consultation.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link MonthlySubscriptionMappingResolver} 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@DisplayName("상담일 기준 월 정액 매핑 선택")
class MonthlySubscriptionMappingResolverTest {

    private static final LocalDate MARCH_START = LocalDate.of(2027, 3, 1);
    private static final LocalDate MARCH_END = LocalDate.of(2027, 3, 31);
    private static final LocalDate APRIL_START = LocalDate.of(2027, 4, 1);
    private static final LocalDate APRIL_END = LocalDate.of(2027, 4, 30);

    private final ConsultantClientMapping march = monthly(1L, MARCH_START, MARCH_END, 3);
    private final ConsultantClientMapping april = monthly(2L, APRIL_START, APRIL_END, 4);
    private final ConsultantClientMapping pass = sessionPass(3L, 7);

    @Test
    @DisplayName("기간 첫날·마지막 날을 포함해 상담일이 든 월 정액을 고른다")
    void picksMappingCoveringDate() {
        List<ConsultantClientMapping> candidates = List.of(april, march, pass);

        assertThat(MonthlySubscriptionMappingResolver.resolveForDate(candidates, MARCH_START)).contains(march);
        assertThat(MonthlySubscriptionMappingResolver.resolveForDate(candidates, MARCH_END)).contains(march);
        assertThat(MonthlySubscriptionMappingResolver.resolveForDate(candidates, APRIL_START)).contains(april);
        assertThat(MonthlySubscriptionMappingResolver.resolveForDate(candidates, APRIL_END.plusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("기간 밖이거나 월 정액 회기가 없으면 회기권을 쓰고, 다른 기간 월 정액은 쓰지 않는다")
    void fallsBackToSessionPassOnly() {
        LocalDate may = APRIL_END.plusDays(1);
        assertThat(MonthlySubscriptionMappingResolver.selectForSessionUse(List.of(march, april, pass), may))
                .contains(pass);
        assertThat(MonthlySubscriptionMappingResolver.selectForSessionUse(List.of(march, april), may)).isEmpty();

        march.setRemainingSessions(0);
        assertThat(MonthlySubscriptionMappingResolver.selectForSessionUse(List.of(march, april, pass), MARCH_START))
                .contains(pass);
    }

    @Test
    @DisplayName("회기권 잔여가 있으면 이용 기간 안의 월 정액보다 회기권을 먼저 쓴다")
    void prefersSessionPassWhenRemaining() {
        assertThat(MonthlySubscriptionMappingResolver.selectForSessionUse(
                List.of(march, april, pass), MARCH_START))
                .contains(pass);
    }

    @Test
    @DisplayName("기간이 겹치면 먼저 끝나는 월 정액부터 쓴다")
    void prefersEarliestExpiry() {
        ConsultantClientMapping overlapping = monthly(9L, LocalDate.of(2027, 3, 15), LocalDate.of(2027, 4, 14), 4);

        assertThat(MonthlySubscriptionMappingResolver.resolveForDate(
                List.of(overlapping, march), LocalDate.of(2027, 3, 20))).contains(march);
    }

    @Test
    @DisplayName("상담일이나 이용 기간이 없는 월 정액은 쓰지 않는다")
    void incompleteDataIsNotUsable() {
        assertThat(MonthlySubscriptionMappingResolver.isUsableOn(march, null)).isFalse();
        march.setUsagePeriodEnd(null);
        assertThat(MonthlySubscriptionMappingResolver.isUsableOn(march, MARCH_START)).isFalse();
        assertThat(MonthlySubscriptionMappingResolver.isUsableOn(pass, null)).isTrue();
    }

    @Test
    @DisplayName("회귀: 회기권만 있으면 기존 선택 규칙과 결과가 같다")
    void sessionPassSelectionIsUnchanged() {
        ConsultantClientMapping newer = sessionPass(4L, 2);
        newer.setUpdatedAt(LocalDateTime.of(2027, 2, 2, 0, 0));
        List<ConsultantClientMapping> candidates = List.of(pass, newer);

        assertThat(MonthlySubscriptionMappingResolver.selectForSessionUse(candidates, MARCH_START))
                .isEqualTo(ScheduleMappingContextResolver.selectLatestActiveWithRemainingSessions(candidates))
                .contains(newer);
    }

    private static ConsultantClientMapping monthly(Long id, LocalDate start, LocalDate end, int remaining) {
        ConsultantClientMapping mapping = sessionPass(id, remaining);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(start);
        mapping.setUsagePeriodEnd(end);
        return mapping;
    }

    private static ConsultantClientMapping sessionPass(Long id, int remaining) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setRemainingSessions(remaining);
        mapping.setUpdatedAt(LocalDateTime.of(2027, 2, 1, 0, 0));
        return mapping;
    }
}
