package com.coresolution.consultation.constant;

/**
 * 상담 패키지 이용 방식. {@code consultant_client_mappings.usage_type} 과
 * CONSULTATION_PACKAGE extraData {@link ConsultationPackageCodeConstants#EXTRA_USAGE_TYPE} 의 값.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public enum ConsultationPackageUsageType {

    /** 회기권. 값이 없는 기존 상품·매핑과 동등. */
    SESSION_PASS,

    /** 월 정액. 이용 기간이 끝나면 남은 회기가 소멸한다. */
    MONTHLY_SUBSCRIPTION;

    /**
     * extraData 값을 이용 방식으로 변환한다. 값이 없으면 {@link #SESSION_PASS}.
     *
     * @param value extraData 의 이용 방식 값 (null 허용)
     * @return 이용 방식
     * @throws IllegalArgumentException 값이 있으나 정의되지 않은 이용 방식인 경우
     */
    public static ConsultationPackageUsageType fromExtraValue(Object value) {
        String text = value == null ? "" : String.valueOf(value).trim();
        if (text.isEmpty()) {
            return SESSION_PASS;
        }
        for (ConsultationPackageUsageType type : values()) {
            if (type.name().equals(text)) {
                return type;
            }
        }
        throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_USAGE_TYPE_INVALID);
    }
}
