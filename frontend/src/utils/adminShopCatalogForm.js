/**
 * 어드민 Shop 카탈로그 SKU 폼 매핑 (목록·에디터 공유)
 *
 * @author CoreSolution
 * @since 2026-05-19
 */

import {
  ADMIN_SHOP_CONSULTANT_LIST_ROLE,
  ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE,
  ADMIN_SHOP_DESCRIPTION_MAX_LENGTH,
  ADMIN_SHOP_FIELD_CODE_GROUP,
  ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE,
  ADMIN_SHOP_SKU_ASSESSMENT_SESSION_COUNT_REQUIRED_MESSAGE,
  ADMIN_SHOP_SKU_SESSION_COUNT_REQUIRED_MESSAGE
} from '../constants/adminShopCatalog';
import { SHOP_CATALOG_CATEGORY } from '../constants/clientShopConstants';
import { SHOP_EVENT_DISCOUNT_TYPE } from '../constants/shopCatalogEventPricingConstants';
import { toDisplayString } from './safeDisplay';
import { normalizeShopEventDiscountType, validateShopEventPrice } from './shopCatalogEventPricing';
import {
  isValidShopSessionCount,
  minShopSessionCountForCategory,
  normalizeShopSessionCount,
  resolveShopPackageType
} from './shopSessionCount';

export const ADMIN_SHOP_SKU_TITLE_MAX = 200;

/**
 * @param {string} [catalogCategory] 회기수 기본값 기준 — 검사 0, 상담 1
 */
export const emptyAdminShopCatalogForm = (catalogCategory = SHOP_CATALOG_CATEGORY.CONSULTATION) => ({
  title: '',
  descriptionText: '',
  unitPriceMinor: '',
  currency: 'KRW',
  catalogCategory: catalogCategory === SHOP_CATALOG_CATEGORY.ASSESSMENT
    ? SHOP_CATALOG_CATEGORY.ASSESSMENT
    : SHOP_CATALOG_CATEGORY.CONSULTATION,
  catalogVisible: true,
  active: true,
  sortOrder: '0',
  thumbnailUrl: '',
  skuCode: '',
  sessionCount: String(minShopSessionCountForCategory(catalogCategory)),
  fieldCode: '',
  consultantId: '',
  eventOnly: false,
  sessionMinutes: ''
});

/**
 * @param {object|null|undefined} row
 * @returns {ReturnType<typeof emptyAdminShopCatalogForm>}
 */
export function mapAdminShopCatalogRowToForm(row) {
  if (!row || typeof row !== 'object') {
    return emptyAdminShopCatalogForm();
  }
  const categoryRaw = toDisplayString(row.catalogCategory, '').toUpperCase();
  const catalogCategory =
    categoryRaw === SHOP_CATALOG_CATEGORY.ASSESSMENT
      ? SHOP_CATALOG_CATEGORY.ASSESSMENT
      : SHOP_CATALOG_CATEGORY.CONSULTATION;
  return {
    skuCode: toDisplayString(row.skuCode, ''),
    title: toDisplayString(row.title, ''),
    descriptionText: toDisplayString(row.descriptionText, ''),
    unitPriceMinor: row.unitPriceMinor != null ? String(row.unitPriceMinor) : '',
    currency: toDisplayString(row.currency, 'KRW'),
    catalogCategory,
    catalogVisible: row.catalogVisible !== false,
    active: row.active !== false,
    sortOrder: row.sortOrder != null ? String(row.sortOrder) : '0',
    thumbnailUrl: toDisplayString(row.thumbnailUrl || row.heroImageUrl, ''),
    sessionCount: String(normalizeShopSessionCount(row.sessionCount, catalogCategory)),
    fieldCode: toDisplayString(row.fieldCode, ''),
    consultantId: row.consultantId != null ? String(row.consultantId) : '',
    eventOnly: row.eventOnly === true,
    sessionMinutes: row.sessionMinutes != null ? String(row.sessionMinutes) : ''
  };
}

/**
 * 회기수 검증 — 심리 검사 0 이상, 상담·미지정 1 이상.
 *
 * @param {ReturnType<typeof emptyAdminShopCatalogForm>} form
 * @returns {{ valid: boolean, message?: string, sessionCount?: number }}
 */
export function validateAdminShopCatalogSessionCount(form) {
  const isAssessment = toDisplayString(form?.catalogCategory, '').trim().toUpperCase()
    === SHOP_CATALOG_CATEGORY.ASSESSMENT;
  const message = isAssessment
    ? ADMIN_SHOP_SKU_ASSESSMENT_SESSION_COUNT_REQUIRED_MESSAGE
    : ADMIN_SHOP_SKU_SESSION_COUNT_REQUIRED_MESSAGE;
  const raw = String(form?.sessionCount ?? '').trim();
  if (!/^\d+$/.test(raw)) {
    return { valid: false, message };
  }
  const sessionCount = Number.parseInt(raw, 10);
  if (!isValidShopSessionCount(form?.catalogCategory, sessionCount)) {
    return { valid: false, message };
  }
  return { valid: true, sessionCount };
}

/**
 * 상담 분야(SPECIALTY) 또는 검사 종류(ASSESSMENT_TYPE) 공통코드 그룹.
 *
 * @param {string|null|undefined} catalogCategory
 * @returns {string}
 */
export function resolveAdminShopFieldCodeGroup(catalogCategory) {
  if (catalogCategory === SHOP_CATALOG_CATEGORY.ASSESSMENT) {
    return ADMIN_SHOP_FIELD_CODE_GROUP.ASSESSMENT;
  }
  return ADMIN_SHOP_FIELD_CODE_GROUP.CONSULTATION;
}

/**
 * 분야·검사 종류 검증.
 * ASSESSMENT 는 blank 허용(null). CONSULTATION(및 그 외)은 필수.
 *
 * @param {object|null|undefined} form
 * @returns {{ valid: boolean, message?: string, fieldCode?: string|null }}
 */
export function validateAdminShopCatalogFieldCode(form) {
  const fieldCode = toDisplayString(form?.fieldCode, '').trim();
  const categoryRaw = toDisplayString(form?.catalogCategory, '').toUpperCase();
  if (!fieldCode) {
    if (categoryRaw === SHOP_CATALOG_CATEGORY.ASSESSMENT) {
      return { valid: true, fieldCode: null };
    }
    return { valid: false, message: ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE };
  }
  return { valid: true, fieldCode };
}

/**
 * 상품 코드 저장 후 패키지 요금 SKU content PUT(findOrCreateLinked) 동기화 여부.
 * packageCode 가 있으면 항상 true — 몰 입력이 비어 있어도 카테고리·SKU 생성/동기화가 필요하다.
 *
 * @param {string|null|undefined} packageCode
 * @returns {boolean}
 */
export function shouldSyncAdminShopPackageContent(packageCode) {
  return Boolean(toDisplayString(packageCode, '').trim());
}

/**
 * CONSULTATION 은 상담사 users.id 가 필수다. ASSESSMENT 는 저장하지 않는다.
 *
 * @param {object|null|undefined} form
 * @returns {{ valid: boolean, message?: string, consultantId: number|null }}
 */
export function validateAdminShopCatalogConsultant(form) {
  const categoryRaw = toDisplayString(form?.catalogCategory, '').toUpperCase();
  if (categoryRaw === SHOP_CATALOG_CATEGORY.ASSESSMENT) {
    return { valid: true, consultantId: null };
  }
  const raw = toDisplayString(form?.consultantId, '').trim();
  const consultantId = Number.parseInt(raw, 10);
  if (!Number.isFinite(consultantId) || consultantId <= 0) {
    return { valid: false, message: ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE, consultantId: null };
  }
  return { valid: true, consultantId };
}

/**
 * with-stats 행은 `{ consultant: { id, name, role } }` 중첩이다.
 * 평탄한 `{ id, name }` 도 그대로 받는다.
 *
 * @param {object|null|undefined} row
 * @returns {object|null}
 */
function resolveTenantConsultantSelectSource(row) {
  if (!row || typeof row !== 'object') {
    return null;
  }
  const nested = row.consultant;
  if (nested && typeof nested === 'object') {
    return nested;
  }
  return row;
}

/**
 * 테넌트 상담사 목록(with-stats)을 셀렉트 옵션으로 만든다.
 * 이름 문자열은 저장하지 않고 표시에만 쓴다. 저장 값은 users.id.
 *
 * @param {Array<object>|null|undefined} rows
 * @returns {Array<{ id: string, label: string }>}
 */
export function mapTenantConsultantSelectOptions(rows) {
  const options = [];
  const seen = new Set();
  (Array.isArray(rows) ? rows : []).forEach((row) => {
    const source = resolveTenantConsultantSelectSource(row);
    if (!source || source.isDeleted === true || source.isActive === false) {
      return;
    }
    const role = toDisplayString(source.role, '').trim().toUpperCase();
    if (role && role !== ADMIN_SHOP_CONSULTANT_LIST_ROLE) {
      return;
    }
    const idNumber = Number(source.id);
    if (!Number.isFinite(idNumber) || idNumber <= 0) {
      return;
    }
    const id = String(idNumber);
    if (seen.has(id)) {
      return;
    }
    const label = toDisplayString(source.name, '').trim()
      || toDisplayString(source.email, '').trim();
    if (!label) {
      return;
    }
    seen.add(id);
    options.push({ id, label });
  });
  return options;
}

/**
 * @param {ReturnType<typeof emptyAdminShopCatalogForm>} form
 * @returns {object}
 * @throws {Error} sessionCount가 유효하지 않으면 fail-closed
 */
export function buildAdminShopCatalogUpsertBody(form) {
  const price = Number.parseInt(String(form.unitPriceMinor).replace(/\D/g, ''), 10);
  const sortOrder = Number.parseInt(String(form.sortOrder), 10);
  const sessionParsed = validateAdminShopCatalogSessionCount(form);
  if (!sessionParsed.valid) {
    throw new Error(sessionParsed.message);
  }
  const fieldParsed = validateAdminShopCatalogFieldCode(form);
  if (!fieldParsed.valid) {
    throw new Error(fieldParsed.message || ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE);
  }
  const consultantParsed = validateAdminShopCatalogConsultant(form);
  if (!consultantParsed.valid) {
    throw new Error(consultantParsed.message || ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE);
  }
  const eventFlags = parseAdminShopSkuEventFlags(form);
  if (!eventFlags.valid) {
    throw new Error(eventFlags.message);
  }
  return {
    title: form.title.trim(),
    descriptionText: form.descriptionText.trim() || null,
    unitPriceMinor: Number.isFinite(price) ? price : 0,
    currency: (form.currency || 'KRW').trim().toUpperCase(),
    catalogCategory: form.catalogCategory || SHOP_CATALOG_CATEGORY.CONSULTATION,
    catalogVisible: Boolean(form.catalogVisible),
    active: Boolean(form.active),
    sortOrder: Number.isFinite(sortOrder) ? sortOrder : 0,
    sessionCount: sessionParsed.sessionCount,
    fieldCode: fieldParsed.fieldCode,
    consultantId: consultantParsed.consultantId,
    eventOnly: eventFlags.eventOnly,
    sessionMinutes: eventFlags.sessionMinutes
  };
}

/**
 * @param {number|string|null|undefined} sessionCount
 * @returns {string}
 */
export function formatAdminShopPackageTypeLabel(sessionCount) {
  return resolveShopPackageType(sessionCount);
}

/**
 * 패키지 요금 행 → 내용 편집 폼. 이름·단가·회기는 표시용이다.
 *
 * @param {object|null|undefined} row
 * @returns {object}
 */
export function mapAdminShopPackageFeeToForm(row) {
  if (!row || typeof row !== 'object') {
    return {
      packageCode: '',
      packageName: '',
      unitPriceMinor: null,
      sessionCount: null,
      priceReady: false,
      descriptionText: '',
      catalogVisible: false,
      sortOrder: '0',
      thumbnailUrl: '',
      skuId: null,
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      fieldCode: '',
      consultantId: '',
      validityMonths: null,
      eventOnly: false,
      sessionMinutes: ''
    };
  }
  const categoryRaw = toDisplayString(row.catalogCategory, '').toUpperCase();
  const catalogCategory =
    categoryRaw === SHOP_CATALOG_CATEGORY.ASSESSMENT
      ? SHOP_CATALOG_CATEGORY.ASSESSMENT
      : SHOP_CATALOG_CATEGORY.CONSULTATION;
  return {
    packageCode: toDisplayString(row.packageCode, ''),
    packageName: toDisplayString(row.packageName, ''),
    unitPriceMinor: row.unitPriceMinor != null ? Number(row.unitPriceMinor) : null,
    sessionCount: row.sessionCount != null ? Number(row.sessionCount) : null,
    priceReady: row.priceReady === true,
    descriptionText: toDisplayString(row.descriptionText, ''),
    catalogVisible: row.catalogVisible === true,
    sortOrder: row.sortOrder != null ? String(row.sortOrder) : '0',
    thumbnailUrl: toDisplayString(row.thumbnailUrl, ''),
    skuId: row.skuId != null ? row.skuId : null,
    catalogCategory,
    fieldCode: toDisplayString(row.fieldCode, ''),
    consultantId: catalogCategory === SHOP_CATALOG_CATEGORY.ASSESSMENT || row.consultantId == null
      ? ''
      : String(row.consultantId),
    validityMonths: row.validityMonths != null ? Number(row.validityMonths) : null,
    eventOnly: row.eventOnly === true,
    sessionMinutes: row.sessionMinutes != null ? String(row.sessionMinutes) : ''
  };
}

/**
 * 온라인 상품 내용 저장 본문. 상품명·단가·회기는 포함하지 않는다.
 * 구분과 분야 코드는 포함한다.
 *
 * @param {object} form
 * @returns {{ descriptionText: string|null, catalogVisible: boolean, sortOrder: number, catalogCategory: string, fieldCode: string, consultantId: number|null }}
 * @throws {Error} 분야 코드 또는 상담 상품의 상담사가 없으면 fail-closed
 */
/**
 * 사용 기한(개월). 빈 값 = 기한 없음(null). 서버 PUT 은 이 값으로 덮어쓴다.
 *
 * @param {string|number|null|undefined} raw
 * @returns {number|null}
 */
export function parseAdminShopValidityMonths(raw) {
  const text = toDisplayString(raw, '').trim();
  if (!/^\d+$/.test(text)) {
    return null;
  }
  const months = Number.parseInt(text, 10);
  return months >= 1 ? months : null;
}

/**
 * SKU 단위 이벤트 전용·회기 분 파싱·검증.
 *
 * @param {object|null|undefined} form
 * @returns {{ valid: boolean, message?: string, eventOnly: boolean, sessionMinutes: number|null }}
 */
export function parseAdminShopSkuEventFlags(form) {
  const eventOnly = form?.eventOnly === true;
  const sessionMinutesRaw = toDisplayString(form?.sessionMinutes, '').trim();
  let sessionMinutes = null;
  if (sessionMinutesRaw !== '') {
    if (!/^\d+$/.test(sessionMinutesRaw)) {
      return {
        valid: false,
        message: '회기 분은 0 이상의 정수로 입력해 주세요.',
        eventOnly: false,
        sessionMinutes: null
      };
    }
    sessionMinutes = Number.parseInt(sessionMinutesRaw, 10);
  }
  return {
    valid: true,
    eventOnly,
    sessionMinutes
  };
}

/**
 * 금액·율 입력 문자열 → 정수. 쉼표·공백은 무시, 빈 값은 null, 숫자 외 문자가 있으면 NaN.
 *
 * @param {unknown} raw
 * @returns {number|null}
 */
export function parseAdminShopIntegerInput(raw) {
  const text = toDisplayString(raw, '').replace(/[,\s]/g, '');
  if (text === '') {
    return null;
  }
  return /^\d+$/.test(text) ? Number.parseInt(text, 10) : Number.NaN;
}

/**
 * 이벤트 가격 기간 폼 검증(시작≤종료 + 유형별 할인 규칙, 적용가 0 &lt; 결과 &lt; 정상가).
 *
 * @param {object|null|undefined} form discountType·eventPriceMinor·discountValue·startDate·endDate
 * @param {number|null|undefined} unitPriceMinor 정상 가격(패키지 최종 판매가)
 * @returns {{ valid: boolean, message?: string, discountType: string, eventPriceMinor: number|null, discountValue: number|null, startDate: string|null, endDate: string|null }}
 */
export function parseAdminShopEventPricePeriod(form, unitPriceMinor) {
  const startDate = toDisplayString(form?.startDate, '').trim() || null;
  const endDate = toDisplayString(form?.endDate, '').trim() || null;
  const discountType = normalizeShopEventDiscountType(form?.discountType);
  const invalid = (message) => ({
    valid: false,
    message,
    discountType,
    eventPriceMinor: null,
    discountValue: null,
    startDate: null,
    endDate: null
  });
  if (!startDate || !endDate) {
    return invalid('이벤트 시작일과 종료일이 모두 필요합니다.');
  }
  if (startDate > endDate) {
    return invalid('이벤트 시작일은 종료일보다 늦을 수 없습니다.');
  }
  const priced = validateShopEventPrice({
    discountType,
    eventPriceMinor: parseAdminShopIntegerInput(form?.eventPriceMinor),
    discountValue: parseAdminShopIntegerInput(form?.discountValue)
  }, unitPriceMinor);
  if (!priced.valid) {
    return invalid(priced.message);
  }
  return {
    valid: true,
    discountType: priced.discountType,
    eventPriceMinor: priced.eventPriceMinor,
    discountValue: priced.discountValue,
    startDate,
    endDate
  };
}

/**
 * 이벤트 가격 저장 API body.
 *
 * @param {{ discountType: string, eventPriceMinor: number|null, discountValue: number|null, startDate: string|null, endDate: string|null }} parsed
 *   {@link parseAdminShopEventPricePeriod} 성공 결과
 * @returns {{ discountType: string, eventPriceMinor: number|null, discountValue: number|null, startDate: string|null, endDate: string|null }}
 */
export function buildAdminShopEventPriceBody(parsed) {
  return {
    discountType: parsed.discountType,
    eventPriceMinor: parsed.discountType === SHOP_EVENT_DISCOUNT_TYPE.FIXED ? parsed.eventPriceMinor : null,
    discountValue: parsed.discountValue,
    startDate: parsed.startDate,
    endDate: parsed.endDate
  };
}

export function buildAdminShopPackageContentBody(form) {
  const categoryRaw = toDisplayString(form?.catalogCategory, '').toUpperCase();
  const catalogCategory =
    categoryRaw === SHOP_CATALOG_CATEGORY.ASSESSMENT
      ? SHOP_CATALOG_CATEGORY.ASSESSMENT
      : SHOP_CATALOG_CATEGORY.CONSULTATION;
  const fieldParsed = validateAdminShopCatalogFieldCode({
    ...form,
    catalogCategory
  });
  if (!fieldParsed.valid) {
    throw new Error(fieldParsed.message || ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE);
  }
  const consultantParsed = validateAdminShopCatalogConsultant({
    ...form,
    catalogCategory
  });
  if (!consultantParsed.valid) {
    throw new Error(consultantParsed.message || ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE);
  }
  const sortOrder = Number.parseInt(String(form?.sortOrder ?? ''), 10);
  const description = String(form?.descriptionText ?? '').trim();
  const eventFlags = parseAdminShopSkuEventFlags(form);
  if (!eventFlags.valid) {
    throw new Error(eventFlags.message);
  }
  return {
    descriptionText: description
      ? description.slice(0, ADMIN_SHOP_DESCRIPTION_MAX_LENGTH)
      : null,
    catalogVisible: form?.catalogVisible === true,
    sortOrder: Number.isFinite(sortOrder) && sortOrder >= 0 ? sortOrder : 0,
    catalogCategory,
    fieldCode: fieldParsed.fieldCode,
    consultantId: consultantParsed.consultantId,
    validityMonths: parseAdminShopValidityMonths(form?.validityMonths),
    eventOnly: eventFlags.eventOnly,
    sessionMinutes: eventFlags.sessionMinutes
  };
}
