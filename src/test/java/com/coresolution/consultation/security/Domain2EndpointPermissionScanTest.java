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
 * <p>NONE=0 필수. HARDCODED_ROLE 은 의도적 OPS·인증전용(portone-client-config)만 허용.</p>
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

    /** 의도적 HARDCODED_ROLE (플랫폼 OPS / 공개 클라이언트 설정). */
    private static final Set<String> ALLOWED_HARDCODED_PATH_MARKERS = Set.of(
            "/test-mode",
            "/webhook-secret",
            "/active/portone-client-config"
    );

    /** Domain-2 마이그레이션 대상 컨트롤러 (경로 충돌 시 AdminController 등 제외). */
    private static final Set<String> DOMAIN2_CONTROLLER_SIMPLE_NAMES = Set.of(
            "MenuPermissionController",
            "PermissionGroupController",
            "PermissionManagementController",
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

    @Test
    @DisplayName("domain2 경로 핸들러는 DECLARED (OPS·portone 만 HARDCODED 허용, NONE=0)")
    void domain2Handlers_areDeclaredOrDocumentedHardcoded() throws Exception {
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

        List<String> unexpectedHardcoded = new ArrayList<>();
        for (Map.Entry<String, HandlerMethod> e : domain2.entrySet()) {
            EndpointPermissionDeclaration decl =
                    EndpointPermissionDeclarationReportTest.classify(e.getValue());
            String handler = e.getValue().getMethod().getDeclaringClass().getSimpleName()
                    + "#" + e.getValue().getMethod().getName();
            String line = e.getKey() + " :: " + handler + " => " + decl.name();
            byClass.get(decl).add(line);

            if (decl == EndpointPermissionDeclaration.HARDCODED_ROLE
                    && !isAllowedHardcoded(e.getKey())) {
                unexpectedHardcoded.add(line);
            }
        }

        int declared = byClass.get(EndpointPermissionDeclaration.DECLARED).size();
        int pub = byClass.get(EndpointPermissionDeclaration.PUBLIC).size();
        int hardcoded = byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE).size();
        int none = byClass.get(EndpointPermissionDeclaration.NONE).size();

        String counts = "DECLARED=" + declared
                + "\nPUBLIC=" + pub
                + "\nHARDCODED_ROLE=" + hardcoded
                + "\nNONE=" + none
                + "\nTOTAL_DOMAIN2=" + domain2.size()
                + "\nALLOWED_HARDCODED_ROLE=" + (hardcoded - unexpectedHardcoded.size())
                + "\nUNEXPECTED_HARDCODED_ROLE=" + unexpectedHardcoded.size()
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
        if (!byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE).isEmpty()) {
            report.append("## DOCUMENTED_HARDCODED_ROLE\n");
            report.append("OPS-only: PATCH .../test-mode, PATCH .../webhook-secret\n");
            report.append("Authenticated client config: GET .../active/portone-client-config\n\n");
        }
        Files.createDirectories(REPORT_OUT.getParent());
        Files.writeString(REPORT_OUT, report.toString(), StandardCharsets.UTF_8);

        assertThat(byClass.get(EndpointPermissionDeclaration.NONE))
                .as("domain2 NONE 잔여\n" + String.join("\n",
                        byClass.get(EndpointPermissionDeclaration.NONE)))
                .isEmpty();
        assertThat(unexpectedHardcoded)
                .as("domain2 비허용 HARDCODED_ROLE\n" + String.join("\n", unexpectedHardcoded))
                .isEmpty();
    }

    private static boolean isAllowedHardcoded(String handlerKey) {
        String path = handlerKey.contains(" ")
                ? handlerKey.substring(handlerKey.indexOf(' ') + 1)
                : handlerKey;
        for (String marker : ALLOWED_HARDCODED_PATH_MARKERS) {
            if (path.contains(marker)) {
                return true;
            }
        }
        return false;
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
