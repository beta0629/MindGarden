/**
 * MallEventPriceTag — 장바구니·결제 줄의 정상가 취소선 + 할인 배지 (이벤트 미적용 줄은 렌더하지 않음)
 *
 * @author MindGarden
 * @since 2026-12-23
 */

import React from 'react';
import PropTypes from 'prop-types';
import { CLIENT_MALL_COPY } from '../../../constants/clientMallConstants';
import { formatMallWon } from '../../../utils/clientMall';
import { resolveShopEventDisplay } from '../../../utils/shopCatalogEventPricing';

/**
 * @param {{ line: object, quantity?: number, showBadge?: boolean }} props
 *   quantity 를 주면 정상가 × 수량(줄 합계 기준)으로 표시
 */
const MallEventPriceTag = ({ line, quantity = 1, showBadge = true }) => {
  const price = resolveShopEventDisplay(line);
  if (!price.hasEvent) {
    return null;
  }
  const qty = Number(quantity) > 0 ? Number(quantity) : 1;
  return (
    <span className="client-mall-event-tag">
      <span className="sr-only">{CLIENT_MALL_COPY.LIST_PRICE_SR}</span>
      <s className="client-mall-event-tag__list">{formatMallWon(price.listPriceMinor * qty)}</s>
      {showBadge && price.badgeLabel ? (
        <span className="client-mall-price__badge">{price.badgeLabel}</span>
      ) : null}
    </span>
  );
};

MallEventPriceTag.propTypes = {
  line: PropTypes.shape({
    unitPriceMinor: PropTypes.oneOfType([PropTypes.number, PropTypes.string]),
    listPriceMinor: PropTypes.number,
    eventPriceMinor: PropTypes.number,
    eventDiscountType: PropTypes.string,
    eventDiscountValue: PropTypes.number
  }).isRequired,
  quantity: PropTypes.number,
  showBadge: PropTypes.bool
};

export default MallEventPriceTag;
