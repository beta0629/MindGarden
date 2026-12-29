import { EXTRA_DATA_USAGE_TYPE, toPackageOption } from '../packagePricing';
import { formatPackageOptionSessionsPrice } from '../formatPackageOptionSessionsPrice';
import {
  formatConsultationWeekday,
  formatUsagePeriod,
  isMonthlySubscription,
  isoWeekdayOf
} from '../monthlySubscription';

describe('monthlySubscription 표시 헬퍼', () => {
  test.each([
    ['2027-03-01', 1],
    ['2027-03-06', 6],
    ['2027-02-28', 7],
    ['', null],
    [null, null]
  ])('%s 의 요일은 %s (1=월, 7=일)', (date, expected) => {
    expect(isoWeekdayOf(date)).toBe(expected);
  });

  test('요일·이용 기간은 서버 값이 없으면 빈 문자열', () => {
    expect(formatConsultationWeekday(7)).toBe('일');
    expect(formatConsultationWeekday(null)).toBe('');
    expect(formatUsagePeriod({ usagePeriodStart: '2027-03-01', usagePeriodEnd: '2027-03-31' }))
      .toBe('2027-03-01 ~ 2027-03-31');
    expect(formatUsagePeriod({ usagePeriodStart: '2027-03-01', usagePeriodEnd: null })).toBe('');
    expect(formatUsagePeriod(null)).toBe('');
  });

  test('패키지 옵션은 이용 방식을 담고, 월 정액은 회기 수 대신 이용 방식을 보여 준다', () => {
    const monthly = toPackageOption({
      codeValue: 'P1',
      extraData: JSON.stringify({ sessions: 0, price: 320000, usageType: EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION })
    });
    const pass = toPackageOption({ codeValue: 'P2', extraData: JSON.stringify({ sessions: 10, price: 700000 }) });

    expect(isMonthlySubscription(monthly)).toBe(true);
    expect(isMonthlySubscription(pass)).toBe(false);
    expect(isMonthlySubscription(null)).toBe(false);
    expect(formatPackageOptionSessionsPrice(monthly.sessions, monthly.price, monthly.usageType))
      .toBe('(월 정액, 320,000원)');
    expect(formatPackageOptionSessionsPrice(pass.sessions, pass.price, pass.usageType)).toBe('(10회, 700,000원)');
  });
});
