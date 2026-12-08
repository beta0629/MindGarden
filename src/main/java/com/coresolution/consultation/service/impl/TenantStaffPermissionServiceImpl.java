package com.coresolution.consultation.service.impl;

import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.TenantStaffPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * {@link TenantStaffPermissionService} 구현 — STAFF 단일 코드 부여·회수 + 감사.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantStaffPermissionServiceImpl implements TenantStaffPermissionService {

    private static final String TARGET_ROLE = UserRole.STAFF.name();
    private static final String ENTITY_TYPE = "ROLE_PERMISSION";

    private final DynamicPermissionService dynamicPermissionService;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    public void grantStaffPermission(User actor, String tenantId, String permissionCode) {
        requireAdminActor(actor);
        String normalizedTenant = requireTenantId(tenantId);
        String code = requirePermissionCode(permissionCode);

        if (!dynamicPermissionService.permissionExists(code)) {
            throw new IllegalArgumentException("존재하지 않는 권한 코드입니다: " + code);
        }

        String previousTenantId = TenantContextHolder.peekTenantId();
        try {
            TenantContextHolder.setTenantId(normalizedTenant);
            String grantedBy = actor.getId() != null ? actor.getId().toString() : "unknown";
            boolean ok = dynamicPermissionService.grantPermission(TARGET_ROLE, code, grantedBy);
            if (!ok) {
                throw new IllegalStateException("STAFF 권한 부여에 실패했습니다.");
            }
            dynamicPermissionService.clearPermissionCache();
            recordAudit(actor, normalizedTenant, code, AuditAction.PERMISSION_GRANT, "GRANT");
            log.info("STAFF 권한 부여 완료: tenant={}, code={}, actorUserId={}",
                    normalizedTenant, code, actor.getId());
        } finally {
            TenantContextHolder.setTenantIdOrClear(previousTenantId);
        }
    }

    @Override
    @Transactional
    public void revokeStaffPermission(User actor, String tenantId, String permissionCode) {
        requireAdminActor(actor);
        String normalizedTenant = requireTenantId(tenantId);
        String code = requirePermissionCode(permissionCode);

        String previousTenantId = TenantContextHolder.peekTenantId();
        try {
            TenantContextHolder.setTenantId(normalizedTenant);
            boolean ok = dynamicPermissionService.revokePermission(TARGET_ROLE, code);
            if (!ok) {
                throw new IllegalStateException("STAFF 권한 회수에 실패했습니다.");
            }
            dynamicPermissionService.clearPermissionCache();
            recordAudit(actor, normalizedTenant, code, AuditAction.PERMISSION_REVOKE, "REVOKE");
            log.info("STAFF 권한 회수 완료: tenant={}, code={}, actorUserId={}",
                    normalizedTenant, code, actor.getId());
        } finally {
            TenantContextHolder.setTenantIdOrClear(previousTenantId);
        }
    }

    private static void requireAdminActor(User actor) {
        if (!AdminRoleUtils.isAdmin(actor)) {
            throw new AccessDeniedException("관리자만 STAFF 권한을 부여·회수할 수 있습니다.");
        }
    }

    private static String requireTenantId(String tenantId) {
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalStateException("tenantId는 필수입니다.");
        }
        return tenantId.trim();
    }

    private static String requirePermissionCode(String permissionCode) {
        if (!StringUtils.hasText(permissionCode)) {
            throw new IllegalArgumentException("permissionCode가 필요합니다.");
        }
        return permissionCode.trim();
    }

    /**
     * 감사 로그 — actor userId 만, PII/시크릿 금지.
     */
    private void recordAudit(User actor, String tenantId, String permissionCode,
            AuditAction action, String actionLabel) {
        try {
            String metadata = "{\"tenantId\":\"" + escapeJson(tenantId)
                    + "\",\"roleName\":\"" + TARGET_ROLE
                    + "\",\"permissionCode\":\"" + escapeJson(permissionCode)
                    + "\",\"action\":\"" + actionLabel + "\"}";
            AuditLog entry = AuditLog.builder()
                    .tenantId(tenantId)
                    .actorUserId(actor.getId())
                    .actorRole(actor.getRole() != null ? actor.getRole().getValue() : null)
                    .action(action)
                    .entityType(ENTITY_TYPE)
                    .metadataJson(metadata)
                    .build();
            auditLogService.record(entry);
        } catch (Exception e) {
            log.warn("STAFF 권한 감사 로그 기록 실패(부여·회수는 성공): action={}, tenant={}, code={}, error={}",
                    action, tenantId, permissionCode, e.getMessage());
        }
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
