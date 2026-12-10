package com.coresolution.consultation.constant;

import java.util.Collections;
import java.util.Set;

/**
 * ADMIN 전용 카탈로그 권한 코드 집합 (DB {@code role_permissions} 미참조).
 *
 * <p>테넌트 스코프 매칭 후 {@code CatalogPermissionEvaluator} 가
 * {@link com.coresolution.consultation.util.AdminRoleUtils#isAdmin} 만으로 판정한다.
 * STAFF/CONSULTANT/CLIENT 등 비관리자는 DB 부여와 무관 fail-closed.
 * {@link ErpRestrictedPermissions} 와 동일 패턴이나 운영재무가 아닌
 * <strong>관리·권한관리·시스템설정</strong> 분류용.</p>
 *
 * <p><strong>권한관리·시스템 계열 (AdminOnly)</strong>:
 * {@link #PERMISSION_MANAGEMENT}, {@link #USER_ROLE_MANAGEMENT},
 * {@link #USER_MANAGE}, {@link #SYSTEM_CONFIGURATION}, {@link #SYSTEM_NOTIFICATION_MANAGE} —
 * 비관리자가 DB 시드로 해당 코드를 받아도 쓰기 API·evaluator 모두 거부.
 * 부여 차단은 {@code ErpRestrictedPermissions.isErpRestricted
 * || AdminOnlyCatalogPermissions.isAdminOnlyRestricted
 * || OpsExclusiveCatalogPermissions.isOpsExclusive} 중앙 가드만 사용한다.</p>
 *
 * <p>{@code OPS_SYSTEM_CONFIG} 는 {@link OpsExclusiveCatalogPermissions} 로 이동했다
 * (센터 ADMIN isAdmin 단락 금지 · 플랫폼 ROLE_OPS 전용).</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class AdminOnlyCatalogPermissions {

    /**
     * 권한·메뉴 권한·권한 그룹 관리 — AdminOnly / 권한관리 분류.
     * 문자열 SSOT: {@link AdminCatalogPermissions#PERMISSION_MANAGEMENT}.
     */
    public static final String PERMISSION_MANAGEMENT = AdminCatalogPermissions.PERMISSION_MANAGEMENT;

    /**
     * 테넌트 역할·사용자 역할 할당 관리 — AdminOnly / 권한관리 분류.
     * 문자열 SSOT: {@link AdminCatalogPermissions#USER_ROLE_MANAGEMENT}.
     */
    public static final String USER_ROLE_MANAGEMENT = AdminCatalogPermissions.USER_ROLE_MANAGEMENT;

    /**
     * 사용자 관리 — AdminOnly.
     * 문자열 SSOT: {@link AdminCatalogPermissions#USER_MANAGE}.
     */
    public static final String USER_MANAGE = AdminCatalogPermissions.USER_MANAGE;

    /**
     * 시스템·공통코드·PG·표시명·사업자 설정 — AdminOnly.
     * 문자열 SSOT: {@link AdminCatalogPermissions#SYSTEM_CONFIGURATION}.
     */
    public static final String SYSTEM_CONFIGURATION = AdminCatalogPermissions.SYSTEM_CONFIGURATION;

    /**
     * 테넌트 알림(SMS·알림톡) 설정 — AdminOnly.
     * 문자열 SSOT: {@link AdminCatalogPermissions#SYSTEM_NOTIFICATION_MANAGE}.
     */
    public static final String SYSTEM_NOTIFICATION_MANAGE =
            AdminCatalogPermissions.SYSTEM_NOTIFICATION_MANAGE;

    /** ADMIN 전용 — DB 부여와 무관 fail-closed 대상 코드 집합 (OPS_SYSTEM_CONFIG 제외) */
    public static final Set<String> CODES = Set.of(
            PERMISSION_MANAGEMENT,
            USER_ROLE_MANAGEMENT,
            USER_MANAGE,
            SYSTEM_CONFIGURATION,
            SYSTEM_NOTIFICATION_MANAGE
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
