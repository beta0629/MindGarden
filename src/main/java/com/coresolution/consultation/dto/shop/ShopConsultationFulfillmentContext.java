package com.coresolution.consultation.dto.shop;

import lombok.Builder;
import lombok.Value;

/**
 * 상담 패키지 이행 훅 컨텍스트.
 *
 * @author MindGarden
 * @since 2026-05-19
 */
@Value
@Builder
public class ShopConsultationFulfillmentContext {

    String tenantId;
    String orderPublicId;
    Long clientUserId;
    String skuCode;
    /** SKU 에 연결된 패키지 공통코드 (없으면 null). 월 정액 판정용. */
    String sourcePackageCode;
    /**
     * 주문 라인 상품명 스냅샷({@code titleSnapshot}). Path B 매핑 packageName SSOT.
     */
    String titleSnapshot;
    long lineTotalMinor;
    /**
     * 주문 {@code cashDueMinor}. Path B INCOME/활성화 금액 SSOT (lineTotal 과 불일치 시 우선).
     */
    long cashDueMinor;
    /** ERP confirm-payment 대상 매핑 (없으면 consultantUserId 로 새 회기권 생성) */
    Long mappingId;
    /**
     * 결제 전 매핑이 없을 때 이행이 새 회기권을 붙일 상담사.
     * mappingId 가 있으면 참고용이며 필수는 아니다.
     */
    Long consultantUserId;
    /** 매핑 total/remaining 가산 회기수(회기수×수량). */
    int sessionsToGrant;
}
