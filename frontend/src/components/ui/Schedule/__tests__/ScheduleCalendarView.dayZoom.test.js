/**
 * ScheduleCalendarView — 월/주 날짜 클릭 → 일간 확대, 일간 dateClick → 등록 모달.
 * DnD(eventDrop/editable/droppable) props 회귀 없음·fade만(scale 없음) 검증.
 *
 * @author MindGarden
 * @since 2026-08-25
 */

import React from 'react';
import { act, render, waitFor } from '@testing-library/react';
import fs from 'fs';
import path from 'path';

class ResizeObserverStub {
  constructor(cb) {
    this.cb = cb;
  }
  observe() {}
  unobserve() {}
  disconnect() {}
}
global.ResizeObserver = global.ResizeObserver || ResizeObserverStub;

const mockCalendarApi = {
  updateSize: jest.fn(),
  changeView: jest.fn(),
  gotoDate: jest.fn()
};

jest.mock('@fullcalendar/react', () => {
  const React = require('react');
  const Mock = React.forwardRef((props, ref) => {
    if (!globalThis.__FC_PROPS_LOG) globalThis.__FC_PROPS_LOG = [];
    globalThis.__FC_PROPS_LOG.push(props);
    if (ref) {
      const api = { getApi: () => mockCalendarApi };
      if (typeof ref === 'function') ref(api);
      else if (typeof ref === 'object') ref.current = api;
    }
    return React.createElement('div', { 'data-testid': 'fullcalendar-mock' });
  });
  Mock.displayName = 'FullCalendarMock';
  return { __esModule: true, default: Mock };
});

jest.mock('@fullcalendar/daygrid', () => ({ __esModule: true, default: {} }));
jest.mock('@fullcalendar/timegrid', () => ({ __esModule: true, default: {} }));
jest.mock('@fullcalendar/interaction', () => ({ __esModule: true, default: {} }));
jest.mock('@fullcalendar/luxon3', () => ({ __esModule: true, default: { id: 'luxon3' } }), {
  virtual: true
});

import ScheduleCalendarView from '../ScheduleCalendarView';

const CSS_PATH = path.resolve(__dirname, '..', 'ScheduleCalendarView.css');

// 2026-12-20 00:00:00 Asia/Seoul. 일간 클릭 09:00 은 미래, 과거 날짜(2026-10-05·2000-01-15)는 과거로 유지.
const DAY_ZOOM_FROZEN_NOW_ISO = '2026-12-19T15:00:00.000Z';
const DAY_ZOOM_FROZEN_NOW = new Date(DAY_ZOOM_FROZEN_NOW_ISO);

const baseProps = (overrides = {}) => ({
  events: [],
  userRole: 'ADMIN',
  onDateClick: jest.fn(),
  onEventClick: jest.fn(),
  onEventDrop: jest.fn(),
  ...overrides
});

const getLastFullCalendarProps = () => {
  const log = globalThis.__FC_PROPS_LOG || [];
  for (let i = log.length - 1; i >= 0; i--) {
    if (log[i] && typeof log[i].dateClick === 'function') return log[i];
  }
  return log.length > 0 ? log[log.length - 1] : null;
};

beforeEach(() => {
  globalThis.__FC_PROPS_LOG = [];
  mockCalendarApi.updateSize.mockClear();
  mockCalendarApi.changeView.mockClear();
  mockCalendarApi.gotoDate.mockClear();
  jest.useFakeTimers();
  jest.setSystemTime(DAY_ZOOM_FROZEN_NOW);
});

afterEach(() => {
  jest.useRealTimers();
});

describe('ScheduleCalendarView — 날짜 클릭 일간 확대', () => {
  test('월간 dateClick → gotoDate + changeView(timeGridDay), onDateClick 미호출', async () => {
    const onDateClick = jest.fn();
    render(<ScheduleCalendarView {...baseProps({ onDateClick })} />);

    const captured = getLastFullCalendarProps();
    const clickedDate = new Date('2026-08-20T00:00:00');

    act(() => {
      captured.dateClick({
        date: clickedDate,
        dateStr: '2026-08-20',
        view: { type: 'dayGridMonth' }
      });
      jest.advanceTimersByTime(150);
    });

    await waitFor(() => {
      expect(mockCalendarApi.gotoDate).toHaveBeenCalledWith(clickedDate);
      expect(mockCalendarApi.changeView).toHaveBeenCalledWith('timeGridDay');
    });
    expect(onDateClick).not.toHaveBeenCalled();
  });

  test('주간 dateClick → 일간 확대, onDateClick 미호출', async () => {
    const onDateClick = jest.fn();
    render(<ScheduleCalendarView {...baseProps({ onDateClick })} />);

    const captured = getLastFullCalendarProps();
    const clickedDate = new Date('2026-08-21T10:00:00');

    act(() => {
      captured.dateClick({
        date: clickedDate,
        dateStr: '2026-08-21',
        view: { type: 'timeGridWeek' }
      });
      jest.advanceTimersByTime(150);
    });

    await waitFor(() => {
      expect(mockCalendarApi.changeView).toHaveBeenCalledWith('timeGridDay');
      expect(mockCalendarApi.gotoDate).toHaveBeenCalledWith(clickedDate);
    });
    expect(onDateClick).not.toHaveBeenCalled();
  });

  test('일간 dateClick → 기존 onDateClick(등록 모달) 유지', () => {
    const onDateClick = jest.fn();
    render(<ScheduleCalendarView {...baseProps({ onDateClick })} />);

    const captured = getLastFullCalendarProps();
    const info = {
      date: new Date('2026-12-20T09:00:00'),
      dateStr: '2026-12-20',
      view: { type: 'timeGridDay' }
    };

    act(() => {
      captured.dateClick(info);
    });

    expect(onDateClick).toHaveBeenCalledWith(info);
    expect(mockCalendarApi.changeView).not.toHaveBeenCalled();
  });

  test('확대 후「전체 보기」→ 이전 뷰(month) 복귀', async () => {
    render(<ScheduleCalendarView {...baseProps()} />);

    let captured = getLastFullCalendarProps();
    act(() => {
      captured.dateClick({
        date: new Date('2026-08-20T00:00:00'),
        view: { type: 'dayGridMonth' }
      });
      jest.advanceTimersByTime(150);
    });

    await waitFor(() => {
      expect(mockCalendarApi.changeView).toHaveBeenCalledWith('timeGridDay');
    });

    captured = getLastFullCalendarProps();
    expect(captured.customButtons?.zoomOut?.click).toEqual(expect.any(Function));
    expect(captured.headerToolbar?.right).toContain('zoomOut');

    mockCalendarApi.changeView.mockClear();
    act(() => {
      captured.customButtons.zoomOut.click();
      jest.advanceTimersByTime(150);
    });

    await waitFor(() => {
      expect(mockCalendarApi.changeView).toHaveBeenCalledWith('dayGridMonth');
    });
  });

  test('DnD 관련 props(editable/droppable/eventDrop/eventReceive)가 확대 로직과 무관하게 유지', () => {
    const onEventDrop = jest.fn();
    render(
      <ScheduleCalendarView
        {...baseProps({
          onEventDrop,
          onExternalEventReceive: jest.fn(),
          disableCalendarEventDrag: false,
          acceptExternalCalendarDrops: true
        })}
      />
    );

    const captured = getLastFullCalendarProps();
    expect(captured.editable).toBe(true);
    expect(captured.droppable).toBe(true);
    expect(captured.eventDrop).toBe(onEventDrop);
    expect(typeof captured.eventReceive).toBe('function');
  });

  test('eventAllow: externalMappingDrop 은 과거 COMPLETED 날짜에서도 true (silent reject 금지)', () => {
    render(
      <ScheduleCalendarView
        {...baseProps({
          onExternalEventReceive: jest.fn(),
          acceptExternalCalendarDrops: true
        })}
      />
    );
    const captured = getLastFullCalendarProps();
    expect(typeof captured.eventAllow).toBe('function');
    const pastStart = new Date('2000-01-15T10:00:00');
    const allowed = captured.eventAllow(
      { start: pastStart },
      {
        extendedProps: {
          externalMappingDrop: true,
          mappingId: 901,
          status: 'PENDING_PAYMENT'
        },
        start: pastStart,
        end: pastStart
      }
    );
    expect(allowed).toBe(true);
  });

  test('eventAllow: mappingId + start null (FC external EventImpl) → true on past drop', () => {
    render(
      <ScheduleCalendarView
        {...baseProps({
          onExternalEventReceive: jest.fn(),
          acceptExternalCalendarDrops: true
        })}
      />
    );
    const captured = getLastFullCalendarProps();
    const pastStart = new Date('2000-01-15T10:00:00');
    const allowed = captured.eventAllow(
      { start: pastStart },
      {
        // FC external EventImpl — instance start 없음, leftover 가 top-level/extendedProps
        extendedProps: {
          mappingId: 901,
          status: 'PENDING_PAYMENT'
        },
        start: null,
        end: null
      }
    );
    expect(allowed).toBe(true);
  });

  test('eventAllow: top-level externalMappingDrop leftover → true before holiday check', () => {
    render(
      <ScheduleCalendarView
        {...baseProps({
          onExternalEventReceive: jest.fn(),
          acceptExternalCalendarDrops: true
        })}
      />
    );
    const captured = getLastFullCalendarProps();
    const pastStart = new Date('2000-01-15T10:00:00');
    const allowed = captured.eventAllow(
      { start: pastStart },
      {
        externalMappingDrop: true,
        mappingId: 902,
        extendedProps: {},
        start: null
      }
    );
    expect(allowed).toBe(true);
  });

  test('eventAllow: 기존 COMPLETED 스케줄 이동은 여전히 false', () => {
    render(
      <ScheduleCalendarView
        {...baseProps({
          acceptExternalCalendarDrops: true
        })}
      />
    );
    const captured = getLastFullCalendarProps();
    const start = new Date();
    start.setDate(start.getDate() + 1);
    const blocked = captured.eventAllow(
      { start },
      {
        extendedProps: {
          status: 'COMPLETED',
          slotDragLocked: true
        },
        start,
        end: start
      }
    );
    expect(blocked).toBe(false);
  });

  test('CSS: 뷰 전환은 opacity fade만, transform/scale/zoom 없음', () => {
    const css = fs.readFileSync(CSS_PATH, 'utf8');
    expect(css).toMatch(
      /\.mg-v2-schedule-calendar-view\s*\{[^}]*transition:\s*opacity\s+var\(--animation-duration-fast\)/
    );
    expect(css).toMatch(/\.mg-v2-schedule-calendar-view--fading\s*\{[^}]*opacity:\s*0/);
    expect(css).toMatch(/prefers-reduced-motion:\s*reduce/);
    const fadeBlock = css.match(
      /\.mg-v2-schedule-calendar-view\s*\{[^}]+\}[\s\S]*?prefers-reduced-motion[\s\S]*?\}/
    );
    expect(fadeBlock?.[0] || '').not.toMatch(/transform:\s*scale|zoom\s*:/);
  });

  test('CSS: 일/주 풀 카드는 슬롯 하네스 맞춤 (overflow hidden · height 100% · min-height 0)', () => {
    const css = fs.readFileSync(CSS_PATH, 'utf8');
    expect(css).toMatch(
      /\.mg-v2-ad-calendar-event\s*\{[^}]*overflow:\s*hidden/
    );
    expect(css).toMatch(
      /\.mg-v2-ad-calendar-event\s*\{[^}]*height:\s*100%/
    );
    expect(css).toMatch(
      /\.mg-v2-ad-calendar-event\s*\{[^}]*min-height:\s*0/
    );
  });

  test('FullCalendar eventMinHeight가 슬롯 토큰(space-4→16)과 동기되어 연속 일정 겹침을 막는다', () => {
    render(<ScheduleCalendarView {...baseProps()} />);
    const captured = getLastFullCalendarProps();
    expect(captured.eventMinHeight).toBe(16);
    expect(captured.slotEventOverlap).toBe(false);
  });

  test('공통 설정에서 nowIndicator·timeZone(Asia/Seoul)·scrollTime이 맞다', () => {
    render(<ScheduleCalendarView {...baseProps()} />);
    const captured = getLastFullCalendarProps();
    expect(captured.nowIndicator).toBe(true);
    expect(captured.timeZone).toBe('Asia/Seoul');
    expect(typeof captured.scrollTime).toBe('string');
    expect(captured.scrollTime).toMatch(/^\d{2}:\d{2}:\d{2}$/);
    expect(Array.isArray(captured.plugins)).toBe(true);
    expect(captured.plugins.length).toBeGreaterThanOrEqual(4);
  });

  test('CSS: 슬롯·이벤트 min-height 가 토큰 변수로 정의된다', () => {
    const css = fs.readFileSync(CSS_PATH, 'utf8');
    expect(css).toMatch(/--mg-v2-calendar-slot-min-height:\s*var\(--mg-v2-space-8\)/);
    expect(css).toMatch(/--mg-v2-calendar-event-min-height:\s*var\(--mg-v2-space-4\)/);
    expect(css).toMatch(/\.fc-timegrid-slot[^{]*\{[^}]*min-height:\s*var\(--mg-v2-calendar-slot-min-height\)/);
  });

  test('지난 일정 eventAllow=false (드래그 시작 잠금)', () => {
    render(<ScheduleCalendarView {...baseProps()} />);
    const captured = getLastFullCalendarProps();
    const pastStart = new Date('2026-10-05T11:00:00');
    const futureDrop = new Date();
    futureDrop.setDate(futureDrop.getDate() + 2);
    expect(captured.eventAllow(
      { start: futureDrop },
      { extendedProps: { status: 'BOOKED' }, start: pastStart }
    )).toBe(false);
  });

  test('selectAllow: 지난 칸은 false, 미래 칸은 true', () => {
    render(<ScheduleCalendarView {...baseProps()} />);
    const captured = getLastFullCalendarProps();
    expect(captured.selectAllow).toEqual(expect.any(Function));
    expect(captured.selectAllow({ start: new Date('2026-10-05T11:00:00') })).toBe(false);
    const future = new Date();
    future.setDate(future.getDate() + 3);
    future.setHours(11, 0, 0, 0);
    expect(captured.selectAllow({ start: future })).toBe(true);
  });

  test('일간 과거 칸 dateClick → onDateClick 미호출 + 생성 거부 안내', () => {
    const onDateClick = jest.fn();
    const onEventMoveRejected = jest.fn();
    render(<ScheduleCalendarView {...baseProps({ onDateClick, onEventMoveRejected })} />);
    const captured = getLastFullCalendarProps();
    act(() => {
      captured.dateClick({
        date: new Date('2026-10-05T11:00:00'),
        dateStr: '2026-10-05',
        view: { type: 'timeGridDay' }
      });
    });
    expect(onDateClick).not.toHaveBeenCalled();
    expect(onEventMoveRejected).toHaveBeenCalledWith(expect.stringContaining('등록할 수 없습니다'));
  });

  test('renderEventContent title 에 지난 일정 이동 불가 사유', () => {
    render(<ScheduleCalendarView {...baseProps()} />);
    const captured = getLastFullCalendarProps();
    const node = captured.eventContent({
      event: {
        display: 'auto',
        start: new Date('2026-10-05T11:00:00'),
        backgroundColor: 'var(--mg-primary-500)',
        title: 'evt',
        extendedProps: { status: 'BOOKED', clientName: '내담자A', consultantName: '상담사B' }
      },
      view: { type: 'timeGridDay' },
      timeText: '11:00'
    });
    const { container } = render(node);
    expect(container.firstElementChild?.getAttribute('title')).toEqual(
      expect.stringContaining('지난 일정')
    );
  });
});
