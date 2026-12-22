/**
 * 샵 카탈로그 회기수·단회기/패키지 구분 (BE ShopSessionCountConstants 와 정렬)
 *
 * 카테고리별 최소 회기수:
 * - ASSESSMENT(심리 검사) — 0. 회기 없는 검사 상품.
 * - CONSULTATION·미지정 — 1.
 * 0 은 1 로 올리지 않는다. null·비정수·음수만 카테고리 기본값으로 읽는다.
 *
 * @author MindGarden
 * @since 2026-09-17
 */

import { SHOP_CATALOG_CATEGORY } from '../constants/clientShopConstants';

/** 상담(CONSULTATION)·미지정 최소 회기수 @type {number} */
export const SHOP_SESSION_COUNT_MIN = 1;

/** 상담 상품 최소 회기수 */
export const SHOP_CONSULTATION_SESSION_COUNT_MIN = SHOP_SESSION_COUNT_MIN;

/** 심리 검사 상품 최소 회기수 — 회기 없음 */
export const SHOP_ASSESSMENT_SESSION_COUNT_MIN = 0;

/** 회기 없음(0회) */
export const SHOP_NO_SESSION_COUNT = 0;

/** 단회기 판정 임계값 (회기수 === 1 → 단회기) */
export const SHOP_SINGLE_SESSION_COUNT = 1;

/** @type {Readonly<{ SINGLE: string, PACKAGE: string }>} */
export const SHOP_PACKAGE_TYPE = Object.freeze({
  SINGLE: 'SINGLE',
  PACKAGE: 'PACKAGE'
});

/**
 * @param {string|null|undefined} category
 * @returns {boolean}
 */
function isAssessmentCategory(category) {
  return typeof category === 'string'
    && category.trim().toUpperCase() === SHOP_CATALOG_CATEGORY.ASSESSMENT;
}

/**
 * @param {number|string|null|undefined} sessionCount
 * @returns {number|null} 0 이상 정수, 아니면 null
 */
function parseNonNegativeInt(sessionCount) {
  if (sessionCount == null || sessionCount === '') {
    return null;
  }
  const n = Number.parseInt(String(sessionCount), 10);
  return Number.isFinite(n) && n >= SHOP_NO_SESSION_COUNT ? n : null;
}

/**
 * 카테고리별 최소 회기수.
 *
 * @param {string|null|undefined} category SHOP_CATALOG_CATEGORY
 * @returns {number} ASSESSMENT 0, 그 외 1
 */
export function minShopSessionCountForCategory(category) {
  return isAssessmentCategory(category)
    ? SHOP_ASSESSMENT_SESSION_COUNT_MIN
    : SHOP_CONSULTATION_SESSION_COUNT_MIN;
}

/**
 * 카테고리 기준 회기수 유효 여부.
 *
 * @param {string|null|undefined} category
 * @param {number|string|null|undefined} sessionCount
 * @returns {boolean}
 */
export function isValidShopSessionCount(category, sessionCount) {
  const n = parseNonNegativeInt(sessionCount);
  return n != null && n >= minShopSessionCountForCategory(category);
}

/**
 * @param {number|string|null|undefined} sessionCount
 * @returns {typeof SHOP_PACKAGE_TYPE[keyof typeof SHOP_PACKAGE_TYPE]}
 */
export function resolveShopPackageType(sessionCount) {
  const n = Number(sessionCount);
  if (!Number.isFinite(n) || n <= SHOP_SINGLE_SESSION_COUNT) {
    return SHOP_PACKAGE_TYPE.SINGLE;
  }
  return SHOP_PACKAGE_TYPE.PACKAGE;
}

/**
 * @param {number|string|null|undefined} sessionCount
 * @returns {boolean}
 */
export function isShopSingleSession(sessionCount) {
  return Number(sessionCount) === SHOP_SINGLE_SESSION_COUNT;
}

/**
 * 저장·응답 회기수를 읽는다. 0 은 0 그대로(검사), null·비정수·음수만 카테고리 기본값.
 *
 * @param {number|string|null|undefined} sessionCount
 * @param {string|null|undefined} [category] 없으면 상담 기준(1)
 * @returns {number}
 */
export function normalizeShopSessionCount(sessionCount, category) {
  const n = parseNonNegativeInt(sessionCount);
  return n != null ? n : minShopSessionCountForCategory(category);
}

/**
 * 회기가 없는 상품(0회기)인지.
 *
 * @param {number|string|null|undefined} sessionCount
 * @returns {boolean}
 */
export function isShopNoSession(sessionCount) {
  return parseNonNegativeInt(sessionCount) === SHOP_NO_SESSION_COUNT;
}
