/**
 * ScheduleModal — 이전 단계에서 상담사·내담자를 바꾸면 prefill mappingId를 비운다.
 */
import React from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import ScheduleModal from '../ScheduleModal';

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
  default: () => <div data-testid="consultant-selection-step" />
}));

jest.mock('../steps/ClientSelectionStep', () => ({
  __esModule: true,
  default: () => <div data-testid="client-selection-step" />
}));

jest.mock('../ScheduleTimeSelectionPanel', () => ({
  __esModule: true,
  default: () => <div data-testid="time-selection-panel" />
}));

const prefilled = {
  mappingId: 474,
  consultantId: 130,
  clientId: 77,
  consultantName: '상담사',
  clientName: '내담자',
  mappingStatus: 'ACTIVE',
  remainingSessions: 15
};

test('이전으로 내담자를 바꾸면 mappingId를 비운다', () => {
  render(
    <ScheduleModal
      isOpen
      onClose={jest.fn()}
      selectedDate={new Date(2026, 11, 17)}
      userRole="ADMIN"
      userId={1}
      onScheduleCreated={jest.fn()}
      preFilledMapping={prefilled}
    />
  );
  expect(screen.getByTestId('schedule-booking-mapping-id')).toHaveTextContent('474');
  fireEvent.click(screen.getByText('common.actions.prev'));
  expect(screen.getByTestId('client-selection-step')).toBeInTheDocument();
  expect(screen.getByTestId('schedule-booking-mapping-id')).toHaveTextContent(/^$/);
});

test('상담사 고정 경로는 이전으로 상담사를 바꾸지 않는다', () => {
  render(
    <ScheduleModal
      isOpen
      onClose={jest.fn()}
      selectedDate={new Date(2026, 11, 17)}
      userRole="ADMIN"
      userId={1}
      onScheduleCreated={jest.fn()}
      preFilledMapping={{ ...prefilled, consultantLocked: true }}
    />
  );
  expect(screen.queryByText('common.actions.prev')).not.toBeInTheDocument();
});
