package com.coresolution.consultation.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ConsultantTitleFormatter} 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
@DisplayName("ConsultantTitleFormatter — slash 표시")
class ConsultantTitleFormatterTest {

    @Test
    @DisplayName("직함 있으면 이름/직함")
    void formatSlashDisplay_withTitle_returnsNameSlashTitle() {
        assertThat(ConsultantTitleFormatter.formatSlashDisplay("김상담", "원장"))
            .isEqualTo("김상담/원장");
    }

    @Test
    @DisplayName("직함 없으면 이름만 — trailing slash 없음")
    void formatSlashDisplay_withoutTitle_returnsNameOnly() {
        assertThat(ConsultantTitleFormatter.formatSlashDisplay("김상담", ""))
            .isEqualTo("김상담");
        assertThat(ConsultantTitleFormatter.formatSlashDisplay("김상담", "   "))
            .isEqualTo("김상담");
        assertThat(ConsultantTitleFormatter.formatSlashDisplay("김상담", null))
            .isEqualTo("김상담");
    }

    @Test
    @DisplayName("이름 없으면 빈 문자열 — 단독 /title 금지")
    void formatSlashDisplay_withoutName_returnsEmpty() {
        assertThat(ConsultantTitleFormatter.formatSlashDisplay("", "원장")).isEmpty();
        assertThat(ConsultantTitleFormatter.formatSlashDisplay(null, "원장")).isEmpty();
        assertThat(ConsultantTitleFormatter.formatSlashDisplay("  ", "원장")).isEmpty();
    }
}
