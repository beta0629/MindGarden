/**
 * 매핑이 월 정액인지 조회한다. 일정 응답에는 이용 방식이 없어 매핑 상세에서 읽는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import { useEffect, useState } from 'react';
import { API_ENDPOINTS } from '../constants/apiEndpoints';
import { isMonthlySubscription } from '../utils/monthlySubscription';
import StandardizedApi from '../utils/standardizedApi';

const NOT_MONTHLY = Object.freeze({ isMonthly: false, loading: false });

/**
 * @param {number|null|undefined} mappingId 비어 있으면 조회하지 않는다
 * @returns {{ isMonthly: boolean, loading: boolean }} 조회하지 못하면 월 정액이 아닌 것으로 본다
 */
export function useMonthlySubscriptionMapping(mappingId) {
  const [result, setResult] = useState({ mappingId: null, isMonthly: false });

  useEffect(() => {
    if (mappingId == null) {
      return undefined;
    }
    let stale = false;
    StandardizedApi.get(API_ENDPOINTS.ADMIN.MAPPINGS.DETAIL(mappingId))
      .then((response) => isMonthlySubscription(response?.data ?? response))
      .catch(() => false)
      .then((isMonthly) => {
        if (!stale) {
          setResult({ mappingId, isMonthly });
        }
      });
    return () => {
      stale = true;
    };
  }, [mappingId]);

  if (mappingId == null) {
    return NOT_MONTHLY;
  }
  const loaded = result.mappingId === mappingId;
  return { isMonthly: loaded && result.isMonthly, loading: !loaded };
}
