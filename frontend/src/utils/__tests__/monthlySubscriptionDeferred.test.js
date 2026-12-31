import { MONTHLY_SUBSCRIPTION_UI } from '../../constants/monthlySubscription';
import { formatUsagePeriod, hasRemainingSessionPass } from '../monthlySubscription';

describe('회기권 소진 후 시작하는 월 정액 표시', () => {
  it('미리보기는 남은 회기를, 배정은 대기를 보여 준다', () => {
    expect(formatUsagePeriod({ deferredStart: true, remainingSessionPassSessions: 3 })).toBe('남은 회기 3회 사용 후 시작');
    const deferred = { usageType: 'MONTHLY_SUBSCRIPTION', consultationWeekday: 3 };
    expect(formatUsagePeriod(deferred)).toBe(MONTHLY_SUBSCRIPTION_UI.DEFERRED_PERIOD_LABEL);
    expect(formatUsagePeriod({ usageType: 'MONTHLY_SUBSCRIPTION' })).toBe('');
    expect(formatUsagePeriod({ ...deferred, usagePeriodStart: '2027-03-01', usagePeriodEnd: '2027-03-31' }))
      .toBe('2027-03-01 ~ 2027-03-31');
  });

  it('같은 내담자의 활성 회기권 잔여만 본다', () => {
    const pass = { clientId: 1, status: 'ACTIVE', remainingSessions: 2 };
    expect(hasRemainingSessionPass([pass], 1)).toBe(true);
    expect(hasRemainingSessionPass([pass], 2)).toBe(false);
    expect(hasRemainingSessionPass([{ ...pass, remainingSessions: 0 }], 1)).toBe(false);
    expect(hasRemainingSessionPass([{ ...pass, status: 'TERMINATED' }], 1)).toBe(false);
    expect(hasRemainingSessionPass([{ ...pass, usageType: 'MONTHLY_SUBSCRIPTION' }], 1)).toBe(false);
  });
});
