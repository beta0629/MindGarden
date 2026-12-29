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
});
