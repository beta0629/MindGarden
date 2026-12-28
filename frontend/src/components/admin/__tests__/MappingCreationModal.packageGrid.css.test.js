/**
 * MappingCreationModal 패키지 선택 그리드 — 좁은 폭 넘침·두 줄 전환 회귀 가드.
 * 고정 min 240px 대신 minmax(min(100%, 240px), 1fr)로 컨테이너 폭에 맞춘다.
 * 컨테이너 content 폭이 240px 미만(@container max-width 239px)이면 그리드 전체 두 줄.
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

  test('패키지 셀렉트는 container-type inline-size 이다', () => {
    expect(packageSelectRule).toMatch(/container-type:\s*inline-size/);
  });

  test('컨테이너 content 폭 240px 미만(@container max-width 239px)에서 두 줄 stacked 규칙을 둔다', () => {
    expect(css).toMatch(/@container\s*\(\s*max-width:\s*239px\s*\)/);
    const containerStart = css.search(/@container\s*\(\s*max-width:\s*239px\s*\)/);
    expect(containerStart).toBeGreaterThanOrEqual(0);
    const stackedCss = css.slice(containerStart);
    expect(stackedCss).toMatch(
      /\.mg-v2-mapping-creation-modal__package-select\s+\.mg-v2-package-option-inline\s*\{[^}]*flex-direction:\s*column/s
    );
    expect(stackedCss).toMatch(
      /\.mg-v2-package-option-inline__name\s*\{[^}]*(?:width|max-width):\s*100%/s
    );
    expect(stackedCss).toMatch(
      /\.mg-v2-package-option-inline__meta\s*\{[^}]*width:\s*100%/s
    );
    expect(css).toMatch(/minmax\(\s*min\(\s*100%\s*,\s*240px\s*\)\s*,\s*1fr\s*\)/);
  });
});
