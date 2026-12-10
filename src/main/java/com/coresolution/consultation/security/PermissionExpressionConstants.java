package com.coresolution.consultation.security;

import com.coresolution.consultation.constant.AdminCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.PaymentSelfPermissions;
import com.coresolution.consultation.constant.SalarySelfPermissions;
import com.coresolution.core.constants.SecurityRoleConstants;

/**
 * {@code @PreAuthorize} 표현식 문서·복붙용 상수.
 *
 * <p>실제 카탈로그 판정은 {@link CatalogPermissionEvaluator} 가 수행한다.
 * 플랫폼 OPS 는 {@link #HAS_PLATFORM_OPS}/{@link #HAS_OPS_AUTHORITY} —
 * 온보딩 {@code OpsPermissionUtils.requireOps()} 와 동일 ROLE_OPS 판정.</p>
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

    /** 사용자 관리 */
    public static final String HAS_USER_MANAGE =
            "hasPermission(null, '" + AdminCatalogPermissions.USER_MANAGE + "')";

    /** 권한·메뉴 권한·권한 그룹 관리 */
    public static final String HAS_PERMISSION_MANAGEMENT =
            "hasPermission(null, '" + AdminCatalogPermissions.PERMISSION_MANAGEMENT + "')";

    /** 테넌트 역할·사용자 역할 할당 */
    public static final String HAS_USER_ROLE_MANAGEMENT =
            "hasPermission(null, '" + AdminCatalogPermissions.USER_ROLE_MANAGEMENT + "')";

    /** 테넌트 시스템·공통코드·PG·표시명·사업자 설정 */
    public static final String HAS_SYSTEM_CONFIGURATION =
            "hasPermission(null, '" + AdminCatalogPermissions.SYSTEM_CONFIGURATION + "')";

    /**
     * 관리자·사무원 조회 게이트 (의도적 HARDCODED_ROLE).
     * Domain-2 공통코드 GET 등 AdminOnly 카탈로그 없이 STAFF 읽기를 열 때 사용.
     */
    public static final String HAS_ADMIN_OR_STAFF =
            "hasAnyRole('ADMIN','STAFF')";

    /** 테넌트 알림(SMS·알림톡) 설정 */
    public static final String HAS_SYSTEM_NOTIFICATION_MANAGE =
            "hasPermission(null, '" + AdminCatalogPermissions.SYSTEM_NOTIFICATION_MANAGE + "')";

    /**
     * 테넌트 표시명 변경 — 카탈로그 SYSTEM_CONFIGURATION 또는 플랫폼 OPS.
     * {@code hasPermission} 이 포함되어 스캔 분류는 DECLARED.
     */
    public static final String HAS_SYSTEM_CONFIGURATION_OR_OPS =
            HAS_SYSTEM_CONFIGURATION
                    + " or hasAuthority('" + SecurityRoleConstants.ROLE_OPS + "')";

    /**
     * 플랫폼 OPS SpEL 빈 — {@code @platformOps.check()} =
     * {@link com.coresolution.core.util.OpsPermissionUtils#hasOpsAuthority()}.
     */
    public static final String HAS_PLATFORM_OPS = "@platformOps.check()";

    /**
     * 플랫폼 OPS 전용 (의도적 HARDCODED_ROLE — CatalogPermissionEvaluator 미사용).
     * {@link #HAS_PLATFORM_OPS} 와 온보딩 requireOps 와 동등(ROLE_OPS).
     */
    public static final String HAS_OPS_AUTHORITY =
            "hasAuthority('" + SecurityRoleConstants.ROLE_OPS + "')";

    /**
     * 플랫폼 OPS 시스템 설정 — {@link #HAS_PLATFORM_OPS} 별칭.
     * 센터 ADMIN isAdmin / hasPermission(OPS_SYSTEM_CONFIG) 경로를 쓰지 않는다.
     */
    public static final String HAS_OPS_SYSTEM_CONFIG = HAS_PLATFORM_OPS;

    /**
     * PG 민감 변경(test-mode·webhook-secret) PreAuthorize — 플랫폼 OPS 만
     * ({@link #HAS_OPS_SYSTEM_CONFIG} = {@link #HAS_PLATFORM_OPS}).
     * CSRF ignore·permitAll 은 변경하지 않는다.
     */
    public static final String PG_SENSITIVE_MUTATION_PREAUTHORIZE = HAS_OPS_SYSTEM_CONFIG;

    /** 통합 재무 조회 */
    public static final String HAS_INTEGRATED_FINANCE_VIEW =
            "hasPermission(null, '" + ErpRestrictedPermissions.INTEGRATED_FINANCE_VIEW + "')";

    /** 급여 관리 */
    public static final String HAS_SALARY_MANAGE =
            "hasPermission(null, '" + ErpRestrictedPermissions.SALARY_MANAGE + "')";

    /** 재무 조회 */
    public static final String HAS_FINANCIAL_VIEW =
            "hasPermission(null, '" + ErpRestrictedPermissions.FINANCIAL_VIEW + "')";

    /** 재무·결제 관리 */
    public static final String HAS_FINANCIAL_MANAGE =
            "hasPermission(null, '" + ErpRestrictedPermissions.FINANCIAL_MANAGE + "')";

    /** 환불 관리 */
    public static final String HAS_REFUND_MANAGE =
            "hasPermission(null, '" + ErpRestrictedPermissions.REFUND_MANAGE + "')";

    /** 세금 관리 */
    public static final String HAS_TAX_MANAGE =
            "hasPermission(null, '" + ErpRestrictedPermissions.TAX_MANAGE + "')";

    /** 본사 재무 관리 */
    public static final String HAS_HQ_FINANCIAL_MANAGE =
            "hasPermission(null, '" + ErpRestrictedPermissions.HQ_FINANCIAL_MANAGE + "')";

    /** 본사 대시보드·보고서 조회 */
    public static final String HAS_HQ_DASHBOARD_VIEW =
            "hasPermission(null, '" + ErpRestrictedPermissions.HQ_DASHBOARD_VIEW + "')";

    /** 구매·재무 승인 관리 */
    public static final String HAS_APPROVAL_MANAGE =
            "hasPermission(null, '" + ErpRestrictedPermissions.APPROVAL_MANAGE + "')";

    /**
     * 상담사 본인 급여 조회 — ErpRestricted 아님. CONSULTANT(+ADMIN) baseline.
     */
    public static final String HAS_SALARY_VIEW_OWN =
            "hasPermission(null, '" + SalarySelfPermissions.SALARY_VIEW_OWN + "')";

    /**
     * 내담자 본인 결제 조회·검증 — ErpRestricted 아님. CLIENT(+ADMIN) baseline.
     */
    public static final String HAS_PAYMENT_VIEW_OWN =
            "hasPermission(null, '" + PaymentSelfPermissions.PAYMENT_VIEW_OWN + "')";

    private PermissionExpressionConstants() {
        // constants
    }
}
