/**
 * AdminShopProductEditorPage — 이용 방식(회기권·월 정액) 선택·저장, 월 정액 회기 수 잠금.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import '../../../i18n';
import AdminShopProductEditorPage from '../AdminShopProductEditorPage';
import {
  ADMIN_SHOP_PRODUCT_EDITOR_COPY as COPY,
  ADMIN_SHOP_SUITE_TEST_IDS as IDS
} from '../../../constants/adminShopSuite';
import { MONTHLY_SUBSCRIPTION_UI } from '../../../constants/monthlySubscription';
import { EXTRA_DATA_USAGE_TYPE } from '../../../utils/packagePricing';
import editorKo from '../../../locales/ko/adminShopProductEditor.json';
import {
  createAdminShopProductCode,
  listAdminShopProductSources,
  setAdminShopProductMallVisible,
  updateAdminShopProductCode
} from '../../../services/adminShopProductService';
import {
  listAdminShopCatalogSkuEventPrices,
  updateAdminShopPackageFeeContent
} from '../../../services/adminShopCatalogService';
import {
  getPackageComposition,
  listCompositionCandidates,
  savePackageComposition
} from '../../../services/adminShopCompositionService';
import { getTenantCodes } from '../../../utils/commonCodeApi';
import { getAllConsultantsWithStats } from '../../../utils/consultantHelper';

const mockNavigate = jest.fn();
const mockUser = { id: 1, role: 'ADMIN' };

jest.mock('react-router-dom', () => ({
  __esModule: true,
  useNavigate: () => mockNavigate,
  useParams: () => ({ id: 'PKG_TEST' })
}));

jest.mock('../../../contexts/SessionContext', () => ({
  ...jest.requireActual('../../../contexts/SessionContext'),
  useSession: () => ({ user: mockUser, isLoggedIn: true, isLoading: false })
}));

jest.mock('../../../utils/notification', () => ({
  __esModule: true,
  default: { show: jest.fn(), success: jest.fn(), error: jest.fn(), info: jest.fn(), warn: jest.fn() }
}));

jest.mock('../../../services/adminShopProductService', () => ({
  ...jest.requireActual('../../../services/adminShopProductService'),
  createAdminShopProductCode: jest.fn(),
  listAdminShopProductSources: jest.fn(),
  setAdminShopProductMallVisible: jest.fn(),
  updateAdminShopProductCode: jest.fn()
}));

jest.mock('../../../services/adminShopCatalogService', () => ({
  ...jest.requireActual('../../../services/adminShopCatalogService'),
  listAdminShopCatalogSkuEventPrices: jest.fn(),
  updateAdminShopPackageFeeContent: jest.fn()
}));

jest.mock('../../../services/adminShopCompositionService', () => ({
  __esModule: true,
  getPackageComposition: jest.fn(),
  listCompositionCandidates: jest.fn(),
  savePackageComposition: jest.fn()
}));

jest.mock('../../../utils/commonCodeApi', () => ({
  ...jest.requireActual('../../../utils/commonCodeApi'),
  getTenantCodes: jest.fn()
}));

jest.mock('../../../utils/consultantHelper', () => ({
  ...jest.requireActual('../../../utils/consultantHelper'),
  getAllConsultantsWithStats: jest.fn()
}));

jest.mock('../../layout/AdminCommonLayout', () => ({
  __esModule: true,
  default: ({ children, loading }) => (loading ? null : <div>{children}</div>)
}));

const MONTHLY = EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION;
const PASS = EXTRA_DATA_USAGE_TYPE.SESSION_PASS;

const COMPOSITION_ITEM = {
  skuId: 1, title: '구성 상품', quantity: 2, unitPriceSnapshot: 100000, sessionCountSnapshot: 3,
  discountRate: 0, currentUnitPrice: 100000, priceChanged: false, available: true
};

const singleSessionCandidate = {
  id: 99,
  codeValue: 'PACKAGE_SINGLE',
  codeLabel: '1회기',
  koreanName: '1회기',
  isActive: true,
  refundBasisCandidate: true,
  extraData: JSON.stringify({ sessions: 1, price: 90000 })
};

const mockProduct = (extra, fee = {}) => listAdminShopProductSources.mockResolvedValue({
  codes: [
    singleSessionCandidate,
    {
      id: 7, codeValue: 'PKG_TEST', codeLabel: '상품', koreanName: '상품', isActive: true,
      extraData: JSON.stringify(extra)
    }
  ],
  packages: [{
    packageCode: 'PKG_TEST', skuId: 70, catalogCategory: 'CONSULTATION', fieldCode: 'FIELD_A',
    consultantId: 5, catalogVisible: false, ...fee
  }],
  legacySkus: []
});

const usageSelect = () => screen.findByRole('combobox', { name: MONTHLY_SUBSCRIPTION_UI.USAGE_TYPE_LABEL });
const refundBasisSelect = () => screen.findByLabelText(
  new RegExp(`^${MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_LABEL}`)
);
const homeSwitch = () => screen.getByRole('switch', { name: COPY.TOGGLE_HOME });
const mallSwitch = () => screen.getByRole('switch', { name: COPY.TOGGLE_MALL });
const priceInput = () => screen.getByRole('textbox', { name: new RegExp(`^${COPY.PRICE}`) });
const save = () => fireEvent.click(screen.getByTestId(IDS.PRODUCT_EDITOR_SAVE));
const selectRefundBasis = async() => {
  fireEvent.change(await refundBasisSelect(), { target: { value: 'PACKAGE_SINGLE' } });
};
const updatedExtra = async() => {
  await waitFor(() => expect(updateAdminShopPackageFeeContent).toHaveBeenCalled());
  return JSON.parse(updateAdminShopProductCode.mock.calls[0][1].extraData);
};

beforeEach(() => {
  jest.clearAllMocks();
  listAdminShopProductSources.mockResolvedValue({
    codes: [singleSessionCandidate],
    packages: [],
    legacySkus: []
  });
  createAdminShopProductCode.mockResolvedValue({ codeValue: 'PKG_NEW' });
  updateAdminShopProductCode.mockResolvedValue({});
  updateAdminShopPackageFeeContent.mockResolvedValue({ skuId: 70 });
  getPackageComposition.mockResolvedValue({ items: [] });
  listAdminShopCatalogSkuEventPrices.mockResolvedValue([]);
  listCompositionCandidates.mockResolvedValue({ items: [], totalActive: 0 });
  getTenantCodes.mockResolvedValue([{ codeValue: 'FIELD_A', koreanName: '분야' }]);
  getAllConsultantsWithStats.mockResolvedValue([
    { consultant: { id: 5, name: '상담사', role: 'CONSULTANT' } }
  ]);
});

describe('상품 편집 — 이용 방식', () => {
  test('환불 기준 후보는 서버 판정을 그대로 따른다', async() => {
    listAdminShopProductSources.mockResolvedValue({
      codes: [
        singleSessionCandidate,
        {
          ...singleSessionCandidate,
          id: 98,
          codeValue: 'PACKAGE_098',
          refundBasisCandidate: false,
          extraData: JSON.stringify({ sessions: 1, price: 90000, category: 'CONSULTATION' })
        }
      ],
      packages: [{ packageCode: 'PACKAGE_098', skuId: 98, catalogCategory: 'ASSESSMENT' }],
      legacySkus: []
    });
    render(<AdminShopProductEditorPage isNew />);
    fireEvent.change(await usageSelect(), { target: { value: MONTHLY } });

    const select = await refundBasisSelect();
    expect(Array.from(select.options).map((o) => o.value)).toEqual(['', 'PACKAGE_SINGLE']);
  });

  test('값이 없으면 회기권이고 회기 수를 그대로 저장한다', async() => {
    mockProduct({ sessions: 10, price: 700000 });
    render(<AdminShopProductEditorPage />);

    const select = await usageSelect();
    expect(select).toHaveValue(PASS);
    expect(Array.from(select.options).map((o) => o.text)).toEqual(['회기권', '월 정액']);
    expect(screen.getByTestId(IDS.PRODUCT_EDITOR_SESSIONS)).toHaveValue('10');
    save();

    expect(await updatedExtra()).toMatchObject({
      usageType: PASS, sessions: 10, price: 700000, publicVisible: true
    });
  });

  test('월 정액으로 바꾸면 회기 입력·구성을 숨기고 안내를 보이며 월 정액으로 저장한다', async() => {
    mockProduct({ sessions: 10, price: 700000, originalPrice: 800000, discountRate: 10 });
    render(<AdminShopProductEditorPage />);
    fireEvent.change(await usageSelect(), { target: { value: MONTHLY } });

    expect(screen.queryByTestId(IDS.PRODUCT_EDITOR_SESSIONS)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: COPY.SESSIONS_INC })).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: '상품 구성' })).not.toBeInTheDocument();
    expect(screen.getByTestId(IDS.PRODUCT_EDITOR_SESSIONS_HINT))
      .toHaveTextContent(MONTHLY_SUBSCRIPTION_UI.PRODUCT_HINT);
    expect(homeSwitch()).toBeChecked();
    await selectRefundBasis();
    save();

    expect(await updatedExtra()).toMatchObject({
      usageType: MONTHLY,
      sessions: 0,
      price: 700000,
      originalPrice: 700000,
      discountRate: 0,
      refundSingleSessionCode: 'PACKAGE_SINGLE'
    });
  });

  test('저장된 월 정액은 회기 0 이어도 다시 저장되고 이용 방식이 남는다', async() => {
    mockProduct({
      sessions: 0,
      price: 300000,
      publicVisible: false,
      usageType: MONTHLY,
      refundSingleSessionCode: 'PACKAGE_SINGLE'
    });
    render(<AdminShopProductEditorPage />);

    expect(await usageSelect()).toHaveValue(MONTHLY);
    save();

    expect(await updatedExtra()).toMatchObject({
      usageType: MONTHLY,
      sessions: 0,
      publicVisible: false,
      refundSingleSessionCode: 'PACKAGE_SINGLE'
    });
  });

  test('월 정액을 회기권으로 바꾸면 회기 수를 넣어야 저장되고 회기권을 명시한다', async() => {
    mockProduct({
      sessions: 0,
      price: 300000,
      usageType: MONTHLY,
      refundSingleSessionCode: 'PACKAGE_SINGLE'
    });
    render(<AdminShopProductEditorPage />);
    fireEvent.change(await usageSelect(), { target: { value: PASS } });

    expect(screen.getByTestId(IDS.PRODUCT_EDITOR_SAVE)).toBeDisabled();
    fireEvent.change(screen.getByTestId(IDS.PRODUCT_EDITOR_SESSIONS), { target: { value: '8' } });
    save();

    expect(await updatedExtra()).toMatchObject({ usageType: PASS, sessions: 8 });
  });

  test('몰 노출 중인 상품을 월 정액으로 바꾸면 몰 노출을 끄고 잠근다', async() => {
    mockProduct(
      { sessions: 10, price: 700000 },
      { catalogVisible: true, thumbnailUrl: '/files/product.png' }
    );
    render(<AdminShopProductEditorPage />);
    const select = await usageSelect();
    expect(mallSwitch()).toBeChecked();
    fireEvent.change(select, { target: { value: MONTHLY } });

    expect(mallSwitch()).not.toBeChecked();
    expect(mallSwitch()).toBeDisabled();
    expect(screen.getByText(editorKo.monthlyMallHint)).toBeInTheDocument();
    await selectRefundBasis();
    save();

    await updatedExtra();
    expect(updateAdminShopPackageFeeContent.mock.calls[0][1].catalogVisible).toBe(false);
    expect(setAdminShopProductMallVisible).not.toHaveBeenCalled();
  });

  test('구성이 있던 상품은 월 정액에서 가격을 직접 고치고, 회기권으로 돌아오면 구성 합계로 되돌린다', async() => {
    mockProduct({ sessions: 6, price: 200000 });
    getPackageComposition.mockResolvedValue({ items: [COMPOSITION_ITEM] });
    render(<AdminShopProductEditorPage />);
    const select = await usageSelect();
    expect(priceInput()).toHaveAttribute('readonly');

    fireEvent.change(select, { target: { value: MONTHLY } });
    expect(priceInput()).not.toHaveAttribute('readonly');
    fireEvent.change(priceInput(), { target: { value: '320000' } });

    fireEvent.change(select, { target: { value: PASS } });
    expect(priceInput()).toHaveValue('200000');
    expect(screen.getByTestId(IDS.PRODUCT_EDITOR_SESSIONS)).toHaveValue('6');

    fireEvent.change(select, { target: { value: MONTHLY } });
    fireEvent.change(priceInput(), { target: { value: '320000' } });
    await selectRefundBasis();
    save();

    expect(await updatedExtra()).toMatchObject({
      usageType: MONTHLY,
      sessions: 0,
      price: 320000,
      refundSingleSessionCode: 'PACKAGE_SINGLE'
    });
    expect(savePackageComposition).not.toHaveBeenCalled();
  });
});

describe('상품 등록 — 월 정액', () => {
  test('홈 공개·몰 노출이 꺼진 채 월 정액으로 만든다', async() => {
    render(<AdminShopProductEditorPage isNew />);
    const select = await usageSelect();
    expect(homeSwitch()).toBeChecked();
    fireEvent.change(select, { target: { value: MONTHLY } });
    expect(homeSwitch()).not.toBeChecked();
    expect(mallSwitch()).not.toBeChecked();

    fireEvent.change(screen.getByLabelText(new RegExp(`^${COPY.NAME}`)), { target: { value: '월 정액 주 1회' } });
    fireEvent.change(priceInput(), { target: { value: '320000' } });
    fireEvent.click(await screen.findByRole('button', { name: '분야' }));
    await screen.findByRole('option', { name: '상담사' });
    fireEvent.change(screen.getByLabelText(COPY.CONSULTANT), { target: { value: '5' } });
    await selectRefundBasis();
    save();

    await waitFor(() => expect(updateAdminShopPackageFeeContent).toHaveBeenCalled());
    expect(JSON.parse(createAdminShopProductCode.mock.calls[0][0].extraData)).toMatchObject({
      usageType: MONTHLY,
      sessions: 0,
      price: 320000,
      originalPrice: 320000,
      publicVisible: false,
      refundSingleSessionCode: 'PACKAGE_SINGLE'
    });
    expect(updateAdminShopPackageFeeContent.mock.calls[0][1].catalogVisible).toBe(false);
  });

  test('홈 공개를 직접 켠 뒤에는 이용 방식을 바꿔도 그 선택을 지킨다', async() => {
    render(<AdminShopProductEditorPage isNew />);
    const select = await usageSelect();
    fireEvent.change(select, { target: { value: MONTHLY } });
    fireEvent.click(homeSwitch());
    fireEvent.change(select, { target: { value: PASS } });
    fireEvent.change(select, { target: { value: MONTHLY } });

    expect(homeSwitch()).toBeChecked();
  });
});
