package mindgarden.security.moneyprobe;

import java.util.Map;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.consultation.security.PublicEndpoint;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Money domain 역할×엔드포인트 매트릭스용 프로브 컨트롤러.
 *
 * <p>실 컨트롤러와 동일한 경로·{@code @PreAuthorize}/{@code @PublicEndpoint} 선언을 복제해
 * {@code CatalogPermissionEvaluator} 배선만 검증한다. 선언 커버리지는
 * {@code MoneyDomainEndpointPermissionScanTest} 가 실 핸들러로 검사한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Configuration
public class MoneyDomainProbeControllers {

    private static ResponseEntity<Map<String, Object>> ok() {
        return ResponseEntity.ok(Map.of("success", true));
    }

    @RestController
    @RequestMapping("/api/v1/erp/settlement")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class SettlementProbe {
        @GetMapping("/rules")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/rules")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/erp/accounting/ledgers")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class LedgerProbe {
        @GetMapping
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/erp/accounting/entries")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class AccountingProbe {
        @GetMapping
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/erp/accounting/statements")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class FinancialStatementProbe {
        @GetMapping("/income")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/erp/accounting")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class AccountingAccountTypesProbe {
        @GetMapping("/account-types")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/backfill-journal-entries")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/erp")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class ErpProbe {
        @GetMapping("/items")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/items")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }

        @GetMapping("/finance/tax-monthly-series")
        @PreAuthorize(PermissionExpressionConstants.HAS_TAX_MANAGE)
        ResponseEntity<Map<String, Object>> tax() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/accounts")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class AccountProbe {
        @GetMapping("/active")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/discount-accounting")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class DiscountAccountingProbe {
        @GetMapping("/1")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/plsql-accounting")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class PlSqlAccountingProbe {
        @GetMapping("/status")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/validate-amount")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/hq/erp")
    static class HqErpProbe {
        @GetMapping("/consolidated")
        @PreAuthorize(PermissionExpressionConstants.HAS_HQ_FINANCIAL_MANAGE)
        ResponseEntity<Map<String, Object>> consolidated() {
            return ok();
        }

        @GetMapping("/reports")
        @PreAuthorize(PermissionExpressionConstants.HAS_HQ_DASHBOARD_VIEW)
        ResponseEntity<Map<String, Object>> reports() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/salary")
    @PreAuthorize(PermissionExpressionConstants.HAS_SALARY_MANAGE)
    static class SalaryManagementProbe {
        @GetMapping("/calculation-period")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/calculate")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/salary-batch")
    @PreAuthorize(PermissionExpressionConstants.HAS_SALARY_MANAGE)
    static class SalaryBatchProbe {
        @GetMapping("/status")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/execute")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/salary-config")
    @PreAuthorize(PermissionExpressionConstants.HAS_SALARY_MANAGE)
    static class SalaryConfigProbe {
        @GetMapping("/settings")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/settings")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/consultants/me")
    @PreAuthorize(PermissionExpressionConstants.HAS_SALARY_VIEW_OWN)
    static class ConsultantSalarySelfProbe {
        @GetMapping("/salary-calculations")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/payments")
    static class PaymentProbe {
        @GetMapping
        @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_MANAGE)
        ResponseEntity<Map<String, Object>> getAll() {
            return ok();
        }

        @PostMapping
        @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_MANAGE)
        ResponseEntity<Map<String, Object>> create() {
            return ok();
        }

        @GetMapping("/pay-own-1")
        @PreAuthorize(PermissionExpressionConstants.HAS_PAYMENT_VIEW_OWN)
        ResponseEntity<Map<String, Object>> getOwn() {
            return ok();
        }

        @GetMapping("/payer/500")
        @PreAuthorize(PermissionExpressionConstants.HAS_PAYMENT_VIEW_OWN)
        ResponseEntity<Map<String, Object>> getByPayer() {
            return ok();
        }

        @PostMapping("/pay-own-1/verify")
        @PreAuthorize(PermissionExpressionConstants.HAS_PAYMENT_VIEW_OWN)
        ResponseEntity<Map<String, Object>> verifyOwn() {
            return ok();
        }

        @PostMapping("/x/refund")
        @PreAuthorize(PermissionExpressionConstants.HAS_REFUND_MANAGE)
        ResponseEntity<Map<String, Object>> refund() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/payments")
    @PublicEndpoint(reason = "PortOne V2 signature-verified payment webhook; SecurityConfig permitAll")
    static class PortOneWebhookProbe {
        @PostMapping("/webhooks/portone/v2")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/test/payment")
    @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_MANAGE)
    static class PaymentTestProbe {
        @GetMapping("/health")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/create")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin")
    static class AdminMoneyProbe {
        @GetMapping("/refund-history")
        @PreAuthorize(PermissionExpressionConstants.HAS_REFUND_MANAGE)
        ResponseEntity<Map<String, Object>> refundHistory() {
            return ok();
        }

        @PostMapping("/mappings/1/partial-refund")
        @PreAuthorize(PermissionExpressionConstants.HAS_REFUND_MANAGE)
        ResponseEntity<Map<String, Object>> partialRefund() {
            return ok();
        }

        @GetMapping("/financial-transactions")
        @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_VIEW)
        ResponseEntity<Map<String, Object>> financialTx() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/discounts")
    @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_MANAGE)
    static class DiscountProbe {
        @GetMapping("/available")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/apply")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/plsql-discount-accounting")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class PlSqlDiscountAccountingProbe {
        @GetMapping("/status")
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/apply")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/academy/settlements")
    @PreAuthorize(PermissionExpressionConstants.HAS_ERP_ACCESS)
    static class AcademySettlementProbe {
        @GetMapping
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PostMapping("/calculate")
        ResponseEntity<Map<String, Object>> post() {
            return ok();
        }
    }
}
