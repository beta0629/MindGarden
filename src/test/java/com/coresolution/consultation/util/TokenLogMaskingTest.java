package com.coresolution.consultation.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TokenLogMasking} 회귀 테스트.
 *
 * <p>비밀번호 재설정·JWT 등 토큰 원문이 로그 마스킹 결과에 포함되지 않는지 검증한다.</p>
 *
 * @author CoreSolution
 * @since 2026-08-05
 */
@DisplayName("TokenLogMasking — 로그용 토큰 마스킹 회귀")
class TokenLogMaskingTest {

    private static final String SAMPLE_JWT =
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJ1c2VyQGV4YW1wbGUuY29tIn0.signaturePart";

    @Test
    @DisplayName("null 입력: null 그대로 반환")
    void mask_null_returns_null() {
        assertThat(TokenLogMasking.maskForLog(null)).isNull();
    }

    @Test
    @DisplayName("빈 문자열: 빈 문자열 그대로 반환")
    void mask_empty_returns_empty() {
        assertThat(TokenLogMasking.maskForLog("")).isEqualTo("");
    }

    @Test
    @DisplayName("짧은 토큰: 고정 마스크만 반환하고 원문 미포함")
    void mask_short_token_does_not_contain_original() {
        String shortToken = "abcdefghijk";
        String masked = TokenLogMasking.maskForLog(shortToken);
        assertThat(masked).isEqualTo(TokenLogMasking.MASK_FIXED);
        assertThat(masked).doesNotContain(shortToken);
    }

    @Test
    @DisplayName("길이와 무관하게 동일한 고정 마스크(길이 비노출)")
    void mask_is_fixed_regardless_of_length() {
        assertThat(TokenLogMasking.maskForLog("a")).isEqualTo(TokenLogMasking.MASK_FIXED);
        assertThat(TokenLogMasking.maskForLog("abcdefghijkl")).isEqualTo(TokenLogMasking.MASK_FIXED);
        assertThat(TokenLogMasking.maskForLog(SAMPLE_JWT)).isEqualTo(TokenLogMasking.MASK_FIXED);
    }

    @Test
    @DisplayName("긴 JWT 형태: 접두·접미 비노출")
    void mask_long_jwt_does_not_expose_prefix_or_suffix() {
        String masked = TokenLogMasking.maskForLog(SAMPLE_JWT);
        assertThat(masked).doesNotContain(SAMPLE_JWT.substring(0, 4));
        assertThat(masked).doesNotContain(SAMPLE_JWT.substring(SAMPLE_JWT.length() - 4));
        assertThat(masked.length()).isLessThan(SAMPLE_JWT.length());
    }

    @Test
    @DisplayName("리셋 링크에 붙은 토큰 쿼리값도 원문 미포함")
    void mask_reset_query_token_does_not_leak() {
        String resetToken = "reset-secret-token-value-xyz-0123456789";
        String masked = TokenLogMasking.maskForLog(resetToken);
        assertThat(masked).doesNotContain(resetToken);
        assertThat(masked).doesNotContain("secret-token-value");
    }
}
