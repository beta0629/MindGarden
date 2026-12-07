/**
 * ScheduleDetailModal — 완료(COMPLETED)·취소(CANCELLED) → BOOKED 「다시 예약」 역할 게이트.
 *
 * 관리자·사무원만 되돌리기 버튼 노출. 상담사에게는 숨기고 상담 로그 버튼은 유지.
 *
 * @author MindGarden
 * @since 2026-12-07
 */

import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';

const mockNavigate = jest.fn();
const mockGet = jest.fn();
let mockSessionUser = { id: 1, role: 'ADMIN' };

jest.mock('react-router-dom', () => ({
  __esModule: true,
  useNavigate: () => mockNavigate
}));

jest.mock('react-i18next', () => ({
  __esModule: true,
  useTranslation: () => ({
    t: (key) => {
      const scheduleKo = require('../../../locales/ko/schedule.json');
      const match = /^schedule:(.+)$/.exec(String(key));
      if (!match) {
        return key;
      }
      const resolved = match[1]
        .split('.')
        .reduce((acc, part) => (acc == null ? undefined : acc[part]), scheduleKo);
      return resolved ?? key;
    },
    i18n: { language: 'ko' }
  })
}));

jest.mock('../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: {
    get: (...args) => mockGet(...args),
    put: jest.fn(),
    post: jest.fn()
  }
}));

jest.mock('../../../utils/commonCodeApi', () => ({
  __esModule: true,
  getCommonCodes: jest.fn(() => Promise.resolve([]))
}));

jest.mock('../../../utils/notification', () => ({
  __esModule: true,
  default: { success: jest.fn(), error: jest.fn(), warning: jest.fn(), show: jest.fn() }
}));

jest.mock('../../../contexts/SessionContext', () => ({
  __esModule: true,
  SessionContext: { Consumer: ({ children }) => children({}) },
  useSession: () => ({ user: mockSessionUser })
}));

jest.mock('../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children, actions }) => (isOpen ? (
    <div data-testid="unified-modal">
      <div data-testid="unified-modal-body">{children}</div>
      <div data-testid="unified-modal-actions">{actions}</div>
    </div>
  ) : null)
}));

jest.mock('../ScheduleClientNotesSection', () => ({
  __esModule: true,
  default: () => <div data-testid="client-notes-stub" />
}));

jest.mock('../molecules/SchedulePartyQuickViewModal', () => ({
  __esModule: true,
  default: () => <div data-testid="party-quick-view-stub" />
}));

jest.mock('../../admin/mapping-management/integrated-schedule/molecules/VehiclePlateQuickRegisterModal', () => ({
  __esModule: true,
  default: () => <div data-testid="vehicle-plate-stub" />
}));

jest.mock('../../consultant/molecules/ClientSummaryField', () => ({
  __esModule: true,
  default: () => <div data-testid="client-summary-stub" />
}));

jest.mock('../../ui/Card/index', () => ({
  __esModule: true,
  ProfileCard: ({ children }) => <div data-testid="profile-card-stub">{children}</div>
}));

import ScheduleDetailModal from '../ScheduleDetailModal';

const buildSchedule = (overrides = {}) => ({
  id: 9391,
  clientId: 4700,
  consultantId: 41,
  clientName: '내담자',
  consultantName: '상담사',
  date: '2026-09-10',
  sessionDate: '2026-09-10',
  startTime: '12:00',
  endTime: '13:00',
  consultationType: 'INDIVIDUAL',
  status: 'COMPLETED',
  statusCode: 'COMPLETED',
  ...overrides
});

const renderModal = (schedule) => render(
  <ScheduleDetailModal
    isOpen
    onClose={jest.fn()}
    scheduleData={schedule}
    onScheduleUpdated={jest.fn()}
    onConsultationLogOpen={jest.fn()}
  />
);

describe.each([
  ['ADMIN', { id: 1, role: 'ADMIN' }, true],
  ['STAFF', { id: 2, role: 'STAFF' }, true],
  ['CONSULTANT', { id: 41, role: 'CONSULTANT' }, false]
])('ScheduleDetailModal BOOKED 되돌리기 역할 게이트 (%s)', (_label, sessionUser, expectRevert) => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockSessionUser = sessionUser;
    mockGet.mockResolvedValue({ records: [] });
  });

  test('COMPLETED — 되돌리기 버튼 노출 여부', async() => {
    renderModal(buildSchedule({ status: 'COMPLETED', statusCode: 'COMPLETED' }));

    await waitFor(() => {
      expect(screen.getByTestId('unified-modal-actions')).toBeInTheDocument();
    });

    if (expectRevert) {
      expect(screen.getByTestId('schedule-detail-revert-to-booked')).toBeInTheDocument();
      expect(screen.getByTestId('schedule-detail-revert-to-booked')).toHaveTextContent('다시 예약');
    } else {
      expect(screen.queryByTestId('schedule-detail-revert-to-booked')).not.toBeInTheDocument();
      expect(screen.queryByText('다시 예약')).not.toBeInTheDocument();
    }
  });

  test('CANCELLED — 되돌리기 버튼 노출 여부', async() => {
    renderModal(buildSchedule({ status: 'CANCELLED', statusCode: 'CANCELLED' }));

    await waitFor(() => {
      expect(screen.getByTestId('unified-modal-actions')).toBeInTheDocument();
    });

    if (expectRevert) {
      expect(screen.getByTestId('schedule-detail-revert-to-booked')).toBeInTheDocument();
      expect(screen.getByTestId('schedule-detail-revert-to-booked')).toHaveTextContent('다시 예약');
    } else {
      expect(screen.queryByTestId('schedule-detail-revert-to-booked')).not.toBeInTheDocument();
      expect(screen.queryByText('다시 예약')).not.toBeInTheDocument();
    }
  });
});

describe('ScheduleDetailModal COMPLETED — 상담사 상담일지 유지·되돌리기만 숨김', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockSessionUser = { id: 41, role: 'CONSULTANT' };
    mockGet.mockResolvedValue({ records: [] });
  });

  test('상담일지 작성은 유지하고 되돌리기만 숨긴다', async() => {
    renderModal(buildSchedule({ status: 'COMPLETED', statusCode: 'COMPLETED' }));

    await waitFor(() => {
      expect(screen.getByTestId('schedule-detail-write-consultation-log-completed')).toBeInTheDocument();
    });
    expect(screen.getByTestId('schedule-detail-write-consultation-log-completed'))
      .toHaveTextContent('상담일지 작성');
    expect(screen.queryByTestId('schedule-detail-revert-to-booked')).not.toBeInTheDocument();
  });
});
