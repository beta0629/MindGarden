package com.coresolution.consultation.sct.constant;

import java.util.Locale;

/**
 * SCT 양식 유형.
 *
 * <p>DB/API 문자열은 {@link #code()} 값을 쓴다. ISCT v4는 하이픈 코드({@code ISCT-50} 등)이며
 * enum 식별자는 언더스코어다. 구버전 {@code ADULT}/{@code ADOLESCENT}/{@code CHILD}는
 * 조회·하위호환용으로 유지하며 신규 온라인 발송은 지원하지 않는다.</p>
 *
 * @author MindGarden
 * @since 2026-11-23
 */
public enum SctFormType {
    ADULT("ADULT"),
    ADOLESCENT("ADOLESCENT"),
    CHILD("CHILD"),
    ISCT_50("ISCT-50"),
    ISCT_S50("ISCT-S50"),
    ISCT_M50("ISCT-M50"),
    /** 유아·초등저학년 — 온라인 미지원(시드 시에도 발송 차단). */
    ISCT_Y50("ISCT-Y50");

    private final String code;

    SctFormType(String code) {
        this.code = code;
    }

    /**
     * DB·API에 저장·전송하는 양식 코드.
     *
     * @return 코드 문자열
     */
    public String code() {
        return code;
    }

    /**
     * 코드 또는 enum 이름으로 해석.
     *
     * @param code 양식 코드({@code ISCT-50}, {@code ADULT} 등)
     * @return enum
     * @throws IllegalArgumentException 알 수 없는 코드
     */
    public static SctFormType fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("formType required");
        }
        String trimmed = code.trim();
        for (SctFormType type : values()) {
            if (type.code.equals(trimmed) || type.name().equals(trimmed)) {
                return type;
            }
        }
        String upper = trimmed.toUpperCase(Locale.ENGLISH);
        for (SctFormType type : values()) {
            if (type.code.equalsIgnoreCase(trimmed)
                    || type.name().equals(upper)
                    || type.code.toUpperCase(Locale.ENGLISH).equals(upper)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown SCT formType: " + code);
    }

    /**
     * 온라인 실시 가능 여부(ISCT v4 3종만).
     *
     * @return true면 온라인 발송·공개 실시 가능
     */
    public boolean isOnlineSupported() {
        return this == ISCT_50 || this == ISCT_S50 || this == ISCT_M50;
    }

    /**
     * 활성 템플릿이 v4인지.
     *
     * @return true면 FORM_VERSION_V4
     */
    public boolean isV4() {
        return this == ISCT_50 || this == ISCT_S50 || this == ISCT_M50 || this == ISCT_Y50;
    }

    /**
     * 성인 대역(동의·서명) 여부.
     *
     * @return true면 성인 signer band
     */
    public boolean isAdultBand() {
        return this == ADULT || this == ISCT_S50 || this == ISCT_M50;
    }

    /**
     * 청소년·아동청소년 대역 여부(보호자 가능).
     *
     * @return true면 청소년 계열
     */
    public boolean isTeenBand() {
        return this == ADOLESCENT || this == ISCT_50;
    }

    /**
     * 아동(종이/보호자 필수) 계열.
     *
     * @return true면 아동
     */
    public boolean isChildBand() {
        return this == CHILD || this == ISCT_Y50;
    }
}
