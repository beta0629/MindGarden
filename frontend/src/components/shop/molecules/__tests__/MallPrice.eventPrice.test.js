/**
 * MallPrice · MallEventPriceTag — 이벤트가 표시(정상가 취소선 + 배지)
 *
 * @author MindGarden
 * @since 2026-12-23
 */

import React from 'react';
import { render, screen } from '@testing-library/react';
import MallPrice from '../MallPrice';
import MallEventPriceTag from '../../atoms/MallEventPriceTag';

describe('MallPrice 이벤트가', () => {
  test('정상가가 더 크면 취소선 정상가와 배지를 함께 표시', () => {
    const { container } = render(
      <MallPrice amountMinor={45000} listPriceMinor={60000} badgeLabel="25% 할인" sessionCount={1} />
    );
    expect(container.querySelector('s.client-mall-price__list').textContent).toBe('60,000원');
    expect(screen.getByText('25% 할인')).toBeInTheDocument();
    expect(container.querySelector('.client-mall-price__num').textContent).toBe('45,000');
  });

  test('정상가 없음·동일하면 기존 가격만 표시', () => {
    const { container, rerender } = render(<MallPrice amountMinor={60000} sessionCount={1} />);
    expect(container.querySelector('.client-mall-price__event')).toBeNull();
    rerender(<MallPrice amountMinor={60000} listPriceMinor={60000} badgeLabel="x" sessionCount={1} />);
    expect(container.querySelector('.client-mall-price__event')).toBeNull();
  });
});

describe('MallEventPriceTag', () => {
  const line = {
    unitPriceMinor: 50000,
    listPriceMinor: 60000,
    eventPriceMinor: 50000,
    eventDiscountType: 'AMOUNT',
    eventDiscountValue: 10000
  };

  test('줄 합계 기준 정상가 × 수량 + 배지', () => {
    const { container } = render(<MallEventPriceTag line={line} quantity={2} />);
    expect(container.querySelector('s').textContent).toBe('120,000원');
    expect(screen.getByText('10,000원 할인')).toBeInTheDocument();
  });

  test('이벤트 미적용 줄은 렌더하지 않음', () => {
    const { container } = render(<MallEventPriceTag line={{ unitPriceMinor: 60000 }} />);
    expect(container).toBeEmptyDOMElement();
  });
});
