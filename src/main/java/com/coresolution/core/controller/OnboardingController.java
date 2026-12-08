package com.coresolution.core.controller;

import com.coresolution.consultation.config.MindgardenSecurityProperties;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.security.PublicEndpoint;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.consultation.util.OAuth2DomainUtil;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.constant.OnboardingConstants;
import com.coresolution.core.controller.dto.OnboardingCaptchaSiteKeyResponse;
import com.coresolution.core.controller.dto.OnboardingCreateRequest;
import com.coresolution.core.controller.dto.OnboardingPublicStatusResponse;
import com.coresolution.core.domain.onboarding.OnboardingRequest;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.krpublic.KrPublicDataService;
import com.coresolution.core.security.CaptchaVerifier;
import com.coresolution.core.service.OnboardingService;
import com.coresolution.core.util.HttpRequestClientIp;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 공개 온보딩 API 컨트롤러.
 *
 * <p>비로그인 신청·가용성 확인만 제공한다. OPS 심사·재시도는
 * {@code OpsOnboardingController}({@code /api/v1/ops/onboarding})를 사용한다.</p>
 *
 * @author CoreSolution
 * @version 3.0.0
 * @since 2025-01-XX
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/onboarding")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class OnboardingController extends BaseApiController {

    private static final String CHECKLIST_KEY_SUBDOMAIN = "subdomain";

    private final OnboardingService onboardingService;
    private final ObjectMapper objectMapper;
    private final CaptchaVerifier captchaVerifier;
    private final MindgardenSecurityProperties mindgardenSecurityProperties;
    private final OAuth2DomainUtil oauth2DomainUtil;
    private final KrPublicDataService krPublicDataService;

    /**
     * 온보딩 접근 권한 확인.
     * 이미 테넌트에 속한 세션 사용자는 접근할 수 없다.
     *
     * @param session HTTP 세션 (선택)
     * @throws AccessDeniedException 이미 테넌트에 속한 사용자인 경우
     */
    private void validateOnboardingAccess(HttpSession session) {
        if (session == null) {
            log.debug("세션이 없음 - 새로운 테넌트 등록 가능");
            return;
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            log.debug("세션에 사용자 정보가 없음 - 새로운 테넌트 등록 가능");
            return;
        }

        String sessionTenantId = currentUser.getTenantId();
        if (sessionTenantId != null && !sessionTenantId.trim().isEmpty()) {
            log.warn("온보딩 접근 거부: 세션 사용자가 이미 테넌트에 속함");
            throw new AccessDeniedException(
                    "이미 테넌트에 속한 사용자는 온보딩에 접근할 수 없습니다. 기존 테넌트 관리 페이지를 사용해주세요.");
        }

        log.debug("온보딩 접근 허용: 세션 사용자에 tenantId 없음");
    }

    private String resolveRequestHost(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String host = request.getHeader("X-Forwarded-Host");
        if (!StringUtils.hasText(host)) {
            host = request.getHeader("Host");
        }
        if (!StringUtils.hasText(host)) {
            host = request.getServerName();
        }
        return host;
    }

    /**
     * Turnstile 등 실검증 빈이 등록된 경우에만 토큰·원격 IP를 검증한다.
     *
     * @param payload 생성 요청
     * @param httpRequest HTTP 요청
     */
    private void verifyOnboardingCaptchaIfRequired(OnboardingCreateRequest payload,
            HttpServletRequest httpRequest) {
        if (!captchaVerifier.requiresCaptchaToken()) {
            return;
        }
        String token = payload.captchaToken();
        if (!StringUtils.hasText(token)) {
            throw new IllegalArgumentException(
                    OnboardingConstants.ERROR_ONBOARDING_CAPTCHA_TOKEN_REQUIRED);
        }
        String remoteIp = HttpRequestClientIp.resolve(httpRequest);
        if (!captchaVerifier.verify(token.trim(), remoteIp)) {
            throw new IllegalArgumentException(
                    OnboardingConstants.ERROR_ONBOARDING_CAPTCHA_VERIFICATION_FAILED);
        }
    }

    /**
     * Trinity 온보딩 Turnstile 등에 사용할 공개 site key. 시크릿은 포함하지 않는다.
     *
     * @return site-key 응답
     * @author CoreSolution
     * @since 2026-04-11
     */
    @PublicEndpoint(reason = "비로그인 온보딩 신청 폼이 captcha 위젯을 띄우기 위한 공개 site-key 조회(시크릿 미포함)")
    @GetMapping("/captcha/site-key")
    public ResponseEntity<ApiResponse<OnboardingCaptchaSiteKeyResponse>> getCaptchaSiteKey() {
        MindgardenSecurityProperties.Captcha captcha = mindgardenSecurityProperties.getCaptcha();
        boolean verificationActive =
                captcha.isEnabled() && StringUtils.hasText(captcha.getSecretKey());
        String siteKey = null;
        if (verificationActive && StringUtils.hasText(captcha.getSiteKey())) {
            siteKey = captcha.getSiteKey().trim();
        }
        OnboardingCaptchaSiteKeyResponse body =
                new OnboardingCaptchaSiteKeyResponse(verificationActive, siteKey);
        return success(body);
    }

    /**
     * 온보딩 요청 생성. 새로운 테넌트를 등록하려는 사용자만 접근 가능.
     *
     * @param payload 생성 본문
     * @param session HTTP 세션
     * @param httpRequest HTTP 요청
     * @return 생성된 공개 상태
     */
    @PublicEndpoint(reason = "비로그인 신규 테넌트 온보딩 신청 생성(captcha·IP rate limit, 승인·수정은 OPS 인증 경로)")
    @PostMapping("/requests")
    public ResponseEntity<ApiResponse<OnboardingPublicStatusResponse>> create(
            @RequestBody @Valid OnboardingCreateRequest payload, HttpSession session,
            HttpServletRequest httpRequest) {
        validateOnboardingAccess(session);
        verifyOnboardingCaptchaIfRequired(payload, httpRequest);
        log.info(
                "온보딩 요청 생성: tenantId={}, tenantName={}, requestedBy={}, businessType={}, hasAdminPassword={}",
                payload.tenantId(), payload.tenantName(),
                EmailLogMasking.maskForLog(payload.requestedBy()),
                payload.businessType(),
                payload.adminPassword() != null && !payload.adminPassword().isEmpty());

        try {
            if (payload.tenantName() == null || payload.tenantName().trim().isEmpty()) {
                throw new IllegalArgumentException("테넌트 이름은 필수입니다.");
            }
            if (payload.requestedBy() == null || payload.requestedBy().trim().isEmpty()) {
                throw new IllegalArgumentException("요청자 이메일은 필수입니다.");
            }
            if (payload.requestedBy().length() > 64) {
                log.warn("요청자 이메일 길이 초과: length={}, email={}", payload.requestedBy().length(),
                        EmailLogMasking.maskForLog(payload.requestedBy()));
                throw new IllegalArgumentException("요청자 이메일이 너무 깁니다. (최대 64자)");
            }
            if (payload.riskLevel() == null) {
                log.warn("위험도가 null입니다. LOW로 설정합니다.");
            }

            String finalChecklistJson = payload.checklistJson();
            try {
                Map<String, Object> checklist = new HashMap<>();

                if (finalChecklistJson != null && !finalChecklistJson.trim().isEmpty()) {
                    checklist = objectMapper.readValue(finalChecklistJson,
                            new TypeReference<Map<String, Object>>() {});
                }

                if (payload.adminPassword() != null && !payload.adminPassword().trim().isEmpty()) {
                    checklist.put(OnboardingConstants.CHECKLIST_KEY_ADMIN_PASSWORD,
                            payload.adminPassword());
                }

                if (payload.regionCode() != null && !payload.regionCode().trim().isEmpty()) {
                    checklist.put("regionCode", payload.regionCode());
                }

                if (payload.brandName() != null && !payload.brandName().trim().isEmpty()) {
                    checklist.put("brandName", payload.brandName());
                }

                if (payload.subdomain() != null && !payload.subdomain().trim().isEmpty()) {
                    checklist.put(CHECKLIST_KEY_SUBDOMAIN,
                            payload.subdomain().trim().toLowerCase());
                }

                Object adminPwObj = checklist.get(OnboardingConstants.CHECKLIST_KEY_ADMIN_PASSWORD);
                String adminPwStr = null;
                if (adminPwObj instanceof String) {
                    adminPwStr = ((String) adminPwObj).trim();
                } else if (adminPwObj != null) {
                    adminPwStr = String.valueOf(adminPwObj).trim();
                }
                if (adminPwStr == null || adminPwStr.isEmpty()) {
                    throw new IllegalArgumentException(
                            OnboardingConstants.ERROR_ONBOARDING_ADMIN_PASSWORD_REQUIRED_ON_CREATE);
                }

                finalChecklistJson = objectMapper.writeValueAsString(checklist);
                finalChecklistJson = krPublicDataService.enrichOnboardingChecklist(finalChecklistJson);
                log.info(
                        "checklistJson 병합 완료: hasAdminPassword={}, hasRegionCode={}, hasBrandName={}, hasSubdomain={}",
                        checklist.containsKey(OnboardingConstants.CHECKLIST_KEY_ADMIN_PASSWORD),
                        checklist.containsKey("regionCode"),
                        checklist.containsKey("brandName"),
                        checklist.containsKey(CHECKLIST_KEY_SUBDOMAIN));
            } catch (IllegalArgumentException e) {
                throw e;
            } catch (Exception e) {
                log.error("checklistJson 병합 실패: {}", e.getMessage(), e);
                throw new IllegalArgumentException(
                        OnboardingConstants.ERROR_ONBOARDING_CHECKLIST_MERGE_FAILED + " 원인: "
                                + e.getMessage(),
                        e);
            }

            OnboardingRequest request = onboardingService.create(payload.tenantId(),
                    payload.tenantName(), payload.requestedBy(),
                    payload.riskLevel() != null ? payload.riskLevel()
                            : com.coresolution.core.domain.onboarding.RiskLevel.LOW,
                    finalChecklistJson, payload.businessType());

            log.info("온보딩 요청 생성 완료: id={}", request.getId());
            return created("온보딩 요청이 생성되었습니다.", OnboardingPublicStatusResponse.from(request));
        } catch (IllegalArgumentException e) {
            log.error("온보딩 요청 생성 실패 (검증 오류): {}", e.getMessage());
            throw e;
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            log.error("온보딩 요청 생성 실패 (데이터베이스 제약 조건 위반): {}", e.getMessage(), e);
            throw new IllegalArgumentException(
                    "데이터 저장 중 오류가 발생했습니다: " + e.getMostSpecificCause().getMessage());
        } catch (Exception e) {
            log.error("온보딩 요청 생성 실패: error={}, message={}, cause={}", e.getClass().getSimpleName(),
                    e.getMessage(), e.getCause() != null ? e.getCause().getMessage() : "none", e);
            throw e;
        }
    }

    /**
     * 온보딩 요청 조회 (이메일로 조회).
     *
     * @param email 신청자 이메일
     * @param session HTTP 세션
     * @return 공개 상태 목록
     */
    @PublicEndpoint(reason = "비로그인 신청자가 본인 이메일로 자기 신청 목록(공개 상태 필드만) 조회")
    @GetMapping("/requests/public")
    public ResponseEntity<ApiResponse<List<OnboardingPublicStatusResponse>>> getPublicRequests(
            @RequestParam String email, HttpSession session) {
        validateOnboardingAccess(session);
        log.debug("공개 온보딩 요청 조회: email={}", EmailLogMasking.maskForLog(email));

        List<OnboardingRequest> requests = onboardingService.findByEmail(email);

        log.debug("공개 온보딩 요청 조회 완료: email={}, count={}", EmailLogMasking.maskForLog(email),
                requests.size());
        return success(requests.stream().map(OnboardingPublicStatusResponse::from).toList());
    }

    /**
     * 이메일 중복 확인.
     *
     * @param email 이메일
     * @param session HTTP 세션
     * @return 중복 여부
     */
    @PublicEndpoint(reason = "비로그인 신청 폼의 이메일 중복 여부 확인(가용 여부만 반환)")
    @GetMapping("/email-check")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkEmailDuplicate(
            @RequestParam String email, HttpSession session) {
        validateOnboardingAccess(session);
        log.debug("이메일 중복 확인 요청: email={}", EmailLogMasking.maskForLog(email));

        OnboardingService.EmailDuplicateCheckResult result =
                onboardingService.checkEmailDuplicate(email);

        Map<String, Object> response = Map.of("email", email, "isDuplicate", result.isDuplicate(),
                "available", result.available(), "message",
                result.message() != null ? result.message() : "", "status",
                result.status() != null ? result.status() : "");

        log.debug("이메일 중복 확인 결과: email={}, isDuplicate={}, message={}",
                EmailLogMasking.maskForLog(email), result.isDuplicate(), result.message());

        return success(response);
    }

    /**
     * 서브도메인 중복 확인.
     *
     * @param subdomain 서브도메인
     * @param session HTTP 세션
     * @param request HTTP 요청
     * @return 가용·미리보기 도메인
     */
    @PublicEndpoint(reason = "비로그인 신청 폼의 서브도메인 중복·형식 유효성 확인(가용 여부만 반환)")
    @GetMapping("/subdomain-check")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkSubdomainDuplicate(
            @RequestParam String subdomain, HttpSession session, HttpServletRequest request) {
        validateOnboardingAccess(session);
        log.debug("서브도메인 중복 확인 요청: subdomain={}", subdomain);

        OnboardingService.SubdomainCheckResult result =
                onboardingService.checkSubdomainDuplicate(subdomain);

        Map<String, Object> response = new HashMap<>();
        response.put(CHECKLIST_KEY_SUBDOMAIN, subdomain);
        response.put("isDuplicate", result.isDuplicate());
        response.put("available", result.available());
        response.put("isValid", result.isValid());
        response.put("message", result.message() != null ? result.message() : "");
        response.put("previewDomain",
                result.isValid() && result.available()
                        ? oauth2DomainUtil.buildTenantHost(subdomain, resolveRequestHost(request))
                        : null);

        log.debug(
                "서브도메인 중복 확인 결과: subdomain={}, isDuplicate={}, available={}, isValid={}, message={}",
                subdomain, result.isDuplicate(), result.available(), result.isValid(),
                result.message());

        return success(response);
    }

    /**
     * 온보딩 요청 상세 조회 (ID + 이메일로 본인 확인).
     *
     * @param id 온보딩 요청 ID
     * @param email 신청자 이메일
     * @param session HTTP 세션
     * @return 공개 상태
     */
    @PublicEndpoint(reason = "비로그인 신청자가 ID+이메일 일치 시 자기 신청 단건(공개 상태 필드만) 조회")
    @GetMapping("/requests/public/{id}")
    public ResponseEntity<ApiResponse<OnboardingPublicStatusResponse>> getPublicRequest(
            @PathVariable Long id, @RequestParam String email, HttpSession session) {
        validateOnboardingAccess(session);
        log.debug("공개 온보딩 요청 상세 조회: id={}, email={}", id, EmailLogMasking.maskForLog(email));

        OnboardingRequest request = onboardingService.findByIdAndEmail(id, email);

        return success(OnboardingPublicStatusResponse.from(request));
    }
}
