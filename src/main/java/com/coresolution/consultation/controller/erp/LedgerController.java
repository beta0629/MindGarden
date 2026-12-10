package com.coresolution.consultation.controller.erp;

import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.consultation.entity.erp.accounting.Ledger;
import com.coresolution.consultation.service.erp.accounting.LedgerService;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.consultation.entity.User;
import com.coresolution.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpSession;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 원장 Controller
 * 표준 문서: docs/standards/ERP_ADVANCEMENT_STANDARD.md
 * API 설계 표준: docs/standards/API_DESIGN_STANDARD.md
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/erp/accounting/ledgers")
@RequiredArgsConstructor
@PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
public class LedgerController extends BaseApiController {
    
    private final LedgerService ledgerService;
    private final ResourceOwnerAccessGuard resourceOwnerAccessGuard;
    
        
    /**
     * 계정별 원장 조회
     * GET /api/v1/erp/accounting/ledgers/account/{accountId}
     * 표준 문서: docs/standards/ERP_ADVANCEMENT_STANDARD.md
     */
    @GetMapping("/account/{accountId}")
    public ResponseEntity<?> getLedgersByAccount(@PathVariable Long accountId, HttpSession session) {
        resourceOwnerAccessGuard.requireLedgerAccountAccess(session, accountId);
        
        String tenantId = TenantContextHolder.getRequiredTenantId();
        log.info("계정별 원장 조회: tenantId={}, accountId={}", tenantId, accountId);
        
        List<Ledger> ledgers = ledgerService.getLedgersByAccount(tenantId, accountId);
        return success(ledgers);
    }
    
    /**
     * 기간별 원장 조회
     * GET /api/v1/erp/accounting/ledgers/period?startDate=2025-01-01&endDate=2025-12-31
     * 표준 문서: docs/standards/ERP_ADVANCEMENT_STANDARD.md
     */
    @GetMapping("/period")
    public ResponseEntity<?> getLedgersByPeriod(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            HttpSession session) {
        
        String tenantId = TenantContextHolder.getRequiredTenantId();
        log.info("기간별 원장 조회: tenantId={}, startDate={}, endDate={}", tenantId, startDate, endDate);
        
        List<Ledger> ledgers = ledgerService.getLedgersByPeriod(tenantId, startDate, endDate);
        return success(ledgers);
    }
    
    /**
     * 계정 잔액 조회
     * GET /api/v1/erp/accounting/ledgers/balance/{accountId}?asOfDate=2025-12-31
     * 표준 문서: docs/standards/ERP_ADVANCEMENT_STANDARD.md
     */
    @GetMapping("/balance/{accountId}")
    public ResponseEntity<?> getAccountBalance(
            @PathVariable Long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
            HttpSession session) {
        resourceOwnerAccessGuard.requireLedgerAccountAccess(session, accountId);
        
        String tenantId = TenantContextHolder.getRequiredTenantId();
        
        // asOfDate가 없으면 오늘 날짜 사용
        if (asOfDate == null) {
            asOfDate = LocalDate.now();
        }
        
        log.info("계정 잔액 조회: tenantId={}, accountId={}, asOfDate={}", tenantId, accountId, asOfDate);
        
        BigDecimal balance = ledgerService.getAccountBalance(tenantId, accountId, asOfDate);
        return success(balance);
    }
}

