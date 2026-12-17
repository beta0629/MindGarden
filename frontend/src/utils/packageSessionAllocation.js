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
  const options = Array.from({ length: max + 1 }, (_, i) => i);
  // 저장값이 지금 범위를 넘으면(남은 회기가 줄어든 경우) 그 값도 보여 준다. 합계가 맞아야 저장된다.
  const current = toInt(list[index]?.sessions);
  return current > max ? [...options, current] : options;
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
  // 저장된 배분은 저장값을 그대로 보여준다(합계가 어긋나면 모달에서 안내만). 미배분 초기값만 맞춘다.
  if (response?.allocated) {
    return rows;
  }
  return isSumValid(rows, remaining) ? rows : resplitRows(rows, remaining);
};

/**
 * 저장된 배분 합계가 남은 회기와 다른지.
 *
 * @param {Array} rows 모달 행
 * @param {number} remaining 남은 회기
 * @returns {boolean}
 */
export const hasSavedSumMismatch = (rows, remaining) => (Array.isArray(rows) ? rows : [])
  .some((row) => row?.saved) && !isSumValid(rows, remaining);

/**
 * 배분 가능한 상담사만 남긴다(비활성·삭제 제외). BE 저장 검증과 같은 기준.
 *
 * @param {*} payload consultants with-stats 응답
 * @returns {*} 같은 모양의 payload
 */
export const filterAllocatableConsultants = (payload) => {
  const body = payload?.data ?? payload;
  const list = Array.isArray(body) ? body : (Array.isArray(body?.consultants) ? body.consultants : null);
  if (!list) {
    return payload;
  }
  const consultants = list.filter((item) => {
    const c = item?.consultant && typeof item.consultant === 'object' ? item.consultant : item;
    return Boolean(c) && c.isActive !== false && c.isDeleted !== true;
  });
  return { consultants };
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

/**
 * 배분 응답 → 카드 한 줄 요약(예: 「배분 김선희 14 · 조재은 15」). 배분이 없으면 빈 문자열.
 *
 * @param {*} response GET 배분 응답(allocated, allocations[])
 * @param {string} prefix 앞말
 * @returns {string}
 */
export const formatAllocationSummary = (response, prefix) => {
  const items = Array.isArray(response?.allocations) ? response.allocations : [];
  if (!response?.allocated || items.length === 0) {
    return '';
  }
  const parts = items.map((item) => `${item?.consultantName || '상담사'} ${toInt(item?.assignedSessions)}`);
  return `${prefix} ${parts.join(' · ')}`;
};

/**
 * 배분 요약 목록 → { [mappingId]: 요약 문자열 }.
 *
 * @param {Array} list GET /admin/session-allocations/summary 응답 data
 * @param {string} prefix 앞말
 * @returns {Object<string, string>}
 */
export const toAllocationSummaryMap = (list, prefix) => (Array.isArray(list) ? list : [])
  .reduce((acc, item) => {
    const text = formatAllocationSummary(item, prefix);
    if (item?.mappingId != null && text) {
      acc[String(item.mappingId)] = text;
    }
    return acc;
  }, {});

/**
 * 배분 요약 목록 → { [mappingId]: 응답 }.
 *
 * @param {Array} list GET /admin/session-allocations/summary 응답 data
 * @returns {Object<string, object>}
 */
export const toAllocationResponseMap = (list) => (Array.isArray(list) ? list : [])
  .reduce((acc, item) => {
    if (item?.mappingId != null && item?.allocated) {
      acc[String(item.mappingId)] = item;
    }
    return acc;
  }, {});

/**
 * 배분된 매핑을 상담사별 카드로 나눈다. 배분 없는 매핑은 그대로 1장.
 * 나눈 카드는 표시·일정 등록용으로 상담사·잔여만 그 상담사 몫으로 바꾸고,
 * 원 매핑은 allocationBaseMapping 으로 보존해 매핑 단위 기능(회기 추가·승계·배분·결제 등)에 쓴다.
 * 배정 0·진행 0인 상담사(원 상담사를 0으로 비운 경우)는 카드를 만들지 않는다.
 *
 * @param {Array<object>} mappings 매핑 목록
 * @param {Object<string, object>} allocationById toAllocationResponseMap 결과
 * @returns {Array<object>}
 */
export const expandAllocatedMappings = (mappings, allocationById) => {
  const list = Array.isArray(mappings) ? mappings : [];
  const byId = allocationById && typeof allocationById === 'object' ? allocationById : {};
  return list.flatMap((mapping) => {
    const info = mapping?.id != null ? byId[String(mapping.id)] : null;
    const items = Array.isArray(info?.allocations) ? info.allocations : [];
    const shares = items.filter((item) => item?.consultantId != null
      && (toInt(item.assignedSessions) > 0 || toInt(item.usedSessions) > 0));
    if (!info?.allocated || shares.length === 0) {
      return [mapping];
    }
    return shares.map((item) => ({
      ...mapping,
      consultantId: item.consultantId,
      consultantName: item.consultantName || mapping.consultantName,
      remainingSessions: toInt(item.remainingSessions),
      allocationCardKey: `${mapping.id}:${item.consultantId}`,
      allocationBaseMapping: mapping,
      allocationShare: {
        consultantId: item.consultantId,
        assignedSessions: toInt(item.assignedSessions),
        usedSessions: toInt(item.usedSessions),
        remainingSessions: toInt(item.remainingSessions),
        originalConsultant: Boolean(item.originalConsultant),
        peerCount: shares.length
      }
    }));
  });
};
