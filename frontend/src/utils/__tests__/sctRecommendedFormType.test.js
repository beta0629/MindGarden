/**
 * SCT 추천 양식 타입 유틸
 *
 * @author MindGarden
 * @since 2026-11-27
 */

import { SCT_FORM_TYPE } from '../../constants/sctOnline';
import {
  resolveClientAgeYears,
  resolveSctRecommendedFormType
} from '../sctRecommendedFormType';

describe('resolveSctRecommendedFormType', () => {
  it('age 25 → ISCT-S50', () => {
    expect(resolveSctRecommendedFormType({ age: 25 })).toBe(SCT_FORM_TYPE.ISCT_S50);
  });

  it('age 25 married → ISCT-M50', () => {
    expect(resolveSctRecommendedFormType({ age: 25, isMarried: true }))
      .toBe(SCT_FORM_TYPE.ISCT_M50);
    expect(resolveSctRecommendedFormType({ age: 30, maritalStatus: 'MARRIED' }))
      .toBe(SCT_FORM_TYPE.ISCT_M50);
  });

  it('age 18 → ISCT-50', () => {
    expect(resolveSctRecommendedFormType({ age: 18 })).toBe(SCT_FORM_TYPE.ISCT_50);
  });

  it('age 19 → ISCT-S50', () => {
    expect(resolveSctRecommendedFormType({ age: 19 })).toBe(SCT_FORM_TYPE.ISCT_S50);
  });

  it('age/birthDate 없음 → null', () => {
    expect(resolveSctRecommendedFormType({})).toBeNull();
    expect(resolveSctRecommendedFormType(null)).toBeNull();
    expect(resolveSctRecommendedFormType(undefined)).toBeNull();
  });

  it('birthDate로 계산되는 경우', () => {
    const birthDate = '2000-01-15';
    const age = resolveClientAgeYears({ birthDate });
    expect(age).not.toBeNull();
    expect(age).toBeGreaterThanOrEqual(19);
    expect(resolveSctRecommendedFormType({ birthDate })).toBe(SCT_FORM_TYPE.ISCT_S50);
  });
});
