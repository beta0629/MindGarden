/**
 * PendingPackageEditModal — 현재 vs 선택 vs 변경예정 칩 구분 · 패키지명 검색 · 단일 스크롤 레이아웃 회귀
 *
 * @author CoreSolution
 * @since 2026-09-04
 */

import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import fs from 'fs';
import path from 'path';

jest.mock('react-i18next', () => {
  const adminKo = require('../../../../locales/ko/admin.json');
  const searchKo = Object.fromEntries(
    Object.entries(adminKo.mapping.pendingPackage.modal)
      .filter(([leaf]) => leaf.startsWith('search'))
      .map(([leaf, text]) => [`mapping.pendingPackage.modal.${leaf}`, text])
  );
  const stableT = (key, fallback) => {
    const ko = {
      ...searchKo,
      'mapping.pendingPackage.modal.badgeCurrent': '현재',
      'mapping.pendingPackage.modal.badgePendingChange': '변경예정',
      'mapping.pendingPackage.modal.ariaStatusCurrent': '현재',
      'mapping.pendingPackage.modal.ariaStatusSelected': '선택됨',
      'mapping.pendingPackage.modal.ariaStatusPendingChange': '변경예정',
      'mapping.pendingPackage.modal.ariaStatusCurrentSelected': '현재, 선택됨'
    };
    if (ko[key]) return ko[key];
    return typeof fallback === 'string' ? fallback : key;
  };
  return {
    __esModule: true,
    useTranslation: () => ({ t: stableT }),
    initReactI18next: { type: '3rdParty', init: jest.fn() }
  };
});

jest.mock('../../../../utils/notification', () => ({
  __esModule: true,
  default: {
    show: jest.fn(),
    success: jest.fn(),
    error: jest.fn(),
    warning: jest.fn()
  }
}));

const PACKAGE_CODES_FIXTURE = [
  {
    codeValue: 'LONG_LABEL_PKG',
    codeLabel: '매우긴패키지이름심리검사및심층상담복합패키지세트',
    koreanName: '매우긴패키지이름심리검사및심층상담복합패키지세트',
    extraData: JSON.stringify({ sessions: 10, price: 350000 }),
    sortOrder: 1
  },
  {
    codeValue: 'SHORT_PKG',
    codeLabel: '단회기',
    koreanName: '단회기',
    extraData: JSON.stringify({ sessions: 1, price: 50000 }),
    sortOrder: 2
  },
  {
    codeValue: 'COUPLE_PKG',
    codeLabel: '부부상담 5회',
    koreanName: '부부상담 5회',
    extraData: JSON.stringify({ sessions: 5, price: 400000 }),
    sortOrder: 3
  },
  {
    codeValue: 'EN_PKG',
    codeLabel: 'Premium Care',
    koreanName: 'Premium Care',
    extraData: JSON.stringify({ sessions: 8, price: 640000 }),
    sortOrder: 4
  },
  {
    codeValue: 'NEW_PKG',
    codeLabel: '신규 심리검사 패키지',
    koreanName: '신규 심리검사 패키지',
    extraData: JSON.stringify({ sessions: 2, price: 120000 }),
    sortOrder: 99
  }
];

jest.mock('../../../../utils/commonCodeApi', () => ({
  __esModule: true,
  getTenantCodes: jest.fn()
}));

jest.mock('../../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: {
    get: jest.fn(),
    post: jest.fn(),
    put: jest.fn(),
    patch: jest.fn(),
    delete: jest.fn()
  }
}));

jest.mock('../../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children, actions, title }) => (
    isOpen ? (
      <div role="dialog" aria-label={title} data-testid="unified-modal-mock">
        {children}
        <div data-testid="modal-actions">{actions}</div>
      </div>
    ) : null
  )
}));

jest.mock('../../../common/MGButton', () => ({
  __esModule: true,
  default: ({
    children,
    onClick,
    disabled,
    type = 'button',
    className,
    variant,
    loading,
    ...rest
  }) => (
    <button
      type={type}
      onClick={onClick}
      disabled={disabled || loading}
      className={`mg-button mg-button--${variant || 'primary'} ${className || ''}`.trim()}
      data-variant={variant || 'primary'}
      {...rest}
    >
      <span className="mg-button__content">
        <span className="mg-button__text">{children}</span>
      </span>
    </button>
  )
}));

jest.mock('../../../common', () => ({
  __esModule: true,
  ActionButton: ({ children, onClick, disabled }) => (
    <button type="button" onClick={onClick} disabled={disabled}>{children}</button>
  )
}));

jest.mock('../../../common/SafeText', () => ({
  __esModule: true,
  default: ({ children, className, tag: Tag = 'span' }) => (
    <Tag className={className}>{children}</Tag>
  )
}));

import PendingPackageEditModal from '../PendingPackageEditModal';
import { getTenantCodes } from '../../../../utils/commonCodeApi';
import StandardizedApi from '../../../../utils/standardizedApi';

describe('PendingPackageEditModal — 패키지 선택 현재/선택 구분', () => {
  const mappingFixture = {
    id: 88,
    packageName: '단회기',
    packagePrice: 50000,
    totalSessions: 1,
    status: 'PENDING_PAYMENT'
  };

  const LONG_LABEL = '매우긴패키지이름심리검사및심층상담복합패키지세트';

  beforeEach(() => {
    jest.clearAllMocks();
    getTenantCodes.mockResolvedValue(PACKAGE_CODES_FIXTURE);
  });

  const findCardByLabel = async (label) => {
    await waitFor(() => {
      const matches = screen.getAllByText(label);
      const inCard = matches.find((el) => el.closest('button.mg-v2-package-option-card'));
      expect(inCard).toBeTruthy();
    });
    const matches = screen.getAllByText(label);
    const inCard = matches.find((el) => el.closest('button.mg-v2-package-option-card'));
    return inCard.closest('button.mg-v2-package-option-card');
  };

  test('긴 라벨 패키지 카드가 공유 그리드 안에 렌더된다', async () => {
    render(
      <PendingPackageEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={jest.fn()}
      />
    );

    await waitFor(() => expect(getTenantCodes).toHaveBeenCalledWith('CONSULTATION_PACKAGE'));
    const card = await findCardByLabel(LONG_LABEL);
    expect(card).toBeTruthy();

    const grid = card.closest('.mg-v2-mapping-edit-modal__package-grid');
    expect(grid).toBeTruthy();
    expect(grid.contains(card)).toBe(true);
  });

  test('초기 로드: 현재 패키지는 current+selected, 배지「현재」와 aria-pressed', async () => {
    render(
      <PendingPackageEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={jest.fn()}
      />
    );

    await waitFor(() => expect(getTenantCodes).toHaveBeenCalledWith('CONSULTATION_PACKAGE'));
    const currentCard = await findCardByLabel('단회기');
    expect(currentCard).toBeTruthy();
    expect(currentCard.className).toContain('mg-v2-package-option-card--current');
    expect(currentCard.className).toContain('mg-v2-package-option-card--selected');
    expect(currentCard.className).not.toContain('mg-v2-package-option-card--pending-change');
    expect(currentCard).toHaveAttribute('aria-pressed', 'true');
    expect(currentCard).toHaveAttribute('data-package-current', 'true');
    expect(currentCard.querySelector('.mg-v2-package-option-card__badge')?.textContent).toBe('현재');
    expect(currentCard.querySelectorAll('.mg-v2-package-option-card__badge')).toHaveLength(1);

    const otherCard = await findCardByLabel(LONG_LABEL);
    expect(otherCard.className).not.toContain('mg-v2-package-option-card--current');
    expect(otherCard.className).not.toContain('mg-v2-package-option-card--selected');
    expect(otherCard).toHaveAttribute('aria-pressed', 'false');
  });

  test('다른 패키지 선택 시: 신규는 pending-change, 기존은 current만 유지', async () => {
    render(
      <PendingPackageEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={jest.fn()}
      />
    );

    await waitFor(() => expect(getTenantCodes).toHaveBeenCalledWith('CONSULTATION_PACKAGE'));
    const currentCard = await findCardByLabel('단회기');
    const newCard = await findCardByLabel(LONG_LABEL);

    fireEvent.click(currentCard);
    await waitFor(() => {
      expect(currentCard.className).not.toContain('mg-v2-package-option-card--selected');
    });
    expect(currentCard.className).toContain('mg-v2-package-option-card--current');
    expect(currentCard).toHaveAttribute('aria-pressed', 'false');
    expect(currentCard.querySelector('.mg-v2-package-option-card__badge')?.textContent).toBe('현재');

    fireEvent.click(newCard);
    await waitFor(() => {
      expect(newCard.className).toContain('mg-v2-package-option-card--selected');
    });
    expect(newCard.className).toContain('mg-v2-package-option-card--pending-change');
    expect(newCard.className).not.toContain('mg-v2-package-option-card--current');
    expect(newCard).toHaveAttribute('aria-pressed', 'true');
    expect(newCard).toHaveAttribute('data-package-pending-change', 'true');
    expect(newCard.querySelector('.mg-v2-package-option-card__badge')?.textContent).toBe('변경예정');
    expect(newCard.getAttribute('aria-label')).toContain('변경예정');
    expect(currentCard.className).toContain('mg-v2-package-option-card--current');
  });

  test('선택 시 outline + selected class만 사용하고 primary variant는 쓰지 않는다', async () => {
    render(
      <PendingPackageEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={jest.fn()}
      />
    );

    await waitFor(() => expect(getTenantCodes).toHaveBeenCalledWith('CONSULTATION_PACKAGE'));
    const card = await findCardByLabel(LONG_LABEL);
    expect(card).toHaveAttribute('data-variant', 'outline');
    expect(card.className).toContain('mg-button--outline');
    expect(card.className).not.toContain('mg-button--primary');

    fireEvent.click(card);

    await waitFor(() => {
      expect(card.className).toContain('mg-v2-package-option-card--selected');
    });
    expect(card).toHaveAttribute('data-variant', 'outline');
    expect(card.className).not.toContain('mg-button--primary');
  });

  test('좁은 폭 시나리오: 긴 라벨 선택 상태에서도 그리드·한 줄 라벨 클래스가 유지된다', async () => {
    render(
      <PendingPackageEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={jest.fn()}
      />
    );

    await waitFor(() => expect(getTenantCodes).toHaveBeenCalledWith('CONSULTATION_PACKAGE'));
    const card = await findCardByLabel(LONG_LABEL);
    fireEvent.click(card);

    await waitFor(() => {
      expect(card.className).toContain('mg-v2-package-option-card--selected');
    });

    const grid = card.closest('.mg-v2-mapping-edit-modal__package-grid');
    expect(grid).toBeTruthy();
    expect(grid.contains(card)).toBe(true);

    const labelEl = card.querySelector('.mg-v2-package-option-card__label');
    const nameEl = card.querySelector('.mg-v2-package-option-inline__name');
    const metaEl = card.querySelector('.mg-v2-package-option-inline__meta');
    expect(labelEl).toBeTruthy();
    expect(nameEl).toBeTruthy();
    expect(metaEl).toBeTruthy();
    expect(nameEl.textContent).toBe(LONG_LABEL);
    expect(metaEl.textContent).toBe('(10회, 350,000원)');
    expect(card).toHaveAttribute('title', `${LONG_LABEL} (10회, 350,000원)`);
    expect(card.getAttribute('aria-label')).toContain(LONG_LABEL);
    expect(card.getAttribute('aria-label')).toContain('(10회, 350,000원)');
  });

  const renderModal = async (props = {}) => {
    const view = render(
      <PendingPackageEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={jest.fn()}
        {...props}
      />
    );
    await findCardByLabel(LONG_LABEL);
    return view;
  };

  const getSearchInput = () => screen.getByRole('searchbox', { name: '패키지명 검색' });

  const typeSearch = (value) => fireEvent.change(getSearchInput(), { target: { value } });

  const getCards = () => Array.from(document.querySelectorAll('button.mg-v2-package-option-card'));

  const getCardIds = () => getCards().map((el) => el.getAttribute('data-package-id'));

  const getCardById = (id) => document.querySelector(`[data-package-id="${id}"]`);

  test('검색: trim·대소문자를 무시하고 패키지명으로 거른다', async() => {
    await renderModal();
    expect(getCards()).toHaveLength(PACKAGE_CODES_FIXTURE.length);
    expect(getSearchInput()).toHaveAttribute('placeholder', '패키지명 검색');

    typeSearch('  상담 ');
    expect(getCardIds()).toEqual(['LONG_LABEL_PKG', 'COUPLE_PKG']);

    typeSearch('premium CARE');
    expect(getCardIds()).toEqual(['EN_PKG']);
  });

  test('초기화 버튼은 입력값이 있을 때만 보이고 전체 목록을 복원한다', async() => {
    await renderModal();
    expect(screen.queryByRole('button', { name: '검색어 초기화' })).toBeNull();

    typeSearch('부부');
    expect(getCards()).toHaveLength(1);

    fireEvent.click(screen.getByRole('button', { name: '검색어 초기화' }));
    expect(getSearchInput()).toHaveValue('');
    expect(getCards()).toHaveLength(PACKAGE_CODES_FIXTURE.length);
    expect(screen.queryByRole('button', { name: '검색어 초기화' })).toBeNull();
  });

  test('검색 결과가 없으면 안내 문구를 표시한다', async() => {
    await renderModal();

    typeSearch('없는패키지');
    expect(screen.getByText('일치하는 패키지가 없습니다.')).toBeTruthy();
    expect(getCards()).toHaveLength(0);

    typeSearch('');
    expect(screen.queryByText('일치하는 패키지가 없습니다.')).toBeNull();
  });

  test('검색·초기화해도 선택·현재 상태와 저장 값이 유지된다', async() => {
    StandardizedApi.post.mockResolvedValue({});
    await renderModal();

    typeSearch('신규');
    fireEvent.click(getCardById('NEW_PKG'));
    expect(getCardById('NEW_PKG')).toHaveAttribute('aria-pressed', 'true');

    typeSearch('부부');
    expect(getCardById('NEW_PKG')).toBeNull();
    fireEvent.click(getCardById('COUPLE_PKG'));

    typeSearch('');
    expect(getCardById('NEW_PKG')).toHaveAttribute('aria-pressed', 'true');
    expect(getCardById('COUPLE_PKG')).toHaveAttribute('aria-pressed', 'true');
    expect(getCardById('SHORT_PKG')).toHaveAttribute('aria-pressed', 'true');
    expect(getCardById('SHORT_PKG')).toHaveAttribute('data-package-current', 'true');

    typeSearch('없는패키지');
    fireEvent.click(screen.getByText('mapping.pendingPackage.modal.submit'));

    await waitFor(() => expect(StandardizedApi.post).toHaveBeenCalled());
    expect(StandardizedApi.post.mock.calls[0][1]).toMatchObject({
      packagePrice: 570000,
      totalSessions: 8
    });
  });

  test('모달을 닫으면 검색어가 초기화된다', async() => {
    const onClose = jest.fn();
    const view = await renderModal({ onClose });
    typeSearch('부부');

    fireEvent.click(screen.getByText('mapping.pendingPackage.modal.cancel'));
    expect(onClose).toHaveBeenCalled();
    expect(getSearchInput()).toHaveValue('');

    typeSearch('부부');
    const modalProps = { onClose, mapping: mappingFixture, onSuccess: jest.fn() };
    view.rerender(<PendingPackageEditModal {...modalProps} isOpen={false} />);
    view.rerender(<PendingPackageEditModal {...modalProps} isOpen={true} />);
    await findCardByLabel(LONG_LABEL);
    expect(getSearchInput()).toHaveValue('');
  });

  test('스크롤 구조: 검색창은 스크롤 영역 밖, 패키지 그리드는 단일 스크롤 영역 안', async() => {
    await renderModal();

    const body = document.querySelector('.mg-v2-modal-body');
    expect(body).toHaveClass('mg-v2-pending-package-edit', 'mg-v2-package-picker');

    const viewports = document.querySelectorAll('.mg-v2-package-scroll__viewport');
    expect(viewports).toHaveLength(1);
    expect(viewports[0].contains(getSearchInput())).toBe(false);
    getCards().forEach((card) => expect(viewports[0].contains(card)).toBe(true));
  });

  test('아래에 내용이 더 있을 때만 하단 overflow 표시 클래스를 붙인다', async() => {
    await renderModal();
    const viewport = document.querySelector('.mg-v2-package-scroll__viewport');
    const wrapper = viewport.parentElement;
    expect(wrapper).not.toHaveClass('mg-v2-package-scroll--more');

    Object.defineProperty(viewport, 'scrollHeight', { configurable: true, value: 1000 });
    Object.defineProperty(viewport, 'clientHeight', { configurable: true, value: 300 });
    fireEvent.scroll(viewport, { target: { scrollTop: 0 } });
    expect(wrapper).toHaveClass('mg-v2-package-scroll--more');

    fireEvent.scroll(viewport, { target: { scrollTop: 700 } });
    expect(wrapper).not.toHaveClass('mg-v2-package-scroll--more');
  });

  test('PackagePicker CSS: 스코프 한정 단일 스크롤·토큰만 사용', () => {
    const cssPath = path.resolve(__dirname, '../PackagePicker.css');
    const css = fs.readFileSync(cssPath, 'utf8');

    expect(css).toMatch(
      /\.mg-modal__body:has\(> \.mg-v2-package-picker\)\s*\{[^}]*overflow:\s*hidden/s
    );
    expect(css).toMatch(
      /\.mg-v2-modal-body\.mg-v2-package-picker\s*\{[^}]*max-height:\s*none;[^}]*overflow:\s*hidden/s
    );
    expect(css).toMatch(/\.mg-v2-package-scroll__viewport\s*\{[^}]*overflow-y:\s*auto/s);
    expect(css).not.toMatch(/^\s*\.mg-modal__body|^\s*\.mg-v2-modal-body/m);
    expect(css).not.toMatch(/#[0-9a-fA-F]{3,8}\b/);
    expect(css).not.toMatch(/rgba?\(/);
  });

  test('PackageOptionCard CSS: pending-change warning·solid current+selected·padding·hex 없음', () => {
    const cssPath = path.resolve(__dirname, '../PackageOptionCard.css');
    const css = fs.readFileSync(cssPath, 'utf8');

    expect(css).toMatch(
      /\.mg-v2-package-option-card--selected\s*\{[^}]*--mg-v2-color-primary-solid/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-card--current:not\(\.mg-v2-package-option-card--selected\)\s*\{[^}]*--mg-v2-color-primary-subtle/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-card--pending-change\s*\{[^}]*--mg-color-warning-100/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-card--pending-change\s*\{[^}]*--mg-color-warning-500/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-card--pending-change\s*\{[^}]*--mg-color-warning-800/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-card--current\.mg-v2-package-option-card--selected\s*\{[^}]*--mg-v2-color-primary-solid/s
    );
    expect(css).toMatch(/padding-block:\s*var\(--mg-v2-space-4/);
    expect(css).toMatch(/padding-inline:\s*var\(--mg-v2-space-5/);
    expect(css).toMatch(/\.mg-v2-package-option-card__badge/);
    expect(css).toMatch(
      /\.mg-v2-package-option-card\.mg-button\.mg-button--outline[\s\S]*?\{[^}]*min-width:\s*0/
    );
    expect(css).toMatch(/max-height:\s*none\s*!important/);
    expect(css).toMatch(
      /\.mg-v2-package-option-card\.mg-button \.mg-button__text\s*\{[^}]*white-space:\s*nowrap/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-card__header\s*\{[^}]*flex-wrap:\s*nowrap/s
    );
    expect(css).toMatch(
      /\.mg-v2-package-option-card__label\s*\{[^}]*min-width:\s*0/s
    );
    expect(css).not.toMatch(/overflow-wrap:\s*anywhere/);
    expect(css).not.toMatch(/max-height:\s*auto/);
    expect(css).not.toMatch(/#[0-9a-fA-F]{3,8}\b/);
    expect(css).not.toMatch(/rgb\(/);
  });

  test('공유 package-grid는 좁은 폭용 minmax(min(100%, 160px), 1fr)를 쓴다', () => {
    const cssPath = path.resolve(__dirname, '../../MappingEditModal.css');
    const css = fs.readFileSync(cssPath, 'utf8');

    expect(css).toMatch(
      /\.mg-v2-mapping-edit-modal__package-grid\s*\{[^}]*minmax\(min\(100%,\s*160px\),\s*1fr\)/s
    );
  });
});
