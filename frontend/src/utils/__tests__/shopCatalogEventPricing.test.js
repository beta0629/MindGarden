/**
 * shopCatalogEventPricing — BE ShopCatalogSkuEventPricing 과 동일 규칙 단위 테스트
 *
 * @author MindGarden
 * @since 2026-12-23
 */

import { SHOP_EVENT_PRICING_MESSAGE } from '../../constants/shopCatalogEventPricingConstants';
import {
  applyShopEventFloorRate,
  computeShopEventPriceRaw,
  formatShopEventBadge,
  isSupportedShopEventDiscountType,
  normalizeShopEventDiscountType,
  pickShopEventFields,
  resolveShopEventDisplay,
  shopEventDiscountTypeLabel,
  validateShopEventPrice
} from '../shopCatalogEventPricing';

describe('normalizeShopEventDiscountType', () => {
  test('null·공백은 FIXED, 소문자는 대문자', () => {
    expect(normalizeShopEventDiscountType(null)).toBe('FIXED');
    expect(normalizeShopEventDiscountType('  ')).toBe('FIXED');
    expect(normalizeShopEventDiscountType(' rate ')).toBe('RATE');
    expect(isSupportedShopEventDiscountType('AMOUNT')).toBe(true);
    expect(isSupportedShopEventDiscountType('PERCENT')).toBe(false);
  });

  test('유형 라벨', () => {
    expect(shopEventDiscountTypeLabel('FIXED')).toBe('고정가');
    expect(shopEventDiscountTypeLabel('rate')).toBe('할인율(%)');
    expect(shopEventDiscountTypeLabel('AMOUNT')).toBe('할인금액(원)');
    expect(shopEventDiscountTypeLabel(undefined)).toBe('고정가');
  });
});

describe('computeShopEventPriceRaw', () => {
  test('유형별 원시 계산 (RATE 원 단위 버림)', () => {
    expect(computeShopEventPriceRaw('FIXED', 45000, null, 60000)).toBe(45000);
    expect(computeShopEventPriceRaw('RATE', null, 25, 59999)).toBe(44999);
    expect(computeShopEventPriceRaw('RATE', null, 1, 60007)).toBe(59406);
    expect(computeShopEventPriceRaw('AMOUNT', null, 10000, 60000)).toBe(50000);
    expect(computeShopEventPriceRaw('RATE', null, 0, 60000)).toBeNull();
    expect(computeShopEventPriceRaw('AMOUNT', null, 0, 60000)).toBeNull();
    expect(computeShopEventPriceRaw('PERCENT', null, 10, 60000)).toBeNull();
    expect(applyShopEventFloorRate(-10, 10)).toBe(0);
  });
});

describe('validateShopEventPrice', () => {
  test('유효 입력은 적용가 반환, FIXED 는 discountValue null', () => {
    expect(validateShopEventPrice({ eventPriceMinor: 45000, discountValue: 3 }, 60000)).toEqual({
      valid: true, discountType: 'FIXED', eventPriceMinor: 45000, discountValue: null
    });
    expect(validateShopEventPrice({ discountType: 'RATE', discountValue: 25 }, 59999)).toEqual({
      valid: true, discountType: 'RATE', eventPriceMinor: 44999, discountValue: 25
    });
    expect(validateShopEventPrice({ discountType: 'AMOUNT', discountValue: 10000 }, 60000)).toEqual({
      valid: true, discountType: 'AMOUNT', eventPriceMinor: 50000, discountValue: 10000
    });
  });

  test.each([
    ['미지원 유형', { discountType: 'PERCENT', discountValue: 10 }, 60000, SHOP_EVENT_PRICING_MESSAGE.TYPE_INVALID],
    ['정상가 없음', { discountType: 'RATE', discountValue: 10 }, null, SHOP_EVENT_PRICING_MESSAGE.REGULAR_PRICE_REQUIRED],
    ['FIXED 미입력', { discountType: 'FIXED' }, 60000, SHOP_EVENT_PRICING_MESSAGE.FIXED_PRICE_REQUIRED],
    ['FIXED 정상가 이상', { eventPriceMinor: 60000 }, 60000, SHOP_EVENT_PRICING_MESSAGE.FIXED_PRICE_NOT_LOWER],
    ['FIXED 0원', { eventPriceMinor: 0 }, 60000, SHOP_EVENT_PRICING_MESSAGE.FINAL_PRICE_INVALID],
    ['RATE 0', { discountType: 'RATE', discountValue: 0 }, 60000, SHOP_EVENT_PRICING_MESSAGE.RATE_INVALID],
    ['RATE 100', { discountType: 'RATE', discountValue: 100 }, 60000, SHOP_EVENT_PRICING_MESSAGE.RATE_INVALID],
    ['RATE 소수', { discountType: 'RATE', discountValue: 12.5 }, 60000, SHOP_EVENT_PRICING_MESSAGE.RATE_INVALID],
    ['RATE 결과 0원', { discountType: 'RATE', discountValue: 99 }, 50, SHOP_EVENT_PRICING_MESSAGE.FINAL_PRICE_INVALID],
    ['AMOUNT 미입력', { discountType: 'AMOUNT' }, 60000, SHOP_EVENT_PRICING_MESSAGE.AMOUNT_INVALID],
    ['AMOUNT 정상가 이상', { discountType: 'AMOUNT', discountValue: 60000 }, 60000, SHOP_EVENT_PRICING_MESSAGE.FINAL_PRICE_INVALID]
  ])('%s → 거절', (_label, input, regular, message) => {
    expect(validateShopEventPrice(input, regular)).toMatchObject({ valid: false, message });
  });
});

describe('formatShopEventBadge', () => {
  test('RATE·AMOUNT 는 입력값, FIXED 는 정상가 대비 % (1% 미만 이벤트가)', () => {
    expect(formatShopEventBadge({ discountType: 'RATE', discountValue: 20 })).toBe('20% 할인');
    expect(formatShopEventBadge({ discountType: 'AMOUNT', discountValue: 10000 })).toBe('10,000원 할인');
    expect(formatShopEventBadge({
      discountType: 'FIXED', listPriceMinor: 60000, eventPriceMinor: 45000
    })).toBe('25% 할인');
    expect(formatShopEventBadge({
      discountType: 'FIXED', listPriceMinor: 60000, eventPriceMinor: 59900
    })).toBe('이벤트가');
  });
});

describe('resolveShopEventDisplay', () => {
  test('이벤트 적용 행은 정상가·배지 포함', () => {
    expect(resolveShopEventDisplay({
      unitPriceMinor: 45000,
      listPriceMinor: 60000,
      eventPriceMinor: 45000,
      eventDiscountType: 'RATE',
      eventDiscountValue: 25
    })).toEqual({
      hasEvent: true, unitPriceMinor: 45000, listPriceMinor: 60000, badgeLabel: '25% 할인'
    });
  });

  test('이벤트 필드 없는 구 응답·정상가 동일 행은 일반 가격', () => {
    expect(resolveShopEventDisplay({ unitPriceMinor: 60000 })).toEqual({
      hasEvent: false, unitPriceMinor: 60000, listPriceMinor: null, badgeLabel: null
    });
    expect(resolveShopEventDisplay({
      unitPriceMinor: 60000, listPriceMinor: 60000, eventPriceMinor: null
    }).hasEvent).toBe(false);
    expect(resolveShopEventDisplay(null).unitPriceMinor).toBe(0);
  });
});

describe('pickShopEventFields', () => {
  test('장바구니 전파용 필드만 추출', () => {
    expect(pickShopEventFields({
      title: 'x', listPriceMinor: '60000', eventPriceMinor: 45000, eventDiscountType: 'AMOUNT', eventDiscountValue: 15000
    })).toEqual({
      listPriceMinor: 60000, eventPriceMinor: 45000, eventDiscountType: 'AMOUNT', eventDiscountValue: 15000
    });
    expect(pickShopEventFields({})).toEqual({
      listPriceMinor: null, eventPriceMinor: null, eventDiscountType: null, eventDiscountValue: null
    });
  });
});
