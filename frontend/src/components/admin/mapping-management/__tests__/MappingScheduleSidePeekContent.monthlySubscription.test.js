/**
 * MappingScheduleSidePeekContent — 월 정액 이용 기간·소멸 회기·회기 배분 표시.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import MappingScheduleSidePeekContent from '../integrated-schedule/molecules/MappingScheduleSidePeekContent';
import { USER_ROLES } from '../../../../constants/roles';
import { MAPPING_STATUS } from '../../../../constants/mapping';
import { API_ENDPOINTS } from '../../../../constants/apiEndpoints';
import StandardizedApi from '../../../../utils/standardizedApi';

jest.mock('react-i18next', () => ({
  __esModule: true,
  useTranslation: () => ({
    t: (key) => key
  })
}));

jest.mock('../../../../utils/safeDisplay', () => {
  const actual = jest.requireActual('../../../../utils/safeDisplay');
  return {
    __esModule: true,
    ...actual,
    toDisplayString: (v, fallback = '') => (v == null || v === '' ? fallback : String(v)),
    toErrorMessage: (err, fallback) => err?.message || fallback
  };
});

jest.mock('../../../../utils/packagePricing', () => ({
  __esModule: true,
  parseCombinedPackageName: () => [],
  resolveMappingPackageDisplayName: (mapping) => {
    if (mapping == null || typeof mapping !== 'object') {
      return '';
    }
    const display = mapping.displayPackageName != null ? String(mapping.displayPackageName).trim() : '';
    if (display) {
      return display;
    }
    return mapping.packageName != null ? String(mapping.packageName).trim() : '';
  }
}));

jest.mock('../../../common/ActionButton', () => ({
  __esModule: true,
  default: ({ children, onClick, disabled, 'data-testid': testId }) => (
    <button type="button" data-testid={testId} onClick={onClick} disabled={disabled}>
      {children}
    </button>
  )
}));

jest.mock('../../../common/SafeText', () => ({
  __esModule: true,
  default: ({ children }) => <span>{children}</span>
}));

jest.mock('../../../common/StatusBadge', () => ({
  __esModule: true,
  default: ({ status, children }) => (
    <span data-testid="status-badge" data-status={status}>{children ?? status}</span>
  )
}));

jest.mock('../../../../utils/codeHelper', () => ({
  __esModule: true,
  getMappingStatusKoreanNameSync: (status) => status || '—'
}));

jest.mock('../integrated-schedule/molecules/VehiclePlateQuickRegisterModal', () => ({
  __esModule: true,
  default: () => null
}));

jest.mock('../../session-transfer-history/SessionTransferHistorySection', () => ({
  __esModule: true,
  default: () => null
}));

jest.mock('../integrated-schedule/molecules/SidePeekBillingScheduleAccordion', () => ({
  __esModule: true,
  default: () => null
}));

jest.mock('../integrated-schedule/molecules/SidePeekMonthlyBillingSummary', () => ({
  __esModule: true,
  default: () => null
}));

jest.mock('../../../common/CustomSelect', () => ({
  __esModule: true,
  default: () => null
}));

jest.mock('../../../common/MGButton', () => ({
  __esModule: true,
  default: ({ children, onClick, disabled, 'data-testid': testId }) => (
    <button
      type="button"
      data-testid={testId}
      onClick={onClick}
      disabled={disabled}
    >
      {children}
    </button>
  )
}));

jest.mock('../../../erp/common/erpMgButtonProps', () => ({
  __esModule: true,
  buildErpMgButtonClassName: () => '',
  ERP_MG_BUTTON_LOADING_TEXT: '저장 중'
}));

jest.mock('../../../../utils/notification', () => ({
  __esModule: true,
  default: {
    success: jest.fn(),
    error: jest.fn()
  }
}));

jest.mock('../../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: {
    get: jest.fn(),
    put: jest.fn(),
    post: jest.fn()
  }
}));

jest.mock('../../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, title, children, actions }) => (
    isOpen ? (
      <div data-testid="unified-modal">
        <h2>{title}</h2>
        {children}
        <div>{actions}</div>
      </div>
    ) : null
  )
}));

jest.mock('../../../../utils/sessionSuccessionOptions', () => ({
  __esModule: true,
  mapSessionSuccessionConsultantOptions: () => []
}));

const monthlyMapping = {
  id: 101,
  clientId: 1,
  clientName: '내담자',
  consultantId: 2,
  consultantName: '상담사',
  status: MAPPING_STATUS.ACTIVE,
  usageType: 'MONTHLY_SUBSCRIPTION',
  usagePeriodStart: '2027-03-01',
  usagePeriodEnd: '2027-03-31',
  totalSessions: 5,
  remainingSessions: 2,
  expiredSessions: null,
  packageName: '월 정액'
};

const ALLOCATION_URL = API_ENDPOINTS.ADMIN.MAPPINGS.SESSION_ALLOCATIONS(monthlyMapping.id);

const renderPeek = (overrides = {}) => render(
  <MappingScheduleSidePeekContent mapping={{ ...monthlyMapping, ...overrides }} userRole={USER_ROLES.CONSULTANT} />
);

describe('MappingScheduleSidePeekContent 월 정액', () => {
  beforeEach(() => {
    StandardizedApi.get.mockReset();
    StandardizedApi.get.mockResolvedValue({
      allocated: true,
      allocations: [{ consultantId: 2, consultantName: '상담사', assignedSessions: 2, usedSessions: 0, remainingSessions: 2 }]
    });
  });

  test('이용 중이면 기간·남은 회기·배분을 보이고 소멸은 보이지 않는다', async() => {
    renderPeek();

    expect(screen.getByTestId('side-peek-usage-period')).toHaveTextContent('2027-03-01 ~ 2027-03-31');
    expect(screen.getByTestId('side-peek-sessions-fact')).toHaveTextContent('2');
    expect(screen.queryByTestId('side-peek-expired-sessions')).not.toBeInTheDocument();
    expect(await screen.findByTestId('side-peek-session-allocation')).toBeInTheDocument();
  });

  test('소멸된 뒤에는 소멸 회기를 보이고, 남은 몫이 있는 것처럼 보이는 배분은 숨긴다', async() => {
    renderPeek({ status: MAPPING_STATUS.TERMINATED, remainingSessions: 0, expiredSessions: 2 });

    expect(screen.getByTestId('side-peek-sessions-fact')).toHaveTextContent('0');
    expect(screen.getByTestId('side-peek-expired-sessions')).toHaveTextContent('2회');
    await waitFor(() => expect(StandardizedApi.get).not.toHaveBeenCalledWith(ALLOCATION_URL));
    expect(screen.queryByTestId('side-peek-session-allocation')).not.toBeInTheDocument();
  });

  test('회기권은 이용 기간을 보이지 않는다', async() => {
    renderPeek({ usageType: 'SESSION_PASS', usagePeriodStart: null, usagePeriodEnd: null });

    expect(screen.queryByTestId('side-peek-usage-period')).not.toBeInTheDocument();
    expect(await screen.findByTestId('side-peek-session-allocation')).toBeInTheDocument();
  });
});
