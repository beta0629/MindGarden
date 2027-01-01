package com.coresolution.consultation.constant;

/**
 * 매핑 상태 상수 (공통코드 기반)
 */
public class MappingStatusConstants {
    
    // 매핑 상태 공통코드 그룹
    public static final String MAPPING_STATUS_GROUP = "MAPPING_STATUS";
    
    // 매핑 상태 코드값들
    public static final String PENDING_PAYMENT = "PENDING_PAYMENT";

    /**
     * 옵션 B 결제 의도 — 당일 방문 카드 결제 후 활성화.
     * {@code consultant_client_mappings.payment_timing} 값. 대소문자 무시 비교.
     */
    public static final String PAYMENT_TIMING_SAME_DAY_CARD = "SAME_DAY_CARD";

    public static final String PAYMENT_CONFIRMED = "PAYMENT_CONFIRMED";
    public static final String ACTIVE = "ACTIVE";
    public static final String INACTIVE = "INACTIVE";
    public static final String SUSPENDED = "SUSPENDED";
    public static final String TERMINATED = "TERMINATED";
    public static final String SESSIONS_EXHAUSTED = "SESSIONS_EXHAUSTED";
    /**
     * 매핑 취소(관리자 강제 종료·결제대기 취소) 및 스케줄 취소 공통 코드값.
     * {@code MAPPING_STATUS} / {@code SCHEDULE_STATUS} 모두 code_value={@code CANCELLED}.
     * 스펠링 CANCELED 금지 — 값 변경 금지.
     */
    public static final String CANCELLED = "CANCELLED";

    // 결제 상태 공통코드 그룹
    public static final String PAYMENT_STATUS_GROUP = "PAYMENT_STATUS";
    
    // 결제 상태 코드값들
    public static final String PENDING = "PENDING";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String REFUNDED = "REFUNDED";
    public static final String PARTIAL_REFUND = "PARTIAL_REFUND";

    /**
     * 회기권 잔여 전량 부분 환불로 종료된 매핑의 {@code termination_reason}.
     * 월 정액 {@code MONTHLY_REFUNDED} 와 구분하는 내부 값이며 화면 notes 파싱에 쓰지 않는다.
     */
    public static final String TERMINATION_REASON_PARTIAL_REFUND_EXHAUSTED = "PARTIAL_REFUND_EXHAUSTED";
    
    // 스케줄 상태 공통코드 그룹
    public static final String SCHEDULE_STATUS_GROUP = "SCHEDULE_STATUS";
    
    // 스케줄 상태 코드값들 (CANCELLED 는 매핑 취소와 동일 상수 재사용)
    public static final String BOOKED = "BOOKED";
    public static final String CONFIRMED_SCHEDULE = "CONFIRMED";
    public static final String COMPLETED = "COMPLETED";
    
    // 환불 사유 공통코드 그룹
    public static final String REFUND_REASON_GROUP = "REFUND_REASON";
    
    // 환불 사유 코드값들
    public static final String CUSTOMER_REQUEST = "CUSTOMER_REQUEST";
    public static final String SERVICE_UNSATISFIED = "SERVICE_UNSATISFIED";
    public static final String CONSULTANT_CHANGE = "CONSULTANT_CHANGE";
    public static final String SCHEDULE_CONFLICT = "SCHEDULE_CONFLICT";
    public static final String HEALTH_ISSUE = "HEALTH_ISSUE";
    public static final String RELOCATION = "RELOCATION";
    public static final String FINANCIAL_DIFFICULTY = "FINANCIAL_DIFFICULTY";
    public static final String ADMIN_DECISION = "ADMIN_DECISION";
    public static final String OTHER = "OTHER";
}
