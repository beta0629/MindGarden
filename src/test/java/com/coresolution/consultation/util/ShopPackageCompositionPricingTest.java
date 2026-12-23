package com.coresolution.consultation.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link ShopPackageCompositionPricing} 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-12-22
 */
@DisplayName("ShopPackageCompositionPricing")
class ShopPackageCompositionPricingTest {

    @Test
    @DisplayName("시나리오1: 상담 90,000×10 @10% → list 900_000, final 810_000, sessions 10")
    void scenario1_singleItemDiscount() {
        ShopPackageCompositionPricing.Totals totals = ShopPackageCompositionPricing.compute(
                List.of(new ShopPackageCompositionPricing.LineInput(90_000L, 10, 1, 10)),
                0);
        assertTrue(totals.usesItemDiscount());
        assertEquals(900_000L, totals.listPriceTotal());
        assertEquals(810_000L, totals.finalPrice());
        assertEquals(10, totals.sessions());
        assertEquals(90_000L, totals.discountAmount());
        assertEquals(10, totals.derivedDiscountRate());
    }

    @Test
    @DisplayName("시나리오2: A 50k@10% + B 50k@20% + 상담 90k@0% → list 190k, final 175k, sessions 1")
    void scenario2_mixedItemDiscounts() {
        ShopPackageCompositionPricing.Totals totals = ShopPackageCompositionPricing.compute(List.of(
                new ShopPackageCompositionPricing.LineInput(50_000L, 1, 0, 10),
                new ShopPackageCompositionPricing.LineInput(50_000L, 1, 0, 20),
                new ShopPackageCompositionPricing.LineInput(90_000L, 1, 1, 0)
        ), 0);
        assertTrue(totals.usesItemDiscount());
        assertEquals(190_000L, totals.listPriceTotal());
        // 45_000 + 40_000 + 90_000
        assertEquals(175_000L, totals.finalPrice());
        assertEquals(1, totals.sessions());
        assertEquals(15_000L, totals.discountAmount());
        // round((1 - 175000/190000)*100) = round(7.894...) = 8
        assertEquals(8, totals.derivedDiscountRate());
    }

    @Test
    @DisplayName("시나리오3: 항목 할인 전부 0 + packageDiscountRate 20 + list 100_000 → final 80_000")
    void scenario3_legacyPackageDiscount() {
        ShopPackageCompositionPricing.Totals totals = ShopPackageCompositionPricing.compute(
                List.of(new ShopPackageCompositionPricing.LineInput(100_000L, 1, 1, 0)),
                20);
        assertFalse(totals.usesItemDiscount());
        assertEquals(100_000L, totals.listPriceTotal());
        assertEquals(80_000L, totals.finalPrice());
        assertEquals(20, totals.derivedDiscountRate());
        assertEquals(20_000L, totals.discountAmount());
    }

    @Test
    @DisplayName("경계: 할인율 0·99, 원 단위 버림")
    void boundary_zeroAndNinetyNine() {
        assertEquals(100_000L, ShopPackageCompositionPricing.applyFloorDiscount(100_000L, 0));
        assertEquals(1_000L, ShopPackageCompositionPricing.applyFloorDiscount(100_000L, 99));
        assertEquals(669L, ShopPackageCompositionPricing.applyFloorDiscount(999L, 33));
        ShopPackageCompositionPricing.LineResult zero =
                ShopPackageCompositionPricing.line(50_000L, 2, 1, 0);
        assertEquals(100_000L, zero.listSubtotal());
        assertEquals(100_000L, zero.discountedSubtotal());
        ShopPackageCompositionPricing.LineResult max =
                ShopPackageCompositionPricing.line(50_000L, 2, 1, 99);
        assertEquals(100_000L, max.listSubtotal());
        assertEquals(1_000L, max.discountedSubtotal());
    }

    @Test
    @DisplayName("clampRate 는 계산용으로만 자르고, deriveRate 는 0~99")
    void clampAndDerive() {
        assertEquals(0, ShopPackageCompositionPricing.clampRate(-1));
        assertEquals(99, ShopPackageCompositionPricing.clampRate(100));
        assertEquals(0, ShopPackageCompositionPricing.deriveRate(0L, 0L));
        assertEquals(10, ShopPackageCompositionPricing.deriveRate(100_000L, 90_000L));
    }
}
