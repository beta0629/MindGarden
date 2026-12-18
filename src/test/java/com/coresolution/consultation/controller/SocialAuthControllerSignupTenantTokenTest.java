package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.dto.SocialSignupRequest;
import com.coresolution.consultation.dto.SocialSignupResponse;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.SocialAuthService;
import com.coresolution.consultation.service.SocialSignupTenantTokenUseService;
import com.coresolution.consultation.util.SessionManager;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.repository.TenantRepository;
import com.coresolution.core.security.SocialSignupTenantTokenSigner;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;

/**
 * 공용 앱(공용 호스트) 소셜 가입 — 서명 가입 토큰(테넌트·provider·providerUserId 결속, jti 1회용) 검증.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SocialAuthController — 서명 가입 테넌트 토큰")
class SocialAuthControllerSignupTenantTokenTest {

    private static final String TENANT_A = "11111111-aaaa-4aaa-8aaa-111111111111";
    private static final String TENANT_B = "22222222-bbbb-4bbb-8bbb-222222222222";
    private static final String SECRET = "unit-test-jwt-secret-for-oauth-state-minimum-32-chars";
    private static final String KAKAO = "KAKAO";
    private static final String NAVER = "NAVER";
    private static final String USER_1 = "kakao-user-1001";
    private static final String USER_2 = "kakao-user-2002";

    @Mock private SocialAuthService socialAuthService;
    @Mock private SessionManager sessionManager;
    @Mock private UserRepository userRepository;
    @Mock private UserSocialAccountRepository userSocialAccountRepository;
    @Mock private TenantRepository tenantRepository;
    @Mock private SocialSignupTenantTokenUseService tokenUseService;

    private final SocialSignupTenantTokenSigner signer = new SocialSignupTenantTokenSigner(SECRET);
    private final SocialSignupTenantTokenSigner otherKeySigner =
            new SocialSignupTenantTokenSigner("another-jwt-secret-for-oauth-state-minimum-32-chars");
    private SocialAuthController controller;
    private final AtomicReference<String> tenantAtService = new AtomicReference<>();
    private final Set<String> consumedJtis = new HashSet<>();

    @BeforeEach
    void setUp() {
        controller = new SocialAuthController(socialAuthService, sessionManager, userRepository,
                userSocialAccountRepository, signer, tokenUseService, tenantRepository);
        TenantContextHolder.clear();
        lenient().when(tenantRepository.findByTenantIdAndIsDeletedFalse(any()))
                .thenAnswer(inv -> Optional.of(new Tenant()));
        // DB PK(jti) 동작을 흉내: 처음 보는 jti 만 true
        lenient().when(tokenUseService.consume(anyString(), anyLong()))
                .thenAnswer(inv -> consumedJtis.add(inv.getArgument(0, String.class)));
        lenient().when(socialAuthService.createUserFromSocial(any())).thenAnswer(inv -> {
            tenantAtService.set(TenantContextHolder.getTenantId());
            return SocialSignupResponse.builder().success(true).message("ok").build();
        });
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private static SocialSignupRequest body(String provider, String providerUserId) {
        SocialSignupRequest r = new SocialSignupRequest();
        r.setProvider(provider);
        r.setProviderUserId(providerUserId);
        return r;
    }

    private ResponseEntity<SocialSignupResponse> signup(String token, String provider, String providerUserId) {
        return controller.socialSignup(body(provider, providerUserId), token, new MockHttpSession());
    }

    private static String b64(String v) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(v.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("일치하는 토큰(테넌트·provider·providerUserId) → 토큰 테넌트로 가입")
    void matchingTokenPasses() {
        ResponseEntity<SocialSignupResponse> res = signup(signer.mint(TENANT_A, KAKAO, USER_1), "kakao", USER_1);

        assertThat(res.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(tenantAtService.get()).isEqualTo(TENANT_A);
    }

    @Test
    @DisplayName("Host 테넌트와 같은 테넌트 토큰 → 허용")
    void sameTenantAsHostAccepted() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThat(signup(signer.mint(TENANT_A, KAKAO, USER_1), KAKAO, USER_1).getStatusCode().is2xxSuccessful())
                .isTrue();
    }

    @Test
    @DisplayName("다른 사용자의 토큰(providerUserId 불일치) → 400, 서비스·소비 모두 안 함")
    void otherUsersTokenRejected() {
        assertThat(signup(signer.mint(TENANT_A, KAKAO, USER_2), KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
        verify(tokenUseService, never()).consume(anyString(), anyLong());
    }

    @Test
    @DisplayName("다른 공급자의 토큰(provider 불일치) → 400")
    void otherProviderTokenRejected() {
        assertThat(signup(signer.mint(TENANT_A, NAVER, USER_1), KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("두 번째 사용 → 400 (jti 1회용)")
    void secondUseRejected() {
        String token = signer.mint(TENANT_A, KAKAO, USER_1);
        assertThat(signup(token, KAKAO, USER_1).getStatusCode().is2xxSuccessful()).isTrue();

        assertThat(signup(token, KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, org.mockito.Mockito.times(1)).createUserFromSocial(any());
    }

    @Test
    @DisplayName("만료 토큰(발급 후 900초 초과) → 400")
    void expiredTokenRejected() {
        SocialSignupTenantTokenSigner past = new SocialSignupTenantTokenSigner(SECRET,
                Clock.fixed(Instant.now().minusSeconds(901 + 61), ZoneOffset.UTC));

        assertThat(signup(past.mint(TENANT_A, KAKAO, USER_1), KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("무서명 토큰·구형식(테넌트만 서명)·다른 키 서명 → 400")
    void unsignedOrLegacyRejected() {
        assertThat(signup("plain-nonce", KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        assertThat(signup(b64(TENANT_A) + ".nonce.1.sig", KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        assertThat(signup(otherKeySigner.mint(TENANT_A, KAKAO, USER_1), KAKAO, USER_1).getStatusCode().value())
                .isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("위변조: providerUserId 구간 교체 → 400")
    void tamperedRejected() {
        String[] parts = signer.mint(TENANT_A, KAKAO, USER_2).split("\\.");
        parts[2] = b64(USER_1);

        assertThat(signup(String.join(".", parts), KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("다른 테넌트: Host 테넌트 A 에서 테넌트 B 토큰 → 400")
    void otherTenantRejected() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThat(signup(signer.mint(TENANT_B, KAKAO, USER_1), KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("미등록 테넌트 토큰 → 400")
    void unknownTenantRejected() {
        when(tenantRepository.findByTenantIdAndIsDeletedFalse(TENANT_B)).thenReturn(Optional.empty());

        assertThat(signup(signer.mint(TENANT_B, KAKAO, USER_1), KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    @DisplayName("토큰·Host 테넌트 모두 없음 → 기존대로 400")
    void noTenantStillRejected() {
        assertThat(signup(null, KAKAO, USER_1).getStatusCode().value()).isEqualTo(400);
    }
}
