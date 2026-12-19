/**
 * CardActionGroup ghost 액션 버튼 — MatchingScheduleList.css 테두리/호버 규칙 포함 게이트
 * 회귀: 「회기 배분」(.integrated-schedule__btn-session-allocation) 누락
 */

import fs from 'fs';
import path from 'path';

const read = (rel) => fs.readFileSync(path.join(__dirname, rel), 'utf8');

const GHOST_BUTTON_RE = /<ActionBarButton\b[^>]*?variant="ghost"[^>]*?>/gs;

const collectGhostClasses = (source) => {
  const classes = new Set();
  for (const [tag] of source.matchAll(GHOST_BUTTON_RE)) {
    const m = tag.match(/className=(?:"([^"]*)"|\{([^}]*)\})/s);
    if (!m) continue;
    const raw = m[1] ?? m[2] ?? '';
    for (const c of raw.match(/integrated-schedule__btn-[a-z0-9-]+/g) || []) {
      classes.add(c);
    }
  }
  return classes;
};

const ruleBlocks = (css) =>
  css
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .split('}')
    .map((block) => block.split('{'))
    .filter((parts) => parts.length === 2)
    .map(([selectors, body]) => ({
      selectors: selectors.split(',').map((s) => s.trim().replace(/\s+/g, ' ')),
      body
    }));

describe('CardActionGroup ghost buttons — sidebar border/hover parity', () => {
  const css = read('../../organisms/MatchingScheduleList.css');
  const rules = ruleBlocks(css);

  const ghostClasses = new Set([
    ...collectGhostClasses(read('../CardActionGroup.js')),
    ...collectGhostClasses(read('../../../molecules/MappingMatchActions.js'))
  ]);
  // 배정 취소 계열은 brick ghost 전용 규칙 — slate 테두리 대상 아님
  const slateGhostClasses = [...ghostClasses]
    .filter((c) => !c.includes('btn-cancel'))
    .sort();

  const baseSelectors = rules
    .filter((r) => /border:\s*1px solid #E2E8F0/.test(r.body))
    .flatMap((r) => r.selectors);
  const hoverSelectors = rules
    .filter((r) => /border-color:\s*#CBD5E1/.test(r.body))
    .flatMap((r) => r.selectors);

  it('collects the card ghost action buttons including 회기 배분', () => {
    expect(slateGhostClasses).toEqual(
      expect.arrayContaining([
        'integrated-schedule__btn-schedule-from-card',
        'integrated-schedule__btn-add-sessions-from-card',
        'integrated-schedule__btn-session-succession',
        'integrated-schedule__btn-session-allocation',
        'integrated-schedule__btn-package-payment-history',
        'integrated-schedule__btn-pending-package'
      ])
    );
  });

  it.each(slateGhostClasses)('%s is covered by the slate ghost border rule', (cls) => {
    expect(baseSelectors).toContain(
      `.integrated-schedule__sidebar .${cls}.mg-action-btn--ghost`
    );
  });

  it.each(slateGhostClasses)('%s is covered by the slate ghost hover rule', (cls) => {
    expect(hoverSelectors).toContain(
      `.integrated-schedule__sidebar .${cls}.mg-action-btn--ghost:hover:not(:disabled):not([aria-disabled='true'])`
    );
  });

  it('keeps the slate ink tone (no outline) on the 회기 배분 ghost rules', () => {
    const allocRules = rules.filter((r) =>
      r.selectors.some((s) => s.includes('btn-session-allocation.mg-action-btn--ghost'))
    );
    expect(allocRules.length).toBe(2);
    for (const r of allocRules) {
      expect(r.body).toMatch(/color:\s*#0F172A/);
      expect(r.body).not.toMatch(/outline\s*:/);
    }
  });
});
