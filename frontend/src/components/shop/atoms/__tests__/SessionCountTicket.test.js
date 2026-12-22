/**
 * SessionCountTicket unit
 *
 * @author MindGarden
 * @since 2026-09-17
 */

import React from 'react';
import { render, screen } from '@testing-library/react';
import SessionCountTicket from '../SessionCountTicket';
import MallSessionChip from '../MallSessionChip';
import { SHOP_SESSION_COUNT_COPY } from '../../../../constants/clientShopConstants';

describe('SessionCountTicket', () => {
  test('renders package session count label', () => {
    render(<SessionCountTicket sessionCount={10} testId="ticket-10" />);
    const el = screen.getByTestId('ticket-10');
    expect(el).toHaveAttribute('data-session-count', '10');
    expect(el).toHaveTextContent('10회');
    expect(el).toHaveTextContent('패키지');
  });

  test('renders single session label', () => {
    render(<SessionCountTicket sessionCount={1} />);
    expect(screen.getByTestId('shop-session-count-ticket')).toHaveTextContent('단회기');
  });
});

describe('0회기(심리 검사) 표기', () => {
  test('SessionCountTicket — 0 은 「회기 없음」, 1회로 위장하지 않음', () => {
    render(<SessionCountTicket sessionCount={0} testId="ticket-0" />);
    const el = screen.getByTestId('ticket-0');
    expect(el).toHaveAttribute('data-session-count', '0');
    expect(el).toHaveTextContent(SHOP_SESSION_COUNT_COPY.NONE);
    expect(el).not.toHaveTextContent('단회기');
  });

  test('MallSessionChip — 0 은 「회기 없음」', () => {
    render(<MallSessionChip sessionCount={0} testId="chip-0" />);
    const el = screen.getByTestId('chip-0');
    expect(el).toHaveAttribute('data-session-count', '0');
    expect(el).toHaveTextContent(SHOP_SESSION_COUNT_COPY.NONE);
    expect(el).not.toHaveTextContent('0회기');
  });
});
