package com.coresolution.consultation.constant;

import java.util.Collections;
import java.util.Set;

/**
 * 플랫폼 OPS 전용 카탈로그 권한 코드 (센터 ADMIN isAdmin 단락 금지).
 *
 * <p>{@link com.coresolution.consultation.security.CatalogPermissionEvaluator} 는 본 코드를
 * {@link com.coresolution.core.util.OpsPermissionUtils} ROLE_OPS 판정으로만 허용한다.
 * 센터 ADMIN 이라도 ROLE_OPS 없으면 false.
 * 부여 가드는 액터가 ADMIN 이어도 OpsExclusive 코드 부여를 거부한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class OpsExclusiveCatalogPermissions {

    /**
     * 플랫폼 OPS 시스템 설정 코드 — PG 민감 변경·OPS 전용 시스템 설정 등.
     * Domain-2 portone-client-config 는 {@link AdminCatalogPermissions#SYSTEM_CONFIGURATION} 으로 분리.
     */
    public static final String OPS_SYSTEM_CONFIG = "OPS_SYSTEM_CONFIG";

    /** 플랫폼 OPS 전용 — DB 부여·센터 ADMIN isAdmin 과 무관 fail-closed 대상 */
    public static final Set<String> CODES = Set.of(OPS_SYSTEM_CONFIG);

    private OpsExclusiveCatalogPermissions() {
        // 상수 클래스
    }

    /**
     * 주어진 권한 코드가 플랫폼 OPS-exclusive 카탈로그인지 여부.
     *
     * @param permissionCode 권한 코드 (null 허용)
     * @return OpsExclusive 이면 true
     */
    public static boolean isOpsExclusive(String permissionCode) {
        if (permissionCode == null) {
            return false;
        }
        return CODES.contains(permissionCode);
    }

    /**
     * OpsExclusive 권한 코드 집합 (불변).
     *
     * @return 불변 Set
     */
    public static Set<String> getCodes() {
        return Collections.unmodifiableSet(CODES);
    }
}
