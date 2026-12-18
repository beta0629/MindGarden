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
    private final com.coresolution.core.security.SocialSignupTenantTokenSigner signupTenantTokenSigner;
    private final com.coresolution.consultation.service.SocialSignupTenantTokenUseService signupTenantTokenUseService;
    private final com.coresolution.core.repository.TenantRepository tenantRepository;

    /**
     * 소셜 회원가입
     * 
     * @param request 소셜 회원가입 요청
     * @return 회원가입 결과
     */
    @PostMapping("/signup")
    public ResponseEntity<SocialSignupResponse> socialSignup(
            @RequestBody SocialSignupRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(
                    value = com.coresolution.consultation.constant.oauth.SocialSignupTenantToken.HEADER,
                    required = false) String signupTenantToken,
            HttpSession session) {
        // 테넌트는 TenantContextFilter 가 서버 측 근거(세션·Host 서브도메인)로만 정한다.
        // 클라이언트가 보낸 query tenantId·X-Tenant-Id 는 신뢰하지 않는다(PublicApiPathPolicy STRICT 경로).
        // 공용 앱(공용 호스트)은 social-login 이 발급한 서명 테넌트 토큰으로만 테넌트를 전달한다.
        String hostTenantId = TenantContextHolder.getTenantId();
        String tenantId = hostTenantId;
        if (StringUtils.hasText(signupTenantToken)) {
            String tokenTenantId = verifySignupTenantToken(signupTenantToken.trim(), hostTenantId, request);
            if (tokenTenantId == null) {
                return ResponseEntity.badRequest().body(SocialSignupResponse.builder()
                        .success(false)
                        .message(com.coresolution.consultation.constant.oauth.SocialSignupTenantToken
                                .MSG_TOKEN_REJECTED)
                        .build());
            }
            if (!StringUtils.hasText(hostTenantId)) {
                TenantContextHolder.setTenantId(tokenTenantId);
            }
            tenantId = tokenTenantId;
        }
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

    /**
     * 서명 가입 토큰 검증. 서명·만료 실패, 본문 provider·providerUserId 불일치, Host 테넌트 불일치, 미등록 테넌트,
     * 재사용(jti 이미 사용)이면 null. 1회용 소비는 모든 대조를 통과한 뒤에만 한다.
     *
     * @param token        헤더 값
     * @param hostTenantId Host·세션으로 정해진 테넌트(없을 수 있음)
     * @param request      가입 본문
     * @return 검증된 테넌트 ID 또는 null
     */
    private String verifySignupTenantToken(String token, String hostTenantId,
            com.coresolution.consultation.dto.SocialSignupRequest request) {
        com.coresolution.core.security.SocialSignupTenantTokenSigner.Claims claims = signupTenantTokenSigner.verify(token);
        if (claims == null) {
            log.warn("소셜 회원가입 거부: 가입 테넌트 토큰 검증 실패(서명·형식·만료)");
            return null;
        }
        String bodyProvider = com.coresolution.consultation.util.SocialProvider.normalize(request.getProvider());
        String bodyProviderUserId = request.getProviderUserId() == null ? null : request.getProviderUserId().trim();
        if (bodyProvider == null || !claims.provider().equals(bodyProvider)
                || !org.springframework.util.StringUtils.hasText(bodyProviderUserId)
                || !claims.providerUserId().equals(bodyProviderUserId)) {
            log.warn("소셜 회원가입 거부: 가입 토큰의 공급자·사용자 식별자와 본문 불일치");
            return null;
        }
        String tokenTenantId = claims.tenantId();
        if (org.springframework.util.StringUtils.hasText(hostTenantId) && !hostTenantId.equals(tokenTenantId)) {
            log.warn("소셜 회원가입 거부: 가입 테넌트 토큰과 Host 테넌트 불일치");
            return null;
        }
        if (tenantRepository.findByTenantIdAndIsDeletedFalse(tokenTenantId).isEmpty()) {
            log.warn("소셜 회원가입 거부: 가입 테넌트 토큰의 테넌트가 존재하지 않음");
            return null;
        }
        if (!signupTenantTokenUseService.consume(claims.jti(), claims.expiresAtEpoch())) {
            log.warn("소셜 회원가입 거부: 가입 테넌트 토큰 재사용");
            return null;
        }
        return tokenTenantId;
    }
}
