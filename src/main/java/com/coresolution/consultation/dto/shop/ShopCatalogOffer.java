package com.coresolution.consultation.dto.shop;

import com.coresolution.consultation.constant.ShopSessionCountConstants;
import com.coresolution.consultation.entity.ShopCatalogSku;

/**
 * 결제·카탈로그에 쓰는 판매 조건.
 * <p>요금 관리에 연결된 SKU는 상품명·단가·회기수를 패키지에서 읽고,
 * 연결이 없으면 SKU 저장값을 쓴다.</p>
 *
 * @param linked 패키지 요금 코드가 있으면 true
 * @param sellable 온라인 판매 가능 여부
 * @param title 노출 상품명
 * @param unitPriceMinor 단가(원)
 * @param sessionCount 회기수
 * @author MindGarden
 * @since 2026-09-24
 */
public record ShopCatalogOffer(
        boolean linked,
        boolean sellable,
        String title,
        long unitPriceMinor,
        int sessionCount
) {

    /**
     * 요금 관리에 연결되지 않은 SKU의 저장값.
     * <p>회기 0 은 0 그대로 둔다(검사). null·음수만 카테고리 기본값(검사 0·상담 1).
     * 상담 SKU 회기가 1 미만이면 판매 불가로 표시한다 — 가짜 1회기로 팔지 않는다.</p>
     *
     * @param sku 카탈로그 SKU
     * @return 오퍼 (가격 없음은 0)
     */
    public static ShopCatalogOffer unlinked(ShopCatalogSku sku) {
        if (sku == null) {
            return new ShopCatalogOffer(false, true, "", 0L, ShopSessionCountConstants.MIN_SESSION_COUNT);
        }
        String category = sku.getCatalogCategory();
        int sessions = ShopSessionCountConstants.resolveStoredSessionCount(category, sku.getSessionCount());
        boolean sellable = ShopSessionCountConstants.isValidSessionCount(category, sessions);
        long price = sku.getUnitPriceMinor() != null ? sku.getUnitPriceMinor() : 0L;
        String name = sku.getTitle() != null ? sku.getTitle() : "";
        return new ShopCatalogOffer(false, sellable, name, price, sessions);
    }
}
