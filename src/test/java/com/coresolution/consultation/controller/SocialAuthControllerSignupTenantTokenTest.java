package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.oauth.SocialSignupTenantToken;
import com.coresolution.consultation.dto.SocialSignupRequest;
import com.coresolution.consultation.dto.SocialSignupResponse;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.SocialAuthService;
import com.coresolution.consultation.util.SessionManager;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.repository.TenantRepository;
import com.coresolution.core.security.OAuthStateSigner;
import java.util.Optional;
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
 * 공용 앱(공용 호스트) 소셜 가입 — 서명 가입 테넌트 토큰 검증.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SocialAuthController — 서명 가입 테넌트 토큰")
class SocialAuthControllerSignupTenantTokenTest {

    private static final String TENANT_A = "11111111-aaaa-4aaa-8aaa-111111111111";
    private static final String TENANT_B = "22222222-bbbb-4bbb-8bbb-222222222222";

    @Mock private SocialAuthService socialAuthService;
    @Mock private SessionManager sessionManager;
    @Mock private UserRepository userRepository;
    @Mock private UserSocialAccountRepository userSocialAccountRepository;
    @Mock private TenantRepository tenantRepository;

    private final OAuthStateSigner signer =
            new OAuthStateSigner("unit-test-jwt-secret-for-oauth-state-minimum-32-chars");
    private final OAuthStateSigner otherKeySigner =
            new OAuthStateSigner("another-jwt-secret-for-oauth-state-minimum-32-chars");
    private SocialAuthController controller;
    private final AtomicReference<String> tenantAtService = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        controller = new SocialAuthController(socialAuthService, sessionManager, userRepository,
                userSocialAccountRepository, signer, tenantRepository);
        TenantContextHolder.clear();
        lenient().when(tenantRepository.findByTenantIdAndIsDeletedFalse(any()))
                .thenAnswer(inv -> Optional.of(new Tenant()));
        lenient().when(socialAuthService.createUserFromSocial(any())).thenAnswer(inv -> {
            tenantAtService.set(TenantContextHolder.getTenantId());
            return SocialSignupResponse.builder().success(true).message("ok").build();
        });
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private ResponseEntity<SocialSignupResponse> signup(String token) {
        return controller.socialSignup(new SocialSignupRequest(), token, new MockHttpSession());
    }

    @Test
    @DisplayName("유효한 서명 토큰(공용 호스트, Host 테넌트 없음) → 토큰 테넌트로 가입")
    void validSignedTenantAccepted() {
        ResponseEntity<SocialSignupResponse> res = signup(signer.mint(TENANT_A));

        assertThat(res.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(tenantAtService.get()).isEqualTo(TENANT_A);
    }

    @Test
    @DisplayName("Host 테넌트와 같은 테넌트 토큰 → 허용")
    void sameTenantAsHostAccepted() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThat(signup(signer.mint(TENANT_A)).getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(tenantAtService.get()).isEqualTo(TENANT_A);
    }

    @Test
    @DisplayName("무서명 토큰(nonce 만) → 400, 서비스 미호출")
    void unsignedRejected() {
        assertThat(signup("plain-nonce-without-signature").getStatusCode().value()).isEqualTo(400);
        assertThat(signup(java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(TENANT_A.getBytes()) + ".nonce").getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("위변조(테넌트 구간 교체·다른 키 서명) → 400")
    void tamperedRejected() {
        String valid = signer.mint(TENANT_A);
        String[] parts = valid.split("\\.");
        parts[0] = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(TENANT_B.getBytes());
        String swapped = String.join(".", parts);

        assertThat(signup(swapped).getStatusCode().value()).isEqualTo(400);
        assertThat(signup(otherKeySigner.mint(TENANT_A)).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("다른 테넌트: Host 테넌트 A 에서 테넌트 B 토큰 → 400")
    void otherTenantRejected() {
        TenantContextHolder.setTenantId(TENANT_A);

        assertThat(signup(signer.mint(TENANT_B)).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("미등록 테넌트 토큰 → 400")
    void unknownTenantRejected() {
        when(tenantRepository.findByTenantIdAndIsDeletedFalse(TENANT_B)).thenReturn(Optional.empty());

        assertThat(signup(signer.mint(TENANT_B)).getStatusCode().value()).isEqualTo(400);
        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("토큰·Host 테넌트 모두 없음 → 기존대로 400")
    void noTenantStillRejected() {
        assertThat(signup(null).getStatusCode().value()).isEqualTo(400);
    }
}
