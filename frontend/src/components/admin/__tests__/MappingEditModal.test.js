/**
 * MappingEditModal — 회기 0 검증 가드 · 패키지명 검색 · 단일 스크롤 회귀 테스트.
 *
 * @author MindGarden
 * @since 2026-07-13
 */

import React from 'react';
import { render, screen, fireEvent, act, waitFor } from '@testing-library/react';

jest.mock('react-i18next', () => {
  const adminKo = require('../../../locales/ko/admin.json');
  const passthroughT = (key, fallback) => (typeof fallback === 'string' ? fallback : key);
  const adminT = (key, fallback) => {
    const text = key.split('.').reduce((node, part) => node?.[part], adminKo);
    return typeof text === 'string' ? text : passthroughT(key, fallback);
  };
  const byNamespace = { admin: { t: adminT } };
  const defaultValue = { t: passthroughT };
  return {
    __esModule: true,
    useTranslation: (ns) => byNamespace[ns] || defaultValue,
    initReactI18next: { type: '3rdParty', init: jest.fn() }
  };
});

jest.mock('../../../utils/notification', () => ({
  __esModule: true,
  default: {
    show: jest.fn(),
    success: jest.fn(),
    error: jest.fn(),
    warning: jest.fn()
  }
}));

/**
 * PR-E CSRF: MappingEditModal handleSubmit 은 csrfTokenManager.put 을 사용한다.
 * 실제 매니저는 먼저 CSRF GET 을 치므로 global.fetch 첫 호출에 body 가 없다.
 * put 이 mutating fetch 와 동일하게 위임하도록 목하고, beforeEach 에서 구현을 재바인딩한다
 * (CRA resetMocks 가 factory 구현을 비우기 때문).
 */
jest.mock('../../../utils/csrfTokenManager', () => ({
  __esModule: true,
  default: {
    put: jest.fn(),
    getToken: jest.fn(),
    fetchWithCsrf: jest.fn()
  }
}));

jest.mock('../../../utils/commonCodeApi', () => ({
  __esModule: true,
  getTenantCodes: jest.fn()
}));

jest.mock('../../common/modals/UnifiedModal', () => ({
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

jest.mock('../../common/MGButton', () => ({
  __esModule: true,
  default: ({
    children,
    onClick,
    disabled,
    type = 'button',
    className,
    loading,
    variant,
    preventDoubleClick,
    ...rest
  }) => (
    <button type={type} onClick={onClick} disabled={disabled || loading} className={className} {...rest}>
      {children}
    </button>
  )
}));

jest.mock('../../common', () => ({
  __esModule: true,
  ActionButton: ({ children, onClick, disabled }) => (
    <button type="button" onClick={onClick} disabled={disabled}>{children}</button>
  ),
  StatusBadge: ({ children }) => <span>{children}</span>
}));

jest.mock('../../common/SafeText', () => ({
  __esModule: true,
  default: ({ children }) => <span>{children}</span>
}));

jest.mock('../../erp/common/erpMgButtonProps', () => ({
  __esModule: true,
  buildErpMgButtonClassName: () => 'erp-btn',
  ERP_MG_BUTTON_LOADING_TEXT: '처리 중...'
}));

import csrfTokenManager from '../../../utils/csrfTokenManager';
import { getTenantCodes } from '../../../utils/commonCodeApi';
import MappingEditModal from '../MappingEditModal';

const buildPackageCode = (codeValue, label, sessions, price, sortOrder) => ({
  codeValue,
  codeLabel: label,
  koreanName: label,
  extraData: JSON.stringify({ sessions, price }),
  sortOrder
});

const PACKAGE_CODES_FIXTURE = [
  buildPackageCode('PSYCH_TEST', '심리검사', 0, 50000, 1),
  buildPackageCode('COUPLE_PKG', '부부상담 5회', 5, 400000, 2),
  buildPackageCode('EN_PKG', 'Premium Care', 8, 640000, 3),
  buildPackageCode('NEW_PKG', '신규 종합검사 패키지', 2, 120000, 99)
];

const mappingFixture = {
  id: 42,
  packageName: '심리검사',
  packagePrice: 50000,
  totalSessions: 0,
  consultantName: '상담사A',
  clientName: '내담자A',
  status: 'ACTIVE'
};

describe('MappingEditModal — 회기 0 검증', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    getTenantCodes.mockResolvedValue(PACKAGE_CODES_FIXTURE);
    sessionStorage.setItem('tenantId', 'test-tenant');
    localStorage.setItem('tenantId', 'test-tenant');
    global.fetch = jest.fn().mockResolvedValue({
      ok: true,
      json: async() => ({ success: true, message: 'ok', data: { id: 42 } })
    });
    csrfTokenManager.getToken.mockResolvedValue('test-csrf-token');
    csrfTokenManager.fetchWithCsrf.mockImplementation((url, options = {}) => global.fetch(url, options));
    csrfTokenManager.put.mockImplementation((url, data, options = {}) => global.fetch(url, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        ...(options.headers || {})
      },
      credentials: 'include',
      body: JSON.stringify(data)
    }));
  });

  afterEach(() => {
    delete global.fetch;
    sessionStorage.clear();
    localStorage.clear();
  });

  test('totalSessions=0 배정은 폼에 0으로 유지되고 제출이 거부되지 않는다', async () => {
    const onSuccess = jest.fn();
    render(
      <MappingEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={onSuccess}
      />
    );

    await waitFor(() => expect(screen.getAllByText('심리검사').length).toBeGreaterThan(0));

    // 0회기가 표시되어야 함 (!totalSessions 가드였다면 검증 실패 / || '' 로 비워짐)
    expect(screen.getAllByText(/0회기/).length).toBeGreaterThan(0);

    await act(async () => {
      fireEvent.click(screen.getByText('수정 완료'));
    });

    await waitFor(() => expect(csrfTokenManager.put).toHaveBeenCalled());
    const [, putBody] = csrfTokenManager.put.mock.calls[0];
    expect(putBody.totalSessions).toBe(0);
    expect(putBody.packagePrice).toBe(50000);

    const mutatingCall = global.fetch.mock.calls.find(([, opts]) => opts && typeof opts.body === 'string');
    expect(mutatingCall).toBeDefined();
    const body = JSON.parse(mutatingCall[1].body);
    expect(body.totalSessions).toBe(0);
    expect(body.packagePrice).toBe(50000);
    expect(onSuccess).toHaveBeenCalled();
  });
});

describe('MappingEditModal — 패키지명 검색·단일 스크롤', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    getTenantCodes.mockResolvedValue(PACKAGE_CODES_FIXTURE);
  });

  const getCards = () => Array.from(document.querySelectorAll('button.mg-v2-package-option-card'));

  const getCardById = (id) => document.querySelector(`[data-package-id="${id}"]`);

  const getSearchInput = () => screen.getByRole('searchbox', { name: '패키지명 검색' });

  const typeSearch = (value) => fireEvent.change(getSearchInput(), { target: { value } });

  const renderModal = async (props = {}) => {
    const view = render(
      <MappingEditModal
        isOpen={true}
        onClose={jest.fn()}
        mapping={mappingFixture}
        onSuccess={jest.fn()}
        {...props}
      />
    );
    await waitFor(() => expect(getCardById('PSYCH_TEST')).toHaveAttribute('aria-pressed', 'true'));
    return view;
  };

  test('검색·초기화: 필터링 후 전체 목록을 복원한다', async() => {
    await renderModal();
    expect(getCards()).toHaveLength(PACKAGE_CODES_FIXTURE.length);

    typeSearch('  PREMIUM ');
    expect(getCards()).toHaveLength(1);
    expect(getCardById('EN_PKG')).not.toBeNull();

    fireEvent.click(screen.getByRole('button', { name: '검색어 초기화' }));
    expect(getSearchInput()).toHaveValue('');
    expect(getCards()).toHaveLength(PACKAGE_CODES_FIXTURE.length);
  });

  test('빈 결과 안내 문구를 표시한다', async() => {
    await renderModal();

    typeSearch('없는패키지');
    expect(screen.getByText('일치하는 패키지가 없습니다.')).toBeTruthy();
    expect(getCards()).toHaveLength(0);
  });

  test('검색 중 선택해도 선택·현재 상태가 유지되고 배지가 한국어로 표시된다', async() => {
    await renderModal();

    typeSearch('신규');
    fireEvent.click(getCardById('NEW_PKG'));
    typeSearch('부부');
    expect(getCardById('NEW_PKG')).toBeNull();
    typeSearch('');

    expect(getCardById('NEW_PKG')).toHaveAttribute('aria-pressed', 'true');
    expect(getCardById('NEW_PKG').textContent).toContain('변경예정');
    expect(getCardById('PSYCH_TEST')).toHaveAttribute('aria-pressed', 'true');
    expect(getCardById('PSYCH_TEST')).toHaveAttribute('data-package-current', 'true');
    expect(getCardById('PSYCH_TEST').textContent).toContain('현재');
  });

  test('모달을 닫으면 검색어가 초기화된다', async() => {
    const onClose = jest.fn();
    await renderModal({ onClose });
    typeSearch('부부');

    fireEvent.click(screen.getByText('admin.actions.cancel'));

    expect(onClose).toHaveBeenCalled();
    expect(getSearchInput()).toHaveValue('');
  });

  test('스크롤 구조: 검색창은 스크롤 영역 밖, 패키지 그리드는 단일 스크롤 영역 안', async() => {
    await renderModal();

    const body = document.querySelector('.mg-v2-modal-body');
    expect(body).toHaveClass('mg-v2-mapping-edit-modal', 'mg-v2-package-picker');

    const viewports = document.querySelectorAll('.mg-v2-package-scroll__viewport');
    expect(viewports).toHaveLength(1);
    expect(viewports[0].contains(getSearchInput())).toBe(false);
    getCards().forEach((card) => expect(viewports[0].contains(card)).toBe(true));
  });
});
