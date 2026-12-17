/**
 * 스케줄 생성 1단계 상담사 목록 — 표준 API 클라이언트(Authorization·X-Tenant-Id)로 조회한다.
 * 헤더 없는 raw fetch 경로를 쓰지 않는지 확인한다.
 */
import React from 'react';
import { render, screen, waitFor } from '@testing-library/react';
import ConsultantSelectionStep from '../ConsultantSelectionStep';
import StandardizedApi from '../../../../utils/standardizedApi';
import notificationManager from '../../../../utils/notification';

jest.mock('../../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: { get: jest.fn() }
}));

jest.mock('../../../../utils/notification', () => ({
  __esModule: true,
  default: { success: jest.fn(), error: jest.fn(), warning: jest.fn(), show: jest.fn() }
}));

jest.mock('../../../common/UnifiedLoading', () => ({
  __esModule: true,
  default: ({ text }) => <div data-testid="loading">{text}</div>
}));

jest.mock('../../../common/SafeText', () => ({
  __esModule: true,
  default: ({ children }) => <>{children}</>
}));

const ERROR_TOAST = '상담사 목록을 불러올 수 없습니다.';
const selectedDate = new Date(2026, 11, 17, 0, 0, 0);

describe('ConsultantSelectionStep — 상담사 목록 조회 경로', () => {
  let fetchSpy;
  beforeEach(() => {
    StandardizedApi.get.mockReset();
    notificationManager.error.mockReset();
    fetchSpy = jest.spyOn(global, 'fetch').mockResolvedValue({
      ok: false,
      status: 400,
      json: () => Promise.resolve({ success: false, errorCode: 'TENANT_ID_REQUIRED' })
    });
  });
  afterEach(() => {
    fetchSpy.mockRestore();
  });

  it('표준 API 클라이언트로 with-vacation 을 날짜와 함께 조회하고 활성 상담사를 보여 준다', async() => {
    StandardizedApi.get.mockResolvedValue({
      consultants: [
        { id: 3, name: '상담사삼', isActive: true },
        { id: 9, name: '비활성상담사', isActive: false }
      ],
      count: 2
    });

    render(
      <ConsultantSelectionStep
        onConsultantSelect={jest.fn()}
        selectedConsultant={null}
        selectedDate={selectedDate}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('상담사삼')).toBeInTheDocument();
    });
    expect(StandardizedApi.get).toHaveBeenCalledWith(
      '/api/v1/admin/consultants/with-vacation',
      { date: '2026-12-17' }
    );
    expect(screen.queryByText('비활성상담사')).not.toBeInTheDocument();
    expect(fetchSpy).not.toHaveBeenCalled();
    expect(notificationManager.error).not.toHaveBeenCalled();
  });

  it('배열 페이로드도 수용한다', async() => {
    StandardizedApi.get.mockResolvedValue([{ id: 5, name: '상담사오', isActive: true }]);
    render(
      <ConsultantSelectionStep
        onConsultantSelect={jest.fn()}
        selectedConsultant={null}
        selectedDate={selectedDate}
      />
    );
    await waitFor(() => {
      expect(screen.getByText('상담사오')).toBeInTheDocument();
    });
    expect(notificationManager.error).not.toHaveBeenCalled();
  });

  it('조회 실패(null)면 기존 오류 토스트를 유지한다', async() => {
    StandardizedApi.get.mockResolvedValue(null);
    render(
      <ConsultantSelectionStep
        onConsultantSelect={jest.fn()}
        selectedConsultant={null}
        selectedDate={selectedDate}
      />
    );
    await waitFor(() => {
      expect(notificationManager.error).toHaveBeenCalledWith(ERROR_TOAST);
    });
  });

  it('조회 예외면 오류 토스트를 띄운다', async() => {
    StandardizedApi.get.mockRejectedValue(new Error('boom'));
    render(
      <ConsultantSelectionStep
        onConsultantSelect={jest.fn()}
        selectedConsultant={null}
        selectedDate={selectedDate}
      />
    );
    await waitFor(() => {
      expect(notificationManager.error).toHaveBeenCalledWith('상담사 목록을 불러오는 중 오류가 발생했습니다.');
    });
  });
});
