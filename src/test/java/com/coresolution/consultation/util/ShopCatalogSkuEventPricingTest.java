package com.coresolution.consultation.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link ShopCatalogSkuEventPricing} SSOT 계산 규칙 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-12-23
 */
class ShopCatalogSkuEventPricingTest {

    private static final String FIXED = ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED;
    private static final String RATE = ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE;
    private static final String AMOUNT = ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_AMOUNT;

    @Test
    @DisplayName("normalizeType — null·공백은 FIXED, 소문자·공백 포함 값은 대문자 trim")
    void normalizeType_defaultsAndCase() {
        assertEquals(FIXED, ShopCatalogSkuEventPricing.normalizeType(null));
        assertEquals(FIXED, ShopCatalogSkuEventPricing.normalizeType("  "));
        assertEquals(RATE, ShopCatalogSkuEventPricing.normalizeType(" rate "));
        assertTrue(ShopCatalogSkuEventPricing.isSupportedType(AMOUNT));
        assertFalse(ShopCatalogSkuEventPricing.isSupportedType("PERCENT"));
    }

    @Test
    @DisplayName("validateAndCompute — 유형별 계산 (FIXED 그대로, RATE 원 단위 버림, AMOUNT 차감)")
    void validateAndCompute_perType() {
        assertEquals(45_000L, ShopCatalogSkuEventPricing.validateAndCompute(null, 45_000L, null, 60_000L));
        assertEquals(44_999L, ShopCatalogSkuEventPricing.validateAndCompute(RATE, null, 25L, 59_999L));
        assertEquals(59_406L, ShopCatalogSkuEventPricing.validateAndCompute(RATE, null, 1L, 60_007L));
        assertEquals(50_000L, ShopCatalogSkuEventPricing.validateAndCompute(AMOUNT, null, 10_000L, 60_000L));
    }

    @Test
    @DisplayName("validateAndCompute — 유형·값 오류는 한국어 메시지로 거절")
    void validateAndCompute_rejectsInvalidInput() {
        assertMessage(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_INVALID_MESSAGE, "PERCENT", 1L, 10L, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.FIXED_PRICE_REQUIRED_MESSAGE, FIXED, null, null, 60_000L);
        assertMessage(ShopCatalogSkuConstants.EVENT_PRICE_MUST_BE_LESS_THAN_PRICE_MESSAGE, FIXED, 60_000L, null, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.FINAL_PRICE_INVALID_MESSAGE, FIXED, 0L, null, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.RATE_INVALID_MESSAGE, RATE, null, 0L, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.RATE_INVALID_MESSAGE, RATE, null, 100L, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.RATE_INVALID_MESSAGE, RATE, null, null, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.AMOUNT_INVALID_MESSAGE, AMOUNT, null, 0L, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.FINAL_PRICE_INVALID_MESSAGE, AMOUNT, null, 60_000L, 60_000L);
        assertMessage(ShopCatalogSkuEventPriceConstants.FINAL_PRICE_INVALID_MESSAGE, RATE, null, 99L, 50L);
    }

    @Test
    @DisplayName("resolveApplied — 유효하면 적용, 0 이하·정상가 이상·미지원 유형은 미적용(null)")
    void resolveApplied_guards() {
        ShopCatalogSkuEventPricing.AppliedEventPrice rate =
                ShopCatalogSkuEventPricing.resolveApplied(row(1L, RATE, 1L, 20L), 50_000L);
        assertNotNull(rate);
        assertEquals(40_000L, rate.eventPriceMinor());
        assertEquals(50_000L, rate.regularPriceMinor());
        assertEquals(RATE, rate.discountType());
        assertEquals(20L, rate.discountValue());

        ShopCatalogSkuEventPricing.AppliedEventPrice legacyFixed =
                ShopCatalogSkuEventPricing.resolveApplied(row(1L, null, 30_000L, 99L), 50_000L);
        assertNotNull(legacyFixed);
        assertEquals(FIXED, legacyFixed.discountType());
        assertNull(legacyFixed.discountValue());
        assertEquals(30_000L, legacyFixed.eventPriceMinor());

        assertNull(ShopCatalogSkuEventPricing.resolveApplied(null, 50_000L));
        assertNull(ShopCatalogSkuEventPricing.resolveApplied(row(1L, FIXED, 50_000L, null), 50_000L));
        assertNull(ShopCatalogSkuEventPricing.resolveApplied(row(1L, AMOUNT, 1L, 50_000L), 50_000L));
        assertNull(ShopCatalogSkuEventPricing.resolveApplied(row(1L, "PERCENT", 1L, 10L), 50_000L));
        assertEquals(50_000L, ShopCatalogSkuEventPricing.unitPriceMinor(null, 50_000L));
        assertEquals(40_000L, ShopCatalogSkuEventPricing.unitPriceMinor(rate, 50_000L));
    }

    @Test
    @DisplayName("isPurchasable — 이벤트 전용 SKU 는 적용 이벤트가 있어야 판매 가능")
    void isPurchasable_eventOnly() {
        ShopCatalogSku normal = new ShopCatalogSku();
        normal.setEventOnly(false);
        ShopCatalogSku eventOnly = new ShopCatalogSku();
        eventOnly.setEventOnly(true);
        ShopCatalogSkuEventPricing.AppliedEventPrice applied = new ShopCatalogSkuEventPricing.AppliedEventPrice(
                10_000L, 9_000L, AMOUNT, 1_000L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertTrue(ShopCatalogSkuEventPricing.isPurchasable(normal, null));
        assertFalse(ShopCatalogSkuEventPricing.isPurchasable(eventOnly, null));
        assertTrue(ShopCatalogSkuEventPricing.isPurchasable(eventOnly, applied));
    }

    @Test
    @DisplayName("indexBySkuId — null 행·skuId 무시, 같은 SKU 는 첫 행 우선")
    void indexBySkuId_firstWins() {
        ShopCatalogSkuEventPrice first = row(7L, FIXED, 1_000L, null);
        ShopCatalogSkuEventPrice second = row(7L, FIXED, 2_000L, null);
        ShopCatalogSkuEventPrice noSku = row(null, FIXED, 3_000L, null);

        Map<Long, ShopCatalogSkuEventPrice> map =
                ShopCatalogSkuEventPricing.indexBySkuId(Arrays.asList(first, null, second, noSku));

        assertEquals(1, map.size());
        assertEquals(first, map.get(7L));
        assertTrue(ShopCatalogSkuEventPricing.indexBySkuId(null).isEmpty());
        assertTrue(ShopCatalogSkuEventPricing.indexBySkuId(List.of()).isEmpty());
    }

    private static void assertMessage(
            String expected, String type, Long eventPriceMinor, Long discountValue, long regularPriceMinor) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ShopCatalogSkuEventPricing.validateAndCompute(type, eventPriceMinor, discountValue, regularPriceMinor));
        assertEquals(expected, ex.getMessage());
    }

    private static ShopCatalogSkuEventPrice row(Long skuId, String type, Long eventPriceMinor, Long discountValue) {
        ShopCatalogSkuEventPrice row = new ShopCatalogSkuEventPrice();
        row.setSkuId(skuId);
        row.setDiscountType(type);
        row.setEventPriceMinor(eventPriceMinor);
        row.setDiscountValue(discountValue);
        row.setStartDate(LocalDate.of(2026, 12, 1));
        row.setEndDate(LocalDate.of(2026, 12, 31));
        return row;
    }
}
