package com.coresolution.consultation.constant;

/**
 * 상품 구성(몰 SKU 기반) 상수.
 *
 * @author MindGarden
 * @since 2026-10-12
 */
public final class ShopPackageCompositionConstants {

    private ShopPackageCompositionConstants() {
    }

    /** 레거시 구성 항목이 들어 있던 공통코드 extraData 키 */
    public static final String LEGACY_EXTRA_ITEMS_KEY = "items";

    /** 레거시 구성 항목이 가리키는 패키지 코드 키 */
    public static final String LEGACY_EXTRA_ITEM_CODE_KEY = "value";

    /** 레거시 구성 항목 분류 키 */
    public static final String LEGACY_EXTRA_ITEM_CATEGORY_KEY = "category";

    /** 레거시 구성 항목 분류 보조 키 */
    public static final String LEGACY_EXTRA_ITEM_CATALOG_CATEGORY_KEY = "catalogCategory";

    /** 공통코드 extraData — 최종 판매가 */
    public static final String EXTRA_PRICE_KEY = "price";

    /** 공통코드 extraData — 정가 합계 */
    public static final String EXTRA_ORIGINAL_PRICE_KEY = "originalPrice";

    /** 공통코드 extraData — 회기 합계 */
    public static final String EXTRA_SESSIONS_KEY = "sessions";

    /** 공통코드 extraData — 패키지(파생·레거시) 할인율 */
    public static final String EXTRA_DISCOUNT_RATE_KEY = "discountRate";

    /** 구성 항목 최소 수량 */
    public static final int MIN_QUANTITY = 1;

    /** 할인율 최소(%) */
    public static final int MIN_DISCOUNT_RATE = 0;

    /** 할인율 최대(%) — 100% 무료 방지 */
    public static final int MAX_DISCOUNT_RATE = 99;

    /** 퍼센트 분모 */
    public static final int PERCENT_FULL = 100;

    /** 실물·비상담 상품의 회기 스냅샷 */
    public static final int NON_SESSION_COUNT = 0;

    public static final String MSG_ITEMS_REQUIRED = "구성 항목을 하나 이상 담아 주십시오.";
    public static final String MSG_ITEM_NOT_FOUND = "구성에 담을 상품을 찾을 수 없습니다.";
    public static final String MSG_ITEM_INACTIVE = "판매 중지되었거나 삭제된 상품은 구성에 담을 수 없습니다.";
    public static final String MSG_ITEM_OFFER_SKU = "내담자 전용 상품은 구성에 담을 수 없습니다.";
    public static final String MSG_ITEM_SELF = "상품 자신은 구성에 담을 수 없습니다.";
    public static final String MSG_ITEM_NESTED = "이미 구성이 있는 상품은 다른 구성에 담을 수 없습니다.";
    public static final String MSG_ITEM_DUPLICATE = "같은 상품이 구성에 두 번 담겼습니다. 수량으로 조정해 주십시오.";
    public static final String MSG_QUANTITY_INVALID = "수량은 1 이상이어야 합니다.";
    public static final String MSG_DISCOUNT_RATE_INVALID = "할인율은 0 이상 99 이하 정수여야 합니다.";
    public static final String MSG_LEGACY_CLEAR_FAILED = "기존 구성 정보를 정리하지 못했습니다. 잠시 후 다시 시도해 주십시오.";
    public static final String MSG_EXTRA_SYNC_FAILED = "상품 가격 정보를 갱신하지 못했습니다. 잠시 후 다시 시도해 주십시오.";
}
