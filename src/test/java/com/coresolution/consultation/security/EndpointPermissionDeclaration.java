package com.coresolution.consultation.security;

/**
 * 엔드포인트 권한 선언 분류 (Phase-1 인벤토리 스캐너).
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public enum EndpointPermissionDeclaration {

    /**
     * {@code @PreAuthorize("hasPermission(...)")} 등 권한 코드 기반 선언.
     */
    DECLARED,

    /**
     * {@link PublicEndpoint} 명시 공개 API.
     */
    PUBLIC,

    /**
     * {@code hasRole}/{@code hasAnyRole}/{@code hasAuthority} 또는
     * {@code @Secured}/{@code @RolesAllowed}/{@code @RequireRole},
     * 또는 권한 코드 없는 {@code isAuthenticated()} 등.
     */
    HARDCODED_ROLE,

    /**
     * 메서드/클래스에 보안·공개 선언이 없음.
     */
    NONE
}
