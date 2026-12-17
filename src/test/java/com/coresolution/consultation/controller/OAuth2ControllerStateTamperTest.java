package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

import com.coresolution.consultation.constant.oauth.OAuth2UserFacingMessages;
import com.coresolution.consultation.service.OAuth2FactoryService;
import com.coresolution.consultation.service.UserSessionService;
import com.coresolution.consultation.util.OAuth2DomainUtil;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.security.OAuthStateSigner;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.mock.web.MockHttpSession;

/**
 * OAuth 콜백 state 위변조 차단 — tenant 구간을 바꾼 state 는 세션 유무와 관계없이 4개 공급자 모두
 * 토큰 교환 전에 보안 검증 실패로 거부한다. 정상 서명 state 는 이 검증을 통과한다.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("OAuth2Controller — state HMAC 위변조 거부 (Kakao·Naver·Google·Apple)")
class OAuth2ControllerStateTamperTest {

    private static final String TENANT_A = "tenant-a";
    private static final String TENANT_B = "tenant-b";
    private static final String APEX_HOST = "core-solution.co.kr";
    private static final String SECURITY_FAILED_PARAM = URLEncoder.encode(
            OAuth2UserFacingMessages.ERR_LOGIN_SECURITY_VERIFICATION_FAILED, StandardCharsets.UTF_8);

    @Mock private OAuth2FactoryService oauth2FactoryService;
    @Mock private PersonalDataEncryptionUtil encryptionUtil;
    @Mock private OAuth2DomainUtil oauth2DomainUtil;
    @Mock private com.coresolution.consultation.repository.UserRepository userRepository;
    @Mock private com.coresolution.consultation.service.JwtService jwtService;
    @Mock private com.coresolution.consultation.service.DynamicPermissionService dynamicPermissionService;
    @Mock private UserSessionService userSessionService;
    @Mock private com.coresolution.consultation.service.SystemConfigService systemConfigService;
    @Mock private com.coresolution.core.repository.TenantRepository tenantRepository;
    @Mock private org.springframework.core.env.Environment environment;
    @Mock private com.coresolution.consultation.service.AppleSignInService appleSignInService;

    @Spy
    private MeterRegistry meterRegistry = new SimpleMeterRegistry();

    @Spy
    private OAuthStateSigner oauthStateSigner =
            new OAuthStateSigner("unit-test-jwt-secret-for-oauth-state-minimum-32-chars");

    @InjectMocks
    private OAuth2Controller controller;

    @BeforeEach
    void setUp() throws Exception {
        for (String f : new String[] {"googleRegisteredUrls", "appleRegisteredUrls"}) {
            injectField(f, "");
        }
        injectField("googleRedirectUri", "https://core-solution.co.kr/api/v1/auth/google/callback");
        injectField("appleRedirectUri", "https://core-solution.co.kr/api/v1/auth/apple/callback");
        for (String t : new String[] {TENANT_A, TENANT_B}) {
            Tenant tenant = new Tenant();
            tenant.setTenantId(t);
            tenant.setSubdomain(t);
            when(tenantRepository.findByTenantIdAndIsDeletedFalse(t)).thenReturn(Optional.of(tenant));
        }
        when(oauth2DomainUtil.normalizeFrontendParentDomainForRedirect(anyString())).thenReturn(APEX_HOST);
    }

    private void injectField(String name, Object value) throws Exception {
        Field field = OAuth2Controller.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(controller, value);
    }

    private static MockHttpServletRequest apexRequest(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI(path);
        request.addHeader("Host", APEX_HOST);
        request.setScheme("https");
        request.setServerName(APEX_HOST);
        request.setServerPort(443);
        return request;
    }

    /** 테넌트 A 로 정상 발급된 state 의 tenant 구간만 B 로 바꾼 위조 state. */
    private String forgedStateForTenantB() {
        String[] parts = oauthStateSigner.mint(TENANT_A).split("\\.");
        String encodedB = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(TENANT_B.getBytes(StandardCharsets.UTF_8));
        return encodedB + "." + parts[1] + "." + parts[2] + "." + parts[3];
    }

    private static void assertSecurityRejected(ResponseEntity<?> response) {
        assertThat(response.getStatusCode().value()).isEqualTo(302);
        String location = response.getHeaders().getFirst("Location");
        assertThat(location).contains(SECURITY_FAILED_PARAM);
        assertThat(location).doesNotContain(TENANT_B + ".");
    }

    @Test
    @DisplayName("Kakao: 위조 state(세션 없음) → 보안 검증 실패, 토큰 교환 미호출")
    void kakao_forgedState_rejected() {
        ResponseEntity<?> response = controller.kakaoCallback("code", forgedStateForTenantB(), null, null,
                apexRequest("/api/v1/auth/kakao/callback"), new MockHttpSession());
        assertSecurityRejected(response);
        verify(oauth2FactoryService, never()).getOAuth2Service(anyString());
    }

    @Test
    @DisplayName("Naver: 위조 state(세션 없음) → 보안 검증 실패, 토큰 교환 미호출")
    void naver_forgedState_rejected() {
        ResponseEntity<?> response = controller.naverCallback("code", forgedStateForTenantB(), null, null,
                apexRequest("/api/v1/auth/naver/callback"), new MockHttpSession());
        assertSecurityRejected(response);
        verify(oauth2FactoryService, never()).getOAuth2Service(anyString());
    }

    @Test
    @DisplayName("Google: 위조 state(세션 없음) → 보안 검증 실패, 토큰 교환 미호출")
    void google_forgedState_rejected() {
        ResponseEntity<?> response = controller.googleCallback("code", forgedStateForTenantB(), null, null,
                apexRequest("/api/v1/auth/google/callback"), new MockHttpSession());
        assertSecurityRejected(response);
        verify(oauth2FactoryService, never()).getOAuth2Service(anyString());
    }

    @Test
    @DisplayName("Apple: 위조 state(세션 없음) → 보안 검증 실패, 토큰 교환 미호출")
    void apple_forgedState_rejected() {
        ResponseEntity<?> response = controller.appleCallback("code", forgedStateForTenantB(), null, null, null,
                null, apexRequest("/api/v1/auth/apple/callback"), new MockHttpSession());
        assertSecurityRejected(response);
        verify(oauth2FactoryService, never()).getOAuth2Service(anyString());
    }

    @Test
    @DisplayName("Kakao: 세션 state 가 같아도 위조 state 는 거부 (서명 검증이 세션 비교보다 먼저)")
    void kakao_forgedStateEvenIfSessionMatches_rejected() {
        String forged = forgedStateForTenantB();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("oauth2_kakao_state", forged);
        ResponseEntity<?> response = controller.kakaoCallback("code", forged, null, null,
                apexRequest("/api/v1/auth/kakao/callback"), session);
        assertSecurityRejected(response);
        verify(oauth2FactoryService, never()).getOAuth2Service(anyString());
    }

    @Test
    @DisplayName("Kakao: 정상 서명 state 는 보안 검증을 통과해 토큰 교환 단계로 진행")
    void kakao_validSignedState_passesStateCheck() {
        String state = oauthStateSigner.mint(TENANT_A);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("oauth2_kakao_state", state);
        ResponseEntity<?> response = controller.kakaoCallback("code", state, null, null,
                apexRequest("/api/v1/auth/kakao/callback"), session);
        String location = response.getHeaders().getFirst("Location");
        assertThat(location == null || !location.contains(SECURITY_FAILED_PARAM)).isTrue();
        verify(oauth2FactoryService, atLeastOnce()).getOAuth2Service("KAKAO");
    }
}
