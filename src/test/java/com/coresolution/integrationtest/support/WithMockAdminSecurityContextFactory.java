package com.coresolution.integrationtest.support;

import java.util.List;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

/**
 * {@link WithMockAdminSecurityContext} 용 SecurityContext 팩토리.
 *
 * <p>순수 {@code @WithMockUser} 는 principal=String · details=null 이라
 * {@code CatalogPermissionEvaluator#resolveUser} 가 fail-closed 한다.
 * 본 팩토리는 ROLE_ADMIN 과 함께 실제 {@link User}(ADMIN, tenantId 포함)를
 * Authentication details(및 principal)에 넣고,
 * {@link TenantContextHolder} 도 동일 tenantId 로 맞춘다
 * ({@code CatalogPermissionEvaluator} 테넌트 fail-closed 정합).</p>
 *
 * @author MindGarden
 * @since 2026-12-07
 */
public class WithMockAdminSecurityContextFactory
        implements WithSecurityContextFactory<WithMockAdminSecurityContext> {

    private static final long DEFAULT_ADMIN_ID = 9001L;

    @Override
    public SecurityContext createSecurityContext(WithMockAdminSecurityContext annotation) {
        User admin = new User();
        admin.setId(DEFAULT_ADMIN_ID);
        admin.setUserId("test-admin");
        admin.setEmail(annotation.username());
        admin.setName("Test Admin");
        admin.setPassword("test-password-not-used");
        admin.setRole(UserRole.ADMIN);
        admin.setTenantId(annotation.tenantId());

        // CatalogPermissionEvaluator 는 TenantContext·User.tenantId 둘 다 non-blank+일치 필요
        TenantContextHolder.setTenantId(annotation.tenantId());

        Authentication authentication = new UsernamePasswordAuthenticationToken(
                admin,
                "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        ((UsernamePasswordAuthenticationToken) authentication).setDetails(admin);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        return context;
    }
}
