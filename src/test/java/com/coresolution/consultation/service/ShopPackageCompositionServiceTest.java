package com.coresolution.consultation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopPackageCompositionConstants;
import com.coresolution.consultation.dto.shop.ShopCatalogOffer;
import com.coresolution.consultation.dto.shop.ShopCatalogPackageIdentity;
import com.coresolution.consultation.dto.shop.admin.ShopCompositionCandidateListResponse;
import com.coresolution.consultation.dto.shop.admin.ShopPackageCompositionResponse;
import com.coresolution.consultation.dto.shop.admin.ShopPackageCompositionSaveRequest;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopPackageCompositionItem;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.repository.ShopPackageCompositionItemRepository;
import com.coresolution.consultation.util.ConsultationPackageExtraData;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link ShopPackageCompositionService} 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-10-12
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShopPackageCompositionService")
class ShopPackageCompositionServiceTest {

    private static final String TENANT = "tenant-comp";
    private static final String OTHER_TENANT = "tenant-other";
    private static final String PKG = "PKG_COMBO";
    private static final String PKG_INNER = "PKG_INNER";

    @Mock
    private ShopPackageCompositionItemRepository compositionRepository;
    @Mock
    private ShopCatalogSkuRepository skuRepository;
    @Mock
    private CommonCodeRepository commonCodeRepository;
    @Mock
    private ShopCatalogPackageOfferResolver offerResolver;

    private ShopPackageCompositionService service;
    private final List<ShopPackageCompositionItem> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new ShopPackageCompositionService(
                compositionRepository, skuRepository, commonCodeRepository, offerResolver, new ObjectMapper());
        lenient().when(offerResolver.requireIdentity(eq(TENANT), anyString())).thenAnswer(inv ->
                new ShopCatalogPackageIdentity(inv.getArgument(1), "패키지", 100_000L, 4, true, true, null));
        lenient().when(offerResolver.resolveLinked(eq(TENANT), any(ShopCatalogSku.class))).thenAnswer(inv ->
                ShopCatalogOffer.unlinked(inv.getArgument(1)));
        lenient().when(compositionRepository.findComposedPackageCodes(eq(TENANT), anyCollection()))
                .thenReturn(List.of());
        lenient().when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                eq(TENANT), eq(ConsultationPackageCodeConstants.CODE_GROUP), anyString()))
                .thenReturn(Optional.empty());
        lenient().when(compositionRepository.findByTenantIdAndPackageCodeOrderBySortOrderAscIdAsc(TENANT, PKG))
                .thenAnswer(inv -> stored);
        lenient().when(compositionRepository.saveAll(any())).thenAnswer(inv -> {
            stored.clear();
            for (Object o : (Iterable<?>) inv.getArgument(0)) {
                stored.add((ShopPackageCompositionItem) o);
            }
            return stored;
        });
    }

    private ShopCatalogSku sku(long id, String tenant, String code, String category, long price, int sessions) {
        ShopCatalogSku s = new ShopCatalogSku();
        s.setId(id);
        s.setTenantId(tenant);
        s.setSkuCode(code);
        s.setTitle("상품" + id);
        s.setCatalogCategory(category);
        s.setUnitPriceMinor(price);
        s.setSessionCount(sessions);
        s.setActive(true);
        s.setIsDeleted(false);
        lenient().when(skuRepository.findByIdAndTenantIdAndIsDeletedFalse(id, tenant))
                .thenAnswer(inv -> Boolean.TRUE.equals(s.getIsDeleted()) ? Optional.empty() : Optional.of(s));
        return s;
    }

    private static ShopPackageCompositionSaveRequest request(Long... skuIdAndQty) {
        List<ShopPackageCompositionSaveRequest.Item> items = new ArrayList<>();
        for (int i = 0; i < skuIdAndQty.length; i += 2) {
            items.add(new ShopPackageCompositionSaveRequest.Item(
                    skuIdAndQty[i],
                    skuIdAndQty[i + 1] == null ? null : skuIdAndQty[i + 1].intValue(),
                    0));
        }
        return new ShopPackageCompositionSaveRequest(items);
    }

    private static ShopPackageCompositionSaveRequest requestWithRates(Object... skuQtyRate) {
        List<ShopPackageCompositionSaveRequest.Item> items = new ArrayList<>();
        for (int i = 0; i < skuQtyRate.length; i += 3) {
            Long skuId = (Long) skuQtyRate[i];
            Integer qty = skuQtyRate[i + 1] == null ? null : ((Number) skuQtyRate[i + 1]).intValue();
            Integer rate = skuQtyRate[i + 2] == null ? null : ((Number) skuQtyRate[i + 2]).intValue();
            items.add(new ShopPackageCompositionSaveRequest.Item(skuId, qty, rate));
        }
        return new ShopPackageCompositionSaveRequest(items);
    }

    private CommonCode stubPackageExtra(String extraJson) {
        CommonCode row = new CommonCode();
        row.setCodeValue(PKG);
        row.setIsDeleted(false);
        row.setExtraData(extraJson);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP, PKG)).thenReturn(Optional.of(row));
        return row;
    }

    @Test
    @DisplayName("저장 시 단가·회기를 복사하고 합계를 서버가 Σ(단가×수량), Σ(회기×수량)으로 계산 (실물 회기 0)")
    void save_snapshotsAndTotals() {
        sku(1L, TENANT, "CONS-1", ShopCatalogCategory.CONSULTATION, 50_000L, 2);
        sku(2L, TENANT, "GOODS-1", "GOODS", 10_000L, 1);

        ShopPackageCompositionResponse res = service.save(TENANT, PKG, request(1L, 2L, 2L, 3L));

        assertEquals(2, res.items().size());
        assertEquals(50_000L * 2 + 10_000L * 3, res.totalPriceMinor());
        assertEquals(2 * 2, res.totalSessions());
        assertEquals(0, stored.get(1).getSessionCountSnapshot());
        assertFalse(res.priceChanged());
        verify(compositionRepository).deleteByTenantAndPackageCode(TENANT, PKG);
    }

    @Test
    @DisplayName("검사(회기 0) + 해석상담(회기 1) 조합 — 회기 합계 1, 판매가 전체 합산")
    void save_assessmentZeroPlusConsultationOne_sumsSessionsAndPrice() {
        sku(1L, TENANT, "ASSESS-MMPI", ShopCatalogCategory.ASSESSMENT, 30_000L, 0);
        sku(2L, TENANT, "CONS-INTERP", ShopCatalogCategory.CONSULTATION, 70_000L, 1);

        ShopPackageCompositionResponse res = service.save(TENANT, PKG, request(1L, 1L, 2L, 1L));

        assertEquals(1, res.totalSessions());
        assertEquals(30_000L + 70_000L, res.totalPriceMinor());
        assertEquals(0, stored.get(0).getSessionCountSnapshot());
        assertEquals(1, stored.get(1).getSessionCountSnapshot());
    }

    @Test
    @DisplayName("현재가가 스냅샷과 다르면 가격 변경 표시만 하고 합계는 스냅샷 기준")
    void get_priceChangedWithoutRecalc() {
        ShopCatalogSku s = sku(1L, TENANT, "CONS-1", ShopCatalogCategory.CONSULTATION, 50_000L, 1);
        service.save(TENANT, PKG, request(1L, 1L));
        s.setUnitPriceMinor(60_000L);

        ShopPackageCompositionResponse res = service.get(TENANT, PKG);

        assertTrue(res.priceChanged());
        assertTrue(res.items().get(0).priceChanged());
        assertEquals(60_000L, res.items().get(0).currentUnitPrice());
        assertEquals(50_000L, res.totalPriceMinor());
    }

    @Test
    @DisplayName("다른 테넌트 SKU 는 400")
    void save_otherTenant_rejected() {
        sku(1L, OTHER_TENANT, "X-1", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(1L, 1L)));
        assertEquals(ShopPackageCompositionConstants.MSG_ITEM_NOT_FOUND, ex.getMessage());
        verify(compositionRepository, never()).deleteByTenantAndPackageCode(any(), any());
    }

    @Test
    @DisplayName("비활성·삭제 SKU 는 400")
    void save_inactiveOrDeleted_rejected() {
        sku(1L, TENANT, "A", ShopCatalogCategory.CONSULTATION, 1_000L, 1).setActive(false);
        sku(2L, TENANT, "B", ShopCatalogCategory.CONSULTATION, 1_000L, 1).setIsDeleted(true);
        assertEquals(ShopPackageCompositionConstants.MSG_ITEM_INACTIVE, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(1L, 1L))).getMessage());
        assertEquals(ShopPackageCompositionConstants.MSG_ITEM_NOT_FOUND, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(2L, 1L))).getMessage());
    }

    @Test
    @DisplayName("OFFER_ 전용 SKU 는 400")
    void save_offerSku_rejected() {
        sku(1L, TENANT, "OFFER_ABC", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        assertEquals(ShopPackageCompositionConstants.MSG_ITEM_OFFER_SKU, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(1L, 1L))).getMessage());
    }

    @Test
    @DisplayName("자기 자신(sourcePackageCode 같음)은 400")
    void save_selfReference_rejected() {
        sku(1L, TENANT, "SELF", ShopCatalogCategory.CONSULTATION, 1_000L, 1).setSourcePackageCode(PKG);
        assertEquals(ShopPackageCompositionConstants.MSG_ITEM_SELF, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(1L, 1L))).getMessage());
    }

    @Test
    @DisplayName("이미 구성이 있는 패키지 SKU 를 담으면(중첩) 400")
    void save_nested_rejected() {
        sku(1L, TENANT, "INNER", ShopCatalogCategory.CONSULTATION, 1_000L, 1).setSourcePackageCode(PKG_INNER);
        when(compositionRepository.findComposedPackageCodes(eq(TENANT), anyCollection()))
                .thenReturn(List.of(PKG_INNER));
        assertEquals(ShopPackageCompositionConstants.MSG_ITEM_NESTED, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(1L, 1L))).getMessage());
    }

    @Test
    @DisplayName("수량 0·빈 구성·중복 항목은 400")
    void save_quantityEmptyDuplicate_rejected() {
        sku(1L, TENANT, "A", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        assertEquals(ShopPackageCompositionConstants.MSG_QUANTITY_INVALID, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(1L, 0L))).getMessage());
        assertEquals(ShopPackageCompositionConstants.MSG_ITEMS_REQUIRED, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, new ShopPackageCompositionSaveRequest(List.of()))).getMessage());
        assertEquals(ShopPackageCompositionConstants.MSG_ITEM_DUPLICATE, assertThrows(IllegalArgumentException.class,
                () -> service.save(TENANT, PKG, request(1L, 1L, 1L, 2L))).getMessage());
    }

    @Test
    @DisplayName("레거시 extraData.items 는 조회 시 legacy 표시, 저장 시 비운다")
    void legacyItems_flaggedThenCleared() {
        stubPackageExtra("{\"price\":100000,\"items\":[{\"code\":\"A\"},{\"code\":\"B\"}]}");

        ShopPackageCompositionResponse before = service.get(TENANT, PKG);
        assertTrue(before.legacy());
        assertEquals(2, before.legacyItemCount());

        sku(1L, TENANT, "A", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        ShopPackageCompositionResponse after = service.save(TENANT, PKG, request(1L, 1L));

        ArgumentCaptor<CommonCode> saved = ArgumentCaptor.forClass(CommonCode.class);
        verify(commonCodeRepository).save(saved.capture());
        assertFalse(saved.getValue().getExtraData().contains("\"items\""));
        assertTrue(saved.getValue().getExtraData().contains("\"price\""));
        assertFalse(after.legacy());
    }

    @Test
    @DisplayName("항목 할인 10%: 상담 90_000×10 → list 900_000, final 810_000, sessions 10, extraData 갱신")
    void save_itemDiscount_updatesExtraData() {
        stubPackageExtra("{\"price\":900000,\"originalPrice\":900000,\"sessions\":10,\"discountRate\":0}");
        sku(1L, TENANT, "CONS-1", ShopCatalogCategory.CONSULTATION, 90_000L, 1);

        ShopPackageCompositionResponse res = service.save(
                TENANT, PKG, requestWithRates(1L, 10, 10));

        assertEquals(900_000L, res.listPriceTotal());
        assertEquals(810_000L, res.finalPrice());
        assertEquals(10, res.totalSessions());
        assertEquals(10, res.derivedDiscountRate());
        assertTrue(res.usesItemDiscount());
        assertEquals(10, stored.get(0).getDiscountRate());
        ArgumentCaptor<CommonCode> saved = ArgumentCaptor.forClass(CommonCode.class);
        verify(commonCodeRepository).save(saved.capture());
        String extra = saved.getValue().getExtraData();
        assertTrue(extra.contains("\"price\":810000"));
        assertTrue(extra.contains("\"originalPrice\":900000"));
        assertTrue(extra.contains("\"sessions\":10"));
        assertTrue(extra.contains("\"discountRate\":10"));
    }

    @Test
    @DisplayName("구성을 저장해도 extraData.usageType 은 그대로 남는다")
    void save_keepsUsageType() {
        stubPackageExtra("{\"price\":100000,\"sessions\":4,\"usageType\":\"MONTHLY_SUBSCRIPTION\"}");
        sku(1L, TENANT, "CONS-1", ShopCatalogCategory.CONSULTATION, 90_000L, 1);

        service.save(TENANT, PKG, requestWithRates(1L, 4, 10));

        ArgumentCaptor<CommonCode> saved = ArgumentCaptor.forClass(CommonCode.class);
        verify(commonCodeRepository).save(saved.capture());
        assertEquals(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                ConsultationPackageExtraData.usageTypeOf(saved.getValue().getExtraData()));
    }

    @Test
    @DisplayName("혼합 항목 할인: A50k@10 + B50k@20 + 상담90k@0 → final 175_000")
    void save_mixedItemDiscounts() {
        stubPackageExtra("{\"discountRate\":0}");
        sku(1L, TENANT, "A", ShopCatalogCategory.ASSESSMENT, 50_000L, 0);
        sku(2L, TENANT, "B", ShopCatalogCategory.ASSESSMENT, 50_000L, 0);
        sku(3L, TENANT, "C", ShopCatalogCategory.CONSULTATION, 90_000L, 1);

        ShopPackageCompositionResponse res = service.save(
                TENANT, PKG, requestWithRates(1L, 1, 10, 2L, 1, 20, 3L, 1, 0));

        assertEquals(190_000L, res.listPriceTotal());
        assertEquals(175_000L, res.finalPrice());
        assertEquals(1, res.totalSessions());
        assertEquals(8, res.derivedDiscountRate());
        assertTrue(res.usesItemDiscount());
    }

    @Test
    @DisplayName("항목 할인 전부 0이면 레거시 패키지 할인율 유지·적용")
    void save_legacyPackageDiscount_preserved() {
        stubPackageExtra("{\"price\":100000,\"originalPrice\":100000,\"sessions\":1,\"discountRate\":20}");
        sku(1L, TENANT, "CONS-1", ShopCatalogCategory.CONSULTATION, 100_000L, 1);

        ShopPackageCompositionResponse res = service.save(TENANT, PKG, request(1L, 1L));

        assertFalse(res.usesItemDiscount());
        assertEquals(100_000L, res.listPriceTotal());
        assertEquals(80_000L, res.finalPrice());
        assertEquals(20, res.derivedDiscountRate());
        ArgumentCaptor<CommonCode> saved = ArgumentCaptor.forClass(CommonCode.class);
        verify(commonCodeRepository).save(saved.capture());
        assertTrue(saved.getValue().getExtraData().contains("\"discountRate\":20"));
        assertTrue(saved.getValue().getExtraData().contains("\"price\":80000"));
    }

    @Test
    @DisplayName("할인율 -1·100 은 거부, 경계 0·99 는 허용")
    void save_discountRate_validation() {
        sku(1L, TENANT, "A", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        assertEquals(ShopPackageCompositionConstants.MSG_DISCOUNT_RATE_INVALID,
                assertThrows(IllegalArgumentException.class,
                        () -> service.save(TENANT, PKG, requestWithRates(1L, 1, -1))).getMessage());
        assertEquals(ShopPackageCompositionConstants.MSG_DISCOUNT_RATE_INVALID,
                assertThrows(IllegalArgumentException.class,
                        () -> service.save(TENANT, PKG, requestWithRates(1L, 1, 100))).getMessage());
        ShopPackageCompositionResponse zero = service.save(TENANT, PKG, requestWithRates(1L, 1, 0));
        assertEquals(0, zero.items().get(0).discountRate());
        ShopPackageCompositionResponse max = service.save(TENANT, PKG, requestWithRates(1L, 1, 99));
        assertEquals(99, max.items().get(0).discountRate());
        assertEquals(10L, max.finalPrice());
    }

    @Test
    @DisplayName("후보: 활성만, OFFER_·자기 자신 제외, 검색어와 무관한 전체 수 제공")
    void candidates_filterAndTotal() {
        ShopCatalogSku a = sku(1L, TENANT, "CONS-A", ShopCatalogCategory.CONSULTATION, 50_000L, 2);
        a.setTitle("개인 상담");
        ShopCatalogSku goods = sku(2L, TENANT, "GOODS-B", "GOODS", 9_000L, 1);
        goods.setTitle("워크북");
        ShopCatalogSku offer = sku(3L, TENANT, "OFFER_X", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        ShopCatalogSku inactive = sku(4L, TENANT, "OFF-1", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        inactive.setActive(false);
        ShopCatalogSku self = sku(5L, TENANT, "SELF", ShopCatalogCategory.CONSULTATION, 1_000L, 1);
        self.setSourcePackageCode(PKG);
        when(skuRepository.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(TENANT))
                .thenReturn(List.of(a, goods, offer, inactive, self));

        ShopCompositionCandidateListResponse all = service.listCandidates(TENANT, null, PKG);
        assertEquals(2, all.totalActive());
        assertEquals(List.of(1L, 2L), all.items().stream().map(i -> i.skuId()).toList());
        assertEquals(0, all.items().get(1).sessionCount());
        assertEquals(50_000L, all.items().get(0).unitPriceMinor());

        ShopCompositionCandidateListResponse none = service.listCandidates(TENANT, "없는검색어", PKG);
        assertTrue(none.items().isEmpty());
        assertEquals(2, none.totalActive());
    }
}
