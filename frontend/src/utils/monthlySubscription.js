/**
 * 월 정액 표시 헬퍼. 종료일·회기 수는 계산하지 않고 서버 값을 그대로 보여 준다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import {
  CONSULTATION_WEEKDAY_OPTIONS,
  DEFERRING_SESSION_PASS_STATUS,
  MONTHLY_SUBSCRIPTION_UI,
  PACKAGE_USAGE_TYPE
} from '../constants/monthlySubscription';

const ISO_DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;
const ISO_SUNDAY = 7;

/**
 * @param {{ usageType?: string|null }|null|undefined} source 매핑 또는 패키지 옵션
 * @returns {boolean}
 */
export function isMonthlySubscription(source) {
  return source?.usageType === PACKAGE_USAGE_TYPE.MONTHLY_SUBSCRIPTION;
}

/**
 * 환불 확인 문구. 금액과 회기 수는 서버가 계산한 값이다.
 *
 * @param {{ clientName?: string }} mapping 매핑
 * @param {{ refundSessions: number, refundAmount: number }} preview 서버 환불 미리보기
 * @param {string} reason 환불 사유
 * @returns {string}
 */
export function buildMonthlyRefundConfirmMessage(mapping, preview, reason) {
  return [
    `${mapping.clientName}님의 월 정액을 환불 처리하시겠습니까?`,
    '',
    `환불 회기: 남은 ${preview.refundSessions}회 전체`,
    `환불 금액: ${preview.refundAmount.toLocaleString()}원`,
    `환불 사유: ${reason}`,
    '',
    '이 작업은 되돌릴 수 없습니다.'
  ].join('\n');
}

/**
 * 날짜의 ISO 요일. 상담 요일 기본값(시작일의 요일)에 쓴다.
 *
 * @param {string|null|undefined} isoDate YYYY-MM-DD
 * @returns {number|null} 1=월 .. 7=일. 날짜가 아니면 null
 */
export function isoWeekdayOf(isoDate) {
  const match = ISO_DATE_PATTERN.exec(isoDate || '');
  if (!match) {
    return null;
  }
  const [, year, month, day] = match.map(Number);
  return new Date(year, month - 1, day).getDay() || ISO_SUNDAY;
}

/**
 * @param {number|string|null|undefined} weekday ISO 요일
 * @returns {string} 월~일. 값이 없으면 빈 문자열
 */
export function formatConsultationWeekday(weekday) {
  return CONSULTATION_WEEKDAY_OPTIONS.find((option) => option.value === Number(weekday))?.label ?? '';
}

/**
 * @param {{ deferredStart?: boolean }|null|undefined} preview 서버 미리보기
 * @returns {boolean} 회기권을 다 쓴 뒤 시작하는 배정이면 true
 */
export function isDeferredStartPreview(preview) {
  return preview?.deferredStart === true;
}

/**
 * 회기권을 다 쓴 뒤 시작하는 대기 월 정액 배정인지. BE isUsagePeriodDeferred 와 같이 상담 요일만 있고 기간이 없다.
 *
 * @param {object|null|undefined} mapping 배정
 * @returns {boolean}
 */
export function isDeferredMonthlyMapping(mapping) {
  return isMonthlySubscription(mapping) && !mapping.usagePeriodStart && !mapping.usagePeriodEnd
    && mapping.consultationWeekday != null;
}

/**
 * @param {{ usageType?: string, usagePeriodStart?: string|null, usagePeriodEnd?: string|null,
 *   consultationWeekday?: number|null, deferredStart?: boolean,
 *   remainingSessionPassSessions?: number }|null|undefined} source
 * @returns {string} 「시작일 ~ 종료일」. 회기 소진 대기면 대기 안내, 둘 중 하나라도 없으면 빈 문자열
 */
export function formatUsagePeriod(source) {
  const { usagePeriodStart: start, usagePeriodEnd: end } = source || {};
  if (start && end) {
    return `${start} ~ ${end}`;
  }
  if (isDeferredStartPreview(source)) {
    const remaining = Number(source.remainingSessionPassSessions) || 0;
    return `${MONTHLY_SUBSCRIPTION_UI.DEFERRED_START_PREFIX}${remaining}${MONTHLY_SUBSCRIPTION_UI.DEFERRED_START_SUFFIX}`;
  }
  return isDeferredMonthlyMapping(source) ? MONTHLY_SUBSCRIPTION_UI.DEFERRED_PERIOD_LABEL : '';
}

/**
 * 내담자에게 남은 회기권이 있어 보이는지. 서버에 대기 여부를 물어볼지만 정하고, 판정과 회기 수는 서버 값을 쓴다.
 *
 * @param {Array<object>} mappings 배정 목록
 * @param {number|null|undefined} clientId 내담자 ID
 * @returns {boolean}
 */
export function hasRemainingSessionPass(mappings, clientId) {
  if (clientId == null || !Array.isArray(mappings)) {
    return false;
  }
  return mappings.some((m) => (m.clientId ?? m.client?.id) === clientId
    && m.status === DEFERRING_SESSION_PASS_STATUS
    && !isMonthlySubscription(m)
    && Number(m.remainingSessions) > 0);
}

/**
 * 환불 완료 배정 여부. paymentStatus 저장값을 본다(화면에서 재계산하지 않음).
 *
 * @param {{ paymentStatus?: string|null }|null|undefined} mapping
 * @returns {boolean}
 */
export function isMappingRefundCompleted(mapping) {
  return String(mapping?.paymentStatus || '').toUpperCase() === 'REFUNDED';
}

/**
 * amount-info 가 내려 준 저장된 환불액을 읽는다. 화면에서 다시 계산하지 않는다.
 * 저장 출처가 없거나 0 이하면 null(화면에서 금액을 숨김).
 *
 * @param {{ refundedAmount?: number|string|null }|null|undefined} amountInfo
 * @returns {number|null}
 */
export function resolveStoredRefundAmount(amountInfo) {
  if (amountInfo == null || amountInfo.refundedAmount == null || amountInfo.refundedAmount === '') {
    return null;
  }
  const value = Number(amountInfo.refundedAmount);
  return Number.isFinite(value) && value > 0 ? value : null;
}
