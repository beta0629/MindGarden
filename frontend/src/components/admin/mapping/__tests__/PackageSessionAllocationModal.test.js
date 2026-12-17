/**
 * 회기 배분 모달 — 프리필·추가 시 자동 재분배·드롭다운 범위·균등 분배 버튼 없음·저장 페이로드.
 */

import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import PackageSessionAllocationModal from '../PackageSessionAllocationModal';
import StandardizedApi from '../../../../utils/standardizedApi';
import { adminConsultantsWithStatsGet } from '../../../../api/adminListFetch';
import notificationManager from '../../../../utils/notification';

jest.mock('../../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: { get: jest.fn(), put: jest.fn() }
}));

jest.mock('../../../../api/adminListFetch', () => ({
  __esModule: true,
  adminConsultantsWithStatsGet: jest.fn()
}));

jest.mock('../../../../utils/notification', () => ({
  __esModule: true,
  default: { success: jest.fn(), error: jest.fn() }
}));

jest.mock('../../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children, actions }) => (isOpen ? <div>{children}<div>{actions}</div></div> : null)
}));

jest.mock('../../../common/CustomSelect', () => ({
  __esModule: true,
  default: ({ options, onChange }) => (
    <select data-testid="add-consultant" value="" onChange={(e) => onChange(e.target.value)}>
      <option value="">-</option>
      {options.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
    </select>
  )
}));

const allocationResponse = {
  mappingId: 100,
  clientName: '내담자',
  packageName: '30회 패키지',
  remainingSessions: 30,
  allocated: false,
  allocations: [{ consultantId: 7, consultantName: '김상담', originalConsultant: true, usedSessions: 0, remainingSessions: 30 }]
};

const renderModal = (props = {}) => render(
  <PackageSessionAllocationModal isOpen mapping={{ id: 100 }} onClose={jest.fn()} onSaved={jest.fn()} {...props} />
);

const optionValues = (testId) => Array.from(screen.getByTestId(testId).querySelectorAll('option')).map((o) => Number(o.value));

beforeEach(() => {
  StandardizedApi.get.mockReset();
  StandardizedApi.put.mockReset();
  StandardizedApi.get.mockImplementation(() => Promise.resolve({ data: allocationResponse }));
  adminConsultantsWithStatsGet.mockResolvedValue({ consultants: [{ id: 7, name: '김상담' }, { id: 8, name: '이상담' }, { id: 9, name: '박상담' }] });
});

describe('PackageSessionAllocationModal', () => {
  it('열면 현재 상담사에 남은 회기 30회가 채워지고 균등 분배 버튼이 없다', async() => {
    renderModal();
    await waitFor(() => expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('30'));
    expect(screen.getByTestId('session-allocation-remaining')).toHaveTextContent('30');
    expect(screen.queryByText(/균등 분배/)).toBeNull();
    expect(screen.queryByTestId('session-allocation-remove-7')).toBeNull();
    expect(screen.getByTestId('session-allocation-save')).not.toBeDisabled();
  });

  it('상담사를 추가하면 15/15 로 자동 재분배되고 드롭다운 상한이 다른 몫만큼 줄어든다', async() => {
    renderModal();
    await waitFor(() => expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('30'));
    fireEvent.change(screen.getByTestId('add-consultant'), { target: { value: '8' } });
    expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('15');
    expect(screen.getByTestId('session-allocation-count-8')).toHaveValue('15');
    expect(Math.max(...optionValues('session-allocation-count-8'))).toBe(15);

    fireEvent.change(screen.getByTestId('session-allocation-count-7'), { target: { value: '10' } });
    expect(screen.getByTestId('session-allocation-save')).toBeDisabled();
    expect(Math.max(...optionValues('session-allocation-count-8'))).toBe(20);
    fireEvent.change(screen.getByTestId('session-allocation-count-8'), { target: { value: '20' } });
    expect(screen.getByTestId('session-allocation-save')).not.toBeDisabled();
  });

  it('모든 행 드롭다운·빼기 버튼이 행 그리드 클래스(같은 폭)를 쓰고 MGButton 을 유지한다', async() => {
    renderModal();
    await waitFor(() => expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('30'));
    fireEvent.change(screen.getByTestId('add-consultant'), { target: { value: '8' } });
    ['7', '8'].forEach((id) => {
      expect(screen.getByTestId('session-allocation-count-' + id)).toHaveClass('session-allocation-modal__select');
    });
    const remove = screen.getByTestId('session-allocation-remove-8');
    expect(remove).toHaveClass('mg-button');
    expect(remove).toHaveClass('session-allocation-modal__remove');
  });

  it('15/10/5 불균등 배분을 저장 1번으로 PUT 한다', async() => {
    StandardizedApi.put.mockResolvedValue({ data: {} });
    const onSaved = jest.fn();
    const onClose = jest.fn();
    renderModal({ onSaved, onClose });
    await waitFor(() => expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('30'));
    fireEvent.change(screen.getByTestId('add-consultant'), { target: { value: '8' } });
    fireEvent.change(screen.getByTestId('add-consultant'), { target: { value: '9' } });
    expect(screen.getByTestId('session-allocation-count-9')).toHaveValue('10');
    fireEvent.change(screen.getByTestId('session-allocation-count-9'), { target: { value: '5' } });
    fireEvent.change(screen.getByTestId('session-allocation-count-7'), { target: { value: '15' } });
    fireEvent.click(screen.getByTestId('session-allocation-save'));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(StandardizedApi.put).toHaveBeenCalledWith(expect.stringContaining('/100/session-allocations'), {
      allocations: [
        { consultantId: 7, assignedSessions: 15 },
        { consultantId: 8, assignedSessions: 10 },
        { consultantId: 9, assignedSessions: 5 }
      ]
    });
    expect(onSaved).toHaveBeenCalled();
  });

  it('저장 400이면 모달을 닫지 않고 role=alert 문구와 토스트로 알린다', async() => {
    StandardizedApi.put.mockRejectedValue({ response: { status: 400, data: { message: '상담사 역할 사용자만 배분할 수 있습니다.' } }, message: '상담사 역할 사용자만 배분할 수 있습니다.' });
    const onClose = jest.fn();
    renderModal({ onClose });
    await waitFor(() => expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('30'));
    fireEvent.click(screen.getByTestId('session-allocation-save'));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveAttribute('data-testid', 'session-allocation-save-error');
    expect(alert.textContent).not.toBe('');
    expect(notificationManager.error).toHaveBeenCalled();
    expect(onClose).not.toHaveBeenCalled();
  });

  it('비활성 상담사는 추가 목록에 나오지 않는다', async() => {
    adminConsultantsWithStatsGet.mockResolvedValue({ consultants: [
      { id: 7, name: '김상담' }, { id: 8, name: '이상담', isActive: false }, { id: 9, name: '박상담' }
    ] });
    renderModal();
    await waitFor(() => expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('30'));
    const values = Array.from(screen.getByTestId('add-consultant').querySelectorAll('option')).map((o) => o.value);
    expect(values).toEqual(['', '9']);
  });

  it('저장된 배분 합계가 남은 회기와 다르면 저장값 그대로 두고 안내 문구를 보인다', async() => {
    StandardizedApi.get.mockImplementation(() => Promise.resolve({ data: {
      ...allocationResponse,
      remainingSessions: 29,
      allocated: true,
      allocations: [
        { consultantId: 7, consultantName: '김상담', originalConsultant: true, usedSessions: 0, remainingSessions: 0 },
        { consultantId: 8, consultantName: '이상담', originalConsultant: false, usedSessions: 0, remainingSessions: 30 }
      ]
    } }));
    renderModal();
    await waitFor(() => expect(screen.getByTestId('session-allocation-count-8')).toHaveValue('30'));
    expect(screen.getByTestId('session-allocation-count-7')).toHaveValue('0');
    expect(screen.getByTestId('session-allocation-saved-sum-notice')).toBeInTheDocument();
  });
});
