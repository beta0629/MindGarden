import { formatKstLocalDateString } from '../kstLocalDate';

describe('formatKstLocalDateString', () => {
  test('UTC 자정 직전도 KST 당일을 반환한다', () => {
    const utcLate = new Date('2027-03-01T14:30:00.000Z');
    expect(formatKstLocalDateString(utcLate)).toBe('2027-03-01');
  });

  test('UTC 전날 저녁이면 KST 다음 날', () => {
    const beforeKstMidnight = new Date('2027-03-01T15:00:00.000Z');
    expect(formatKstLocalDateString(beforeKstMidnight)).toBe('2027-03-02');
  });
});