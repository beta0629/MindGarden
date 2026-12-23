/**
 * MallPrice — 「850,000원」 + 회당 단가 (₩ 미사용).
 * 이벤트가 적용 시 정상가 취소선 + 할인 배지를 함께 표시한다.
 *
 * @author MindGarden
 * @since 2026-09-29
 */

import React from 'react';
import PropTypes from 'prop-types';
import { CLIENT_MALL_COPY } from '../../../constants/clientMallConstants';
import { formatMallNumber, formatMallWon, resolvePerSessionMinor } from '../../../utils/clientMall';

/**
 * @param {{
 *   amountMinor: number,
 *   sessionCount?: number|string,
 *   size?: 'lg'|'md',
 *   listPriceMinor?: number|null,
 *   badgeLabel?: string|null
 * }} props listPriceMinor 가 amountMinor 보다 클 때만 정상가·배지를 그린다
 */
const MallPrice = ({
  amountMinor, sessionCount = 1, size = 'lg', listPriceMinor = null, badgeLabel = null
}) => {
  const perSession = resolvePerSessionMinor(amountMinor, sessionCount);
  const hasEvent = listPriceMinor != null && Number(listPriceMinor) > Number(amountMinor);
  return (
    <div className={`client-mall-price client-mall-price--${size}`}>
      {hasEvent ? (
        <p className="client-mall-price__event">
          <span className="sr-only">{CLIENT_MALL_COPY.LIST_PRICE_SR}</span>
          <s className="client-mall-price__list">{formatMallWon(listPriceMinor)}</s>
          {badgeLabel ? (
            <span className="client-mall-price__badge">{badgeLabel}</span>
          ) : null}
        </p>
      ) : null}
      <p className="client-mall-price__amount">
        {hasEvent ? <span className="sr-only">{CLIENT_MALL_COPY.EVENT_PRICE_SR}</span> : null}
        <span className="client-mall-price__num">{formatMallNumber(amountMinor)}</span>
        <span className="client-mall-price__unit">{CLIENT_MALL_COPY.WON_UNIT}</span>
      </p>
      {perSession != null ? (
        <p className="client-mall-price__per">
          {CLIENT_MALL_COPY.PER_SESSION_PREFIX}
          {formatMallWon(perSession)}
        </p>
      ) : null}
    </div>
  );
};

MallPrice.propTypes = {
  amountMinor: PropTypes.number.isRequired,
  sessionCount: PropTypes.oneOfType([PropTypes.number, PropTypes.string]),
  size: PropTypes.oneOf(['lg', 'md']),
  listPriceMinor: PropTypes.number,
  badgeLabel: PropTypes.string
};

export default MallPrice;
