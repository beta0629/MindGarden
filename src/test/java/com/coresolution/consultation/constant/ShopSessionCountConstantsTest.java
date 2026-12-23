package com.coresolution.consultation.constant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link ShopSessionCountConstants} 단위 검증.
 *
 * @author MindGarden
 * @since 2026-09-17
 */
@DisplayName("ShopSessionCountConstants")
class ShopSessionCountConstantsTest {

    @Test
    @DisplayName("resolvePackageType — 1=SINGLE, 2+=PACKAGE")
    void resolvePackageType() {
        assertEquals(ShopSessionCountConstants.PACKAGE_TYPE_SINGLE, ShopSessionCountConstants.resolvePackageType(1));
        assertEquals(ShopSessionCountConstants.PACKAGE_TYPE_PACKAGE, ShopSessionCountConstants.resolvePackageType(2));
        assertEquals(ShopSessionCountConstants.PACKAGE_TYPE_PACKAGE, ShopSessionCountConstants.resolvePackageType(10));
    }

    @Test
    @DisplayName("isSingleSession")
    void isSingleSession() {
        assertTrue(ShopSessionCountConstants.isSingleSession(1));
        assertFalse(ShopSessionCountConstants.isSingleSession(3));
    }

    @Test
    @DisplayName("resolveSessionsToGrant — 회기수×수량")
    void resolveSessionsToGrant() {
        assertEquals(10, ShopSessionCountConstants.resolveSessionsToGrant(5, 2));
        assertEquals(1, ShopSessionCountConstants.resolveSessionsToGrant(1, 1));
    }

    @Test
    @DisplayName("resolveSessionsToGrant — 잘못된 인자 거부")
    void resolveSessionsToGrant_rejectsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> ShopSessionCountConstants.resolveSessionsToGrant(0, 1));
        assertThrows(IllegalArgumentException.class, () -> ShopSessionCountConstants.resolveSessionsToGrant(1, 0));
    }

    @Test
    @DisplayName("resolveSessionsToGrantAllowingZero — 검사 0 은 0 (가짜 1 없음)")
    void resolveSessionsToGrantAllowingZero() {
        assertEquals(0, ShopSessionCountConstants.resolveSessionsToGrantAllowingZero(0, 3));
        assertEquals(6, ShopSessionCountConstants.resolveSessionsToGrantAllowingZero(2, 3));
        assertThrows(IllegalArgumentException.class,
                () -> ShopSessionCountConstants.resolveSessionsToGrantAllowingZero(-1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> ShopSessionCountConstants.resolveSessionsToGrantAllowingZero(0, 0));
    }

    @Test
    @DisplayName("카테고리별 최소 회기 — ASSESSMENT 0, CONSULTATION·미지정 1")
    void minSessionCountFor() {
        assertEquals(0, ShopSessionCountConstants.minSessionCountFor(ShopCatalogCategory.ASSESSMENT));
        assertEquals(0, ShopSessionCountConstants.minSessionCountFor(" assessment "));
        assertEquals(1, ShopSessionCountConstants.minSessionCountFor(ShopCatalogCategory.CONSULTATION));
        assertEquals(1, ShopSessionCountConstants.minSessionCountFor(null));
    }

    @Test
    @DisplayName("requireValidSessionCount — 검사 0 허용, 상담 0·음수·null 거부")
    void requireValidSessionCount() {
        assertEquals(0, ShopSessionCountConstants.requireValidSessionCount(ShopCatalogCategory.ASSESSMENT, 0));
        assertEquals(1, ShopSessionCountConstants.requireValidSessionCount(ShopCatalogCategory.CONSULTATION, 1));

        IllegalArgumentException consultationZero = assertThrows(IllegalArgumentException.class,
                () -> ShopSessionCountConstants.requireValidSessionCount(ShopCatalogCategory.CONSULTATION, 0));
        assertEquals(ShopSessionCountConstants.MSG_SESSION_COUNT_REQUIRED, consultationZero.getMessage());

        IllegalArgumentException assessmentNegative = assertThrows(IllegalArgumentException.class,
                () -> ShopSessionCountConstants.requireValidSessionCount(ShopCatalogCategory.ASSESSMENT, -1));
        assertEquals(ShopSessionCountConstants.MSG_ASSESSMENT_SESSION_COUNT_REQUIRED,
                assessmentNegative.getMessage());

        assertThrows(IllegalArgumentException.class,
                () -> ShopSessionCountConstants.requireValidSessionCount(ShopCatalogCategory.ASSESSMENT, null));
    }

    @Test
    @DisplayName("resolveStoredSessionCount — 0 은 0 유지, null·음수만 카테고리 기본값")
    void resolveStoredSessionCount() {
        assertEquals(0, ShopSessionCountConstants.resolveStoredSessionCount(ShopCatalogCategory.ASSESSMENT, 0));
        assertEquals(0, ShopSessionCountConstants.resolveStoredSessionCount(ShopCatalogCategory.CONSULTATION, 0));
        assertEquals(0, ShopSessionCountConstants.resolveStoredSessionCount(ShopCatalogCategory.ASSESSMENT, null));
        assertEquals(1, ShopSessionCountConstants.resolveStoredSessionCount(ShopCatalogCategory.CONSULTATION, null));
        assertEquals(1, ShopSessionCountConstants.resolveStoredSessionCount(null, -2));
        assertEquals(4, ShopSessionCountConstants.resolveStoredSessionCount(ShopCatalogCategory.CONSULTATION, 4));
    }
}
