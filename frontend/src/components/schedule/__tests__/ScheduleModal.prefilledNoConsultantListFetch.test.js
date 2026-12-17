/**
 * 통합스케줄 카드 「일정 등록」(prefill) 로 연 스케줄 생성 모달은 첫 렌더부터 시간 선택 단계다.
 * 이전에는 step 초기값 1 때문에 상담사 선택 단계가 잠깐 마운트되어 상담사 목록을 조회했고,
 * 그 조회 실패가 「상담사 목록을 불러올 수 없습니다.」 토스트로 보였다.
 */
import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import ScheduleModal from '../ScheduleModal';
import ConsultantSelectionStep from '../steps/ConsultantSelectionStep';
import StandardizedApi from '../../../utils/standardizedApi';
import notificationManager from '../../../utils/notification';

jest.mock('react-i18next', () => ({
  __esModule: true,
  useTranslation: () => ({ t: (key) => key }),
  initReactI18next: { type: '3rdParty', init: jest.fn() }
}));

jest.mock('../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: { get: jest.fn(() => Promise.resolve({ consultants: [] })), post: jest.fn() }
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

jest.mock('../steps/ConsultantSelectionStep', () => {
  const ReactLib = require('react');
  const mockMount = jest.fn();
  const Stub = () => {
    ReactLib.useEffect(() => {
      mockMount();
    }, []);
    return <div data-testid="consultant-selection-step" />;
  };
  Stub.mockMount = mockMount;
  return { __esModule: true, default: Stub };
});

jest.mock('../steps/ClientSelectionStep', () => ({
  __esModule: true,
  default: () => <div data-testid="client-selection-step" />
}));

jest.mock('../ScheduleTimeSelectionPanel', () => ({
  __esModule: true,
  default: () => <div data-testid="time-selection-panel" />
}));

const baseProps = {
  isOpen: true,
  onClose: jest.fn(),
  selectedDate: new Date(2026, 11, 17),
  selectedInfo: null,
  userRole: 'ADMIN',
  userId: 128,
  onScheduleCreated: jest.fn()
};

const prefilled = {
  mappingId: 474,
  consultantId: 130,
  clientId: 77,
  consultantName: '[TEST] Consultant',
  clientName: '[TEST] Client',
  mappingStatus: 'ACTIVE',
  remainingSessions: 15
};

describe('ScheduleModal — prefill 진입 시 상담사 목록 조회 없음', () => {
  let fetchSpy;
  let profilerRenders;
  beforeEach(() => {
    StandardizedApi.get.mockClear();
    notificationManager.error.mockClear();
    ConsultantSelectionStep.mockMount.mockClear();
    fetchSpy = jest.spyOn(global, 'fetch').mockResolvedValue({
      ok: true,
      status: 200,
      json: () => Promise.resolve({ success: true, data: { consultants: [] } })
    });
  });
  afterEach(() => {
    fetchSpy.mockRestore();
  });

  const consultantListCalls = () => fetchSpy.mock.calls
    .filter(([url]) => String(url).includes('/consultants/with-vacation')).length
    + StandardizedApi.get.mock.calls
      .filter(([url]) => String(url).includes('/consultants/with-vacation')).length;

  it.each([
    ['배분 상담사 카드(상담사 고정)', { ...prefilled, consultantLocked: true }],
    ['비배분 카드(prefill)', prefilled]
  ])('%s: 상담사 선택 단계를 마운트하지 않고 상담사 목록을 조회하지 않는다', async(_label, mapping) => {
    render(<ScheduleModal {...baseProps} preFilledMapping={mapping} />);
    expect(ConsultantSelectionStep.mockMount).not.toHaveBeenCalled();
    expect(screen.queryByTestId('consultant-selection-step')).not.toBeInTheDocument();
    expect(screen.getByTestId('time-selection-panel')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByTestId('time-selection-panel')).toBeInTheDocument();
    });
    expect(consultantListCalls()).toBe(0);
    expect(notificationManager.error).not.toHaveBeenCalledWith('상담사 목록을 불러올 수 없습니다.');
  });

  it('일반 일정 등록(prefill 없음)은 1단계 상담사 선택을 그대로 보여 준다', () => {
    render(<ScheduleModal {...baseProps} />);
    expect(screen.getByTestId('consultant-selection-step')).toBeInTheDocument();
    expect(ConsultantSelectionStep.mockMount).toHaveBeenCalledTimes(1);
    expect(screen.queryByTestId('time-selection-panel')).not.toBeInTheDocument();
  });
});
