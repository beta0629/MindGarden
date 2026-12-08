package com.coresolution.consultation.config;

import com.coresolution.core.util.ApiUriSanitizer;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 접근 거부 시 처리하는 클래스.
 *
 * <p>인증은 됐으나 권한 없음 → HTTP 403. 미인증(401)은
 * {@link CustomAuthenticationEntryPoint} / GEH {@code UnauthorizedException} 경로.</p>
 *
 * <p>미인증(또는 익명) 요청의 CSRF 실패({@link CsrfException})는 403 대신
 * {@link CustomAuthenticationEntryPoint} 로 위임해 401 JSON 을 반환한다.
 * 인증된 사용자의 CSRF 실패는 기존과 동일하게 403 을 유지한다.</p>
 *
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
public class CustomAccessDeniedHandler implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(CustomAccessDeniedHandler.class);

    private final CustomAuthenticationEntryPoint authenticationEntryPoint;

    /**
     * @param authenticationEntryPoint 미인증 CSRF 실패 시 401 위임 대상
     */
    public CustomAccessDeniedHandler(CustomAuthenticationEntryPoint authenticationEntryPoint) {
        this.authenticationEntryPoint = authenticationEntryPoint;
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException, ServletException {

        if (accessDeniedException instanceof CsrfException && isUnauthenticatedOrAnonymous()) {
            log.warn(
                "CSRF denied for unauthenticated request → 401: path={}, method={}, message={}",
                ApiUriSanitizer.forLogging(request.getRequestURI()),
                request.getMethod(),
                accessDeniedException.getMessage()
            );
            authenticationEntryPoint.commence(
                    request,
                    response,
                    new InsufficientAuthenticationException(
                            "Full authentication is required to access this resource",
                            accessDeniedException));
            return;
        }

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        log.warn(
            "Access denied: path={}, method={}, message={}",
            ApiUriSanitizer.forLogging(request.getRequestURI()),
            request.getMethod(),
            accessDeniedException.getMessage()
        );

        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("success", false);
        errorResponse.put("message", "접근 권한이 없습니다.");
        errorResponse.put("redirectToLogin", true);
        errorResponse.put("path", ApiUriSanitizer.forLogging(request.getRequestURI()));
        errorResponse.put("method", request.getMethod());
        errorResponse.put("timestamp", System.currentTimeMillis());

        ObjectMapper mapper = new ObjectMapper();
        mapper.writeValue(response.getOutputStream(), errorResponse);
    }

    /**
     * SecurityContext 기준 미인증·익명 여부.
     *
     * @return 인증이 없거나 익명이면 {@code true}
     */
    private boolean isUnauthenticatedOrAnonymous() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return true;
        }
        if (!authentication.isAuthenticated()) {
            return true;
        }
        return authentication instanceof AnonymousAuthenticationToken;
    }
}
