package com.coresolution.integrationtest.security;

import com.coresolution.consultation.config.MethodSecurityPermissionConfig;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.security.CatalogPermissionEvaluator;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.security.PlatformOpsAuthority;
import mindgarden.security.domain2probe.Domain2ProbeControllers;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Domain-2 {@code @PreAuthorize(hasPermission)} MockMvc 전용 최소 부트스트랩.
 *
 * <p>패키지 위치는 {@link MoneyDomainAuthzMvcTestApplication} 과 동일하게
 * {@code com.coresolution.integrationtest.*} (메인 ComponentScan 밖).</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Configuration
@EnableAutoConfiguration(exclude = {
        DataSourceAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class,
        FlywayAutoConfiguration.class,
        RedisAutoConfiguration.class,
        RedisRepositoriesAutoConfiguration.class
})
@EnableMethodSecurity(prePostEnabled = true)
@Import({
        MethodSecurityPermissionConfig.class,
        CatalogPermissionEvaluator.class,
        PlatformOpsAuthority.class,
        Domain2ProbeControllers.class,
        GlobalExceptionHandler.class,
        Domain2AuthzMvcTestApplication.UnauthenticatedAs401Advice.class
})
public class Domain2AuthzMvcTestApplication {

    @Bean
    DynamicPermissionService dynamicPermissionService() {
        return Mockito.mock(DynamicPermissionService.class);
    }

    @RestControllerAdvice
    static class UnauthenticatedAs401Advice {
        @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
        ResponseEntity<Void> unauthenticated(AuthenticationCredentialsNotFoundException ex) {
            return ResponseEntity.status(401).build();
        }
    }
}
