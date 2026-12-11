package com.coresolution.consultation.integration.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

/**
 * {@link NativeSocialTokenVerifier} — 공급자 응답(목)으로 앱·audience 검증.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
@DisplayName("NativeSocialTokenVerifier")
class NativeSocialTokenVerifierTest {

    private static final String OUR_GOOGLE_CLIENT = "our-web-client.apps.googleusercontent.com";
    private static final String OUR_KAKAO_APP_ID = "123456";

    private final RestTemplate restTemplate = mock(RestTemplate.class);

    private NativeSocialTokenVerifier verifier(String kakaoAppIds) {
        return new NativeSocialTokenVerifier(restTemplate, OUR_GOOGLE_CLIENT, "", kakaoAppIds);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void kakaoTokenInfo(Map<String, Object> body) {
        when(restTemplate.exchange(eq(NativeSocialTokenVerifier.KAKAO_ACCESS_TOKEN_INFO_URL), eq(HttpMethod.GET),
                any(HttpEntity.class), eq((Class) Map.class))).thenReturn(new ResponseEntity<>(body, HttpStatus.OK));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void googleTokenInfo(Map<String, Object> body) {
        when(restTemplate.exchange(startsWith(NativeSocialTokenVerifier.GOOGLE_TOKENINFO_URL), eq(HttpMethod.GET),
                any(HttpEntity.class), eq((Class) Map.class))).thenReturn(new ResponseEntity<>(body, HttpStatus.OK));
    }

    @Test
    @DisplayName("Kakao: app_id 가 허용 목록이면 회원번호 반환")
    void kakao_allowedAppId_ok() {
        kakaoTokenInfo(Map.of("id", 42L, "app_id", 123456L, "expires_in", 100));
        assertThat(verifier(OUR_KAKAO_APP_ID).verifyKakaoAccessToken("tok")).isEqualTo("42");
    }

    @Test
    @DisplayName("Kakao: 다른 앱 토큰(app_id 불일치) 거부")
    void kakao_otherApp_rejected() {
        kakaoTokenInfo(Map.of("id", 42L, "app_id", 999L));
        assertThatThrownBy(() -> verifier(OUR_KAKAO_APP_ID).verifyKakaoAccessToken("tok"))
                .isInstanceOf(NativeSocialTokenRejectedException.class)
                .hasMessageContaining("app_id_mismatch");
    }

    @Test
    @DisplayName("Kakao: 허용 app id 미설정이면 토큰 유효성만 확인(설정 전 단계)")
    void kakao_unconfigured_onlyValidity() {
        kakaoTokenInfo(Map.of("id", 42L, "app_id", 999L));
        assertThat(verifier("").verifyKakaoAccessToken("tok")).isEqualTo("42");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    @DisplayName("Kakao: 공급자가 401 이면 거부")
    void kakao_invalidToken_rejected() {
        when(restTemplate.exchange(eq(NativeSocialTokenVerifier.KAKAO_ACCESS_TOKEN_INFO_URL), eq(HttpMethod.GET),
                any(HttpEntity.class), eq((Class) Map.class)))
                .thenThrow(HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "x", null, null, null));
        assertThatThrownBy(() -> verifier(OUR_KAKAO_APP_ID).verifyKakaoAccessToken("tok"))
                .isInstanceOf(NativeSocialTokenRejectedException.class);
    }

    @Test
    @DisplayName("Google idToken: aud 가 우리 client id 면 claims 반환")
    void google_idToken_ourAud_ok() {
        googleTokenInfo(Map.of("aud", OUR_GOOGLE_CLIENT, "sub", "g-1", "email", "a@b.c"));
        assertThat(verifier("").verifyGoogleIdToken("idt")).containsEntry("sub", "g-1");
    }

    @Test
    @DisplayName("Google idToken: 다른 앱 aud 거부")
    void google_idToken_otherAud_rejected() {
        googleTokenInfo(Map.of("aud", "other.apps.googleusercontent.com", "sub", "g-1"));
        assertThatThrownBy(() -> verifier("").verifyGoogleIdToken("idt"))
                .isInstanceOf(NativeSocialTokenRejectedException.class)
                .hasMessageContaining("aud_mismatch");
    }

    @Test
    @DisplayName("Google accessToken: azp 로도 우리 client id 확인")
    void google_accessToken_azp_ok() {
        googleTokenInfo(Map.of("azp", OUR_GOOGLE_CLIENT, "sub", "g-2"));
        assertThat(verifier("").verifyGoogleAccessToken("at")).isEqualTo("g-2");
    }

    @Test
    @DisplayName("Google: 허용 client id 미설정이면 fail-closed")
    void google_unconfigured_failClosed() {
        googleTokenInfo(Map.of("aud", OUR_GOOGLE_CLIENT, "sub", "g-1"));
        NativeSocialTokenVerifier noConfig = new NativeSocialTokenVerifier(restTemplate, "", "", "");
        assertThatThrownBy(() -> noConfig.verifyGoogleIdToken("idt"))
                .isInstanceOf(NativeSocialTokenRejectedException.class)
                .hasMessageContaining("allowed_audience_not_configured");
    }
}
