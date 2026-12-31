/**
 * MappingCreationModal — 월 정액 패키지 배정.
 * 종료일·회기 수는 서버(미리보기·생성 응답) 값만 표시하고 요청으로 회기 수를 정하지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import React from 'react';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';

jest.mock('react-i18next', () => {
  const stableT = (key, fallback) => (typeof fallback === 'string' ? fallback : key);
  return {
    __esModule: true,
    useTranslation: () => ({ t: stableT }),
    initReactI18next: { type: '3rdParty', init: jest.fn() }
  };
});

jest.mock('react-router-dom', () => ({ __esModule: true, useNavigate: () => jest.fn() }));

jest.mock('../../../utils/ajax', () => ({ __esModule: true, apiGet: jest.fn(), apiPost: jest.fn() }));

jest.mock('../../../utils/standardizedApi', () => ({ __esModule: true, default: { post: jest.fn() } }));

jest.mock('../../../api/adminListFetch', () => ({
  __esModule: true,
  adminClientsWithMappingGetAll: jest.fn(),
  adminMappingsListGetAll: jest.fn()
}));

jest.mock('../../../utils/consultantHelper', () => ({
  __esModule: true,
  getAllConsultantsWithStats: jest.fn()
}));

jest.mock('../../../utils/notification', () => ({
  __esModule: true,
  default: { success: jest.fn(), error: jest.fn(), warning: jest.fn(), info: jest.fn() }
}));

jest.mock('../../../utils/commonCodeApi', () => ({ __esModule: true, getTenantCodes: jest.fn() }));

jest.mock('../../common/modals/UnifiedModal', () => ({
  __esModule: true,
  default: ({ isOpen, children, actions }) => (isOpen ? <div role="dialog">{children}{actions}</div> : null)
}));

jest.mock('../../common/Avatar', () => ({ __esModule: true, default: () => null }));

const mockConfirm = jest.fn();
jest.mock('../../../hooks/useConfirm', () => ({
  __esModule: true,
  useConfirm: () => [mockConfirm, () => null]
}));

import MappingCreationModal from '../MappingCreationModal';
import { adminClientsWithMappingGetAll, adminMappingsListGetAll } from '../../../api/adminListFetch';
import { API_ENDPOINTS } from '../../../constants/apiEndpoints';
import { MONTHLY_SUBSCRIPTION_UI } from '../../../constants/monthlySubscription';
import { apiPost } from '../../../utils/ajax';
import { getTenantCodes } from '../../../utils/commonCodeApi';
import { getAllConsultantsWithStats } from '../../../utils/consultantHelper';
import StandardizedApi from '../../../utils/standardizedApi';

const MONTHLY_OPTION = '주 1회 월 정액 (월 정액, 320,000원)';
const PASS_OPTION = '표준 패키지 (5회, 300,000원)';
const NEXT = 'common:action.next';
const CREATE = 'admin:mappingCreation.createMapping';

/** 서버 산식과 일부러 다른 값. 화면이 직접 계산하면 이 값이 나올 수 없다. */
const SERVER_PLAN = {
  usagePeriodStart: '2027-03-01',
  usagePeriodEnd: '2027-04-17',
  consultationWeekday: 1,
  totalSessions: 9
};

const flush = () => act(async() => {});

const openPackageStep = async(props = {}) => {
  render(<MappingCreationModal isOpen onClose={jest.fn()} onMappingCreated={jest.fn()} {...props} />);
  fireEvent.click(await screen.findByText('상담사A'));
  fireEvent.click(screen.getByText(NEXT));
  fireEvent.click(await screen.findByText('내담자A'));
  fireEvent.click(screen.getByText(NEXT));
  await screen.findByRole('checkbox', { name: MONTHLY_OPTION });
  await flush();
};

const option = (name) => screen.getByRole('checkbox', { name });
const startInput = () => screen.getByLabelText(MONTHLY_SUBSCRIPTION_UI.PERIOD_START_LABEL);
const weekdaySelect = () => screen.getByLabelText(MONTHLY_SUBSCRIPTION_UI.WEEKDAY_LABEL);
const nextButton = () => screen.getByText(NEXT).closest('button');
const createButton = () => screen.getByText(CREATE).closest('button');

describe('MappingCreationModal 월 정액', () => {
  beforeEach(() => {
    jest.clearAllMocks();
    getAllConsultantsWithStats.mockResolvedValue([
      { consultant: { id: 11, name: '상담사A', email: 'a@example.com', role: 'CONSULTANT' } }
    ]);
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: [{ id: 22, name: '내담자A', email: 'c@example.com' }] });
    adminMappingsListGetAll.mockResolvedValue({ mappings: [] });
    getTenantCodes.mockImplementation((group) => Promise.resolve(group === 'CONSULTATION_PACKAGE' ? [
      { codeValue: 'PACKAGE_001', koreanName: '표준 패키지', extraData: JSON.stringify({ price: 300000, sessions: 5 }) },
      {
        codeValue: 'PACKAGE_010',
        koreanName: '주 1회 월 정액',
        extraData: JSON.stringify({ price: 320000, sessions: 4, usageType: 'MONTHLY_SUBSCRIPTION' })
      }
    ] : []));
    StandardizedApi.post.mockResolvedValue(SERVER_PLAN);
    apiPost.mockResolvedValue({ id: 9001, ...SERVER_PLAN });
  });

  test('시작일이 있어야 다음으로 가고, 요일은 서버가 정한 요일이 기본이며 바꿀 수 있다', async() => {
    await openPackageStep();
    expect(screen.queryByTestId('mapping-creation-monthly-fields')).not.toBeInTheDocument();

    fireEvent.click(option(MONTHLY_OPTION));
    expect(nextButton()).toBeDisabled();
    expect(StandardizedApi.post).not.toHaveBeenCalled();

    StandardizedApi.post.mockResolvedValue({ ...SERVER_PLAN, consultationWeekday: 5 });
    fireEvent.change(startInput(), { target: { value: '2027-03-03' } });
    await waitFor(() => expect(weekdaySelect()).toHaveValue('5'));
    expect(StandardizedApi.post).toHaveBeenLastCalledWith(
      API_ENDPOINTS.ADMIN.MAPPINGS.MONTHLY_SUBSCRIPTION_PREVIEW,
      { packageCode: 'PACKAGE_010', usagePeriodStart: '2027-03-03', consultantId: 11, clientId: 22 }
    );
    expect(Array.from(weekdaySelect().options).map((o) => o.text)).toEqual(['월', '화', '수', '목', '금', '토', '일']);

    fireEvent.change(weekdaySelect(), { target: { value: '4' } });
    fireEvent.change(startInput(), { target: { value: '2027-03-02' } });
    expect(weekdaySelect()).toHaveValue('4');
    expect(nextButton()).toBeEnabled();
    await waitFor(() => expect(StandardizedApi.post).toHaveBeenLastCalledWith(
      API_ENDPOINTS.ADMIN.MAPPINGS.MONTHLY_SUBSCRIPTION_PREVIEW,
      {
        packageCode: 'PACKAGE_010',
        usagePeriodStart: '2027-03-02',
        consultationWeekday: 4,
        consultantId: 11,
        clientId: 22
      }
    ));
    await flush();
  });

  test('직접 고른 요일만 등록 요청에 보낸다', async() => {
    await openPackageStep();
    fireEvent.click(option(MONTHLY_OPTION));
    fireEvent.change(startInput(), { target: { value: '2027-03-01' } });
    fireEvent.change(weekdaySelect(), { target: { value: '4' } });
    await flush();
    fireEvent.click(nextButton());
    fireEvent.click(createButton());

    await screen.findByTestId('mapping-creation-completion-period');
    expect(apiPost.mock.calls[0][1]).toMatchObject({ usagePeriodStart: '2027-03-01', consultationWeekday: 4 });
  });

  test('종료일·회기 수는 서버 값만 보이고, 요청에는 회기 수 0 과 패키지 코드·시작일을 보낸다', async() => {
    const onMappingCreated = jest.fn();
    await openPackageStep({ onMappingCreated });
    fireEvent.click(option(MONTHLY_OPTION));
    fireEvent.change(startInput(), { target: { value: '2027-03-01' } });

    const preview = screen.getByTestId('mapping-creation-monthly-preview');
    await waitFor(() => expect(preview).toHaveTextContent('2027-03-01 ~ 2027-04-17'));
    expect(preview).toHaveTextContent('9회');

    fireEvent.click(nextButton());
    expect(screen.getByTestId('mapping-creation-monthly-summary')).toHaveTextContent('2027-03-01 ~ 2027-04-17');
    fireEvent.click(createButton());

    const period = await screen.findByTestId('mapping-creation-completion-period');
    expect(period).toHaveTextContent('2027-03-01 ~ 2027-04-17');
    expect(apiPost).toHaveBeenCalledTimes(1);
    expect(apiPost.mock.calls[0][1]).toMatchObject({
      packageCode: 'PACKAGE_010',
      packageName: '주 1회 월 정액',
      packagePrice: 320000,
      totalSessions: 0,
      remainingSessions: 0,
      usagePeriodStart: '2027-03-01'
    });
    expect(apiPost.mock.calls[0][1]).not.toHaveProperty('consultationWeekday');
    expect(screen.getByRole('dialog')).not.toHaveTextContent(/MONTHLY_SUBSCRIPTION|SESSION_PASS/);

    fireEvent.click(screen.getByText('admin:actions.done'));
    expect(onMappingCreated).toHaveBeenCalledWith(expect.objectContaining({
      mappingId: 9001,
      totalSessions: 9,
      usagePeriodEnd: '2027-04-17'
    }));
  });

  test('미리보기에 실패하면 사유를 보이고 회기 수를 추측하지 않는다', async() => {
    StandardizedApi.post.mockRejectedValue(new Error('패키지를 다시 선택해 주세요.'));
    await openPackageStep();
    fireEvent.click(option(MONTHLY_OPTION));
    fireEvent.change(startInput(), { target: { value: '2027-03-01' } });

    const preview = screen.getByTestId('mapping-creation-monthly-preview');
    await waitFor(() => expect(preview).toHaveTextContent('패키지를 다시 선택해 주세요.'));
    expect(preview).not.toHaveTextContent(/\d+회/);
  });

  test('월 정액과 회기권은 함께 고를 수 없고 마지막에 고른 쪽만 남는다', async() => {
    await openPackageStep();
    fireEvent.click(option(PASS_OPTION));
    fireEvent.click(option(MONTHLY_OPTION));
    expect(option(MONTHLY_OPTION)).toHaveAttribute('aria-checked', 'true');
    expect(option(PASS_OPTION)).toHaveAttribute('aria-checked', 'false');

    fireEvent.click(option(PASS_OPTION));
    expect(option(MONTHLY_OPTION)).toHaveAttribute('aria-checked', 'false');
    expect(option(PASS_OPTION)).toHaveAttribute('aria-checked', 'true');
    expect(screen.queryByTestId('mapping-creation-monthly-fields')).not.toBeInTheDocument();
  });

  test('회기권은 기존 회기 수를 보내고 월 정액 필드는 보내지 않는다', async() => {
    await openPackageStep();
    fireEvent.click(option(PASS_OPTION));
    fireEvent.click(nextButton());
    fireEvent.click(createButton());

    await waitFor(() => expect(apiPost).toHaveBeenCalled());
    const [, body] = apiPost.mock.calls[0];
    expect(body).toMatchObject({ packageCode: 'PACKAGE_001', totalSessions: 5, remainingSessions: 5 });
    expect(body).not.toHaveProperty('usagePeriodStart');
    expect(body).not.toHaveProperty('consultationWeekday');
    expect(StandardizedApi.post).not.toHaveBeenCalled();
    await screen.findByText('admin:mappingCreation.completionTitle');
  });

  test('회기권 배정이 진행 중이어도 월 정액을 고르면 합산 안내를 보이지 않는다', async() => {
    adminMappingsListGetAll.mockResolvedValue({
      mappings: [{ id: 1, consultantId: 11, clientId: 22, status: 'ACTIVE', packageName: '예전 패키지', remainingSessions: 3 }]
    });
    await openPackageStep();
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByTestId('active-mapping-merge-hint')).toBeInTheDocument();

    fireEvent.click(option(MONTHLY_OPTION));
    expect(dialog.queryByTestId('active-mapping-merge-hint')).not.toBeInTheDocument();
  });
});

describe('MappingCreationModal 월 정액 — 회기권 소진 후 시작', () => {
  const DEFERRED_PLAN = {
    usagePeriodStart: null,
    usagePeriodEnd: null,
    consultationWeekday: 0,
    totalSessions: 0,
    deferredStart: true,
    remainingSessionPassSessions: 2
  };

  beforeEach(() => {
    jest.clearAllMocks();
    getAllConsultantsWithStats.mockResolvedValue([
      { consultant: { id: 11, name: '상담사A', email: 'a@example.com', role: 'CONSULTANT' } }
    ]);
    adminClientsWithMappingGetAll.mockResolvedValue({ clients: [{ id: 22, name: '내담자A', email: 'c@example.com' }] });
    adminMappingsListGetAll.mockResolvedValue({
      mappings: [{ id: 1, consultantId: 99, clientId: 22, status: 'ACTIVE', packageName: '회기권', remainingSessions: 5 }]
    });
    getTenantCodes.mockImplementation((group) => Promise.resolve(group === 'CONSULTATION_PACKAGE' ? [
      {
        codeValue: 'PACKAGE_010',
        koreanName: '주 1회 월 정액',
        extraData: JSON.stringify({ price: 320000, sessions: 4, usageType: 'MONTHLY_SUBSCRIPTION' })
      }
    ] : []));
    StandardizedApi.post.mockResolvedValue(DEFERRED_PLAN);
    apiPost.mockResolvedValue({
      id: 9002, totalSessions: 4, usageType: 'MONTHLY_SUBSCRIPTION', consultationWeekday: 3
    });
  });

  test('서버가 센 남은 회기를 보여 주고, 시작일 없이 요일만 보내 등록한다', async() => {
    await openPackageStep();
    fireEvent.click(option(MONTHLY_OPTION));

    const preview = screen.getByTestId('mapping-creation-monthly-preview');
    await waitFor(() => expect(preview).toHaveTextContent('남은 회기 2회 사용 후 시작'));
    expect(StandardizedApi.post).toHaveBeenCalledWith(
      API_ENDPOINTS.ADMIN.MAPPINGS.MONTHLY_SUBSCRIPTION_PREVIEW,
      { packageCode: 'PACKAGE_010', consultantId: 11, clientId: 22 }
    );
    expect(screen.queryByLabelText(MONTHLY_SUBSCRIPTION_UI.PERIOD_START_LABEL)).not.toBeInTheDocument();
    expect(nextButton()).toBeDisabled();

    fireEvent.change(weekdaySelect(), { target: { value: '3' } });
    await flush();
    expect(StandardizedApi.post).toHaveBeenCalledTimes(1);
    fireEvent.click(nextButton());
    expect(screen.getByTestId('mapping-creation-monthly-summary')).toHaveTextContent('남은 회기 2회 사용 후 시작');
    fireEvent.click(createButton());

    const period = await screen.findByTestId('mapping-creation-completion-period');
    expect(period).toHaveTextContent(MONTHLY_SUBSCRIPTION_UI.DEFERRED_PERIOD_LABEL);
    expect(apiPost.mock.calls[0][1]).toMatchObject({ consultationWeekday: 3, totalSessions: 0 });
    expect(apiPost.mock.calls[0][1]).not.toHaveProperty('usagePeriodStart');
  });

  test('서버가 대기가 아니라고 하면 평소처럼 시작일을 받는다', async() => {
    StandardizedApi.post.mockImplementation((url, body) => (body.usagePeriodStart
      ? Promise.resolve(SERVER_PLAN)
      : Promise.reject(new Error('이용 시작일을 입력해 주세요.'))));
    await openPackageStep();
    fireEvent.click(option(MONTHLY_OPTION));
    await flush();

    const preview = screen.getByTestId('mapping-creation-monthly-preview');
    expect(preview).toHaveTextContent(MONTHLY_SUBSCRIPTION_UI.PREVIEW_GUIDE);
    fireEvent.change(startInput(), { target: { value: '2027-03-01' } });
    await waitFor(() => expect(preview).toHaveTextContent('2027-03-01 ~ 2027-04-17'));
  });
});
