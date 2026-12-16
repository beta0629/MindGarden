package com.coresolution.consultation.util;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PackageSessionAllocationRules — 균등 분배·나머지·합계")
class PackageSessionAllocationRulesTest {

    @Test
    @DisplayName("30회 2명 → 15/15, 3명 → 10/10/10")
    void evenSplit_divisible() {
        assertThat(PackageSessionAllocationRules.evenSplit(30, 2)).containsExactly(15, 15);
        assertThat(PackageSessionAllocationRules.evenSplit(30, 3)).containsExactly(10, 10, 10);
    }

    @Test
    @DisplayName("나머지는 먼저 고른 상담사부터 1회씩")
    void evenSplit_remainderToFirstPicked() {
        assertThat(PackageSessionAllocationRules.evenSplit(31, 3)).containsExactly(11, 10, 10);
        assertThat(PackageSessionAllocationRules.evenSplit(29, 3)).containsExactly(10, 10, 9);
        assertThat(PackageSessionAllocationRules.evenSplit(1, 3)).containsExactly(1, 0, 0);
    }

    @Test
    @DisplayName("상담사 0명·음수 잔여 방어")
    void evenSplit_edges() {
        assertThat(PackageSessionAllocationRules.evenSplit(10, 0)).isEmpty();
        assertThat(PackageSessionAllocationRules.evenSplit(-3, 2)).containsExactly(0, 0);
    }

    @Test
    @DisplayName("불균등 20/10, 15/10/5 합계 일치, 불일치·null 거부")
    void sumMatches() {
        assertThat(PackageSessionAllocationRules.sumMatches(List.of(20, 10), 30)).isTrue();
        assertThat(PackageSessionAllocationRules.sumMatches(List.of(15, 10, 5), 30)).isTrue();
        assertThat(PackageSessionAllocationRules.sumMatches(List.of(20, 9), 30)).isFalse();
        assertThat(PackageSessionAllocationRules.sumMatches(null, 0)).isFalse();
    }
}
