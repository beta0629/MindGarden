package com.coresolution.consultation.constant;

import java.time.ZoneId;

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

    // ---- 회기권 소진 후 시작하는 월 정액(대기) 기본 정책 ----

    /** 대기 월 정액의 날짜 판정 시간대. */
    public static final ZoneId DEFERRED_START_ZONE = SystemTimeConstants.ZONE;

    /** 회기권이 끝난 날로부터 며칠 뒤에 시작하는지 (1 = 다음 날). */
    public static final int DEFERRED_START_OFFSET_DAYS = 1;

    /**
     * true 면 마지막 회기의 상담일을, false 면 완료 처리한 날을 소진일로 본다.
     * 자정 뒤 자동 완료나 늦은 일지 작성에도 실제로 상담한 날을 기준으로 한다.
     */
    public static final boolean DEFERRED_START_USES_CONSULTATION_DATE = true;

    private MonthlySubscriptionConstants() {
    }
}
