package com.coresolution.consultation.dto.shop.admin;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 어드민 SKU 이벤트 가격 기간 응답.
 *
 * @param id 이벤트 가격 ID
 * @param eventPriceMinor 현재 정상가 기준 적용 이벤트가(원). 적용 불가면 저장값
 * @param startDate 시작일(포함)
 * @param endDate 종료일(포함)
 * @param updatedAt 수정 시각
 * @param discountType FIXED | RATE | AMOUNT
 * @param discountValue RATE 율(%) · AMOUNT 금액(원) · FIXED null
 * @param applicable 현재 정상가 기준 {@code 0 < 이벤트가 < 정상가} 이면 true (false 면 몰에서 정상가로 판매)
 * @author MindGarden
 * @since 2026-11-11
 */
public record ShopCatalogSkuEventPriceItem(
        Long id,
        long eventPriceMinor,
        LocalDate startDate,
        LocalDate endDate,
        LocalDateTime updatedAt,
        String discountType,
        Long discountValue,
        boolean applicable
) {
}
