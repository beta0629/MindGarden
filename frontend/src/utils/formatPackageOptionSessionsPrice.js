/**
 * 패키지 선택 옵션 메타 포맷 SSOT.
 * MappingCreationModal 기존 표시와 동일: `회`(회기 아님), `toLocaleString()`.
 * null/빈값을 0으로 바꾸지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-28
 */

import { PACKAGE_USAGE_TYPE_LABELS } from '../constants/monthlySubscription';
import { isMonthlySubscription } from './monthlySubscription';

/**
 * 가격 표시. toLocaleString이 있으면 사용한다. null/undefined는 그대로 둔다.
 * @param {unknown} price
 * @returns {unknown}
 */
const formatPriceDisplay = (price) => {
  if (price != null && typeof price.toLocaleString === 'function') {
    return price.toLocaleString();
  }
  return price;
};

/**
 * 패키지 옵션 메타 문구. 월 정액은 회기 수가 배정할 때 정해지므로 이용 방식을 보여 준다.
 * @param {unknown} sessions
 * @param {unknown} price
 * @param {string|null} [usageType]
 * @returns {string} 예: `(5회, 300,000원)`, `(월 정액, 320,000원)`
 */
export function formatPackageOptionSessionsPrice(sessions, price, usageType = null) {
  const amount = isMonthlySubscription({ usageType })
    ? PACKAGE_USAGE_TYPE_LABELS[usageType]
    : `${sessions}회`;
  return `(${amount}, ${formatPriceDisplay(price)}원)`;
}

/**
 * 패키지 옵션 전체 문구 (title / aria-label).
 * @param {unknown} name
 * @param {unknown} sessions
 * @param {unknown} price
 * @returns {string} 예: `표준 패키지 (5회, 300,000원)`
 */
export function formatPackageOptionFullLabel(name, sessions, price) {
  const displayName = name == null ? '' : String(name);
  const meta = formatPackageOptionSessionsPrice(sessions, price);
  return displayName ? `${displayName} ${meta}` : meta;
}
