import { useEffect, useState } from 'react';
import { API_ENDPOINTS } from '../constants/apiEndpoints';
import { MONTHLY_SUBSCRIPTION_UI } from '../constants/monthlySubscription';
import { toErrorMessage } from '../utils/safeDisplay';
import StandardizedApi from '../utils/standardizedApi';

/**
 * 회기권 부분 환불 미리보기 — 환불액을 서버에서 받아 온다.
 * 로컬 packagePrice/currentTotalSessions 비례 계산을 쓰지 않는다.
 *
 * @author CoreSolution
 * @since 2027-01-01
 */

const IDLE = Object.freeze({ preview: null, error: '' });

/**
 * @param {number|null|undefined} mappingId 회기권 매핑 ID. 비어 있으면 요청하지 않는다
 * @param {number|null|undefined} refundSessions 환불 회기 수. 1 미만이면 요청하지 않는다
 * @returns {{ preview: { refundSessions: number, refundAmount: number, perSessionPrice?: number }|null, error: string }}
 *   preview 는 조회 성공 시에만 있고, error 는 조회 실패 사유이다. 둘 다 비면 확인 중이다.
 *   perSessionPrice 는 결제액÷원래 총회기 단가(서버 SSOT)이다
 */
export function useSessionPassRefundPreview(mappingId, refundSessions) {
  const [state, setState] = useState(IDLE);

  useEffect(() => {
    setState(IDLE);
    if (mappingId == null || refundSessions == null || refundSessions < 1) {
      return undefined;
    }
    let stale = false;
    StandardizedApi.get(API_ENDPOINTS.ADMIN.MAPPINGS.PARTIAL_REFUND_PREVIEW(mappingId, refundSessions))
      .then((response) => {
        const data = response?.data ?? response;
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
  }, [mappingId, refundSessions]);

  return state;
}
