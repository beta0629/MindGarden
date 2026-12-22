/**
 * shopSessionCount 유틸 단위 테스트
 */

import {
  SHOP_PACKAGE_TYPE,
  isShopNoSession,
  isShopSingleSession,
  isValidShopSessionCount,
  minShopSessionCountForCategory,
  normalizeShopSessionCount,
  resolveShopPackageType
} from '../shopSessionCount';
import {
  SHOP_CATALOG_CATEGORY,
  SHOP_SESSION_COUNT_COPY,
  formatShopSessionCountDisplay
} from '../../constants/clientShopConstants';

describe('shopSessionCount', () => {
  test('normalizeShopSessionCount — 0 은 0 그대로, null·음수만 기본값', () => {
    expect(normalizeShopSessionCount(0)).toBe(0);
    expect(normalizeShopSessionCount('0')).toBe(0);
    expect(normalizeShopSessionCount(5)).toBe(5);
    expect(normalizeShopSessionCount(null)).toBe(1);
    expect(normalizeShopSessionCount(undefined)).toBe(1);
    expect(normalizeShopSessionCount('abc')).toBe(1);
    expect(normalizeShopSessionCount(-1)).toBe(1);
  });

  test('normalizeShopSessionCount — 검사 카테고리 기본값 0', () => {
    expect(normalizeShopSessionCount(null, SHOP_CATALOG_CATEGORY.ASSESSMENT)).toBe(0);
    expect(normalizeShopSessionCount(-3, SHOP_CATALOG_CATEGORY.ASSESSMENT)).toBe(0);
    expect(normalizeShopSessionCount(2, SHOP_CATALOG_CATEGORY.ASSESSMENT)).toBe(2);
  });

  test('minShopSessionCountForCategory — 검사 0 · 상담/미지정 1', () => {
    expect(minShopSessionCountForCategory(SHOP_CATALOG_CATEGORY.ASSESSMENT)).toBe(0);
    expect(minShopSessionCountForCategory('assessment')).toBe(0);
    expect(minShopSessionCountForCategory(SHOP_CATALOG_CATEGORY.CONSULTATION)).toBe(1);
    expect(minShopSessionCountForCategory(null)).toBe(1);
  });

  test('isValidShopSessionCount — 검사 0 허용, 상담 0 거절', () => {
    expect(isValidShopSessionCount(SHOP_CATALOG_CATEGORY.ASSESSMENT, 0)).toBe(true);
    expect(isValidShopSessionCount(SHOP_CATALOG_CATEGORY.ASSESSMENT, -1)).toBe(false);
    expect(isValidShopSessionCount(SHOP_CATALOG_CATEGORY.ASSESSMENT, null)).toBe(false);
    expect(isValidShopSessionCount(SHOP_CATALOG_CATEGORY.CONSULTATION, 0)).toBe(false);
    expect(isValidShopSessionCount(SHOP_CATALOG_CATEGORY.CONSULTATION, 1)).toBe(true);
    expect(isValidShopSessionCount(null, 0)).toBe(false);
  });

  test('isShopNoSession', () => {
    expect(isShopNoSession(0)).toBe(true);
    expect(isShopNoSession('0')).toBe(true);
    expect(isShopNoSession(1)).toBe(false);
    expect(isShopNoSession(null)).toBe(false);
  });

  test('resolveShopPackageType', () => {
    expect(resolveShopPackageType(1)).toBe(SHOP_PACKAGE_TYPE.SINGLE);
    expect(resolveShopPackageType(10)).toBe(SHOP_PACKAGE_TYPE.PACKAGE);
  });

  test('isShopSingleSession', () => {
    expect(isShopSingleSession(1)).toBe(true);
    expect(isShopSingleSession(2)).toBe(false);
  });

  test('formatShopSessionCountDisplay — 0 은 「회기 없음」, 1 로 위장하지 않음', () => {
    expect(formatShopSessionCountDisplay(0)).toBe(SHOP_SESSION_COUNT_COPY.NONE);
    expect(formatShopSessionCountDisplay('0')).toBe(SHOP_SESSION_COUNT_COPY.NONE);
    expect(formatShopSessionCountDisplay(1)).toBe('1회 · 단회기');
    expect(formatShopSessionCountDisplay(10)).toBe('10회 · 패키지');
    expect(formatShopSessionCountDisplay(null)).toBe('1회 · 단회기');
  });
});
