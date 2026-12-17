/**
 * MappingScheduleCard — Clinic-OS sidebar card v2.1 structure
 * SSOT: docs/design-system/clinic-os-sidebar-cards.md
 *
 * @author CoreSolution
 * @since 2026-09-09
 */

import React from 'react';
import { render, screen } from '@testing-library/react';
import MappingScheduleCard from '../MappingScheduleCard';

jest.mock('react-i18next', () => ({
  __esModule: true,
  useTranslation: () => ({ t: (key) => key }),
  initReactI18next: { type: '3rdParty', init: jest.fn() }
}));

jest.mock('../../../../../common/CardContainer', () => ({
  __esModule: true,
  default: ({ children }) => <div data-testid="card-container">{children}</div>
}));

jest.mock('../../molecules/CardActionGroup', () => ({
  __esModule: true,
  default: () => <div data-testid="card-action-group" />
}));

const MOCK_MAPPING = {
  id: 42,
  consultantName: '김상담',
  clientName: '이내담',
  status: 'ACTIVE',
  usedSessions: 2,
  totalSessions: 10,
  remainingSessions: 8
};

describe('MappingScheduleCard Clinic-OS v2.1', () => {
  it('does not render SessionProgressIndicator; renders ticket track', () => {
    render(<MappingScheduleCard mapping={MOCK_MAPPING} />);

    expect(screen.queryByTestId('session-progress-indicator')).not.toBeInTheDocument();
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument();
    expect(screen.getByTestId('mapping-card-ticket-track')).toBeInTheDocument();
  });

  it('renders horizontal identity line with captions and bold names', () => {
    const { container } = render(<MappingScheduleCard mapping={MOCK_MAPPING} />);

    const partiesLine = container.querySelector('.integrated-schedule__card-parties-line');
    expect(partiesLine).toBeTruthy();
    expect(partiesLine.querySelector('.integrated-schedule__card-identity--consultant')).toBeTruthy();
    expect(partiesLine.querySelector('.integrated-schedule__card-identity--client')).toBeTruthy();
    expect(partiesLine.querySelector('.integrated-schedule__card-parties-sep')).toBeTruthy();

    expect(screen.getByText('상담')).toBeInTheDocument();
    expect(screen.getByText('내담자')).toBeInTheDocument();
    expect(screen.getByText('김상담')).toBeInTheDocument();
    expect(screen.getByText('이내담')).toBeInTheDocument();
  });

  it('renders muted package as sibling under parties (not under client identity)', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          packageName: 'Package A + Package B'
        }}
      />
    );

    expect(screen.getByText('Package A')).toBeInTheDocument();
    expect(screen.getByText('+1')).toBeInTheDocument();
    const packageEl = screen.getByText('Package A').closest('.integrated-schedule__card-package');
    expect(packageEl).toBeTruthy();
    expect(packageEl.closest('.integrated-schedule__card-identity--client')).toBeNull();
    expect(packageEl.closest('.integrated-schedule__card-parties-line')).toBeNull();
    expect(packageEl.closest('.integrated-schedule__card-parties')).toBeTruthy();
    expect(packageEl.closest('.integrated-schedule__card-meta')).toBeNull();
  });

  it('shows 기관연계 badge for INSTITUTION_LINK without remaining mute', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          paymentTiming: 'INSTITUTION_LINK',
          remainingSessions: 0,
          clientCompletedConsultationCount: 3
        }}
      />
    );
    expect(screen.getByTestId('engagement-type-badge')).toHaveTextContent('기관연계');
    // mute(잔여·날짜)는 Side Peek로 이동 — 카드에는 배지·진행만
    expect(screen.queryByTestId('mapping-card-meta-mute')).not.toBeInTheDocument();
    expect(screen.queryByTestId('mapping-card-todo-pill')).not.toBeInTheDocument();
  });

  it('does not render voucher badge when voucher data is missing', () => {
    render(<MappingScheduleCard mapping={MOCK_MAPPING} />);
    expect(screen.queryByTestId('engagement-type-badge')).not.toBeInTheDocument();
  });

  it('hides mute remaining/dates on sidebar card (progress line is SSOT)', () => {
    render(<MappingScheduleCard mapping={MOCK_MAPPING} />);
    expect(screen.queryByTestId('mapping-card-meta-mute')).not.toBeInTheDocument();
    expect(screen.getByTestId('mapping-card-billing-progress')).toHaveTextContent(
      '누적 진행'
    );
  });

  it('does not duplicate schedule dates in mute when nextConsultationDate exists', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          hasConsultationSchedule: true,
          nextConsultationDate: '2026-07-20'
        }}
      />
    );
    expect(screen.queryByTestId('mapping-card-meta-mute')).not.toBeInTheDocument();
    expect(screen.queryByText('잔여 8 · 일정 등록 · 7/20')).not.toBeInTheDocument();
  });

  it('shows amber 가예약 pill for SAME_DAY_CARD PENDING_PAYMENT (not chip cloud)', () => {
    const { container } = render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          status: 'PENDING_PAYMENT',
          paymentTiming: 'SAME_DAY_CARD',
          remainingSessions: 0
        }}
      />
    );
    const pill = screen.getByTestId('mapping-card-todo-pill');
    expect(pill).toHaveTextContent('가예약');
    expect(pill).toHaveClass('integrated-schedule__card-todo-pill');
    expect(container.querySelector('.mg-v2-badge--success')).toBeNull();
    expect(container.querySelector('.integrated-schedule__card-schedule-status--registered')).toBeNull();
    expect(container.querySelector('.mg-v2-status-badge')).toBeNull();
    expect(container.querySelector('.mg-v2-count-badge')).toBeNull();
  });

  it('shows ≤1 amber pill for desync STATUS (상태 불일치)', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          remainingSessions: 0,
          hasConsultationSchedule: true,
          nextConsultationDate: '2026-07-20'
        }}
      />
    );
    const pills = screen.getAllByTestId('mapping-card-todo-pill');
    expect(pills).toHaveLength(1);
    expect(pills[0]).toHaveTextContent('상태 불일치');
    expect(screen.queryByText('일정 등록 · 7/20')).not.toBeInTheDocument();
  });

  it('keeps progress line without mute schedule for SESSIONS_EXHAUSTED + nextDate without desync pill', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          status: 'SESSIONS_EXHAUSTED',
          remainingSessions: 0,
          hasConsultationSchedule: true,
          nextConsultationDate: '2026-07-20'
        }}
      />
    );
    expect(screen.queryByTestId('mapping-card-todo-pill')).not.toBeInTheDocument();
    expect(screen.queryByTestId('mapping-card-meta-mute')).not.toBeInTheDocument();
    expect(screen.getByTestId('mapping-card-billing-progress')).toHaveTextContent(
      '누적 진행'
    );
  });

  it('renders zero ticket fill when session counts are missing', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          usedSessions: undefined,
          totalSessions: undefined,
          remainingSessions: undefined
        }}
      />
    );
    const track = screen.getByTestId('mapping-card-ticket-track');
    expect(track).toHaveStyle({ '--integrated-schedule-ticket-fill': '0%' });
    expect(screen.queryByTestId('mapping-card-meta-mute')).not.toBeInTheDocument();
  });

  it('sets non-zero ticket fill CSS var from usedSessions/totalSessions (ink fill visible)', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          usedSessions: 2,
          totalSessions: 10
        }}
      />
    );
    const track = screen.getByTestId('mapping-card-ticket-track');
    expect(track).toHaveStyle({ '--integrated-schedule-ticket-fill': '20%' });
  });

  it('shows voucher cumulative progress only on card (schedule detail in Side Peek)', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          usedSessions: 2,
          totalSessions: 10,
          remainingSessions: 8,
          consultationSchedules: [
            { id: 11, date: '2026-09-07', status: 'COMPLETED', sessionSequence: 1 },
            { id: 12, date: '2026-09-14', status: 'BOOKED', sessionSequence: 2 }
          ]
        }}
      />
    );
    expect(screen.getByTestId('mapping-card-billing-progress')).toHaveTextContent(
      '누적 진행 2회 / 총 10회 · 잔여 8'
    );
    expect(screen.queryByTestId('mapping-card-billing-schedule-toggle')).not.toBeInTheDocument();
    expect(screen.queryByTestId('mapping-card-billing-schedule-glance')).not.toBeInTheDocument();
  });

  it('shows institution-link mapping-scoped cumulative only on card (excludes other cards)', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          paymentTiming: 'INSTITUTION_LINK',
          usedSessions: 0,
          totalSessions: 1,
          remainingSessions: 0,
          clientCompletedConsultationCount: 3,
          consultationSchedules: [
            { id: 378, date: '2026-09-07', startTime: '10:30', status: 'COMPLETED' },
            { id: 400, date: '2026-09-14', startTime: '11:00', status: 'BOOKED' }
          ],
          clientConsultationSchedules: [
            { id: 373, date: '2026-08-31', startTime: '14:00:00', status: 'COMPLETED' },
            { id: 378, date: '2026-09-07', startTime: '10:30', status: 'COMPLETED' },
            { id: 436, date: '2026-09-21', startTime: '11:00', status: 'CONFIRMED' }
          ]
        }}
      />
    );
    expect(screen.getByTestId('mapping-card-billing-progress')).toHaveTextContent(
      '이 연동 누적 1회'
    );
    expect(screen.getByTestId('mapping-card-billing-progress')).not.toHaveTextContent('총 1회');
    expect(screen.queryByTestId('mapping-card-billing-schedule-glance')).not.toBeInTheDocument();
    expect(screen.queryByText('일정 이력 있음')).not.toBeInTheDocument();
    expect(screen.queryByTestId('mapping-card-meta-mute')).not.toBeInTheDocument();
    expect(screen.queryByTestId('mapping-card-billing-schedule-toggle')).not.toBeInTheDocument();
    expect(screen.getByTestId('mapping-card-ticket-track')).toHaveStyle({
      '--integrated-schedule-ticket-fill': '0%'
    });
  });

  /**
   * 재무 정본 = FT #241 · JE 90,000원.
   * contract prepaid_amount=100000 은 DATAFIX이며 초기상담료 표시 SSOT가 아니다.
   * IL 카드는 packageName(패키지 9만)을 유지하고 10만/초기상담료(선납) 라벨을 쓰지 않는다.
   */
  it('IL card keeps packageName 90,000 and ignores contract prepaid 100000 DATAFIX field', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          paymentTiming: 'INSTITUTION_LINK',
          packageName: '단회기 90,000원',
          packagePrice: 90000,
          // DATAFIX 잔존 필드 — 표시에 사용 금지
          institutionLinkPrepaidAmount: 100000,
          remainingSessions: 0,
          clientCompletedConsultationCount: 1
        }}
      />
    );
    const packageEl = screen.getByText('단회기 90,000원');
    expect(packageEl.closest('.integrated-schedule__card-package')).toBeTruthy();
    expect(screen.queryByText(/초기상담료/)).not.toBeInTheDocument();
    expect(screen.queryByText(/100,000/)).not.toBeInTheDocument();
    expect(screen.queryByText(/100000/)).not.toBeInTheDocument();
  });

  it('shows 문자발송됨 on comfortable card when reminder SMS is SENT', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          clientReminderSms: { status: 'SENT', sentAt: '2026-08-01T14:00:00' }
        }}
      />
    );
    const badge = screen.getByText('문자발송됨');
    expect(badge.closest('.integrated-schedule__card-meta')).toBeTruthy();
  });

  it('shows 대기 on comfortable card when reminder SMS is PENDING', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          clientReminderSms: { status: 'PENDING', fireAt: '2026-08-02T09:30:00' }
        }}
      />
    );
    const badge = screen.getByText('대기');
    expect(badge.closest('.integrated-schedule__card-meta')).toBeTruthy();
    expect(badge.closest('[title="예정: 09:30"]')).toBeTruthy();
  });

  it('shows 실패 on comfortable card when reminder SMS is FAILED', () => {
    render(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          clientReminderSms: { status: 'FAILED', failureReason: '발송 실패' }
        }}
      />
    );
    const badge = screen.getByText('실패');
    expect(badge.closest('.integrated-schedule__card-meta')).toBeTruthy();
  });

  it('hides reminder SMS badge on comfortable card when sms is missing or SKIPPED', () => {
    const { container, rerender } = render(<MappingScheduleCard mapping={MOCK_MAPPING} />);
    expect(screen.queryByText('문자발송됨')).not.toBeInTheDocument();
    expect(screen.queryByText('대기')).not.toBeInTheDocument();
    expect(screen.queryByText('실패')).not.toBeInTheDocument();
    expect(container.querySelector('.integrated-schedule__reminder-sms-badge')).toBeNull();

    rerender(
      <MappingScheduleCard
        mapping={{
          ...MOCK_MAPPING,
          clientReminderSms: { status: 'SKIPPED' }
        }}
      />
    );
    expect(container.querySelector('.integrated-schedule__reminder-sms-badge')).toBeNull();
  });

  describe('status badge row (가예약 → 문자발송됨)', () => {
    const SAME_DAY_PENDING = {
      ...MOCK_MAPPING,
      status: 'PENDING_PAYMENT',
      paymentTiming: 'SAME_DAY_CARD',
      remainingSessions: 0
    };
    const SENT_SMS = { status: 'SENT', sentAt: '2026-08-01T14:00:00' };

    it('renders 가예약 first and 문자발송됨 second in one badge row', () => {
      render(
        <MappingScheduleCard
          mapping={{ ...SAME_DAY_PENDING, clientReminderSms: SENT_SMS }}
        />
      );
      const row = screen.getByTestId('mapping-card-badge-row');
      expect(row).toHaveClass('integrated-schedule__card-badge-row');
      expect(row.children).toHaveLength(2);
      expect(row.children[0]).toHaveAttribute('data-testid', 'mapping-card-todo-pill');
      expect(row.children[0]).toHaveTextContent('가예약');
      expect(row.children[1]).toHaveClass('integrated-schedule__reminder-sms-badge');
      expect(row.children[1]).toHaveTextContent('문자발송됨');
      expect(
        row.children[1].querySelector('.integrated-schedule__reminder-sms-badge__pill')
      ).toBeTruthy();
    });

    it('puts 문자발송됨 in the first slot when there is no 가예약 pill', () => {
      render(
        <MappingScheduleCard
          mapping={{ ...MOCK_MAPPING, clientReminderSms: SENT_SMS }}
        />
      );
      const row = screen.getByTestId('mapping-card-badge-row');
      expect(screen.queryByTestId('mapping-card-todo-pill')).not.toBeInTheDocument();
      expect(row.children).toHaveLength(1);
      expect(row.children[0]).toHaveClass('integrated-schedule__reminder-sms-badge');
      expect(row.children[0]).toHaveTextContent('문자발송됨');
    });

    it('renders only 가예약 in the row when reminder SMS is hidden', () => {
      render(
        <MappingScheduleCard
          mapping={{ ...SAME_DAY_PENDING, clientReminderSms: { status: 'SKIPPED' } }}
        />
      );
      const row = screen.getByTestId('mapping-card-badge-row');
      expect(row.children).toHaveLength(1);
      expect(row.children[0]).toHaveTextContent('가예약');
    });

    it('does not render the badge row when both badges are absent', () => {
      const { container, rerender } = render(<MappingScheduleCard mapping={MOCK_MAPPING} />);
      expect(screen.queryByTestId('mapping-card-badge-row')).not.toBeInTheDocument();
      expect(container.querySelector('.integrated-schedule__card-badge-row')).toBeNull();

      rerender(
        <MappingScheduleCard
          mapping={{ ...MOCK_MAPPING, clientReminderSms: { status: 'SKIPPED' } }}
        />
      );
      expect(container.querySelector('.integrated-schedule__card-badge-row')).toBeNull();
    });
  });

  describe('registration date line (MM.DD 등록)', () => {
    it('renders MM.DD 등록 from mapping.createdAt (KST) while keeping #1045 simplified layout', () => {
      render(
        <MappingScheduleCard
          mapping={{
            ...MOCK_MAPPING,
            createdAt: '2026-11-20T15:00:00Z',
            startDate: '2026-11-01'
          }}
        />
      );
      const regEl = screen.getByTestId('mapping-card-registration-date');
      expect(regEl).toHaveClass('integrated-schedule__card-meta-mute');
      expect(regEl).toHaveTextContent('11.21 등록');
      expect(screen.queryByTestId('mapping-card-meta-mute')).not.toBeInTheDocument();
      expect(screen.getByTestId('mapping-card-billing-progress')).toHaveTextContent('누적 진행');
    });

    it('falls back to startDate when createdAt is missing and hides when both are missing', () => {
      const { rerender } = render(
        <MappingScheduleCard
          mapping={{
            ...MOCK_MAPPING,
            startDate: '2026-09-05'
          }}
        />
      );
      expect(screen.getByTestId('mapping-card-registration-date')).toHaveTextContent('09.05 등록');

      rerender(<MappingScheduleCard mapping={MOCK_MAPPING} />);
      expect(screen.queryByTestId('mapping-card-registration-date')).not.toBeInTheDocument();
    });
  });

  it('배분 상담사 카드는 그 상담사 이름과 진행/배분/잔여·공동 배분 배지를 보이고, 상세는 원 매핑으로 연다', () => {
    const onOpenPeek = jest.fn();
    const base = { ...MOCK_MAPPING };
    const shareCard = {
      ...base,
      consultantId: 9001,
      consultantName: '조재은',
      remainingSessions: 14,
      allocationCardKey: `${base.id}:9001`,
      allocationBaseMapping: base,
      allocationShare: { consultantId: 9001, assignedSessions: 15, usedSessions: 1, remainingSessions: 14, peerCount: 2 }
    };
    render(<MappingScheduleCard mapping={shareCard} onOpenPeek={onOpenPeek} />);
    expect(screen.getByTestId('mapping-card-session-allocation')).toHaveTextContent('공동 배분');
    expect(screen.getByTestId('mapping-card-session-allocation')).toHaveTextContent('진행 1 / 배분 15 / 남음 14');
    expect(screen.getAllByText('조재은').length).toBeGreaterThan(0);
  });

  it('배분 없는 카드에는 배분 줄이 없다', () => {
    render(<MappingScheduleCard mapping={MOCK_MAPPING} />);
    expect(screen.queryByTestId('mapping-card-session-allocation')).not.toBeInTheDocument();
  });

});
