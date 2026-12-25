/**
 * 내담자 쇼핑 API 호출 (StandardizedApi)
 *
 * @author MindGarden
 * @since 2026-05-19
 */

import StandardizedApi from '../utils/standardizedApi';
import { CLIENT_SHOP_API } from '../constants/clientShopApi';
import {
  normalizeShopCatalogCategory,
  SHOP_CHECKOUT_ERROR_COPY
} from '../constants/clientShopConstants';
import { ensurePublicShopTenantContext } from '../utils/ensurePublicShopTenantContext';
import {
  clearGuestShopCart,
  getGuestShopCartLines
} from '../utils/guestShopCart';
import { toDisplayString } from '../utils/safeDisplay';
import { pickShopEventFields } from '../utils/shopCatalogEventPricing';
import { API_CLIENT_MAPPINGS } from '../components/client/clientDashboard/constants';
import { isApiGetNullFailure, normalizeMappingsListPayload } from '../utils/apiResponseNormalize';
import { calculateClientSessionTotalsFromMappings } from '../utils/clientSessionTotals';
import { normalizePagedListPayload } from '../utils/pagedListPayload';

/**
 * StandardizedApi(apiGet)는 기본적으로 ApiResponse.data를 추출해 반환한다.
 * 배열·도메인 객체가 직접 오는 경우와 { success, data } 래퍼가 남는 경우를 모두 처리한다.
 *
 * @param {*} res
 * @returns {*|null}
 */
const unwrap = (res) => {
  if (res == null) {
    return null;
  }
  if (Array.isArray(res)) {
    return res;
  }
  if (typeof res !== 'object') {
    return null;
  }
  if ('success' in res) {
    return res.success ? res.data ?? null : null;
  }
  return res;
};

/**
 * @param {object} row
 * @returns {object}
 */
const mapCatalogRow = (row) => {
  if (!row || typeof row !== 'object') {
    return row;
  }
  const thumbnailUrl = toDisplayString(
    row.thumbnailUrl || row.heroImageUrl,
    ''
  );
  return {
    ...row,
    ...pickShopEventFields(row),
    catalogCategory: normalizeShopCatalogCategory(row.catalogCategory),
    thumbnailUrl: thumbnailUrl || null
  };
};

/**
 * 카탈로그 목록.
 * 로그인 내담자는 인증 catalog, 게스트는 공개 catalog.
 *
 * @param {{ authenticated?: boolean }} [options]
 * @returns {Promise<object[]>}
 */
export const fetchShopCatalog = async(options = {}) => {
  const authenticated = options.authenticated === true;
  if (!authenticated) {
    await ensurePublicShopTenantContext();
  }
  const path = authenticated ? CLIENT_SHOP_API.CATALOG : CLIENT_SHOP_API.PUBLIC_CATALOG;
  const res = await StandardizedApi.get(path);
  const data = unwrap(res);
  return Array.isArray(data) ? data.map(mapCatalogRow) : [];
};

export const fetchShopCart = async() => {
  const res = await StandardizedApi.get(CLIENT_SHOP_API.CART);
  return unwrap(res) || { lines: [], subtotalMinor: 0 };
};

export const replaceShopCart = async(lines) => {
  const res = await StandardizedApi.put(CLIENT_SHOP_API.CART, { lines });
  if (!res || !res.success) {
    throw new Error(res?.message || '장바구니 갱신에 실패했습니다.');
  }
};

export const fetchPointBalance = async() => {
  const res = await StandardizedApi.get(CLIENT_SHOP_API.POINTS_BALANCE);
  return unwrap(res) || { availableMinor: 0, heldMinor: 0 };
};

export const fetchPointLedger = async(limit = 20) => {
  const res = await StandardizedApi.get(CLIENT_SHOP_API.POINTS_LEDGER, { limit });
  const data = unwrap(res);
  return Array.isArray(data) ? data : [];
};

export const fetchShopOrders = async(page = 0, size = 10) => {
  const res = await StandardizedApi.get(CLIENT_SHOP_API.ORDERS, { page, size });
  const data = unwrap(res);
  // 배열·{content|items|data}·빈 객체 모두 normalize — silent [] 우회 금지
  return normalizePagedListPayload(data).items;
};

/**
 * @param {string} orderPublicId
 * @returns {Promise<object|null>}
 */
export const fetchShopOrder = async(orderPublicId) => {
  const res = await StandardizedApi.get(CLIENT_SHOP_API.orderDetail(orderPublicId));
  return unwrap(res);
};

/**
 * SKU 1건 조회 (PDP).
 * 로그인 내담자는 인증 catalog, 게스트는 공개 catalog.
 *
 * @param {string} skuCode
 * @param {{ authenticated?: boolean }} [options]
 * @returns {Promise<object|null>}
 */
export const fetchShopCatalogSku = async(skuCode, options = {}) => {
  if (!skuCode) {
    return null;
  }
  const authenticated = options.authenticated === true;
  if (!authenticated) {
    await ensurePublicShopTenantContext();
  }
  const path = authenticated
    ? CLIENT_SHOP_API.catalogSku(skuCode)
    : CLIENT_SHOP_API.publicCatalogSku(skuCode);
  const res = await StandardizedApi.get(path);
  const data = unwrap(res);
  return data ? mapCatalogRow(data) : null;
};

export const fetchConsultantMappings = async() => {
  const res = await StandardizedApi.get(CLIENT_SHOP_API.CONSULTANT_MAPPINGS);
  const data = unwrap(res);
  return Array.isArray(data) ? data : [];
};

/**
 * 내담자 남은 회기 합 (홈·회기 상세와 같은 매핑 SSOT). 불러오지 못하면 null.
 *
 * @param {number|string} clientId
 * @returns {Promise<number|null>}
 */
export const fetchClientRemainingSessions = async(clientId) => {
  if (clientId == null || clientId === '') {
    return null;
  }
  const raw = await StandardizedApi.get(API_CLIENT_MAPPINGS(clientId));
  if (isApiGetNullFailure(raw)) {
    return null;
  }
  return calculateClientSessionTotalsFromMappings(normalizeMappingsListPayload(raw)).remainingSessions;
};

/**
 * 실패 엔벨로프에서 비어 있지 않은 message를 꺼낸다.
 *
 * @param {*} res
 * @param {string} fallback
 * @returns {string}
 */
const failureMessage = (res, fallback) => {
  if (
    res
    && typeof res === 'object'
    && res.success === false
    && typeof res.message === 'string'
    && res.message.trim()
  ) {
    return res.message;
  }
  return fallback;
};

/**
 * @param {string} idempotencyKey
 * @param {number} pointsToRedeemMinor
 * @param {number|null|undefined} consultantClientMappingId
 * @param {Array<{ skuCode: string, quantity: number }>|null|undefined} [lines] 바로 구매 — 장바구니 대신 이 줄만 결제
 * @param {{ purchase?: boolean, usageRefund?: boolean, thirdParty?: boolean }|null|undefined} [consents]
 *        지정 상품 결제 필수 약관 3종. 없으면 본문에 넣지 않는다.
 */
export const postShopCheckout = async(
  idempotencyKey,
  pointsToRedeemMinor,
  consultantClientMappingId,
  lines,
  consents
) => {
  const body = {
    idempotencyKey,
    pointsToRedeemMinor
  };
  if (consents && typeof consents === 'object') {
    body.consentPurchase = Boolean(consents.purchase);
    body.consentUsageRefund = Boolean(consents.usageRefund);
    body.consentThirdParty = Boolean(consents.thirdParty);
  }
  if (consultantClientMappingId != null && consultantClientMappingId !== '') {
    body.consultantClientMappingId = Number(consultantClientMappingId);
  }
  if (Array.isArray(lines) && lines.length > 0) {
    body.lines = lines.map((l) => ({ skuCode: l.skuCode, quantity: Number(l.quantity) }));
  }
  const res = await StandardizedApi.post(CLIENT_SHOP_API.CHECKOUT, body);
  const data = unwrap(res);
  if (data == null || !data.orderPublicId) {
    throw new Error(failureMessage(res, '체크아웃에 실패했습니다.'));
  }
  return data;
};

export const prepareShopPayment = async(orderPublicId) => {
  const res = await StandardizedApi.post(CLIENT_SHOP_API.preparePayment(orderPublicId), {});
  const data = unwrap(res);
  if (
    data == null
    || !data.paymentId
    || !data.storeId
    || !data.channelKey
  ) {
    throw new Error(failureMessage(res, SHOP_CHECKOUT_ERROR_COPY.PREPARE_FAILED));
  }
  return data;
};

/**
 * PortOne SDK 성공 후 BE 결제 검증 (fail-closed: null / isValid !== true).
 *
 * @param {string} paymentId
 * @param {number} amount prepare에서 검증된 cashAmount
 * @returns {Promise<{ isValid: boolean, message?: string }>}
 */
export const verifyShopPayment = async(paymentId, amount) => {
  if (!paymentId || !String(paymentId).trim()) {
    throw new Error(SHOP_CHECKOUT_ERROR_COPY.VERIFY_FAILED);
  }
  if (amount == null || typeof amount === 'object' || !Number.isFinite(Number(amount))) {
    throw new Error(SHOP_CHECKOUT_ERROR_COPY.INVALID_CASH_AMOUNT);
  }
  const res = await StandardizedApi.post(
    CLIENT_SHOP_API.verifyPayment(String(paymentId).trim(), Number(amount)),
    {}
  );
  if (res == null) {
    throw new Error(SHOP_CHECKOUT_ERROR_COPY.SESSION_EXPIRED);
  }
  if (typeof res === 'object' && 'success' in res && res.success === false) {
    throw new Error(res.message || SHOP_CHECKOUT_ERROR_COPY.VERIFY_FAILED);
  }
  const data = unwrap(res);
  if (!data || data.isValid !== true) {
    const msg =
      data && typeof data.message === 'string' && data.message.trim()
        ? data.message.trim()
        : SHOP_CHECKOUT_ERROR_COPY.VERIFY_FAILED;
    throw new Error(msg);
  }
  return data;
};

/**
 * 결제 전 주문 취소 (CREATED / PENDING_PAYMENT).
 * PortOne 미기동 시 고아 미결제 주문 정리용.
 * Void 성공 시 data가 null이어도 엔벨로프 success 또는 unwrap(null)을 성공으로 본다.
 *
 * @param {string} orderPublicId
 * @returns {Promise<*>}
 */
export const cancelShopOrder = async(orderPublicId) => {
  if (!orderPublicId) {
    throw new Error('주문 번호가 없습니다.');
  }
  const res = await StandardizedApi.post(CLIENT_SHOP_API.cancelOrder(orderPublicId), {});
  if (res && typeof res === 'object' && 'success' in res && res.success === false) {
    throw new Error(failureMessage(res, '주문 취소에 실패했습니다.'));
  }
  return unwrap(res);
};

/**
 * 결제창 사용자 취소 — 미결제이고 PortOne 미승인일 때만 서버가 주문·결제 건을 CANCELLED 로 닫는다 (멱등).
 * PortOne 이 PAID 면 서버는 아무것도 바꾸지 않고 outcome=PAID 를 준다.
 *
 * @param {string} orderPublicId
 * @returns {Promise<{ outcome: string, orderStatus?: string, paymentId?: string|null,
 *   checkoutSource?: string, skuCodes?: string[] }>}
 */
export const cancelShopPaymentByUser = async(orderPublicId) => {
  if (!orderPublicId) {
    throw new Error('주문 번호가 없습니다.');
  }
  const res = await StandardizedApi.post(CLIENT_SHOP_API.userCancelPayment(orderPublicId), {});
  if (res && typeof res === 'object' && 'success' in res && res.success === false) {
    throw new Error(failureMessage(res, '결제 취소 처리에 실패했습니다.'));
  }
  const data = unwrap(res);
  if (!data || typeof data !== 'object' || !data.outcome) {
    throw new Error('결제 취소 처리에 실패했습니다.');
  }
  return data;
};

/**
 * PAID 주문 이행 재시도 (FAILED·retryable). 내담자: 성공 재이행 1회 소진(서버 플래그).
 * Anti double-tap 은 FE retrying + preventDoubleClick. FAILED+retryable 이면 버튼 재노출.
 *
 * @param {string} orderPublicId
 * @returns {Promise<object|null>}
 */
export const retryShopOrderFulfillment = async(orderPublicId) => {
  if (!orderPublicId) {
    throw new Error('주문 번호가 없습니다.');
  }
  const res = await StandardizedApi.post(CLIENT_SHOP_API.fulfillRetry(orderPublicId), {});
  if (res && typeof res === 'object' && 'success' in res && res.success === false) {
    throw new Error(failureMessage(res, '재이행에 실패했습니다.'));
  }
  return unwrap(res);
};

export const buildCartLinesPayload = (lines) =>
  (lines || []).map((l) => ({
    skuCode: l.skuCode,
    quantity: l.quantity
  }));

/**
 * 두 장바구니 라인을 skuCode 기준 합산(수량 0–99).
 *
 * @param {{ skuCode: string, quantity: number }[]} a
 * @param {{ skuCode: string, quantity: number }[]} b
 * @returns {{ skuCode: string, quantity: number }[]}
 */
export const mergeCartLines = (a, b) => {
  const next = (a || []).map((l) => ({
    skuCode: l.skuCode,
    quantity: l.quantity
  }));
  (b || []).forEach((line) => {
    if (!line?.skuCode) {
      return;
    }
    const idx = next.findIndex((l) => l.skuCode === line.skuCode);
    const addQty = Number(line.quantity);
    if (!Number.isFinite(addQty) || addQty <= 0) {
      return;
    }
    if (idx >= 0) {
      next[idx] = {
        skuCode: line.skuCode,
        quantity: Math.min(99, next[idx].quantity + Math.floor(addQty))
      };
    } else {
      next.push({
        skuCode: line.skuCode,
        quantity: Math.min(99, Math.floor(addQty))
      });
    }
  });
  return next.filter((l) => l.quantity > 0);
};

export const mergeCartLine = (currentLines, skuCode, delta) => {
  const next = (currentLines || []).map((l) => ({
    skuCode: l.skuCode,
    quantity: l.quantity
  }));
  const idx = next.findIndex((l) => l.skuCode === skuCode);
  if (idx >= 0) {
    const qty = Math.max(0, Math.min(99, next[idx].quantity + delta));
    if (qty === 0) {
      next.splice(idx, 1);
    } else {
      next[idx] = { skuCode, quantity: qty };
    }
  } else if (delta > 0) {
    next.push({ skuCode, quantity: Math.min(99, delta) });
  }
  return next;
};

/**
 * 게스트 localStorage 카트를 서버 카트에 합친 뒤 게스트 저장소를 비운다(멱등).
 *
 * @returns {Promise<{ merged: boolean, lines: { skuCode: string, quantity: number }[] }>}
 */
export const mergeGuestShopCartIntoServer = async() => {
  const guestLines = getGuestShopCartLines();
  if (!guestLines.length) {
    return { merged: false, lines: [] };
  }
  const cart = await fetchShopCart();
  const merged = mergeCartLines(cart.lines, guestLines);
  await replaceShopCart(merged);
  clearGuestShopCart();
  return { merged: true, lines: merged };
};
