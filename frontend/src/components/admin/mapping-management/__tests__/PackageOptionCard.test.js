import React from 'react';
import { render, screen } from '@testing-library/react';
import PackageOptionCard from '../PackageOptionCard';

describe('PackageOptionCard — 한 줄 이름·메타', () => {
  test('title과 aria-label에 전체 문구가 있고 이름·메타가 분리된다', () => {
    render(
      <PackageOptionCard
        id="LONG"
        label="커플 TCI 기질검사 패키지"
        meta="(1회, 180,000원)"
        isCurrent={false}
        isSelected={false}
        badgeCurrentLabel="현재"
        badgePendingChangeLabel="변경예정"
        ariaLabel="커플 TCI 기질검사 패키지 (1회, 180,000원)"
        onClick={jest.fn()}
      />
    );

    const card = screen.getByRole('button', {
      name: '커플 TCI 기질검사 패키지 (1회, 180,000원)'
    });
    expect(card).toHaveAttribute('title', '커플 TCI 기질검사 패키지 (1회, 180,000원)');
    expect(card.querySelector('.mg-v2-package-option-inline__name'))
      .toHaveTextContent('커플 TCI 기질검사 패키지');
    expect(card.querySelector('.mg-v2-package-option-inline__meta'))
      .toHaveTextContent('(1회, 180,000원)');
  });

  test('현재 배지는 카드 안에 남는다', () => {
    render(
      <PackageOptionCard
        id="SHORT"
        label="단회기"
        meta="(1회, 50,000원)"
        isCurrent
        isSelected
        badgeCurrentLabel="현재"
        badgePendingChangeLabel="변경예정"
        onClick={jest.fn()}
      />
    );

    const card = screen.getByRole('button');
    expect(card.querySelector('.mg-v2-package-option-card__badge')).toHaveTextContent('현재');
    expect(card).toHaveAttribute('title', '단회기 (1회, 50,000원)');
  });
});
