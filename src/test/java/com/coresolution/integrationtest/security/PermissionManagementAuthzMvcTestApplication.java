package com.coresolution.integrationtest.security;

import com.coresolution.consultation.config.MethodSecurityPermissionConfig;
import com.coresolution.consultation.controller.PermissionManagementController;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.consultation.security.CatalogPermissionEvaluator;
import com.coresolution.consultation.service.DynamicPermissionService;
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
 * PermissionManagementController MockMvc 전용 최소 부트스트랩.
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
        PermissionManagementController.class,
        GlobalExceptionHandler.class,
        PermissionManagementAuthzMvcTestApplication.UnauthenticatedAs401Advice.class
})
public class PermissionManagementAuthzMvcTestApplication {

    @Bean
    DynamicPermissionService dynamicPermissionService() {
        return Mockito.mock(DynamicPermissionService.class);
    }

    @Bean
    PermissionRepository permissionRepository() {
        return Mockito.mock(PermissionRepository.class);
    }

    @RestControllerAdvice
    static class UnauthenticatedAs401Advice {
        @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
        ResponseEntity<Void> unauthenticated(AuthenticationCredentialsNotFoundException ex) {
            return ResponseEntity.status(401).build();
        }
    }
}
