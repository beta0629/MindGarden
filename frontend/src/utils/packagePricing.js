import React from 'react';
import { PACKAGE_USAGE_TYPE } from '../constants/monthlySubscription';
import { toDisplayString } from './safeDisplay';

/**
 * 상담 패키지(공통코드 CONSULTATION_PACKAGE) 관련 공용 유틸
 *
 * - 공통코드 row의 `extraData`(JSON {sessions, price, remark}) 파싱·생성을 한 곳으로 통일
 * - 패키지 관리(목록·상세) 페이지와 매칭 수정 모달이 동일 로직을 공유
 *
 * @author MindGarden
 * @since 2026-05-22
 */

export const EXTRA_DATA_KEYS = Object.freeze({
  SESSIONS: 'sessions',
  PRICE: 'price',
  REMARK: 'remark',
  ITEMS: 'items',
  DISCOUNT_RATE: 'discountRate',
  ORIGINAL_PRICE: 'originalPrice',
  PUBLIC_VISIBLE: 'publicVisible',
  CATEGORY: 'category',
  USAGE_TYPE: 'usageType',
  REFUND_SINGLE_SESSION_CODE: 'refundSingleSessionCode'
});

/** extraData.category 허용 값 (몰 catalogCategory 와 동일 SSOT) */
export const EXTRA_DATA_CATEGORY = Object.freeze({
  ASSESSMENT: 'ASSESSMENT',
  CONSULTATION: 'CONSULTATION'
});

/** extraData.usageType 값. 값이 없으면 회기권 */
export const EXTRA_DATA_USAGE_TYPE = PACKAGE_USAGE_TYPE;

const EMPTY_EXTRA_DATA = Object.freeze({
  sessions: null,
  price: null,
  remark: '',
  items: [],
  discountRate: 0,
  originalPrice: null,
  publicVisible: null,
  category: null,
  usageType: null,
  refundSingleSessionCode: null
});

const toNumberOrNull = (value) => {
  if (value === undefined || value === null || value === '') return null;
  const n = Number(value);
  return Number.isNaN(n) ? null : n;
};

/**
 * publicVisible 원시값을 boolean|null 로 정규화 (누락/비불리언 → null)
 * @param {unknown} value
 * @returns {boolean|null}
 */
const toPublicVisibleOrNull = (value) => {
  if (value === false) return false;
  if (value === true) return true;
  return null;
};

/**
 * extraData.category 를 ASSESSMENT|CONSULTATION|null 로 정규화
 * @param {unknown} value
 * @returns {'ASSESSMENT'|'CONSULTATION'|null}
 */
const toCategoryOrNull = (value) => {
  if (value === undefined || value === null || value === '') {
    return null;
  }
  const raw = String(value).trim().toUpperCase();
  if (raw === EXTRA_DATA_CATEGORY.ASSESSMENT) {
    return EXTRA_DATA_CATEGORY.ASSESSMENT;
  }
  if (raw === EXTRA_DATA_CATEGORY.CONSULTATION) {
    return EXTRA_DATA_CATEGORY.CONSULTATION;
  }
  return null;
};

/**
 * 비어 있지 않은 문자열. 패키지 코드 등 usageType 이 아닌 필드용.
 * @param {unknown} value
 * @returns {string|null}
 */
const toNonEmptyStringOrNull = (value) => {
  if (value === undefined || value === null) {
    return null;
  }
  const text = String(value).trim();
  return text || null;
};

const ALLOWED_USAGE_TYPES = new Set(
  Object.values(EXTRA_DATA_USAGE_TYPE)
);

/**
 * extraData.usageType — SESSION_PASS·MONTHLY_SUBSCRIPTION 만 보존한다.
 * @param {unknown} value
 * @returns {string|null}
 */
const toUsageTypeOrNull = (value) => {
  const text = toNonEmptyStringOrNull(value);
  if (!text) {
    return null;
  }
  return ALLOWED_USAGE_TYPES.has(text) ? text : null;
};

/**
 * 공통코드 extraData(JSON string 또는 object)를 정규화된 객체로 변환
 * @param {string|object|null|undefined} extraData
 * @returns {{
 *   sessions: number|null,
 *   price: number|null,
 *   remark: string,
 *   items: array,
 *   discountRate: number,
 *   originalPrice: number|null,
 *   publicVisible: boolean|null,
 *   category: 'ASSESSMENT'|'CONSULTATION'|null,
 *   usageType: string|null,
 *   refundSingleSessionCode: string|null
 * }}
 */
export function parseExtraData(extraData) {
  if (!extraData) return { ...EMPTY_EXTRA_DATA };
  try {
    const parsed = typeof extraData === 'string' ? JSON.parse(extraData) : extraData;
    return {
      sessions: toNumberOrNull(parsed?.[EXTRA_DATA_KEYS.SESSIONS]),
      price: toNumberOrNull(parsed?.[EXTRA_DATA_KEYS.PRICE]),
      remark: parsed?.[EXTRA_DATA_KEYS.REMARK] != null
        ? String(parsed[EXTRA_DATA_KEYS.REMARK])
        : '',
      items: Array.isArray(parsed?.[EXTRA_DATA_KEYS.ITEMS]) ? parsed[EXTRA_DATA_KEYS.ITEMS] : [],
      discountRate: toNumberOrNull(parsed?.[EXTRA_DATA_KEYS.DISCOUNT_RATE]) || 0,
      originalPrice: toNumberOrNull(parsed?.[EXTRA_DATA_KEYS.ORIGINAL_PRICE]),
      publicVisible: toPublicVisibleOrNull(parsed?.[EXTRA_DATA_KEYS.PUBLIC_VISIBLE]),
      category: toCategoryOrNull(parsed?.[EXTRA_DATA_KEYS.CATEGORY]),
      usageType: toUsageTypeOrNull(parsed?.[EXTRA_DATA_KEYS.USAGE_TYPE]),
      refundSingleSessionCode: toNonEmptyStringOrNull(parsed?.[EXTRA_DATA_KEYS.REFUND_SINGLE_SESSION_CODE])
    };
  } catch {
    return { ...EMPTY_EXTRA_DATA };
  }
}

/**
 * 공개 노출 여부. missing/null/true → true, false → false (하위 호환)
 * @param {string|object|null|undefined} extraData
 * @returns {boolean}
 */
export function isPublicVisible(extraData) {
  const v = parseExtraData(extraData).publicVisible;
  return v !== false;
}

/**
 * 패키지 이용 방식. 값이 없으면 회기권
 * @param {string|object|null|undefined} extraData
 * @returns {string}
 */
export function resolvePackageUsageType(extraData) {
  return parseExtraData(extraData).usageType || EXTRA_DATA_USAGE_TYPE.SESSION_PASS;
}

/**
 * extraData JSON 문자열을 생성
 * @param {{
 *   sessions: number|string|null,
 *   price: number|string|null,
 *   remark?: string|null,
 *   items?: array,
 *   discountRate?: number,
 *   originalPrice?: number|null,
 *   publicVisible?: boolean,
 *   category?: string|null,
 *   usageType?: string|null,
 *   refundSingleSessionCode?: string|null
 * }} options
 * @returns {string}
 */
export function buildExtraDataString({
  sessions,
  price,
  remark = '',
  items = [],
  discountRate = 0,
  originalPrice = null,
  publicVisible = true,
  category = null,
  usageType = null,
  refundSingleSessionCode = null
}) {
  const payload = {
    [EXTRA_DATA_KEYS.SESSIONS]: sessions,
    [EXTRA_DATA_KEYS.PRICE]: price,
    [EXTRA_DATA_KEYS.REMARK]: remark || '',
    [EXTRA_DATA_KEYS.ITEMS]: items,
    [EXTRA_DATA_KEYS.DISCOUNT_RATE]: discountRate,
    [EXTRA_DATA_KEYS.ORIGINAL_PRICE]: originalPrice !== null ? originalPrice : price,
    [EXTRA_DATA_KEYS.PUBLIC_VISIBLE]: publicVisible !== false
  };
  const normalizedCategory = toCategoryOrNull(category);
  if (normalizedCategory) {
    payload[EXTRA_DATA_KEYS.CATEGORY] = normalizedCategory;
  }
  const normalizedUsageType = toUsageTypeOrNull(usageType);
  if (normalizedUsageType) {
    payload[EXTRA_DATA_KEYS.USAGE_TYPE] = normalizedUsageType;
  }
  const normalizedRefundBasis = toNonEmptyStringOrNull(refundSingleSessionCode);
  if (normalizedRefundBasis) {
    payload[EXTRA_DATA_KEYS.REFUND_SINGLE_SESSION_CODE] = normalizedRefundBasis;
  }
  return JSON.stringify(payload);
}

/**
 * 기존 extraData 에 publicVisible 만 병합 (목록 퀵 토글용 — 나머지 키 보존)
 * @param {string|object|null|undefined} extraData
 * @param {boolean} publicVisible
 * @returns {string}
 */
export function withPublicVisible(extraData, publicVisible) {
  const parsed = parseExtraData(extraData);
  return buildExtraDataString({
    sessions: parsed.sessions,
    price: parsed.price,
    remark: parsed.remark,
    items: parsed.items,
    discountRate: parsed.discountRate,
    originalPrice: parsed.originalPrice,
    publicVisible,
    category: parsed.category,
    usageType: parsed.usageType,
    refundSingleSessionCode: parsed.refundSingleSessionCode
  });
}

/**
 * 공통코드 row를 패키지 선택 옵션으로 변환
 * - 카드형 UI(매칭 수정 모달 등)에서 사용
 * - sessions/price 가 누락된 row 는 그대로 null 을 유지 (UI 에서 '-' 처리)
 *
 * @param {{
 *   codeValue: string,
 *   codeLabel?: string,
 *   koreanName?: string,
 *   extraData?: string|object|null,
 *   sortOrder?: number
 * }} commonCodeRow
 * @returns {{
 *   value: string,
 *   label: string,
 *   sessions: number|null,
 *   price: number|null,
 *   remark: string,
 *   sortOrder: number|null,
 *   usageType: string
 * }}
 */
/**
 * 환불 기준 단회 상품 후보(활성 1회기·가격 있음·검사·월 정액 제외).
 *
 * @param {Array<object>} codeRows CONSULTATION_PACKAGE 공통코드
 * @returns {Array<{ value: string, label: string, price: number|null }>}
 */
export function listRefundBasisPackageOptions(codeRows) {
  if (!Array.isArray(codeRows)) {
    return [];
  }
  return codeRows
    .filter((row) => row && row.isActive !== false && !row.isDeleted)
    .map((row) => {
      const extra = parseExtraData(row.extraData);
      const usageType = extra.usageType || EXTRA_DATA_USAGE_TYPE.SESSION_PASS;
      const rowCategory = toCategoryOrNull(row.catalogCategory || row.category);
      const category = extra.category || rowCategory;
      return { row, extra, usageType, category };
    })
    .filter(({ usageType }) => usageType === EXTRA_DATA_USAGE_TYPE.SESSION_PASS)
    .filter(({ category }) => category !== EXTRA_DATA_CATEGORY.ASSESSMENT)
    .filter(({ extra }) => !hasAssessmentCompositionItem(extra.items))
    .filter(({ extra }) => extra.sessions === 1)
    .filter(({ extra }) => extra.price != null && extra.price > 0)
    .map(({ row, extra }) => ({
      value: row.codeValue,
      label: `${row.koreanName || row.codeLabel || row.codeValue} (${Number(extra.price).toLocaleString('ko-KR')}원)`,
      price: extra.price
    }));
}

/**
 * 구성 항목에 심리검사(ASSESSMENT) 상품이 있으면 환불 기준 후보에서 제외한다.
 *
 * @param {Array<object>|null|undefined} items
 * @returns {boolean}
 */
function hasAssessmentCompositionItem(items) {
  if (!Array.isArray(items) || items.length === 0) {
    return false;
  }
  return items.some((item) => {
    if (!item || typeof item !== 'object') {
      return false;
    }
    return toCategoryOrNull(item.category || item.catalogCategory) === EXTRA_DATA_CATEGORY.ASSESSMENT;
  });
}

/**
 * 가장 최근 저장된 월 정액 패키지의 환불 기준 코드(신규 월 정액 기본값).
 *
 * @param {Array<object>} codeRows
 * @returns {string|null}
 */
export function findLatestMonthlyRefundBasisCode(codeRows) {
  if (!Array.isArray(codeRows)) {
    return null;
  }
  const monthly = codeRows
    .filter((row) => row && row.isActive !== false)
    .map((row) => ({ row, extra: parseExtraData(row.extraData) }))
    .filter(({ extra }) => extra.usageType === EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION)
    .filter(({ extra }) => extra.refundSingleSessionCode)
    .sort((a, b) => {
      const at = Date.parse(a.row.updatedAt || a.row.createdAt || 0);
      const bt = Date.parse(b.row.updatedAt || b.row.createdAt || 0);
      return bt - at;
    });
  return monthly.length > 0 ? monthly[0].extra.refundSingleSessionCode : null;
}

export function toPackageOption(commonCodeRow) {
  const extra = parseExtraData(commonCodeRow?.extraData);
  return {
    value: commonCodeRow?.codeValue,
    label: commonCodeRow?.koreanName || commonCodeRow?.codeLabel || commonCodeRow?.codeValue || '',
    sessions: extra.sessions,
    price: extra.price,
    remark: extra.remark,
    sortOrder: toNumberOrNull(commonCodeRow?.sortOrder),
    items: extra.items,
    discountRate: extra.discountRate,
    originalPrice: extra.originalPrice,
    usageType: extra.usageType || EXTRA_DATA_USAGE_TYPE.SESSION_PASS
  };
}

/**
 * 다중 패키지 문자열을 배열로 파싱 (Detailed View 용)
 * @param {string} packageName 
 * @returns {string[]}
 */
export function parseCombinedPackageName(packageName) {
  if (!packageName) return [];
  return packageName.split('+').map(p => p.trim()).filter(Boolean);
}

/**
 * 다중 패키지 문자열을 생성
 * @param {string[]} packageNames 
 * @returns {string}
 */
export function buildCombinedPackageName(packageNames) {
  if (!Array.isArray(packageNames) || packageNames.length === 0) return '';
  return packageNames.join(' + ');
}

/**
 * 다중 패키지명을 Compact View (첫 패키지 + N 뱃지) 형태로 렌더링
 * @param {string} packageName 
 * @returns {React.ReactNode|string}
 */
export function renderCompactPackageName(packageName) {
  if (!packageName) return '-';
  const parts = parseCombinedPackageName(packageName);
  if (parts.length <= 1) {
    return parts[0] || '-';
  }
  
  return (
    <span className="mg-v2-package-compact" style={{ display: 'inline-flex', alignItems: 'center', gap: 'var(--spacing-xs)', maxWidth: '100%' }}>
      <span className="mg-v2-package-compact__name" style={{
        display: 'inline-block',
        overflow: 'hidden',
        textOverflow: 'ellipsis',
        whiteSpace: 'nowrap',
        verticalAlign: 'middle',
        maxWidth: 'var(--grid-min-width-sm, 15ch)' // safeDisplay 원칙
      }} title={packageName}>
        {parts[0]}
      </span>
      <span className="mg-v2-badge mg-v2-badge--neutral" style={{ flexShrink: 0, padding: 'var(--spacing-xxs) var(--spacing-sm)', fontSize: 'var(--font-size-xs)', borderRadius: 'var(--border-radius-full)' }}>
        +{parts.length - 1}
      </span>
    </span>
  );
}

/**
 * 매핑/일정의 패키지 표시명 SSOT.
 * 추가 패키지 병합 시 BE가 산출한 displayPackageName('원상품 + 병합상품')을 우선 사용하고,
 * 없으면 원 packageName으로 폴백한다. (로직 입력용 packageName은 불변)
 *
 * @param {object|null|undefined} mapping
 * @returns {string} 표시용 패키지명 (없으면 '')
 */
export function resolveMappingPackageDisplayName(mapping) {
  if (mapping == null || typeof mapping !== 'object') {
    return '';
  }
  const display = toDisplayString(mapping.displayPackageName, '').trim();
  if (display) {
    return display;
  }
  return toDisplayString(mapping.packageName, '').trim();
}

/**
 * 일정 API 행/캘린더 extendedProps에서 패키지 표시 필드를 그대로 복사한다.
 * packageName(로직 입력)은 변경하지 않고, displayPackageName·mergedPackageNames만 전달한다.
 *
 * @param {object|null|undefined} source
 * @returns {{ packageName: string|null, displayPackageName: string|null, mergedPackageNames: string[] }}
 */
export function pickSchedulePackageFields(source) {
  if (source == null || typeof source !== 'object') {
    return {
      packageName: null,
      displayPackageName: null,
      mergedPackageNames: []
    };
  }
  return {
    packageName: source.packageName ?? null,
    displayPackageName: source.displayPackageName ?? null,
    mergedPackageNames: Array.isArray(source.mergedPackageNames)
      ? source.mergedPackageNames
      : []
  };
}
