package com.coresolution.consultation.util;

/**
 * 로그 출력용 토큰(리셋·액세스·리프레시·세션 ID 등) 마스킹 유틸.
 *
 * <p>{@link EmailLogMasking}·{@link PhoneLogMasking}와 동일 계열로, 단순 문자열 변환만 수행하며
 * 외부 의존성·설정 기반 규칙은 갖지 않는다. 토큰 원문·접두/접미·길이가 로그에 남지 않도록 한다.</p>
 *
 * <p>마스킹 규칙:</p>
 * <ul>
 *     <li>{@code null} → {@code null}</li>
 *     <li>빈 문자열 → 빈 문자열</li>
 *     <li>그 외 → 입력 길이와 무관하게 고정 문자열 {@value #MASK_FIXED}</li>
 * </ul>
 *
 * @author CoreSolution
 * @since 2026-08-05
 */
public final class TokenLogMasking {

    /** 고정 마스크(길이·접두·접미 비노출). */
    static final String MASK_FIXED = "***";

    private TokenLogMasking() {
    }

    /**
     * 로그용 토큰 마스킹.
     *
     * @param token 원본 토큰(평문)
     * @return 고정 마스크({@code null}/빈 문자열은 그대로)
     */
    public static String maskForLog(String token) {
        if (token == null || token.isEmpty()) {
            return token;
        }
        return MASK_FIXED;
    }
}
