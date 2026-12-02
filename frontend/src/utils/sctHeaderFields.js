/**
 * SCT headerFieldsJson / demographic_fields 파서
 *
 * @author MindGarden
 * @since 2026-12-02
 */

/**
 * headerFieldsJson 을 표시용 {label, placeholder}[] 로 정규화.
 * - v4: [{"label":"...","placeholder":"..."}]
 * - v3: [[["센터명","..."],["실시 날짜","..."]], ...]
 *
 * @param {string|Array|null|undefined} raw
 * @returns {Array<{ label: string, placeholder: string }>}
 */
export function parseSctHeaderFields(raw) {
  let parsed = raw;
  if (typeof raw === 'string') {
    const trimmed = raw.trim();
    if (!trimmed) {
      return [];
    }
    try {
      parsed = JSON.parse(trimmed);
    } catch {
      return [];
    }
  }
  if (!Array.isArray(parsed) || parsed.length === 0) {
    return [];
  }
  // v4 demographic_fields
  if (parsed.every((row) => row && typeof row === 'object' && !Array.isArray(row) && 'label' in row)) {
    return parsed.map((row) => ({
      label: String(row.label || ''),
      placeholder: String(row.placeholder || '')
    })).filter((row) => row.label);
  }
  // v3 nested pairs
  const flat = [];
  parsed.forEach((row) => {
    if (!Array.isArray(row)) return;
    row.forEach((pair) => {
      if (Array.isArray(pair) && pair.length >= 1) {
        flat.push({
          label: String(pair[0] || ''),
          placeholder: String(pair[1] || '')
        });
      }
    });
  });
  return flat.filter((row) => row.label);
}
