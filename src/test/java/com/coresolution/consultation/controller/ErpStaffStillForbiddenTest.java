package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.controller.erp.AccountingAccountTypesController;
import com.coresolution.consultation.controller.erp.AccountingBackfillController;
import com.coresolution.consultation.controller.erp.AccountingController;
import com.coresolution.consultation.controller.erp.ErpController;
import com.coresolution.consultation.controller.erp.FinancialStatementController;
import com.coresolution.consultation.controller.erp.LedgerController;
import com.coresolution.consultation.controller.erp.SettlementController;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * ERP/급여 money 컨트롤러가 카탈로그 {@code hasPermission} 으로 선언됐는지 회귀 방어.
 *
 * <p>HTTP 역할 매트릭스는 {@code MoneyDomainRoleMatrixMvcTest} 가 담당한다.
 * 본 테스트는 클래스 선언이 {@link PermissionExpressionConstants} 를 쓰는지 고정한다.</p>
 *
 * @author MindGarden
 * @since 2026-06-03
 */
@DisplayName("ERP 영역 — STAFF 차단 선언 회귀 (hasPermission)")
class ErpStaffStillForbiddenTest {

    @Test
    @DisplayName("Settlement/Accounting/Ledger/Statement/Erp/AccountTypes/Backfill — HAS_ERP_ACCESS")
    void erpControllers_declareErpAccess() {
        assertPreAuthorize(SettlementController.class, PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(AccountingController.class, PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(LedgerController.class, PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(FinancialStatementController.class,
                PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(ErpController.class, PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(AccountingAccountTypesController.class,
                PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(AccountingBackfillController.class,
                PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(AccountController.class, PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(DiscountAccountingController.class,
                PermissionExpressionConstants.HAS_ERP_ACCESS);
        assertPreAuthorize(PlSqlAccountingController.class,
                PermissionExpressionConstants.HAS_ERP_ACCESS);
    }

    @Test
    @DisplayName("SalaryBatch/Config/Management — HAS_SALARY_MANAGE")
    void salaryControllers_declareSalaryManage() {
        assertPreAuthorize(SalaryBatchController.class,
                PermissionExpressionConstants.HAS_SALARY_MANAGE);
        assertPreAuthorize(SalaryConfigController.class,
                PermissionExpressionConstants.HAS_SALARY_MANAGE);
        assertPreAuthorize(SalaryManagementController.class,
                PermissionExpressionConstants.HAS_SALARY_MANAGE);
    }

    @Test
    @DisplayName("ERP_ACCESS·SALARY_MANAGE 는 ErpRestricted (STAFF fail-closed)")
    void codes_areErpRestricted() {
        assertThat(ErpRestrictedPermissions.isErpRestricted(ErpRestrictedPermissions.ERP_ACCESS))
                .isTrue();
        assertThat(ErpRestrictedPermissions.isErpRestricted(ErpRestrictedPermissions.SALARY_MANAGE))
                .isTrue();
    }

    private static void assertPreAuthorize(Class<?> type, String expected) {
        PreAuthorize pre = type.getAnnotation(PreAuthorize.class);
        assertThat(pre).as("%s @PreAuthorize", type.getSimpleName()).isNotNull();
        assertThat(pre.value()).isEqualTo(expected);
    }
}
