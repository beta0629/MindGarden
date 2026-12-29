/**
 * 월 정액 배정 미리보기 — 종료일·회기 수를 서버에서 받아 온다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import { useEffect, useState } from 'react';
import { API_ENDPOINTS } from '../constants/apiEndpoints';
import { MONTHLY_SUBSCRIPTION_UI } from '../constants/monthlySubscription';
import { toErrorMessage } from '../utils/safeDisplay';
import StandardizedApi from '../utils/standardizedApi';

const IDLE = Object.freeze({ plan: null, loading: false, error: '' });

/**
 * @param {{ packageCode: string|null, usagePeriodStart: string, consultationWeekday: number|null }} input
 *   하나라도 비어 있으면 요청하지 않는다
 * @returns {{ plan: object|null, loading: boolean, error: string }}
 */
export function useMonthlySubscriptionPreview({ packageCode, usagePeriodStart, consultationWeekday }) {
  const [state, setState] = useState(IDLE);

  useEffect(() => {
    if (!packageCode || !usagePeriodStart || !consultationWeekday) {
      setState(IDLE);
      return undefined;
    }
    let stale = false;
    setState({ plan: null, loading: true, error: '' });
    StandardizedApi.post(API_ENDPOINTS.ADMIN.MAPPINGS.MONTHLY_SUBSCRIPTION_PREVIEW, {
      packageCode,
      usagePeriodStart,
      consultationWeekday
    }).then((response) => {
      if (!stale) {
        setState({ plan: response?.data ?? response ?? null, loading: false, error: '' });
      }
    }).catch((error) => {
      if (!stale) {
        setState({
          plan: null,
          loading: false,
          error: toErrorMessage(error, MONTHLY_SUBSCRIPTION_UI.PREVIEW_FAILED)
        });
      }
    });
    return () => {
      stale = true;
    };
  }, [packageCode, usagePeriodStart, consultationWeekday]);

  return state;
}
