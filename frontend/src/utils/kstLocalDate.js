/**
 * Asia/Seoul 달력 날짜(YYYY-MM-DD). UTC 자정 전후로 전날이 되는 브라우저 오차를 줄인다.
 *
 * @author CoreSolution
 * @since 2026-12-30
 */

const KST_OFFSET_MS = 9 * 60 * 60 * 1000;

/**
 * @param {Date} [date=new Date()]
 * @returns {string} YYYY-MM-DD (KST)
 */
export function formatKstLocalDateString(date = new Date()) {
  const kst = new Date(date.getTime() + KST_OFFSET_MS);
  const y = kst.getUTCFullYear();
  const m = String(kst.getUTCMonth() + 1).padStart(2, '0');
  const d = String(kst.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}