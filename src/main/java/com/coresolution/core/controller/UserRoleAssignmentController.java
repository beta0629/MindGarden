package com.coresolution.core.controller;

import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.dto.UserRoleAssignmentRequest;
import com.coresolution.core.dto.UserRoleAssignmentResponse;
import com.coresolution.core.service.UserRoleAssignmentService;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.consultation.util.AdminRoleUtils;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 사용자 역할 할당 컨트롤러
 * 
 * 표준화 완료: BaseApiController 상속, ApiResponse 사용, GlobalExceptionHandler에 위임
 * 
 * @author CoreSolution
 * @version 2.0.0
 * @since 2025-01-XX
 */
@Slf4j
@RestController
@RequestMapping({"/api/v1/users/{userId}/roles", "/api/users/{userId}/roles"}) // v1 경로 추가, 레거시 경로 유지
@RequiredArgsConstructor
@PreAuthorize(PermissionExpressionConstants.HAS_USER_ROLE_MANAGEMENT)
public class UserRoleAssignmentController extends BaseApiController {
    
    private final UserRoleAssignmentService assignmentService;
    
    /**
     * 사용자 역할 목록 조회
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<UserRoleAssignmentResponse>>> getUserRoles(
            @PathVariable Long userId,
            @RequestParam String tenantId) {
        log.info("🔍 사용자 역할 목록 조회: userId={}, tenantId={}", userId, tenantId);
        
        List<UserRoleAssignmentResponse> roles = assignmentService.getUserRoles(userId, tenantId);
        log.info("✅ 사용자 역할 목록 조회 완료: userId={}, tenantId={}, count={}", userId, tenantId, roles.size());
        
        return success(roles);
    }
    
    /**
     * 역할 할당
     */
    @PostMapping
    public ResponseEntity<ApiResponse<UserRoleAssignmentResponse>> assignRole(
            @PathVariable Long userId,
            @RequestBody UserRoleAssignmentRequest request,
            HttpSession session) {
        log.info("🔧 역할 할당 요청: userId={}, tenantId={}, tenantRoleId={}", 
                userId, request.getTenantId(), request.getTenantRoleId());
        
        User currentUser = requireAdminWriter(session);
        String assignedBy = currentUser.getId() != null
                ? currentUser.getId().toString()
                : "system";
        
        UserRoleAssignmentResponse assignment = assignmentService.assignRole(userId, request, assignedBy);
        log.info("✅ 역할 할당 완료: userId={}, tenantId={}, tenantRoleId={}", 
                userId, assignment.getTenantId(), assignment.getTenantRoleId());
        
        return created("역할이 할당되었습니다.", assignment);
    }
    
    /**
     * 역할 해제
     */
    @DeleteMapping("/{assignmentId}")
    public ResponseEntity<ApiResponse<Void>> revokeRole(
            @PathVariable Long userId,
            @PathVariable String assignmentId,
            HttpSession session) {
        log.info("🗑️ 역할 해제 요청: userId={}, assignmentId={}", userId, assignmentId);
        
        User currentUser = requireAdminWriter(session);
        String revokedBy = currentUser.getId() != null
                ? currentUser.getId().toString()
                : "system";
        
        assignmentService.revokeRole(userId, assignmentId, revokedBy);
        log.info("✅ 역할 해제 완료: userId={}, assignmentId={}", userId, assignmentId);
        
        return deleted("역할이 해제되었습니다.");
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
            throw new AccessDeniedException("관리자만 사용자 역할을 변경할 수 있습니다.");
        }
        return currentUser;
    }
    
    /**
     * 현재 활성 역할 조회
     */
    @GetMapping("/current")
    public ResponseEntity<ApiResponse<UserRoleAssignmentResponse>> getCurrentActiveRole(
            @PathVariable Long userId,
            @RequestParam String tenantId,
            @RequestParam(required = false) Long branchId) {
        log.info("🔍 현재 활성 역할 조회: userId={}, tenantId={}, branchId={}", userId, tenantId, branchId);
        
        UserRoleAssignmentResponse role = assignmentService.getCurrentActiveRole(userId, tenantId, branchId);
        if (role == null) {
            // 식별자는 위 로그에만 남긴다 (응답 문구에 세션·테넌트 값 금지)
            throw new EntityNotFoundException("활성 역할을 찾을 수 없습니다.");
        }
        
        log.info("✅ 현재 활성 역할 조회 완료: userId={}, tenantId={}, tenantRoleId={}", 
                userId, tenantId, role.getTenantRoleId());
        return success(role);
    }
}

