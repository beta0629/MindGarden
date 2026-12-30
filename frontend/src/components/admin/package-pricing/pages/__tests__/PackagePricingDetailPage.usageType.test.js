/**
 * PackagePricingDetailPage — 이용 방식(회기권·월 정액) 선택·저장·보존.
 */

import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { LABELS } from '../../../../../constants/packagePricingConstants';
import { MONTHLY_SUBSCRIPTION_UI } from '../../../../../constants/monthlySubscription';
import { EXTRA_DATA_USAGE_TYPE, parseExtraData } from '../../../../../utils/packagePricing';

const mockNavigate = jest.fn();

jest.mock('../../../../../utils/standardizedApi', () => ({
  __esModule: true,
  default: { get: jest.fn(), put: jest.fn(), post: jest.fn(), patch: jest.fn(), delete: jest.fn() }
}));

jest.mock('../../../../../utils/notification', () => ({
  __esModule: true,
  default: { show: jest.fn(), success: jest.fn(), error: jest.fn(), info: jest.fn(), warn: jest.fn() }
}));

jest.mock('react-router-dom', () => ({
  __esModule: true,
  useNavigate: () => mockNavigate,
  useParams: () => ({ id: '7' })
}));

jest.mock('../../../../layout/AdminCommonLayout', () => ({
  __esModule: true,
  default: ({ children, loading }) => (
    <div data-testid="admin-common-layout">{loading ? <div data-testid="page-loading" /> : children}</div>
  )
}));

jest.mock('../../../../dashboard-v2/content/ContentArea', () => ({
  __esModule: true,
  default: ({ children }) => <div>{children}</div>
}));

jest.mock('../../../../dashboard-v2/content/ContentHeader', () => ({
  __esModule: true,
  default: ({ title }) => <header>{title ? <h1>{title}</h1> : null}</header>
}));

jest.mock('../../../../../../styles/unified-design-tokens.css', () => ({}), { virtual: true });
jest.mock('../../../AdminDashboard/AdminDashboardB0KlA.css', () => ({}), { virtual: true });
jest.mock('../../PackagePricingPage.css', () => ({}), { virtual: true });

import PackagePricingDetailPage from '../PackagePricingDetailPage';
import StandardizedApi from '../../../../../utils/standardizedApi';

const MONTHLY = EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION;
const PASS = EXTRA_DATA_USAGE_TYPE.SESSION_PASS;

const packageRow = (overrides = {}) => ({
  id: 7,
  codeValue: 'PACKAGE_007',
  codeLabel: '패키지',
  koreanName: '패키지',
  isActive: true,
  ...overrides
});

const usageTypeSelect = () => screen.findByLabelText(MONTHLY_SUBSCRIPTION_UI.USAGE_TYPE_LABEL);
const refundBasisSelect = () => screen.findByRole('combobox', { name: MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_LABEL });
const publicSwitch = () => screen.getByRole('switch', { name: LABELS.LABEL_PUBLIC_VISIBLE });

const singleSessionCandidate = {
  id: 99,
  codeValue: 'PACKAGE_SINGLE',
  codeLabel: '1회기',
  koreanName: '1회기',
  isActive: true,
  refundBasisCandidate: true,
  extraData: JSON.stringify({ sessions: 1, price: 90000 })
};
const savedExtraData = (method) => parseExtraData(StandardizedApi[method].mock.calls[0][1].extraData);

beforeEach(() => {
  jest.clearAllMocks();
  StandardizedApi.get.mockResolvedValue({ codes: [] });
  StandardizedApi.put.mockResolvedValue({});
  StandardizedApi.post.mockResolvedValue({});
});

describe('PackagePricingDetailPage 편집', () => {
  test('월 정액 패키지를 불러오고 저장해도 usageType 이 남는다', async() => {
    StandardizedApi.get.mockResolvedValue({
      codes: [
        singleSessionCandidate,
        packageRow({
          extraData: JSON.stringify({
            sessions: 4,
            price: 300000,
            usageType: MONTHLY,
            refundSingleSessionCode: 'PACKAGE_SINGLE'
          })
        })
      ]
    });

    render(<PackagePricingDetailPage />);
    expect(await usageTypeSelect()).toHaveValue(MONTHLY);
    fireEvent.click(screen.getByRole('button', { name: LABELS.SAVE }));

    await waitFor(() => expect(StandardizedApi.put).toHaveBeenCalled());
    expect(savedExtraData('put').usageType).toBe(MONTHLY);
  });

  test('이용 방식 값이 없으면 회기권이고 회기 수를 그대로 저장한다', async() => {
    StandardizedApi.get.mockResolvedValue({
      codes: [packageRow({ extraData: JSON.stringify({ sessions: 10, price: 700000 }) })]
    });

    render(<PackagePricingDetailPage />);
    expect(await usageTypeSelect()).toHaveValue(PASS);
    expect(screen.getByPlaceholderText('예: 20')).toHaveValue(10);
    fireEvent.click(screen.getByRole('button', { name: LABELS.SAVE }));

    await waitFor(() => expect(StandardizedApi.put).toHaveBeenCalled());
    expect(savedExtraData('put')).toMatchObject({ sessions: 10, price: 700000, publicVisible: true });
  });

  test('판매 중지 상품도 편집 대상으로 열리고, 구성 후보에는 판매 중인 상품만 나온다', async() => {
    StandardizedApi.get.mockResolvedValue({
      codes: [
        packageRow({ isActive: false, extraData: JSON.stringify({ sessions: 10, price: 700000 }) }),
        packageRow({ id: 88, codeValue: 'PACKAGE_088', koreanName: '중지상품', isActive: false }),
        packageRow({ id: 89, codeValue: 'PACKAGE_089', koreanName: '활성구성', isActive: true })
      ]
    });

    render(<PackagePricingDetailPage />);
    expect(await usageTypeSelect()).toHaveValue(PASS);
    expect(mockNavigate).not.toHaveBeenCalled();
    expect(screen.getByRole('switch', { name: LABELS.LABEL_ACTIVE })).not.toBeChecked();
    expect(screen.getByRole('option', { name: /활성구성/ })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: /중지상품/ })).not.toBeInTheDocument();
  });

  test('월 정액을 회기권으로 바꾸면 회기권을 명시해 저장한다(키를 빼면 서버가 월 정액을 되살린다)', async() => {
    StandardizedApi.get.mockResolvedValue({
      codes: [
        singleSessionCandidate,
        packageRow({
          extraData: JSON.stringify({
            sessions: 0,
            price: 300000,
            usageType: MONTHLY,
            refundSingleSessionCode: 'PACKAGE_SINGLE'
          })
        })
      ]
    });

    render(<PackagePricingDetailPage />);
    fireEvent.change(await usageTypeSelect(), { target: { value: PASS } });
    fireEvent.change(screen.getByPlaceholderText('예: 20'), { target: { value: '8' } });
    fireEvent.click(screen.getByRole('button', { name: LABELS.SAVE }));

    await waitFor(() => expect(StandardizedApi.put).toHaveBeenCalled());
    const [, payload] = StandardizedApi.put.mock.calls[0];
    expect(JSON.parse(payload.extraData)).toMatchObject({ usageType: PASS, sessions: 8 });
  });
});

describe('PackagePricingDetailPage 신규 월 정액', () => {
  test('환불 기준 후보는 서버 판정을 요청해 그대로 따른다', async() => {
    StandardizedApi.get.mockResolvedValue({
      codes: [
        singleSessionCandidate,
        { ...singleSessionCandidate, id: 98, codeValue: 'PACKAGE_098', refundBasisCandidate: false }
      ]
    });
    render(<PackagePricingDetailPage isNew />);
    fireEvent.change(await usageTypeSelect(), { target: { value: MONTHLY } });

    const select = await refundBasisSelect();
    expect(Array.from(select.options).map((o) => o.value)).toEqual(['', 'PACKAGE_SINGLE']);
    expect(StandardizedApi.get).toHaveBeenCalledWith(
      '/api/v1/common-codes/tenant',
      expect.objectContaining({ includeRefundBasis: true })
    );
  });

  test('회기 수 입력·구성 빌더를 숨기고 안내를 보이며 공개는 꺼진 채 저장한다', async() => {
    StandardizedApi.get.mockResolvedValue({ codes: [singleSessionCandidate] });
    render(<PackagePricingDetailPage isNew />);
    const select = await usageTypeSelect();
    expect(Array.from(select.options).map((o) => o.text)).toEqual(['회기권', '월 정액']);
    expect(publicSwitch()).toBeChecked();

    fireEvent.change(select, { target: { value: MONTHLY } });

    expect(screen.queryByPlaceholderText('예: 20')).not.toBeInTheDocument();
    expect(screen.queryByText('상품 구성 빌더')).not.toBeInTheDocument();
    expect(screen.getByText('주 1회, 이용 기간의 해당 요일 수만큼 서버가 계산합니다.')).toBeInTheDocument();
    expect(publicSwitch()).not.toBeChecked();

    fireEvent.change(screen.getByPlaceholderText('패키지 한글명'), { target: { value: '월 정액 주 1회' } });
    fireEvent.change(screen.getByPlaceholderText('예: 400000'), { target: { value: '320000' } });
    fireEvent.change(await refundBasisSelect(), { target: { value: 'PACKAGE_SINGLE' } });
    fireEvent.click(screen.getByRole('button', { name: LABELS.SAVE }));

    await waitFor(() => expect(StandardizedApi.post).toHaveBeenCalled());
    expect(savedExtraData('post')).toMatchObject({
      usageType: MONTHLY,
      sessions: 0,
      price: 320000,
      originalPrice: 320000,
      publicVisible: false,
      refundSingleSessionCode: 'PACKAGE_SINGLE'
    });
  });

  test('공개를 직접 켠 뒤에는 이용 방식을 바꿔도 그 선택을 지킨다', async() => {
    render(<PackagePricingDetailPage isNew />);
    const select = await usageTypeSelect();
    fireEvent.change(select, { target: { value: MONTHLY } });
    fireEvent.click(publicSwitch());
    expect(publicSwitch()).toBeChecked();

    fireEvent.change(select, { target: { value: PASS } });
    fireEvent.change(select, { target: { value: MONTHLY } });

    expect(publicSwitch()).toBeChecked();
  });
});
