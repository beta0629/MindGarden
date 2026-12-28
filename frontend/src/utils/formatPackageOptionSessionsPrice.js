/**
 * 패키지 선택 옵션 메타 포맷 SSOT.
 * MappingCreationModal 기존 표시와 동일: `회`(회기 아님), `toLocaleString()`.
 *
 * @author CoreSolution
 * @since 2026-12-28
 */

const FALLBACK_COUNT = 0;

/**
 * @param {unknown} value
 * @returns {number}
 */
const toFiniteCount = (value) => {
  if (value == null || value === '') {
    return FALLBACK_COUNT;
  }
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : FALLBACK_COUNT;
};

/**
 * 패키지 옵션 메타 문구.
 * @param {unknown} sessions
 * @param {unknown} price
 * @returns {string} 예: `(5회, 300,000원)`
 */
export function formatPackageOptionSessionsPrice(sessions, price) {
  const sessionCount = toFiniteCount(sessions);
  const amount = toFiniteCount(price);
  return `(${sessionCount}회, ${amount.toLocaleString()}원)`;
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
