package com.coresolution.consultation.constant;

/**
 * Domain-2(권한·사용자·테넌트 설정) 카탈로그 권한 코드.
 *
 * <p>ADMIN 은 {@code DynamicPermissionService}/{@code CatalogPermissionEvaluator} 단락으로
 * 시드 없이도 자동 허용된다. 비-ADMIN 은 tenant-scoped {@code role_permissions} SSOT.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class AdminCatalogPermissions {

    /** 사용자 관리 — AdminUser / User 관리 경로 / lifecycle */
    public static final String USER_MANAGE = "USER_MANAGE";

    /** 권한·메뉴 권한·권한 그룹 관리 */
    public static final String PERMISSION_MANAGEMENT = "PERMISSION_MANAGEMENT";

    /** 테넌트 역할·사용자 역할 할당 관리 */
    public static final String USER_ROLE_MANAGEMENT = "USER_ROLE_MANAGEMENT";

    /** 테넌트 시스템·공통코드·PG·표시명·사업자 설정 */
    public static final String SYSTEM_CONFIGURATION = "SYSTEM_CONFIGURATION";

    /** 테넌트 알림(SMS·알림톡) 비시크릿 설정 */
    public static final String SYSTEM_NOTIFICATION_MANAGE = "SYSTEM_NOTIFICATION_MANAGE";

    private AdminCatalogPermissions() {
        // constants
    }
}
