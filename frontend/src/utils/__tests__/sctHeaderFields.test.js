/**
 * SCT headerFieldsJson 파서
 *
 * @author MindGarden
 * @since 2026-12-02
 */

import { parseSctHeaderFields } from '../sctHeaderFields';

describe('parseSctHeaderFields', () => {
  it('parses v4 demographic_fields', () => {
    const raw = JSON.stringify([
      { label: '이름', placeholder: '' },
      { label: '성별 / 나이', placeholder: '남 · 여 / 만 ( )세' }
    ]);
    expect(parseSctHeaderFields(raw)).toEqual([
      { label: '이름', placeholder: '' },
      { label: '성별 / 나이', placeholder: '남 · 여 / 만 ( )세' }
    ]);
  });

  it('parses v3 nested pairs', () => {
    const raw = '[[["센터명", "마인드가든심리상담센터"], ["실시 날짜", "20____년 ____월 ____일"]], [["나이", "______ 세"]]]';
    expect(parseSctHeaderFields(raw)).toEqual([
      { label: '센터명', placeholder: '마인드가든심리상담센터' },
      { label: '실시 날짜', placeholder: '20____년 ____월 ____일' },
      { label: '나이', placeholder: '______ 세' }
    ]);
  });

  it('returns empty for invalid', () => {
    expect(parseSctHeaderFields(null)).toEqual([]);
    expect(parseSctHeaderFields('not-json')).toEqual([]);
  });
});
