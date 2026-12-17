package com.coresolution.consultation.controller;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import com.coresolution.core.security.OAuthStateSigner;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * OAuth2 state 복합 문자열(서명된 base64url 테넌트 접두 + nonce) 파싱 회귀 방지.
 *
 * @author CoreSolution
 * @since 2026-04-09
 */
class OAuth2ControllerOAuthStateTest {

    private static final String SECRET = "unit-test-jwt-secret-for-oauth-state-minimum-32-chars";
    private final OAuthStateSigner signer = new OAuthStateSigner(SECRET);

    @Test
    @DisplayName("서명 state 왕복: tenantId·nonce 복원, tampered=false")
    void parseComposite_signedRoundTrip() {
        String tenant = "tenant-abc-9";
        String state = signer.mint(tenant);
        OAuth2Controller.OAuthCompositeState p = OAuth2Controller.parseCompositeOAuthState(state, signer);
        Assertions.assertEquals(tenant, p.tenantId);
        Assertions.assertEquals(state.split("\\.")[1], p.nonceOrFull);
        Assertions.assertFalse(p.tampered);
    }

    @Test
    @DisplayName("앞뒤 공백은 정규화 후 검증")
    void parseComposite_trimAndNormalize() {
        String state = " " + signer.mint("t1") + " ";
        OAuth2Controller.OAuthCompositeState p = OAuth2Controller.parseCompositeOAuthState(state, signer);
        Assertions.assertEquals("t1", p.tenantId);
    }

    @Test
    @DisplayName("단일 nonce state 는 tenant 없음, tampered=false")
    void parseComposite_noDot_returnsNullTenant() {
        String onlyNonce = UUID.randomUUID().toString();
        OAuth2Controller.OAuthCompositeState p =
                OAuth2Controller.parseCompositeOAuthState(onlyNonce, signer);
        Assertions.assertNull(p.tenantId);
        Assertions.assertEquals(onlyNonce, p.nonceOrFull);
        Assertions.assertFalse(p.tampered);
    }

    @Test
    @DisplayName("위변조: 서명 state 의 tenant 구간을 다른 테넌트로 바꾸면 tampered, tenant 미사용")
    void parseComposite_tenantSegmentSwapped_isTampered() {
        String state = signer.mint("tenant-a");
        String[] parts = state.split("\\.");
        String other = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("tenant-b".getBytes(StandardCharsets.UTF_8));
        String forged = other + "." + parts[1] + "." + parts[2] + "." + parts[3];
        OAuth2Controller.OAuthCompositeState p = OAuth2Controller.parseCompositeOAuthState(forged, signer);
        Assertions.assertNull(p.tenantId);
        Assertions.assertTrue(p.tampered);
    }

    @Test
    @DisplayName("구형식(서명 없는 base64url(tenant).nonce)은 tampered")
    void parseComposite_legacyUnsigned_isTampered() {
        String enc = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("tenant-x".getBytes(StandardCharsets.UTF_8));
        OAuth2Controller.OAuthCompositeState p =
                OAuth2Controller.parseCompositeOAuthState(enc + "." + UUID.randomUUID(), signer);
        Assertions.assertNull(p.tenantId);
        Assertions.assertTrue(p.tampered);
    }

    @Test
    @DisplayName("다른 키로 서명한 state 는 tampered")
    void parseComposite_otherKey_isTampered() {
        String state = new OAuthStateSigner(SECRET + "-other").mint("tenant-a");
        OAuth2Controller.OAuthCompositeState p = OAuth2Controller.parseCompositeOAuthState(state, signer);
        Assertions.assertNull(p.tenantId);
        Assertions.assertTrue(p.tampered);
    }
}
