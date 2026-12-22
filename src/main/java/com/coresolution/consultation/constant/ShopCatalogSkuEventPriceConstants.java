package com.coresolution.consultation.constant;

/**
 * SKU 이벤트 가격 할인 유형·검증 상수.
 * FE {@code frontend/src/constants/shopCatalogEventPricingConstants.js} 와 동일 값.
 *
 * @author MindGarden
 * @since 2026-12-23
 */
public final class ShopCatalogSkuEventPriceConstants {

    private ShopCatalogSkuEventPriceConstants() {
    }

    /** 고정 이벤트가(원) — {@code event_price_minor} 사용. 기존 행 기본값. */
    public static final String DISCOUNT_TYPE_FIXED = "FIXED";

    /** 할인율(%) — {@code discount_value} 1~99, 원 단위 버림. */
    public static final String DISCOUNT_TYPE_RATE = "RATE";

    /** 할인금액(원) — {@code discount_value} &gt; 0, 정상가 − 금액. */
    public static final String DISCOUNT_TYPE_AMOUNT = "AMOUNT";

    /** {@code discount_type} 컬럼 길이. */
    public static final int DISCOUNT_TYPE_MAX_LENGTH = 16;

    /** 할인율 최소(%). */
    public static final int RATE_MIN_PERCENT = 1;

    /** 할인율 최대(%) — 100% 무료 방지. */
    public static final int RATE_MAX_PERCENT = 99;

    /** 할인금액 최소(원). */
    public static final long AMOUNT_MIN_MINOR = 1L;

    public static final String DISCOUNT_TYPE_INVALID_MESSAGE =
            "이벤트 할인 유형은 고정가(FIXED)·할인율(RATE)·할인금액(AMOUNT) 중 하나여야 합니다.";

    public static final String FIXED_PRICE_REQUIRED_MESSAGE = "고정 이벤트 가격을 입력해 주세요.";

    public static final String RATE_INVALID_MESSAGE = "할인율은 1~99 사이의 정수(%)로 입력해 주세요.";

    public static final String AMOUNT_INVALID_MESSAGE = "할인 금액은 1원 이상으로 입력해 주세요.";

    public static final String FINAL_PRICE_INVALID_MESSAGE =
            "적용 이벤트 가격은 0원보다 크고 정상 가격보다 낮아야 합니다.";

    /** 이벤트 전용 SKU 가 활성·유효 이벤트 없이 담기거나 결제될 때. */
    public static final String EVENT_ONLY_NOT_ACTIVE_MESSAGE =
            "이벤트 기간이 아닌 상품은 구매할 수 없습니다.";
}
