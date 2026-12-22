/**
 * SKU 이벤트 가격(FIXED·RATE·AMOUNT) 계산·표시 단일 규칙.
 * BE {@code ShopCatalogSkuEventPricing} 과 동일 — 정상가 기준, RATE 원 단위 버림,
 * 결과가 0 이하 또는 정상가 이상이면 무효(런타임은 정상가).
 *
 * @author MindGarden
 * @since 2026-12-23
 */

import {
  SHOP_EVENT_AMOUNT_MIN_MINOR,
  SHOP_EVENT_BADGE_COPY,
  SHOP_EVENT_DISCOUNT_TYPE,
  SHOP_EVENT_DISCOUNT_TYPE_LABEL,
  SHOP_EVENT_PERCENT_FULL,
  SHOP_EVENT_PRICING_MESSAGE,
  SHOP_EVENT_RATE_MAX_PERCENT,
  SHOP_EVENT_RATE_MIN_PERCENT
} from '../constants/shopCatalogEventPricingConstants';
import { toDisplayString } from './safeDisplay';

const toFiniteNumber = (raw) => {
  if (raw === null || raw === undefined || raw === '') {
    return null;
  }
  const value = Number(raw);
  return Number.isFinite(value) ? value : null;
};

const isValidRate = (rate) => rate != null
  && Number.isInteger(rate)
  && rate >= SHOP_EVENT_RATE_MIN_PERCENT
  && rate <= SHOP_EVENT_RATE_MAX_PERCENT;

const isWithinRegular = (computed, regular) => computed != null
  && regular != null
  && computed > 0
  && computed < regular;

/**
 * 할인 유형 정규화 — null·공백은 FIXED(하위 호환), 그 외 대문자 trim.
 *
 * @param {unknown} raw
 * @returns {string}
 */
export function normalizeShopEventDiscountType(raw) {
  const text = toDisplayString(raw, '').trim();
  return text === '' ? SHOP_EVENT_DISCOUNT_TYPE.FIXED : text.toUpperCase();
}

/**
 * @param {string} normalizedType
 * @returns {boolean}
 */
export function isSupportedShopEventDiscountType(normalizedType) {
  return Object.values(SHOP_EVENT_DISCOUNT_TYPE).includes(normalizedType);
}

/**
 * @param {unknown} rawType
 * @returns {string} 한국어 라벨 (미지원 유형은 원문)
 */
export function shopEventDiscountTypeLabel(rawType) {
  const type = normalizeShopEventDiscountType(rawType);
  return SHOP_EVENT_DISCOUNT_TYPE_LABEL[type] || type;
}

/**
 * 원 단위 버림 할인가.
 *
 * @param {number} regularPriceMinor
 * @param {number} ratePercent
 * @returns {number}
 */
export function applyShopEventFloorRate(regularPriceMinor, ratePercent) {
  const safe = Math.max(0, Number(regularPriceMinor) || 0);
  return Math.floor((safe * (SHOP_EVENT_PERCENT_FULL - ratePercent)) / SHOP_EVENT_PERCENT_FULL);
}

/**
 * 유형별 이벤트가 원시 계산(정상가 범위 가드 없음).
 *
 * @param {unknown} rawType
 * @param {unknown} eventPriceMinor FIXED 고정가
 * @param {unknown} discountValue RATE 율 · AMOUNT 금액
 * @param {unknown} regularPriceMinor
 * @returns {number|null}
 */
export function computeShopEventPriceRaw(rawType, eventPriceMinor, discountValue, regularPriceMinor) {
  const type = normalizeShopEventDiscountType(rawType);
  const regular = toFiniteNumber(regularPriceMinor);
  const value = toFiniteNumber(discountValue);
  switch (type) {
    case SHOP_EVENT_DISCOUNT_TYPE.FIXED:
      return toFiniteNumber(eventPriceMinor);
    case SHOP_EVENT_DISCOUNT_TYPE.RATE:
      return isValidRate(value) && regular != null ? applyShopEventFloorRate(regular, value) : null;
    case SHOP_EVENT_DISCOUNT_TYPE.AMOUNT:
      return value != null && value >= SHOP_EVENT_AMOUNT_MIN_MINOR && regular != null ? regular - value : null;
    default:
      return null;
  }
}

/**
 * 등록·수정 검증 + 적용 이벤트가 계산 (BE validateAndCompute 와 동일 순서·문구).
 *
 * @param {{ discountType?: unknown, eventPriceMinor?: unknown, discountValue?: unknown }} input
 * @param {unknown} regularPriceMinor 정상가
 * @returns {{ valid: boolean, message?: string, discountType: string, eventPriceMinor: number|null, discountValue: number|null }}
 */
export function validateShopEventPrice(input, regularPriceMinor) {
  const discountType = normalizeShopEventDiscountType(input?.discountType);
  const eventPriceMinor = toFiniteNumber(input?.eventPriceMinor);
  const discountValue = toFiniteNumber(input?.discountValue);
  const regular = toFiniteNumber(regularPriceMinor);
  const fail = (message) => ({
    valid: false, message, discountType, eventPriceMinor: null, discountValue: null
  });
  if (!isSupportedShopEventDiscountType(discountType)) {
    return fail(SHOP_EVENT_PRICING_MESSAGE.TYPE_INVALID);
  }
  if (regular == null || regular <= 0) {
    return fail(SHOP_EVENT_PRICING_MESSAGE.REGULAR_PRICE_REQUIRED);
  }
  if (discountType === SHOP_EVENT_DISCOUNT_TYPE.FIXED) {
    if (eventPriceMinor == null) {
      return fail(SHOP_EVENT_PRICING_MESSAGE.FIXED_PRICE_REQUIRED);
    }
    if (eventPriceMinor >= regular) {
      return fail(SHOP_EVENT_PRICING_MESSAGE.FIXED_PRICE_NOT_LOWER);
    }
  } else if (discountType === SHOP_EVENT_DISCOUNT_TYPE.RATE) {
    if (!isValidRate(discountValue)) {
      return fail(SHOP_EVENT_PRICING_MESSAGE.RATE_INVALID);
    }
  } else if (discountValue == null || discountValue < SHOP_EVENT_AMOUNT_MIN_MINOR) {
    return fail(SHOP_EVENT_PRICING_MESSAGE.AMOUNT_INVALID);
  }
  const computed = computeShopEventPriceRaw(discountType, eventPriceMinor, discountValue, regular);
  if (!isWithinRegular(computed, regular)) {
    return fail(SHOP_EVENT_PRICING_MESSAGE.FINAL_PRICE_INVALID);
  }
  return {
    valid: true,
    discountType,
    eventPriceMinor: computed,
    discountValue: discountType === SHOP_EVENT_DISCOUNT_TYPE.FIXED ? null : discountValue
  };
}

/**
 * 할인 배지 문구. RATE 「N% 할인」, AMOUNT 「N원 할인」, FIXED 는 정상가 대비 % (1% 미만이면 「이벤트가」).
 *
 * @param {{ discountType?: unknown, discountValue?: unknown, listPriceMinor?: unknown, eventPriceMinor?: unknown }} params
 * @returns {string}
 */
export function formatShopEventBadge({
  discountType, discountValue, listPriceMinor, eventPriceMinor
} = {}) {
  const type = normalizeShopEventDiscountType(discountType);
  const value = toFiniteNumber(discountValue);
  if (type === SHOP_EVENT_DISCOUNT_TYPE.RATE && value != null) {
    return `${value}${SHOP_EVENT_BADGE_COPY.RATE_SUFFIX}`;
  }
  if (type === SHOP_EVENT_DISCOUNT_TYPE.AMOUNT && value != null) {
    return `${value.toLocaleString('ko-KR')}${SHOP_EVENT_BADGE_COPY.AMOUNT_SUFFIX}`;
  }
  const list = toFiniteNumber(listPriceMinor);
  const event = toFiniteNumber(eventPriceMinor);
  if (list != null && list > 0 && event != null && event < list) {
    const percent = Math.floor(((list - event) * SHOP_EVENT_PERCENT_FULL) / list);
    if (percent >= SHOP_EVENT_RATE_MIN_PERCENT) {
      return `${percent}${SHOP_EVENT_BADGE_COPY.RATE_SUFFIX}`;
    }
  }
  return SHOP_EVENT_BADGE_COPY.FIXED;
}

/**
 * 몰 카탈로그·장바구니 행 → 가격 표시 모델.
 * 서버가 이벤트를 적용했으면 {@code listPriceMinor > unitPriceMinor} 이고 {@code eventPriceMinor} 가 채워진다.
 *
 * @param {object|null|undefined} row ShopCatalogSkuResponse / 장바구니 라인
 * @returns {{ hasEvent: boolean, unitPriceMinor: number, listPriceMinor: number|null, badgeLabel: string|null }}
 */
export function resolveShopEventDisplay(row) {
  const unitPriceMinor = toFiniteNumber(row?.unitPriceMinor) ?? 0;
  const listPriceMinor = toFiniteNumber(row?.listPriceMinor);
  const eventPriceMinor = toFiniteNumber(row?.eventPriceMinor);
  const hasEvent = eventPriceMinor != null && listPriceMinor != null && listPriceMinor > unitPriceMinor;
  if (!hasEvent) {
    return {
      hasEvent: false, unitPriceMinor, listPriceMinor: null, badgeLabel: null
    };
  }
  return {
    hasEvent: true,
    unitPriceMinor,
    listPriceMinor,
    badgeLabel: formatShopEventBadge({
      discountType: row?.eventDiscountType,
      discountValue: row?.eventDiscountValue,
      listPriceMinor,
      eventPriceMinor: unitPriceMinor
    })
  };
}

/**
 * 카탈로그 행의 이벤트 표시 필드만 추출 (장바구니 라인 전파용).
 *
 * @param {object|null|undefined} row
 * @returns {{ listPriceMinor: number|null, eventPriceMinor: number|null, eventDiscountType: string|null, eventDiscountValue: number|null }}
 */
export function pickShopEventFields(row) {
  return {
    listPriceMinor: toFiniteNumber(row?.listPriceMinor),
    eventPriceMinor: toFiniteNumber(row?.eventPriceMinor),
    eventDiscountType: row?.eventDiscountType ? toDisplayString(row.eventDiscountType, '') : null,
    eventDiscountValue: toFiniteNumber(row?.eventDiscountValue)
  };
}
