package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Phase-1 권한 매트릭스 테스트 스켈레톤.
 *
 * <p>의도 매트릭스(카탈로그 기반 생성 전 단계):</p>
 * <ul>
 *   <li>unauthenticated → 401 (보호 API)</li>
 *   <li>authenticated but lacking permission → 403</li>
 *   <li>granted permission → 200 (또는 해당 성공 코드)</li>
 * </ul>
 *
 * <p><b>후속(카탈로그 구동)</b>: common_codes / role_permissions 카탈로그에서
 * (endpoint, permissionCode, roles) 행을 읽어 본 클래스의 케이스를 생성한다.
 * Phase-1 에서는 대표 엔드포인트 목록만 고정하고, 실제 MockMvc 호출은
 * 보안 컨텍스트 배선이 갖춰진 뒤 활성화한다.</p>
 *
 * <p>CI: 기본은 스켈레톤 메타 테스트만 실행해 green 유지.
 * 실제 HTTP 매트릭스는 {@code -Dmindgarden.security.permission-matrix.http=true}
 * 일 때만 시도하며, 아직 배선 전이므로 {@link Disabled} 로 둔다.</p>
 *
 * <p>대표 엔드포인트는 <em>이미 존재하는</em> 안정 경로만 고른다
 * (신규 비즈니스 API 추가 없음).</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("Phase-1 권한 매트릭스 스켈레톤")
class PermissionMatrixSkeletonTest {

    /**
     * 카탈로그 생성기가 나중에 채울 대표 행.
     * path / method / expectedPermissionCode(또는 PUBLIC) / notes.
     */
    static final List<Map<String, String>> REPRESENTATIVE_CATALOG = List.of(
            Map.of(
                    "method", "GET",
                    "path", "/api/v1/health/server",
                    "permission", "PUBLIC",
                    "notes", "SecurityConfig permitAll 후보 — @PublicEndpoint 표기 후속"),
            Map.of(
                    "method", "GET",
                    "path", "/api/v1/health/actuator",
                    "permission", "PUBLIC",
                    "notes", "헬스 액추에이터 공개 경로"),
            Map.of(
                    "method", "GET",
                    "path", "/api/v1/tenants/{tenantId}/erd",
                    "permission", "HARDCODED_ROLE→DECLARED 후보",
                    "notes", "ErdController @PreAuthorize(isAuthenticated()) — 이후 권한 코드로 치환"),
            Map.of(
                    "method", "GET",
                    "path", "/actuator/health",
                    "permission", "PUBLIC",
                    "notes", "Actuator health permitAll")
    );

    @Test
    @DisplayName("스켈레톤 카탈로그가 비어 있지 않고 필수 키를 가진다 (CI green)")
    void skeletonCatalog_isWellFormed() {
        assertThat(REPRESENTATIVE_CATALOG).isNotEmpty();
        for (Map<String, String> row : REPRESENTATIVE_CATALOG) {
            assertThat(row).containsKeys("method", "path", "permission", "notes");
            assertThat(row.get("path")).startsWith("/");
        }
    }

    @Test
    @DisplayName("인벤토리 스캐너 리포트 경로 상수와 enforce 플래그 이름이 문서와 일치")
    void enforceFlag_andScannerPackage_areStable() {
        assertThat(EndpointPermissionEnforceFlag.SYSTEM_PROPERTY)
                .isEqualTo("mindgarden.security.endpoint-permission.enforce");
        assertThat(EndpointPermissionEnforceFlag.ENV_VARIABLE)
                .isEqualTo("MINDGARDEN_SECURITY_ENDPOINT_PERMISSION_ENFORCE");
        assertThat(EndpointPermissionEnforceFlag.isEnforceEnabled()).isFalse();
    }

    /**
     * 후속: MockMvc 로 unauthenticated→401 / lacking→403 / granted→200.
     * Phase-1 에서는 실행하지 않는다 (플래킹·무거운 컨텍스트 방지).
     */
    @Test
    @Disabled("Phase-2+: MockMvc 보안 컨텍스트 + PermissionEvaluator 배선 후 활성화")
    @EnabledIfSystemProperty(named = "mindgarden.security.permission-matrix.http", matches = "true")
    @DisplayName("[후속] 대표 보호 API — 미인증 401 / 권한없음 403 / 부여 200")
    void representativeProtectedEndpoint_matrixHttp() {
        // 카탈로그 예:
        // mockMvc.perform(get("/api/v1/tenants/t1/erd").header("X-Tenant-Id", "t1"))
        //     .andExpect(status().isUnauthorized());
        // withUser lacking permission → 403
        // withUser granted → 200
        assertThat(REPRESENTATIVE_CATALOG).isNotEmpty();
    }
}
