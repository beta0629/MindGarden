import {
  EXTRA_DATA_KEYS,
  EXTRA_DATA_CATEGORY,
  EXTRA_DATA_USAGE_TYPE,
  parseExtraData,
  buildExtraDataString,
  isPublicVisible,
  withPublicVisible,
  resolvePackageUsageType,
  toPackageOption,
  parseCombinedPackageName,
  buildCombinedPackageName,
  renderCompactPackageName,
  resolveMappingPackageDisplayName,
  pickSchedulePackageFields,
  listRefundBasisPackageOptions
} from '../packagePricing';
import { render } from '@testing-library/react';

const EMPTY_EXTRA = {
  sessions: null,
  price: null,
  remark: '',
  items: [],
  discountRate: 0,
  originalPrice: null,
  publicVisible: null,
  category: null,
  usageType: null,
  refundSingleSessionCode: null
};

describe('packagePricing', () => {
  describe('parseExtraData', () => {
    it('빈 값(null/undefined/빈 문자열)은 기본 객체를 돌려준다', () => {
      expect(parseExtraData(null)).toEqual(EMPTY_EXTRA);
      expect(parseExtraData(undefined)).toEqual(EMPTY_EXTRA);
      expect(parseExtraData('')).toEqual(EMPTY_EXTRA);
    });

    it('JSON 문자열을 파싱해 sessions/price 는 Number, remark 는 String 으로 정규화한다', () => {
      const json = JSON.stringify({ sessions: '20', price: '200000', remark: '기본 패키지' });
      expect(parseExtraData(json)).toEqual({
        sessions: 20,
        price: 200000,
        remark: '기본 패키지',
        items: [],
        discountRate: 0,
        originalPrice: null,
        publicVisible: null,
        category: null,
        usageType: null,
        refundSingleSessionCode: null
      });
    });

    it('이미 객체 형태인 경우에도 동일하게 동작한다', () => {
      const obj = {
        sessions: 10,
        price: 100000,
        remark: '단회',
        items: [],
        discountRate: 0,
        originalPrice: null,
        publicVisible: null,
        category: null,
        usageType: null,
        refundSingleSessionCode: null
      };
      expect(parseExtraData(obj)).toEqual(obj);
    });

    it('category 를 ASSESSMENT|CONSULTATION 으로 파싱하고 누락 시 null 을 유지한다', () => {
      expect(parseExtraData(JSON.stringify({ category: 'assessment' })).category)
        .toBe(EXTRA_DATA_CATEGORY.ASSESSMENT);
      expect(parseExtraData(JSON.stringify({ category: 'CONSULTATION' })).category)
        .toBe(EXTRA_DATA_CATEGORY.CONSULTATION);
      expect(parseExtraData(JSON.stringify({ sessions: 1 })).category).toBeNull();
      expect(parseExtraData(JSON.stringify({ category: 'OTHER' })).category).toBeNull();
    });

    it('잘못된 JSON 은 안전한 기본 객체를 돌려준다', () => {
      expect(parseExtraData('not-a-json')).toEqual(EMPTY_EXTRA);
    });

    it('sessions/price 가 누락되어도 null 을 유지하고 폴백을 만들지 않는다', () => {
      expect(parseExtraData(JSON.stringify({}))).toEqual(EMPTY_EXTRA);
      expect(parseExtraData(JSON.stringify({ remark: '메모만' }))).toEqual({
        ...EMPTY_EXTRA,
        remark: '메모만'
      });
    });

    it('숫자 변환 실패(NaN) 시 null 로 정규화된다', () => {
      expect(parseExtraData(JSON.stringify({ sessions: 'abc', price: 'xyz' }))).toEqual(EMPTY_EXTRA);
    });

    it('publicVisible true/false 를 파싱하고 누락 시 null 을 유지한다', () => {
      expect(parseExtraData(JSON.stringify({ publicVisible: false })).publicVisible).toBe(false);
      expect(parseExtraData(JSON.stringify({ publicVisible: true })).publicVisible).toBe(true);
      expect(parseExtraData(JSON.stringify({ sessions: 1 })).publicVisible).toBeNull();
    });
  });

  describe('isPublicVisible', () => {
    it('누락·null·true 는 true, false 만 false', () => {
      expect(isPublicVisible(null)).toBe(true);
      expect(isPublicVisible('')).toBe(true);
      expect(isPublicVisible(JSON.stringify({ sessions: 10 }))).toBe(true);
      expect(isPublicVisible(JSON.stringify({ publicVisible: true }))).toBe(true);
      expect(isPublicVisible(JSON.stringify({ publicVisible: false }))).toBe(false);
    });
  });

  describe('buildExtraDataString', () => {
    it('지정한 키 순서대로 JSON 문자열을 생성한다 (publicVisible 기본 true, category 생략)', () => {
      const str = buildExtraDataString({ sessions: 20, price: 200000, remark: '기본' });
      expect(JSON.parse(str)).toEqual({
        [EXTRA_DATA_KEYS.SESSIONS]: 20,
        [EXTRA_DATA_KEYS.PRICE]: 200000,
        [EXTRA_DATA_KEYS.REMARK]: '기본',
        [EXTRA_DATA_KEYS.ITEMS]: [],
        [EXTRA_DATA_KEYS.DISCOUNT_RATE]: 0,
        [EXTRA_DATA_KEYS.ORIGINAL_PRICE]: 200000,
        [EXTRA_DATA_KEYS.PUBLIC_VISIBLE]: true
      });
      expect(JSON.parse(str)).not.toHaveProperty(EXTRA_DATA_KEYS.CATEGORY);
    });

    it('remark 가 falsy 면 빈 문자열로 직렬화된다', () => {
      expect(JSON.parse(buildExtraDataString({ sessions: 1, price: 30000, remark: null }))).toEqual({
        sessions: 1,
        price: 30000,
        remark: '',
        items: [],
        discountRate: 0,
        originalPrice: 30000,
        publicVisible: true
      });
    });

    it('publicVisible false 를 직렬화한다', () => {
      const str = buildExtraDataString({
        sessions: 5, price: 100000, remark: '내부', publicVisible: false
      });
      expect(JSON.parse(str).publicVisible).toBe(false);
    });

    it('category 를 정규화해 직렬화하고 parse → build roundtrip 으로 보존한다', () => {
      const original = buildExtraDataString({
        sessions: 10,
        price: 200000,
        remark: '메모',
        items: [{ value: 'A' }],
        discountRate: 10,
        originalPrice: 220000,
        publicVisible: false,
        category: 'assessment'
      });
      expect(JSON.parse(original).category).toBe(EXTRA_DATA_CATEGORY.ASSESSMENT);
      const parsed = parseExtraData(original);
      const rebuilt = buildExtraDataString({
        sessions: parsed.sessions,
        price: parsed.price,
        remark: parsed.remark,
        items: parsed.items,
        discountRate: parsed.discountRate,
        originalPrice: parsed.originalPrice,
        publicVisible: parsed.publicVisible,
        category: parsed.category
      });
      expect(JSON.parse(rebuilt)).toEqual(JSON.parse(original));
    });

    it('parse → build roundtrip 으로 publicVisible 을 보존한다', () => {
      const original = buildExtraDataString({
        sessions: 10,
        price: 200000,
        remark: '메모',
        items: [{ value: 'A' }],
        discountRate: 10,
        originalPrice: 220000,
        publicVisible: false
      });
      const parsed = parseExtraData(original);
      const rebuilt = buildExtraDataString({
        sessions: parsed.sessions,
        price: parsed.price,
        remark: parsed.remark,
        items: parsed.items,
        discountRate: parsed.discountRate,
        originalPrice: parsed.originalPrice,
        publicVisible: parsed.publicVisible
      });
      expect(JSON.parse(rebuilt)).toEqual(JSON.parse(original));
    });
  });

  describe('withPublicVisible', () => {
    it('기존 sessions/price/remark/items/category 를 유지한 채 publicVisible 만 갱신한다', () => {
      const base = buildExtraDataString({
        sessions: 10,
        price: 300000,
        remark: '인기',
        items: [{ value: 'X' }],
        discountRate: 5,
        originalPrice: 320000,
        category: EXTRA_DATA_CATEGORY.ASSESSMENT
      });
      const next = withPublicVisible(base, false);
      const parsed = JSON.parse(next);
      expect(parsed.sessions).toBe(10);
      expect(parsed.price).toBe(300000);
      expect(parsed.remark).toBe('인기');
      expect(parsed.items).toEqual([{ value: 'X' }]);
      expect(parsed.discountRate).toBe(5);
      expect(parsed.originalPrice).toBe(320000);
      expect(parsed.publicVisible).toBe(false);
      expect(parsed.category).toBe(EXTRA_DATA_CATEGORY.ASSESSMENT);
    });
  });

  describe('usageType', () => {
    const monthly = JSON.stringify({
      sessions: 4,
      price: 300000,
      usageType: EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION
    });

    it('값이 없으면 회기권으로 본다', () => {
      expect(resolvePackageUsageType(null)).toBe(EXTRA_DATA_USAGE_TYPE.SESSION_PASS);
      expect(resolvePackageUsageType('{"sessions":10}')).toBe(EXTRA_DATA_USAGE_TYPE.SESSION_PASS);
      expect(resolvePackageUsageType('{"usageType":""}')).toBe(EXTRA_DATA_USAGE_TYPE.SESSION_PASS);
      expect(resolvePackageUsageType(monthly)).toBe(EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION);
    });

    it('parse → build, 공개 여부 토글을 거쳐도 월 정액이 유지된다', () => {
      const parsed = parseExtraData(monthly);
      const rebuilt = buildExtraDataString({
        sessions: parsed.sessions,
        price: parsed.price,
        remark: parsed.remark,
        items: parsed.items,
        discountRate: parsed.discountRate,
        originalPrice: parsed.originalPrice,
        publicVisible: true,
        category: parsed.category,
        usageType: parsed.usageType
      });
      expect(resolvePackageUsageType(rebuilt)).toBe(EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION);
      const toggled = withPublicVisible(withPublicVisible(rebuilt, false), true);
      expect(resolvePackageUsageType(toggled)).toBe(EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION);
    });

    it('회기권 상품에는 usageType 키를 새로 만들지 않는다', () => {
      const toggled = JSON.parse(withPublicVisible('{"sessions":10,"price":700000}', false));
      expect(toggled).not.toHaveProperty(EXTRA_DATA_KEYS.USAGE_TYPE);
    });
  });

  describe('refundSingleSessionCode', () => {
    const refundCode = 'SINGLE_90000';

    it('SINGLE_90000 은 parse → build 왕복 시 환불 기준 코드로 유지되고 usageType 과 섞이지 않는다', () => {
      const original = buildExtraDataString({
        sessions: 4,
        price: 300000,
        remark: '',
        usageType: EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION,
        refundSingleSessionCode: refundCode
      });
      const parsed = parseExtraData(original);
      expect(parsed.refundSingleSessionCode).toBe(refundCode);
      expect(parsed.usageType).toBe(EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION);
      const rebuilt = buildExtraDataString({
        sessions: parsed.sessions,
        price: parsed.price,
        remark: parsed.remark,
        items: parsed.items,
        discountRate: parsed.discountRate,
        originalPrice: parsed.originalPrice,
        publicVisible: parsed.publicVisible,
        category: parsed.category,
        usageType: parsed.usageType,
        refundSingleSessionCode: parsed.refundSingleSessionCode
      });
      const json = JSON.parse(rebuilt);
      expect(json[EXTRA_DATA_KEYS.REFUND_SINGLE_SESSION_CODE]).toBe(refundCode);
      expect(json[EXTRA_DATA_KEYS.USAGE_TYPE]).toBe(EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION);
      expect(rebuilt).toBe(original);
    });

    it('withPublicVisible 토글 후에도 refundSingleSessionCode 가 보존된다', () => {
      const base = buildExtraDataString({
        sessions: 4,
        price: 300000,
        usageType: EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION,
        refundSingleSessionCode: refundCode
      });
      const toggled = withPublicVisible(base, false);
      expect(parseExtraData(toggled).refundSingleSessionCode).toBe(refundCode);
    });
  });

  describe('toPackageOption', () => {
    const row = {
      codeValue: 'BASIC',
      codeLabel: 'BASIC',
      koreanName: '기본 10회기',
      sortOrder: 5,
      extraData: JSON.stringify({ sessions: 10, price: 300000, remark: '인기' })
    };

    it('공통코드 row 를 카드 옵션 형태로 변환한다', () => {
      expect(toPackageOption(row)).toEqual({
        value: 'BASIC',
        label: '기본 10회기',
        sessions: 10,
        price: 300000,
        remark: '인기',
        sortOrder: 5,
        items: [],
        discountRate: 0,
        originalPrice: null,
        usageType: 'SESSION_PASS'
      });
    });

    it('koreanName 이 없으면 codeLabel → codeValue 순으로 폴백된다', () => {
      expect(toPackageOption({ codeValue: 'X', codeLabel: 'X 라벨' }).label).toBe('X 라벨');
      expect(toPackageOption({ codeValue: 'X' }).label).toBe('X');
    });

    it('extraData 가 비어 있으면 sessions/price 는 null 로 유지된다 (하드코딩 폴백 금지)', () => {
      const opt = toPackageOption({ codeValue: 'EMPTY', koreanName: '빈 패키지' });
      expect(opt.sessions).toBeNull();
      expect(opt.price).toBeNull();
    });

    it('extraData.sessions=0 은 0으로 유지된다 (검사 단품 — falsy 폴백 금지)', () => {
      const opt = toPackageOption({
        codeValue: 'PSYCH_TEST',
        koreanName: '심리검사',
        extraData: JSON.stringify({ sessions: 0, price: 50000 })
      });
      expect(opt.sessions).toBe(0);
      expect(opt.price).toBe(50000);
    });
  });

  describe('parseCombinedPackageName', () => {
    it('빈 문자열이나 null이 주어지면 빈 배열을 반환한다', () => {
      expect(parseCombinedPackageName('')).toEqual([]);
      expect(parseCombinedPackageName(null)).toEqual([]);
    });

    it('단일 패키지명을 배열로 반환한다', () => {
      expect(parseCombinedPackageName('기본 10회기')).toEqual(['기본 10회기']);
    });

    it('"+" 로 구분된 다중 패키지명을 분리하고 공백을 제거한다', () => {
      expect(parseCombinedPackageName('기본 10회기 + 심리검사')).toEqual(['기본 10회기', '심리검사']);
      expect(parseCombinedPackageName('A+B + C')).toEqual(['A', 'B', 'C']);
    });
  });

  describe('buildCombinedPackageName', () => {
    it('빈 배열이나 유효하지 않은 값이 주어지면 빈 문자열을 반환한다', () => {
      expect(buildCombinedPackageName([])).toBe('');
      expect(buildCombinedPackageName(null)).toBe('');
    });

    it('단일 항목 배열은 그대로 문자열로 반환한다', () => {
      expect(buildCombinedPackageName(['기본 10회기'])).toBe('기본 10회기');
    });

    it('여러 항목 배열은 " + " 로 연결하여 반환한다', () => {
      expect(buildCombinedPackageName(['기본 10회기', '심리검사'])).toBe('기본 10회기 + 심리검사');
    });
  });

  describe('renderCompactPackageName', () => {
    it('빈 값이면 "-" 를 반환한다', () => {
      expect(renderCompactPackageName('')).toBe('-');
      expect(renderCompactPackageName(null)).toBe('-');
    });

    it('단일 패키지명이면 문자열 그대로 반환한다', () => {
      expect(renderCompactPackageName('기본 10회기')).toBe('기본 10회기');
    });

    it('다중 패키지명이면 첫 패키지명과 "+N" 뱃지를 포함한 React 노드를 렌더링한다', () => {
      const { container } = render(renderCompactPackageName('기본 10회기 + 심리검사 + 추가상담'));
      
      const nameSpan = container.querySelector('.mg-v2-package-compact__name');
      expect(nameSpan).not.toBeNull();
      expect(nameSpan.textContent).toBe('기본 10회기');
      expect(nameSpan.getAttribute('title')).toBe('기본 10회기 + 심리검사 + 추가상담');

      const badgeSpan = container.querySelector('.mg-v2-badge');
      expect(badgeSpan).not.toBeNull();
      expect(badgeSpan.textContent).toBe('+2');
    });
  });

  describe('listRefundBasisPackageOptions', () => {
    const singlePass = (overrides = {}) => ({
      codeValue: 'PACKAGE_001',
      koreanName: '1회기',
      isActive: true,
      isDeleted: false,
      extraData: JSON.stringify({
        sessions: 1,
        price: 90000,
        usageType: EXTRA_DATA_USAGE_TYPE.SESSION_PASS,
        category: EXTRA_DATA_CATEGORY.CONSULTATION
      }),
      ...overrides
    });

    it('extraData.category=ASSESSMENT 후보는 제외한다', () => {
      const options = listRefundBasisPackageOptions([
        singlePass(),
        singlePass({
          codeValue: 'PACKAGE_ASSESS',
          koreanName: '심리검사',
          extraData: JSON.stringify({
            sessions: 1,
            price: 90000,
            usageType: EXTRA_DATA_USAGE_TYPE.SESSION_PASS,
            category: EXTRA_DATA_CATEGORY.ASSESSMENT
          })
        })
      ]);
      expect(options.map((o) => o.value)).toEqual(['PACKAGE_001']);
    });

    it('구성 항목 category=ASSESSMENT 후보는 제외한다', () => {
      const options = listRefundBasisPackageOptions([
        singlePass({
          codeValue: 'PACKAGE_BUNDLE',
          extraData: JSON.stringify({
            sessions: 1,
            price: 90000,
            usageType: EXTRA_DATA_USAGE_TYPE.SESSION_PASS,
            category: EXTRA_DATA_CATEGORY.CONSULTATION,
            items: [{ category: EXTRA_DATA_CATEGORY.ASSESSMENT, name: '검사' }]
          })
        })
      ]);
      expect(options).toEqual([]);
    });

    it('row.catalogCategory=ASSESSMENT 이면 제외한다', () => {
      const options = listRefundBasisPackageOptions([
        singlePass({
          codeValue: 'PACKAGE_FEE_ASSESS',
          catalogCategory: EXTRA_DATA_CATEGORY.ASSESSMENT,
          extraData: JSON.stringify({
            sessions: 1,
            price: 90000,
            usageType: EXTRA_DATA_USAGE_TYPE.SESSION_PASS
          })
        })
      ]);
      expect(options).toEqual([]);
    });
  });

  describe('resolveMappingPackageDisplayName / pickSchedulePackageFields', () => {
    it('displayPackageName이 있으면 결합 표시명을 우선한다', () => {
      expect(resolveMappingPackageDisplayName({
        packageName: '단회기 90,000원',
        displayPackageName: '단회기 90,000원 + 기본10회기'
      })).toBe('단회기 90,000원 + 기본10회기');
    });

    it('pickSchedulePackageFields는 raw packageName과 표시 필드를 복사한다', () => {
      const source = {
        packageName: '단회기 90,000원',
        displayPackageName: '단회기 90,000원 + 기본10회기',
        mergedPackageNames: ['기본10회기'],
        packagePrice: 90000
      };
      expect(pickSchedulePackageFields(source)).toEqual({
        packageName: '단회기 90,000원',
        displayPackageName: '단회기 90,000원 + 기본10회기',
        mergedPackageNames: ['기본10회기']
      });
      expect(source.packagePrice).toBe(90000);
    });
  });
});
