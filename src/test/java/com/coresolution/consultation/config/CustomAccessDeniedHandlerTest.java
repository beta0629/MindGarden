package com.coresolution.consultation.config;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;

/**
 * {@link CustomAccessDeniedHandler} — 미인증 CSRF → 401 위임 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@DisplayName("CustomAccessDeniedHandler — 미인증 CSRF → 401")
class CustomAccessDeniedHandlerTest {

    private final CustomAuthenticationEntryPoint entryPoint = mock(CustomAuthenticationEntryPoint.class);
    private final CustomAccessDeniedHandler handler = new CustomAccessDeniedHandler(entryPoint);

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("익명 + MissingCsrfTokenException → EntryPoint.commence (401 경로)")
    void anonymousMissingCsrf_delegatesToEntryPoint() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(anonymous());
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.getRequestURI()).thenReturn("/api/v1/schedules/1/confirm");
        when(request.getMethod()).thenReturn("PUT");

        MissingCsrfTokenException csrf = new MissingCsrfTokenException(null);
        handler.handle(request, response, csrf);

        verify(entryPoint).commence(eq(request), eq(response), any(InsufficientAuthenticationException.class));
        verify(response, never()).setStatus(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    @DisplayName("인증 null + CsrfException → EntryPoint.commence")
    void nullAuthCsrf_delegatesToEntryPoint() throws Exception {
        SecurityContextHolder.clearContext();
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.getRequestURI()).thenReturn("/api/v1/schedules/1");
        when(request.getMethod()).thenReturn("PUT");

        handler.handle(request, response, new CsrfException("invalid CSRF token"));

        verify(entryPoint).commence(eq(request), eq(response), any(InsufficientAuthenticationException.class));
    }

    @Test
    @DisplayName("인증된 사용자 + MissingCsrfTokenException → 403 (EntryPoint 미호출)")
    void authenticatedMissingCsrf_returnsForbidden() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(authenticatedUser());
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.getRequestURI()).thenReturn("/api/v1/schedules/1/confirm");
        when(request.getMethod()).thenReturn("PUT");
        when(response.getOutputStream()).thenReturn(mock(jakarta.servlet.ServletOutputStream.class));

        handler.handle(request, response, new MissingCsrfTokenException(null));

        verify(entryPoint, never()).commence(any(), any(), any());
        verify(response).setStatus(HttpServletResponse.SC_FORBIDDEN);
    }

    private static Authentication anonymous() {
        return new AnonymousAuthenticationToken(
                "key",
                "anonymousUser",
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_ANONYMOUS")));
    }

    private static Authentication authenticatedUser() {
        return new UsernamePasswordAuthenticationToken(
                "admin",
                "n/a",
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }
}
