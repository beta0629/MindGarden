package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

/**
 * Domain-2(권한·사용자·테넌트 설정) 경로 한정 권한 선언 스캔.
 *
 * <p>NONE=0 · HARDCODED_ROLE=0 필수 (카탈로그 hasPermission DECLARED).
 * PG OPS-only mutating(POST/PUT/DELETE/test-connection + PATCH) 는
 * {@code @platformOps.check()} 의도적 HARDCODED_ROLE
 * ({@link #OPS_ONLY_HARDCODED_HANDLERS}). 서비스 강제 핸들러는 별도 집계.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("Domain-2 — 엔드포인트 권한 선언 스캔")
class Domain2EndpointPermissionScanTest {

    private static final Path COUNTS_OUT =
            Path.of("/opt/cursor/artifacts/domain2-scan-counts.txt");
    private static final Path REPORT_OUT =
            Path.of("target/security/domain2-endpoint-permission-report.txt");

    /**
     * Domain-2 관리 API 경로 prefix.
     * self-service ({@code /permissions/my-permissions}, {@code /permissions/groups/my} 등) 제외.
     */
    private static final List<String> DOMAIN2_PATH_PREFIXES = List.of(
            "/api/v1/admin/menu-permissions",
            "/api/v1/permissions/groups/grant",
            "/api/v1/permissions/groups/revoke",
            "/api/v1/permissions/groups/batch",
            "/api/v1/permissions/groups/all",
            "/api/v1/permissions/role",
            "/api/v1/permissions/permission/",
            "/api/v1/permissions/codes",
            "/api/v1/permissions/manageable",
            "/api/v1/permissions/role-permissions",
            "/api/v1/permissions/staff",
            "/api/v1/permissions/check",
            "/api/v1/tenant/roles",
            "/api/v1/tenant/common-codes",
            "/api/v1/admin/user-management",
            "/api/v1/admin/users",
            "/api/v1/admin/lifecycle/dormant-users",
            "/api/v1/admin/tenant-sms-settings",
            "/api/v1/admin/kakao-alimtalk-settings",
            "/api/v1/users"
    );

    /** Domain-2 마이그레이션 대상 컨트롤러 (경로 충돌 시 AdminController 등 제외). */
    private static final Set<String> DOMAIN2_CONTROLLER_SIMPLE_NAMES = Set.of(
            "MenuPermissionController",
            "PermissionGroupController",
            "PermissionManagementController",
            "TenantStaffPermissionController",
            "TenantPermissionManagementController",
            "TenantRoleManagementController",
            "TenantRoleController",
            "UserRoleAssignmentController",
            "TenantCommonCodeController",
            "AdminUserController",
            "UserController",
            "AdminUserLifecycleController",
            "AdminLifecycleDormantUsersController",
            "TenantPgConfigurationController",
            "TenantDisplayNameController",
            "TenantMerchantLegalController",
            "AdminTenantSmsSettingsController",
            "AdminTenantKakaoAlimtalkSettingsController"
    );

    /**
     * 컨트롤러는 {@code isAuthenticated()} 로 로그인만 강제하고 ADMIN 판정을 서비스가 수행하는 핸들러.
     * 비관리자 403 도 서비스에서 거부 감사(GRANT_DENIED/REVOKE_DENIED)를 남겨야 하므로
     * {@code hasPermission} 선언 대신 서비스 fail-closed 로 보호한다
     * ({@code TenantStaffPermissionGrantRevokeMvcTest} 가 역할별 403·감사를 고정).
     */
    private static final Set<String> SERVICE_ENFORCED_HANDLERS = Set.of(
            "TenantStaffPermissionController#grant",
            "TenantStaffPermissionController#revoke"
    );

    /**
     * PG OPS-only mutating(POST/PUT/DELETE/test-connection + PATCH) —
     * {@code PG_SENSITIVE_MUTATION_PREAUTHORIZE}(={@code @platformOps.check()})
     * 의도적 HARDCODED_ROLE. 센터 ADMIN 카탈로그와 분리된 플랫폼 OPS 전용 정책.
     */
    private static final Set<String> OPS_ONLY_HARDCODED_HANDLERS = Set.of(
            "TenantPgConfigurationController#createConfiguration",
            "TenantPgConfigurationController#updateConfiguration",
            "TenantPgConfigurationController#deleteConfiguration",
            "TenantPgConfigurationController#testConnection",
            "TenantPgConfigurationController#patchTestMode",
            "TenantPgConfigurationController#patchWebhookSecret"
    );

    /**
     * PR-O — 테넌트 공통코드 GET 은 ADMIN·STAFF 역할 게이트
     * ({@link com.coresolution.consultation.security.PermissionExpressionConstants#HAS_ADMIN_OR_STAFF}).
     * SYSTEM_CONFIGURATION 은 AdminOnly 라 STAFF 읽기에 쓸 수 없어 의도적 HARDCODED_ROLE.
     * mutating 은 계속 HAS_SYSTEM_CONFIGURATION(DECLARED).
     */
    private static final Set<String> MANAGER_READ_HARDCODED_HANDLERS = Set.of(
            "TenantCommonCodeController#getTenantCodeGroups",
            "TenantCommonCodeController#getTenantCodesByGroup"
    );

    @Test
    @DisplayName("domain2 경로 핸들러는 DECLARED 만 (NONE=0, HARDCODED_ROLE=0)")
    void domain2Handlers_areDeclared_hardcodedRoleZero() throws Exception {
        Map<String, HandlerMethod> all = EndpointPermissionDeclarationReportTest.collectAllHandlers();
        Map<String, HandlerMethod> domain2 = new TreeMap<>();
        for (Map.Entry<String, HandlerMethod> e : all.entrySet()) {
            String key = e.getKey();
            String path = key.contains(" ") ? key.substring(key.indexOf(' ') + 1) : key;
            String controller = e.getValue().getMethod().getDeclaringClass().getSimpleName();
            if (DOMAIN2_CONTROLLER_SIMPLE_NAMES.contains(controller) && isDomain2Path(path)) {
                domain2.put(key, e.getValue());
            }
        }
        assertThat(domain2).as("domain2 경로 핸들러가 하나 이상 있어야 함").isNotEmpty();

        Map<EndpointPermissionDeclaration, List<String>> byClass =
                new EnumMap<>(EndpointPermissionDeclaration.class);
        for (EndpointPermissionDeclaration d : EndpointPermissionDeclaration.values()) {
            byClass.put(d, new ArrayList<>());
        }

        List<String> serviceEnforced = new ArrayList<>();
        List<String> opsOnlyHardcoded = new ArrayList<>();
        List<String> managerReadHardcoded = new ArrayList<>();
        for (Map.Entry<String, HandlerMethod> e : domain2.entrySet()) {
            EndpointPermissionDeclaration decl =
                    EndpointPermissionDeclarationReportTest.classify(e.getValue());
            String handler = e.getValue().getMethod().getDeclaringClass().getSimpleName()
                    + "#" + e.getValue().getMethod().getName();
            if (SERVICE_ENFORCED_HANDLERS.contains(handler)) {
                assertThat(decl)
                        .as("서비스 강제 핸들러는 인증 선언(isAuthenticated) 필수: " + handler)
                        .isEqualTo(EndpointPermissionDeclaration.HARDCODED_ROLE);
                serviceEnforced.add(e.getKey() + " :: " + handler + " => SERVICE_ENFORCED");
                continue;
            }
            if (OPS_ONLY_HARDCODED_HANDLERS.contains(handler)) {
                assertThat(decl)
                        .as("PG 민감 OPS-only 핸들러는 HARDCODED_ROLE(ROLE_OPS): " + handler)
                        .isEqualTo(EndpointPermissionDeclaration.HARDCODED_ROLE);
                opsOnlyHardcoded.add(e.getKey() + " :: " + handler + " => OPS_ONLY_HARDCODED");
                continue;
            }
            if (MANAGER_READ_HARDCODED_HANDLERS.contains(handler)) {
                assertThat(decl)
                        .as("관리자·스태프 조회 HARDCODED_ROLE: " + handler)
                        .isEqualTo(EndpointPermissionDeclaration.HARDCODED_ROLE);
                managerReadHardcoded.add(e.getKey() + " :: " + handler + " => MANAGER_READ_HARDCODED");
                continue;
            }
            String line = e.getKey() + " :: " + handler + " => " + decl.name();
            byClass.get(decl).add(line);
        }
        assertThat(serviceEnforced)
                .as("서비스 강제 허용 목록은 실제 핸들러와 일치해야 함")
                .hasSize(SERVICE_ENFORCED_HANDLERS.size());
        assertThat(opsOnlyHardcoded)
                .as("PG OPS-only 허용 목록은 실제 핸들러와 일치해야 함")
                .hasSize(OPS_ONLY_HARDCODED_HANDLERS.size());
        assertThat(managerReadHardcoded)
                .as("관리자·스태프 조회 HARDCODED 허용 목록은 실제 핸들러와 일치해야 함")
                .hasSize(MANAGER_READ_HARDCODED_HANDLERS.size());

        int declared = byClass.get(EndpointPermissionDeclaration.DECLARED).size();
        int pub = byClass.get(EndpointPermissionDeclaration.PUBLIC).size();
        int hardcoded = byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE).size();
        int none = byClass.get(EndpointPermissionDeclaration.NONE).size();

        String counts = "DECLARED=" + declared
                + "\nPUBLIC=" + pub
                + "\nHARDCODED_ROLE=" + hardcoded
                + "\nNONE=" + none
                + "\nSERVICE_ENFORCED=" + serviceEnforced.size()
                + "\nOPS_ONLY_HARDCODED=" + opsOnlyHardcoded.size()
                + "\nMANAGER_READ_HARDCODED=" + managerReadHardcoded.size()
                + "\nTOTAL_DOMAIN2=" + domain2.size()
                + "\n";
        System.out.println(counts);
        Files.createDirectories(COUNTS_OUT.getParent());
        Files.writeString(COUNTS_OUT, counts, StandardCharsets.UTF_8);

        StringBuilder report = new StringBuilder();
        report.append("# Domain-2 endpoint permission report\n");
        report.append(counts).append('\n');
        for (EndpointPermissionDeclaration d : EndpointPermissionDeclaration.values()) {
            report.append("## ").append(d.name()).append('\n');
            for (String line : byClass.get(d)) {
                report.append(line).append('\n');
            }
            report.append('\n');
        }
        report.append("## SERVICE_ENFORCED\n");
        for (String line : serviceEnforced) {
            report.append(line).append('\n');
        }
        report.append("## OPS_ONLY_HARDCODED\n");
        for (String line : opsOnlyHardcoded) {
            report.append(line).append('\n');
        }
        report.append("## MANAGER_READ_HARDCODED\n");
        for (String line : managerReadHardcoded) {
            report.append(line).append('\n');
        }
        Files.createDirectories(REPORT_OUT.getParent());
        Files.writeString(REPORT_OUT, report.toString(), StandardCharsets.UTF_8);

        assertThat(byClass.get(EndpointPermissionDeclaration.NONE))
                .as("domain2 NONE 잔여\n" + String.join("\n",
                        byClass.get(EndpointPermissionDeclaration.NONE)))
                .isEmpty();
        assertThat(hardcoded)
                .as("domain2 HARDCODED_ROLE 잔여\n" + String.join("\n",
                        byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE)))
                .isEqualTo(0);
    }

    private static boolean isDomain2Path(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        // 자기권한 조회/체크는 domain2 관리 스캔에서 제외
        if (path.startsWith("/api/v1/permissions/my-permissions")
                || path.startsWith("/api/v1/permissions/check-permission")
                || path.startsWith("/api/v1/permissions/groups/my")
                || path.startsWith("/api/v1/permissions/groups/check")
                || path.startsWith("/api/v1/permissions/groups/level")) {
            return false;
        }
        // /api/v1/users 자기서비스(주소·프로필·EULA)는 UserController 관리 경로와 분리
        if (path.startsWith("/api/v1/users/addresses")
                || path.startsWith("/api/v1/users/profile")
                || path.startsWith("/api/v1/users/me/")) {
            return false;
        }
        if (isTenantScopedDomain2(path)) {
            return true;
        }
        for (String prefix : DOMAIN2_PATH_PREFIXES) {
            if (path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTenantScopedDomain2(String path) {
        if (!path.startsWith("/api/v1/tenants/")) {
            return false;
        }
        return path.contains("/roles")
                || path.contains("/name")
                || path.contains("/merchant-legal")
                || path.contains("/pg-configurations");
    }
}
