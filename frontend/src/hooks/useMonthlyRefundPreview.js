/**
 * 월 정액 환불 미리보기 — 환불액·환불 회기·환불 불가 사유를 서버에서 받아 온다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import { useEffect, useState } from 'react';
import { API_ENDPOINTS } from '../constants/apiEndpoints';
import { MONTHLY_SUBSCRIPTION_UI } from '../constants/monthlySubscription';
import { toErrorMessage } from '../utils/safeDisplay';
import StandardizedApi from '../utils/standardizedApi';

const IDLE = Object.freeze({ preview: null, error: '' });

/**
 * @param {number|null|undefined} mappingId 월 정액 매핑 ID. 비어 있으면 요청하지 않는다
 * @returns {{ preview: { refundSessions: number, refundAmount: number }|null, error: string }}
 *   preview 는 환불할 수 있을 때만 있고, error 는 조회 실패 또는 환불할 수 없는 사유이다. 둘 다 비면 확인 중이다
 */
export function useMonthlyRefundPreview(mappingId) {
  const [state, setState] = useState(IDLE);

  useEffect(() => {
    setState(IDLE);
    if (mappingId == null) {
      return undefined;
    }
    let stale = false;
    StandardizedApi.get(API_ENDPOINTS.ADMIN.MAPPINGS.MONTHLY_SUBSCRIPTION_REFUND_PREVIEW(mappingId))
      .then((response) => {
        const data = response?.data ?? response;
        if (data?.blockReason) {
          return { preview: null, error: data.blockReason };
        }
        return data?.refundAmount == null
          ? { preview: null, error: MONTHLY_SUBSCRIPTION_UI.REFUND_FAILED }
          : { preview: data, error: '' };
      })
      .catch((error) => ({ preview: null, error: toErrorMessage(error, MONTHLY_SUBSCRIPTION_UI.REFUND_FAILED) }))
      .then((next) => {
        if (!stale) {
          setState(next);
        }
      });
    return () => {
      stale = true;
    };
  }, [mappingId]);

  return state;
}
