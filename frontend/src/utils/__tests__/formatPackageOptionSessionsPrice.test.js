import {
  formatPackageOptionFullLabel,
  formatPackageOptionSessionsPrice
} from '../formatPackageOptionSessionsPrice';

describe('formatPackageOptionSessionsPrice', () => {
  test('회·toLocaleString 포맷을 쓴다', () => {
    expect(formatPackageOptionSessionsPrice(5, 300000)).toBe('(5회, 300,000원)');
    expect(formatPackageOptionSessionsPrice(0, 50000)).toBe('(0회, 50,000원)');
    expect(formatPackageOptionSessionsPrice(1, 0)).toBe('(1회, 0원)');
  });

  test('null/빈값은 0으로 표시한다', () => {
    expect(formatPackageOptionSessionsPrice(null, null)).toBe('(0회, 0원)');
    expect(formatPackageOptionSessionsPrice('', '')).toBe('(0회, 0원)');
  });
});

describe('formatPackageOptionFullLabel', () => {
  test('이름과 메타를 공백으로 잇는다', () => {
    expect(formatPackageOptionFullLabel('표준 패키지', 5, 300000))
      .toBe('표준 패키지 (5회, 300,000원)');
  });
});
