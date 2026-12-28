import React from 'react';
import { render, screen } from '@testing-library/react';
import BadgeSelect from '../BadgeSelect';

jest.mock('react-i18next', () => ({
  __esModule: true,
  useTranslation: () => ({ t: (key) => key })
}));

describe('BadgeSelect — package option name/meta', () => {
  test('meta가 있으면 이름·메타를 분리하고 title/aria-label에 전체 문구를 둔다', () => {
    render(
      <BadgeSelect
        options={[{
          value: 'STD',
          name: '표준 패키지',
          label: '표준 패키지',
          meta: '(5회, 300,000원)'
        }]}
        value=""
        onChange={jest.fn()}
      />
    );

    const option = screen.getByRole('radio', { name: '표준 패키지 (5회, 300,000원)' });
    expect(option).toHaveAttribute('title', '표준 패키지 (5회, 300,000원)');
    expect(option.querySelector('.mg-v2-package-option-inline__name')).toHaveTextContent('표준 패키지');
    expect(option.querySelector('.mg-v2-package-option-inline__meta')).toHaveTextContent('(5회, 300,000원)');
  });

  test('meta가 없으면 기존처럼 label만 표시한다', () => {
    render(
      <BadgeSelect
        options={[{ value: 'ALL', label: '전체' }]}
        value="ALL"
        onChange={jest.fn()}
      />
    );

    const option = screen.getByRole('radio', { name: '전체' });
    expect(option).toHaveAttribute('title', '전체');
    expect(option.querySelector('.mg-v2-package-option-inline')).toBeNull();
    expect(option).toHaveTextContent('전체');
  });
});
