package com.coresolution.consultation.config.security;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coresolution.consultation.config.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.stereotype.Component;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * 비-prod SecurityConfig 와 동일하게 CSRF 를 켠 격리 체인 — 토큰 없으면 403, 있으면 통과.
 *
 * <p>ignore 목록은 {@link SecurityConfig#csrfIgnoredRequestMatchers()} 공유(면제 확대 없음).</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = {
        DevCsrfEnforcementMvcTest.IsolatedDevCsrfSecurityConfig.class,
        DevCsrfEnforcementMvcTest.TestMutationController.class
})
@TestPropertySource(properties = "mindgarden.test.dev-csrf-enforcement.enabled=true")
@DisplayName("Dev CSRF enforcement — CookieCsrf + shared ignore matchers")
class DevCsrfEnforcementMvcTest {

    static final String ENABLED_PROPERTY = "mindgarden.test.dev-csrf-enforcement.enabled";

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
    @DisplayName("보호 경로 POST without CSRF → 403")
    void protectedPost_withoutCsrf_forbidden() throws Exception {
        mockMvc.perform(post("/test-dev-csrf/mutation"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("보호 경로 POST with X-XSRF-TOKEN → 200")
    void protectedPost_withValidCsrf_ok() throws Exception {
        MvcResult issue = mockMvc.perform(get("/test-dev-csrf/mutation"))
                .andExpect(status().isOk())
                .andReturn();
        CsrfToken token = (CsrfToken) issue.getRequest().getAttribute(CsrfToken.class.getName());

        mockMvc.perform(post("/test-dev-csrf/mutation")
                        .session((org.springframework.mock.web.MockHttpSession) issue.getRequest().getSession())
                        .header(token.getHeaderName(), token.getToken())
                        .cookie(new jakarta.servlet.http.Cookie("XSRF-TOKEN", token.getToken())))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("auth ignore 경로 POST without CSRF → 200")
    void authIgnoredPost_withoutCsrf_ok() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login"))
                .andExpect(status().isOk());
    }

    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @ConditionalOnProperty(name = ENABLED_PROPERTY, havingValue = "true")
    static class IsolatedDevCsrfSecurityConfig {

        @Bean
        SecurityFilterChain testDevCsrfFilterChain(HttpSecurity http) throws Exception {
            http
                    .csrf(csrf -> csrf
                            .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                            .ignoringRequestMatchers(SecurityConfig.csrfIgnoredRequestMatchers())
                    )
                    .authorizeHttpRequests(authz -> authz.anyRequest().permitAll());
            return http.build();
        }
    }

    @Component
    @RestController
    @ConditionalOnProperty(name = ENABLED_PROPERTY, havingValue = "true")
    static class TestMutationController {

        @GetMapping("/test-dev-csrf/mutation")
        String issue() {
            return "issued";
        }

        @PostMapping("/test-dev-csrf/mutation")
        String mutate() {
            return "ok";
        }

        @PostMapping("/api/v1/auth/login")
        String loginIgnored() {
            return "login-ok";
        }
    }
}
