package com.coresolution.consultation.controller;

import java.time.LocalDateTime;
import java.util.List;
import com.coresolution.consultation.dto.ProfileImageInfo;
import com.coresolution.consultation.dto.UserResponse;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.util.PermissionCheckUtils;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 사용자 관리 Controller
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/users") // 표준화 2025-12-05: 레거시 경로 제거
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class UserController extends BaseApiController {
    
    private final UserService userService;
    private final DynamicPermissionService dynamicPermissionService;
    private final ClientPathAccessGuard clientPathAccessGuard;
    
    // ==================== 기본 CRUD 메서드 ====================
    
    // ==================== 사용자별 조회 메서드 ====================
    
    /**
     * 이메일로 사용자 조회 (USER_MANAGE 필요). 비밀번호 등 비밀 필드는 DTO로 제외.
     *
     * @param email 이메일
     * @param session HTTP 세션
     * @return 사용자 응답 DTO
     */
    @GetMapping("/email/{email}")
    public ResponseEntity<ApiResponse<UserResponse>> getByEmail(
            @PathVariable String email, HttpSession session) {
        ResponseEntity<?> permissionCheck =
                PermissionCheckUtils.checkAdminPermission(session, dynamicPermissionService);
        if (permissionCheck != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }
        User user = userService.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        return success(UserResponse.from(user));
    }
    
    /**
     * 닉네임으로 사용자 조회 (USER_MANAGE 필요).
     *
     * @param nickname 닉네임
     * @param session HTTP 세션
     * @return 사용자 응답 DTO
     */
    @GetMapping("/nickname/{nickname}")
    public ResponseEntity<ApiResponse<UserResponse>> getByNickname(
            @PathVariable String nickname, HttpSession session) {
        ResponseEntity<?> permissionCheck =
                PermissionCheckUtils.checkAdminPermission(session, dynamicPermissionService);
        if (permissionCheck != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }
        User user = userService.findByNickname(nickname)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        return success(UserResponse.from(user));
    }
    
    /**
     * 전화번호로 사용자 조회 (USER_MANAGE 필요). 테넌트 스코프는 UserService.findByPhone 에 위임.
     *
     * @param phone 전화번호
     * @param session HTTP 세션
     * @return 사용자 응답 DTO
     */
    @GetMapping("/phone/{phone}")
    public ResponseEntity<ApiResponse<UserResponse>> getByPhone(
            @PathVariable String phone, HttpSession session) {
        ResponseEntity<?> permissionCheck =
                PermissionCheckUtils.checkAdminPermission(session, dynamicPermissionService);
        if (permissionCheck != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }
        User user = userService.findByPhone(phone)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
        return success(UserResponse.from(user));
    }
    
    /**
     * 역할별 사용자 조회
     */
    @GetMapping("/role/{role}")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByRole(@PathVariable String role, HttpSession session) {
        requireUserManage(session);
        User currentUser = SessionUtils.getCurrentUser(session);
        String currentBranchCode = currentUser != null ? currentUser.getBranchCode() : null;
        log.info("🔍 현재 사용자 지점코드: {}", currentBranchCode);
        
        List<User> allUsers = userService.findByRole(role);
        List<User> users = allUsers.stream()
            .filter(user -> {
                if (currentBranchCode == null || currentBranchCode.trim().isEmpty()) {
                    return true;
                }
                return currentBranchCode.equals(user.getBranchCode());
            })
            .collect(java.util.stream.Collectors.toList());
        
        log.info("🔍 역할별 사용자 조회 완료 - 전체: {}, 필터링 후: {}", allUsers.size(), users.size());
        return success(UserResponse.fromList(users));
    }
    
    /**
     * 역할별 사용자 페이징 조회
     */
    @GetMapping("/role/{role}/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getByRolePaged(
            @PathVariable String role, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        Page<User> users = userService.findByRole(role, pageable);
        return success(users.map(UserResponse::from));
    }
    
    /**
     * 역할별 사용자 개수 조회
     */
    @GetMapping("/role/{role}/count")
    public ResponseEntity<ApiResponse<Long>> getCountByRole(@PathVariable String role, HttpSession session) {
        requireUserManage(session);
        long count = userService.countByRole(role);
        return success(count);
    }
    
    /**
     * 등급별 사용자 조회
     */
    @GetMapping("/grade/{grade}")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByGrade(@PathVariable String grade, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByGrade(grade)));
    }
    
    /**
     * 등급별 사용자 페이징 조회
     */
    @GetMapping("/grade/{grade}/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getByGradePaged(
            @PathVariable String grade, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByGrade(grade, pageable).map(UserResponse::from));
    }
    
    /**
     * 등급별 사용자 개수 조회
     */
    @GetMapping("/grade/{grade}/count")
    public ResponseEntity<ApiResponse<Long>> getCountByGrade(@PathVariable String grade, HttpSession session) {
        requireUserManage(session);
        return success(userService.countByGrade(grade));
    }
    
    /**
     * 상태별 사용자 조회
     */
    @GetMapping("/status/{isActive}")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByStatus(
            @PathVariable Boolean isActive, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByIsActive(isActive)));
    }
    
    /**
     * 상태별 사용자 페이징 조회
     */
    @GetMapping("/status/{isActive}/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getByStatusPaged(
            @PathVariable Boolean isActive, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByIsActive(isActive, pageable).map(UserResponse::from));
    }
    
    /**
     * 상태별 사용자 개수 조회
     */
    @GetMapping("/status/{isActive}/count")
    public ResponseEntity<ApiResponse<Long>> getCountByStatus(
            @PathVariable Boolean isActive, HttpSession session) {
        requireUserManage(session);
        return success(userService.countByIsActive(isActive));
    }
    
    /**
     * 성별 사용자 조회
     */
    @GetMapping("/gender/{gender}")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByGender(
            @PathVariable String gender, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByGender(gender)));
    }
    
    /**
     * 성별 사용자 개수 조회
     */
    @GetMapping("/gender/{gender}/count")
    public ResponseEntity<ApiResponse<Long>> getCountByGender(@PathVariable String gender, HttpSession session) {
        requireUserManage(session);
        return success(userService.countByGender(gender));
    }
    
    /**
     * 연령대별 사용자 조회
     */
    @GetMapping("/age-group/{ageGroup}")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByAgeGroup(
            @PathVariable String ageGroup, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByAgeGroup(ageGroup)));
    }
    
    /**
     * 연령대별 사용자 개수 조회
     */
    @GetMapping("/age-group/{ageGroup}/count")
    public ResponseEntity<ApiResponse<Long>> getCountByAgeGroup(
            @PathVariable String ageGroup, HttpSession session) {
        requireUserManage(session);
        return success(userService.countByAgeGroup(ageGroup));
    }
    
    // ==================== 기간별 조회 메서드 ====================
    
    /**
     * 특정 기간에 가입한 사용자 조회
     */
    @GetMapping("/created-between")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByCreatedAtBetween(
            @RequestParam LocalDateTime startDate,
            @RequestParam LocalDateTime endDate,
            HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByCreatedAtBetween(startDate, endDate)));
    }
    
    /**
     * 특정 기간에 가입한 사용자 페이징 조회
     */
    @GetMapping("/created-between/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getByCreatedAtBetweenPaged(
            @RequestParam LocalDateTime startDate,
            @RequestParam LocalDateTime endDate,
            Pageable pageable,
            HttpSession session) {
        requireUserManage(session);
        return success(userService.findByCreatedAtBetween(startDate, endDate, pageable).map(UserResponse::from));
    }
    
    /**
     * 특정 기간에 로그인한 사용자 조회
     */
    @GetMapping("/last-login-between")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByLastLoginAtBetween(
            @RequestParam LocalDateTime startDate,
            @RequestParam LocalDateTime endDate,
            HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByLastLoginAtBetween(startDate, endDate)));
    }
    
    // ==================== 검색 메서드 ====================
    
    /**
     * 이름으로 사용자 검색
     */
    @GetMapping("/search/name")
    public ResponseEntity<ApiResponse<List<UserResponse>>> searchByName(
            @RequestParam String name, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByNameContaining(name)));
    }
    
    /**
     * 이름으로 사용자 검색 페이징
     */
    @GetMapping("/search/name/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> searchByNamePaged(
            @RequestParam String name, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByNameContaining(name, pageable).map(UserResponse::from));
    }
    
    /**
     * 닉네임으로 사용자 검색
     */
    @GetMapping("/search/nickname")
    public ResponseEntity<ApiResponse<List<UserResponse>>> searchByNickname(
            @RequestParam String nickname, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByNicknameContaining(nickname)));
    }
    
    /**
     * 닉네임으로 사용자 검색 페이징
     */
    @GetMapping("/search/nickname/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> searchByNicknamePaged(
            @RequestParam String nickname, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByNicknameContaining(nickname, pageable).map(UserResponse::from));
    }
    
    /**
     * 이메일로 사용자 검색
     */
    @GetMapping("/search/email")
    public ResponseEntity<ApiResponse<List<UserResponse>>> searchByEmail(
            @RequestParam String email, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByEmailContaining(email)));
    }
    
    /**
     * 이메일로 사용자 검색 페이징
     */
    @GetMapping("/search/email/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> searchByEmailPaged(
            @RequestParam String email, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByEmailContaining(email, pageable).map(UserResponse::from));
    }
    
    /**
     * 전화번호로 사용자 검색
     */
    @GetMapping("/search/phone")
    public ResponseEntity<ApiResponse<List<UserResponse>>> searchByPhone(
            @RequestParam String phone, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByPhoneContaining(phone)));
    }
    
    /**
     * 전화번호로 사용자 검색 페이징
     */
    @GetMapping("/search/phone/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> searchByPhonePaged(
            @RequestParam String phone, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByPhoneContaining(phone, pageable).map(UserResponse::from));
    }
    
    /**
     * 복합 조건으로 사용자 검색
     */
    @GetMapping("/search/complex")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> searchByComplexCriteria(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String grade,
            @RequestParam(required = false) Boolean isActive,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String ageGroup,
            Pageable pageable,
            HttpSession session) {
        requireUserManage(session);
        User currentUser = SessionUtils.getCurrentUser(session);
        String currentBranchCode = currentUser != null ? currentUser.getBranchCode() : null;
        log.info("🔍 현재 사용자 지점코드: {}", currentBranchCode);
        
        Page<User> allUsers = userService.findByComplexCriteria(
                name, email, role, grade, isActive, gender, ageGroup, pageable);
        List<User> filteredUsers = allUsers.getContent().stream()
            .filter(user -> {
                if (currentBranchCode == null || currentBranchCode.trim().isEmpty()) {
                    return true;
                }
                return currentBranchCode.equals(user.getBranchCode());
            })
            .collect(java.util.stream.Collectors.toList());
        Page<UserResponse> users = new org.springframework.data.domain.PageImpl<>(
            UserResponse.fromList(filteredUsers),
            pageable,
            filteredUsers.size()
        );
        log.info("🔍 복합 조건 사용자 검색 완료 - 전체: {}, 필터링 후: {}", allUsers.getTotalElements(), filteredUsers.size());
        return success(users);
    }
    
    // ==================== 통계 메서드 ====================
    
    /**
     * 사용자 통계 정보 조회
     */
    @GetMapping("/statistics/overall")
    public ResponseEntity<ApiResponse<Object[]>> getOverallStatistics(HttpSession session) {
        requireUserManage(session);
        User currentUser = SessionUtils.getCurrentUser(session);
        String currentBranchCode = currentUser != null ? currentUser.getBranchCode() : null;
        log.info("🔍 현재 사용자 지점코드: {}", currentBranchCode);
        Object[] statistics = userService.getUserStatisticsByBranchCode(currentBranchCode);
        return success(statistics);
    }
    
    /**
     * 역할별 사용자 통계 조회
     */
    @GetMapping("/statistics/by-role")
    public ResponseEntity<ApiResponse<List<Object[]>>> getStatisticsByRole(HttpSession session) {
        requireUserManage(session);
        return success(userService.getUserStatisticsByRole());
    }
    
    /**
     * 등급별 사용자 통계 조회
     */
    @GetMapping("/statistics/by-grade")
    public ResponseEntity<ApiResponse<List<Object[]>>> getStatisticsByGrade(HttpSession session) {
        requireUserManage(session);
        return success(userService.getUserStatisticsByGrade());
    }
    
    /**
     * 성별 사용자 통계 조회
     */
    @GetMapping("/statistics/by-gender")
    public ResponseEntity<ApiResponse<List<Object[]>>> getStatisticsByGender(HttpSession session) {
        requireUserManage(session);
        return success(userService.getUserStatisticsByGender());
    }
    
    /**
     * 연령대별 사용자 통계 조회
     */
    @GetMapping("/statistics/by-age-group")
    public ResponseEntity<ApiResponse<List<Object[]>>> getStatisticsByAgeGroup(HttpSession session) {
        requireUserManage(session);
        return success(userService.getUserStatisticsByAgeGroup());
    }
    
    // ==================== 비즈니스 메서드 ====================
    
    /**
     * 사용자 등록
     */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<User>> registerUser(@RequestBody User user, HttpSession session) {
        // 동적 권한 체크
        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("인증이 필요합니다.");
        }
        
        if (!dynamicPermissionService.hasPermission(currentUser, "USER_MANAGE")) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }
        
        // 세션에서 현재 사용자의 지점 정보 가져오기 (관리자가 등록하는 경우)
        // 2026-06-13: User.branch ManyToOne 매핑 제거 — User.branchCode 컬럼 직접 사용 (PR-7 회귀 차단).
        if (currentUser != null && currentUser.getBranchCode() != null && !currentUser.getBranchCode().isBlank()) {
            // 관리자가 지점코드를 가지고 있으면 자동으로 지점코드 설정
            if (user.getBranchCode() == null || user.getBranchCode().trim().isEmpty()) {
                user.setBranchCode(currentUser.getBranchCode());
                log.info("🔧 세션에서 지점코드 자동 설정: branchCode={}", user.getBranchCode());
            }
        }
        
        User registeredUser = userService.registerUser(user);
        return created("사용자가 등록되었습니다.", registeredUser);
    }
    
    /**
     * 사용자 프로필 수정 (역할·등급·비밀번호까지 바뀌므로 같은 테넌트 관리자·사무원만).
     */
    @PutMapping("/{id}/profile")
    public ResponseEntity<ApiResponse<User>> updateProfile(
            @PathVariable Long id,
            @RequestBody User updateData,
            HttpSession session) {
        clientPathAccessGuard.requireTenantManager(session);
        User updatedUser = userService.updateUserProfile(id, updateData);
        return updated("프로필이 수정되었습니다.", updatedUser);
    }
    
    /**
     * 사용자 비밀번호 변경
     */
    @PutMapping("/{id}/password")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @PathVariable Long id,
            @RequestParam String oldPassword,
            @RequestParam String newPassword) {
        userService.changePassword(id, oldPassword, newPassword);
        return success("비밀번호가 변경되었습니다.");
    }
    
    /**
     * 사용자 비밀번호 재설정. 임시 비밀번호는 문자로만 안내한다.
     */
    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@RequestParam String email) {
        userService.resetPassword(email);
        return success("임시 비밀번호 안내를 문자로 처리했습니다.");
    }
    
    /**
     * 사용자 계정 활성화/비활성화
     */
    @PutMapping("/{id}/active")
    public ResponseEntity<ApiResponse<Void>> setActive(@PathVariable Long id, @RequestParam boolean isActive, HttpSession session) {
        User currentUser = requireAdminUserManage(session);
        userService.setUserActive(id, isActive);
        return success(isActive ? "계정이 활성화되었습니다." : "계정이 비활성화되었습니다.");
    }
    
    /**
     * 사용자 역할 변경. ADMIN 전용(STAFF의 USER_MANAGE 통과 불가).
     * {@code USER_MANAGE}와 함께 {@code isAdmin()} fail-closed — STAFF 가 USER_MANAGE 를
     * 가져도 역할 변경은 관리자만 가능하다({@code AdminUserController#requireAdminAccess} 와 동일 의도).
     *
     * @param id 대상 사용자 ID (테넌트 스코프)
     * @param newRole 새 역할
     * @param session HTTP 세션
     * @return 성공 응답
     * @throws org.springframework.security.access.AccessDeniedException 미인증·비관리자·권한 없음
     */
    @PutMapping("/{id}/role")
    public ResponseEntity<ApiResponse<Void>> changeRole(
            @PathVariable Long id, @RequestParam String newRole, HttpSession session) {
        requireAdminUserManage(session);
        userService.changeUserRole(id, newRole);
        return success("역할이 변경되었습니다.");
    }
    
    /**
     * 사용자 등급 변경. ADMIN 전용(STAFF의 USER_MANAGE 통과 불가).
     * {@code USER_MANAGE}와 함께 {@code isAdmin()} fail-closed — STAFF 가 USER_MANAGE 를
     * 가져도 등급 변경은 관리자만 가능하다({@code AdminUserController#requireAdminAccess} 와 동일 의도).
     *
     * @param id 대상 사용자 ID (테넌트 스코프)
     * @param newGrade 새 등급
     * @param session HTTP 세션
     * @return 성공 응답
     * @throws org.springframework.security.access.AccessDeniedException 미인증·비관리자·권한 없음
     */
    @PutMapping("/{id}/grade")
    public ResponseEntity<ApiResponse<Void>> changeGrade(
            @PathVariable Long id, @RequestParam String newGrade, HttpSession session) {
        requireAdminUserManage(session);
        userService.changeUserGrade(id, newGrade);
        return success("등급이 변경되었습니다.");
    }
    
    // FE 호출처 0 — experience/consultations/last-login/verify-email/account/restore-account HTTP 삭제

    // ==================== 중복 검사 메서드 ====================
    
    /**
     * 이메일 중복 검사
     */
    @GetMapping("/duplicate-check/email")
    public ResponseEntity<ApiResponse<Boolean>> checkEmailDuplicate(
            @RequestParam String email,
            @RequestParam(required = false) Long excludeId) {
        boolean isDuplicate = userService.isDuplicateExcludingId(excludeId, "email", email);
        return success(isDuplicate);
    }
    
    /**
     * 닉네임 중복 검사
     */
    @GetMapping("/duplicate-check/nickname")
    public ResponseEntity<ApiResponse<Boolean>> checkNicknameDuplicate(
            @RequestParam String nickname,
            @RequestParam(required = false) Long excludeId) {
        boolean isDuplicate = userService.isDuplicateExcludingId(excludeId, "nickname", nickname);
        return success(isDuplicate);
    }
    
    /**
     * 전화번호 중복 검사
     */
    @GetMapping("/duplicate-check/phone")
    public ResponseEntity<ApiResponse<Boolean>> checkPhoneDuplicate(
            @RequestParam String phone,
            @RequestParam(required = false) Long excludeId) {
        boolean isDuplicate = userService.isDuplicateExcludingId(excludeId, "phone", phone);
        return success(isDuplicate);
    }
    
    // ==================== 특수 조회 메서드 ====================
    
    /**
     * 최근 로그인한 사용자 조회
     */
    @GetMapping("/recent-login")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getRecentLoginUsers(
            @RequestParam(defaultValue = "10") int limit, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findRecentLoginUsers(limit)));
    }
    
    /**
     * 오랫동안 로그인하지 않은 사용자 조회
     */
    @GetMapping("/inactive")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getInactiveUsers(
            @RequestParam LocalDateTime cutoffDate, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findInactiveUsers(cutoffDate)));
    }
    
    /**
     * 경험치 기준 사용자 조회
     */
    @GetMapping("/experience/{minPoints}")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByExperiencePoints(
            @PathVariable Long minPoints, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByExperiencePointsGreaterThanEqual(minPoints)));
    }
    
    /**
     * 경험치 기준 사용자 페이징 조회
     */
    @GetMapping("/experience/{minPoints}/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getByExperiencePointsPaged(
            @PathVariable Long minPoints, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByExperiencePointsGreaterThanEqual(minPoints, pageable).map(UserResponse::from));
    }
    
    /**
     * 상담 횟수 기준 사용자 조회
     */
    @GetMapping("/consultations/{minCount}")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getByConsultationCount(
            @PathVariable Integer minCount, HttpSession session) {
        requireUserManage(session);
        return success(UserResponse.fromList(userService.findByTotalConsultationsGreaterThanEqual(minCount)));
    }
    
    /**
     * 상담 횟수 기준 사용자 페이징 조회
     */
    @GetMapping("/consultations/{minCount}/page")
    public ResponseEntity<ApiResponse<Page<UserResponse>>> getByConsultationCountPaged(
            @PathVariable Integer minCount, Pageable pageable, HttpSession session) {
        requireUserManage(session);
        return success(userService.findByTotalConsultationsGreaterThanEqual(minCount, pageable).map(UserResponse::from));
    }

    @GetMapping("/{userId}/profile-image")
    public ResponseEntity<ApiResponse<ProfileImageInfo>> getProfileImage(@PathVariable Long userId) {
        log.info("🖼️ 사용자 프로필 이미지 조회: {}", userId);
        ProfileImageInfo profileImageInfo = userService.getProfileImageInfo(userId);
        return success(profileImageInfo);
    }

    /**
     * USER_MANAGE 권한 가드(관리자·사무원 등 동적 권한). 미인증·권한 없으면 AccessDeniedException.
     *
     * @param session HTTP 세션
     */
    private void requireUserManage(HttpSession session) {
        ResponseEntity<?> permissionCheck =
                PermissionCheckUtils.checkAdminPermission(session, dynamicPermissionService);
        if (permissionCheck != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }
    }

    /**
     * ADMIN fail-closed + USER_MANAGE. role/grade/active 쓰기 전용.
     * {@link SessionUtils#getCurrentUser} 로 SecurityContext 폴백.
     *
     * @param session HTTP 세션
     * @return 호출자
     */
    private User requireAdminUserManage(HttpSession session) {
        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("인증이 필요합니다.");
        }
        if (currentUser.getRole() == null || !currentUser.getRole().isAdmin()) {
            throw new org.springframework.security.access.AccessDeniedException("관리자 권한이 필요합니다.");
        }
        if (!dynamicPermissionService.hasPermission(currentUser, "USER_MANAGE")) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }
        return currentUser;
    }
}
