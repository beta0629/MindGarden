package com.coresolution.consultation.util;

import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * SKU 이벤트 가격(FIXED·RATE·AMOUNT) 계산 단일 규칙.
 * <p>정상가는 몰 판매 정상가({@code ShopCatalogOffer.unitPriceMinor()}, 패키지 최종 판매가).
 * RATE 는 {@link ShopPackageCompositionPricing#applyFloorDiscount} 와 같은 원 단위 버림.
 * 등록·수정은 {@link #validateAndCompute} 로 거절하고, 조회·결제는 {@link #resolveApplied} 가
 * 결과가 0 이하 또는 정상가 이상이면 이벤트 미적용(정상가)으로 돌려준다.
 * FE {@code frontend/src/utils/shopCatalogEventPricing.js} 와 동일 규칙.</p>
 *
 * @author MindGarden
 * @since 2026-12-23
 */
public final class ShopCatalogSkuEventPricing {

    private ShopCatalogSkuEventPricing() {
    }

    /**
     * 정상가 대비 적용 가능한 활성 이벤트.
     *
     * @param regularPriceMinor 정상가(원)
     * @param eventPriceMinor 적용 이벤트가(원)
     * @param discountType FIXED | RATE | AMOUNT
     * @param discountValue RATE 율(%) · AMOUNT 금액(원) · FIXED null
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     */
    public record AppliedEventPrice(
            long regularPriceMinor,
            long eventPriceMinor,
            String discountType,
            Long discountValue,
            LocalDate startDate,
            LocalDate endDate) {
    }

    /**
     * 할인 유형 정규화. null·공백은 FIXED(하위 호환), 그 외는 대문자 trim.
     *
     * @param rawType 원본 유형
     * @return 정규화 유형 (지원 여부는 {@link #isSupportedType})
     */
    public static String normalizeType(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            return ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED;
        }
        return rawType.trim().toUpperCase(Locale.ENGLISH);
    }

    /**
     * @param normalizedType {@link #normalizeType} 결과
     * @return FIXED·RATE·AMOUNT 이면 true
     */
    public static boolean isSupportedType(String normalizedType) {
        return ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED.equals(normalizedType)
                || ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE.equals(normalizedType)
                || ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_AMOUNT.equals(normalizedType);
    }

    /**
     * 유형별 이벤트가 원시 계산(정상가 범위 가드 없음).
     *
     * @param rawType 할인 유형
     * @param eventPriceMinor FIXED 고정가
     * @param discountValue RATE 율 · AMOUNT 금액
     * @param regularPriceMinor 정상가
     * @return 계산값. 유형·값이 형식상 올바르지 않으면 null
     */
    public static Long computeRaw(String rawType, Long eventPriceMinor, Long discountValue, long regularPriceMinor) {
        String type = normalizeType(rawType);
        if (ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED.equals(type)) {
            return eventPriceMinor;
        }
        if (ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE.equals(type)) {
            if (!isValidRate(discountValue)) {
                return null;
            }
            return ShopPackageCompositionPricing.applyFloorDiscount(
                    regularPriceMinor, discountValue.intValue());
        }
        if (ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_AMOUNT.equals(type)) {
            if (discountValue == null || discountValue < ShopCatalogSkuEventPriceConstants.AMOUNT_MIN_MINOR) {
                return null;
            }
            return regularPriceMinor - discountValue;
        }
        return null;
    }

    /**
     * 등록·수정 검증 후 저장할 이벤트가를 계산한다.
     *
     * @param rawType 할인 유형 (null·공백 FIXED)
     * @param eventPriceMinor FIXED 고정가
     * @param discountValue RATE 율 · AMOUNT 금액
     * @param regularPriceMinor 정상가
     * @return 저장할 이벤트가 ({@code 0 < 결과 < 정상가})
     * @throws IllegalArgumentException 유형·값·결과가 올바르지 않을 때 (한국어 메시지)
     */
    public static long validateAndCompute(
            String rawType, Long eventPriceMinor, Long discountValue, long regularPriceMinor) {
        String type = normalizeType(rawType);
        if (!isSupportedType(type)) {
            throw new IllegalArgumentException(ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_INVALID_MESSAGE);
        }
        if (ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED.equals(type)) {
            if (eventPriceMinor == null) {
                throw new IllegalArgumentException(ShopCatalogSkuEventPriceConstants.FIXED_PRICE_REQUIRED_MESSAGE);
            }
            if (eventPriceMinor >= regularPriceMinor) {
                throw new IllegalArgumentException(ShopCatalogSkuConstants.EVENT_PRICE_MUST_BE_LESS_THAN_PRICE_MESSAGE);
            }
        } else if (ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE.equals(type)) {
            if (!isValidRate(discountValue)) {
                throw new IllegalArgumentException(ShopCatalogSkuEventPriceConstants.RATE_INVALID_MESSAGE);
            }
        } else if (discountValue == null || discountValue < ShopCatalogSkuEventPriceConstants.AMOUNT_MIN_MINOR) {
            throw new IllegalArgumentException(ShopCatalogSkuEventPriceConstants.AMOUNT_INVALID_MESSAGE);
        }
        Long computed = computeRaw(type, eventPriceMinor, discountValue, regularPriceMinor);
        if (!isWithinRegular(computed, regularPriceMinor)) {
            throw new IllegalArgumentException(ShopCatalogSkuEventPriceConstants.FINAL_PRICE_INVALID_MESSAGE);
        }
        return computed;
    }

    /**
     * 런타임(조회·장바구니·결제) 적용 이벤트. 안전 가드에 걸리면 null(정상가).
     *
     * @param row 오늘 활성 이벤트 행 (없으면 null)
     * @param regularPriceMinor 정상가
     * @return 적용 이벤트 또는 null
     */
    public static AppliedEventPrice resolveApplied(ShopCatalogSkuEventPrice row, long regularPriceMinor) {
        if (row == null) {
            return null;
        }
        String type = normalizeType(row.getDiscountType());
        if (!isSupportedType(type)) {
            return null;
        }
        Long computed = computeRaw(type, row.getEventPriceMinor(), row.getDiscountValue(), regularPriceMinor);
        if (!isWithinRegular(computed, regularPriceMinor)) {
            return null;
        }
        Long value = ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED.equals(type) ? null : row.getDiscountValue();
        return new AppliedEventPrice(
                regularPriceMinor, computed, type, value, row.getStartDate(), row.getEndDate());
    }

    /**
     * @param applied 적용 이벤트 (null 허용)
     * @param regularPriceMinor 정상가
     * @return 판매 단가 — 이벤트가 또는 정상가
     */
    public static long unitPriceMinor(AppliedEventPrice applied, long regularPriceMinor) {
        return applied != null ? applied.eventPriceMinor() : regularPriceMinor;
    }

    /**
     * 이벤트 전용 SKU 는 적용 이벤트가 있어야만 몰 노출·담기·결제 가능.
     *
     * @param sku 카탈로그 SKU
     * @param applied 적용 이벤트 (null 허용)
     * @return 판매 가능하면 true
     */
    public static boolean isPurchasable(ShopCatalogSku sku, AppliedEventPrice applied) {
        return sku == null || !Boolean.TRUE.equals(sku.getEventOnly()) || applied != null;
    }

    /**
     * 활성 이벤트 행을 SKU id 로 묶는다. 같은 SKU 는 기간 비겹침 규칙상 1건이며 첫 행 우선.
     *
     * @param rows 활성 행
     * @return skuId → 행
     */
    public static Map<Long, ShopCatalogSkuEventPrice> indexBySkuId(List<ShopCatalogSkuEventPrice> rows) {
        Map<Long, ShopCatalogSkuEventPrice> map = new HashMap<>();
        if (rows == null) {
            return map;
        }
        for (ShopCatalogSkuEventPrice row : rows) {
            if (row != null && row.getSkuId() != null) {
                map.putIfAbsent(row.getSkuId(), row);
            }
        }
        return map;
    }

    private static boolean isValidRate(Long rate) {
        return rate != null
                && rate >= ShopCatalogSkuEventPriceConstants.RATE_MIN_PERCENT
                && rate <= ShopCatalogSkuEventPriceConstants.RATE_MAX_PERCENT;
    }

    private static boolean isWithinRegular(Long computed, long regularPriceMinor) {
        return computed != null && computed > 0L && computed < regularPriceMinor;
    }
}
