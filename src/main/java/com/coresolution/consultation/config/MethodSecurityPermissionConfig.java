package com.coresolution.consultation.config;

import com.coresolution.consultation.security.CatalogPermissionEvaluator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.access.expression.method.MethodSecurityExpressionHandler;

/**
 * 메서드 시큐리티 {@code hasPermission} → {@link CatalogPermissionEvaluator} 연결.
 *
 * <p>{@link SecurityConfig} 와 분리해 순환 의존을 피한다.
 * CSRF·{@code @EnableMethodSecurity} 설정은 {@link SecurityConfig} 가 유지한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Configuration
public class MethodSecurityPermissionConfig {

    /**
     * {@code hasPermission(...)} SpEL 이 카탈로그 평가기를 사용하도록 등록한다.
     *
     * <p>static bean — {@code @EnableMethodSecurity} 초기화 시점 순환 참조 방지.</p>
     *
     * @param catalogPermissionEvaluator 카탈로그 PermissionEvaluator
     * @return MethodSecurityExpressionHandler
     */
    @Bean
    static MethodSecurityExpressionHandler methodSecurityExpressionHandler(
            CatalogPermissionEvaluator catalogPermissionEvaluator) {
        DefaultMethodSecurityExpressionHandler handler =
                new DefaultMethodSecurityExpressionHandler();
        handler.setPermissionEvaluator(catalogPermissionEvaluator);
        return handler;
    }
}
