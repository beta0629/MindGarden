package com.coresolution.consultation.config.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coresolution.consultation.config.CustomAccessDeniedHandler;
import com.coresolution.consultation.config.CustomAuthenticationEntryPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.stereotype.Component;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * 미인증 CSRF 실패 → {@link CustomAccessDeniedHandler} 가 401 로 위임하는지,
 * 인증된 CSRF 실패는 403 을 유지하는지 격리 SecurityFilterChain 으로 검증한다.
 *
 * <p>Bearer CSRF 면제 동작은 변경하지 않는다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = {
        UnauthenticatedCsrfAccessDeniedHandlerIntegrationTest.IsolatedSecurityConfig.class,
        UnauthenticatedCsrfAccessDeniedHandlerIntegrationTest.TestScheduleController.class
})
@TestPropertySource(properties = "mindgarden.test.csrf-access-denied-401.enabled=true")
@DisplayName("Unauthenticated CSRF → CustomAccessDeniedHandler 401/403")
class UnauthenticatedCsrfAccessDeniedHandlerIntegrationTest {

    static final String ENABLED_PROPERTY = "mindgarden.test.csrf-access-denied-401.enabled";

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    @Test
    @DisplayName("미인증 PUT + CSRF 토큰 없음 → 401")
    void unauthenticatedPutWithoutCsrf_returns401() throws Exception {
        mockMvc.perform(put("/test-csrf-401/schedules/1/confirm"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("인증된 사용자 PUT + CSRF 토큰 없음 → 403")
    void authenticatedPutWithoutCsrf_returns403() throws Exception {
        mockMvc.perform(put("/test-csrf-401/schedules/1/confirm")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Bearer PUT + CSRF 토큰 없음 → 200 (면제 유지)")
    void bearerPutWithoutCsrf_stillExempt() throws Exception {
        mockMvc.perform(put("/test-csrf-401/schedules/1/confirm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expo-mobile-jwt"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("인증 + 유효 CSRF 토큰 PUT → 200")
    void authenticatedPutWithValidCsrf_passes() throws Exception {
        MvcResult issueTokenResult = mockMvc.perform(get("/test-csrf-401/schedules/1/confirm")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn();

        CsrfToken token = (CsrfToken) issueTokenResult.getRequest().getAttribute(CsrfToken.class.getName());

        mockMvc.perform(put("/test-csrf-401/schedules/1/confirm")
                        .with(user("admin").roles("ADMIN"))
                        .session((org.springframework.mock.web.MockHttpSession) issueTokenResult.getRequest().getSession())
                        .header(token.getHeaderName(), token.getToken()))
                .andExpect(status().isOk());
    }

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @ConditionalOnProperty(name = ENABLED_PROPERTY, havingValue = "true")
    static class IsolatedSecurityConfig {

        @Bean
        CustomAuthenticationEntryPoint customAuthenticationEntryPoint() {
            return new CustomAuthenticationEntryPoint();
        }

        @Bean
        CustomAccessDeniedHandler customAccessDeniedHandler(
                CustomAuthenticationEntryPoint customAuthenticationEntryPoint) {
            return new CustomAccessDeniedHandler(customAuthenticationEntryPoint);
        }

        @Bean
        SecurityFilterChain testCsrf401FilterChain(
                HttpSecurity http,
                CustomAuthenticationEntryPoint entryPoint,
                CustomAccessDeniedHandler accessDeniedHandler) throws Exception {
            http
                    .csrf(csrf -> csrf
                            .csrfTokenRepository(new HttpSessionCsrfTokenRepository())
                            .ignoringRequestMatchers(new BearerTokenAuthCsrfMatcher())
                    )
                    .authorizeHttpRequests(authz -> authz.anyRequest().permitAll())
                    .exceptionHandling(ex -> ex
                            .authenticationEntryPoint(entryPoint)
                            .accessDeniedHandler(accessDeniedHandler));
            return http.build();
        }
    }

    @Component
    @RestController
    @RequestMapping("/test-csrf-401/schedules")
    @ConditionalOnProperty(name = ENABLED_PROPERTY, havingValue = "true")
    static class TestScheduleController {

        @GetMapping("/{id}/confirm")
        String issueToken() {
            return "issued";
        }

        @PutMapping("/{id}/confirm")
        String confirm() {
            return "ok";
        }
    }
}
