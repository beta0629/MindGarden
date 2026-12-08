package com.coresolution.integrationtest.security;

import com.coresolution.consultation.config.MethodSecurityPermissionConfig;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.security.CatalogPermissionEvaluator;
import com.coresolution.consultation.service.DynamicPermissionService;
import mindgarden.security.moneyprobe.MoneyDomainProbeControllers;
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
 * Money domain {@code @PreAuthorize(hasPermission)} MockMvc 전용 최소 부트스트랩.
 *
 * <p><strong>패키지 위치 필수</strong>: {@code com.coresolution.consultation} 이하에 두면 메인 앱
 * {@code ConsultationManagementApplication} 의 {@code @ComponentScan} 에 흡수되어
 * {@code @EnableAutoConfiguration(exclude={DataSource…, HibernateJpa…, …})} 이 다른
 * {@code @SpringBootTest} 컨텍스트에 전역 적용되고 {@code entityManagerFactory} 빈이 사라진다.
 * {@code com.coresolution.integrationtest.*} 는 메인 스캔 범위 밖이므로
 * {@code @SpringBootTest(classes = MoneyDomainAuthzMvcTestApplication.class)} 로 명시 참조될 때만
 * 활성화된다.</p>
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
        MoneyDomainProbeControllers.class,
        GlobalExceptionHandler.class,
        MoneyDomainAuthzMvcTestApplication.UnauthenticatedAs401Advice.class
})
public class MoneyDomainAuthzMvcTestApplication {

    @Bean
    DynamicPermissionService dynamicPermissionService() {
        return Mockito.mock(DynamicPermissionService.class);
    }

    /**
     * 필터 체인 없이 메서드 시큐리티만 쓸 때 미인증을 401 로 맞춘다.
     */
    @RestControllerAdvice
    static class UnauthenticatedAs401Advice {
        @ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
        ResponseEntity<Void> unauthenticated(AuthenticationCredentialsNotFoundException ex) {
            return ResponseEntity.status(401).build();
        }
    }
}
