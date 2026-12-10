package com.coresolution.consultation.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.core.dto.ErrorResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Spring Access Denied → DENIAL_ADMIN_READ_ONLY / DENIAL_MANAGER_READ_ONLY 판별 회귀.
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
@DisplayName("AccessDeniedFallbackResolver — GET PreAuthorize 판별")
class AccessDeniedFallbackResolverTest {

    private final GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler();

    @ParameterizedTest(name = "GET + {0} → DENIAL_ADMIN_READ_ONLY")
    @ValueSource(strings = {
            "hasRole('ADMIN')",
            "hasAnyRole('ADMIN')",
            "hasAuthority('ROLE_ADMIN')",
            "hasAnyAuthority('ROLE_ADMIN')",
            "hasPermission(null, 'STATISTICS_VIEW')",
            "hasRole('ADMIN') or hasRole('OPS')"
    })
    @DisplayName("ADMIN-only·hasPermission·모호 GET → 관리자만 조회")
    void getAdminOnly_orAmbiguous_adminReadOnly(String expression) {
        assertThat(AccessDeniedFallbackResolver.resolveSpringAccessDeniedFallback("GET", expression))
                .isEqualTo(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
    }

    @ParameterizedTest(name = "GET + {0} → DENIAL_MANAGER_READ_ONLY")
    @ValueSource(strings = {
            "hasAnyRole('ADMIN', 'STAFF')",
            "hasAnyRole('ADMIN','STAFF')",
            "hasRole('ADMIN') or hasRole('STAFF')",
            "hasAnyAuthority('ROLE_ADMIN', 'ROLE_STAFF')"
    })
    @DisplayName("ADMIN|STAFF GET → 관리자 또는 스태프만 조회")
    void getManagerRoles_managerReadOnly(String expression) {
        assertThat(AccessDeniedFallbackResolver.resolveSpringAccessDeniedFallback("GET", expression))
                .isEqualTo(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
    }

    @ParameterizedTest(name = "{0} → DENIAL_MANAGER_READ_ONLY (비-GET)")
    @CsvSource({
            "POST, hasRole('ADMIN')",
            "PUT, hasAnyRole('ADMIN', 'STAFF')",
            "DELETE, hasAuthority('ROLE_ADMIN')"
    })
    @DisplayName("비-GET 은 기존 매니저 조회 거부 fallback 유지")
    void nonGet_keepsManagerReadOnly(String method, String expression) {
        assertThat(AccessDeniedFallbackResolver.resolveSpringAccessDeniedFallback(method, expression))
                .isEqualTo(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
    }

    @Test
    @DisplayName("GET + 표현식 없음 → DENIAL_ADMIN_READ_ONLY")
    void getWithoutExpression_adminReadOnly() {
        assertThat(AccessDeniedFallbackResolver.resolveSpringAccessDeniedFallback("GET", null))
                .isEqualTo(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        assertThat(AccessDeniedFallbackResolver.resolveSpringAccessDeniedFallback("GET", "  "))
                .isEqualTo(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
    }

    @Test
    @DisplayName("GlobalExceptionHandler — STAFF 가 ADMIN-only GET Access Denied 시 DENIAL_ADMIN_READ_ONLY")
    void handler_staffOnAdminOnlyGet_usesAdminReadOnlyCopy() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/admin/audit-logs");
        HandlerMethod handlerMethod = new HandlerMethod(new AdminOnlyGetProbe(),
                AdminOnlyGetProbe.class.getDeclaredMethod("list"));
        request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE, handlerMethod);

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleAccessDenied(
                new AccessDeniedException(ClientMessageSanitizer.SPRING_ACCESS_DENIED_ENGLISH),
                request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage())
                .isEqualTo(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
    }

    @Test
    @DisplayName("GlobalExceptionHandler — ADMIN|STAFF GET Access Denied 시 DENIAL_MANAGER_READ_ONLY")
    void handler_managerGet_usesManagerReadOnlyCopy() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "GET", "/api/v1/schedules/monthly-consultant-counts");
        HandlerMethod handlerMethod = new HandlerMethod(new ManagerGetProbe(),
                ManagerGetProbe.class.getDeclaredMethod("counts"));
        request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE, handlerMethod);

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleAccessDenied(
                new AccessDeniedException("Access Denied"),
                request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage())
                .isEqualTo(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
    }

    @Test
    @DisplayName("명시적 DENIAL_ADMIN_READ_ONLY 예외 메시지는 그대로 통과")
    void handler_explicitAdminDenial_passthrough() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/admin/refund-statistics");
        ResponseEntity<ErrorResponse> response = exceptionHandler.handleAccessDenied(
                new AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY),
                request);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage())
                .isEqualTo(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
    }

    static final class AdminOnlyGetProbe {
        @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
        public void list() {
            // probe
        }
    }

    static final class ManagerGetProbe {
        @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
        public void counts() {
            // probe
        }
    }
}
