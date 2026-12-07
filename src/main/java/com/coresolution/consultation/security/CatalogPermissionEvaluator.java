package com.coresolution.consultation.security;

import java.io.Serializable;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 카탈로그 권한 코드 기반 {@link PermissionEvaluator}.
 *
 * <p>{@code @PreAuthorize("hasPermission(null, 'ERP_ACCESS')")} 형태로 권한 코드 문자열을
 * 전달한다. 운영재무({@link ErpRestrictedPermissions})는 ADMIN 전용이며, 그 외는
 * {@link DynamicPermissionService} 의 테넌트 스코프 조회에 위임한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogPermissionEvaluator implements PermissionEvaluator {

    private final DynamicPermissionService dynamicPermissionService;

    @Override
    public boolean hasPermission(Authentication authentication, Object targetDomainObject,
            Object permission) {
        return decide(authentication, permission);
    }

    @Override
    public boolean hasPermission(Authentication authentication, Serializable targetId,
            String targetType, Object permission) {
        return decide(authentication, permission);
    }

    /**
     * 권한 판정.
     *
     * @param authentication 인증 정보
     * @param permission 권한 코드 (String)
     * @return 허용 여부
     */
    private boolean decide(Authentication authentication, Object permission) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        Object principal = authentication.getPrincipal();
        if (principal == null || "anonymousUser".equals(principal)) {
            return false;
        }

        String permissionCode = toPermissionCode(permission);
        if (permissionCode == null || permissionCode.isBlank()) {
            log.debug("권한 판정 거부: 권한 코드 없음");
            return false;
        }

        User user = resolveUser(authentication);
        if (user == null || user.getRole() == null) {
            // @WithMockUser 등 User 미주입 환경: ROLE_ADMIN 이면 ADMIN-only money 만 허용
            if (ErpRestrictedPermissions.isErpRestricted(permissionCode)
                    && hasAdminAuthority(authentication)) {
                log.debug("운영재무 권한 판정(ROLE_ADMIN fallback): permission={}, allowed=true",
                        permissionCode);
                return true;
            }
            log.debug("권한 판정 거부: User 미해결 permission={}", permissionCode);
            return false;
        }

        if (ErpRestrictedPermissions.isErpRestricted(permissionCode)) {
            boolean allowed = AdminRoleUtils.isAdmin(user);
            log.debug("운영재무 권한 판정: permission={}, admin={}, allowed={}",
                    permissionCode, allowed, allowed);
            return allowed;
        }

        if (!hasTenantScope(user)) {
            log.debug("권한 판정 fail-closed: tenant 없음 permission={}", permissionCode);
            return false;
        }

        return dynamicPermissionService.hasPermission(user, permissionCode);
    }

    private static String toPermissionCode(Object permission) {
        if (permission == null) {
            return null;
        }
        if (permission instanceof String code) {
            return code;
        }
        return String.valueOf(permission);
    }

    /**
     * Authentication 에서 User 해석.
     * 세션/JWT 필터는 principal=email|userId, details=User 패턴을 사용한다.
     *
     * @param authentication 인증
     * @return User 또는 null
     */
    static User resolveUser(Authentication authentication) {
        if (authentication == null) {
            return null;
        }
        Object details = authentication.getDetails();
        if (details instanceof User user) {
            return user;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof User user) {
            return user;
        }
        return null;
    }

    /**
     * TenantContext 또는 User.tenantId 존재 여부.
     *
     * @param user 사용자
     * @return 테넌트 스코프가 있으면 true
     */
    private static boolean hasTenantScope(User user) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null && !tenantId.isBlank()) {
            return true;
        }
        String userTenantId = user.getTenantId();
        return userTenantId != null && !userTenantId.isBlank();
    }

    /**
     * Authentication authorities 에 ROLE_ADMIN / ADMIN 이 있는지 확인.
     *
     * @param authentication 인증
     * @return 관리자 권한이 있으면 true
     */
    static boolean hasAdminAuthority(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (authority == null || authority.getAuthority() == null) {
                continue;
            }
            String code = authority.getAuthority();
            if ("ROLE_ADMIN".equals(code) || "ADMIN".equals(code)) {
                return true;
            }
        }
        return false;
    }
}
