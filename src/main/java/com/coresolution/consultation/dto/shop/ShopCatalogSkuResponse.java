package com.coresolution.consultation.dto.shop;

import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * PLP용 카탈로그 SKU 응답.
 *
 * @author MindGarden
 * @since 2026-05-14
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShopCatalogSkuResponse {

    private String skuCode;
    private String title;
    private String descriptionText;

    /** 판매 단가(원) — 활성·유효 이벤트가 있으면 이벤트가, 없으면 정상가. 장바구니·결제와 동일. */
    private long unitPriceMinor;

    /** 정상 판매가(원) — 몰 판매 정상가(요금 연결 시 패키지 최종 판매가). */
    private long listPriceMinor;

    /** 적용 이벤트가(원). 이벤트 미적용이면 null. */
    private Long eventPriceMinor;

    /** FIXED | RATE | AMOUNT. 이벤트 미적용이면 null. */
    private String eventDiscountType;

    /** RATE 율(%) · AMOUNT 금액(원) · FIXED null. 배지 표시용. */
    private Long eventDiscountValue;

    /** 적용 이벤트 종료일(포함). 이벤트 미적용이면 null. */
    private LocalDate eventEndDate;

    private String currency;
    /** CONSULTATION | ASSESSMENT */
    private String catalogCategory;

    /** PLP/PDP 대표 이미지 URL */
    private String thumbnailUrl;

    /** 결제 PAID 시 매핑 가산 회기수(양의 정수). */
    private int sessionCount;

    /** {@code SINGLE} | {@code PACKAGE} — 회기수 기반 구분. */
    private String packageType;

    /**
     * 분야 공통코드 값.
     * CONSULTATION 은 SPECIALTY, ASSESSMENT 는 ASSESSMENT_TYPE. 없으면 null.
     */
    private String fieldCode;

    /** 사용 기한(개월). 읽기 전용 표시값, 없으면 null(기한 없음). */
    private Integer validityMonths;
}
