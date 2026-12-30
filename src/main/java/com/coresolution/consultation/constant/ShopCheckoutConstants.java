package com.coresolution.consultation.constant;

/**
 * 내담자 쇼핑 체크아웃 상수 (장바구니·PG 최소 금액 정합).
 *
 * @author MindGarden
 * @since 2026-05-14
 */
public final class ShopCheckoutConstants {

    /** 장바구니 최대 라인 수 */
    public static final int MAX_CART_LINES = 30;

    /** 단일 라인 최대 수량 */
    public static final int MAX_LINE_QUANTITY = 99;

    /** 바로 구매 체크아웃 최대 SKU 수 — 한 상품만 */
    public static final int MAX_BUY_NOW_LINES = 1;

    /** 주문 생성 경로 — 장바구니 */
    public static final String CHECKOUT_SOURCE_CART = "CART";

    /** 주문 생성 경로 — 바로 구매 (장바구니 미사용) */
    public static final String CHECKOUT_SOURCE_BUY_NOW = "BUY_NOW";

    /** 바로 구매 라인이 비었거나 SKU 가 두 개 이상 */
    public static final String MSG_BUY_NOW_SINGLE_SKU_REQUIRED = "바로 구매는 상품 하나만 할 수 있어요.";

    /** 바로 구매 수량 범위 밖 */
    public static final String MSG_BUY_NOW_INVALID_QUANTITY = "수량이 유효하지 않습니다.";

    /** 바로 구매 SKU 를 찾을 수 없음 */
    public static final String MSG_BUY_NOW_INVALID_SKU = "유효하지 않은 상품 코드입니다.";

    /**
     * PG 결제 생성 시 최소 현금 청구액({@link PaymentConstants#MIN_PAYMENT_AMOUNT})과 동일해야 함.
     * 0원 전액 포인트 결제는 PG 없이 주문만 PAID 처리.
     */
    public static final long MIN_CASH_FOR_PAYMENT_GATEWAY = PaymentConstants.MIN_PAYMENT_AMOUNT;

    /**
     * 카드(PG) 결제 최소 금액 미만 안내 (금액 숫자 명시).
     *
     * @return 사용자 메시지
     */
    public static String msgCashBelowMinPayment() {
        return String.format(
                java.util.Locale.KOREA,
                "카드 결제는 %,d원 이상이어야 합니다.",
                MIN_CASH_FOR_PAYMENT_GATEWAY);
    }

    /** 체크아웃 멱등 키 접미사 — 포인트 hold (원장 POINT_HOLD) */
    public static final String POINT_HOLD_SUFFIX = ":POINT_HOLD";

    /** 주문 공개 ID 접미사 — 포인트 확정 commit (원장 POINT_COMMIT) */
    public static final String POINT_COMMIT_SUFFIX = ":POINT_COMMIT";

    /** 주문 공개 ID 접미사 — hold 해제 (원장 POINT_HOLD_RELEASE) */
    public static final String POINT_RELEASE_SUFFIX = ":POINT_RELEASE";

    /** 주문 PAID 시 포인트 적립 earn (원장 POINT_EARN) */
    public static final String POINT_EARN_SUFFIX = ":POINT_EARN";

    /** 주문 PAID 후 이행(fulfillment) 멱등 키 접미사 */
    public static final String ORDER_FULFILL_SUFFIX = ":FULFILL";

    /**
     * CONSULTATION PAID → confirm-payment(4arg) 결제 수단 (PortOne/PG 카드).
     * canonical {@code CREDIT_CARD} — {@code CARD} 레거시·현금 오표기 금지.
     */
    public static final String CONSULTATION_FULFILLMENT_PAYMENT_METHOD =
            PaymentMethodSsotConstants.CODE_CREDIT_CARD;

    /** 활성 매핑 2건 이상인데 체크아웃 요청에 mappingId 없음 */
    public static final String MSG_CONSULTANT_MAPPING_SELECTION_REQUIRED = "담당 상담사를 선택해 주세요.";

    /** 요청 mappingId가 내담자 ACTIVE 매핑이 아님 */
    public static final String MSG_CONSULTANT_MAPPING_INVALID = "유효하지 않은 상담 연결입니다.";

    /** 상담 상품 라인에 쓸 활성 상담사 매핑이 없음 — 주문 저장·결제 요청 전 거부 */
    public static final String MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE = "담당 상담사 연결 후 구매할 수 있어요";

    /**
     * 쇼핑 회기 가산(Path A) 또는 미결제 패키지 활성화(Path B)에 허용되지 않는 매핑 상태.
     * 허용: ACTIVE / SESSIONS_EXHAUSTED / PENDING_PAYMENT / PAYMENT_CONFIRMED /
     * DEPOSIT_PENDING / DEPOSIT_CONFIRMED(회기·입금 완료 후 approve·INCOME ensure 재개).
     */
    public static final String MSG_SESSION_GRANT_MAPPING_NOT_ACTIVE =
            "회기를 가산하거나 활성화할 수 없는 매핑 상태입니다.";

    /** 월 정액 연결 후 온라인 회기권 spawn 메모 접두. 재시도 시 orderPublicId 로 기존 배정을 찾는다. */
    public static final String NOTES_SPAWN_SESSION_PASS_FROM_MONTHLY =
            "월 정액 상담사 연결 후 온라인 회기권 구매";

    public static final String NOTES_SPAWN_ORDER_PUBLIC_ID_PREFIX = "orderPublicId=";

    /** Path B PAYMENT_CONFIRMED 활성화 시 approveMapping 시스템 액터 */
    public static final String CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR = "SYSTEM_AUTO_SHOP_FULFILL";

    /**
     * PG prepare 전 휴대폰 OTP 소유 확인 미완료 (번호 문자열 존재 ≠ verified).
     */
    public static final String MSG_PHONE_VERIFICATION_REQUIRED =
            "결제하려면 휴대폰 인증이 필요합니다. 설정(/client/settings)에서 휴대폰 번호를 인증해 주세요.";

    /**
     * 내담자 전용 지정 상품 결제 — 필수 약관 3종(구매·이용기간/환불·제3자 제공)이 모두 동의되지 않음.
     */
    public static final String MSG_REQUIRED_CONSENTS =
            "필수 약관에 모두 동의한 뒤에만 결제할 수 있습니다.";

    /**
     * 지정 상품이 이 내담자의 활성 지정이 아님(다른 내담자·취소·비활성·이미 결제·만료).
     */
    public static final String MSG_ASSIGNED_OFFER_NOT_PAYABLE =
            "지정된 상품이 이 내담자의 것이 아니거나 만료되어 결제할 수 없습니다.";

    /**
     * 쇼핑 PG 결제 통화 (PortOne prepare·검증 SSOT). {@code amount.currency} 와 동일해야 한다.
     */
    public static final String CURRENCY_KRW = "KRW";

    /**
     * 결제 확정에서 승인 금액이 주문 현금 결제액과 다르거나 결제 건의 주문이 다를 때
     * PortOne 전액 취소·단일 환불에 넣는 사유. 개인정보·시크릿을 넣지 않는다.
     */
    public static final String PAYMENT_MISMATCH_CANCEL_REASON =
            "결제 금액 또는 주문이 일치하지 않아 결제를 취소했습니다.";

    /**
     * 금액·주문 불일치 자동 취소 시도 횟수. 결제 건 {@code failure_reason} 에만 남긴다.
     * 카드·결제 식별자는 넣지 않는다.
     */
    public static final String PAYMENT_MISMATCH_CANCEL_ATTEMPT_PREFIX = "PAYMENT_MISMATCH_CANCEL_ATTEMPT:";

    /** 관리자 알림 단계 — PG 취소 실패, 수동 확인 */
    public static final String ADMIN_ALERT_STEP_CANCEL_FAILED = "CANCEL_FAILED";

    /** 관리자 알림 출처 */
    public static final String ADMIN_ALERT_SOURCE_PAYMENT_MISMATCH = "ShopPaymentMismatch";

    /**
     * PortOne 검증 UNKNOWN 재시도 상한 기본값 ({@code shop.portone.verify-unknown-max-attempts}).
     */
    public static final int DEFAULT_VERIFY_UNKNOWN_MAX_ATTEMPTS = 10;

    /**
     * PortOne 검증 UNKNOWN 최대 경과 기본값(ms). {@code 0} = 연령 한도 비활성
     * ({@code shop.portone.verify-unknown-max-age-ms}).
     */
    public static final long DEFAULT_VERIFY_UNKNOWN_MAX_AGE_MS = 0L;

    /**
     * PortOne 검증 UNKNOWN/IN_PROGRESS 재시도 소진 후 장주기 폴링 간격 기본값(ms).
     * ({@code shop.portone.verify-unknown-exhausted-poll-interval-ms}).
     */
    public static final long DEFAULT_VERIFY_UNKNOWN_EXHAUSTED_POLL_INTERVAL_MS = 3_600_000L;

    /**
     * PortOne 검증 추적 컬럼 저장 시 낙관적 락 충돌 최대 재시도 횟수.
     * ({@code shop.portone.verify-unknown-lock-max-retries}).
     */
    public static final int DEFAULT_VERIFY_UNKNOWN_LOCK_MAX_RETRIES = 3;

    /**
     * PortOne 검증 추적 낙관적 락 재시도 대기 기본값(ms).
     * ({@code shop.portone.verify-unknown-lock-retry-delay-ms}).
     */
    public static final long DEFAULT_VERIFY_UNKNOWN_LOCK_RETRY_DELAY_MS = 20L;

    /** 관리자 알림 출처 — PortOne 검증 UNKNOWN 재시도 소진 */
    public static final String ADMIN_ALERT_SOURCE_VERIFY_UNKNOWN = "ShopPortOneVerifyUnknown";

    /** 관리자 알림 단계 — UNKNOWN 재시도 소진, 수동 확인(자동 취소 없음) */
    public static final String ADMIN_ALERT_STEP_VERIFY_UNKNOWN_EXHAUSTED = "VERIFY_UNKNOWN_EXHAUSTED";

    /**
     * preparePayment — CREATED / PENDING_PAYMENT / EXPIRED 외 주문 상태.
     */
    public static final String MSG_PREPARE_INVALID_ORDER_STATUS =
            "결제를 준비할 수 없는 주문 상태입니다.";

    /**
     * preparePayment — PENDING_PAYMENT 인데 재사용 가능한 연결 Payment 없음.
     * <p>레거시 메시지. 현재는 hold 해제·CREATED 복귀 후 createPayment 재시도로 heal 한다.</p>
     */
    public static final String MSG_PREPARE_PENDING_WITHOUT_PAYMENT =
            "결제 대기 주문에 연결된 결제 정보가 없습니다. 주문 상세에서 다시 결제를 시도해 주세요.";

    /**
     * preparePayment — EXPIRED 인데 연결 Payment 없음 (새 createPayment 금지, fail-closed).
     */
    public static final String MSG_PREPARE_EXPIRED_WITHOUT_PAYMENT =
            "만료된 주문에 연결된 결제 정보가 없습니다. 새 주문을 진행해 주세요.";

    /**
     * PortOne/PG customerName soft fallback (세션 이름 없을 때). 결제 게이트 대상 아님.
     */
    public static final String DEFAULT_PAYMENT_CUSTOMER_NAME = "고객";

    /** 전액 환불 시 사용 포인트 복원 (원장 COMMIT_REVERSAL) */
    public static final String POINT_COMMIT_REVERSAL_SUFFIX = ":POINT_COMMIT_REVERSAL";

    /** 전액 환불 시 적립 회수 (원장 CLAWBACK) */
    public static final String POINT_CLAWBACK_SUFFIX = ":POINT_CLAWBACK";

    /**
     * 체크아웃 멱등 키 기준 포인트 hold 원장 키.
     *
     * @param checkoutIdempotencyKey 체크아웃 Idempotency-Key
     * @return 원장 멱등 키
     */
    public static String pointHoldKey(String checkoutIdempotencyKey) {
        return checkoutIdempotencyKey + POINT_HOLD_SUFFIX;
    }

    /**
     * 주문 PAID 시 포인트 commit 원장 키.
     *
     * @param orderPublicId 주문 공개 ID
     * @return 원장 멱등 키
     */
    public static String pointCommitKey(String orderPublicId) {
        return orderPublicId + POINT_COMMIT_SUFFIX;
    }

    /**
     * 주문 취소·결제 실패 시 hold 해제 원장 키.
     *
     * @param orderPublicId 주문 공개 ID
     * @return 원장 멱등 키
     */
    public static String pointReleaseKey(String orderPublicId) {
        return orderPublicId + POINT_RELEASE_SUFFIX;
    }

    /**
     * 주문 PAID 시 포인트 적립(EARN) 원장 키.
     *
     * @param orderPublicId 주문 공개 ID
     * @return 원장 멱등 키
     */
    public static String pointEarnKey(String orderPublicId) {
        return orderPublicId + POINT_EARN_SUFFIX;
    }

    /**
     * 주문 PAID 후 이행 멱등 키 (이벤트 존재 여부로 검사).
     *
     * @param orderPublicId 주문 공개 ID
     * @return 멱등 키
     */
    public static String orderFulfillKey(String orderPublicId) {
        return orderPublicId + ORDER_FULFILL_SUFFIX;
    }

    /**
     * 쇼핑 주문 PAID → 매핑 confirm-payment paymentReference (주문 공개 ID).
     *
     * @param orderPublicId 주문 공개 ID
     * @return paymentReference
     */
    public static String consultationPaymentReference(String orderPublicId) {
        return orderPublicId;
    }

    /**
     * 전액 환불 시 사용 포인트 복원 원장 키.
     *
     * @param orderPublicId 주문 공개 ID
     * @return 원장 멱등 키
     */
    public static String pointCommitReversalKey(String orderPublicId) {
        return orderPublicId + POINT_COMMIT_REVERSAL_SUFFIX;
    }

    /**
     * 전액 환불 시 적립 clawback 원장 키.
     *
     * @param orderPublicId 주문 공개 ID
     * @return 원장 멱등 키
     */
    public static String pointClawbackKey(String orderPublicId) {
        return orderPublicId + POINT_CLAWBACK_SUFFIX;
    }

    private ShopCheckoutConstants() {
        throw new UnsupportedOperationException("utility");
    }
}
