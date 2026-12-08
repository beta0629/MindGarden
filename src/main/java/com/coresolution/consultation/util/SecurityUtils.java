package com.coresolution.consultation.util;

// 표준화 2025-12-05: 브랜치/HQ 개념 제거, 역할 체크를 공통코드 기반 동적 조회로 통합 (TENANT_ROLE_SYSTEM_STANDARD.md 준수)

import java.util.Map;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.utils.SessionUtils;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import jakarta.servlet.http.HttpSession;

/**
 * 보안 관련 공통 유틸리티 클래스
 * 권한 체크 및 리다이렉트 처리를 통합 관리
 * 
 * <p><b>⚠️ Deprecated 경고:</b> 이 클래스의 역할 기반 권한 체크 메서드들은 
 * {@link PermissionCheckUtils}로 마이그레이션되어야 합니다.</p>
 * 
 * <p><b>권장 사용:</b> 새로운 코드에서는 {@link PermissionCheckUtils}를 사용하세요.
 * 이 클래스는 하위 호환성을 위해 유지되지만, 점진적으로 마이그레이션될 예정입니다.</p>
 * 
 * <h3>마이그레이션 가이드:</h3>
 * <ul>
 *   <li>{@code SecurityUtils.checkPermission(session, UserRole.ADMIN)} 
 *       → {@code PermissionCheckUtils.checkPermission(session, "USER_MANAGE", dynamicPermissionService)}</li>
 *   <li>{@code SecurityUtils.checkHQPermission(session)} 
 *       → {@code PermissionCheckUtils.checkPermission(session, "ADMIN" // 표준화 2025-12-05: 브랜치/HQ 개념 제거, dynamicPermissionService)}</li>
 * </ul>
 * 
 * @author MindGarden
 * @version 2.0.0 (Deprecated 메서드 추가)
 * @since 2025-01-17
 * @deprecated 역할 기반 권한 체크는 {@link PermissionCheckUtils}로 마이그레이션 권장
 * @see PermissionCheckUtils
 */
@Deprecated
@Component
public class SecurityUtils implements ApplicationContextAware {
    
    private static ApplicationContext applicationContext;
    
    @Override
    public void setApplicationContext(@org.springframework.lang.NonNull ApplicationContext context) throws BeansException {
        applicationContext = context;
    }
    
    
    /**
     * 사용자 인증 상태 확인
     * 
     * @param session HTTP 세션
     * @return 인증된 사용자 또는 null
     */
    public static User getAuthenticatedUser(HttpSession session) {
        return SessionUtils.getCurrentUser(session);
    }
    
    /**
     * 사용자 인증 여부 확인
     * 
     * @param session HTTP 세션
     * @return 인증 여부
     */
    public static boolean isAuthenticated(HttpSession session) {
        return getAuthenticatedUser(session) != null;
    }
    
    /**
     * 특정 역할 권한 확인
     * 
     * @param session HTTP 세션
     * @param requiredRoles 필요한 역할들
     * @return 권한 여부
     * @deprecated 역할 기반 권한 체크는 하드코딩된 역할을 사용합니다. 
     *             동적 권한 시스템을 사용하려면 {@link PermissionCheckUtils#checkPermission}을 사용하세요.
     */
    @Deprecated
    public static boolean hasAnyRole(HttpSession session, UserRole... requiredRoles) {
        User user = getAuthenticatedUser(session);
        if (user == null) {
            return false;
        }
        
        for (UserRole role : requiredRoles) {
            if (role.equals(user.getRole())) {
                return true;
            }
        }
        return false;
    }
    
    /**
     * 특정 역할 권한 확인 (단일 역할)
     * 
     * @param session HTTP 세션
     * @param requiredRole 필요한 역할
     * @return 권한 여부
     * @deprecated 역할 기반 권한 체크는 하드코딩된 역할을 사용합니다. 
     *             동적 권한 시스템을 사용하려면 {@link PermissionCheckUtils#checkPermission}을 사용하세요.
     */
    @Deprecated
    public static boolean hasRole(HttpSession session, UserRole requiredRole) {
        return hasAnyRole(session, requiredRole);
    }
    
    /**
     * 본사 사용자 권한 확인
     * 
     * @param session HTTP 세션
     * @return 본사 사용자 여부
     * @deprecated 역할 기반 권한 체크는 하드코딩된 역할을 사용합니다. 
     *             동적 권한 시스템을 사용하려면 {@link PermissionCheckUtils#checkPermission}을 사용하세요.
     */
    /**
     * @Deprecated - 🚨 레거시 메서드: 본사 개념 제거
     * 표준화 2025-12-05: 본사 개념이 제거되었으므로 더 이상 사용하지 마세요.
     * 대신 isAdmin() 또는 PermissionCheckUtils를 사용하세요.
     */
    @Deprecated
    public static boolean isHQUser(HttpSession session) {
        // 하위 호환성: 표준 관리자 역할로 매핑
        return isAdmin(session);
    }
    
    /**
     * 관리자 권한 확인
     * 표준화 2025-12-05: 표준 관리자 역할만 체크 (ADMIN, TENANT_ADMIN, PRINCIPAL, OWNER)
     * 
     * @param session HTTP 세션
     * @return 관리자 여부
     * @deprecated 역할 기반 권한 체크는 하드코딩된 역할을 사용합니다. 
     *             동적 권한 시스템을 사용하려면 {@link PermissionCheckUtils#checkPermission}을 사용하세요.
     */
    @Deprecated
    public static boolean isAdmin(HttpSession session) {
        // 표준화 2025-12-05: 표준 관리자 역할만 체크
        User user = SessionUtils.getCurrentUser(session);
        if (user == null || user.getRole() == null) {
            return false;
        }
        return user.getRole().isAdmin();
    }
    
    /**
     * @Deprecated - 🚨 레거시 메서드: 브랜치 개념 제거
     * 표준화 2025-12-05: 브랜치 개념이 제거되었으므로 더 이상 사용하지 마세요.
     * 대신 isAdmin() 또는 PermissionCheckUtils를 사용하세요.
     */
    @Deprecated
    public static boolean isBranchAdmin(HttpSession session) {
        // 하위 호환성: 표준 관리자 역할로 매핑
        return isAdmin(session);
    }
    
    /**
     * 권한 없음 응답 생성 (로그인 페이지 리다이렉트)
     * 
     * @param message 오류 메시지
     * @return FORBIDDEN 응답
     */
    public static ResponseEntity<Map<String, Object>> createForbiddenResponse(String message) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(Map.of(
                "success", false,
                "message", message,
                "redirectToLogin", true
            ));
    }
    
    /**
     * 권한 없음 응답 생성 (기본 메시지)
     * 
     * @return FORBIDDEN 응답
     */
    public static ResponseEntity<Map<String, Object>> createForbiddenResponse() {
        return createForbiddenResponse("접근 권한이 없습니다.");
    }
    
    /**
     * 인증 필요 응답 생성 (로그인 페이지 리다이렉트)
     * 
     * @param message 오류 메시지
     * @return UNAUTHORIZED 응답
     */
    public static ResponseEntity<Map<String, Object>> createUnauthorizedResponse(String message) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(Map.of(
                "success", false,
                "message", message,
                "redirectToLogin", true
            ));
    }
    
    /**
     * 인증 필요 응답 생성 (기본 메시지)
     * 
     * @return UNAUTHORIZED 응답
     */
    public static ResponseEntity<Map<String, Object>> createUnauthorizedResponse() {
        return createUnauthorizedResponse("로그인이 필요합니다.");
    }
    
    /**
     * 권한 체크 및 응답 생성
     * 
     * @param session HTTP 세션
     * @param requiredRoles 필요한 역할들
     * @return 권한 있으면 null, 없으면 FORBIDDEN 응답
     * @deprecated 역할 기반 권한 체크는 하드코딩된 역할을 사용합니다. 
     *             동적 권한 시스템을 사용하려면 {@link PermissionCheckUtils#checkPermission}을 사용하세요.
     *             
     * <p><b>마이그레이션 예시:</b></p>
     * <pre>{@code
     * // 기존 코드
     * SecurityUtils.checkPermission(session, UserRole.ADMIN);
     * 
     * // 새 코드
     * PermissionCheckUtils.checkPermission(session, "USER_MANAGE", dynamicPermissionService);
     * }</pre>
     */
    @Deprecated
    public static ResponseEntity<Map<String, Object>> checkPermission(HttpSession session, UserRole... requiredRoles) {
        if (!isAuthenticated(session)) {
            return createUnauthorizedResponse();
        }
        
        if (!hasAnyRole(session, requiredRoles)) {
            return createForbiddenResponse("해당 기능에 대한 접근 권한이 없습니다.");
        }
        
        return null; // 권한 있음
    }
    
    /**
     * 본사 사용자 권한 체크
     * 
     * @param session HTTP 세션
     * @return 권한 있으면 null, 없으면 FORBIDDEN 응답
     * @deprecated 역할 기반 권한 체크는 하드코딩된 역할을 사용합니다. 
     *             동적 권한 시스템을 사용하려면 {@link PermissionCheckUtils#checkPermission}을 사용하세요.
     */
    /**
     * @Deprecated - 🚨 레거시 메서드: 본사 개념 제거
     * 표준화 2025-12-05: 본사 개념이 제거되었으므로 더 이상 사용하지 마세요.
     * 대신 checkAdminPermission() 또는 PermissionCheckUtils.checkPermission()을 사용하세요.
     */
    @Deprecated
    public static ResponseEntity<Map<String, Object>> checkHQPermission(HttpSession session) {
        // 하위 호환성: 표준 관리자 역할로 매핑
        return checkAdminPermission(session);
    }
    
    /**
     * 관리자 권한 체크
     * 표준화 2025-12-05: 표준 관리자 역할만 체크 (ADMIN, TENANT_ADMIN, PRINCIPAL, OWNER)
     * 
     * @param session HTTP 세션
     * @return 권한 있으면 null, 없으면 FORBIDDEN 응답
     * @deprecated 역할 기반 권한 체크는 하드코딩된 역할을 사용합니다. 
     *             동적 권한 시스템을 사용하려면 {@link PermissionCheckUtils#checkAdminPermission}을 사용하세요.
     */
    @Deprecated
    public static ResponseEntity<Map<String, Object>> checkAdminPermission(HttpSession session) {
        // 표준화 2025-12-05: 표준 관리자 역할만 체크
        return checkPermission(session, UserRole.ADMIN);
    }
    
    /**
     * @Deprecated - 🚨 레거시 메서드: 브랜치 개념 제거
     * 표준화 2025-12-05: 브랜치 개념이 제거되었으므로 더 이상 사용하지 마세요.
     * 대신 checkAdminPermission() 또는 PermissionCheckUtils.checkPermission()을 사용하세요.
     */
    @Deprecated
    public static ResponseEntity<Map<String, Object>> checkBranchAdminPermission(HttpSession session) {
        // 하위 호환성: 표준 관리자 역할로 매핑
        return checkAdminPermission(session);
    }
}
