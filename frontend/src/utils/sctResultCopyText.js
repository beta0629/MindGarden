/**
 * 자체 SCT(문장완성 질문지) 결과 — 클립보드 복사용 평문 생성.
 * 화면에 이미 불러온(테넌트 범위) 세션 데이터만 사용한다. 추가 API 호출 없음.
 *
 * @author MindGarden
 * @since 2026-12-16
 */

import { groupSctAnswersByDomain } from '../constants/sctDomainGrouping';
import {
  buildSctStripSubmittedCopy,
  SCT_DEFAULTS,
  SCT_UI
} from '../constants/sctOnline';

const isBlankAnswer = (a) => Boolean(a?.isBlank) || (!a?.answerText && !a?.notApplicable);

/**
 * 화면 문장 행과 같은 응답 표기 (응답 / 해당 없음 / 빈 응답).
 * @param {object} a
 * @returns {string}
 */
const answerLabel = (a) => {
  if (a?.notApplicable) return SCT_UI.NA_BADGE;
  if (isBlankAnswer(a)) return SCT_UI.BLANK_BADGE;
  return String(a.answerText);
};

/**
 * 화면 문장 행과 같은 한 줄: "번호. 문항 응답"
 * @param {object} a
 * @returns {string}
 */
const sentenceLine = (a) => `${a?.itemNo ?? ''}. ${a?.promptText || ''} ${answerLabel(a)}`.trim();

/**
 * 자체 SCT 결과 전체 텍스트.
 * 순서: 제목 → 관리번호 → 안내 → 요약(양식·빈 응답·해당 없음) → 영역별 문항·응답.
 *
 * @param {{ session: object|null, titleText?: string, formLabel?: string, formType?: string }} opts
 * @returns {string}
 */
export const buildSctResultCopyText = ({
  session,
  titleText,
  formLabel,
  formType
} = {}) => {
  const answers = Array.isArray(session?.answers) ? session.answers : [];
  if (!answers.length) return '';

  const lines = [];
  lines.push(titleText || SCT_UI.TITLE);
  if (session?.managementNo) {
    lines.push(`${SCT_UI.MANAGEMENT_NO}: ${session.managementNo}`);
  }
  lines.push(SCT_UI.PANEL_NOTICE);

  const emptyCount = answers.filter(isBlankAnswer).length;
  const naCount = answers.filter((a) => a?.notApplicable).length;
  lines.push(buildSctStripSubmittedCopy(
    formLabel,
    emptyCount,
    naCount,
    SCT_DEFAULTS.TOTAL_ITEMS
  ));

  const { domains } = groupSctAnswersByDomain(answers, formType || session?.formType);
  domains.forEach((dom) => {
    const blankInDom = dom.items.filter(isBlankAnswer).length;
    const naInDom = dom.items.filter((a) => a?.notApplicable).length;
    lines.push('');
    lines.push(`[${dom.label}]`);
    const blankPart = blankInDom ? ` · ${SCT_UI.STRIP_EMPTY_RESPONSES} ${blankInDom}` : '';
    const naPart = naInDom ? ` · ${SCT_UI.STRIP_NA_RESPONSES} ${naInDom}` : '';
    lines.push(`${dom.items.length}문항${blankPart}${naPart}`);
    dom.items.forEach((a) => lines.push(sentenceLine(a)));
  });

  return lines.join('\n');
};

export default buildSctResultCopyText;
