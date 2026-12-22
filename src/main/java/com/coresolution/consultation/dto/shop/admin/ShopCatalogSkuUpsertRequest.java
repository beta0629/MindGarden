package com.coresolution.consultation.dto.shop.admin;

import com.coresolution.consultation.constant.ShopSessionCountConstants;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 어드민 SKU 생성·수정 요청.
 * <p>신규 생성 시 {@code skuCode} 생략 가능(서버 자동 발급). 수정 시 skuCode는 변경되지 않습니다.</p>
 * <p>이벤트 단가·기간은 {@code /event-prices} API 로 관리한다.</p>
 * <p>{@code sessionCount} 카테고리별 최소값(검사 0·상담 1)은 서비스
 * {@link ShopSessionCountConstants#requireValidSessionCount} 가 SSOT 로 검증한다.</p>
 * <p>{@code fieldCode} — CONSULTATION 은 SPECIALTY 필수, ASSESSMENT 는 ASSESSMENT_TYPE 선택(blank 허용).</p>
 *
 * @author MindGarden
 * @since 2026-05-19
 */
public record ShopCatalogSkuUpsertRequest(
        @Size(max = 64) String skuCode,
        @NotBlank @Size(max = 200) String title,
        @Size(max = 4000) String descriptionText,
        @NotNull @Min(0) Long unitPriceMinor,
        @Size(min = 3, max = 3) String currency,
        @Size(max = 32) String catalogCategory,
        @Size(max = 512) String thumbnailUrl,
        boolean catalogVisible,
        boolean active,
        @PositiveOrZero int sortOrder,
        @NotNull @Min(ShopSessionCountConstants.MIN_ASSESSMENT_SESSION_COUNT) Integer sessionCount,
        @Size(max = 50) String fieldCode,
        Long consultantId,
        boolean eventOnly,
        Integer sessionMinutes
) {
}
