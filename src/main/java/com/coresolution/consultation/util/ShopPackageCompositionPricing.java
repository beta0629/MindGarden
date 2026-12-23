package com.coresolution.consultation.util;

import com.coresolution.consultation.constant.ShopPackageCompositionConstants;
import java.util.List;

/**
 * 상품 구성(몰 SKU) 정가·항목 할인·레거시 패키지 전체 할인 계산.
 * FE {@code computeMallComposition} 과 동일 규칙(원 단위 {@code Math.floor}).
 *
 * @author MindGarden
 * @since 2026-12-22
 */
public final class ShopPackageCompositionPricing {

    private ShopPackageCompositionPricing() {
    }

    /**
     * 구성 한 줄 입력.
     *
     * @param unitPrice 단가(원, 음수면 0)
     * @param quantity 수량(1 미만이면 0 소계)
     * @param sessionCount 회기 스냅샷(음수면 0)
     * @param discountRate 항목 할인율 0~99
     */
    public record LineInput(long unitPrice, int quantity, int sessionCount, int discountRate) {
    }

    /**
     * 구성 한 줄 소계.
     *
     * @param listSubtotal 정가 소계
     * @param discountedSubtotal 항목 할인 적용 소계
     * @param discountRate 적용된 항목 할인율
     * @param sessions 회기 소계
     */
    public record LineResult(long listSubtotal, long discountedSubtotal, int discountRate, int sessions) {
    }

    /**
     * 구성 합계.
     *
     * @param listPriceTotal 정가 합계
     * @param finalPrice 최종 판매가
     * @param sessions 회기 합계
     * @param derivedDiscountRate 파생·유지 총 할인율(0~99)
     * @param usesItemDiscount 항목 할인율 중 하나라도 &gt; 0
     * @param discountAmount 할인 금액(정가합 − 최종가)
     */
    public record Totals(
            long listPriceTotal,
            long finalPrice,
            int sessions,
            int derivedDiscountRate,
            boolean usesItemDiscount,
            long discountAmount) {
    }

    /**
     * 항목 한 줄 소계. 단가·수량은 비음수로 자른다.
     *
     * @param unitPrice 단가(원)
     * @param quantity 수량
     * @param sessionCount 회기
     * @param discountRate 항목 할인율(이미 0~99로 검증된 값)
     * @return 정가·할인가 소계
     */
    public static LineResult line(long unitPrice, int quantity, int sessionCount, int discountRate) {
        long safeUnit = Math.max(0L, unitPrice);
        int safeQty = Math.max(0, quantity);
        int safeSessions = Math.max(0, sessionCount);
        int rate = clampRate(discountRate);
        long listSubtotal = safeUnit * (long) safeQty;
        long discounted = applyFloorDiscount(listSubtotal, rate);
        return new LineResult(listSubtotal, discounted, rate, safeSessions * safeQty);
    }

    /**
     * 구성 합계. 항목 할인이 하나라도 &gt; 0 이면 항목 할인가 합산,
     * 전부 0 이면 레거시 패키지 전체 {@code packageDiscountRate} 적용.
     *
     * @param lines 구성 항목
     * @param packageDiscountRate 레거시 패키지 전체 할인율(0~99)
     * @return 합계
     */
    public static Totals compute(List<LineInput> lines, int packageDiscountRate) {
        List<LineInput> list = lines != null ? lines : List.of();
        long listTotal = 0L;
        long itemDiscountedTotal = 0L;
        int sessions = 0;
        boolean usesItemDiscount = false;
        for (LineInput in : list) {
            if (in == null) {
                continue;
            }
            LineResult row = line(in.unitPrice(), in.quantity(), in.sessionCount(), in.discountRate());
            listTotal += row.listSubtotal();
            itemDiscountedTotal += row.discountedSubtotal();
            sessions += row.sessions();
            if (row.discountRate() > ShopPackageCompositionConstants.MIN_DISCOUNT_RATE) {
                usesItemDiscount = true;
            }
        }
        int packageRate = clampRate(packageDiscountRate);
        long finalPrice;
        int derivedRate;
        if (usesItemDiscount) {
            finalPrice = itemDiscountedTotal;
            derivedRate = deriveRate(listTotal, finalPrice);
        } else {
            finalPrice = applyFloorDiscount(listTotal, packageRate);
            derivedRate = packageRate;
        }
        return new Totals(
                listTotal,
                finalPrice,
                sessions,
                derivedRate,
                usesItemDiscount,
                listTotal - finalPrice);
    }

    /**
     * 원 단위 버림 할인. {@code Math.floor(list * (100 - rate) / 100)}.
     *
     * @param listPrice 정가
     * @param rate 할인율 0~99
     * @return 할인가
     */
    public static long applyFloorDiscount(long listPrice, int rate) {
        long safe = Math.max(0L, listPrice);
        int r = clampRate(rate);
        return (long) Math.floor(safe * (ShopPackageCompositionConstants.PERCENT_FULL - r)
                / (double) ShopPackageCompositionConstants.PERCENT_FULL);
    }

    /**
     * 정가·최종가에서 총 할인율(%)을 반올림해 0~99로 자른다.
     *
     * @param listPriceTotal 정가 합
     * @param finalPrice 최종가
     * @return 0~99
     */
    public static int deriveRate(long listPriceTotal, long finalPrice) {
        if (listPriceTotal <= 0L) {
            return ShopPackageCompositionConstants.MIN_DISCOUNT_RATE;
        }
        double raw = (1.0d - ((double) finalPrice / (double) listPriceTotal))
                * ShopPackageCompositionConstants.PERCENT_FULL;
        return clampRate((int) Math.round(raw));
    }

    /**
     * 할인율을 0~99로 자른다(계산용). API 저장 검증은 서비스에서 거부한다.
     *
     * @param rate 원본
     * @return 0~99
     */
    public static int clampRate(int rate) {
        if (rate < ShopPackageCompositionConstants.MIN_DISCOUNT_RATE) {
            return ShopPackageCompositionConstants.MIN_DISCOUNT_RATE;
        }
        if (rate > ShopPackageCompositionConstants.MAX_DISCOUNT_RATE) {
            return ShopPackageCompositionConstants.MAX_DISCOUNT_RATE;
        }
        return rate;
    }
}
