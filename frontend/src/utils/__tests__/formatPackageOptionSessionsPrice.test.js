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

  test('null/빈값은 0으로 바꾸지 않는다', () => {
    expect(formatPackageOptionSessionsPrice(null, 300000)).toBe('(null회, 300,000원)');
    expect(formatPackageOptionSessionsPrice(5, null)).toBe('(5회, null원)');
    expect(formatPackageOptionSessionsPrice('', '')).toBe('(회, 원)');
  });

  test('number가 아니어도 toLocaleString이 있으면 사용한다', () => {
    const price = {
      toLocaleString: () => '300,000'
    };
    expect(formatPackageOptionSessionsPrice(5, price)).toBe('(5회, 300,000원)');
    expect(formatPackageOptionSessionsPrice(5, '50000')).toBe('(5회, 50000원)');
  });
});

describe('formatPackageOptionFullLabel', () => {
  test('이름과 메타를 공백으로 잇는다', () => {
    expect(formatPackageOptionFullLabel('표준 패키지', 5, 300000))
      .toBe('표준 패키지 (5회, 300,000원)');
  });
});
