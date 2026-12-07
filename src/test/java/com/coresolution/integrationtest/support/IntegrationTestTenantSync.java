package com.coresolution.integrationtest.support;

import com.coresolution.consultation.entity.User;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * IT 테넌트와 SecurityContext User 정합 헬퍼.
 *
 * <p>{@link WithMockAdminSecurityContextFactory} / {@link WithMockConsultantSecurityContextFactory}
 * 는 기본 {@code test-tenant} 로 User 와 {@link TenantContextHolder} 를 맞춘다.
 * 각 IT 가 랜덤 테넌트(bmp-, rlf-, acd- 접두) 를 쓰면 SecurityContext User.tenantId 가
 * 그대로 남아 CatalogPermissionEvaluator / ClientPathAccessGuard 가 403 을 낸다.
 * {@link #syncSecurityContextUserTenant(String)} 로 둘을 동기화한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-07
 */
public final class IntegrationTestTenantSync {

    private IntegrationTestTenantSync() {
    }

    /**
     * SecurityContext 의 User(details/principal) tenantId 와 TenantContext 를 동일 값으로 맞춘다.
     *
     * @param tenantId 테스트가 선택한 테넌트 ID (non-blank)
     */
    public static void syncSecurityContextUserTenant(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId must be non-blank for IT sync");
        }
        SecurityContext context = SecurityContextHolder.getContext();
        Authentication authentication = context != null ? context.getAuthentication() : null;
        if (authentication != null) {
            Object details = authentication.getDetails();
            if (details instanceof User user) {
                user.setTenantId(tenantId);
            }
            Object principal = authentication.getPrincipal();
            if (principal instanceof User user && principal != details) {
                user.setTenantId(tenantId);
            }
        }
        TenantContextHolder.setTenantId(tenantId);
    }

    /**
     * 익명·세션 없음·테넌트 없음 시나리오용 — SecurityContext·TenantContext 를 비운다.
     *
     * <p>SessionUtils 가 WithMock User 로 fallback 하지 않게 하고,
     * ensureTenantContextFromSession 이 팩토리 기본 테넌트를 유지하지 않게 한다.</p>
     */
    public static void clearSecurityAndTenantContext() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }
}
