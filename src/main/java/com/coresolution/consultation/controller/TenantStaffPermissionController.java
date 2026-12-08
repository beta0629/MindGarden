package com.coresolution.consultation.controller;

import java.util.HashMap;
import java.util.Map;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.StaffPermissionCodeRequest;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.consultation.service.TenantStaffPermissionService;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 센터(테넌트) STAFF 단일 권한 부여·회수 API.
 *
 * <p>전체 역할 덮어쓰기({@code POST /api/v1/permissions/role-permissions})와 분리된
 * 전용 엔드포인트. 대상 역할은 STAFF 고정(CONSULTANT/CLIENT/ADMIN 미지원).</p>
 *
 * <p>호출 권한: {@code PERMISSION_MANAGEMENT} + ADMIN fail-closed.
 * 제한 코드(ErpRestricted/AdminOnly) 부여는 거부, 회수는 오부여 정리용으로 허용.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/permissions/staff")
@RequiredArgsConstructor
@PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
public class TenantStaffPermissionController extends BaseApiController {

    private final TenantStaffPermissionService tenantStaffPermissionService;

    /**
     * STAFF 단일 권한 부여.
     *
     * @param request permissionCode
     * @param session HTTP 세션
     * @return 부여 결과
     */
    @PostMapping("/grant")
    public ResponseEntity<ApiResponse<Map<String, Object>>> grant(
            @RequestBody StaffPermissionCodeRequest request,
            HttpSession session) {
        User actor = requireAdminCaller(session);
        String tenantId = requireCurrentTenant(actor);
        String permissionCode = request != null ? request.getPermissionCode() : null;

        tenantStaffPermissionService.grantStaffPermission(actor, tenantId, permissionCode);
        return success("STAFF 권한이 부여되었습니다.", resultBody(permissionCode));
    }

    /**
     * STAFF 단일 권한 회수.
     *
     * <p>ErpRestricted/AdminOnly 오버라이드 회수도 허용(오부여 정리).</p>
     *
     * @param request permissionCode
     * @param session HTTP 세션
     * @return 회수 결과
     */
    @PostMapping("/revoke")
    public ResponseEntity<ApiResponse<Map<String, Object>>> revoke(
            @RequestBody StaffPermissionCodeRequest request,
            HttpSession session) {
        User actor = requireAdminCaller(session);
        String tenantId = requireCurrentTenant(actor);
        String permissionCode = request != null ? request.getPermissionCode() : null;

        tenantStaffPermissionService.revokeStaffPermission(actor, tenantId, permissionCode);
        return success("STAFF 권한이 회수되었습니다.", resultBody(permissionCode));
    }

    private User requireAdminCaller(HttpSession session) {
        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null || currentUser.getRole() == null) {
            throw new AccessDeniedException("로그인이 필요합니다.");
        }
        if (!currentUser.getRole().isAdmin()) {
            throw new AccessDeniedException("관리자만 STAFF 권한을 부여·회수할 수 있습니다.");
        }
        return currentUser;
    }

    private String requireCurrentTenant(User actor) {
        String tenantId = TenantContextHolder.getTenantId();
        if (!StringUtils.hasText(tenantId) && actor != null) {
            tenantId = actor.getTenantId();
        }
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalStateException("tenantId는 필수입니다.");
        }
        if (StringUtils.hasText(actor.getTenantId())
                && !tenantId.equals(actor.getTenantId())) {
            throw new AccessDeniedException("다른 테넌트의 권한을 변경할 수 없습니다.");
        }
        TenantContextHolder.setTenantId(tenantId);
        return tenantId;
    }

    private static Map<String, Object> resultBody(String permissionCode) {
        Map<String, Object> data = new HashMap<>();
        data.put("roleName", UserRole.STAFF.name());
        data.put("permissionCode", permissionCode);
        return data;
    }
}
