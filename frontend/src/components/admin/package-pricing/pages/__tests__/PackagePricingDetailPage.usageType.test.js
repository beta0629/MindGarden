/**
 * PackagePricingDetailPage — 편집 저장 시 월 정액(usageType) 보존 회귀 가드.
 */

import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { LABELS } from '../../../../../constants/packagePricingConstants';
import { EXTRA_DATA_USAGE_TYPE, resolvePackageUsageType } from '../../../../../utils/packagePricing';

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

describe('PackagePricingDetailPage 편집 저장', () => {
  test('월 정액 패키지를 저장해도 usageType 이 남는다', async() => {
    StandardizedApi.get.mockResolvedValue({
      codes: [{
        id: 7,
        codeValue: 'PACKAGE_007',
        codeLabel: '월 정액',
        koreanName: '월 정액',
        isActive: true,
        extraData: JSON.stringify({
          sessions: 4,
          price: 300000,
          usageType: EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION
        })
      }]
    });
    StandardizedApi.put.mockResolvedValue({});

    render(<PackagePricingDetailPage />);
    fireEvent.click(await screen.findByRole('button', { name: LABELS.SAVE }));

    await waitFor(() => expect(StandardizedApi.put).toHaveBeenCalled());
    const [, payload] = StandardizedApi.put.mock.calls[0];
    expect(resolvePackageUsageType(payload.extraData)).toBe(EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION);
  });
});
