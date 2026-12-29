/**
 * ScheduleDetailModal — 예약 취소 시 취소 구분(센터 사정·내담자 사정·기타) 전달.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';

const mockNavigate = jest.fn();
const mockGet = jest.fn();
const mockPut = jest.fn();
const mockSessionUser = { id: 1, role: 'ADMIN' };

jest.mock('react-router-dom', () => ({
  __esModule: true,
  useNavigate: () => mockNavigate
}));

jest.mock('react-i18next', () => ({
  __esModule: true,
  useTranslation: () => ({
    t: (key, params) => {
      const scheduleKo = require('../../../locales/ko/schedule.json');
      const match = /^schedule:(.+)$/.exec(String(key));
      if (!match) {
        return key;
      }
      const resolved = match[1]
        .split('.')
        .reduce((acc, part) => (acc == null ? undefined : acc[part]), scheduleKo);
      if (typeof resolved !== 'string') {
        return key;
      }
      return resolved.replace(/\{\{(\w+)\}\}/g, (_m, name) => String(params?.[name] ?? ''));
    },
    i18n: { language: 'ko' }
  })
}));

jest.mock('../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: {
    get: (...args) => mockGet(...args),
    put: (...args) => mockPut(...args),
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
import notificationManager from '../../../utils/notification';
import scheduleKo from '../../../locales/ko/schedule.json';

const buildSchedule = () => ({
  id: 9501,
  clientId: 4701,
  consultantId: 41,
  mappingId: 801,
  clientName: '내담자',
  consultantName: '상담사',
  date: '2099-01-10',
  startTime: '12:00',
  endTime: '13:00',
  consultationType: 'INDIVIDUAL',
  status: 'BOOKED',
  statusCode: 'BOOKED'
});

const openCancelDialog = async() => {
  render(
    <ScheduleDetailModal isOpen onClose={jest.fn()} scheduleData={buildSchedule()} onScheduleUpdated={jest.fn()} />
  );
  fireEvent.click(await screen.findByRole('button', { name: scheduleKo.ScheduleDetailModal.t_7f40dc74 }));
  return screen.findByTestId('schedule-cancel-category');
};

const submitCancel = async() => {
  const buttons = screen.getAllByRole('button', { name: scheduleKo.ScheduleDetailModal.t_dd7bb7ae });
  fireEvent.click(buttons[buttons.length - 1]);
  await waitFor(() => expect(notificationManager.success).toHaveBeenCalled());
};

describe('ScheduleDetailModal 취소 구분', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockGet.mockResolvedValue({ records: [] });
    mockPut.mockResolvedValue({ scheduleId: 9501 });
  });

  test.each([
    ['센터 사정', 'CENTER'],
    ['내담자 사정', 'CLIENT'],
    ['기타', 'OTHER']
  ])('「%s」을 고르면 cancellationCategory=%s 를 보낸다', async(label, category) => {
    const group = await openCancelDialog();
    expect(group).not.toHaveTextContent(/CENTER|CLIENT|OTHER/);
    fireEvent.click(screen.getByRole('radio', { name: label }));
    await submitCancel();

    expect(mockPut).toHaveBeenCalledWith(
      '/api/v1/schedules/9501',
      expect.objectContaining({ status: 'CANCELLED', cancellationCategory: category })
    );
  });

  test('고르지 않으면 취소 구분을 보내지 않는다', async() => {
    await openCancelDialog();
    await submitCancel();

    const [, body] = mockPut.mock.calls[0];
    expect(body.status).toBe('CANCELLED');
    expect(body).not.toHaveProperty('cancellationCategory');
  });
});
