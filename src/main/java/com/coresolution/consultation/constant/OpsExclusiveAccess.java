package com.coresolution.consultation.constant;

import java.util.List;

/**
 * 플랫폼 OPS 전용(①) 접근 경로·코드 SSOT 목록.
 *
 * <p>센터 ADMIN/STAFF/CONSULTANT/CLIENT 는 403. 역할 정의 확정 전 임의 확대를 금지한다.
 * 온보딩·Pricing·PG 민감 PATCH·시스템 OPS-only 쓰기·{@link OpsExclusiveCatalogPermissions}
 * 만 포함한다.</p>
 *
 * <p>② 센터 ADMIN(own tenant) 은 본 클래스에 넣지 않는다
 * (USER_MANAGE, PERMISSION_MANAGEMENT, SYSTEM_CONFIGURATION, SYSTEM_NOTIFICATION_MANAGE,
 * FINANCIAL_VIEW, PG GET masked, portone-client-config 등).</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 * @see OpsExclusiveCatalogPermissions
 * @see SystemConfigAccessPolicy#OPS_ONLY_WRITE_KEYS
 */
public final class OpsExclusiveAccess {

    /**
     * ① 플랫폼 OPS-only HTTP 경로(문서·매트릭스용 대표 패턴).
     * 실제 가드는 {@code requireOps} / {@code @platformOps} / PreAuthorize 상수.
     */
    public static final List<String> PLATFORM_OPS_ONLY_ROUTE_PATTERNS = List.of(
            "/api/v1/ops/onboarding/**",
            "/api/v1/onboarding/requests/{id}",
            "/api/v1/onboarding/requests/{id}/decision",
            "/api/v1/onboarding/requests/{id}/retry",
            "/api/v1/onboarding/requests/{id}/retry-initialization",
            "/api/v1/ops/plans",
            "/api/v1/ops/plans/**",
            "/api/v1/tenants/{tenantId}/pg-configurations/{configId}/test-mode",
            "/api/v1/tenants/{tenantId}/pg-configurations/{configId}/webhook-secret",
            "/api/v1/ops/tenants/{tenantId}/pg-configurations/**"
    );

    /** OpsExclusive 카탈로그 코드 — {@link OpsExclusiveCatalogPermissions#CODES} 별칭 */
    public static final String OPS_SYSTEM_CONFIG = OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG;

    private OpsExclusiveAccess() {
        // 상수 클래스
    }

    /**
     * {@link OpsExclusiveCatalogPermissions#isOpsExclusive(String)} 위임.
     *
     * @param permissionCode 권한 코드
     * @return OpsExclusive 이면 true
     */
    public static boolean isOpsExclusive(String permissionCode) {
        return OpsExclusiveCatalogPermissions.isOpsExclusive(permissionCode);
    }
}
