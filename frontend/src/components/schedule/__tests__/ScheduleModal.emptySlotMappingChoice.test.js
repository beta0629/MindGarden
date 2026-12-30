/**
 * 빈 칸 예약: 실제 ClientSelectionStep(API 모의) → 내담자 선택 → 「차감할 배정」.
 */
import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import ScheduleModal from '../ScheduleModal';
import StandardizedApi from '../../../utils/standardizedApi';
import csrfTokenManager from '../../../utils/csrfTokenManager';

jest.mock('react-i18next', () => ({
  __esModule: true,
  useTranslation: () => ({ t: (key) => key }),
  initReactI18next: { type: '3rdParty', init: jest.fn() }
}));

jest.mock('../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: {
    get: jest.fn(() => Promise.resolve({ consultants: [] })),
    post: jest.fn(() => Promise.resolve({ data: { candidates: [] } }))
  }
}));

jest.mock('../../../utils/notification', () => ({
  __esModule: true,
  default: { success: jest.fn(), error: jest.fn(), warning: jest.fn(), show: jest.fn() }
}));

jest.mock('../../../contexts/SessionContext', () => ({
  __esModule: true,
  useSession: () => ({ setModalOpen: jest.fn() })
}));

jest.mock('../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children, actions }) => (isOpen ? (
    <div data-testid="unified-modal">{children}{actions}</div>
  ) : null)
}));

jest.mock('../steps/ConsultantSelectionStep', () => ({
  __esModule: true,
  default: ({ onConsultantSelect }) => (
    <button
      type="button"
      data-testid="pick-consultant"
      onClick={() => onConsultantSelect({ id: 130, originalId: 130, name: '상담사A' })}
    >
      상담사 선택
    </button>
  )
}));

jest.mock('../../admin/MappingCreationModal', () => ({
  __esModule: true,
  default: () => null
}));

jest.mock('../ScheduleTimeSelectionPanel', () => ({
  __esModule: true,
  default: () => <div data-testid="time-selection-panel" />
}));

jest.mock('../../../utils/csrfTokenManager', () => ({
  __esModule: true,
  default: { post: jest.fn() }
}));

const mappingCheckResponse = {
  ok: true,
  status: 200,
  statusText: 'OK',
  json: async() => ({
    success: true,
    data: {
      hasMapping: true,
      remainingSessions: 4,
      packageName: '월정액',
      mappingStatus: 'ACTIVE',
      totalSessions: 4
    }
  })
};

const clientsPayload = {
  success: true,
  data: {
    mappings: [
      {
        id: 501,
        client: { id: 77, name: '내담자B' },
        remainingSessions: 4,
        packageName: '월정액',
        paymentStatus: 'APPROVED',
        totalSessions: 4,
        usedSessions: 0
      }
    ]
  }
};

const originalFetch = global.fetch;

describe('ScheduleModal — 빈 칸 → 실제 ClientSelectionStep → 차감할 배정', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    csrfTokenManager.post.mockResolvedValue(mappingCheckResponse);
    global.fetch = jest.fn((url) => {
      const path = String(url);
      if (path.includes('/api/v1/admin/mappings/consultant/') && path.includes('/clients')) {
        return Promise.resolve({
          ok: true,
          json: () => Promise.resolve(clientsPayload)
        });
      }
      return Promise.resolve({ ok: true, json: () => Promise.resolve({ data: { mappings: [] } }) });
    });
    StandardizedApi.get.mockResolvedValue({ data: [] });
    StandardizedApi.post.mockResolvedValue({
      data: {
        candidates: [
          { mappingId: 501, packageName: '월 정액', usageType: 'MONTHLY_SUBSCRIPTION' },
          { mappingId: 502, packageName: '10회기', usageType: 'SESSION_PASS' }
        ]
      }
    });
  });

  afterEach(() => {
    global.fetch = originalFetch;
  });

  test('빈 칸에서 상담사·내담자를 고르면 clients 조회 후 차감할 배정 드롭다운이 보인다', async() => {
    render(
      <ScheduleModal
        isOpen
        onClose={jest.fn()}
        selectedDate={new Date(2026, 11, 30)}
        userRole="ADMIN"
        userId={1}
        onScheduleCreated={jest.fn()}
      />
    );

    expect(global.fetch).not.toHaveBeenCalled();
    fireEvent.click(screen.getByTestId('pick-consultant'));

    await waitFor(() => {
      expect(global.fetch).toHaveBeenCalledWith(
        expect.stringContaining('/api/v1/admin/mappings/consultant/130/clients'),
        expect.objectContaining({ method: 'GET', credentials: 'include' })
      );
    });

    expect(await screen.findByText('내담자를 선택하세요')).toBeInTheDocument();
    const selectButton = await screen.findByRole('button', { name: '내담자B 선택' });
    await waitFor(() => expect(selectButton).toBeEnabled());
    expect(screen.queryByText('차감할 배정')).not.toBeInTheDocument();

    fireEvent.click(selectButton);

    const expectedCheck = { consultantId: 130, clientId: 77, date: '2026-12-30' };
    await waitFor(() => {
      expect(StandardizedApi.post).toHaveBeenCalledWith('/api/v1/schedules/client/mapping/check', expectedCheck);
    });
    expect(csrfTokenManager.post).toHaveBeenCalledWith('/api/v1/schedules/client/mapping/check', expectedCheck);

    expect(await screen.findByText('차감할 배정')).toBeInTheDocument();
    fireEvent.click(screen.getByText('회기권과 월 정액이 함께 있습니다. 예약에 쓸 배정을 선택해 주세요.'));
    expect(await screen.findByText('월 정액')).toBeInTheDocument();
    fireEvent.click(screen.getByText('10회기'));

    await waitFor(() => expect(screen.getByTestId('schedule-booking-mapping-id')).toHaveTextContent('502'));
  });
});
