/**
 * SKU 이벤트 가격 할인 유형·검증 문구.
 * BE {@code ShopCatalogSkuEventPriceConstants} 와 동일 값.
 *
 * @author MindGarden
 * @since 2026-12-23
 */

export const SHOP_EVENT_DISCOUNT_TYPE = Object.freeze({
  FIXED: 'FIXED',
  RATE: 'RATE',
  AMOUNT: 'AMOUNT'
});

export const SHOP_EVENT_DISCOUNT_TYPE_ORDER = Object.freeze([
  SHOP_EVENT_DISCOUNT_TYPE.FIXED,
  SHOP_EVENT_DISCOUNT_TYPE.RATE,
  SHOP_EVENT_DISCOUNT_TYPE.AMOUNT
]);

export const SHOP_EVENT_DISCOUNT_TYPE_LABEL = Object.freeze({
  [SHOP_EVENT_DISCOUNT_TYPE.FIXED]: '고정가',
  [SHOP_EVENT_DISCOUNT_TYPE.RATE]: '할인율(%)',
  [SHOP_EVENT_DISCOUNT_TYPE.AMOUNT]: '할인금액(원)'
});

export const SHOP_EVENT_RATE_MIN_PERCENT = 1;
export const SHOP_EVENT_RATE_MAX_PERCENT = 99;
export const SHOP_EVENT_AMOUNT_MIN_MINOR = 1;
export const SHOP_EVENT_PERCENT_FULL = 100;

export const SHOP_EVENT_PRICING_MESSAGE = Object.freeze({
  TYPE_INVALID: '이벤트 할인 유형은 고정가(FIXED)·할인율(RATE)·할인금액(AMOUNT) 중 하나여야 합니다.',
  FIXED_PRICE_REQUIRED: '고정 이벤트 가격을 입력해 주세요.',
  FIXED_PRICE_NOT_LOWER: '이벤트 가격은 정상 가격보다 낮아야 합니다.',
  RATE_INVALID: '할인율은 1~99 사이의 정수(%)로 입력해 주세요.',
  AMOUNT_INVALID: '할인 금액은 1원 이상으로 입력해 주세요.',
  FINAL_PRICE_INVALID: '적용 이벤트 가격은 0원보다 크고 정상 가격보다 낮아야 합니다.',
  REGULAR_PRICE_REQUIRED: '정상 가격을 먼저 입력해 주세요.'
});

export const SHOP_EVENT_BADGE_COPY = Object.freeze({
  RATE_SUFFIX: '% 할인',
  AMOUNT_SUFFIX: '원 할인',
  FIXED: '이벤트가'
});
