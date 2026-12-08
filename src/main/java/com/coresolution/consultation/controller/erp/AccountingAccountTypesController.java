package com.coresolution.consultation.controller.erp;

import java.util.List;
import java.util.Map;
import com.coresolution.consultation.dto.AccountTypeForJournalDto;
import com.coresolution.consultation.service.erp.accounting.AccountingService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.controller.BaseApiController;
import org.springframework.http.ResponseEntity;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 분개용 계정과목 목록 API. 기획: docs/project-management/ERP_ACCOUNT_TYPES_FOR_JOURNAL_PLAN.md
 *
 * @author MindGarden
 * @since 2025-03-14
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/erp/accounting")
@RequiredArgsConstructor
@PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
public class AccountingAccountTypesController extends BaseApiController {

    private final AccountingService accountingService;

    
    /**
     * 분개용 계정과목 목록 조회 GET /api/v1/erp/accounting/account-types
     */
    @GetMapping("/account-types")
    public ResponseEntity<?> getAccountTypes(HttpSession session) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<AccountTypeForJournalDto> list = accountingService.getAccountTypesForJournal(tenantId);
        return success(list);
    }
}
