package com.coresolution.core.repository;

import com.coresolution.core.domain.social.SocialOAuthProvider;
import com.coresolution.core.domain.social.SocialOAuthScope;
import com.coresolution.core.domain.social.TenantSocialOAuthConfig;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * 소셜 OAuth 자격 증명 저장소. 조회는 항상 (scope_type, scope_key, provider) 정확 일치만 쓴다
 * — 다른 테넌트 행이 결과에 섞이는 범위 조회는 두지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Repository
public interface TenantSocialOAuthConfigRepository extends JpaRepository<TenantSocialOAuthConfig, Long> {

    Optional<TenantSocialOAuthConfig> findByScopeTypeAndScopeKeyAndProviderAndIsDeletedFalse(
            SocialOAuthScope scopeType, String scopeKey, SocialOAuthProvider provider);

    List<TenantSocialOAuthConfig> findByScopeTypeAndScopeKeyAndIsDeletedFalse(
            SocialOAuthScope scopeType, String scopeKey);
}
