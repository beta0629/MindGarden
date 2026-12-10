package com.coresolution.consultation.security;

import java.io.Serializable;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.util.OpsPermissionUtils;
import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 카탈로그 권한 코드 기반 {@link PermissionEvaluator}.
 *
 * <p>{@code @PreAuthorize("hasPermission(null, 'ERP_ACCESS')")} 형태로 권한 코드 문자열을
 * 전달한다. 판정 순서: OpsExclusive({@link OpsExclusiveCatalogPermissions}) →
 * ROLE_OPS only · AdminOnly({@link AdminOnlyCatalogPermissions}) → isAdmin ·
 * ErpRestricted({@link ErpRestrictedPermissions}) → isAdmin · 그 외
 * {@link DynamicPermissionService}.</p>
 *
 * <p>Fail-closed: 미인증·익명·User 미해결·테넌트 스코프 불일치(아래)는 모두 false.
 * ROLE_ADMIN authority fallback 은 두지 않는다 — 테스트는 User 를 details 에 주입한다.</p>
 *
 * <p><strong>테넌트 스코프 (모든 카탈로그 권한 코드, OpsExclusive/ErpRestricted/AdminOnly 포함)</strong>:
 * {@link TenantContextHolder} tenantId 와 {@code user.tenantId} 가 둘 다 non-blank 이고
 * 서로 같을 때만 계속 진행한다. 어느 한쪽이 blank/missing 이거나 서로 다르면 DENY.
 * OPS/ADMIN 단락보다 먼저 적용한다.</p>
 *
 * <p>blank tenant 플랫폼 우회는 두지 않는다. OpsExclusive 는 isAdmin 이 아니라
 * {@link OpsPermissionUtils#hasOpsAuthority(Authentication)} 만 본다.</p>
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
            log.debug("권한 판정 거부: User 미해결 permission={}", permissionCode);
            return false;
        }

        if (!hasMatchingTenantScope(user)) {
            log.debug("권한 판정 fail-closed: tenant 스코프 불일치 permission={}, contextTenant={}, userTenant={}",
                    permissionCode, TenantContextHolder.getTenantId(), user.getTenantId());
            return false;
        }

        if (OpsExclusiveCatalogPermissions.isOpsExclusive(permissionCode)) {
            boolean allowed = OpsPermissionUtils.hasOpsAuthority(authentication);
            log.debug("OpsExclusive 카탈로그 권한 판정: permission={}, ops={}, allowed={}",
                    permissionCode, allowed, allowed);
            return allowed;
        }

        if (AdminOnlyCatalogPermissions.isAdminOnlyRestricted(permissionCode)) {
            boolean allowed = AdminRoleUtils.isAdmin(user);
            log.debug("ADMIN-only 카탈로그 권한 판정: permission={}, admin={}, allowed={}",
                    permissionCode, allowed, allowed);
            return allowed;
        }

        if (ErpRestrictedPermissions.isErpRestricted(permissionCode)) {
            boolean allowed = AdminRoleUtils.isAdmin(user);
            log.debug("ErpRestricted 카탈로그 권한 판정: permission={}, admin={}, allowed={}",
                    permissionCode, allowed, allowed);
            return allowed;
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
     * TenantContext 와 User.tenantId 가 둘 다 non-blank 이고 서로 같을 때만 true.
     * blank/missing 어느 한쪽이라도 있으면 false (플랫폼 우회 없음).
     *
     * @param user 해석된 사용자
     * @return 매칭된 테넌트 스코프이면 true
     */
    private static boolean hasMatchingTenantScope(User user) {
        String contextTenantId = TenantContextHolder.getTenantId();
        if (contextTenantId == null || contextTenantId.isBlank()) {
            return false;
        }
        String userTenantId = user.getTenantId();
        if (userTenantId == null || userTenantId.isBlank()) {
            return false;
        }
        return contextTenantId.equals(userTenantId);
    }
}
