package com.coresolution.consultation.service.impl;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.PermissionGrantUserFacingMessages;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.TenantStaffPermissionService;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * {@link TenantStaffPermissionService} 구현 — STAFF 단일 코드 부여·회수 + 감사.
 *
 * <p>성공 경로의 부여/회수+감사는 동일 {@code @Transactional} — 감사 실패 시 쓰기 롤백.
 * 거부(403) 감사는 {@code REQUIRES_NEW} 로 요청 실패와 무관하게 영속한다.</p>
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
    private static final String ACTION_GRANT = "GRANT";
    private static final String ACTION_REVOKE = "REVOKE";
    private static final String ACTION_GRANT_DENIED = "GRANT_DENIED";
    private static final String ACTION_REVOKE_DENIED = "REVOKE_DENIED";
    private static final String MSG_ADMIN_ONLY = "관리자만 STAFF 권한을 부여·회수할 수 있습니다.";

    /** 거부 감사 중복 억제 윈도우 (ms) — (userId, permissionCode, action) 키 */
    private static final long DENIAL_AUDIT_SUPPRESS_WINDOW_MS = 60_000L;

    /** 감사 metadata 전용 — PII/시크릿 없는 단순 Map 직렬화 */
    private static final ObjectMapper METADATA_MAPPER = new ObjectMapper();

    /**
     * 거부 감사 in-memory rate-limit / 중복 억제 (빈 인스턴스 스코프).
     * 키: {@code userId|permissionCode|actionLabel} → 마지막 기록 epoch ms.
     */
    private final ConcurrentHashMap<String, Long> denialAuditLastWritten = new ConcurrentHashMap<>();

    private final DynamicPermissionService dynamicPermissionService;
    private final AuditLogService auditLogService;
    private final PlatformTransactionManager transactionManager;

    @Override
    @Transactional
    public void grantStaffPermission(User actor, String tenantId, String permissionCode) {
        String normalizedTenant = requireTenantId(tenantId);
        String code = requirePermissionCode(permissionCode);

        if (!AdminRoleUtils.isAdmin(actor)) {
            recordDenialAudit(actor, normalizedTenant, code,
                    AuditAction.PERMISSION_GRANT, ACTION_GRANT_DENIED);
            throw new AccessDeniedException(MSG_ADMIN_ONLY);
        }

        // 카탈로그에 시드된 제한 코드(예: OPS_SYSTEM_CONFIG)도 400 이 아닌 403 이 되도록 존재 검사보다 먼저 판정
        if (OpsExclusiveCatalogPermissions.isOpsExclusive(code)) {
            recordDenialAudit(actor, normalizedTenant, code,
                    AuditAction.PERMISSION_GRANT, ACTION_GRANT_DENIED);
            throw new AccessDeniedException(
                    PermissionGrantUserFacingMessages.MSG_OPS_EXCLUSIVE_NOT_GRANTABLE_TO_TENANT_ROLE);
        }
        if (ErpRestrictedPermissions.isErpRestricted(code)
                || AdminOnlyCatalogPermissions.isAdminOnlyRestricted(code)) {
            recordDenialAudit(actor, normalizedTenant, code,
                    AuditAction.PERMISSION_GRANT, ACTION_GRANT_DENIED);
            throw new AccessDeniedException(
                    PermissionGrantUserFacingMessages.MSG_ADMIN_ONLY_NOT_GRANTABLE_TO_NON_ADMIN_ROLE);
        }

        if (!dynamicPermissionService.permissionExists(code)) {
            throw new IllegalArgumentException("존재하지 않는 권한 코드입니다: " + code);
        }

        String previousTenantId = TenantContextHolder.peekTenantId();
        try {
            TenantContextHolder.setTenantId(normalizedTenant);
            String grantedBy = actor.getId() != null ? actor.getId().toString() : "unknown";
            try {
                boolean ok = dynamicPermissionService.grantPermission(TARGET_ROLE, code, grantedBy);
                if (!ok) {
                    throw new IllegalStateException("STAFF 권한 부여에 실패했습니다.");
                }
            } catch (AccessDeniedException denied) {
                recordDenialAudit(actor, normalizedTenant, code,
                        AuditAction.PERMISSION_GRANT, ACTION_GRANT_DENIED);
                throw denied;
            }
            dynamicPermissionService.clearPermissionCache();
            recordAudit(actor, normalizedTenant, code, AuditAction.PERMISSION_GRANT, ACTION_GRANT);
            log.info("STAFF 권한 부여 완료: tenant={}, code={}, actorUserId={}",
                    normalizedTenant, code, actor.getId());
        } finally {
            TenantContextHolder.setTenantIdOrClear(previousTenantId);
        }
    }

    @Override
    @Transactional
    public void revokeStaffPermission(User actor, String tenantId, String permissionCode) {
        String normalizedTenant = requireTenantId(tenantId);
        String code = requirePermissionCode(permissionCode);

        if (!AdminRoleUtils.isAdmin(actor)) {
            recordDenialAudit(actor, normalizedTenant, code,
                    AuditAction.PERMISSION_REVOKE, ACTION_REVOKE_DENIED);
            throw new AccessDeniedException(MSG_ADMIN_ONLY);
        }

        String previousTenantId = TenantContextHolder.peekTenantId();
        try {
            TenantContextHolder.setTenantId(normalizedTenant);
            boolean revoked = dynamicPermissionService.revokePermissionIfPresent(TARGET_ROLE, code);
            if (!revoked) {
                throw new EntityNotFoundException(
                        "STAFF 권한 오버라이드", code, "회수할 STAFF 권한 오버라이드가 없습니다.");
            }
            dynamicPermissionService.clearPermissionCache();
            recordAudit(actor, normalizedTenant, code, AuditAction.PERMISSION_REVOKE, ACTION_REVOKE);
            log.info("STAFF 권한 회수 완료: tenant={}, code={}, actorUserId={}",
                    normalizedTenant, code, actor.getId());
        } finally {
            TenantContextHolder.setTenantIdOrClear(previousTenantId);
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
     * 성공 경로 감사 — 예외를 삼키지 않음(호출 TX 롤백).
     */
    private void recordAudit(User actor, String tenantId, String permissionCode,
            AuditAction action, String actionLabel) {
        AuditLog entry = buildAuditEntry(actor, tenantId, permissionCode, action, actionLabel);
        auditLogService.record(entry);
    }

    /**
     * 거부(403) 감사 — {@code REQUIRES_NEW} 로 요청 실패와 무관하게 커밋.
     *
     * <p>감사 저장이 실패해도 예외를 삼키고 호출부가 {@link AccessDeniedException} 을 던지게 둔다
     * (감사 장애가 500 이나 권한 상승으로 바뀌지 않도록 fail-closed).</p>
     */
    private void recordDenialAudit(User actor, String tenantId, String permissionCode,
            AuditAction action, String actionLabel) {
        String suppressKey = denialAuditSuppressKey(actor, permissionCode, actionLabel);
        long now = System.currentTimeMillis();
        Long previous = denialAuditLastWritten.get(suppressKey);
        if (previous != null && (now - previous) < DENIAL_AUDIT_SUPPRESS_WINDOW_MS) {
            log.debug("STAFF 권한 거부 감사 중복 억제(요청은 403 유지): key={}, ageMs={}",
                    suppressKey, now - previous);
            return;
        }
        try {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            template.executeWithoutResult(status -> {
                AuditLog entry = buildAuditEntry(actor, tenantId, permissionCode, action, actionLabel);
                auditLogService.record(entry);
            });
            denialAuditLastWritten.put(suppressKey, now);
        } catch (RuntimeException e) {
            log.error("STAFF 권한 거부 감사 기록 실패(요청은 403 유지): tenant={}, code={}, action={}, "
                    + "actorUserId={}, error={}", tenantId, permissionCode, actionLabel,
                    actor != null ? actor.getId() : null, e.getClass().getSimpleName());
        }
    }

    private static String denialAuditSuppressKey(User actor, String permissionCode, String actionLabel) {
        String userPart = actor != null && actor.getId() != null
                ? String.valueOf(actor.getId())
                : "anonymous";
        return userPart + "|" + permissionCode + "|" + actionLabel;
    }

    private AuditLog buildAuditEntry(User actor, String tenantId, String permissionCode,
            AuditAction action, String actionLabel) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("tenantId", tenantId);
        metadata.put("roleName", TARGET_ROLE);
        metadata.put("permissionCode", permissionCode);
        metadata.put("action", actionLabel);
        return AuditLog.builder()
                .tenantId(tenantId)
                .actorUserId(actor != null ? actor.getId() : null)
                .actorRole(actor != null && actor.getRole() != null
                        ? actor.getRole().getValue() : null)
                .action(action)
                .entityType(ENTITY_TYPE)
                .metadataJson(toJson(metadata))
                .build();
    }

    private static String toJson(Map<String, Object> metadata) {
        try {
            return METADATA_MAPPER.writeValueAsString(metadata);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("감사 metadata JSON 직렬화 실패", e);
        }
    }
}
