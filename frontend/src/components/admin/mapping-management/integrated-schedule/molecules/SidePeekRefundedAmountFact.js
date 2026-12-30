/**
 * Side Peek — 환불 완료 배정의 저장된 환불 금액. 서버에 저장된 값이 없으면 렌더하지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-30
 */

import React, { useEffect, useState } from 'react';
import PropTypes from 'prop-types';
import StandardizedApi from '../../../../../utils/standardizedApi';
import { API_ENDPOINTS } from '../../../../../constants/apiEndpoints';
import { MONTHLY_SUBSCRIPTION_UI } from '../../../../../constants/monthlySubscription';
import { resolveStoredRefundAmount } from '../../../../../utils/monthlySubscription';
import SafeText from '../../../../common/SafeText';

const SidePeekRefundedAmountFact = ({ mappingId }) => {
  const [amount, setAmount] = useState(null);

  useEffect(() => {
    let cancelled = false;
    Promise.resolve()
      .then(() => StandardizedApi.get(API_ENDPOINTS.ADMIN.MAPPINGS.AMOUNT_INFO(mappingId)))
      .then((res) => {
        if (!cancelled) {
          setAmount(resolveStoredRefundAmount(res?.data ?? res));
        }
      })
      .catch(() => {
        if (!cancelled) {
          setAmount(null);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [mappingId]);

  if (amount == null) {
    return null;
  }
  return (
    <div className="integrated-schedule-side-peek-stub__fact">
      <dt>{MONTHLY_SUBSCRIPTION_UI.REFUND_TITLE}</dt>
      <dd data-testid="side-peek-refunded-amount">
        <SafeText>{`${amount.toLocaleString('ko-KR')}${MONTHLY_SUBSCRIPTION_UI.WON_SUFFIX}`}</SafeText>
      </dd>
    </div>
  );
};

SidePeekRefundedAmountFact.propTypes = {
  mappingId: PropTypes.oneOfType([PropTypes.number, PropTypes.string]).isRequired
};

export default SidePeekRefundedAmountFact;
