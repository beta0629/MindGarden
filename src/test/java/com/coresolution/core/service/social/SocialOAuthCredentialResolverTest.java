package com.coresolution.core.service.social;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.domain.social.SocialOAuthProvider;
import com.coresolution.core.domain.social.SocialOAuthScope;
import com.coresolution.core.domain.social.TenantSocialOAuthConfig;
import com.coresolution.core.repository.TenantSocialOAuthConfigRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 웹 소셜 OAuth 자격 증명 resolver — 테넌트 행 / 플랫폼 기본 행 / env 폴백 / 교차 테넌트 격리 / fail-closed.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SocialOAuthCredentialResolver")
class SocialOAuthCredentialResolverTest {

    private static final String TENANT_A = "11111111-aaaa-4aaa-8aaa-111111111111";
    private static final String TENANT_B = "22222222-bbbb-4bbb-8bbb-222222222222";
    private static final String CIPHER_A = "k1:v2::cipherA";
    private static final String CIPHER_B = "k1:v2::cipherB";
    private static final String CIPHER_PLATFORM = "k1:v2::cipherPlatform";
    private static final String ENV_ID = "env-client-id";
    private static final String ENV_SECRET = "env-client-secret";

    @Mock
    private TenantSocialOAuthConfigRepository repository;
    @Mock
    private PersonalDataEncryptionUtil encryptionUtil;
    @InjectMocks
    private SocialOAuthCredentialResolver resolver;

    @BeforeEach
    void setUp() {
        lenient().when(encryptionUtil.isRandomIvEncrypted(anyString()))
                .thenAnswer(inv -> inv.getArgument(0, String.class).contains(":v2::"));
        lenient().when(encryptionUtil.decrypt(CIPHER_A)).thenReturn("secret-of-A");
        lenient().when(encryptionUtil.decrypt(CIPHER_B)).thenReturn("secret-of-B");
        lenient().when(encryptionUtil.decrypt(CIPHER_PLATFORM)).thenReturn("secret-of-platform");
        lenient().when(repository.findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(any(), any(), any()))
                .thenReturn(Optional.empty());
    }

    private static TenantSocialOAuthConfig tenantRow(String tenantId, String clientId, String cipher) {
        TenantSocialOAuthConfig row = new TenantSocialOAuthConfig();
        row.setScopeType(SocialOAuthScope.TENANT);
        row.setScopeKey(tenantId);
        row.setTenantId(tenantId);
        row.setProvider(SocialOAuthProvider.KAKAO);
        row.setClientId(clientId);
        row.setClientSecretEncrypted(cipher);
        row.setEnabled(true);
        return row;
    }

    private static TenantSocialOAuthConfig platformRow() {
        TenantSocialOAuthConfig row = new TenantSocialOAuthConfig();
        row.setScopeType(SocialOAuthScope.PLATFORM);
        row.setScopeKey(SocialOAuthScope.PLATFORM_SCOPE_KEY);
        row.setTenantId(null);
        row.setProvider(SocialOAuthProvider.KAKAO);
        row.setClientId("platform-client-id");
        row.setClientSecretEncrypted(CIPHER_PLATFORM);
        row.setEnabled(true);
        return row;
    }

    private void stubTenant(String tenantId, TenantSocialOAuthConfig row) {
        when(repository.findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(
                SocialOAuthScope.TENANT, tenantId, SocialOAuthProvider.KAKAO)).thenReturn(Optional.of(row));
    }

    private void stubPlatform() {
        lenient().when(repository.findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(
                SocialOAuthScope.PLATFORM, SocialOAuthScope.PLATFORM_SCOPE_KEY, SocialOAuthProvider.KAKAO))
                .thenReturn(Optional.of(platformRow()));
    }

    @Test
    @DisplayName("테넌트 행 경로: 요청 테넌트 행이 있으면 그 client id·복호화 secret 을 쓴다")
    void tenantRowPath() {
        stubTenant(TENANT_A, tenantRow(TENANT_A, "client-A", CIPHER_A));
        stubPlatform();

        SocialOAuthClientCredential c = resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, ENV_ID, ENV_SECRET)
                .orElseThrow();

        assertThat(c.source()).isEqualTo(SocialOAuthClientCredential.Source.TENANT);
        assertThat(c.clientId()).isEqualTo("client-A");
        assertThat(c.clientSecret()).isEqualTo("secret-of-A");
        assertThat(c.toString()).doesNotContain("secret-of-A");
    }

    @Test
    @DisplayName("플랫폼 기본 행 경로: 테넌트 행이 없으면 tenant_id NULL 플랫폼 행을 쓴다")
    void platformDefaultRowPath() {
        stubPlatform();

        SocialOAuthClientCredential c = resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, ENV_ID, ENV_SECRET)
                .orElseThrow();

        assertThat(c.source()).isEqualTo(SocialOAuthClientCredential.Source.PLATFORM_DEFAULT);
        assertThat(c.clientId()).isEqualTo("platform-client-id");
        assertThat(c.clientSecret()).isEqualTo("secret-of-platform");
    }

    @Test
    @DisplayName("env 폴백 경로(전환기): 테넌트·플랫폼 행 모두 없으면 env 값을 쓴다")
    void envFallbackPath() {
        SocialOAuthClientCredential c = resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, ENV_ID, ENV_SECRET)
                .orElseThrow();

        assertThat(c.source()).isEqualTo(SocialOAuthClientCredential.Source.ENV_FALLBACK);
        assertThat(c.clientId()).isEqualTo(ENV_ID);
        assertThat(c.clientSecret()).isEqualTo(ENV_SECRET);
    }

    @Test
    @DisplayName("교차 테넌트 격리: 테넌트 B 행만 있을 때 테넌트 A 는 B 키를 절대 받지 않는다")
    void otherTenantKeysAreNeverUsed() {
        lenient().when(repository.findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(
                SocialOAuthScope.TENANT, TENANT_B, SocialOAuthProvider.KAKAO))
                .thenReturn(Optional.of(tenantRow(TENANT_B, "client-B", CIPHER_B)));

        SocialOAuthClientCredential c = resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, ENV_ID, ENV_SECRET)
                .orElseThrow();

        assertThat(c.clientId()).isNotEqualTo("client-B");
        assertThat(c.clientSecret()).isNotEqualTo("secret-of-B");
        assertThat(c.source()).isEqualTo(SocialOAuthClientCredential.Source.ENV_FALLBACK);
        verify(encryptionUtil, never()).decrypt(CIPHER_B);
    }

    @Test
    @DisplayName("교차 테넌트 격리(방어): 조회 결과 행의 tenant_id 가 요청과 다르면 쓰지 않는다")
    void rowWithMismatchedTenantIdIsIgnored() {
        stubTenant(TENANT_A, tenantRow(TENANT_B, "client-B", CIPHER_B));

        SocialOAuthClientCredential c = resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, ENV_ID, ENV_SECRET)
                .orElseThrow();

        assertThat(c.clientId()).isEqualTo(ENV_ID);
        verify(encryptionUtil, never()).decrypt(CIPHER_B);
    }

    @Test
    @DisplayName("fail-closed: 테넌트 행 secret 복호화 실패 시 플랫폼·env 로 넘어가지 않는다")
    void undecryptableTenantRowFailsClosed() {
        stubTenant(TENANT_A, tenantRow(TENANT_A, "client-A", "k1:v2::broken"));
        when(encryptionUtil.decrypt("k1:v2::broken")).thenReturn("k1:v2::broken");

        assertThat(resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, ENV_ID, ENV_SECRET)).isEmpty();
    }

    @Test
    @DisplayName("비활성 테넌트 행은 건너뛰고 플랫폼 기본 행을 쓴다")
    void disabledTenantRowFallsThrough() {
        TenantSocialOAuthConfig disabled = tenantRow(TENANT_A, "client-A", CIPHER_A);
        disabled.setEnabled(false);
        stubTenant(TENANT_A, disabled);
        stubPlatform();

        assertThat(resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, ENV_ID, ENV_SECRET).orElseThrow()
                .source()).isEqualTo(SocialOAuthClientCredential.Source.PLATFORM_DEFAULT);
    }

    @Test
    @DisplayName("웹 resolver 미지원 공급자(GOOGLE)는 비어 있다")
    void unsupportedProviderIsEmpty() {
        assertThat(resolver.resolveWeb(TENANT_A, SocialOAuthProvider.GOOGLE, ENV_ID, ENV_SECRET)).isEmpty();
    }

    @Test
    @DisplayName("아무 단계에도 없으면 비어 있다")
    void nothingConfiguredIsEmpty() {
        assertThat(resolver.resolveWeb(TENANT_A, SocialOAuthProvider.KAKAO, null, null)).isEmpty();
    }
}
