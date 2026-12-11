package com.coresolution.core.dto.social;

import com.coresolution.core.domain.social.SocialOAuthProvider;
import com.coresolution.core.domain.social.SocialOAuthScope;
import java.time.LocalDateTime;

/**
 * 소셜 OAuth 자격 증명 조회 응답. secret 은 hasSecret 만 내려준다(값·해시·접두·길이 미포함).
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
public record SocialOAuthConfigResponse(
        SocialOAuthScope scopeType,
        String tenantId,
        SocialOAuthProvider provider,
        String clientId,
        boolean hasSecret,
        boolean enabled,
        LocalDateTime updatedAt) {
}
