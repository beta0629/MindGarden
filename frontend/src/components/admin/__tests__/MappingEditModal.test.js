/**
 * MappingEditModal — 회기 0 검증 가드 회귀 테스트.
 *
 * @author MindGarden
 * @since 2026-07-13
 */

import React from 'react';
import { render, screen, fireEvent, act, waitFor } from '@testing-library/react';

jest.mock('react-i18next', () => {
  const stableT = (key, fallback) => (typeof fallback === 'string' ? fallback : key);
  return {
    __esModule: true,
    useTranslation: () => ({ t: stableT }),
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
  getTenantCodes: jest.fn().mockResolvedValue([
    {
      codeValue: 'PSYCH_TEST',
      codeLabel: '심리검사',
      koreanName: '심리검사',
      extraData: JSON.stringify({ sessions: 0, price: 50000 })
    }
  ])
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
  default: ({ children, onClick, disabled, type = 'button', className, loading }) => (
    <button type={type} onClick={onClick} disabled={disabled || loading} className={className}>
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
import MappingEditModal from '../MappingEditModal';

describe('MappingEditModal — 회기 0 검증', () => {
  const mappingFixture = {
    id: 42,
    packageName: '심리검사',
    packagePrice: 50000,
    totalSessions: 0,
    consultantName: '상담사A',
    clientName: '내담자A',
    status: 'ACTIVE'
  };

  beforeEach(() => {
    jest.clearAllMocks();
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
