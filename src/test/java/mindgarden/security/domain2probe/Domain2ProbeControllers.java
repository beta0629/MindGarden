package mindgarden.security.domain2probe;

import java.util.Map;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.core.util.OpsPermissionUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Domain-2 역할×엔드포인트 매트릭스용 프로브 컨트롤러.
 *
 * <p>실 컨트롤러와 동일 경로·{@code @PreAuthorize} 를 복제해
 * {@code CatalogPermissionEvaluator} 배선만 검증한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Configuration
public class Domain2ProbeControllers {

    private static ResponseEntity<Map<String, Object>> ok() {
        return ResponseEntity.ok(Map.of("success", true));
    }

    @RestController
    @RequestMapping("/api/v1/admin/menu-permissions")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    static class MenuPermissionProbe {
        @GetMapping("/roles/ADMIN")
        ResponseEntity<Map<String, Object>> list() {
            return ok();
        }

        @PostMapping("/grant")
        ResponseEntity<Map<String, Object>> grant() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/tenant/roles")
    @PreAuthorize(PermissionExpressionConstants.HAS_USER_ROLE_MANAGEMENT)
    static class TenantRolesProbe {
        @GetMapping
        ResponseEntity<Map<String, Object>> list() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/user-management")
    @PreAuthorize(PermissionExpressionConstants.HAS_USER_MANAGE)
    static class AdminUserManageProbe {
        @GetMapping
        ResponseEntity<Map<String, Object>> list() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/users")
    @PreAuthorize(PermissionExpressionConstants.HAS_USER_MANAGE)
    static class UserManageProbe {
        @GetMapping("/email/sample@example.com")
        ResponseEntity<Map<String, Object>> byEmail() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/tenant/common-codes")
    @PreAuthorize(PermissionExpressionConstants.HAS_SYSTEM_CONFIGURATION)
    static class TenantCommonCodesProbe {
        @GetMapping("/groups")
        ResponseEntity<Map<String, Object>> groups() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/tenants/tenant-domain2/pg-configurations")
    static class TenantPgConfigProbe {
        @GetMapping
        @PreAuthorize(PermissionExpressionConstants.HAS_SYSTEM_CONFIGURATION)
        ResponseEntity<Map<String, Object>> list() {
            return ok();
        }

        @PatchMapping("/cfg-1/test-mode")
        @PreAuthorize(PermissionExpressionConstants.PG_SENSITIVE_MUTATION_PREAUTHORIZE)
        ResponseEntity<Map<String, Object>> patchTestMode() {
            return ok();
        }

        @PatchMapping("/cfg-1/webhook-secret")
        @PreAuthorize(PermissionExpressionConstants.PG_SENSITIVE_MUTATION_PREAUTHORIZE)
        ResponseEntity<Map<String, Object>> patchWebhookSecret() {
            return ok();
        }

        @GetMapping("/active/portone-client-config")
        @PreAuthorize(PermissionExpressionConstants.HAS_SYSTEM_CONFIGURATION)
        ResponseEntity<Map<String, Object>> portoneClientConfig() {
            return ok();
        }
    }

    /**
     * 온보딩 OPS 변경 — 실 컨트롤러와 같이 {@link OpsPermissionUtils#requireOps()} fail-closed.
     */
    @RestController
    @RequestMapping("/api/v1/ops/onboarding")
    static class OpsOnboardingProbe {
        @PutMapping("/requests/req-1")
        ResponseEntity<Map<String, Object>> putRequest() {
            OpsPermissionUtils.requireOps();
            return ok();
        }
    }

    /**
     * 플랫폼 요금제 — 실 {@code PricingPlanOpsController} 와 동일 requireOps.
     */
    @RestController
    @RequestMapping("/api/v1/ops/plans")
    static class PricingPlanOpsProbe {
        @GetMapping
        ResponseEntity<Map<String, Object>> list() {
            OpsPermissionUtils.requireOps();
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/admin/tenant-sms-settings")
    @PreAuthorize(PermissionExpressionConstants.HAS_SYSTEM_NOTIFICATION_MANAGE)
    static class TenantSmsProbe {
        @GetMapping
        ResponseEntity<Map<String, Object>> get() {
            return ok();
        }

        @PutMapping
        ResponseEntity<Map<String, Object>> put() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/permissions/groups")
    static class PermissionGroupProbe {
        @PostMapping("/grant")
        @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
        ResponseEntity<Map<String, Object>> grant() {
            return ok();
        }
    }

    @RestController
    @RequestMapping("/api/v1/permissions")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    static class PermissionCatalogReadProbe {
        @GetMapping("/codes")
        ResponseEntity<Map<String, Object>> codes() {
            return ok();
        }

        @GetMapping("/role/STAFF")
        ResponseEntity<Map<String, Object>> roleStaff() {
            return ok();
        }

        @PostMapping("/role-permissions")
        ResponseEntity<Map<String, Object>> setRolePermissions() {
            return ok();
        }
    }
}
