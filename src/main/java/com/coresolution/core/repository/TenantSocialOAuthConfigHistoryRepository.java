package com.coresolution.core.repository;

import com.coresolution.core.domain.social.TenantSocialOAuthConfigHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * 소셜 OAuth 자격 증명 변경 이력 저장소.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Repository
public interface TenantSocialOAuthConfigHistoryRepository
        extends JpaRepository<TenantSocialOAuthConfigHistory, Long> {
}
