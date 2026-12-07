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
 * {@link WithMockConsultantSecurityContext} 용 SecurityContext 팩토리.
 *
 * <p>{@link TenantContextHolder} 에도 동일 tenantId 를 넣어
 * {@code CatalogPermissionEvaluator} 테넌트 fail-closed 와 정합한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-07
 */
public class WithMockConsultantSecurityContextFactory
        implements WithSecurityContextFactory<WithMockConsultantSecurityContext> {

    private static final long DEFAULT_CONSULTANT_ID = 9002L;

    @Override
    public SecurityContext createSecurityContext(WithMockConsultantSecurityContext annotation) {
        User consultant = new User();
        consultant.setId(DEFAULT_CONSULTANT_ID);
        consultant.setUserId("test-consultant");
        consultant.setEmail(annotation.username());
        consultant.setName("Test Consultant");
        consultant.setPassword("test-password-not-used");
        consultant.setRole(UserRole.CONSULTANT);
        consultant.setTenantId(annotation.tenantId());

        TenantContextHolder.setTenantId(annotation.tenantId());

        Authentication authentication = new UsernamePasswordAuthenticationToken(
                consultant,
                "N/A",
                List.of(new SimpleGrantedAuthority("ROLE_CONSULTANT")));
        ((UsernamePasswordAuthenticationToken) authentication).setDetails(consultant);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        return context;
    }
}