package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * SalaryManagementController 카탈로그 {@code SALARY_MANAGE} 선언 회귀.
 *
 * <p>HTTP 역할 매트릭스는 {@code MoneyDomainRoleMatrixMvcTest}.</p>
 *
 * @author MindGarden
 * @since 2026-09-08
 */
@DisplayName("SalaryManagementController — SALARY_MANAGE 카탈로그 선언")
class SalaryManagementControllerAuthzTest {

    @Test
    @DisplayName("클래스 @PreAuthorize = HAS_SALARY_MANAGE")
    void classDeclaresSalaryManage() {
        PreAuthorize pre = SalaryManagementController.class.getAnnotation(PreAuthorize.class);
        assertThat(pre).isNotNull();
        assertThat(pre.value()).isEqualTo(PermissionExpressionConstants.HAS_SALARY_MANAGE);
    }

    @Test
    @DisplayName("SALARY_MANAGE 는 ErpRestricted (STAFF fail-closed)")
    void salaryManage_isErpRestricted() {
        assertThat(ErpRestrictedPermissions.isErpRestricted(ErpRestrictedPermissions.SALARY_MANAGE))
                .isTrue();
    }
}
