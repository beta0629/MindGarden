/**
 * MappingCreationModal 패키지 선택 그리드 — 좁은 폭 넘침 회귀 가드.
 * 고정 min 240px 대신 minmax(min(100%, 240px), 1fr)로 컨테이너 폭에 맞춘다.
 */

import fs from 'fs';
import path from 'path';

const CSS_PATH = path.resolve(__dirname, '../MappingCreationModal.css');

const PACKAGE_SELECT_RULE_RE =
  /\.mg-v2-mapping-creation-modal__package-select\.mg-v2-badge-select\s*\{[^}]*\}/s;

describe('MappingCreationModal package grid CSS', () => {
  const css = fs.readFileSync(CSS_PATH, 'utf8');
  const packageSelectMatch = css.match(PACKAGE_SELECT_RULE_RE);
  const packageSelectRule = packageSelectMatch ? packageSelectMatch[0] : '';

  test('패키지 셀렉트 그리드는 좁은 폭용 minmax(min(100%, 240px), 1fr)를 쓴다', () => {
    expect(packageSelectRule).toMatch(
      /grid-template-columns:\s*repeat\(\s*auto-fill\s*,\s*minmax\(\s*min\(\s*100%\s*,\s*240px\s*\)\s*,\s*1fr\s*\)\s*\)/
    );
    expect(css).toMatch(/minmax\(\s*min\(\s*100%\s*,\s*240px\s*\)\s*,\s*1fr\s*\)/);
  });

  test('패키지 셀렉트 규칙은 고정 min 240px만 쓰는 구 패턴을 쓰지 않는다', () => {
    expect(packageSelectRule).not.toMatch(
      /grid-template-columns:\s*repeat\(\s*auto-fill\s*,\s*minmax\(\s*240px\s*,\s*1fr\s*\)\s*\)/
    );
    expect(css).not.toMatch(
      /\.mg-v2-mapping-creation-modal__package-select\.mg-v2-badge-select\s*\{[^}]*minmax\(\s*240px\s*,\s*1fr\s*\)/s
    );
  });
});
