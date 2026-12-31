/**
 * 월 정액 배정 미리보기 — 종료일·회기 수를 서버에서 받아 온다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import { useEffect, useState } from 'react';
import { API_ENDPOINTS } from '../constants/apiEndpoints';
import { MONTHLY_SUBSCRIPTION_UI } from '../constants/monthlySubscription';
import { isDeferredStartPreview } from '../utils/monthlySubscription';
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
 *   checkDeferredStart?: boolean
 * }} input checkDeferredStart 면 시작일 없이 회기 소진 후 시작인지만 묻는다.
 *   패키지나 시작일이 비어 있으면 요청하지 않는다. 요일은 직접 고른 값만 넘긴다 — 비우면 서버가 이어지는 직전
 *   월 정액의 요일이나 시작일의 요일을 정한다
 * @returns {{ plan: object|null, loading: boolean, error: string }}
 */
export function useMonthlySubscriptionPreview({
  packageCode, usagePeriodStart, consultationWeekday, consultantId, clientId, checkDeferredStart = false
}) {
  const [state, setState] = useState(IDLE);
  const deferredCheckOnly = Boolean(checkDeferredStart && clientId && !usagePeriodStart);
  // 대기 여부는 요일과 무관하므로 요일을 바꿀 때 다시 묻지 않는다.
  const requestedWeekday = deferredCheckOnly ? null : consultationWeekday;

  useEffect(() => {
    if (!packageCode || (!usagePeriodStart && !deferredCheckOnly)) {
      setState(IDLE);
      return undefined;
    }
    let stale = false;
    setState({ plan: null, loading: true, error: '' });
    StandardizedApi.post(API_ENDPOINTS.ADMIN.MAPPINGS.MONTHLY_SUBSCRIPTION_PREVIEW, {
      packageCode,
      ...(usagePeriodStart && { usagePeriodStart }),
      ...(requestedWeekday && { consultationWeekday: requestedWeekday }),
      ...(consultantId && clientId && { consultantId, clientId })
    }).then((response) => {
      if (!stale) {
        const plan = response?.data ?? response ?? null;
        setState(deferredCheckOnly && !isDeferredStartPreview(plan)
          ? IDLE
          : { plan, loading: false, error: '' });
      }
    }).catch((error) => {
      if (!stale && deferredCheckOnly) {
        // 대기가 아니면 서버가 시작일을 요구한다. 평소처럼 시작일을 고르게 한다.
        setState(IDLE);
      } else if (!stale) {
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
  }, [packageCode, usagePeriodStart, requestedWeekday, consultantId, clientId, deferredCheckOnly]);

  return state;
}
