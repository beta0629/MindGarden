package com.coresolution.consultation.constant;

/**
 * 월 정액 패키지 상수.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionConstants {

    /**
     * 이용 기간 만료로 종료된 매핑의 {@code termination_reason}. 이관·병합·환불 종료와 구분하는 내부 값이므로
     * 화면에는 그대로 표시하지 않는다.
     */
    public static final String TERMINATION_REASON_PERIOD_EXPIRED = "MONTHLY_PERIOD_EXPIRED";

    /**
     * 월 정액 잔여 전량 부분 환불로 종료된 매핑의 {@code termination_reason}. 화면 노출·notes 파싱에 쓰지 않는다.
     */
    public static final String TERMINATION_REASON_REFUNDED = "MONTHLY_REFUNDED";

    /** 이용 기간 만료 배치가 종료한 매핑의 {@code terminated_by}. */
    public static final String TERMINATED_BY_EXPIRY_BATCH = "SYSTEM_MONTHLY_EXPIRY";

    public static final int MIN_ANCHOR_DAY = 1;
    public static final int MAX_ANCHOR_DAY = 31;

    /** ISO 요일 (월요일). */
    public static final int MIN_CONSULTATION_WEEKDAY = 1;
    /** ISO 요일 (일요일). */
    public static final int MAX_CONSULTATION_WEEKDAY = 7;

    private MonthlySubscriptionConstants() {
    }
}
