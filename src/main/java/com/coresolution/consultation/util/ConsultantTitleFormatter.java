package com.coresolution.consultation.util;

/**
 * 상담사 표시명·직함 조합 포맷터.
 *
 * <p>SMS 본문의 {@code 이름 상담사} 하드코딩 접미사를 제거하고,
 * {@code 이름/직함} 또는 이름만 표시한다.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
public final class ConsultantTitleFormatter {

    private ConsultantTitleFormatter() {
    }

    /**
     * 이름과 직함을 슬래시 표기로 합친다.
     *
     * <ul>
     *   <li>이름·직함 모두 비어 있지 않으면 {@code name/title}</li>
     *   <li>직함이 비어 있으면 이름만 (trailing {@code /} 없음)</li>
     *   <li>이름만 비어 있으면 빈 문자열 (단독 {@code /title} 방지)</li>
     * </ul>
     *
     * @param name  상담사 표시명 (null/blank 허용)
     * @param title 직함 라벨 (null/blank 허용)
     * @return 슬래시 표시 문자열
     */
    public static String formatSlashDisplay(String name, String title) {
        String safeName = name != null ? name.trim() : "";
        String safeTitle = title != null ? title.trim() : "";
        if (safeName.isEmpty()) {
            return "";
        }
        if (safeTitle.isEmpty()) {
            return safeName;
        }
        return safeName + "/" + safeTitle;
    }
}
