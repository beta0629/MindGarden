/**
 * 월 정액 배정 미리보기 — 종료일·회기 수 또는 회기권 소진 후 시작 안내를 서버에서 받아 온다.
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
 * @param {{
 *   packageCode: string|null,
 *   usagePeriodStart: string,
 *   consultationWeekday: number|null,
 *   consultantId?: number|null,
 *   clientId?: number|null,
 *   allowDeferredWithoutStart?: boolean
 * }} input 패키지가 비어 있으면 요청하지 않는다. 회기권 잔여 대기 미리보기는 시작일 없이 clientId 만으로
 *   요청할 수 있다({@code allowDeferredWithoutStart}). 요일은 직접 고른 값만 넘긴다.
 * @returns {{ plan: object|null, loading: boolean, error: string }}
 */
export function useMonthlySubscriptionPreview({
  packageCode,
  usagePeriodStart,
  consultationWeekday,
  consultantId,
  clientId,
  allowDeferredWithoutStart = false
}) {
  const [state, setState] = useState(IDLE);

  useEffect(() => {
    const canPreviewWithoutStart = Boolean(allowDeferredWithoutStart && clientId);
    if (!packageCode || (!usagePeriodStart && !canPreviewWithoutStart)) {
      setState(IDLE);
      return undefined;
    }
    let stale = false;
    setState({ plan: null, loading: true, error: '' });
    StandardizedApi.post(API_ENDPOINTS.ADMIN.MAPPINGS.MONTHLY_SUBSCRIPTION_PREVIEW, {
      packageCode,
      ...(usagePeriodStart && { usagePeriodStart }),
      ...(consultationWeekday && { consultationWeekday }),
      ...(consultantId && clientId && { consultantId, clientId }),
      ...(!consultantId && clientId && { clientId })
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
  }, [
    packageCode,
    usagePeriodStart,
    consultationWeekday,
    consultantId,
    clientId,
    allowDeferredWithoutStart
  ]);

  return state;
}
