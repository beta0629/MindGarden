package com.coresolution.core.domain.social;

/**
 * 테넌트별 자격 증명을 저장할 수 있는 소셜 OAuth 공급자.
 *
 * <p>스키마는 4종을 모두 지원하지만, 웹 resolver 연결은 {@link #webResolverEnabled} 가 true 인 공급자만 한다
 * (1차: 카카오·네이버). 비활성 공급자는 OPS 쓰기도 거부한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
public enum SocialOAuthProvider {
    KAKAO(true),
    NAVER(true),
    GOOGLE(false),
    APPLE(false);

    private final boolean webResolverEnabled;

    SocialOAuthProvider(boolean webResolverEnabled) {
        this.webResolverEnabled = webResolverEnabled;
    }

    public boolean isWebResolverEnabled() {
        return webResolverEnabled;
    }
}
