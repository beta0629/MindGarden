/**
 * MappingDetailModal — 월 정액 이용 기간·남은 회기·소멸 회기 표시.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';

jest.mock('react-i18next', () => {
  const stableT = (key) => key;
  return {
    __esModule: true,
    useTranslation: () => ({ t: stableT })
  };
});

const mockApiGet = jest.fn();
jest.mock('../../../../utils/ajax', () => ({
  __esModule: true,
  apiGet: (...args) => mockApiGet(...args)
}));

jest.mock('../../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children }) => (isOpen ? <div role="dialog">{children}</div> : null)
}));

jest.mock('../../../common/MGButton', () => ({
  __esModule: true,
  default: ({ children, onClick }) => <button type="button" onClick={onClick}>{children}</button>
}));

import MappingDetailModal from '../MappingDetailModal';

const SESSIONS_TAB_KEY = 'admin:MappingDetailModal.t_8e5a3487';

const openSessionsTab = async(mapping) => {
  render(<MappingDetailModal isOpen onClose={jest.fn()} mapping={{ id: 501, packageName: '패키지', ...mapping }} />);
  fireEvent.click(await screen.findByText(SESSIONS_TAB_KEY));
};

const monthlyMapping = {
  usageType: 'MONTHLY_SUBSCRIPTION',
  usagePeriodStart: '2027-03-01',
  usagePeriodEnd: '2027-03-31',
  consultationWeekday: 1,
  totalSessions: 5,
  usedSessions: 3,
  remainingSessions: 2,
  expiredSessions: null
};

describe('MappingDetailModal 월 정액', () => {
  beforeEach(() => {
    mockApiGet.mockReset();
    mockApiGet.mockResolvedValue({ success: false });
  });

  test('이용 방식·기간·요일을 한글로 보이고 소멸 전에는 소멸 칸이 없다', async() => {
    await openSessionsTab(monthlyMapping);

    const monthly = screen.getByTestId('mapping-detail-monthly');
    expect(monthly).toHaveTextContent('월 정액');
    expect(monthly).toHaveTextContent('2027-03-01 ~ 2027-03-31');
    expect(monthly).not.toHaveTextContent('MONTHLY_SUBSCRIPTION');
    expect(screen.queryByTestId('mapping-detail-expired-sessions')).not.toBeInTheDocument();
  });

  test('소멸 회기는 사용 회기와 따로 표시한다', async() => {
    await openSessionsTab({ ...monthlyMapping, remainingSessions: 0, expiredSessions: 2 });

    expect(screen.getByTestId('mapping-detail-expired-sessions')).toHaveTextContent('2소멸');
    expect(screen.getByText('admin:MappingDetailModal.t_28e2e19c').parentElement).toHaveTextContent('3');
  });

  test('회기권은 기존 화면 그대로다', async() => {
    await openSessionsTab({ usageType: 'SESSION_PASS', totalSessions: 10, usedSessions: 4, remainingSessions: 6 });

    expect(screen.queryByTestId('mapping-detail-monthly')).not.toBeInTheDocument();
    expect(screen.queryByTestId('mapping-detail-expired-sessions')).not.toBeInTheDocument();
  });

  test('환불 완료 배정은 결제 탭에 amount-info 저장 환불액을 보인다', async() => {
    const PAYMENT_TAB_KEY = 'admin:MappingDetailModal.t_cc4993c8';
    mockApiGet.mockResolvedValue({ mappingId: 501, refundedAmount: 270000, isConsistent: true });
    render(
      <MappingDetailModal
        isOpen
        onClose={jest.fn()}
        mapping={{
          id: 501,
          packageName: '월정액',
          usageType: 'MONTHLY_SUBSCRIPTION',
          paymentStatus: 'REFUNDED',
          notes: '[부분 환불] 2026-12-30 10:00 - 사유: 요청, 환불 회기: 2회, 환불 금액: 180,000원, 남은 회기: 0회',
          packagePrice: 400000,
          paymentAmount: 400000
        }}
      />
    );
    fireEvent.click(await screen.findByText(PAYMENT_TAB_KEY));
    expect(await screen.findByTestId('mapping-detail-stored-refund-amount')).toHaveTextContent('270,000원');
  });

  test('환불 완료여도 amount-info 환불액이 없으면 금액을 숨긴다(notes 미사용)', async() => {
    const PAYMENT_TAB_KEY = 'admin:MappingDetailModal.t_cc4993c8';
    mockApiGet.mockResolvedValue({ mappingId: 502, isConsistent: true });
    render(
      <MappingDetailModal
        isOpen
        onClose={jest.fn()}
        mapping={{
          id: 502,
          packageName: '월정액',
          usageType: 'MONTHLY_SUBSCRIPTION',
          paymentStatus: 'REFUNDED',
          notes: '[부분 환불] 환불 금액: 180,000원',
          packagePrice: 400000,
          paymentAmount: 400000
        }}
      />
    );
    fireEvent.click(await screen.findByText(PAYMENT_TAB_KEY));
    expect(screen.queryByTestId('mapping-detail-stored-refund-amount')).not.toBeInTheDocument();
  });
});
