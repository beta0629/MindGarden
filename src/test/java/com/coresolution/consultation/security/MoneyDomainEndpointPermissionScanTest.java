package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

/**
 * Money domain 경로 한정 권한 선언 스캔 — NONE/HARDCODED_ROLE 잔여 시 실패.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("Money domain — 엔드포인트 권한 선언 스캔")
class MoneyDomainEndpointPermissionScanTest {

    private static final Path COUNTS_OUT =
            Path.of("/opt/cursor/artifacts/money-domain-scan-counts.txt");
    private static final Path REPORT_OUT =
            Path.of("target/security/money-domain-endpoint-permission-report.txt");

    private static final List<String> MONEY_PATH_PREFIXES = List.of(
            "/api/v1/erp",
            "/api/v1/payments",
            "/api/v1/accounts",
            "/api/v1/admin/salary",
            "/api/v1/admin/salary-batch",
            "/api/v1/admin/salary-config",
            "/api/v1/consultants/me/salary",
            "/api/v1/hq/erp",
            "/api/v1/admin/discount-accounting",
            "/api/v1/admin/plsql-accounting",
            "/api/v1/admin/plsql-discount-accounting",
            "/api/v1/admin/discounts",
            "/api/v1/admin/refund",
            "/api/v1/admin/financial-transactions",
            "/api/v1/admin/mappings/{id}/partial-refund",
            "/api/v1/academy/settlements",
            "/api/v1/test/payment"
    );

    @Test
    @DisplayName("money 경로 핸들러는 DECLARED 또는 PUBLIC 만 (NONE/HARDCODED_ROLE 없음)")
    void moneyDomainHandlers_areDeclaredOrPublic() throws Exception {
        Map<String, HandlerMethod> all = EndpointPermissionDeclarationReportTest.collectAllHandlers();
        Map<String, HandlerMethod> money = new TreeMap<>();
        for (Map.Entry<String, HandlerMethod> e : all.entrySet()) {
            String key = e.getKey();
            String path = key.contains(" ") ? key.substring(key.indexOf(' ') + 1) : key;
            if (isMoneyPath(path)) {
                money.put(key, e.getValue());
            }
        }
        assertThat(money).as("money 경로 핸들러가 하나 이상 있어야 함").isNotEmpty();

        Map<EndpointPermissionDeclaration, List<String>> byClass =
                new EnumMap<>(EndpointPermissionDeclaration.class);
        for (EndpointPermissionDeclaration d : EndpointPermissionDeclaration.values()) {
            byClass.put(d, new ArrayList<>());
        }

        for (Map.Entry<String, HandlerMethod> e : money.entrySet()) {
            EndpointPermissionDeclaration decl =
                    EndpointPermissionDeclarationReportTest.classify(e.getValue());
            String handler = e.getValue().getMethod().getDeclaringClass().getSimpleName()
                    + "#" + e.getValue().getMethod().getName();
            byClass.get(decl).add(e.getKey() + " :: " + handler + " => " + decl.name());
        }

        int declared = byClass.get(EndpointPermissionDeclaration.DECLARED).size();
        int pub = byClass.get(EndpointPermissionDeclaration.PUBLIC).size();
        int hardcoded = byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE).size();
        int none = byClass.get(EndpointPermissionDeclaration.NONE).size();

        String counts = "DECLARED=" + declared
                + "\nPUBLIC=" + pub
                + "\nHARDCODED_ROLE=" + hardcoded
                + "\nNONE=" + none
                + "\nTOTAL_MONEY=" + money.size()
                + "\n";
        System.out.println(counts);
        Files.createDirectories(COUNTS_OUT.getParent());
        Files.writeString(COUNTS_OUT, counts, StandardCharsets.UTF_8);

        StringBuilder report = new StringBuilder();
        report.append("# Money domain endpoint permission report\n");
        report.append(counts).append('\n');
        for (EndpointPermissionDeclaration d : EndpointPermissionDeclaration.values()) {
            report.append("## ").append(d.name()).append('\n');
            for (String line : byClass.get(d)) {
                report.append(line).append('\n');
            }
            report.append('\n');
        }
        Files.createDirectories(REPORT_OUT.getParent());
        Files.writeString(REPORT_OUT, report.toString(), StandardCharsets.UTF_8);

        assertThat(byClass.get(EndpointPermissionDeclaration.NONE))
                .as("money NONE 잔여\n" + String.join("\n",
                        byClass.get(EndpointPermissionDeclaration.NONE)))
                .isEmpty();
        assertThat(byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE))
                .as("money HARDCODED_ROLE 잔여\n" + String.join("\n",
                        byClass.get(EndpointPermissionDeclaration.HARDCODED_ROLE)))
                .isEmpty();
    }

    private static boolean isMoneyPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        // 계좌 연동(소셜/인증)은 money ERP 계좌 관리와 무관
        if (path.startsWith("/api/v1/accounts/integration")) {
            return false;
        }
        if (path.contains("/partial-refund")) {
            return true;
        }
        if (path.startsWith("/api/v1/consultants/me/salary-calculations")) {
            return true;
        }
        for (String prefix : MONEY_PATH_PREFIXES) {
            String normalized = prefix.replace("{id}", "");
            if (path.startsWith(normalized)) {
                return true;
            }
        }
        return false;
    }
}

