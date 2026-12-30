package com.coresolution.consultation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 주문 라인 (결제 시점 스냅샷).
 *
 * @author MindGarden
 * @since 2026-05-14
 */
@Entity
@Table(name = "shop_client_order_lines")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShopClientOrderLine extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_order_id", nullable = false)
    private ShopClientOrder clientOrder;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku_id", nullable = false)
    private ShopCatalogSku sku;

    @Column(name = "sku_code_snapshot", nullable = false, length = 64)
    private String skuCodeSnapshot;

    @Column(name = "title_snapshot", nullable = false, length = 200)
    private String titleSnapshot;

    @Column(name = "unit_price_minor", nullable = false)
    private Long unitPriceMinor;

    /** 결제 시점 SKU 회기수 스냅샷(매핑 가산 SSOT). */
    @Column(name = "session_count_snapshot")
    private Integer sessionCountSnapshot;

    /** 주문 당시 유효기간(개월) 스냅샷. null = 기한 없음(현재 상품 값을 소급하지 않음). */
    @Column(name = "validity_months_snapshot")
    private Integer validityMonthsSnapshot;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "line_total_minor", nullable = false)
    private Long lineTotalMinor;

    /** 상담 패키지(CONSULTATION) ERP confirm-payment 연동용 매핑 ID (nullable) */
    @Column(name = "consultant_client_mapping_id")
    private Long consultantClientMappingId;

    /**
     * 결제 전 매핑을 만들지 않을 때 상담사만 보관한다.
     * 결제 완료 후 이행이 이 값으로 새 회기권을 만든다.
     */
    @Column(name = "consultant_user_id")
    private Long consultantUserId;
}
