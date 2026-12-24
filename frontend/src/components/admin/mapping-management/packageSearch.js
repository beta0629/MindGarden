/**
 * 패키지 옵션 검색 유틸 — 패키지명(label) 부분 일치
 *
 * @author CoreSolution
 * @since 2026-12-24
 */

const normalizeSearchText = (value) => String(value ?? '').trim().toLowerCase();

/**
 * @param {Array<{label: string}>} packages 패키지 옵션 목록
 * @param {string} query 검색어 (앞뒤 공백·대소문자 무시)
 * @returns {Array<{label: string}>} 검색어가 비어 있으면 원본 목록
 */
export const filterPackagesByName = (packages, query) => {
  const normalizedQuery = normalizeSearchText(query);
  if (!normalizedQuery) {
    return packages;
  }
  return packages.filter((pkg) => normalizeSearchText(pkg.label).includes(normalizedQuery));
};
