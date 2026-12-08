package com.coresolution.core.controller;

import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.dto.RolePermissionRequest;
import com.coresolution.core.dto.RolePermissionResponse;
import com.coresolution.core.service.RolePermissionService;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.consultation.entity.User;
import com.coresolution.core.context.TenantContextHolder;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 테넌트별 권한 관리 컨트롤러
 * 테넌트 관리자가 역할별 권한을 동적으로 관리
 *
 * 표준화 완료: BaseApiController 상속, ApiResponse 사용, GlobalExceptionHandler에 위임
 *
 * <p>Domain-2: catalog {@code PERMISSION_MANAGEMENT} (hasPermission, AdminOnly).
 * ADMIN 은 evaluator 단락으로 시드 없이 허용. 쓰기 메서드는
 * {@link AdminRoleUtils#isAdmin} 이중 가드(fail-closed). 테넌트 격리는 서비스
 * {@code validateTenantAccess} 가 유지한다.</p>
 *
 * @author CoreSolution
 * @version 2.1.0
 * @since 2025-01-XX
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/tenant/roles/{tenantRoleId}/permissions")
@RequiredArgsConstructor
@PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
public class TenantPermissionManagementController extends BaseApiController {

    private final RolePermissionService permissionService;

    /**
     * 역할별 권한 목록 조회
     *
     * @param tenantRoleId 테넌트 역할 ID
     * @param session HTTP 세션
     * @return 권한 목록
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<RolePermissionResponse>>> getPermissions(
            @PathVariable String tenantRoleId, HttpSession session) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            throw new IllegalArgumentException("테넌트 정보가 없습니다.");
        }

        List<RolePermissionResponse> permissions = permissionService.getPermissions(tenantId, tenantRoleId);
        return success(permissions);
    }

    /**
     * 권한 추가
     *
     * @param tenantRoleId 테넌트 역할 ID
     * @param request 권한 요청
     * @param session HTTP 세션
     * @return 추가된 권한
     */
    @PostMapping
    public ResponseEntity<ApiResponse<RolePermissionResponse>> addPermission(
            @PathVariable String tenantRoleId,
            @RequestBody RolePermissionRequest request,
            HttpSession session) {
        User currentUser = requireAdminWriter(session);
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            throw new IllegalArgumentException("테넌트 정보가 없습니다.");
        }

        String grantedBy = currentUser.getId() != null
                ? currentUser.getId().toString()
                : "system";

        RolePermissionResponse permission = permissionService.addPermission(
            tenantId, tenantRoleId, request, grantedBy);
        return created("권한이 추가되었습니다.", permission);
    }

    /**
     * 권한 수정
     *
     * @param tenantRoleId 테넌트 역할 ID
     * @param permissionId 권한 ID
     * @param request 권한 요청
     * @param session HTTP 세션
     * @return 수정된 권한
     */
    @PutMapping("/{permissionId}")
    public ResponseEntity<ApiResponse<RolePermissionResponse>> updatePermission(
            @PathVariable String tenantRoleId,
            @PathVariable Long permissionId,
            @RequestBody RolePermissionRequest request,
            HttpSession session) {
        User currentUser = requireAdminWriter(session);
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            throw new IllegalArgumentException("테넌트 정보가 없습니다.");
        }

        String updatedBy = currentUser.getId() != null
                ? currentUser.getId().toString()
                : "system";

        RolePermissionResponse permission = permissionService.updatePermission(
            tenantId, permissionId, request, updatedBy);
        return updated("권한이 수정되었습니다.", permission);
    }

    /**
     * 권한 삭제
     *
     * @param tenantRoleId 테넌트 역할 ID
     * @param permissionId 권한 ID
     * @param session HTTP 세션
     * @return 삭제 결과
     */
    @DeleteMapping("/{permissionId}")
    public ResponseEntity<ApiResponse<Void>> removePermission(
            @PathVariable String tenantRoleId,
            @PathVariable Long permissionId,
            HttpSession session) {
        User currentUser = requireAdminWriter(session);
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            throw new IllegalArgumentException("테넌트 정보가 없습니다.");
        }

        String deletedBy = currentUser.getId() != null
                ? currentUser.getId().toString()
                : "system";

        permissionService.removePermission(tenantId, permissionId, deletedBy);
        return deleted("권한이 삭제되었습니다.");
    }

    /**
     * 쓰기 API ADMIN fail-closed (PreAuthorize AdminOnly + 이중 가드).
     *
     * @param session HTTP 세션
     * @return 관리자 사용자
     * @throws AccessDeniedException 미인증·비관리자
     */
    private static User requireAdminWriter(HttpSession session) {
        User currentUser = SessionUtils.getCurrentUser(session);
        if (!AdminRoleUtils.isAdmin(currentUser)) {
            throw new AccessDeniedException("관리자만 역할 권한을 변경할 수 있습니다.");
        }
        return currentUser;
    }
}
