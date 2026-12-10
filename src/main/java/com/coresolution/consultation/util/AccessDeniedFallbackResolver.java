package com.coresolution.consultation.util;

import java.lang.reflect.Method;
import java.util.regex.Pattern;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Spring 기본 {@code Access Denied} 메시지를 한국어 DENIAL_* 상수로 고를 때 쓰는 판별기.
 *
 * <p>GET + ADMIN-only {@code @PreAuthorize} → {@link ClientPathAccessGuard#DENIAL_ADMIN_READ_ONLY}.
 * GET + ADMIN|STAFF → {@link ClientPathAccessGuard#DENIAL_MANAGER_READ_ONLY}.
 * 비-GET 쓰기는 기존처럼 매니저 조회 거부를 유지한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
public final class AccessDeniedFallbackResolver {

    private static final Pattern STAFF_ROLE_TOKEN = Pattern.compile(
            "(?i)(['\"]STAFF['\"]|ROLE_STAFF)");

    private AccessDeniedFallbackResolver() {
        throw new UnsupportedOperationException("utility");
    }

    /**
     * HTTP 메서드·{@code @PreAuthorize} 표현식으로 Spring Access Denied fallback 문구를 고른다.
     *
     * @param httpMethod              요청 메서드 (예: GET)
     * @param preAuthorizeExpression  메서드/클래스 {@code @PreAuthorize} value (없으면 null)
     * @return DENIAL_ADMIN_READ_ONLY 또는 DENIAL_MANAGER_READ_ONLY
     */
    public static String resolveSpringAccessDeniedFallback(
            String httpMethod, String preAuthorizeExpression) {
        if (httpMethod == null || !"GET".equalsIgnoreCase(httpMethod.trim())) {
            return ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY;
        }
        if (preAuthorizeExpression == null || preAuthorizeExpression.isBlank()) {
            return ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY;
        }
        if (containsStaffRole(preAuthorizeExpression)) {
            return ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY;
        }
        // hasPermission·ADMIN-only·모호한 GET → 관리자만 조회 (STAFF 가 매니저 문구를 받던 버그 수정)
        return ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY;
    }

    /**
     * 요청의 best-matching {@link HandlerMethod} 에서 {@code @PreAuthorize} value 를 읽는다.
     *
     * @param request HTTP 요청
     * @return 표현식 문자열, 없으면 null
     */
    public static String extractPreAuthorizeExpression(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return null;
        }
        return extractPreAuthorizeExpression(handlerMethod);
    }

    /**
     * HandlerMethod 의 메서드·클래스 {@code @PreAuthorize} value.
     *
     * @param handlerMethod 핸들러
     * @return 표현식 문자열, 없으면 null
     */
    public static String extractPreAuthorizeExpression(HandlerMethod handlerMethod) {
        if (handlerMethod == null) {
            return null;
        }
        PreAuthorize methodAnn = handlerMethod.getMethodAnnotation(PreAuthorize.class);
        if (methodAnn != null) {
            return methodAnn.value();
        }
        Method method = handlerMethod.getMethod();
        PreAuthorize classAnn = method.getDeclaringClass().getAnnotation(PreAuthorize.class);
        if (classAnn != null) {
            return classAnn.value();
        }
        return null;
    }

    private static boolean containsStaffRole(String expression) {
        return STAFF_ROLE_TOKEN.matcher(expression).find();
    }
}
