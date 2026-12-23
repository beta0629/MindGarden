/**
 * adminShopCatalogForm — sessionCount 필수(fail-closed) 단위 테스트
 *
 * @author CoreSolution
 * @since 2026-09-18
 */

import {
  ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE,
  ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE,
  ADMIN_SHOP_SKU_ASSESSMENT_SESSION_COUNT_REQUIRED_MESSAGE,
  ADMIN_SHOP_SKU_SESSION_COUNT_REQUIRED_MESSAGE
} from '../../constants/adminShopCatalog';
import { SHOP_CATALOG_CATEGORY } from '../../constants/clientShopConstants';
import { SHOP_EVENT_PRICING_MESSAGE } from '../../constants/shopCatalogEventPricingConstants';
import { SHOP_SESSION_COUNT_MIN } from '../shopSessionCount';
import {
  buildAdminShopCatalogUpsertBody,
  buildAdminShopEventPriceBody,
  buildAdminShopPackageContentBody,
  emptyAdminShopCatalogForm,
  mapAdminShopCatalogRowToForm,
  mapAdminShopPackageFeeToForm,
  mapTenantConsultantSelectOptions,
  parseAdminShopEventPricePeriod,
  parseAdminShopIntegerInput,
  resolveAdminShopFieldCodeGroup,
  shouldSyncAdminShopPackageContent,
  validateAdminShopCatalogConsultant,
  validateAdminShopCatalogFieldCode,
  validateAdminShopCatalogSessionCount
} from '../adminShopCatalogForm';

describe('validateAdminShopCatalogSessionCount', () => {
  test.each([
    ['blank', ''],
    ['whitespace', '   '],
    ['zero', '0'],
    ['negative', '-1'],
    ['undefined', undefined]
  ])('%s → invalid', (_label, sessionCount) => {
    const result = validateAdminShopCatalogSessionCount({ sessionCount });
    expect(result.valid).toBe(false);
    expect(result.message).toBe(ADMIN_SHOP_SKU_SESSION_COUNT_REQUIRED_MESSAGE);
  });

  test.each([
    ['one', '1', 1],
    ['ten', '10', 10]
  ])('%s → valid', (_label, sessionCount, expected) => {
    const result = validateAdminShopCatalogSessionCount({ sessionCount });
    expect(result.valid).toBe(true);
    expect(result.sessionCount).toBe(expected);
  });
});

describe('심리 검사(ASSESSMENT) 0회기', () => {
  const { ASSESSMENT, CONSULTATION } = SHOP_CATALOG_CATEGORY;

  test('검사는 0 허용, 음수·빈 값은 검사 문구로 거절', () => {
    expect(validateAdminShopCatalogSessionCount({ catalogCategory: ASSESSMENT, sessionCount: '0' }))
      .toEqual({ valid: true, sessionCount: 0 });
    expect(validateAdminShopCatalogSessionCount({ catalogCategory: 'assessment', sessionCount: '2' }))
      .toEqual({ valid: true, sessionCount: 2 });
    ['', '-1', '1.5', undefined].forEach((sessionCount) => {
      const result = validateAdminShopCatalogSessionCount({ catalogCategory: ASSESSMENT, sessionCount });
      expect(result.valid).toBe(false);
      expect(result.message).toBe(ADMIN_SHOP_SKU_ASSESSMENT_SESSION_COUNT_REQUIRED_MESSAGE);
    });
  });

  test('상담 0 은 1 로 올리지 않고 거절', () => {
    const result = validateAdminShopCatalogSessionCount({ catalogCategory: CONSULTATION, sessionCount: '0' });
    expect(result.valid).toBe(false);
    expect(result.message).toBe(ADMIN_SHOP_SKU_SESSION_COUNT_REQUIRED_MESSAGE);
  });

  test('빈 폼 기본 회기 — 검사 0, 상담 1', () => {
    expect(emptyAdminShopCatalogForm().sessionCount).toBe('1');
    expect(emptyAdminShopCatalogForm(ASSESSMENT)).toMatchObject({ catalogCategory: ASSESSMENT, sessionCount: '0' });
  });

  test('행 → 폼 매핑은 0 을 올리지 않는다', () => {
    expect(mapAdminShopCatalogRowToForm({ catalogCategory: ASSESSMENT, sessionCount: 0 }).sessionCount).toBe('0');
    expect(mapAdminShopCatalogRowToForm({ catalogCategory: CONSULTATION, sessionCount: 0 }).sessionCount).toBe('0');
    expect(mapAdminShopCatalogRowToForm({ catalogCategory: ASSESSMENT, sessionCount: null }).sessionCount).toBe('0');
    expect(mapAdminShopCatalogRowToForm({ catalogCategory: CONSULTATION, sessionCount: null }).sessionCount).toBe('1');
  });

  test('검사 0회기 upsert 본문은 sessionCount 0 을 보낸다', () => {
    const body = buildAdminShopCatalogUpsertBody({
      ...emptyAdminShopCatalogForm(ASSESSMENT),
      title: '종합 심리검사',
      unitPriceMinor: '50000',
      fieldCode: 'MMPI'
    });
    expect(body).toMatchObject({ catalogCategory: ASSESSMENT, sessionCount: 0, consultantId: null });
  });

  test('검사 음수 회기 upsert 는 검사 문구로 throw', () => {
    expect(() => buildAdminShopCatalogUpsertBody({
      ...emptyAdminShopCatalogForm(ASSESSMENT),
      title: '검사',
      unitPriceMinor: '1000',
      fieldCode: 'MMPI',
      sessionCount: '-1'
    })).toThrow(ADMIN_SHOP_SKU_ASSESSMENT_SESSION_COUNT_REQUIRED_MESSAGE);
  });
});

describe('buildAdminShopCatalogUpsertBody', () => {
  const baseForm = () => ({
    ...emptyAdminShopCatalogForm(),
    title: '테스트 상품',
    unitPriceMinor: '10000',
    catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
    sessionCount: String(SHOP_SESSION_COUNT_MIN),
    fieldCode: 'SPEECH',
    consultantId: '7'
  });

  test('유효 sessionCount를 body에 전달한다', () => {
    const body = buildAdminShopCatalogUpsertBody({
      ...baseForm(),
      sessionCount: '10'
    });
    expect(body.sessionCount).toBe(10);
    expect(body.title).toBe('테스트 상품');
    expect(body.unitPriceMinor).toBe(10000);
    expect(body.fieldCode).toBe('SPEECH');
    expect(body.consultantId).toBe(7);
  });

  test('상담 상품은 상담사 id 가 없으면 throw', () => {
    expect(() =>
      buildAdminShopCatalogUpsertBody({
        ...baseForm(),
        consultantId: ''
      })
    ).toThrow(ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE);
  });

  test('ASSESSMENT 는 상담사 id 를 넣지 않는다', () => {
    const body = buildAdminShopCatalogUpsertBody({
      ...baseForm(),
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      consultantId: '7'
    });
    expect(body.consultantId).toBeNull();
  });

  test('CONSULTATION 분야 미선택이면 throw (fail-closed)', () => {
    expect(() =>
      buildAdminShopCatalogUpsertBody({
        ...baseForm(),
        fieldCode: '  '
      })
    ).toThrow(ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE);
  });

  test('ASSESSMENT 검사 종류 미선택이면 fieldCode null 로 본문을 만든다', () => {
    const body = buildAdminShopCatalogUpsertBody({
      ...emptyAdminShopCatalogForm(SHOP_CATALOG_CATEGORY.ASSESSMENT),
      title: '종합 심리검사',
      unitPriceMinor: '50000',
      fieldCode: ''
    });
    expect(body).toMatchObject({
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      fieldCode: null,
      consultantId: null
    });
  });

  test('ASSESSMENT + MMPI 는 fieldCode 를 보낸다', () => {
    const body = buildAdminShopCatalogUpsertBody({
      ...emptyAdminShopCatalogForm(SHOP_CATALOG_CATEGORY.ASSESSMENT),
      title: 'MMPI',
      unitPriceMinor: '50000',
      fieldCode: 'MMPI'
    });
    expect(body.fieldCode).toBe('MMPI');
  });

  test.each([
    ['blank', ''],
    ['zero', '0'],
    ['negative', '-1'],
    ['undefined', undefined]
  ])('invalid sessionCount(%s)면 throw (fail-closed)', (_label, sessionCount) => {
    expect(() =>
      buildAdminShopCatalogUpsertBody({
        ...baseForm(),
        sessionCount
      })
    ).toThrow(ADMIN_SHOP_SKU_SESSION_COUNT_REQUIRED_MESSAGE);
  });
});

describe('validateAdminShopCatalogFieldCode', () => {
  test('catalogCategory 없이 빈 값이면 CONSULTATION 취급으로 submit 을 막는다', () => {
    const result = validateAdminShopCatalogFieldCode({ fieldCode: '' });
    expect(result.valid).toBe(false);
    expect(result.message).toBe(ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE);
  });

  test('CONSULTATION + 빈 fieldCode 는 거부한다', () => {
    const result = validateAdminShopCatalogFieldCode({
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      fieldCode: '  '
    });
    expect(result.valid).toBe(false);
    expect(result.message).toBe(ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE);
  });

  test('ASSESSMENT + 빈 fieldCode 는 허용하고 null 을 반환한다', () => {
    expect(validateAdminShopCatalogFieldCode({
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      fieldCode: ''
    })).toEqual({ valid: true, fieldCode: null });
    expect(validateAdminShopCatalogFieldCode({
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      fieldCode: null
    })).toEqual({ valid: true, fieldCode: null });
  });

  test('ASSESSMENT + MMPI 는 trim 후 통과한다', () => {
    expect(validateAdminShopCatalogFieldCode({
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      fieldCode: '  MMPI  '
    })).toEqual({ valid: true, fieldCode: 'MMPI' });
  });

  test('ASSESSMENT 는 검사 종류 그룹을 쓴다', () => {
    expect(resolveAdminShopFieldCodeGroup(SHOP_CATALOG_CATEGORY.ASSESSMENT)).toBe('ASSESSMENT_TYPE');
    expect(resolveAdminShopFieldCodeGroup(SHOP_CATALOG_CATEGORY.CONSULTATION)).toBe('SPECIALTY');
  });
});

describe('shouldSyncAdminShopPackageContent', () => {
  test('packageCode 가 있으면 항상 SKU content 동기화한다', () => {
    expect(shouldSyncAdminShopPackageContent('PACKAGE_001')).toBe(true);
    expect(shouldSyncAdminShopPackageContent('  PKG  ')).toBe(true);
  });

  test('packageCode 가 비어 있으면 동기화하지 않는다', () => {
    expect(shouldSyncAdminShopPackageContent('')).toBe(false);
    expect(shouldSyncAdminShopPackageContent('   ')).toBe(false);
    expect(shouldSyncAdminShopPackageContent(null)).toBe(false);
    expect(shouldSyncAdminShopPackageContent(undefined)).toBe(false);
  });
});

describe('buildAdminShopPackageContentBody', () => {
  test('설명·노출·정렬·구분·분야를 보내고 상품명·단가·회기는 넣지 않는다', () => {
    const body = buildAdminShopPackageContentBody({
      packageName: '10회기',
      unitPriceMinor: 150000,
      sessionCount: 10,
      descriptionText: '  상담 안내  ',
      catalogVisible: true,
      sortOrder: '3',
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      fieldCode: 'SPEECH',
      consultantId: '15'
    });
    expect(body).toEqual({
      descriptionText: '상담 안내',
      catalogVisible: true,
      sortOrder: 3,
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      fieldCode: 'SPEECH',
      consultantId: 15,
      validityMonths: null,
      eventOnly: false,
      sessionMinutes: null
    });
    expect(body).not.toHaveProperty('title');
    expect(body).not.toHaveProperty('sessionCount');
    expect(body).not.toHaveProperty('eventPriceMinor');
    expect(body).not.toHaveProperty('eventStartDate');
    expect(body).not.toHaveProperty('eventEndDate');
  });

  test('CONSULTATION 분야 미선택이면 throw', () => {
    expect(() =>
      buildAdminShopPackageContentBody({
        descriptionText: '안내',
        catalogVisible: false,
        sortOrder: '0',
        fieldCode: ''
      })
    ).toThrow(ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE);
  });

  test('ASSESSMENT 검사 종류 미선택이면 fieldCode null 로 본문을 만든다', () => {
    const body = buildAdminShopPackageContentBody({
      descriptionText: '검사 안내',
      catalogVisible: false,
      sortOrder: '0',
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      fieldCode: ''
    });
    expect(body).toMatchObject({
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      fieldCode: null,
      consultantId: null
    });
  });

  test('요금 행의 이름과 단가는 읽기 전용 폼에만 남긴다', () => {
    const form = mapAdminShopPackageFeeToForm({
      packageCode: 'PACKAGE_001',
      packageName: '10회기',
      unitPriceMinor: 150000,
      sessionCount: 10,
      priceReady: true,
      descriptionText: '안내',
      catalogVisible: false,
      sortOrder: 1,
      skuId: 9,
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      fieldCode: 'MMPI'
    });
    expect(form.packageName).toBe('10회기');
    expect(form.unitPriceMinor).toBe(150000);
    expect(form.sessionCount).toBe(10);
    expect(form.catalogCategory).toBe(SHOP_CATALOG_CATEGORY.ASSESSMENT);
    expect(form.fieldCode).toBe('MMPI');
    const body = buildAdminShopPackageContentBody(form);
    expect(body.descriptionText).toBe('안내');
    expect(body.catalogVisible).toBe(false);
    expect(body.catalogCategory).toBe(SHOP_CATALOG_CATEGORY.ASSESSMENT);
    expect(body.fieldCode).toBe('MMPI');
    expect(body.consultantId).toBeNull();
    expect(body.title).toBeUndefined();
  });

  test('상담 상품은 상담사 미선택이면 throw', () => {
    expect(() =>
      buildAdminShopPackageContentBody({
        descriptionText: '안내',
        catalogVisible: false,
        sortOrder: '0',
        catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
        fieldCode: 'SPEECH',
        consultantId: ''
      })
    ).toThrow(ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE);
  });

  test('유효기간(개월)은 1 이상 정수만 보내고, 비우면 null(기한 없음)', () => {
    const base = {
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      fieldCode: 'SPEECH',
      consultantId: '15'
    };
    expect(buildAdminShopPackageContentBody({ ...base, validityMonths: '6' }).validityMonths).toBe(6);
    expect(buildAdminShopPackageContentBody({ ...base, validityMonths: 24 }).validityMonths).toBe(24);
    expect(buildAdminShopPackageContentBody({ ...base, validityMonths: '' }).validityMonths).toBeNull();
    expect(buildAdminShopPackageContentBody({ ...base, validityMonths: '0' }).validityMonths).toBeNull();
  });

  test('기존 요금 행을 폼으로 옮길 때 유효기간을 유지해 PUT 이 지우지 않는다', () => {
    const form = mapAdminShopPackageFeeToForm({ packageCode: 'P1', validityMonths: 3 });
    expect(form.validityMonths).toBe(3);
    expect(mapAdminShopPackageFeeToForm({ packageCode: 'P1' }).validityMonths).toBeNull();
  });

  test('이벤트 전용·회기 분 플래그만 본문에 포함한다', () => {
    const base = {
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      fieldCode: 'SPEECH',
      consultantId: '15',
      unitPriceMinor: 60000
    };
    const body = buildAdminShopPackageContentBody({
      ...base,
      eventOnly: true,
      sessionMinutes: '30'
    });
    expect(body).toMatchObject({
      eventOnly: true,
      sessionMinutes: 30
    });
    expect(body).not.toHaveProperty('eventPriceMinor');
    expect(body).not.toHaveProperty('eventStartDate');
    expect(body).not.toHaveProperty('eventEndDate');
  });
});

describe('parseAdminShopEventPricePeriod', () => {
  test('시작≤종료·정상가보다 낮은 단가만 통과', () => {
    expect(parseAdminShopEventPricePeriod({
      eventPriceMinor: '45000',
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    }, 60000)).toMatchObject({
      valid: true,
      eventPriceMinor: 45000,
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    });
    expect(parseAdminShopEventPricePeriod({
      eventPriceMinor: '70000',
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    }, 60000).valid).toBe(false);
    expect(parseAdminShopEventPricePeriod({
      eventPriceMinor: '45000',
      startDate: '2026-12-31',
      endDate: '2026-11-01'
    }, 60000).valid).toBe(false);
  });

  test('discountType 미지정은 FIXED, discountValue 는 null', () => {
    expect(parseAdminShopEventPricePeriod({
      eventPriceMinor: '45,000',
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    }, 60000)).toMatchObject({
      valid: true,
      discountType: 'FIXED',
      eventPriceMinor: 45000,
      discountValue: null
    });
  });

  test('RATE 는 정상가 기준 원 단위 버림, AMOUNT 는 정상가 - 금액', () => {
    expect(parseAdminShopEventPricePeriod({
      discountType: 'RATE',
      discountValue: '25',
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    }, 59999)).toMatchObject({
      valid: true,
      discountType: 'RATE',
      eventPriceMinor: 44999,
      discountValue: 25
    });
    expect(parseAdminShopEventPricePeriod({
      discountType: 'AMOUNT',
      discountValue: '10,000',
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    }, 60000)).toMatchObject({
      valid: true,
      discountType: 'AMOUNT',
      eventPriceMinor: 50000,
      discountValue: 10000
    });
  });

  test('잘못된 할인값은 한국어 안내로 거절', () => {
    const period = { startDate: '2026-11-01', endDate: '2026-12-31' };
    expect(parseAdminShopEventPricePeriod({ ...period, discountType: 'RATE', discountValue: '100' }, 60000))
      .toMatchObject({ valid: false, message: SHOP_EVENT_PRICING_MESSAGE.RATE_INVALID });
    expect(parseAdminShopEventPricePeriod({ ...period, discountType: 'RATE', discountValue: '12.5' }, 60000))
      .toMatchObject({ valid: false, message: SHOP_EVENT_PRICING_MESSAGE.RATE_INVALID });
    expect(parseAdminShopEventPricePeriod({ ...period, discountType: 'AMOUNT', discountValue: '' }, 60000))
      .toMatchObject({ valid: false, message: SHOP_EVENT_PRICING_MESSAGE.AMOUNT_INVALID });
    expect(parseAdminShopEventPricePeriod({ ...period, discountType: 'AMOUNT', discountValue: '60000' }, 60000))
      .toMatchObject({ valid: false, message: SHOP_EVENT_PRICING_MESSAGE.FINAL_PRICE_INVALID });
    expect(parseAdminShopEventPricePeriod({ ...period, discountType: 'FIXED', eventPriceMinor: '' }, 60000))
      .toMatchObject({ valid: false, message: SHOP_EVENT_PRICING_MESSAGE.FIXED_PRICE_REQUIRED });
    expect(parseAdminShopEventPricePeriod({ ...period, discountType: 'RATE', discountValue: '10' }, null))
      .toMatchObject({ valid: false, message: SHOP_EVENT_PRICING_MESSAGE.REGULAR_PRICE_REQUIRED });
  });
});

describe('buildAdminShopEventPriceBody', () => {
  test('FIXED 만 eventPriceMinor 를 보내고 RATE·AMOUNT 는 서버 계산에 맡긴다', () => {
    expect(buildAdminShopEventPriceBody({
      discountType: 'FIXED',
      eventPriceMinor: 45000,
      discountValue: null,
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    })).toEqual({
      discountType: 'FIXED',
      eventPriceMinor: 45000,
      discountValue: null,
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    });
    expect(buildAdminShopEventPriceBody({
      discountType: 'RATE',
      eventPriceMinor: 45000,
      discountValue: 25,
      startDate: '2026-11-01',
      endDate: '2026-12-31'
    })).toMatchObject({ discountType: 'RATE', eventPriceMinor: null, discountValue: 25 });
  });
});

describe('parseAdminShopIntegerInput', () => {
  test('쉼표·공백 허용, 빈 값 null, 숫자 외 문자는 NaN', () => {
    expect(parseAdminShopIntegerInput(' 1,200 ')).toBe(1200);
    expect(parseAdminShopIntegerInput('')).toBeNull();
    expect(Number.isNaN(parseAdminShopIntegerInput('-5'))).toBe(true);
  });
});

describe('validateAdminShopCatalogConsultant', () => {
  test('CONSULTATION 은 양의 상담사 id 가 필요하다', () => {
    expect(validateAdminShopCatalogConsultant({
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      consultantId: ''
    }).valid).toBe(false);
    expect(validateAdminShopCatalogConsultant({
      catalogCategory: SHOP_CATALOG_CATEGORY.CONSULTATION,
      consultantId: '4'
    })).toEqual({ valid: true, consultantId: 4 });
  });

  test('ASSESSMENT 는 상담사를 비운다', () => {
    expect(validateAdminShopCatalogConsultant({
      catalogCategory: SHOP_CATALOG_CATEGORY.ASSESSMENT,
      consultantId: '4'
    })).toEqual({ valid: true, consultantId: null });
  });
});

describe('mapTenantConsultantSelectOptions', () => {
  test('테넌트 상담사 id 와 표시명만 남긴다', () => {
    expect(mapTenantConsultantSelectOptions([
      { id: 3, name: '표시명', role: 'CONSULTANT', isActive: true },
      { id: 4, name: '숨김', role: 'CLIENT', isActive: true },
      { id: 5, name: '중지', role: 'CONSULTANT', isActive: false }
    ])).toEqual([{ id: '3', label: '표시명' }]);
  });

  test('with-stats 중첩 consultant 의 users.id 와 이름을 옵션으로 만든다', () => {
    expect(mapTenantConsultantSelectOptions([
      {
        consultant: {
          id: 8,
          name: '김상담',
          role: 'CONSULTANT',
          isActive: true
        },
        currentClients: 1
      },
      {
        consultant: {
          id: 9,
          name: '내담자',
          role: 'CLIENT',
          isActive: true
        }
      }
    ])).toEqual([{ id: '8', label: '김상담' }]);
  });
});
