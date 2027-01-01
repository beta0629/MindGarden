/**
 * PartialRefundModal — 월 정액은 서버가 계산한 환불액과 남은 회기 전체로 환불한다. 회기권 화면은 그대로다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';

const mockConfirm = jest.fn();
const mockGet = jest.fn();

jest.mock('react-i18next', () => {
  const adminKo = require('../../../../locales/ko/admin.json');
  const t = (key, params) => {
    const [, path] = /^admin:(.+)$/.exec(String(key)) || [];
    const text = path?.split('.').reduce((node, part) => node?.[part], adminKo);
    return typeof text === 'string'
      ? text.replace(/\{\{(\w+)\}\}/g, (_match, name) => String(params?.[name] ?? ''))
      : key;
  };
  return { __esModule: true, useTranslation: () => ({ t }) };
});

jest.mock('../../../../utils/ajax', () => ({ __esModule: true, apiPost: jest.fn() }));

jest.mock('../../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: { get: (...args) => mockGet(...args) }
}));

jest.mock('../../../../utils/notification', () => ({
  __esModule: true,
  default: { success: jest.fn(), error: jest.fn(), warning: jest.fn() },
  showNotification: jest.fn()
}));

jest.mock('../../../../hooks/useConfirm', () => ({
  __esModule: true,
  useConfirm: () => [mockConfirm, () => null]
}));

jest.mock('../../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children, actions }) => (isOpen ? <div role="dialog">{children}{actions}</div> : null)
}));

import PartialRefundModal from '../PartialRefundModal';
import { apiPost } from '../../../../utils/ajax';
import { showNotification } from '../../../../utils/notification';

const PREVIEW_URL = '/api/v1/admin/mappings/monthly-subscription/77/refund-preview';
const SESSION_PASS_PREVIEW_URL = (refundSessions) =>
  `/api/v1/admin/mappings/77/partial-refund-preview?refundSessions=${refundSessions}`;
const REASON = '개인 사정으로 종료';

/** 결제한 지 오래된 매핑. 회기권이면 15일 경고가 뜬다. */
const buildMapping = (overrides = {}) => ({
  id: 77,
  clientName: '내담자A',
  consultantName: '상담사A',
  status: 'ACTIVE',
  packagePrice: 400000,
  totalSessions: 4,
  usedSessions: 2,
  remainingSessions: 2,
  paymentDate: '2026-01-02',
  usageType: 'MONTHLY_SUBSCRIPTION',
  ...overrides
});

const renderModal = (mapping) => render(
  <PartialRefundModal isOpen mapping={mapping} onClose={jest.fn()} onSuccess={jest.fn()} />
);

const enterReason = () => fireEvent.change(
  screen.getByPlaceholderText(/환불 사유를 상세히/), { target: { value: REASON } }
);

const submitButton = () => screen.getByRole('button', { name: /회기 (특별 환불|환불 처리)/ });

const submit = () => fireEvent.submit(document.getElementById('partial-refund-form'));

describe('PartialRefundModal 월 정액', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockConfirm.mockResolvedValue(true);
    mockGet.mockResolvedValue({ refundSessions: 2, refundAmount: 220000, blockReason: null });
    apiPost.mockResolvedValue({ success: true });
  });

  test('서버 환불액을 보이고 회기 수 입력·15일 경고·추가 패키지 안내는 숨긴다', async() => {
    renderModal(buildMapping());

    expect(await screen.findByText('220,000원')).toBeInTheDocument();
    expect(mockGet).toHaveBeenCalledWith(PREVIEW_URL);
    expect(screen.queryByRole('spinbutton')).not.toBeInTheDocument();
    expect(screen.queryByText(/청약 철회/)).not.toBeInTheDocument();
    expect(screen.queryByText(/최근 추가 패키지/)).not.toBeInTheDocument();
    expect(submitButton()).toHaveTextContent('2회기 환불 처리');
  });

  test('확인하면 남은 회기 전체를 환불 요청한다', async() => {
    renderModal(buildMapping());
    await screen.findByText('220,000원');
    enterReason();
    submit();

    await waitFor(() => expect(apiPost).toHaveBeenCalledWith(
      '/api/v1/admin/mappings/77/partial-refund', { refundSessions: 2, reason: REASON }
    ));
    expect(mockConfirm.mock.calls[0][0].message).toMatch(/남은 2회 전체[\s\S]*220,000원/);
  });

  test('환불할 수 없으면 서버 사유를 보이고 요청하지 않는다', async() => {
    const reason = '이용 기간이 끝난 월 정액 패키지는 환불할 수 없습니다.';
    mockGet.mockResolvedValue({ refundSessions: 2, refundAmount: null, blockReason: reason });
    renderModal(buildMapping());

    expect(await screen.findByText(reason)).toBeInTheDocument();
    enterReason();
    expect(submitButton()).toBeDisabled();
    submit();
    expect(mockConfirm).not.toHaveBeenCalled();
    expect(apiPost).not.toHaveBeenCalled();
  });

  test('환불에 실패하면 서버 사유를 알린다', async() => {
    apiPost.mockRejectedValue(new Error('아직 끝나지 않은 예약이 1건 있습니다.'));
    renderModal(buildMapping());
    await screen.findByText('220,000원');
    enterReason();
    submit();

    await waitFor(() => expect(showNotification)
      .toHaveBeenCalledWith('아직 끝나지 않은 예약이 1건 있습니다.', 'error'));
  });

  test('이미 환불 완료 409 문구를 그대로 알린다', async() => {
    const alreadyRefunded = '이미 환불이 완료된 배정입니다.';
    const error = new Error(alreadyRefunded);
    error.status = 409;
    error.response = {
      status: 409,
      data: { success: false, code: 'MAPPING_ALREADY_PROCESSED', message: alreadyRefunded }
    };
    apiPost.mockRejectedValue(error);
    renderModal(buildMapping());
    await screen.findByText('220,000원');
    enterReason();
    submit();

    await waitFor(() => expect(showNotification).toHaveBeenCalledWith(alreadyRefunded, 'error'));
  });

  test.each([['SESSION_PASS'], [null]])('회기권(usageType=%s)은 서버 미리보기 금액을 쓰고 요청한다', async(usageType) => {
    mockGet.mockImplementation((url) => {
      if (url === SESSION_PASS_PREVIEW_URL(1)) {
        return Promise.resolve({ refundSessions: 1, refundAmount: 100000, perSessionPrice: 100000 });
      }
      if (url === SESSION_PASS_PREVIEW_URL(3)) {
        return Promise.resolve({ refundSessions: 3, refundAmount: 300000, perSessionPrice: 100000 });
      }
      return Promise.resolve({ refundSessions: 1, refundAmount: 0, perSessionPrice: 100000 });
    });
    renderModal(buildMapping({ usageType, packagePrice: 1000000, totalSessions: 10, remainingSessions: 7 }));

    expect(await screen.findByTestId('session-pass-refund-preview')).toBeInTheDocument();
    expect(mockGet).toHaveBeenCalledWith(SESSION_PASS_PREVIEW_URL(1));
    expect(screen.queryByTestId('monthly-refund-preview')).not.toBeInTheDocument();
    expect(screen.getByText(/15일 초과로 청약 철회 불가능/)).toBeInTheDocument();
    fireEvent.change(screen.getByRole('spinbutton'), { target: { value: '3' } });
    expect(await screen.findByText('300,000원')).toBeInTheDocument();
    expect(submitButton()).toHaveTextContent('3회기 특별 환불');
    enterReason();
    submit();

    await waitFor(() => expect(apiPost).toHaveBeenCalledWith(
      '/api/v1/admin/mappings/77/partial-refund', { refundSessions: 3, reason: REASON }
    ));
    expect(mockConfirm.mock.calls[0][0].message).toContain('300,000원 (회기당 100,000원)');
  });

  test('회기권 축소 후 서버 미리보기를 쓰고 로컬 packagePrice/회기 비례를 쓰지 않는다', async() => {
    mockGet.mockResolvedValue({ refundSessions: 1, refundAmount: 50000, perSessionPrice: 50000 });
    renderModal(buildMapping({
      usageType: 'SESSION_PASS',
      packagePrice: 100000,
      totalSessions: 1,
      usedSessions: 0,
      remainingSessions: 1
    }));

    const preview = await screen.findByTestId('session-pass-refund-preview');
    await waitFor(() => expect(preview).toHaveTextContent('50,000원'));
    expect(mockGet).toHaveBeenCalledWith(SESSION_PASS_PREVIEW_URL(1));
    expect(preview).not.toHaveTextContent('100,000원');
  });

  test('부분 환불 후 회기당 단가는 서버 perSessionPrice를 쓰고 로컬 비례(100,000)를 쓰지 않는다', async() => {
    mockGet.mockResolvedValue({ refundSessions: 1, refundAmount: 50000, perSessionPrice: 50000 });
    renderModal(buildMapping({
      usageType: 'SESSION_PASS',
      packagePrice: 100000,
      totalSessions: 1,
      usedSessions: 0,
      remainingSessions: 1
    }));

    const unitPrice = await screen.findByTestId('session-pass-per-session-price');
    await waitFor(() => expect(unitPrice).toHaveTextContent('50,000원'));
    expect(unitPrice).not.toHaveTextContent('100,000원');
    expect(mockGet).toHaveBeenCalledWith(SESSION_PASS_PREVIEW_URL(1));
  });
});
