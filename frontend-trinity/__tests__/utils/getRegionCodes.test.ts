/**
 * getRegionCodes — 실패 응답은 throw, 정상 codes는 반환
 */

import { getRegionCodes } from '../../utils/commonCodeUtils';
import { apiGet } from '../../utils/api';

jest.mock('../../utils/api', () => ({
  apiGet: jest.fn(),
}));

const mockedApiGet = apiGet as jest.MockedFunction<typeof apiGet>;

describe('getRegionCodes', () => {
  beforeEach(() => {
    mockedApiGet.mockReset();
  });

  it('returns codes from list response', async () => {
    mockedApiGet.mockResolvedValue({
      codes: [{ codeGroup: 'REGION', codeValue: 'SEOUL', codeLabel: '서울', koreanName: '서울' }],
      totalCount: 1,
    });

    await expect(getRegionCodes()).resolves.toEqual([
      { codeGroup: 'REGION', codeValue: 'SEOUL', codeLabel: '서울', koreanName: '서울' },
    ]);
  });

  it('throws when api returns auth failure envelope', async () => {
    mockedApiGet.mockResolvedValue({ success: false });

    await expect(getRegionCodes()).rejects.toThrow('REGION_CODES_UNAVAILABLE');
  });
});
