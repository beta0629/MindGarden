package com.coresolution.consultation.dto.shop;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 장바구니 라인 응답 (서버 가격).
 *
 * @author MindGarden
 * @since 2026-05-14
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShopCartLineResponse {

    private String skuCode;
    private String title;
    private int quantity;

    /** 판매 단가(원) — 활성·유효 이벤트가 있으면 이벤트가. 결제 라인 단가와 동일. */
    private long unitPriceMinor;
    private long lineTotalMinor;

    /** 정상 판매가(원). */
    private long listPriceMinor;

    /** 적용 이벤트가(원). 미적용이면 null. */
    private Long eventPriceMinor;

    /** FIXED | RATE | AMOUNT. 미적용이면 null. */
    private String eventDiscountType;

    /** RATE 율(%) · AMOUNT 금액(원) · FIXED null. */
    private Long eventDiscountValue;

    /** SKU 회기수(라인 노출용). */
    private int sessionCount;

    /** {@code SINGLE} | {@code PACKAGE} */
    private String packageType;
}
