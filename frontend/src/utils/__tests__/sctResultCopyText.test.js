/**
 * buildSctResultCopyText — 자체 SCT 결과 복사 텍스트
 */

import { buildSctResultCopyText } from '../sctResultCopyText';
import { groupSctAnswersByDomain } from '../../constants/sctDomainGrouping';
import { SCT_UI } from '../../constants/sctOnline';

const answers = [
  { itemNo: 2, promptText: '내가 가장 행복한 때는', answerText: '가족과 있을 때', domainCode: 'FAMILY', domainLabel: '가족' },
  { itemNo: 1, promptText: '나의 어머니는', answerText: '', isBlank: true, domainCode: 'FAMILY', domainLabel: '가족' },
  { itemNo: 3, promptText: '나의 장래는', answerText: '밝다', domainCode: 'FUTURE', domainLabel: '장래' },
  { itemNo: 4, promptText: '결혼을', notApplicable: true, domainCode: 'FUTURE', domainLabel: '장래' }
];

const tail = (a) => {
  if (a.notApplicable) return SCT_UI.NA_BADGE;
  if (a.isBlank) return SCT_UI.BLANK_BADGE;
  return a.answerText;
};

describe('buildSctResultCopyText', () => {
  test('제목·관리번호·요약·영역별 문항/응답을 화면 순서로 만든다', () => {
    const text = buildSctResultCopyText({
      session: { answers, managementNo: 'M-001', formType: 'ADULT' },
      titleText: '문장완성 질문지 · 성인',
      formLabel: '성인',
      formType: 'ADULT'
    });
    const lines = text.split('\n');
    expect(lines[0]).toBe('문장완성 질문지 · 성인');
    expect(lines[1]).toBe(`${SCT_UI.MANAGEMENT_NO}: M-001`);
    expect(lines[2]).toBe(SCT_UI.PANEL_NOTICE);
    expect(lines[3]).toContain(`${SCT_UI.STRIP_EMPTY_RESPONSES} 1`);
    expect(lines[3]).toContain(`${SCT_UI.STRIP_NA_RESPONSES} 1`);

    const { domains } = groupSctAnswersByDomain(answers, 'ADULT');
    domains.forEach((dom) => {
      expect(lines).toContain(`[${dom.label}]`);
      dom.items.forEach((a) => {
        expect(lines).toContain(`${a.itemNo}. ${a.promptText} ${tail(a)}`);
      });
    });
    const idx = domains.map((d) => lines.indexOf(`[${d.label}]`));
    expect(idx).toEqual([...idx].sort((x, y) => x - y));
    answers.forEach((a) => {
      expect(lines.filter((l) => l.startsWith(`${a.itemNo}. `))).toHaveLength(1);
    });
  });

  test('응답이 없으면 빈 문자열', () => {
    expect(buildSctResultCopyText({ session: { answers: [] } })).toBe('');
    expect(buildSctResultCopyText({})).toBe('');
  });
});
