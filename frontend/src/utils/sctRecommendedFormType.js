/**
 * SCT 발송 시트 — 내담자 나이·기혼 정보 기반 추천 양식 타입
 *
 * @author MindGarden
 * @since 2026-11-27
 */

import { SCT_ADULT_AGE, SCT_FORM_TYPE } from '../constants/sctOnline';
import { getConsultantAgeYears } from './consultantHelper';

/**
 * 내담자 만 나이: age 우선, 없으면 birthDate/birth_date 파싱.
 * getConsultantAgeYears와 동일 shape·로직 재사용.
 *
 * @param {{ age?: number|string, birthDate?: string|object, birth_date?: string|object }|null|undefined} client
 * @returns {number|null}
 */
export const resolveClientAgeYears = (client) => getConsultantAgeYears(client);

/**
 * 기혼 여부 — 명시 필드가 있을 때만 true. 없으면 false(S50 기본).
 *
 * @param {object|null|undefined} client
 * @returns {boolean}
 */
export const resolveClientMarried = (client) => {
  if (!client || typeof client !== 'object') {
    return false;
  }
  if (client.isMarried === true || client.married === true) {
    return true;
  }
  const status = client.maritalStatus || client.marriageStatus || client.marital_status;
  if (typeof status === 'string') {
    const normalized = status.trim().toUpperCase();
    return normalized === 'MARRIED'
      || normalized === '기혼'
      || normalized.includes('MARRIED');
  }
  return false;
};

/**
 * 온라인 SCT 추천 양식. age 없으면 추천 없음(null).
 * 미성년 → ISCT-50, 성인 → ISCT-S50(기혼이면 ISCT-M50).
 *
 * @param {{
 *   age?: number|string,
 *   birthDate?: string|object,
 *   birth_date?: string|object,
 *   isMarried?: boolean,
 *   married?: boolean,
 *   maritalStatus?: string,
 *   marriageStatus?: string,
 *   marital_status?: string
 * }|null|undefined} client
 * @returns {'ISCT-50'|'ISCT-S50'|'ISCT-M50'|null}
 */
export const resolveSctRecommendedFormType = (client) => {
  const age = resolveClientAgeYears(client);
  if (age == null) {
    return null;
  }
  if (age >= SCT_ADULT_AGE) {
    return resolveClientMarried(client) ? SCT_FORM_TYPE.ISCT_M50 : SCT_FORM_TYPE.ISCT_S50;
  }
  return SCT_FORM_TYPE.ISCT_50;
};
