package com.coresolution.consultation.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * 운영 CSRF 면제 목록 회귀 가드 — 관리자 강제 로그아웃은 CSRF 보호 대상이어야 한다.
 *
 * @author CoreSolution
 * @since 2026-09-30
 */
@DisplayName("SecurityConfig 운영 CSRF 면제 목록")
class SecurityConfigCsrfIgnoredMatchersTest {

    private static final String ADMIN_FORCE_LOGOUT_PATH = "/api/v1/admin/sessions/force-logout";

    private static boolean isCsrfIgnored(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        RequestMatcher[] matchers = SecurityConfig.csrfIgnoredRequestMatchers();
        return Arrays.stream(matchers).anyMatch(matcher -> matcher.matches(request));
    }

    @Test
    @DisplayName("세션 쿠키 POST /api/v1/admin/sessions/force-logout 는 CSRF 면제 아님")
    void adminForceLogout_isNotCsrfIgnored() {
        assertThat(isCsrfIgnored("POST", ADMIN_FORCE_LOGOUT_PATH)).isFalse();
    }

    @Test
    @DisplayName("기존 인증 API(/api/v1/auth/login) 면제는 유지 — 목록 자체 무력화 방지")
    void authLogin_remainsCsrfIgnored() {
        assertThat(isCsrfIgnored("POST", "/api/v1/auth/login")).isTrue();
    }

    @Test
    @DisplayName("재무 거래 DELETE(v1·레거시)는 CSRF 면제 아님 — 돈 경로 면제 제거")
    void financeTransactionDelete_isNotCsrfIgnored() {
        assertThat(isCsrfIgnored("DELETE", "/api/v1/erp/finance/transactions/123")).isFalse();
        assertThat(isCsrfIgnored("DELETE", "/api/erp/finance/transactions/123")).isFalse();
    }

    @Test
    @DisplayName("레거시 /api/admin/mappings/** 는 CSRF 면제 아님")
    void legacyAdminMappings_isNotCsrfIgnored() {
        assertThat(isCsrfIgnored("POST", "/api/admin/mappings")).isFalse();
        assertThat(isCsrfIgnored("PUT", "/api/admin/mappings/1/confirm-payment")).isFalse();
        assertThat(isCsrfIgnored("POST", "/api/v1/admin/mappings")).isFalse();
    }

    @Test
    @DisplayName("OPS 온보딩 처리(/api/v1/ops/onboarding/**) 세션 요청은 CSRF 면제 아님")
    void opsOnboarding_isNotCsrfIgnored() {
        assertThat(isCsrfIgnored("PUT", "/api/v1/ops/onboarding/requests/abc")).isFalse();
        assertThat(isCsrfIgnored("POST", "/api/v1/ops/onboarding/requests/abc/decision")).isFalse();
    }

    @Test
    @DisplayName("Bearer 요청은 경로와 무관하게 면제 유지(OPS 포털 Bearer)")
    void bearerRequest_remainsCsrfIgnored() {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/v1/ops/onboarding/requests/abc/decision");
        request.setServletPath("/api/v1/ops/onboarding/requests/abc/decision");
        request.addHeader("Authorization", "Bearer test-token");
        assertThat(Arrays.stream(SecurityConfig.csrfIgnoredRequestMatchers())
                .anyMatch(matcher -> matcher.matches(request))).isTrue();
    }

    @Test
    @DisplayName("유지 대상 — 공개 온보딩·public·ops/auth 면제는 그대로")
    void retainedPublicExemptions_remainCsrfIgnored() {
        assertThat(isCsrfIgnored("POST", "/api/v1/onboarding/requests")).isTrue();
        assertThat(isCsrfIgnored("GET", "/api/v1/onboarding/captcha/site-key")).isTrue();
        assertThat(isCsrfIgnored("GET", "/api/v1/onboarding/requests/public")).isTrue();
        assertThat(isCsrfIgnored("GET", "/api/v1/onboarding/requests/public/1")).isTrue();
        assertThat(isCsrfIgnored("GET", "/api/v1/onboarding/email-check")).isTrue();
        assertThat(isCsrfIgnored("GET", "/api/v1/onboarding/subdomain-check")).isTrue();
        assertThat(isCsrfIgnored("POST", "/api/v1/public/sct/sessions")).isTrue();
        assertThat(isCsrfIgnored("GET", "/api/v1/public/tenants/abc")).isTrue();
        assertThat(isCsrfIgnored("POST", "/api/v1/public/kr-public-data/x")).isTrue();
        assertThat(isCsrfIgnored("POST", "/api/v1/ops/auth/login")).isTrue();
        assertThat(isCsrfIgnored("POST", "/api/auth/login")).isTrue();
    }

    @Test
    @DisplayName("삭제된 공개 OPS alias·OPS 경로는 CSRF 면제 아님 — 공개 ignore 축소 유지")
    void onboardingRemovedPublicAlias_andOpsPath_areNotCsrfIgnored() {
        assertThat(isCsrfIgnored("POST", "/api/v1/onboarding/requests/1/decision")).isFalse();
        assertThat(isCsrfIgnored("POST", "/api/v1/onboarding/requests/1/retry")).isFalse();
        assertThat(isCsrfIgnored("POST", "/api/v1/onboarding/requests/1/retry-initialization"))
                .isFalse();
        assertThat(isCsrfIgnored("PUT", "/api/v1/onboarding/requests/1")).isFalse();
        assertThat(isCsrfIgnored("POST", "/api/v1/ops/onboarding/requests/1/retry-initialization"))
                .isFalse();
    }

    @Test
    @DisplayName("PortOne V2 웹훅 POST 만 CSRF 면제 — GET·기타 webhooks 하위는 면제 아님")
    void portOneV2Webhook_csrfIgnoreIsNarrow() {
        assertThat(isCsrfIgnored("POST", "/api/v1/payments/webhooks/portone/v2")).isTrue();
        assertThat(isCsrfIgnored("GET", "/api/v1/payments/webhooks/portone/v2")).isFalse();
        assertThat(isCsrfIgnored("POST", "/api/v1/payments/webhooks/other")).isFalse();
        assertThat(isCsrfIgnored("POST", "/api/v1/payments/webhooks")).isFalse();
    }
}
