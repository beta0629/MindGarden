/**
 * 판매 중지 상품도 편집터에서 열려 환불 기준을 지정할 수 있게
 * listAdminShopProductSources 가 includeInactive=true 로 공통코드를 읽는다.
 */
import StandardizedApi from '../../utils/standardizedApi';
import { listAdminShopProductSources } from '../adminShopProductService';
import { listAdminShopPackageFees } from '../adminShopCatalogService';

jest.mock('../../utils/standardizedApi', () => ({
  __esModule: true,
  default: { get: jest.fn() }
}));

jest.mock('../adminShopCatalogService', () => ({
  __esModule: true,
  listAdminShopPackageFees: jest.fn()
}));

describe('listAdminShopProductSources', () => {
  test('테넌트 공통코드 조회에 includeInactive=true 를 넣는다', async() => {
    StandardizedApi.get.mockResolvedValue({ codes: [] });
    listAdminShopPackageFees.mockResolvedValue({ packages: [], unlinkedSkus: [] });

    await listAdminShopProductSources();

    expect(StandardizedApi.get).toHaveBeenCalledWith(
      '/api/v1/common-codes/tenant',
      expect.objectContaining({
        codeGroup: 'CONSULTATION_PACKAGE',
        includeInactive: true,
        includeRefundBasis: true
      })
    );
  });
});
