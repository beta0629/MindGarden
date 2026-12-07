package com.coresolution.integrationtest.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.test.context.support.WithSecurityContext;

/**
 * PR-3d (B8 보안 회귀 정합화) — 통합 테스트 SSOT 인증 컨텍스트 메타 어노테이션 (ADMIN).
 *
 * <p><strong>왜 메타 어노테이션인가</strong>: PR-3a 에서 11 개 Admin 영역 컨트롤러에
 * 클래스 레벨 {@code @PreAuthorize("isAuthenticated()")} fallback 가드를 추가했다.
 * 이후 {@link org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
 * @AutoConfigureMockMvc(addFilters = false)} 를 사용하던 통합 테스트는 Spring Security
 * 필터 체인을 우회하지만 {@code @EnableMethodSecurity} 의 AOP 인터셉터는 우회되지 않아
 * SecurityContext 에 인증 객체가 없으면 {@code AuthenticationCredentialsNotFoundException}
 * → HTTP 401 회귀가 발생한다 (PR-3a 14건).</p>
 *
 * <p><strong>사용</strong>: 영향받는 통합 테스트 클래스에 본 어노테이션을 부착하면
 * {@link WithMockAdminSecurityContextFactory} 가 매 테스트 직전에
 * {@code UsernamePasswordAuthenticationToken}(ROLE_ADMIN + details=User) 을
 * SecurityContext 에 설정하고 TenantContextHolder 에도 동일 tenantId 를 넣는다.
 * {@code CatalogPermissionEvaluator} 가 User 를 resolve 하고 테넌트 스코프까지
 * 맞출 수 있어 {@code hasPermission(..., REFUND_MANAGE)} 등 ADMIN-only money
 * 권한도 통과한다.</p>
 *
 * @author MindGarden
 * @since 2026-06-14
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@WithSecurityContext(factory = WithMockAdminSecurityContextFactory.class)
public @interface WithMockAdminSecurityContext {

    /** 인증 principal/email 로 쓸 사용자명 */
    String username() default "test-admin@mindgarden.com";

    /** Authentication details User.tenantId */
    String tenantId() default "test-tenant";
}
