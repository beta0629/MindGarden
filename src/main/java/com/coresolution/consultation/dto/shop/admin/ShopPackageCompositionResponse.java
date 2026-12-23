package com.coresolution.consultation.dto.shop.admin;

import java.util.List;

/**
 * 상품 구성 조회 응답. 합계는 스냅샷 기준이며 자동 재계산하지 않는다.
 *
 * @param packageCode 패키지 코드
 * @param items 구성 항목
 * @param totalPriceMinor 정가 합계(원) — Σ(단가×수량), 하위 호환
 * @param totalSessions 합계 회기
 * @param priceChanged 항목 중 하나라도 현재가가 바뀌었으면 true
 * @param legacy 레거시 구성(extraData.items)이 남아 있으면 true. 다음 저장 때 비운다
 * @param legacyItemCount 레거시 항목 수
 * @param listPriceTotal 정가 합계(원). {@code totalPriceMinor} 와 동일
 * @param finalPrice 할인 적용 최종 판매가(원)
 * @param derivedDiscountRate 파생·유지 총 할인율(0~99)
 * @param usesItemDiscount 항목 할인율 중 하나라도 &gt; 0
 * @author MindGarden
 * @since 2026-10-12
 */
public record ShopPackageCompositionResponse(
        String packageCode,
        List<ShopPackageCompositionItemView> items,
        long totalPriceMinor,
        int totalSessions,
        boolean priceChanged,
        boolean legacy,
        int legacyItemCount,
        long listPriceTotal,
        long finalPrice,
        int derivedDiscountRate,
        boolean usesItemDiscount) {
}
