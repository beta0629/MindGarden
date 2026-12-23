package com.coresolution.consultation.entity;

import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import java.time.LocalDate;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 카탈로그 SKU 이벤트 가격 기간(테넌트·SKU 스코프, soft-delete).
 *
 * @author MindGarden
 * @since 2026-11-11
 */
@Entity
@Table(name = "shop_catalog_sku_event_prices")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShopCatalogSkuEventPrice extends BaseEntity {

    @Column(name = "sku_id", nullable = false)
    private Long skuId;

    /**
     * FIXED: 고정 이벤트가. RATE·AMOUNT: 저장 시점 계산값(NOT NULL 충족) — 런타임은 정상가 기준 재계산.
     */
    @Column(name = "event_price_minor", nullable = false)
    private Long eventPriceMinor;

    /** FIXED | RATE | AMOUNT. null·공백은 FIXED 로 해석. */
    @Column(name = "discount_type", nullable = false, length = ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_MAX_LENGTH)
    @Builder.Default
    private String discountType = ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_FIXED;

    /** RATE: 할인율 1~99(%) · AMOUNT: 할인금액(원) · FIXED: null. */
    @Column(name = "discount_value")
    private Long discountValue;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;
}
