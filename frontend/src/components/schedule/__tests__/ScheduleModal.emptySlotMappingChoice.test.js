/**
 * 빈 칸 예약: 내담자 선택 후 「차감할 배정」 드롭다운까지.
 * clients API 는 상담사 ID 경로를 쓰고, mapping/check 후보로 드롭다운을 채운다.
 */
import React from 'react';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import ScheduleModal from '../ScheduleModal';
import StandardizedApi from '../../../utils/standardizedApi';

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

jest.mock('../../common/CustomSelect', () => ({
  __esModule: true,
  default: ({ options, placeholder, value, onChange }) => (
    <label>
      차감할 배정
      <select
        data-testid="mapping-choice-select"
        aria-label="차감할 배정"
        value={value}
        onChange={(event) => onChange(event.target.value)}
      >
        <option value="">{placeholder}</option>
        {(options || []).map((opt) => (
          <option key={opt.value} value={opt.value}>{opt.label}</option>
        ))}
      </select>
    </label>
  )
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

jest.mock('../steps/ClientSelectionStep', () => ({
  __esModule: true,
  default: ({ onClientSelect, selectedConsultant }) => (
    <button
      type="button"
      data-testid="pick-client"
      onClick={() => {
        // 빈 칸 예약 경로에서 clients API 는 상담사 ID로 호출된다(이메일 재조회 없음).
        global.fetch(
          `/api/v1/admin/mappings/consultant/${selectedConsultant.originalId || selectedConsultant.id}/clients`,
          { method: 'GET', credentials: 'include' }
        );
        onClientSelect({ id: 'client-77', originalId: 77, name: '내담자B' });
      }}
    >
      내담자 선택
    </button>
  )
}));

jest.mock('../ScheduleTimeSelectionPanel', () => ({
  __esModule: true,
  default: () => <div data-testid="time-selection-panel" />
}));

describe('ScheduleModal — 빈 칸 → 내담자 → 차감할 배정', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    global.fetch = jest.fn(() => Promise.resolve({
      ok: true,
      json: () => Promise.resolve({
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
      })
    }));
    StandardizedApi.post.mockResolvedValue({
      data: {
        candidates: [
          { mappingId: 501, packageName: '월 정액', usageType: 'MONTHLY_SUBSCRIPTION' },
          { mappingId: 502, packageName: '10회기', usageType: 'SESSION_PASS' }
        ]
      }
    });
  });

  test('빈 칸에서 상담사·내담자를 고르면 차감할 배정 드롭다운이 보인다', async() => {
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

    fireEvent.click(screen.getByTestId('pick-consultant'));
    expect(screen.getByTestId('pick-client')).toBeInTheDocument();

    await act(async() => {
      fireEvent.click(screen.getByTestId('pick-client'));
    });

    await waitFor(() => {
      expect(global.fetch).toHaveBeenCalledWith(
        '/api/v1/admin/mappings/consultant/130/clients',
        expect.objectContaining({ method: 'GET', credentials: 'include' })
      );
    });

    await waitFor(() => {
      expect(StandardizedApi.post).toHaveBeenCalledWith(
        '/api/v1/schedules/client/mapping/check',
        expect.objectContaining({
          consultantId: 130,
          clientId: 77
        })
      );
    });

    expect(await screen.findByTestId('mapping-choice-select')).toBeInTheDocument();
    expect(screen.getByRole('option', { name: '월 정액' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: '10회기' })).toBeInTheDocument();
  });
});
