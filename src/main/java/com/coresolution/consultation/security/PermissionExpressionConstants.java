package com.coresolution.consultation.security;

import com.coresolution.consultation.constant.ErpRestrictedPermissions;

/**
 * {@code @PreAuthorize} 표현식 문서·복붙용 상수.
 *
 * <p>실제 판정은 {@link CatalogPermissionEvaluator} 가 수행한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class PermissionExpressionConstants {

    /**
     * ERP(운영재무) 접근 — {@code hasPermission(null, 'ERP_ACCESS')}.
     * ADMIN 만 허용. STAFF/CONSULTANT 는 DB 부여와 무관 거부.
     */
    public static final String HAS_ERP_ACCESS =
            "hasPermission(null, '" + ErpRestrictedPermissions.ERP_ACCESS + "')";

    private PermissionExpressionConstants() {
        // constants
    }
}
