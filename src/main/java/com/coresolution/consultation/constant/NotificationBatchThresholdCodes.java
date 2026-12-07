package com.coresolution.consultation.constant;

/**
 * 회기 라이프사이클 알림 임계값 공통코드 키.
 *
 * <p>그룹 {@value #CODE_GROUP} 의 {@code code_value} 와 값 파싱 키만 정의한다.
 * 실제 임계값(숫자)은 공통코드({@code code_label} 또는 {@code extra_data.value})에서 조회하며
 * 코드에 기본값을 두지 않는다. 행이 없으면 발송을 skip 한다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
public final class NotificationBatchThresholdCodes {

    /** 공통코드 그룹. */
    public static final String CODE_GROUP = "NOTIFICATION_BATCH_THRESHOLD";

    /** SESSION_ENDING_SOON 발송 시 실측 잔여 회기 임계. */
    public static final String ENDING_SOON_REMAINING = "ENDING_SOON_REMAINING";

    /** SESSION_ENDING_SOON 발송 최소 총 회기. */
    public static final String ENDING_SOON_MIN_TOTAL = "ENDING_SOON_MIN_TOTAL";

    /** SESSION_RENEW_PROMPT 발송 시 실측 잔여 회기 임계. */
    public static final String RENEW_PROMPT_REMAINING = "RENEW_PROMPT_REMAINING";

    /** {@code extra_data} JSON 내 임계값 키. */
    public static final String EXTRA_DATA_VALUE_KEY = "value";

    /**
     * 정책 상수 — NO_SHOW(노쇼)는 COMPLETED 로 세지 않는다.
     *
     * <p>실측 잔여 회기({@code totalSessions - COMPLETED 일정 수})는 {@code ScheduleStatus.COMPLETED} 만
     * 센다. BE {@code ScheduleStatus} 에는 {@code NO_SHOW} 가 없고(노쇼는 {@code CANCELLED} 로 처리,
     * {@code AdminServiceImpl} 취소 정의 주석 참조) 취소·노쇼 일정은 COMPLETED 가 아니므로
     * SESSION_ENDING_SOON / SESSION_RENEW_PROMPT 발송 조건에 영향을 주지 않는다.
     * 정책이 바뀌어 노쇼를 완료로 인정하려면 상태 신설과 함께 이 상수·집계 쿼리를 함께 바꿔야 한다.
     */
    public static final boolean NO_SHOW_COUNTS_AS_COMPLETED = false;

    private NotificationBatchThresholdCodes() {
    }
}
