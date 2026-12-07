package com.coresolution.consultation.security;

import com.coresolution.core.context.TenantContextHolder;

/**
 * 권한 캐시 키·테넌트 해석 헬퍼.
 *
 * <p>캐시 키에 {@code tenantId} 를 포함해 테넌트 간 권한 판정 오염을 막는다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class PermissionCacheKeySupport {

    private PermissionCacheKeySupport() {
        // utility
    }

    /**
     * 현재 컨텍스트의 테넌트 ID (없으면 null).
     *
     * @return 테넌트 ID 또는 null
     */
    public static String currentTenantId() {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        return tenantId;
    }

    /**
     * userPermissions 캐시 키: {@code tenantId_roleName_permissionCode}.
     *
     * @param roleName 역할명
     * @param permissionCode 권한 코드
     * @return 캐시 키 (테넌트 없으면 {@code _role_permission} — 호출부에서 fail-closed)
     */
    public static String userPermissionKey(String roleName, String permissionCode) {
        return scopePrefix() + '_' + nullToEmpty(roleName) + '_' + nullToEmpty(permissionCode);
    }

    /**
     * rolePermissions / userPermissionsList 캐시 키: {@code tenantId_roleName}.
     *
     * @param roleName 역할명
     * @return 캐시 키
     */
    public static String rolePermissionsKey(String roleName) {
        return scopePrefix() + '_' + nullToEmpty(roleName);
    }

    private static String scopePrefix() {
        String tenantId = currentTenantId();
        return tenantId != null ? tenantId : "";
    }

    private static String nullToEmpty(String value) {
        return value != null ? value : "";
    }
}
