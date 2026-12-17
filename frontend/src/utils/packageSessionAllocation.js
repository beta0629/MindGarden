/**
 * 패키지 회기 배분 산식 — BE {@code PackageSessionAllocationRules} 와 같은 규칙.
 * 나머지는 먼저 고른 상담사(목록 앞)부터 1회씩.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */

const toInt = (value) => {
  const n = Number(value);
  return Number.isFinite(n) ? Math.trunc(n) : 0;
};

/**
 * @param {number} remaining 남은 회기
 * @param {number} count 상담사 수
 * @returns {number[]}
 */
export const evenSplit = (remaining, count) => {
  const n = toInt(count);
  if (n <= 0) {
    return [];
  }
  const total = Math.max(0, toInt(remaining));
  const base = Math.floor(total / n);
  const extra = total % n;
  return Array.from({ length: n }, (_, i) => base + (i < extra ? 1 : 0));
};

export const sumSessions = (rows) => (Array.isArray(rows) ? rows : [])
  .reduce((acc, row) => acc + toInt(row?.sessions), 0);

export const isSumValid = (rows, remaining) => sumSessions(rows) === toInt(remaining);

/**
 * 행 index 의 드롭다운 선택지: 0..(남은 회기 − 다른 상담사 배분 합).
 *
 * @returns {number[]}
 */
export const sessionOptionsFor = (rows, index, remaining) => {
  const list = Array.isArray(rows) ? rows : [];
  const others = list.reduce((acc, row, i) => (i === index ? acc : acc + toInt(row?.sessions)), 0);
  const max = Math.max(0, toInt(remaining) - others);
  return Array.from({ length: max + 1 }, (_, i) => i);
};

/** 행 목록을 균등 분배로 다시 채운다 (순서 유지). */
export const resplitRows = (rows, remaining) => {
  const list = Array.isArray(rows) ? rows : [];
  const split = evenSplit(remaining, list.length);
  return list.map((row, i) => ({ ...row, sessions: split[i] }));
};

/**
 * GET 응답 → 초기 행. 배분 전이면 원 상담사에 남은 회기 전부.
 * 저장된 배분은 상담사별 남은 몫으로 채우고, 합이 남은 회기와 다르면 균등 재분배한다.
 */
export const buildInitialRows = (response) => {
  const remaining = toInt(response?.remainingSessions);
  const items = Array.isArray(response?.allocations) ? response.allocations : [];
  const rows = items
    .filter((item) => item?.consultantId != null)
    .map((item) => ({
      consultantId: String(item.consultantId),
      consultantName: item.consultantName ?? '',
      original: Boolean(item.originalConsultant),
      sessions: response?.allocated ? toInt(item.remainingSessions) : remaining,
      usedSessions: toInt(item.usedSessions),
      saved: Boolean(response?.allocated)
    }));
  if (rows.length === 0 && response?.consultantId != null) {
    rows.push({
      consultantId: String(response.consultantId),
      consultantName: response.consultantName ?? '',
      original: true,
      sessions: remaining,
      usedSessions: 0,
      saved: false
    });
  }
  return isSumValid(rows, remaining) ? rows : resplitRows(rows, remaining);
};

/** 상담사 추가 → 균등 재분배. 이미 있으면 그대로. */
export const addConsultantRow = (rows, consultant, remaining) => {
  const list = Array.isArray(rows) ? rows : [];
  const id = consultant?.value != null ? String(consultant.value) : null;
  if (!id || list.some((row) => row.consultantId === id)) {
    return list;
  }
  return resplitRows([
    ...list,
    {
      consultantId: id,
      consultantName: consultant.label ?? '',
      original: false,
      sessions: 0,
      usedSessions: 0,
      saved: false
    }
  ], remaining);
};

/** 상담사 빼기(원 상담사 제외) → 균등 재분배. */
export const removeConsultantRow = (rows, consultantId, remaining) => {
  const list = Array.isArray(rows) ? rows : [];
  const next = list.filter((row) => row.original || row.consultantId !== String(consultantId));
  return next.length === list.length ? list : resplitRows(next, remaining);
};

export const setRowSessions = (rows, index, value) => (Array.isArray(rows) ? rows : [])
  .map((row, i) => (i === index ? { ...row, sessions: Math.max(0, toInt(value)) } : row));

export const buildSavePayload = (rows) => ({
  allocations: (Array.isArray(rows) ? rows : []).map((row) => ({
    consultantId: Number(row.consultantId),
    assignedSessions: toInt(row.sessions)
  }))
});

/**
 * 상담사가 배분받은 패키지 → 일정 등록 내담자 목록 항목. 남은 몫 > 0 이고
 * 본인 매핑으로 이미 목록에 있는 내담자는 제외한다.
 *
 * @param {Array} allocations GET /admin/session-allocations/consultant/{id} 응답 data
 * @param {Set<string>} existingClientIds 이미 목록에 있는 내담자 ID(문자열)
 * @returns {Array}
 */
export const toAllocatedClientEntries = (allocations, existingClientIds) => {
  const existing = existingClientIds instanceof Set ? existingClientIds : new Set();
  const seen = new Set();
  return (Array.isArray(allocations) ? allocations : [])
    .filter((a) => a?.clientId != null && toInt(a.remainingSessions) > 0)
    .filter((a) => {
      const key = String(a.clientId);
      if (existing.has(key) || seen.has(key)) {
        return false;
      }
      seen.add(key);
      return true;
    })
    .map((a) => ({
      id: `client-${a.clientId}`,
      originalId: a.clientId,
      name: a.clientName ?? '',
      type: 'client',
      mappingId: a.mappingId,
      remainingSessions: toInt(a.remainingSessions),
      packageName: a.packageName ?? '',
      totalSessions: toInt(a.assignedSessions),
      usedSessions: toInt(a.usedSessions),
      allocated: true
    }));
};
