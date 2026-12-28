/**
 * MappingCreationModal — P0 핫픽스 (2026-05-28) 가드 + STEP swap 회귀 테스트.
 *
 * 합의서: docs/project-management/2026-05-28/OPTION_B_RESERVATION_FIRST_PLAN.md
 *
 * 검증:
 *  - step 1 만 클릭 후 step 2 "다음" 버튼 disabled (내담자 미선택)
 *  - step 2 (내담자) 선택 후 step 3 "다음" 버튼 disabled (패키지 미선택)
 *  - 패키지 미선택 시 onMappingCreated 미호출, 알림은 error
 *  - 정상 흐름: 완료(step 5) 확인 후 onMappingCreated 호출 — consultantId / clientId / packageName / totalSessions /
 *    packagePrice / paymentTiming 이 포함
 *  - 백엔드 POST body (`mappingData`) 에 `paymentTiming` 필드가 항상 포함
 *    (P0 핫픽스 2026-05-28 H1 회귀 가드: 누락 시 DB `payment_timing` NULL, 사이드바 분기 깨짐)
 *
 * @author MindGarden
 * @since 2026-05-28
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

jest.mock('react-router-dom', () => ({
  __esModule: true,
  useNavigate: () => jest.fn()
}));

jest.mock('../../../utils/ajax', () => ({
  __esModule: true,
  apiGet: jest.fn().mockResolvedValue({ clients: [] }),
  apiPost: jest.fn().mockResolvedValue({ data: { id: 9001 } }),
  apiPut: jest.fn(),
  apiDelete: jest.fn()
}));

jest.mock('../../../api/adminListFetch', () => ({
  __esModule: true,
  adminClientsWithMappingGetAll: jest.fn().mockResolvedValue({ clients: [] }),
  adminMappingsListGetAll: jest.fn().mockResolvedValue({ mappings: [] }),
  adminListGet: jest.fn(),
  buildAdminListParams: jest.fn(),
  buildAdminListUrl: jest.fn()
}));

jest.mock('../../../utils/consultantHelper', () => ({
  __esModule: true,
  getAllConsultantsWithStats: jest.fn().mockResolvedValue([])
}));

jest.mock('../../../utils/notification', () => ({
  __esModule: true,
  default: {
    success: jest.fn(),
    error: jest.fn(),
    warning: jest.fn(),
    info: jest.fn(),
    warn: jest.fn()
  }
}));

jest.mock('../../../utils/commonCodeApi', () => ({
  __esModule: true,
  getTenantCodes: jest.fn().mockResolvedValue([])
}));

jest.mock('../../../utils/safeDisplay', () => ({
  __esModule: true,
  toDisplayString: (v) => (v == null ? '' : String(v))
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
  default: ({ children, onClick, disabled, type = 'button', className, ...rest }) => (
    <button type={type} onClick={onClick} disabled={disabled} className={className} {...rest}>{children}</button>
  )
}));

jest.mock('../../common/ActionBarButton', () => ({
  __esModule: true,
  default: ({ children, onClick, disabled, loading, type = 'button', className }) => (
    <button
      type={type}
      onClick={onClick}
      disabled={disabled || loading}
      className={className}
    >
      {children}
    </button>
  )
}));

jest.mock('../../common/BadgeSelect', () => ({
  __esModule: true,
  default: ({ value, onChange, options = [], multiple }) => (
    <div data-testid="badge-select-mock">
      {options.map((o) => {
        const displayName = o.name || o.label;
        const displayText = o.meta ? `${displayName} ${o.meta}` : o.label;
        return (
        <button 
          key={o.value}
          title={displayText}
          aria-label={displayText}
          onClick={() => {
            if (multiple) {
              const current = Array.isArray(value) ? value : [];
              if (current.includes(o.value)) {
                onChange?.(current.filter(v => v !== o.value));
              } else {
                onChange?.([...current, o.value]);
              }
            } else {
              onChange?.(o.value);
            }
          }}
        >
          {displayText}
        </button>
        );
      })}
      {multiple && options.length > 0 && (
        <button
          type="button"
          data-testid="badge-select-mock-duplicate-select"
          onClick={() => onChange?.([options[0].value, options[0].value])}
        >
          duplicate-select-first
        </button>
      )}
    </div>
  )
}));

jest.mock('../../common/Avatar', () => ({
  __esModule: true,
  default: ({ className }) => (
    <div data-testid="avatar-mock" className={`mg-v2-avatar ${className || ''}`.trim()} />
  )
}));

jest.mock('../../common/SafeText', () => ({
  __esModule: true,
  default: ({ children }) => <span>{children}</span>
}));

jest.mock('../../dashboard-v2/atoms/SearchInput', () => ({
  __esModule: true,
  default: ({ value, onChange, placeholder }) => (
    <input
      type="text"
      value={value || ''}
      onChange={(e) => onChange?.(e.target.value)}
      placeholder={placeholder}
    />
  )
}));

const mockConfirm = jest.fn();
jest.mock('../../../hooks/useConfirm', () => ({
  __esModule: true,
  useConfirm: () => [mockConfirm, () => null],
  default: () => [mockConfirm, () => null]
}));

import MappingCreationModal from '../MappingCreationModal';
import { getAllConsultantsWithStats } from '../../../utils/consultantHelper';
import { getTenantCodes } from '../../../utils/commonCodeApi';
import { apiPost } from '../../../utils/ajax';
import {
  adminClientsWithMappingGetAll,
  adminMappingsListGetAll
} from '../../../api/adminListFetch';
import notificationManager from '../../../utils/notification';

const consultantFixture = [
  {
    consultant: {
      id: 11,
      name: '상담사A',
      email: 'a@example.com',
      phone: '',
      role: 'CONSULTANT',
      profileImageUrl: null
    },
    currentClients: 0,
    totalClients: 0
  }
];

const clientFixture = [{ id: 22, name: '내담자A', email: 'c@example.com', profileImageUrl: null }];

// `STANDARD`/`BASIC` 등 미리 정의된 codeValue 는 컴포넌트가 t() 로 label 을
// 덮어쓰므로 (i18n mock이 key 반환), 테스트는 fallback 라벨 경로를 사용한다.
const packageCodeFixture = [
  {
    codeValue: 'TEST_PKG',
    codeLabel: '표준 패키지',
    koreanName: '표준 패키지',
    extraData: JSON.stringify({ price: 300000, sessions: 5 })
  }
];

const multiPackageCodeFixture = [
  ...packageCodeFixture,
  {
    codeValue: 'TEST_PKG_2',
    codeLabel: '프리미엄 패키지',
    koreanName: '프리미엄 패키지',
    extraData: JSON.stringify({ price: 500000, sessions: 10 })
  }
];

const renderModal = (overrides = {}) => {
  const props = {
    isOpen: true,
    onClose: jest.fn(),
    onMappingCreated: jest.fn(),
    ...overrides
  };
  const utils = render(<MappingCreationModal {...props} />);
  return { ...utils, props };
};

describe('MappingCreationModal — P0 핫픽스 + STEP swap', () => {
  beforeEach(() => {
    getAllConsultantsWithStats.mockReset();
    getAllConsultantsWithStats.mockResolvedValue(consultantFixture);
    adminClientsWithMappingGetAll.mockReset();
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: clientFixture });
    adminMappingsListGetAll.mockReset();
    adminMappingsListGetAll.mockResolvedValue({ mappings: [] });
    apiPost.mockReset();
    apiPost.mockResolvedValue({ data: { id: 9001 } });
    getTenantCodes.mockReset();
    getTenantCodes.mockImplementation((group) => {
      if (group === 'CONSULTATION_PACKAGE') return Promise.resolve(packageCodeFixture);
      return Promise.resolve([]);
    });
    notificationManager.success.mockClear();
    notificationManager.error.mockClear();
    notificationManager.warning.mockClear();
  });

  test('step 1 에서 상담사 미선택 시 "다음" 버튼 disabled', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    const nextButton = screen.getByText('common:action.next');
    expect(nextButton).toBeDisabled();
  });

  test('step 2 에서 내담자 미선택 시 "다음" 버튼 disabled (swap 후)', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    const nextButton = screen.getByText('common:action.next');
    expect(nextButton).toBeDisabled();
  });

  test('step 3 에서 패키지 미선택 시 "다음" 버튼 disabled (default 패키지 제거)', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    const nextButton = screen.getByText('common:action.next');
    expect(nextButton).toBeDisabled();
  });

  test('정상 흐름 → 완료(step 5) 확인 후 onMappingCreated 콜백에 consultantId/clientId/packageName/totalSessions/packagePrice 모두 포함', async () => {
    const onMappingCreated = jest.fn();
    renderModal({ onMappingCreated });

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(screen.getByText('admin:mappingCreation.completionTitle')).toBeInTheDocument());
    expect(onMappingCreated).not.toHaveBeenCalled();

    await act(async () => {
      fireEvent.click(screen.getByText('admin:actions.done'));
    });

    await waitFor(() => expect(onMappingCreated).toHaveBeenCalledTimes(1));
    const payload = onMappingCreated.mock.calls[0][0];
    expect(payload).toMatchObject({
      mappingId: 9001,
      consultantId: 11,
      consultantName: '상담사A',
      clientId: 22,
      clientName: '내담자A',
      packageName: '표준 패키지',
      packagePrice: 300000,
      totalSessions: 5,
      paymentTiming: 'ADVANCE'
    });
  });

  // P0 핫픽스 2026-05-28 (PAYMENT_TIMING_NULL_DEBUG.md H1) 회귀 가드:
  // POST `/api/v1/admin/mappings` 페이로드에 `paymentTiming` 키가 항상 포함되어야 한다.
  // 누락 시 백엔드 Jackson 바인딩이 null 로 처리 → DB payment_timing NULL → 사이드바 SAME_DAY_CARD 분기 깨짐.
  test('ADVANCE 기본값 → apiPost mappingData 에 paymentTiming: "ADVANCE" 포함', async () => {
    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody).toHaveProperty('paymentTiming', 'ADVANCE');
    expect(postedBody).toHaveProperty('consultantId', 11);
    expect(postedBody).toHaveProperty('clientId', 22);
    expect(postedBody).toHaveProperty('packageName', '표준 패키지');
  });

  // P0 후속 회귀 가드 (MAPPING_CREATION_MODAL_STEP3_NEXT_DISABLED_DEBUG.md §G-3):
  // 신규 mount → step 3 까지 진입한 직후 (apiPost 호출 전) "다음" 버튼은 반드시 disabled.
  // useState 초기값이 다시 DEFAULT_MAPPING_CONFIG (truthy default) 로 회귀하면 본 테스트가 실패한다.
  test('useState 초기값 회귀 가드 — 신규 mount 직후 step 3 진입 시 "다음" 버튼 disabled', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    // 패키지 클릭 전 시점에서 apiPost 미호출 + "다음" disabled 동시 단언 (DEFAULT_MAPPING_CONFIG 강제 적용 방지).
    expect(apiPost).not.toHaveBeenCalled();
    expect(screen.getByText('common:action.next')).toBeDisabled();
  });

  test('step 3 진입 시 settled 이력 있으면 이전 패키지 자동 선택 + 다음 버튼 enabled', async () => {
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: clientFixture });
    adminMappingsListGetAll.mockResolvedValue({
      data: [{
        id: 501,
        clientId: 22,
        consultantId: 11,
        packageName: '표준 패키지',
        totalSessions: 5,
        packagePrice: 300000,
        paymentStatus: 'PAY',
        createdAt: '2026-05-01T00:00:00.000Z'
      }]
    });

    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByTestId('mapping-creation-previous-package-hint')).toBeInTheDocument());
    await waitFor(() => expect(screen.getByText('common:action.next')).not.toBeDisabled());
  });

  test('step 3 진입 시 단종 패키지 이력이면 자동 선택 없음 + discontinued 안내', async () => {
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: clientFixture });
    adminMappingsListGetAll.mockResolvedValue({
      data: [{
        id: 502,
        clientId: 22,
        consultantId: 11,
        packageName: '단종 패키지',
        totalSessions: 99,
        packagePrice: 999999,
        paymentStatus: 'DEP',
        createdAt: '2026-05-01T00:00:00.000Z'
      }]
    });

    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByTestId('mapping-creation-discontinued-package-hint')).toBeInTheDocument());
    expect(screen.queryByTestId('mapping-creation-previous-package-hint')).toBeNull();
    expect(screen.getByText('common:action.next')).toBeDisabled();
  });

  // P1 후속 가드 (MAPPING_CREATION_MODAL_STEP3_NEXT_DISABLED_DEBUG.md §F-1):
  // 패키지 카드 클릭 → paymentInfo.{packageName, totalSessions, packagePrice} 갱신 →
  // canProceed(step=3) true → "다음" 버튼 enabled 로 전환되어야 함.
  test('step 3 에서 패키지 클릭 후 "다음" 버튼 enabled', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    expect(screen.getByText('common:action.next')).toBeDisabled();
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    await waitFor(() => expect(screen.getByText('common:action.next')).not.toBeDisabled());
  });

  // P1 후속 가드 (MAPPING_CREATION_MODAL_STEP3_NEXT_DISABLED_DEBUG.md §F-3 / §H4):
  // STEPS_CONFIG key=2 라벨 = '내담자', key=3 라벨 = '패키지' 가 본문 step 콘텐츠와 정합.
  // PR #47 step swap 의도와 일치하도록 라벨/아이콘이 swap 되었음을 보장.
  test('STEPS_CONFIG 라벨 ↔ 본문 step 콘텐츠 정합 (key=2 내담자, key=3 패키지)', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    // step 1 시점: 스테퍼에 key=2 라벨('내담자'), key=3 라벨('패키지') 모두 존재.
    expect(screen.getAllByText('내담자').length).toBeGreaterThan(0);
    expect(screen.getAllByText('패키지').length).toBeGreaterThan(0);
    // step 2 진입 → 본문 selectClient h3 노출 (스테퍼 '내담자' 와 정합).
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.step.selectClient')).toBeInTheDocument());
    // step 3 진입 → 본문 selectPackage h3 노출 (스테퍼 '패키지' 와 정합).
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.step.selectPackage')).toBeInTheDocument());
  });

  test('SAME_DAY_CARD 선택 → apiPost mappingData 에 paymentTiming: "SAME_DAY_CARD" + remainingSessions: 0', async () => {
    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    // step 4 진입 후 SAME_DAY_CARD 라디오 선택
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    const sameDayRadio = screen.getByDisplayValue('SAME_DAY_CARD');
    fireEvent.click(sameDayRadio);

    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody).toHaveProperty('paymentTiming', 'SAME_DAY_CARD');
    // 사후 카드는 선납 기본값 BANK_TRANSFER 를 그대로 보내지 않는다.
    expect(postedBody).toHaveProperty('paymentMethod', 'CARD');
    // 옵션 B: 사후 카드 결제 시 신규 배정에 회기 즉시 부여하지 않고 PENDING_PAYMENT 유지
    expect(postedBody).toHaveProperty('remainingSessions', 0);
    expect(postedBody).toHaveProperty('totalSessions', 5);

    // step 5 완료 화면: completion 섹션·당일 카드 안내 문구 표시
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.completionTitle')).toBeInTheDocument());
    expect(document.querySelector('.mg-v2-mapping-creation-modal__completion')).toBeTruthy();
    expect(screen.getByText('admin:mappingCreation.paymentTiming.sameDayCardCompletionNotice')).toBeInTheDocument();
  });

  test('일반 내담자는 기관연계 라디오가 없고 가예약만 선택 가능', async () => {
    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    expect(screen.queryByDisplayValue('INSTITUTION_LINK')).toBeNull();
    expect(screen.getByDisplayValue('SAME_DAY_CARD')).toBeInTheDocument();
    expect(screen.getByDisplayValue('ADVANCE')).toBeInTheDocument();
  });

  test('타기관 내담자는 기관연계만 배정하고 가예약 라디오가 없다', async () => {
    adminClientsWithMappingGetAll.mockResolvedValue({
      clients: [{
        id: 33,
        name: '타기관내담자',
        email: 'inst@example.com',
        profileImageUrl: null,
        engagementType: 'INSTITUTION_LINK'
      }]
    });
    adminMappingsListGetAll.mockResolvedValue({ mappings: [] });

    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('타기관내담자')).toBeInTheDocument());
    fireEvent.click(screen.getByText('타기관내담자'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByLabelText(/고정 금액/)).toBeInTheDocument());
    fireEvent.change(screen.getByLabelText(/고정 금액/), { target: { value: '150000' } });
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    expect(screen.getByDisplayValue('INSTITUTION_LINK')).toBeInTheDocument();
    expect(screen.queryByDisplayValue('SAME_DAY_CARD')).toBeNull();
    expect(screen.queryByDisplayValue('ADVANCE')).toBeNull();

    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody).toHaveProperty('paymentTiming', 'INSTITUTION_LINK');
    expect(postedBody).toHaveProperty('remainingSessions', 0);
    expect(postedBody).toHaveProperty('packageName', '기관연계');
    expect(postedBody).toHaveProperty('packagePrice', 150000);
    expect(postedBody).toHaveProperty('totalSessions', 0);
  });

  test('타기관 내담자면 결제 카드를 고르지 않아도 payload paymentTiming 이 INSTITUTION_LINK', async () => {
    const institutionClient = {
      id: 23,
      name: '타기관내담자',
      email: 'inst@example.com',
      profileImageUrl: null,
      engagementType: 'INSTITUTION_LINK'
    };
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: [institutionClient] });
    adminMappingsListGetAll.mockResolvedValue({ mappings: [] });

    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('타기관내담자')).toBeInTheDocument());
    expect(screen.getByTestId('engagement-type-badge')).toHaveTextContent('기관연계');
    fireEvent.click(screen.getByText('타기관내담자'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByLabelText(/고정 금액/)).toBeInTheDocument());
    expect(screen.queryByText('표준 패키지 (5회, 300,000원)')).toBeNull();
    fireEvent.change(screen.getByLabelText(/고정 금액/), { target: { value: '120000' } });
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    expect(screen.queryByDisplayValue('SAME_DAY_CARD')).toBeNull();
    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody).toHaveProperty('paymentTiming', 'INSTITUTION_LINK');
    expect(postedBody).toHaveProperty('remainingSessions', 0);
  });

  // P0: extra_data.sessions=0 이 parseInt(...) || 20 으로 20회가 되면 안 됨 (검사 단품)
  test('회기 0 패키지 선택 시 totalSessions=0 유지 (20으로 치환 금지)', async () => {
    getTenantCodes.mockImplementation((group) => {
      if (group === 'CONSULTATION_PACKAGE') {
        return Promise.resolve([
          {
            codeValue: 'PSYCH_TEST',
            codeLabel: '심리검사',
            koreanName: '심리검사',
            extraData: JSON.stringify({ price: 50000, sessions: 0 })
          }
        ]);
      }
      return Promise.resolve([]);
    });

    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('심리검사 (0회, 50,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('심리검사 (0회, 50,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody).toHaveProperty('totalSessions', 0);
    expect(postedBody).toHaveProperty('packageName', '심리검사');
    expect(postedBody).toHaveProperty('packagePrice', 50000);
  });

  // 2026-05-28 카드형 결제 방식 선택 UI 회귀 가드
  // (MAPPING_PAYMENT_TIMING_CARD_SELECT_DESIGN.md)
  describe('결제 방식 카드형 선택 UI (2026-05-28)', () => {
    const advanceToStep4 = async () => {
      await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
      fireEvent.click(screen.getByText('상담사A'));
      await act(async () => {
        fireEvent.click(screen.getByText('common:action.next'));
      });
      await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
      fireEvent.click(screen.getByText('내담자A'));
      await act(async () => {
        fireEvent.click(screen.getByText('common:action.next'));
      });
      await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
      fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
      await act(async () => {
        fireEvent.click(screen.getByText('common:action.next'));
      });
      await waitFor(() =>
        expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument()
      );
    };

    test('카드형 마크업이라도 native <input type="radio" value="SAME_DAY_CARD"> 가 보존되어야 함 (회귀 가드)', async () => {
      renderModal();
      await advanceToStep4();
      const sameDayRadio = screen.getByDisplayValue('SAME_DAY_CARD');
      const advanceRadio = screen.getByDisplayValue('ADVANCE');
      expect(sameDayRadio).toBeInTheDocument();
      expect(advanceRadio).toBeInTheDocument();
      expect(screen.queryByDisplayValue('INSTITUTION_LINK')).toBeNull();
      expect(sameDayRadio.tagName).toBe('INPUT');
      expect(sameDayRadio.getAttribute('type')).toBe('radio');
    });

    test('카드 click → paymentTiming state 가 카드 값으로 전환', async () => {
      renderModal();
      await advanceToStep4();
      // 기본 ADVANCE 가 selected
      const advanceCard = screen.getByTestId('payment-timing-card-ADVANCE');
      const sameDayCard = screen.getByTestId('payment-timing-card-SAME_DAY_CARD');
      expect(advanceCard.className).toContain('payment-timing-card--selected');
      expect(sameDayCard.className).not.toContain('payment-timing-card--selected');

      // SAME_DAY_CARD 카드 click → state 전환
      fireEvent.click(screen.getByDisplayValue('SAME_DAY_CARD'));

      expect(screen.getByTestId('payment-timing-card-SAME_DAY_CARD').className)
        .toContain('payment-timing-card--selected');
      expect(screen.getByTestId('payment-timing-card-ADVANCE').className)
        .not.toContain('payment-timing-card--selected');
    });

    test('Selected 카드에 CheckCircle 아이콘 노출 (Default 카드에는 미노출)', async () => {
      renderModal();
      await advanceToStep4();
      // 기본 ADVANCE selected → CheckCircle 표시
      expect(screen.getByTestId('payment-timing-card-check-ADVANCE')).toBeInTheDocument();
      expect(screen.queryByTestId('payment-timing-card-check-SAME_DAY_CARD')).toBeNull();

      // SAME_DAY_CARD 선택 시 CheckCircle 이 SAME_DAY_CARD 로 이동
      fireEvent.click(screen.getByDisplayValue('SAME_DAY_CARD'));
      expect(screen.getByTestId('payment-timing-card-check-SAME_DAY_CARD')).toBeInTheDocument();
      expect(screen.queryByTestId('payment-timing-card-check-ADVANCE')).toBeNull();
    });

    test('결제 참조번호 입력은 카드일 때만 — 계좌이체·현금은 숨기고 자동 참조번호(BANK_ / CASH_)로 전송', async () => {
      renderModal();
      await advanceToStep4();
      expect(screen.queryByTestId('mapping-creation-payment-reference')).toBeNull();

      fireEvent.click(screen.getByText('admin:labels.creditCard'));
      expect(screen.getByTestId('mapping-creation-payment-reference')).toBeInTheDocument();

      fireEvent.click(screen.getByText('admin:labels.cash'));
      expect(screen.queryByTestId('mapping-creation-payment-reference')).toBeNull();

      await act(async () => {
        fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
      });
      await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
      const [, postedBody] = apiPost.mock.calls[0];
      expect(postedBody.paymentMethod).toBe('CASH');
      expect(postedBody.paymentReference).toMatch(/^CASH_\d{8}_\d{6}$/);
    });
  });

  test('ACTIVE 배정 존재 시 합산 안내 배너 표시 (선납 생성은 차단하지 않음)', async () => {
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: clientFixture });
    adminMappingsListGetAll.mockResolvedValue({
      data: [{
        id: 75,
        consultantId: 11,
        clientId: 22,
        status: 'ACTIVE',
        remainingSessions: 3,
        totalSessions: 10
      }]
    });

    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));

    await waitFor(() => expect(screen.getByTestId('active-mapping-merge-hint')).toBeInTheDocument());
    expect(screen.getByTestId('active-mapping-merge-hint')).toHaveTextContent(
      '추가 패키지 결제 시 기존 활성 배정 회기에 합산됩니다.'
    );
  });

  test('ACTIVE remaining≥1 이면 SAME_DAY_CARD 라디오 disabled + 차단 힌트', async () => {
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: clientFixture });
    adminMappingsListGetAll.mockResolvedValue({
      data: [{
        id: 75,
        consultantId: 11,
        clientId: 22,
        status: 'ACTIVE',
        remainingSessions: 3,
        totalSessions: 10
      }]
    });
    apiPost.mockClear();

    renderModal();

    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByDisplayValue('SAME_DAY_CARD')).toBeInTheDocument());
    expect(screen.getByDisplayValue('SAME_DAY_CARD')).toBeDisabled();
    expect(screen.getByTestId('same-day-blocked-active-remaining-hint')).toBeInTheDocument();
    expect(screen.getByTestId('payment-timing-card-SAME_DAY_CARD')).toHaveAttribute('aria-disabled', 'true');
  });
});

describe('MappingCreationModal — person picker cards', () => {
  beforeEach(() => {
    getAllConsultantsWithStats.mockReset();
    getAllConsultantsWithStats.mockResolvedValue(consultantFixture);
    adminClientsWithMappingGetAll.mockReset();
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: clientFixture });
    adminMappingsListGetAll.mockReset();
    adminMappingsListGetAll.mockResolvedValue({ mappings: [] });
    getTenantCodes.mockReset();
    getTenantCodes.mockResolvedValue(packageCodeFixture);
  });

  it('상담사 카드가 native selectable button + 스펙 클래스를 가진다', async() => {
    const { container } = renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());

    const grid = container.querySelector('.mg-v2-mapping-creation-modal__grid');
    expect(grid).toBeTruthy();

    const card = screen.getByText('상담사A').closest('button.mg-v2-mapping-creation-modal__card');
    expect(card).toBeTruthy();
    expect(card.tagName).toBe('BUTTON');
    expect(card.className).not.toMatch(/mg-button/);
    expect(card).toHaveAttribute('aria-pressed', 'false');
    const avatar = card.querySelector('.mg-v2-mapping-creation-modal__avatar');
    expect(avatar).toBeTruthy();
    expect(avatar.classList.contains('mg-v2-avatar')).toBe(true);
    expect(card.querySelector('.mg-v2-mapping-creation-modal__card-info')).toBeTruthy();

    fireEvent.click(card);
    expect(card).toHaveAttribute('aria-pressed', 'true');
    expect(card.classList.contains('mg-v2-mapping-creation-modal__card--selected')).toBe(true);
    // selected 시에도 padding calc 축소 클래스 없음 · 전역 button overflow 탈출 클래스 유지
    expect(card.className).not.toMatch(/flush|compact|tight/);
    expect(card.className).toContain('mg-v2-mapping-creation-modal__card');
    expect(avatar.classList.contains('mg-v2-mapping-creation-modal__avatar')).toBe(true);
  });

  it('내담자 카드도 native selectable 구조를 유지한다', async() => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async() => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());

    const card = screen.getByText('내담자A').closest('button.mg-v2-mapping-creation-modal__card');
    expect(card).toBeTruthy();
    expect(card.className).not.toMatch(/mg-button/);
    expect(card.querySelector('.mg-v2-mapping-creation-modal__card-info')).toHaveTextContent('c@example.com');
  });

  it('내담자 피커는 21명 이상에서 20명에서 멈추지 않고 21번째를 검색한다', async() => {
    const manyClients = Array.from({ length: 21 }, (_, index) => ({
      id: index + 1,
      name: `내담자${index + 1}`,
      email: `c${index + 1}@example.com`,
      profileImageUrl: null
    }));
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: manyClients, count: 21 });
    adminMappingsListGetAll.mockResolvedValue({ mappings: [], count: 0 });

    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async() => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('내담자21')).toBeInTheDocument());
    expect(adminClientsWithMappingGetAll).toHaveBeenCalled();
    expect(screen.getAllByText(/^내담자\d+$/).length).toBeGreaterThanOrEqual(21);

    const search = screen.getByPlaceholderText('admin:mappingCreation.searchClientPlaceholder');
    fireEvent.change(search, { target: { value: '내담자21' } });
    await waitFor(() => expect(screen.getByText('내담자21')).toBeInTheDocument());
    expect(screen.queryByText('내담자20')).not.toBeInTheDocument();
  });
});

// 다중 상품(패키지) 선택 등록 전 확인 모달 (useConfirm) 회귀 가드.
describe('MappingCreationModal — 다중 상품 선택 등록 전 확인 모달', () => {
  beforeEach(() => {
    getAllConsultantsWithStats.mockReset();
    getAllConsultantsWithStats.mockResolvedValue(consultantFixture);
    adminClientsWithMappingGetAll.mockReset();
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: clientFixture });
    adminMappingsListGetAll.mockReset();
    adminMappingsListGetAll.mockResolvedValue({ mappings: [] });
    apiPost.mockReset();
    apiPost.mockResolvedValue({ data: { id: 9002 } });
    getTenantCodes.mockReset();
    getTenantCodes.mockImplementation((group) => {
      if (group === 'CONSULTATION_PACKAGE') return Promise.resolve(multiPackageCodeFixture);
      return Promise.resolve([]);
    });
    notificationManager.success.mockClear();
    notificationManager.error.mockClear();
    notificationManager.warning.mockClear();
    mockConfirm.mockReset();
  });

  const advanceToStep3AndSelectTwoPackages = async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    fireEvent.click(screen.getByText('프리미엄 패키지 (10회, 500,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
  };

  test('상품 2개 선택 후 등록 클릭 → confirm 호출, 취소(false) 시 apiPost 미호출', async () => {
    mockConfirm.mockResolvedValue(false);
    await advanceToStep3AndSelectTwoPackages();

    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(mockConfirm).toHaveBeenCalledTimes(1));
    expect(apiPost).not.toHaveBeenCalled();
  });

  test('상품 2개 선택 후 등록 클릭 → confirm 확인(true) 시 apiPost 1회 호출', async () => {
    mockConfirm.mockResolvedValue(true);
    await advanceToStep3AndSelectTwoPackages();

    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    expect(mockConfirm).toHaveBeenCalledTimes(1);
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody.packageName).toContain('표준 패키지');
    expect(postedBody.packageName).toContain('프리미엄 패키지');
  });

  test('상품 1개만 선택하면 confirm 미호출 — 바로 apiPost', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    fireEvent.click(screen.getByText('표준 패키지 (5회, 300,000원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());

    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    expect(mockConfirm).not.toHaveBeenCalled();
  });

  test('요청 내 동일 상품이 중복으로 전달돼도 handlePackageSelection 이 value 기준 dedupe — 확인 모달 미노출, apiPost 1회', async () => {
    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('표준 패키지 (5회, 300,000원)')).toBeInTheDocument());
    // BadgeSelect onChange 에 동일 value 가 두 번 담긴 배열을 직접 전달 — dedupe 회귀 가드.
    fireEvent.click(screen.getByTestId('badge-select-mock-duplicate-select'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());

    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    expect(mockConfirm).not.toHaveBeenCalled();
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody.packageName).toBe('표준 패키지');
    expect(postedBody.totalSessions).toBe(5);
  });

  test('0원 패키지만 있어도 목록에 보이고 배정 생성 payload 가격이 0이다', async () => {
    getTenantCodes.mockImplementation((group) => {
      if (group === 'CONSULTATION_PACKAGE') {
        return Promise.resolve([
          {
            codeValue: 'FREE_PKG',
            codeLabel: '무료 회기',
            koreanName: '무료 회기',
            extraData: JSON.stringify({ price: 0, sessions: 5 })
          }
        ]);
      }
      return Promise.resolve([]);
    });

    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('내담자A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('내담자A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });

    await waitFor(() => expect(screen.getByText('무료 회기 (5회, 0원)')).toBeInTheDocument());
    expect(screen.queryByText('admin:mappingCreation.noPackageData')).toBeNull();
    fireEvent.click(screen.getByText('무료 회기 (5회, 0원)'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('admin:mappingCreation.createMapping')).toBeInTheDocument());
    await act(async () => {
      fireEvent.click(screen.getByText('admin:mappingCreation.createMapping'));
    });

    await waitFor(() => expect(apiPost).toHaveBeenCalledTimes(1));
    const [, postedBody] = apiPost.mock.calls[0];
    expect(postedBody).toHaveProperty('packagePrice', 0);
    expect(postedBody).toHaveProperty('paymentAmount', 0);
    expect(postedBody).toHaveProperty('totalSessions', 5);
    expect(postedBody).toHaveProperty('packageName', '무료 회기');
  });

  test('타기관 고정 금액 0원이면 다음으로 진행하지 않고 API를 호출하지 않는다', async () => {
    adminClientsWithMappingGetAll.mockResolvedValue({
      clients: [{
        id: 33,
        name: '타기관내담자',
        email: 'inst@example.com',
        profileImageUrl: null,
        engagementType: 'INSTITUTION_LINK'
      }]
    });

    renderModal();
    await waitFor(() => expect(screen.getByText('상담사A')).toBeInTheDocument());
    fireEvent.click(screen.getByText('상담사A'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByText('타기관내담자')).toBeInTheDocument());
    fireEvent.click(screen.getByText('타기관내담자'));
    await act(async () => {
      fireEvent.click(screen.getByText('common:action.next'));
    });
    await waitFor(() => expect(screen.getByLabelText(/고정 금액/)).toBeInTheDocument());
    fireEvent.change(screen.getByLabelText(/고정 금액/), { target: { value: '0' } });

    const nextButton = screen.getByText('common:action.next');
    expect(nextButton).toBeDisabled();
    expect(apiPost).not.toHaveBeenCalled();
  });
});
