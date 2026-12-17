/**
 * 패키지 회기 배분 — 순수 규칙(균등·나머지·드롭다운 범위·불균등·재분배·내담자 병합).
 */

import {
  evenSplit,
  sessionOptionsFor,
  isSumValid,
  setRowSessions,
  buildInitialRows,
  addConsultantRow,
  removeConsultantRow,
  buildSavePayload,
  toAllocatedClientEntries,
  hasSavedSumMismatch,
  filterAllocatableConsultants,
  formatAllocationSummary,
  toAllocationSummaryMap,
  toAllocationResponseMap,
  expandAllocatedMappings
} from '../packageSessionAllocation';

const row = (id, sessions, original = false) => ({ consultantId: String(id), consultantName: '', original, sessions, usedSessions: 0 });

describe('evenSplit', () => {
  it('나머지는 먼저 고른 순서로 1회씩 더한다', () => {
    expect(evenSplit(30, 2)).toEqual([15, 15]);
    expect(evenSplit(10, 3)).toEqual([4, 3, 3]);
    expect(evenSplit(11, 3)).toEqual([4, 4, 3]);
    expect(evenSplit(5, 0)).toEqual([]);
  });
});

describe('sessionOptionsFor', () => {
  it('0..(남은 회기 - 다른 상담사 합)만 고를 수 있다', () => {
    const rows = [row(1, 20, true), row(2, 5)];
    expect(sessionOptionsFor(rows, 1, 30)).toEqual([0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10]);
    expect(sessionOptionsFor(rows, 0, 30)).toHaveLength(26);
    expect(sessionOptionsFor([row(1, 30, true), row(2, 0)], 1, 30)).toEqual([0]);
  });

  it('불균등 20/10, 15/10/5 를 고를 수 있고 합계가 맞는다', () => {
    let rows = [row(1, 30, true), row(2, 0)];
    rows = setRowSessions(rows, 0, 20);
    expect(sessionOptionsFor(rows, 1, 30)).toContain(10);
    rows = setRowSessions(rows, 1, 10);
    expect(isSumValid(rows, 30)).toBe(true);
    expect(buildSavePayload(rows)).toEqual({ allocations: [
      { consultantId: 1, assignedSessions: 20 },
      { consultantId: 2, assignedSessions: 10 }
    ] });

    let three = [row(1, 10, true), row(2, 10), row(3, 10)];
    three = setRowSessions(three, 0, 15);
    expect(isSumValid(three, 30)).toBe(false);
    three = setRowSessions(three, 2, 5);
    expect(three.map((r) => r.sessions)).toEqual([15, 10, 5]);
    expect(isSumValid(three, 30)).toBe(true);
  });
});

describe('buildInitialRows', () => {
  it('배분 전이면 현재 상담사에게 남은 회기 전부를 채운다', () => {
    const rows = buildInitialRows({ allocated: false, remainingSessions: 30, allocations: [
      { consultantId: 7, consultantName: '김상담', originalConsultant: true, usedSessions: 0, remainingSessions: 30 }
    ] });
    expect(rows).toEqual([expect.objectContaining({ consultantId: '7', original: true, sessions: 30 })]);
  });

  it('저장된 배분이 있으면 그 몫을 그대로 보여준다', () => {
    const rows = buildInitialRows({ allocated: true, remainingSessions: 30, allocations: [
      { consultantId: 7, originalConsultant: true, remainingSessions: 20 },
      { consultantId: 8, originalConsultant: false, remainingSessions: 10 }
    ] });
    expect(rows.map((r) => r.sessions)).toEqual([20, 10]);
  });

  it('저장된 배분 합계가 남은 회기와 달라도 균등 재분할하지 않고 저장값을 보여준다', () => {
    const rows = buildInitialRows({ allocated: true, remainingSessions: 29, allocations: [
      { consultantId: 7, originalConsultant: true, remainingSessions: 0 },
      { consultantId: 8, originalConsultant: false, remainingSessions: 30 }
    ] });
    expect(rows.map((r) => r.sessions)).toEqual([0, 30]);
    expect(hasSavedSumMismatch(rows, 29)).toBe(true);
    expect(hasSavedSumMismatch(rows, 30)).toBe(false);
  });
});

describe('filterAllocatableConsultants', () => {
  it('비활성·삭제 상담사를 뺀다(with-stats 중첩/평면 모두)', () => {
    const out = filterAllocatableConsultants({ consultants: [
      { consultant: { id: 1, isActive: true, isDeleted: false } },
      { consultant: { id: 2, isActive: false } },
      { id: 3, isDeleted: true },
      { id: 4 }
    ] });
    expect(out.consultants.map((c) => (c.consultant ? c.consultant.id : c.id))).toEqual([1, 4]);
  });
});

describe('add/remove 자동 재분배', () => {
  it('추가하면 균등 재분배(나머지는 현재 상담사부터), 빼면 다시 재분배한다', () => {
    let rows = [row(7, 30, true)];
    rows = addConsultantRow(rows, { value: 8, label: '이상담' }, 30);
    expect(rows.map((r) => r.sessions)).toEqual([15, 15]);
    rows = addConsultantRow(rows, { value: 9, label: '박상담' }, 31);
    expect(rows.map((r) => r.sessions)).toEqual([11, 10, 10]);
    rows = removeConsultantRow(rows, '9', 30);
    expect(rows.map((r) => r.sessions)).toEqual([15, 15]);
  });

  it('현재 상담사 행은 뺄 수 없고 중복 추가는 무시한다', () => {
    const rows = [row(7, 30, true)];
    expect(removeConsultantRow(rows, '7', 30)).toBe(rows);
    expect(addConsultantRow(rows, { value: 7, label: 'x' }, 30)).toBe(rows);
  });
});

describe('toAllocatedClientEntries', () => {
  it('남은 몫이 있고 목록에 없는 내담자만 원 패키지 mappingId 로 붙인다', () => {
    const out = toAllocatedClientEntries([
      { clientId: 1, clientName: 'A', mappingId: 11, remainingSessions: 3, assignedSessions: 5, usedSessions: 2 },
      { clientId: 2, clientName: 'B', mappingId: 12, remainingSessions: 0 },
      { clientId: 3, clientName: 'C', mappingId: 13, remainingSessions: 4 }
    ], new Set(['3']));
    expect(out).toEqual([expect.objectContaining({ originalId: 1, mappingId: 11, remainingSessions: 3, allocated: true })]);
  });
});

describe('배분 요약 문구', () => {
  it('배분된 패키지만 「배분 이름 회기 · 이름 회기」로 만든다', () => {
    const allocated = { mappingId: 450, allocated: true, allocations: [
      { consultantName: '김선희', assignedSessions: 14 },
      { consultantName: '조재은', assignedSessions: 15 }
    ] };
    expect(formatAllocationSummary(allocated, '배분')).toBe('배분 김선희 14 · 조재은 15');
    expect(formatAllocationSummary({ allocated: false, allocations: [{ consultantName: 'x', assignedSessions: 1 }] }, '배분')).toBe('');
    expect(toAllocationSummaryMap([allocated, { mappingId: 451, allocated: false, allocations: [] }], '배분'))
      .toEqual({ 450: '배분 김선희 14 · 조재은 15' });
  });
});

describe('expandAllocatedMappings', () => {
  const m450 = { id: 450, consultantId: 3, consultantName: '김선희', clientName: '내담자', remainingSessions: 29 };
  const m451 = { id: 451, consultantId: 22, consultantName: '박상담', clientName: '다른', remainingSessions: 5 };
  const byId = toAllocationResponseMap([
    { mappingId: 450, allocated: true, allocations: [
      { consultantId: 3, consultantName: '김선희', originalConsultant: true, assignedSessions: 14, usedSessions: 0, remainingSessions: 14 },
      { consultantId: 99, consultantName: '조재은', assignedSessions: 15, usedSessions: 1, remainingSessions: 14 },
      { consultantId: 22, consultantName: '빠진상담', assignedSessions: 0, usedSessions: 0, remainingSessions: 0 }
    ] },
    { mappingId: 451, allocated: false, allocations: [] }
  ]);

  it('배분 매핑은 상담사별 카드(0·0 상담사 제외), 배분 없는 매핑은 1장', () => {
    const out = expandAllocatedMappings([m450, m451], byId);
    expect(out.map((m) => m.allocationCardKey || String(m.id))).toEqual(['450:3', '450:99', '451']);
    const share = out[1];
    expect(share.consultantId).toBe(99);
    expect(share.consultantName).toBe('조재은');
    expect(share.remainingSessions).toBe(14);
    expect(share.allocationShare).toEqual(expect.objectContaining({ assignedSessions: 15, usedSessions: 1, remainingSessions: 14, peerCount: 2 }));
    expect(share.allocationBaseMapping).toBe(m450);
    expect(share.id).toBe(450);
    expect(out[2]).toBe(m451);
  });

  it('배분 정보가 없으면 원 목록 그대로', () => {
    expect(expandAllocatedMappings([m450], {})).toEqual([m450]);
  });
});
