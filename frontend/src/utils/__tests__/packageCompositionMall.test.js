import {
  addMallCompositionItem,
  buildCompositionSaveBody,
  computeMallComposition,
  computeMallCompositionItemLine,
  isMallCompositionChanged,
  mapSavedCompositionItem,
  recalcMallCompositionPrices,
  setMallCompositionItemDiscountRate,
  setMallCompositionQuantity
} from '../packageComposition';
import { applyAdminShopProductComposition } from '../adminShopSuite';
import compositionKo from '../../locales/ko/adminShopComposition.json';
import editorKo from '../../locales/ko/adminShopProductEditor.json';
import { ADMIN_SHOP_PRODUCT_EDITOR_COPY } from '../../constants/adminShopSuite';

const A = { skuId: 1, label: 'A', unitPrice: 320000, sessions: 4, quantity: 1, discountRate: 0 };
const B = { skuId: 2, label: 'B', unitPrice: 12000, sessions: 0, quantity: 2, discountRate: 0 };

describe('몰 SKU 구성 계산', () => {
  test('합계 = Σ 몰 판매가 × 수량, 회기 = Σ 회기 × 수량, 레거시 전체 할인은 원 단위 버림', () => {
    expect(computeMallComposition([A, B], 10)).toEqual({
      subtotal: 344000,
      sessions: 4,
      discountAmount: 34400,
      finalPrice: 309600,
      derivedDiscountRate: 10,
      effectiveDiscountRate: 10,
      usesItemDiscount: false
    });
    expect(computeMallComposition([{ ...A, quantity: 3 }], 0)).toMatchObject({ subtotal: 960000, sessions: 12 });
    expect(computeMallComposition([{ skuId: 3, unitPrice: 999, sessions: 0, quantity: 1 }], 33).finalPrice).toBe(669);
  });

  test('시나리오1: 상담 90_000×10 @10% → list 900_000, final 810_000, sessions 10', () => {
    const totals = computeMallComposition(
      [{ skuId: 1, unitPrice: 90000, sessions: 1, quantity: 10, discountRate: 10 }],
      0
    );
    expect(totals).toMatchObject({
      subtotal: 900000,
      finalPrice: 810000,
      sessions: 10,
      usesItemDiscount: true,
      derivedDiscountRate: 10
    });
  });

  test('시나리오2: 혼합 항목 할인 → list 190_000, final 175_000', () => {
    const totals = computeMallComposition([
      { skuId: 1, unitPrice: 50000, sessions: 0, quantity: 1, discountRate: 10 },
      { skuId: 2, unitPrice: 50000, sessions: 0, quantity: 1, discountRate: 20 },
      { skuId: 3, unitPrice: 90000, sessions: 1, quantity: 1, discountRate: 0 }
    ], 0);
    expect(totals).toMatchObject({
      subtotal: 190000,
      finalPrice: 175000,
      sessions: 1,
      usesItemDiscount: true,
      derivedDiscountRate: 8
    });
  });

  test('항목 할인 전부 0이면 패키지 전체 할인(레거시) 유지', () => {
    expect(computeMallComposition(
      [{ skuId: 1, unitPrice: 100000, sessions: 1, quantity: 1, discountRate: 0 }],
      20
    )).toMatchObject({ subtotal: 100000, finalPrice: 80000, derivedDiscountRate: 20, usesItemDiscount: false });
  });

  test('항목 소계 헬퍼·경계 0·99', () => {
    expect(computeMallCompositionItemLine({ unitPrice: 50000, quantity: 2, discountRate: 0 }))
      .toEqual({ listSubtotal: 100000, discountedSubtotal: 100000, discountRate: 0 });
    expect(computeMallCompositionItemLine({ unitPrice: 50000, quantity: 2, discountRate: 99 }))
      .toEqual({ listSubtotal: 100000, discountedSubtotal: 1000, discountRate: 99 });
  });

  test('extraData.price 단순 합산이 아니다(수량 반영)', () => {
    const form = applyAdminShopProductComposition({ discountRate: 0 }, [A, B]);
    expect(form.price).toBe('344000');
    expect(form.originalPrice).toBe(344000);
    expect(form.sessions).toBe('4');
  });

  test('항목 할인 사용 시 form.discountRate 는 파생값', () => {
    const items = setMallCompositionItemDiscountRate(
      [{ skuId: 1, unitPrice: 90000, sessions: 1, quantity: 10, discountRate: 0 }],
      1,
      10
    );
    const form = applyAdminShopProductComposition({ discountRate: 0 }, items);
    expect(form).toMatchObject({ price: '810000', originalPrice: 900000, discountRate: 10, sessions: '10' });
  });

  test('담기는 같은 SKU 를 두 번 넣지 않고, 수량은 1 이상, 할인율 기본 0', () => {
    const once = addMallCompositionItem([], { skuId: 1, label: 'A', unitPrice: 10, sessions: 1 });
    expect(addMallCompositionItem(once, { skuId: 1 })).toHaveLength(1);
    expect(once[0]).toMatchObject({ quantity: 1, discountRate: 0 });
    expect(setMallCompositionQuantity(once, 1, 0)[0].quantity).toBe(1);
    expect(setMallCompositionQuantity(once, 1, 5)[0].quantity).toBe(5);
  });

  test('저장 응답 → 스냅샷 단가·할인율, 다시 계산 → 현재 몰 판매가', () => {
    const item = mapSavedCompositionItem({
      skuId: 1, title: 'A', quantity: 2, unitPriceSnapshot: 100, sessionCountSnapshot: 1,
      discountRate: 15, currentUnitPrice: 120, priceChanged: true, available: true
    });
    expect(item).toMatchObject({ unitPrice: 100, quantity: 2, discountRate: 15, priceChanged: true });
    const [re] = recalcMallCompositionPrices([item]);
    expect(re).toMatchObject({ unitPrice: 120, priceChanged: false, discountRate: 15 });
  });

  test('PUT 본문과 변경 감지(할인율 포함)', () => {
    expect(buildCompositionSaveBody([A, B])).toEqual({
      items: [
        { skuId: 1, quantity: 1, discountRate: 0 },
        { skuId: 2, quantity: 2, discountRate: 0 }
      ]
    });
    expect(isMallCompositionChanged([A], [A])).toBe(false);
    expect(isMallCompositionChanged([{ ...A, quantity: 2 }], [A])).toBe(true);
    expect(isMallCompositionChanged([{ ...A, discountRate: 5 }], [A])).toBe(true);
  });
});

describe('문구 (SPEC copy.json 대조)', () => {
  test('상품 구성 문구', () => {
    expect(compositionKo.subtotal).toBe('몰 판매가 합계');
    expect(compositionKo.final).toBe('최종 판매가');
    expect(compositionKo.emptyTitle).toBe('담은 상품이 없습니다');
    expect(compositionKo.countCaption).toBe('{{count}}개 담김');
    const all = JSON.stringify(compositionKo);
    ['상품 추가', '할인 후 판매가', '총 원가', '개 담음'].forEach((old) => expect(all).not.toContain(old));
  });

  test('편집 화면 문구 — 합니다체', () => {
    expect(editorKo.unsaved).toBe('저장하지 않은 변경 사항이 있습니다');
    expect(editorKo.sectionManage).toBe('상품 관리');
    expect(editorKo.noDeleteNote).toContain('상품은 삭제할 수 없습니다');
    expect(ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS_HINT).toBe('결제되면 이 수만큼 회기가 부여됩니다');
    expect(ADMIN_SHOP_PRODUCT_EDITOR_COPY.SECTION_MALL_HINT).toBe('내담자 몰 상품 카드에 보입니다');
    Object.values(ADMIN_SHOP_PRODUCT_EDITOR_COPY).forEach((v) => expect(String(v)).not.toMatch(/(보여요|돼요|어요)$/));
  });
});

describe('예전 구성 이름 · 편집 화면 상단/스위치', () => {
  const fs = require('fs');
  const path = require('path');
  const { resolveLegacyCompositionLabels } = require('../packageComposition');
  const { ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY } = require('../../constants/adminShopSuite');
  const EDITOR = fs.readFileSync(path.join(__dirname, '..', '..', 'components', 'admin', 'AdminShopProductEditorPage.js'), 'utf8');

  test('extraData.items 에서 이름만 뽑는다', () => {
    expect(resolveLegacyCompositionLabels(JSON.stringify({ items: [{ value: 'A', label: '검사 A' }, { value: 'B' }] })))
      .toEqual(['검사 A', 'B']);
    expect(resolveLegacyCompositionLabels(null)).toEqual([]);
  });

  test('「‹ 상품 목록」 링크는 저장하지 않은 변경 확인(goList)을 거친다, 「목록」 버튼은 없다', () => {
    expect(ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY.BACK_TO_LIST).toBe('상품 목록');
    expect(EDITOR).toMatch(/admin-shop-suite__back-link[\s\S]*goList\(\)/);
    expect(EDITOR).not.toMatch(/ADMIN_SHOP_PRODUCT_EDITOR_COPY\.LIST\}/);
  });

  test('스위치 옆 켜짐·꺼짐 글자', () => {
    expect(ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY.TOGGLE_ON).toBe('켜짐');
    expect(ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY.TOGGLE_OFF).toBe('꺼짐');
    expect(EDITOR).toMatch(/TOGGLE_ON : ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY\.TOGGLE_OFF/);
  });

  test('토글 상태 라벨은 nowrap·shrink 방지(판매 중 옆 한 줄)', () => {
    const css = fs.readFileSync(
      path.join(__dirname, '..', '..', 'styles', 'shop', 'AdminShopSuite.css'),
      'utf8'
    );
    const block = css.match(/\.admin-shop-suite__toggle-state\s*\{[^}]*\}/);
    expect(block).toBeTruthy();
    expect(block[0]).toMatch(/white-space:\s*nowrap/);
    expect(block[0]).toMatch(/flex-shrink:\s*0/);
  });
});
