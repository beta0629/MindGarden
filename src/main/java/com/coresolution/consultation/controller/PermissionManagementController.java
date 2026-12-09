package com.coresolution.consultation.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.PermissionGrantUserFacingMessages;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.Permission;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.ForbiddenException;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 권한 관리 컨트롤러
 * 동적 권한 시스템을 관리하기 위한 API 제공
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-09-12
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/permissions") // 표준화 2025-12-05: 레거시 경로 제거
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class PermissionManagementController extends BaseApiController {
    
    private final DynamicPermissionService dynamicPermissionService;
    private final PermissionRepository permissionRepository;
    
    /**
     * 현재 사용자의 권한 목록 조회
     */
    @GetMapping("/my-permissions")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getMyPermissions(HttpSession session) {
        log.info("🔍 권한 조회 API 호출 시작");
        log.info("🔍 세션 ID: {}", session.getId());
        
        User currentUser = SessionUtils.getCurrentUser(session);
        log.info("🔍 세션에서 가져온 사용자: {}", currentUser != null ? EmailLogMasking.maskForLog(currentUser.getEmail()) : "null");
        
        if (currentUser == null) {
            log.warn("⚠️ 세션에 사용자 정보가 없습니다");
            throw new RuntimeException("로그인이 필요합니다.");
        }
        
        log.info("🔍 사용자 역할: {}", currentUser.getRole());
        
        // 권한 조회 시 예외 발생해도 빈 리스트 반환 (500 오류 방지)
        List<String> permissions;
        try {
            permissions = dynamicPermissionService.getUserPermissionsAsStringList(currentUser);
            log.info("🔍 사용자 권한 목록: {}", permissions);
        } catch (Exception e) {
            log.error("❌ 권한 조회 실패 (빈 리스트 반환): 사용자={}, 오류={}", currentUser.getUserId(), e.getMessage(), e);
            permissions = new java.util.ArrayList<>();
        }

        // 표시=집행: 비관리자는 AdminOnly·ErpRestricted 코드를 fail-closed 로 숨김
        UserRole currentRole = currentUser.getRole();
        if (currentRole == null || !currentRole.isAdmin()) {
            permissions = permissions.stream()
                    .filter(code -> !AdminOnlyCatalogPermissions.isAdminOnlyRestricted(code)
                            && !ErpRestrictedPermissions.isErpRestricted(code))
                    .collect(Collectors.toList());
        }
        
        Map<String, Object> data = new HashMap<>();
        data.put("userRole", currentUser.getRole());
        data.put("permissions", permissions);
        data.put("permissionCount", permissions.size());
        
        return success(data);
    }
    
    /**
     * 프론트엔드용 권한 체크 API
     * 특정 권한을 가졌는지 확인
     */
    @PostMapping("/check-permission")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkUserPermission(@RequestBody Map<String, String> request, HttpSession session) {
        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new RuntimeException("로그인이 필요합니다.");
        }
        
        String permissionCode = request.get("permission");
        if (permissionCode == null) {
            throw new RuntimeException("permission 파라미터가 필요합니다.");
        }
        
        boolean hasPermission = dynamicPermissionService.hasPermission(currentUser, permissionCode);
        
        Map<String, Object> data = new HashMap<>();
        data.put("userRole", currentUser.getRole());
        data.put("permission", permissionCode);
        data.put("hasPermission", hasPermission);
        
        return success(data);
    }
    
    /**
     * 특정 역할의 권한 목록 조회
     */
    @GetMapping("/role/{roleName}")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRolePermissions(@PathVariable String roleName) {
        log.info("🔍 역할 권한 조회: roleName={}", roleName);
        UserRole role = UserRole.fromString(roleName);
        
        // 캐시 우회하여 직접 DB에서 조회
        List<Map<String, Object>> permissions = dynamicPermissionService.getRolePermissions(roleName);
        List<String> permissionCodes = permissions.stream()
            .map(p -> (String) p.get("permission_code"))
            .filter(code -> code != null)
            .collect(java.util.stream.Collectors.toList());
        
        log.info("🔍 DB에서 조회한 권한: {}", permissionCodes);
        
        // 프론트엔드에서 expect하는 형식으로 변환
        List<Map<String, Object>> resultPermissions = permissionCodes.stream()
            .map(code -> {
                Map<String, Object> perm = new HashMap<>();
                perm.put("permission_code", code);
                perm.put("permissionCode", code);
                return perm;
            })
            .collect(java.util.stream.Collectors.toList());
        
        Map<String, Object> data = new HashMap<>();
        data.put("role", role);
        data.put("permissions", resultPermissions);
        data.put("permissionCount", resultPermissions.size());
        
        return success(data);
    }
    
    /**
     * 특정 권한을 가진 역할 목록 조회
     */
    @GetMapping("/permission/{permissionCode}/roles")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRolesWithPermission(@PathVariable String permissionCode) {
        List<UserRole> roles = dynamicPermissionService.getRolesWithPermission(permissionCode);
        
        Map<String, Object> data = new HashMap<>();
        data.put("permissionCode", permissionCode);
        data.put("roles", roles);
        data.put("roleCount", roles.size());
        
        return success(data);
    }
    
    /**
     * 권한 체크 테스트
     */
    @PostMapping("/check")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkPermission(@RequestBody Map<String, String> request) {
        String roleName = request.get("role");
        String permissionCode = request.get("permission");
        
        if (roleName == null || permissionCode == null) {
            throw new RuntimeException("role과 permission 파라미터가 필요합니다.");
        }
        
        UserRole role = UserRole.fromString(roleName);
        boolean hasPermission = dynamicPermissionService.hasPermission(role, permissionCode);
        
        Map<String, Object> data = new HashMap<>();
        data.put("role", role);
        data.put("permission", permissionCode);
        data.put("hasPermission", hasPermission);
        
        return success(data);
    }
    
    /**
     * 모든 권한 코드 목록 조회
     */
    @GetMapping("/codes")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllPermissionCodes() {
        // 카탈로그 SSOT — permissions 테이블 활성 행만 (하드코딩·미존재 코드 제거)
        Map<String, Object> permissionCodes = new HashMap<>();
        for (Permission permission : permissionRepository.findByIsActiveTrue()) {
            if (permission.getPermissionCode() != null) {
                permissionCodes.put(
                        permission.getPermissionCode(),
                        permission.getPermissionName() != null
                                ? permission.getPermissionName()
                                : permission.getPermissionCode());
            }
        }
        return success(permissionCodes);
    }
    
    /**
     * 사용자 역할에 따라 관리 가능한 권한만 조회
     */
    @GetMapping("/manageable")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getManageablePermissions(HttpSession session) {
        log.info("🔍 관리 가능한 권한 조회 시작");
        
        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            log.warn("⚠️ 세션에 사용자 정보가 없습니다");
            throw new RuntimeException("로그인이 필요합니다.");
        }

        log.info("🔍 현재 사용자: {} ({})", EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());

        // 관리자 역할 확인 (표준화 2025-12-05: enum 활용)
        UserRole currentUserRole = currentUser.getRole();
        boolean isAdmin = currentUserRole.isAdmin();
        
        log.info("🔍 관리자 권한 확인: isAdmin={}", isAdmin);
        
        if (!isAdmin) {
            log.warn("⚠️ 관리자 권한이 없습니다: 역할={}", currentUserRole);
            throw new ForbiddenException("권한이 없습니다. 관리자만 권한을 관리할 수 있습니다.");
        }

        log.info("🔍 관리 가능한 권한 조회 요청: 사용자 역할={}", currentUserRole);

        // 사용자 역할에 따라 관리 가능한 권한만 필터링
        log.info("🔍 데이터베이스에서 권한 목록 조회");
        List<Permission> permissions = permissionRepository.findByIsActiveTrue();
        List<Map<String, Object>> allPermissions = permissions.stream()
            .map(p -> {
                Map<String, Object> map = new HashMap<>();
                map.put("permissionCode", p.getPermissionCode());
                map.put("permissionName", p.getPermissionName());
                map.put("category", p.getCategory() != null ? p.getCategory() : "기타");
                return map;
            })
            .collect(Collectors.toList());
        log.info("🔍 데이터베이스 권한 목록 조회 완료: 권한 수={}", allPermissions.size());
        
        List<Map<String, Object>> manageablePermissions = filterManageablePermissions(currentUserRole.name(), allPermissions);

        log.info("✅ 관리 가능한 권한 조회 완료: 역할={}, 권한수={}", currentUserRole, manageablePermissions.size());

        Map<String, Object> data = new HashMap<>();
        data.put("permissions", manageablePermissions);
        data.put("count", manageablePermissions.size());
        data.put("userRole", currentUserRole.name());

        return success(data);
    }


    /**
     * 사용자 역할에 따라 관리 가능한 권한 필터링
     * 동적으로 데이터베이스에서 현재 사용자의 권한을 조회하여 필터링
     * 표준화 2025-12-05: 표준 관리자 역할만 사용 (ADMIN, TENANT_ADMIN, PRINCIPAL, OWNER)
     */
    private List<Map<String, Object>> filterManageablePermissions(String userRole, List<Map<String, Object>> allPermissions) {
        log.info("🔍 동적 권한 필터링 시작: 사용자 역할={}", userRole);
        
        // 표준 관리자 역할 확인 (표준화 2025-12-05: 레거시 역할 제거)
        UserRole role = UserRole.fromString(userRole);
        if (role != null && role.isAdmin()) {
            log.info("✅ 표준 관리자 역할 {}은 모든 권한 관리 가능", userRole);
            return allPermissions;
        }
        
        // 관리자가 아닌 경우 빈 리스트 반환
        log.warn("❌ 관리자 역할이 아님: {}", userRole);
        return List.of();
    }

    /**
     * 역할별 권한 설정
     */
    @PostMapping("/role-permissions")
    @PreAuthorize(PermissionExpressionConstants.HAS_PERMISSION_MANAGEMENT)
    public ResponseEntity<ApiResponse<Map<String, Object>>> setRolePermissions(@RequestBody Map<String, Object> request, HttpSession session) {
        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new RuntimeException("인증이 필요합니다.");
        }
        
        // 관리자 역할 확인 (표준화 2025-12-05: enum 활용)
        UserRole currentUserRole = currentUser.getRole();
        log.info("🔍 권한 저장 요청: 사용자 역할={}, 이메일={}", currentUserRole, EmailLogMasking.maskForLog(currentUser.getEmail()));
        
        boolean isAdmin = currentUserRole.isAdmin();
        
        log.info("🔍 관리자 권한 확인: isAdmin={}", isAdmin);
        
        if (!isAdmin) {
            log.warn("❌ 관리자 권한 없음: 역할={}", currentUserRole);
            throw new ForbiddenException("권한이 없습니다. 관리자만 권한을 변경할 수 있습니다.");
        }
        
        String roleName = (String) request.get("roleName");
        @SuppressWarnings("unchecked")
        List<String> permissionCodes = (List<String>) request.get("permissionCodes");
        
        if (roleName == null || permissionCodes == null) {
            throw new RuntimeException("roleName과 permissionCodes가 필요합니다.");
        }

        List<String> opsExclusiveCodes = permissionCodes.stream()
                .filter(OpsExclusiveCatalogPermissions::isOpsExclusive)
                .toList();
        if (!opsExclusiveCodes.isEmpty()) {
            throw new org.springframework.security.access.AccessDeniedException(
                    appendCodesWithoutDoublePunctuation(
                            PermissionGrantUserFacingMessages.MSG_OPS_EXCLUSIVE_NOT_GRANTABLE_TO_TENANT_ROLE,
                            opsExclusiveCodes));
        }

        UserRole targetRole = UserRole.fromString(roleName);
        if (targetRole != null && !targetRole.isAdmin()) {
            List<String> restrictedCodes = permissionCodes.stream()
                    .filter(code -> ErpRestrictedPermissions.isErpRestricted(code)
                            || AdminOnlyCatalogPermissions.isAdminOnlyRestricted(code))
                    .toList();
            if (!restrictedCodes.isEmpty()) {
                throw new org.springframework.security.access.AccessDeniedException(
                        appendCodesWithoutDoublePunctuation(
                                PermissionGrantUserFacingMessages.MSG_ADMIN_ONLY_NOT_GRANTABLE_TO_NON_ADMIN_ROLE,
                                restrictedCodes));
            }
        }
        
        // 역할 계층 구조에 따른 권한 변경 제한 (표준화 2025-12-05: 표준 역할만 사용)
        UserRole roleNameEnum = targetRole;
        boolean canManageRole = false;
        
        // 자신의 역할에 대한 권한 변경은 항상 허용
        if (currentUserRole == roleNameEnum) {
            log.info("✅ 자신의 역할 권한 변경 요청 - 허용");
            canManageRole = true;
        }
        // 표준 관리자 역할은 다른 표준 관리자 역할과 일반 역할(CONSULTANT, CLIENT) 관리 가능
        // 표준화 2025-12-05: 레거시 역할 제거, 표준 관리자 역할만 사용
        else if (currentUserRole.isAdmin()) {
            // 표준 관리자는 다른 표준 관리자 역할, 상담사, 내담자, 사무원 역할 관리 가능
            if (roleNameEnum != null && (roleNameEnum.isAdmin()
                    || roleNameEnum == UserRole.CONSULTANT
                    || roleNameEnum == UserRole.CLIENT
                    || roleNameEnum.isStaff())) {
                canManageRole = true;
            }
        }
        
        if (!canManageRole) {
            throw new RuntimeException("해당 역할의 권한을 변경할 권한이 없습니다.");
        }
        
        // 역할별 권한 설정
        dynamicPermissionService.setRolePermissions(roleName, permissionCodes);
        
        log.info("✅ 역할별 권한 설정 완료: role={}, permissions={}, 설정자={}", 
                roleName, permissionCodes.size(), currentUser.getRole());
        
        Map<String, Object> data = new HashMap<>();
        data.put("roleName", roleName);
        data.put("permissionCount", permissionCodes.size());

        return success("역할별 권한이 성공적으로 설정되었습니다.", data);
    }

    /**
     * 메시지 끝의 마침표 뒤에 {@code : codes} 가 붙지 않도록 이어 붙인다.
     *
     * @param message 사용자 메시지 (마침표로 끝날 수 있음)
     * @param codes   권한 코드 목록
     * @return {@code 메시지(마침표 제거): [codes]} 형태
     */
    private static String appendCodesWithoutDoublePunctuation(String message, List<String> codes) {
        String base = message != null && message.endsWith(".")
                ? message.substring(0, message.length() - 1)
                : message;
        return base + ": " + codes;
    }
}
