package com.coresolution.consultation.dto.shop.admin;

import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 어드민 SKU 이벤트 가격 기간 생성·수정 요청.
 * <p>{@code discountType} 미전달(null·공백)은 FIXED(하위 호환). 유형별 필수 값은 서비스가 검증한다.</p>
 *
 * @param eventPriceMinor FIXED 고정 이벤트가(원). FIXED 면 필수·정상가보다 낮아야 함. RATE·AMOUNT 는 무시
 * @param startDate 시작일(포함)
 * @param endDate 종료일(포함)
 * @param discountType FIXED | RATE | AMOUNT (선택)
 * @param discountValue RATE: 할인율 1~99(%) · AMOUNT: 할인금액(원) · FIXED: 무시
 * @author MindGarden
 * @since 2026-11-11
 */
public record ShopCatalogSkuEventPriceUpsertRequest(
        @Min(0) Long eventPriceMinor,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        @Size(max = ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_MAX_LENGTH) String discountType,
        @Min(0) Long discountValue
) {
}
