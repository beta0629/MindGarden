package com.coresolution.consultation.security;

import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.PaymentSelfPermissions;
import com.coresolution.consultation.constant.SalarySelfPermissions;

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
