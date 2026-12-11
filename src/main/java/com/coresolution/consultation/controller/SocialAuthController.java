package com.coresolution.consultation.controller;

import com.coresolution.consultation.constant.oauth.OAuth2UserFacingMessages;
import com.coresolution.consultation.dto.SocialSignupRequest;
import com.coresolution.consultation.dto.SocialSignupResponse;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.SocialAuthService;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.consultation.util.SessionManager;
import com.coresolution.consultation.util.SocialSignupVerifiedIdentity;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.PasswordService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 소셜 인증 관련 컨트롤러
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/auth/social") // 표준화 2025-12-05: 레거시 경로 제거
@RequiredArgsConstructor
public class SocialAuthController {

    private final SocialAuthService socialAuthService;
    private final SessionManager sessionManager;
    private final UserRepository userRepository;
    private final UserSocialAccountRepository userSocialAccountRepository;

    /**
     * 소셜 회원가입
     * 
     * @param request 소셜 회원가입 요청
     * @return 회원가입 결과
     */
    @PostMapping("/signup")
    public ResponseEntity<SocialSignupResponse> socialSignup(
            @RequestBody SocialSignupRequest request,
            HttpSession session) {
        // 테넌트는 TenantContextFilter 가 서버 측 근거(세션·Host 서브도메인)로만 정한다.
        // 클라이언트가 보낸 query tenantId·X-Tenant-Id 는 신뢰하지 않는다(PublicApiPathPolicy STRICT 경로).
        String tenantId = TenantContextHolder.getTenantId();
        log.info("소셜 회원가입 요청: email={}, tenantId={}", EmailLogMasking.maskForLog(request.getEmail()), tenantId);
        if (!StringUtils.hasText(tenantId)) {
            log.warn("소셜 회원가입 거부: 서버 측에서 테넌트를 확인할 수 없음");
            return ResponseEntity.badRequest().body(SocialSignupResponse.builder()
                    .success(false)
                    .message(OAuth2UserFacingMessages.MSG_TENANT_INFO_MISSING_SUBDOMAIN)
                    .build());
        }

        // 본문 providerUserId 는 클라이언트가 조작할 수 있다 — OAuth 콜백/네이티브 토큰 검증에서 서버가 얻어
        // 세션에 묶어 둔 신원과 provider·providerUserId 가 모두 같을 때만 가입을 진행한다.
        if (!SocialSignupVerifiedIdentity.matches(session, request.getProvider(), request.getProviderUserId())) {
            log.warn("소셜 회원가입 거부: 서버 검증 신원 없음 또는 불일치 (tenantId={})", tenantId);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(SocialSignupResponse.builder()
                    .success(false)
                    .message(OAuth2UserFacingMessages.MSG_SOCIAL_SIGNUP_IDENTITY_NOT_VERIFIED)
                    .build());
        }

        try {
            // 세션에서 현재 사용자의 지점 정보 가져오기 (관리자가 등록하는 경우)
            // 2026-06-13: User.branch ManyToOne 매핑 제거 — User.branchCode 컬럼 직접 사용 (PR-7 회귀 차단).
            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser != null && currentUser.getBranchCode() != null && !currentUser.getBranchCode().isBlank()) {
                if (request.getBranchCode() == null || request.getBranchCode().trim().isEmpty()) {
                    request.setBranchCode(currentUser.getBranchCode());
                    log.info("🔧 세션에서 지점코드 자동 설정: branchCode={}", request.getBranchCode());
                }
            }
            
            SocialSignupResponse response = socialAuthService.createUserFromSocial(request);
            
            if (response.isSuccess()) {
                log.info("소셜 회원가입 성공: {}", response.getMessage());
                SocialSignupVerifiedIdentity.clear(session);
                // 성공 시 리다이렉트 URL을 포함한 응답
                return ResponseEntity.ok(response);
            } else {
                log.error("소셜 회원가입 실패: {}", response.getMessage());
                return ResponseEntity.badRequest().body(response);
            }

        } catch (PasswordService.InvalidPasswordException e) {
            log.warn("소셜 회원가입 비밀번호 정책 위반: {}", e.getMessage());
            return ResponseEntity.badRequest().body(SocialSignupResponse.builder()
                    .success(false)
                    .message(e.getMessage())
                    .build());
        } catch (ConstraintViolationException e) {
            String msg = e.getConstraintViolations().stream()
                    .map(ConstraintViolation::getMessage)
                    .findFirst()
                    .orElse("입력 정보를 확인 후 다시 시도해주세요.");
            log.warn("소셜 회원가입 입력 검증 실패: {}", msg);
            return ResponseEntity.badRequest().body(SocialSignupResponse.builder()
                    .success(false)
                    .message(msg)
                    .build());
        } catch (Exception e) {
            ConstraintViolationException wrapped = findConstraintViolationCause(e);
            if (wrapped != null) {
                String msg = wrapped.getConstraintViolations().stream()
                        .map(ConstraintViolation::getMessage)
                        .findFirst()
                        .orElse("입력 정보를 확인 후 다시 시도해주세요.");
                log.warn("소셜 회원가입 입력 검증 실패(래핑): {}", msg);
                return ResponseEntity.badRequest().body(SocialSignupResponse.builder()
                        .success(false)
                        .message(msg)
                        .build());
            }
            log.error("소셜 회원가입 처리 중 오류 발생", e);
            SocialSignupResponse errorResponse = SocialSignupResponse.builder()
                .success(false)
                .message("회원가입 처리 중 오류가 발생했습니다. 잠시 후 다시 시도해주세요.")
                .build();
            return ResponseEntity.internalServerError().body(errorResponse);
        }
    }

    private static ConstraintViolationException findConstraintViolationCause(Throwable t) {
        while (t != null) {
            if (t instanceof ConstraintViolationException cve) {
                return cve;
            }
            t = t.getCause();
        }
        return null;
    }
}
