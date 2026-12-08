package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * {@code /api/v1/hq/erp/**} 카탈로그 권한 선언 회귀.
 *
 * <p>HTTP 역할 매트릭스는 {@code MoneyDomainRoleMatrixMvcTest}.</p>
 *
 * @author MindGarden
 * @since 2026-10-03
 */
@DisplayName("HQ ERP — 전사 재무 API 접근 권한 선언")
class HQErpControllerAuthzTest {

    @Test
    @DisplayName("HQ 재무 권한 2종은 STAFF 자동 통과 제외 집합에 있다")
    void hqPermissions_areErpRestricted() {
        assertThat(ErpRestrictedPermissions.isErpRestricted("HQ_FINANCIAL_MANAGE")).isTrue();
        assertThat(ErpRestrictedPermissions.isErpRestricted("HQ_DASHBOARD_VIEW")).isTrue();
    }

    @Test
    @DisplayName("branch-financial·consolidated → HAS_HQ_FINANCIAL_MANAGE")
    void financialEndpoints_declareHqFinancialManage() throws Exception {
        assertMethodPreAuthorize("getBranchFinancialData",
                PermissionExpressionConstants.HAS_HQ_FINANCIAL_MANAGE);
        assertMethodPreAuthorize("getConsolidatedFinancialData",
                PermissionExpressionConstants.HAS_HQ_FINANCIAL_MANAGE);
    }

    @Test
    @DisplayName("reports → HAS_HQ_DASHBOARD_VIEW")
    void reports_declareHqDashboardView() throws Exception {
        assertMethodPreAuthorize("getFinancialReports",
                PermissionExpressionConstants.HAS_HQ_DASHBOARD_VIEW);
    }

    private static void assertMethodPreAuthorize(String methodName, String expected)
            throws Exception {
        Method method = null;
        for (Method m : HQErpController.class.getDeclaredMethods()) {
            if (m.getName().equals(methodName)) {
                method = m;
                break;
            }
        }
        assertThat(method).as(methodName).isNotNull();
        PreAuthorize pre = method.getAnnotation(PreAuthorize.class);
        assertThat(pre).as("%s @PreAuthorize", methodName).isNotNull();
        assertThat(pre.value()).isEqualTo(expected);
    }
}
