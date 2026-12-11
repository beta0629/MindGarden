package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import com.coresolution.consultation.constant.oauth.OAuth2UserFacingMessages;
import com.coresolution.consultation.dto.OAuthExistingUserResolution;
import com.coresolution.consultation.dto.SocialUserInfo;
import com.coresolution.consultation.integration.oauth.NativeSocialTokenRejectedException;
import com.coresolution.consultation.integration.oauth.NativeSocialTokenVerifier;
import com.coresolution.consultation.service.OAuth2FactoryService;
import com.coresolution.consultation.service.impl.GoogleOAuth2ServiceImpl;
import com.coresolution.consultation.service.impl.KakaoOAuth2ServiceImpl;
import com.coresolution.consultation.util.SocialSignupVerifiedIdentity;
import com.coresolution.core.context.TenantContextHolder;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * POST /api/v1/auth/social-login — 다른 앱에 발급된 토큰은 사용자 조회·로그인 전에 거부한다.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("OAuth2Controller /social-login — 네이티브 토큰 앱·audience 검증")
class OAuth2ControllerNativeSocialLoginVerifyTest {

    @Mock private OAuth2FactoryService oauth2FactoryService;
    @Mock private NativeSocialTokenVerifier nativeSocialTokenVerifier;
    @Mock private com.coresolution.core.repository.TenantRepository tenantRepository;
    @Mock private org.springframework.core.env.Environment environment;

    @Spy
    private MeterRegistry meterRegistry = new SimpleMeterRegistry();

    @InjectMocks
    private OAuth2Controller controller;

    private ResponseEntity<Map<String, Object>> call(Map<String, Object> body) {
        return controller.socialLoginWithAccessToken(body, new MockHttpServletRequest(),
                new MockHttpServletResponse(), new MockHttpSession());
    }

    private static Map<String, Object> body(String provider, String accessToken, String idToken) {
        Map<String, Object> m = new HashMap<>();
        m.put("provider", provider);
        if (accessToken != null) {
            m.put("accessToken", accessToken);
        }
        if (idToken != null) {
            m.put("idToken", idToken);
        }
        return m;
    }

    private static void assertRejected(ResponseEntity<Map<String, Object>> res) {
        assertThat(res.getStatusCode().value()).isEqualTo(401);
        assertThat(res.getBody()).containsEntry("success", false)
                .containsEntry("message", OAuth2UserFacingMessages.MSG_NATIVE_SOCIAL_TOKEN_REJECTED);
    }

    @Test
    @DisplayName("Kakao: 다른 앱 토큰(app_id 불일치) → 401, 사용자 조회 미호출")
    void kakao_otherAppToken_rejectedBeforeUserLookup() {
        KakaoOAuth2ServiceImpl kakao = mock(KakaoOAuth2ServiceImpl.class);
        when(oauth2FactoryService.getOAuth2Service("KAKAO")).thenReturn(kakao);
        when(nativeSocialTokenVerifier.verifyKakaoAccessToken("other-app-token"))
                .thenThrow(new NativeSocialTokenRejectedException("KAKAO", "app_id_mismatch"));

        assertRejected(call(body("KAKAO", "other-app-token", null)));
        verify(kakao, never()).getUserInfo(anyString());
        verify(kakao, never()).resolveExistingUserForSocialLinkOrLogin(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Kakao: token_info 회원번호와 사용자 조회 회원번호가 다르면 401")
    void kakao_userIdMismatch_rejected() {
        KakaoOAuth2ServiceImpl kakao = mock(KakaoOAuth2ServiceImpl.class);
        when(oauth2FactoryService.getOAuth2Service("KAKAO")).thenReturn(kakao);
        when(nativeSocialTokenVerifier.verifyKakaoAccessToken("tok")).thenReturn("42");
        when(kakao.getUserInfo("tok")).thenReturn(SocialUserInfo.builder().providerUserId("43").build());

        assertRejected(call(body("KAKAO", "tok", null)));
        verify(kakao, never()).resolveExistingUserForSocialLinkOrLogin(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Google: idToken aud 불일치 → 401, 사용자 조회 미호출")
    void google_idTokenOtherAudience_rejected() {
        GoogleOAuth2ServiceImpl google = mock(GoogleOAuth2ServiceImpl.class);
        when(oauth2FactoryService.getOAuth2Service("GOOGLE")).thenReturn(google);
        when(nativeSocialTokenVerifier.verifyGoogleIdToken("idt"))
                .thenThrow(new NativeSocialTokenRejectedException("GOOGLE", "aud_mismatch"));

        assertRejected(call(body("GOOGLE", "at", "idt")));
        verify(google, never()).getUserInfo(anyString());
        verify(google, never()).getUserInfoFromIdToken(anyString());
    }

    @Test
    @DisplayName("Google: accessToken 만 있고 aud 불일치 → 401")
    void google_accessTokenOtherAudience_rejected() {
        GoogleOAuth2ServiceImpl google = mock(GoogleOAuth2ServiceImpl.class);
        when(oauth2FactoryService.getOAuth2Service("GOOGLE")).thenReturn(google);
        when(nativeSocialTokenVerifier.verifyGoogleAccessToken("at"))
                .thenThrow(new NativeSocialTokenRejectedException("GOOGLE", "aud_mismatch"));

        assertRejected(call(body("GOOGLE", "at", null)));
        verify(google, never()).getUserInfo(anyString());
    }

    @Test
    @DisplayName("Apple: 이 경로는 토큰 검증 수단이 없어 400(전용 Apple 엔드포인트 사용)")
    void apple_notSupportedOnThisPath() {
        ResponseEntity<Map<String, Object>> res = call(body("APPLE", "anything", null));
        assertThat(res.getStatusCode().value()).isEqualTo(400);
        assertThat(res.getBody()).containsEntry("message", OAuth2UserFacingMessages.MSG_UNSUPPORTED_SOCIAL_PLATFORM);
        verify(oauth2FactoryService, never()).getOAuth2Service(anyString());
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("Kakao 신규 사용자: 서버 검증 신원(token_info 회원번호)만 세션에 기록 — 가입 단계 대조용")
    void kakao_newUser_recordsServerVerifiedIdentityInSession() {
        TenantContextHolder.setTenantId("tenant-native-signup");
        KakaoOAuth2ServiceImpl kakao = mock(KakaoOAuth2ServiceImpl.class);
        when(oauth2FactoryService.getOAuth2Service("KAKAO")).thenReturn(kakao);
        when(kakao.getProviderName()).thenReturn("KAKAO");
        when(nativeSocialTokenVerifier.verifyKakaoAccessToken("tok")).thenReturn("42");
        when(kakao.getUserInfo("tok")).thenReturn(SocialUserInfo.builder().providerUserId("42").build());
        when(kakao.resolveExistingUserForSocialLinkOrLogin(org.mockito.ArgumentMatchers.any()))
                .thenReturn(OAuthExistingUserResolution.builder().build());
        MockHttpSession session = new MockHttpSession();

        ResponseEntity<Map<String, Object>> res = controller.socialLoginWithAccessToken(
                body("KAKAO", "tok", null), new MockHttpServletRequest(), new MockHttpServletResponse(), session);

        assertThat(res.getBody()).containsEntry("requiresSignup", true);
        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", "42")).isTrue();
        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", "43")).isFalse();
    }

    @Test
    @DisplayName("토큰 거부(401) 시 세션에 검증 신원을 기록하지 않는다")
    void rejectedToken_doesNotRecordIdentity() {
        TenantContextHolder.setTenantId("tenant-native-signup");
        KakaoOAuth2ServiceImpl kakao = mock(KakaoOAuth2ServiceImpl.class);
        when(oauth2FactoryService.getOAuth2Service("KAKAO")).thenReturn(kakao);
        when(nativeSocialTokenVerifier.verifyKakaoAccessToken("bad"))
                .thenThrow(new NativeSocialTokenRejectedException("KAKAO", "app_id_mismatch"));
        MockHttpSession session = new MockHttpSession();

        controller.socialLoginWithAccessToken(body("KAKAO", "bad", null), new MockHttpServletRequest(),
                new MockHttpServletResponse(), session);

        assertThat(session.getAttribute(SocialSignupVerifiedIdentity.SESSION_ATTR)).isNull();
    }
}
