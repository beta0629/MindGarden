import { EXTRA_DATA_USAGE_TYPE, toPackageOption } from '../packagePricing';
import { formatPackageOptionSessionsPrice } from '../formatPackageOptionSessionsPrice';
import {
  formatConsultationWeekday,
  formatUsagePeriod,
  isMappingRefundCompleted,
  isMonthlySubscription,
  isoWeekdayOf,
  parseStoredRefundAmountFromNotes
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

  test('환불 완료는 paymentStatus REFUNDED 로만 본다', () => {
    expect(isMappingRefundCompleted({ paymentStatus: 'REFUNDED' })).toBe(true);
    expect(isMappingRefundCompleted({ paymentStatus: 'APPROVED' })).toBe(false);
    expect(isMappingRefundCompleted(null)).toBe(false);
  });

  test('notes 에 저장된 환불 금액을 읽는다(재계산 없음)', () => {
    expect(parseStoredRefundAmountFromNotes(
      '[부분 환불] 2026-12-30 10:00 - 사유: 요청, 환불 회기: 2회, 환불 금액: 180,000원, 남은 회기: 0회'
    )).toBe(180000);
    expect(parseStoredRefundAmountFromNotes(
      '[2026-12-30 10:00 강제 종료] 관리자 요청 (환불: 3회기, 270,000원)'
    )).toBe(270000);
    expect(parseStoredRefundAmountFromNotes('메모만')).toBeNull();
  });
});
