package com.coresolution.core.domain.social;

/**
 * 소셜 OAuth 자격 증명 행 범위.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
public enum SocialOAuthScope {
    /** 특정 테넌트 전용 행 (tenant_id 필수). */
    TENANT,
    /** 플랫폼 기본 행 (tenant_id NULL). */
    PLATFORM;

    /**
     * PLATFORM 행의 scope_key. tenant_id 는 UUID 형식이라 겹치지 않는다(유니크 키 보장용 상수).
     */
    public static final String PLATFORM_SCOPE_KEY = "PLATFORM_DEFAULT";
}
