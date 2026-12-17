/**
 * 상담일지 상세 시트(z-index) 가드.
 *
 * 배경: 좁은 폭(<768px) 상세 시트가 --mg-v2-z-modal(10001)이라
 * 「수정」으로 여는 UnifiedModal(오버레이 계산값 9501)이 시트 뒤에 열렸다.
 * → 수정 무반응, 모달 안 SCT 「펼쳐서 보기」 탭이 시트로 가서 열리지 않음(Enter 만 동작).
 * 상세 시트는 모든 폭에서 모달 레벨 미만(--mg-v2-z-overlay 이하)이어야 한다.
 *
 * @author CoreSolution
 * @since 2026-12-17
 */

const fs = require('fs');
const path = require('path');

const CSS_PATH = path.join(__dirname, '..', 'ConsultationLogDetailPanel.css');

const sheetZIndexValues = (css) => {
  const out = [];
  const re = /\.mg-v2-consultation-log-detail--sheet\s*\{([^}]*)\}/g;
  let m = re.exec(css);
  while (m) {
    const z = /z-index\s*:\s*([^;]+);/.exec(m[1]);
    if (z) out.push(z[1].trim());
    m = re.exec(css);
  }
  return out;
};

describe('ConsultationLogDetailPanel 시트 z-index', () => {
  const css = fs.readFileSync(CSS_PATH, 'utf8');
  const values = sheetZIndexValues(css);

  it('시트 규칙에 z-index 가 있다', () => {
    expect(values.length).toBeGreaterThan(0);
  });

  it('어떤 폭에서도 모달 레벨 토큰을 쓰지 않는다(수정 모달보다 위로 올라가지 않음)', () => {
    values.forEach((v) => {
      expect(v).not.toMatch(/--mg-v2-z-modal|--z-modal|--z-index-modal/);
      expect(v).not.toMatch(/^\d+$/);
    });
  });

  it('좁은 폭 기본 시트는 오버레이 레벨이다', () => {
    expect(values[0]).toBe('var(--mg-v2-z-overlay)');
  });
});
