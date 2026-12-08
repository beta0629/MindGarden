package com.coresolution.consultation.constant;

import java.util.Collections;
import java.util.Set;

/**
 * ADMIN 전용 카탈로그 권한 코드 집합 (DB {@code role_permissions} 미참조).
 *
 * <p>테넌트 스코프 매칭 후 {@code CatalogPermissionEvaluator} 가
 * {@link com.coresolution.consultation.util.AdminRoleUtils#isAdmin} 만으로 판정한다.
 * STAFF/CONSULTANT/CLIENT 는 DB 부여와 무관 fail-closed.
 * {@link ErpRestrictedPermissions} 와 동일 패턴이나 운영재무가 아닌 관리·OPS 시스템 설정용.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class AdminOnlyCatalogPermissions {

    /**
     * PG 테스트모드·웹훅 시크릿·포트원 클라이언트 설정 등 OPS 시스템 설정.
     * Domain-2 tenant PG 경로 게이트.
     */
    public static final String OPS_SYSTEM_CONFIG = "OPS_SYSTEM_CONFIG";

    /** ADMIN 전용 — DB 부여와 무관 fail-closed 대상 코드 집합 */
    public static final Set<String> CODES = Set.of(
            OPS_SYSTEM_CONFIG
    );

    private AdminOnlyCatalogPermissions() {
        // 상수 클래스
    }

    /**
     * 주어진 권한 코드가 ADMIN-only 카탈로그에 속하는지 여부.
     *
     * @param permissionCode 권한 코드 (null 허용)
     * @return ADMIN-only 이면 true
     */
    public static boolean isAdminOnlyRestricted(String permissionCode) {
        if (permissionCode == null) {
            return false;
        }
        return CODES.contains(permissionCode);
    }

    /**
     * ADMIN-only 권한 코드 집합 (불변).
     *
     * @return 불변 Set
     */
    public static Set<String> getCodes() {
        return Collections.unmodifiableSet(CODES);
    }
}
