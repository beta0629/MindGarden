package com.coresolution.consultation.constant;

/**
 * 샵 카탈로그 회기수·단회기/패키지 구분 상수.
 *
 * <p>매직 넘버 분산 금지 — 회기수 임계·패키지 유형은 이 클래스만 사용한다.</p>
 *
 * <p>카테고리별 최소 회기수:</p>
 * <ul>
 *   <li>{@link ShopCatalogCategory#ASSESSMENT} — {@link #MIN_ASSESSMENT_SESSION_COUNT}(0). 회기 없는 검사 상품.</li>
 *   <li>{@link ShopCatalogCategory#CONSULTATION}·미지정 — {@link #MIN_CONSULTATION_SESSION_COUNT}(1).</li>
 * </ul>
 * <p>저장값 0 을 1 로 올리지 않는다. 상담 상품의 0 은 검증·판매·가산 단계에서 거부한다.</p>
 *
 * @author MindGarden
 * @since 2026-09-17
 */
public final class ShopSessionCountConstants {

    /** 회기수 최소값(양의 정수) — 상담(CONSULTATION) 기준. */
    public static final int MIN_SESSION_COUNT = 1;

    /** 상담 상품 최소 회기수. */
    public static final int MIN_CONSULTATION_SESSION_COUNT = MIN_SESSION_COUNT;

    /** 심리 검사 상품 최소 회기수 — 회기 없는 검사는 0. */
    public static final int MIN_ASSESSMENT_SESSION_COUNT = 0;

    /** 주문 수량 최소값. */
    public static final int MIN_QUANTITY = 1;

    /**
     * 단회기 판정 임계값.
     * <p>{@code sessionCount == SINGLE_SESSION_COUNT} → 단회기, {@code >} → 패키지.</p>
     */
    public static final int SINGLE_SESSION_COUNT = 1;

    /** 패키지 유형 코드 — 단회기. */
    public static final String PACKAGE_TYPE_SINGLE = "SINGLE";

    /** 패키지 유형 코드 — 다회기 패키지. */
    public static final String PACKAGE_TYPE_PACKAGE = "PACKAGE";

    /** 상담 상품 회기수 검증 실패. */
    public static final String MSG_SESSION_COUNT_REQUIRED = "회기수는 1 이상의 양의 정수여야 합니다.";

    /** 심리 검사 상품 회기수 검증 실패. */
    public static final String MSG_ASSESSMENT_SESSION_COUNT_REQUIRED = "심리 검사 회기수는 0 이상의 정수여야 합니다.";

    /** 수량 검증 실패. */
    public static final String MSG_QUANTITY_REQUIRED = "수량은 1 이상이어야 합니다.";

    /** 회기수 합산 오버플로. */
    public static final String MSG_SESSION_COUNT_OVERFLOW = "회기수 합산 결과가 허용 범위를 초과합니다.";

    private ShopSessionCountConstants() {
    }

    /**
     * 회기수로 단회기/패키지 유형을 판정한다.
     *
     * @param sessionCount 회기수
     * @return {@link #PACKAGE_TYPE_SINGLE} 또는 {@link #PACKAGE_TYPE_PACKAGE}
     */
    public static String resolvePackageType(int sessionCount) {
        if (sessionCount <= SINGLE_SESSION_COUNT) {
            return PACKAGE_TYPE_SINGLE;
        }
        return PACKAGE_TYPE_PACKAGE;
    }

    /**
     * 단회기 여부.
     *
     * @param sessionCount 회기수
     * @return 단회기이면 true
     */
    public static boolean isSingleSession(int sessionCount) {
        return sessionCount == SINGLE_SESSION_COUNT;
    }

    /**
     * 심리 검사 카테고리 여부 (대소문자·공백 무시).
     *
     * @param catalogCategory 카탈로그 카테고리
     * @return ASSESSMENT 이면 true
     */
    public static boolean isAssessmentCategory(String catalogCategory) {
        return catalogCategory != null
                && ShopCatalogCategory.ASSESSMENT.equalsIgnoreCase(catalogCategory.trim());
    }

    /**
     * 카테고리별 최소 회기수. 미지정·알 수 없는 카테고리는 상담 기준(보수적).
     *
     * @param catalogCategory 카탈로그 카테고리
     * @return ASSESSMENT 이면 0, 그 외 1
     */
    public static int minSessionCountFor(String catalogCategory) {
        return isAssessmentCategory(catalogCategory)
                ? MIN_ASSESSMENT_SESSION_COUNT
                : MIN_CONSULTATION_SESSION_COUNT;
    }

    /**
     * 저장값이 없을 때 쓰는 기본 회기수.
     *
     * @param catalogCategory 카탈로그 카테고리
     * @return ASSESSMENT 이면 0, 그 외 1
     */
    public static int defaultSessionCountFor(String catalogCategory) {
        return minSessionCountFor(catalogCategory);
    }

    /**
     * 카테고리 기준 회기수 유효 여부.
     *
     * @param catalogCategory 카탈로그 카테고리
     * @param sessionCount 회기수
     * @return 유효하면 true (null 은 false)
     */
    public static boolean isValidSessionCount(String catalogCategory, Integer sessionCount) {
        return sessionCount != null && sessionCount >= minSessionCountFor(catalogCategory);
    }

    /**
     * 카테고리 기준 회기수를 검증한다 (어드민 저장 SSOT).
     *
     * @param catalogCategory 카탈로그 카테고리
     * @param sessionCount 요청 회기수
     * @return 검증된 회기수
     * @throws IllegalArgumentException null 이거나 카테고리 최소값 미만일 때
     */
    public static int requireValidSessionCount(String catalogCategory, Integer sessionCount) {
        if (!isValidSessionCount(catalogCategory, sessionCount)) {
            throw new IllegalArgumentException(isAssessmentCategory(catalogCategory)
                    ? MSG_ASSESSMENT_SESSION_COUNT_REQUIRED
                    : MSG_SESSION_COUNT_REQUIRED);
        }
        return sessionCount;
    }

    /**
     * 저장된 회기수(SKU·스냅샷)를 읽는다. 0 은 0 그대로, null·음수만 카테고리 기본값.
     *
     * @param catalogCategory 카탈로그 카테고리
     * @param storedSessionCount 저장된 회기수
     * @return 회기수 (0 이상)
     */
    public static int resolveStoredSessionCount(String catalogCategory, Integer storedSessionCount) {
        if (storedSessionCount != null && storedSessionCount >= MIN_ASSESSMENT_SESSION_COUNT) {
            return storedSessionCount;
        }
        return defaultSessionCountFor(catalogCategory);
    }

    /**
     * 라인 수량까지 반영한 매핑 가산 회기수를 계산한다 (상담 가산 전용).
     *
     * @param sessionCountPerUnit SKU 회기수(양의 정수)
     * @param quantity 주문 수량(양의 정수)
     * @return 가산할 총 회기수
     * @throws IllegalArgumentException 인자가 유효하지 않거나 곱셈 오버플로
     */
    public static int resolveSessionsToGrant(int sessionCountPerUnit, int quantity) {
        if (sessionCountPerUnit < MIN_CONSULTATION_SESSION_COUNT) {
            throw new IllegalArgumentException(MSG_SESSION_COUNT_REQUIRED);
        }
        return multiplyByQuantity(sessionCountPerUnit, quantity);
    }

    /**
     * 회기 0 라인(심리 검사 등)을 포함한 총 회기수. 0 은 0 으로 반환하며 1 로 올리지 않는다.
     *
     * @param sessionCountPerUnit 라인 단위 회기수(0 이상)
     * @param quantity 주문 수량(양의 정수)
     * @return 총 회기수 (0 이상)
     * @throws IllegalArgumentException 회기수 음수·수량 0 이하·오버플로
     */
    public static int resolveSessionsToGrantAllowingZero(int sessionCountPerUnit, int quantity) {
        if (sessionCountPerUnit < MIN_ASSESSMENT_SESSION_COUNT) {
            throw new IllegalArgumentException(MSG_ASSESSMENT_SESSION_COUNT_REQUIRED);
        }
        return multiplyByQuantity(sessionCountPerUnit, quantity);
    }

    private static int multiplyByQuantity(int sessionCountPerUnit, int quantity) {
        if (quantity < MIN_QUANTITY) {
            throw new IllegalArgumentException(MSG_QUANTITY_REQUIRED);
        }
        try {
            return Math.multiplyExact(sessionCountPerUnit, quantity);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException(MSG_SESSION_COUNT_OVERFLOW, ex);
        }
    }
}
