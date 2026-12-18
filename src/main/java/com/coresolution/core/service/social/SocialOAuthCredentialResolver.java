package com.coresolution.core.service.social;

import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.domain.social.SocialOAuthProvider;
import com.coresolution.core.domain.social.SocialOAuthScope;
import com.coresolution.core.domain.social.TenantSocialOAuthConfig;
import com.coresolution.core.repository.TenantSocialOAuthConfigRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 웹 소셜 OAuth client 자격 증명 해석.
 *
 * <p>순서: ① 요청 테넌트 행 → ② 플랫폼 기본 행(tenant_id NULL) → ③ env 폴백(전환기 한정, 제거 예정).
 * 조회는 (scope, scope_key=요청 tenantId, provider) 정확 일치만 하며, 다른 테넌트 행은 절대 쓰지 않는다.</p>
 *
 * <p>fail-closed: 행이 있고 enabled 인데 secret 복호화가 실패하면 다음 단계로 넘어가지 않고 비어 있는 결과를 낸다
 * (다른 공급자 앱 키로 조용히 바뀌는 것을 막는다). 네이티브 앱은 단일 플랫폼 앱 키만 쓰므로 이 resolver 를 쓰지 않는다.</p>
 *
 * <p>값·해시·길이·접두는 로그에 남기지 않는다(출처·공급자만).</p>
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialOAuthCredentialResolver {

    private final TenantSocialOAuthConfigRepository repository;
    private final PersonalDataEncryptionUtil encryptionUtil;

    /**
     * 웹 authorize·콜백용 자격 증명을 해석한다.
     *
     * @param tenantId        요청 테넌트(서명 state·Host 로 확정된 값). 없으면 테넌트 단계 생략
     * @param provider        공급자
     * @param envClientId     전환기 env client id (없으면 null)
     * @param envClientSecret 전환기 env client secret (없으면 null)
     * @return 자격 증명. 어떤 단계에도 없거나 복호화 실패(fail-closed)면 empty
     */
    @Transactional(readOnly = true)
    public Optional<SocialOAuthClientCredential> resolveWeb(String tenantId, SocialOAuthProvider provider,
            String envClientId, String envClientSecret) {
        if (provider == null || !provider.isWebResolverEnabled()) {
            return Optional.empty();
        }
        if (StringUtils.hasText(tenantId)) {
            Optional<TenantSocialOAuthConfig> tenantRow = repository
                    .findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(
                            SocialOAuthScope.TENANT, tenantId.trim(), provider)
                    .filter(row -> tenantId.trim().equals(row.getTenantId()))
                    .filter(row -> Boolean.TRUE.equals(row.getEnabled()));
            if (tenantRow.isPresent()) {
                return toCredential(tenantRow.get(), SocialOAuthClientCredential.Source.TENANT);
            }
        }
        Optional<TenantSocialOAuthConfig> platformRow = repository
                .findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(
                        SocialOAuthScope.PLATFORM, SocialOAuthScope.PLATFORM_SCOPE_KEY, provider)
                .filter(row -> row.getTenantId() == null)
                .filter(row -> Boolean.TRUE.equals(row.getEnabled()));
        if (platformRow.isPresent()) {
            return toCredential(platformRow.get(), SocialOAuthClientCredential.Source.PLATFORM_DEFAULT);
        }
        return envFallback(provider, envClientId, envClientSecret);
    }

    /**
     * 전환기 env 폴백. DB 이관·운영 안정화(1~2주) 후 이 메서드와 호출부 env 인자를 함께 삭제한다.
     */
    @Deprecated
    private Optional<SocialOAuthClientCredential> envFallback(SocialOAuthProvider provider,
            String envClientId, String envClientSecret) {
        if (!StringUtils.hasText(envClientId) || !StringUtils.hasText(envClientSecret)) {
            log.warn("소셜 OAuth 자격 증명 없음(테넌트·플랫폼 행·env 모두 없음): provider={}", provider);
            return Optional.empty();
        }
        log.info("소셜 OAuth 자격 증명 env 폴백 사용(전환기): provider={}", provider);
        return Optional.of(new SocialOAuthClientCredential(envClientId, envClientSecret,
                SocialOAuthClientCredential.Source.ENV_FALLBACK));
    }

    private Optional<SocialOAuthClientCredential> toCredential(TenantSocialOAuthConfig row,
            SocialOAuthClientCredential.Source source) {
        String stored = row.getClientSecretEncrypted();
        if (!StringUtils.hasText(row.getClientId()) || !StringUtils.hasText(stored)
                || !encryptionUtil.isRandomIvEncrypted(stored)) {
            log.warn("소셜 OAuth 자격 증명 행 불완전 — fail-closed: source={}, provider={}, configId={}",
                    source, row.getProvider(), row.getId());
            return Optional.empty();
        }
        String secret;
        try {
            secret = encryptionUtil.decrypt(stored);
        } catch (RuntimeException e) {
            secret = null;
        }
        if (!StringUtils.hasText(secret) || secret.equals(stored)) {
            log.warn("소셜 OAuth secret 복호화 실패 — fail-closed: source={}, provider={}, configId={}",
                    source, row.getProvider(), row.getId());
            return Optional.empty();
        }
        return Optional.of(new SocialOAuthClientCredential(row.getClientId(), secret, source));
    }
}
