package com.coresolution.core.controller.ops;

import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.core.constant.OnboardingConstants;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.controller.dto.OnboardingDecisionRequest;
import com.coresolution.core.controller.dto.OnboardingDecisionResponse;
import com.coresolution.core.controller.dto.OnboardingPublicStatusResponse;
import com.coresolution.core.controller.dto.OnboardingRequestAdminResponse;
import com.coresolution.core.controller.dto.OnboardingUpdateRequest;
import com.coresolution.core.domain.onboarding.OnboardingRequest;
import com.coresolution.core.domain.onboarding.OnboardingStatus;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.security.OnboardingAdminContactEmailSupport;
import com.coresolution.core.service.OnboardingService;
import com.coresolution.core.service.impl.OnboardingApprovalBlockedException;
import com.coresolution.core.util.OpsPermissionUtils;
import com.coresolution.core.validation.BeanValidationSupport;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ops 포털 온보딩 심사·재시도 API.
 *
 * <p>공개 신청 경로는 {@code OnboardingController}({@code /api/v1/onboarding})에 두고,
 * 승인·목록·재시도는 본 컨트롤러({@code /api/v1/ops/onboarding})만 제공한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/ops/onboarding")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
public class OpsOnboardingController extends BaseApiController {

    private final OnboardingService onboardingService;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 대기 중인 온보딩 요청 목록 조회.
     *
     * @return 대기 목록
     */
    @GetMapping("/requests/pending")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<List<OnboardingRequestAdminResponse>>> getPendingRequests() {
        OpsPermissionUtils.requireOps();

        List<OnboardingRequest> requests = onboardingService.findPending();
        return success(requests.stream().map(this::toAdminResponse).toList());
    }

    /**
     * 온보딩 요청 상세 조회.
     *
     * @param id 온보딩 요청 ID
     * @return 관리자용 상세
     */
    @GetMapping("/requests/{id}")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<OnboardingRequestAdminResponse>> getRequest(@PathVariable Long id) {
        OpsPermissionUtils.requireOps();

        OnboardingRequest requestObj = onboardingService.getById(id);
        if (requestObj == null) {
            throw new EntityNotFoundException(
                    OnboardingConstants.formatError(OnboardingConstants.ERROR_TENANT_NOT_FOUND, id));
        }
        return success(toAdminResponse(requestObj));
    }

    /**
     * 온보딩 요청 수정. PENDING, IN_REVIEW, ON_HOLD 에서만 수정 가능.
     * {@code @PreAuthorize} 가 바디 검증보다 먼저 평가되어 비OPS 는 바디 없어도 403.
     *
     * @param id 온보딩 요청 ID
     * @param payload 수정 본문
     * @return 수정된 공개 상태
     */
    @PutMapping("/requests/{id}")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<OnboardingPublicStatusResponse>> update(@PathVariable Long id,
            @RequestBody(required = false) OnboardingUpdateRequest payload) {
        OpsPermissionUtils.requireOps();
        BeanValidationSupport.validateRequired(validator, payload);
        log.info(
                "온보딩 요청 수정: id={}, tenantName={}, subdomain={}, brandName={}, regionCode={}, businessType={}",
                id, payload.tenantName(), payload.subdomain(), payload.brandName(),
                payload.regionCode(), payload.businessType());

        try {
            OnboardingRequest updated =
                    onboardingService.update(id, payload.tenantName(), payload.subdomain(),
                            payload.brandName(), payload.regionCode(), payload.businessType());

            log.info("온보딩 요청 수정 완료: id={}", id);
            return updated("온보딩 요청이 수정되었습니다.", OnboardingPublicStatusResponse.from(updated));
        } catch (IllegalStateException e) {
            log.error("온보딩 요청 수정 실패 (상태 오류): {}", e.getMessage());
            throw e;
        } catch (IllegalArgumentException e) {
            log.error("온보딩 요청 수정 실패 (검증 오류): {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("온보딩 요청 수정 실패: {}", e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 온보딩 요청 결정 (승인/거부).
     * {@code @PreAuthorize} 가 바디 검증보다 먼저 평가되어 비OPS 는 403.
     *
     * @param id 온보딩 요청 ID
     * @param payload 결정 본문
     * @return 결정 결과
     */
    @PostMapping("/requests/{id}/decision")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<OnboardingDecisionResponse>> decide(@PathVariable Long id,
            @RequestBody(required = false) OnboardingDecisionRequest payload) {
        OpsPermissionUtils.requireOps();
        BeanValidationSupport.validateRequired(validator, payload);

        if (payload.status() == null) {
            log.error("온보딩 요청 결정 실패: status가 null입니다. id={}", id);
            throw new IllegalArgumentException(
                    "상태(status)는 필수입니다. 가능한 값: PENDING, IN_REVIEW, APPROVED, REJECTED, ON_HOLD");
        }

        log.info("온보딩 요청 결정: id={}, status={}, actorId={}", id, payload.status(),
                payload.actorId());

        try {
            OnboardingRequest updated = onboardingService.decide(id, payload.status(),
                    payload.actorId(), payload.note());

            log.info("온보딩 요청 결정 완료: id={}, status={}", id, updated.getStatus());

            OnboardingDecisionResponse response = new OnboardingDecisionResponse(
                    toAdminResponse(updated), resolveCreatedAdminAccount(updated));

            if (updated.getStatus() == OnboardingStatus.APPROVED) {
                return updated("온보딩 요청이 승인되었습니다.", response);
            }
            if (updated.getStatus() == OnboardingStatus.REJECTED) {
                return updated("온보딩 요청이 거부되었습니다.", response);
            }
            return updated("온보딩 요청이 수정되었습니다.", response);
        } catch (IllegalArgumentException e) {
            log.error("온보딩 요청 결정 실패: id={}, status={}, error={}", id, payload.status(),
                    e.getMessage());
            throw e;
        } catch (OnboardingApprovalBlockedException blocked) {
            OnboardingRequest current = onboardingService.getById(id);
            if (current.getStatus() == OnboardingStatus.APPROVED) {
                OnboardingDecisionResponse response = new OnboardingDecisionResponse(
                        toAdminResponse(current), resolveCreatedAdminAccount(current));
                return updated("온보딩 요청이 승인되었습니다.", response);
            }
            log.warn("온보딩 승인이 차단됨: id={}, status={}, reason={}", id, current.getStatus(),
                    blocked.getMessage());
            throw blocked;
        } catch (RuntimeException e) {
            log.error("온보딩 승인 프로세스 실패 (롤백됨): id={}, status={}, error={}", id, payload.status(),
                    e.getMessage(), e);
            OnboardingRequest updatedRequest = onboardingService.getById(id);
            if (updatedRequest.getStatus() == OnboardingStatus.APPROVED) {
                log.warn("RuntimeException 발생했지만 실제로는 승인 성공: id={}, status={}", id,
                        updatedRequest.getStatus());
                OnboardingDecisionResponse response = new OnboardingDecisionResponse(
                        toAdminResponse(updatedRequest), resolveCreatedAdminAccount(updatedRequest));
                return updated("온보딩 요청이 승인되었습니다.", response);
            }
            throw e;
        }
    }

    /**
     * 상태별 온보딩 요청 목록 조회.
     *
     * @param status 상태 필터
     * @param pageable 페이징
     * @return 페이지
     */
    @GetMapping("/requests")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<Page<OnboardingRequestAdminResponse>>> getRequests(
            @RequestParam(required = false) OnboardingStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        OpsPermissionUtils.requireOps();

        Page<OnboardingRequest> requests;
        if (status != null) {
            requests = onboardingService.findByStatus(status, pageable);
        } else {
            requests = onboardingService.findAll(pageable);
        }

        return success(requests.map(this::toAdminResponse));
    }

    /**
     * 온보딩 요청 처리 상태 조회.
     *
     * @param id 온보딩 요청 ID
     * @return 처리 상태 맵
     */
    @GetMapping("/requests/{id}/processing-status")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getProcessingStatus(@PathVariable Long id) {
        OpsPermissionUtils.requireOps();

        OnboardingRequest onboardingRequest = onboardingService.getById(id);
        Map<String, Object> statusMap = new HashMap<>();
        boolean fallbackUsed = false;

        if (onboardingRequest.getInitializationStatusJson() != null
                && !onboardingRequest.getInitializationStatusJson().trim().isEmpty()) {
            try {
                statusMap = objectMapper.readValue(
                        onboardingRequest.getInitializationStatusJson(),
                        new TypeReference<Map<String, Object>>() {});
                Object fallbackValue = statusMap.get("fallbackUsed");
                if (fallbackValue instanceof Boolean fallbackValueBoolean) {
                    fallbackUsed = fallbackValueBoolean;
                }
            } catch (Exception e) {
                log.warn("처리 상태 JSON 파싱 실패: id={}, error={}", id, e.getMessage());
            }
        }

        statusMap.put("status",
                onboardingRequest.getStatus() != null ? onboardingRequest.getStatus().name() : null);
        statusMap.put("decisionAt", onboardingRequest.getDecisionAt());
        statusMap.put("decidedBy", onboardingRequest.getDecidedBy());
        statusMap.put("tenantId", onboardingRequest.getTenantId());
        statusMap.putIfAbsent("createdAt",
                onboardingRequest.getCreatedAt() != null ? onboardingRequest.getCreatedAt().toString()
                        : null);
        statusMap.put("updatedAt",
                onboardingRequest.getUpdatedAt() != null ? onboardingRequest.getUpdatedAt().toString()
                        : null);
        statusMap.putIfAbsent("phase", "PROCESSING_STATUS_FALLBACK");
        statusMap.put("fallbackUsed", fallbackUsed);

        return success(statusMap);
    }

    /**
     * 상태별 온보딩 요청 개수 조회.
     *
     * @param status 상태 필터
     * @return 개수
     */
    @GetMapping("/requests/count")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<Long>> getRequestCount(
            @RequestParam(required = false) OnboardingStatus status) {
        OpsPermissionUtils.requireOps();

        long count;
        if (status != null) {
            count = onboardingService.countByStatus(status);
        } else {
            count = onboardingService.countByStatus(OnboardingStatus.PENDING);
        }

        return success(count);
    }

    /**
     * 온보딩 승인 프로세스 재시도. ON_HOLD 상태인 경우에만 가능.
     *
     * @param id 온보딩 요청 ID
     * @param payload actorId·note
     * @return 재시도 결과
     */
    @PostMapping("/requests/{id}/retry")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<OnboardingRequestAdminResponse>> retryApproval(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> payload) {
        OpsPermissionUtils.requireOps();

        log.info("온보딩 승인 프로세스 재시도: id={}", id);

        String actorId = payload != null && payload.containsKey("actorId") ? payload.get("actorId")
                : "SYSTEM_RETRY";
        String note = payload != null && payload.containsKey("note") ? payload.get("note") : null;

        OnboardingRequest updated = onboardingService.retryApproval(id, actorId, note);

        log.info("온보딩 승인 프로세스 재시도 완료: id={}", id);
        return updated("온보딩 승인 프로세스가 재시도되었습니다.", toAdminResponse(updated));
    }

    /**
     * 초기화 작업 재실행.
     * {@code @PreAuthorize} 가 taskType 검증보다 먼저 평가되어 비OPS 는 바디 없어도 403.
     *
     * @param id 온보딩 요청 ID
     * @param payload taskType·actorId
     * @return 재실행 결과
     */
    @PostMapping("/requests/{id}/retry-initialization")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<OnboardingRequestAdminResponse>> retryInitialization(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> payload) {
        OpsPermissionUtils.requireOps();

        String actorId = payload != null && payload.containsKey("actorId") ? payload.get("actorId")
                : "SYSTEM";
        String taskType =
                payload != null && payload.containsKey("taskType") ? payload.get("taskType") : null;

        if (taskType == null || taskType.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "taskType은 필수입니다. 가능한 값: commonCodes, roleCodes, permissionGroups");
        }

        log.info("초기화 작업 재실행: id={}, taskType={}, actorId={}", id, taskType, actorId);

        OnboardingRequest updated =
                onboardingService.retryInitializationTask(id, taskType, actorId);
        if (updated == null) {
            throw new EntityNotFoundException(
                    OnboardingConstants.formatError(OnboardingConstants.ERROR_TENANT_NOT_FOUND, id));
        }

        log.info("초기화 작업 재실행 완료: id={}, taskType={}", id, taskType);
        return updated("초기화 작업이 재실행되었습니다.", toAdminResponse(updated));
    }

    private OnboardingRequestAdminResponse toAdminResponse(OnboardingRequest request) {
        return OnboardingRequestAdminResponse.from(request, objectMapper);
    }

    /**
     * 승인 완료 건의 생성된 관리자 계정 요약. 비밀번호는 반환하지 않는다.
     *
     * @param request 온보딩 요청
     * @return 관리자 계정 요약 또는 null
     */
    private OnboardingDecisionResponse.AdminAccountInfo resolveCreatedAdminAccount(
            OnboardingRequest request) {
        if (request.getStatus() != OnboardingStatus.APPROVED || request.getTenantId() == null) {
            return null;
        }
        String contactEmail;
        try {
            contactEmail = OnboardingAdminContactEmailSupport.readNormalized(request.getChecklistJson(),
                    objectMapper);
        } catch (JsonProcessingException e) {
            log.warn("관리자 계정 조회용 contactEmail 파싱 실패 (무시): {}", e.getMessage());
            return null;
        }
        if (contactEmail == null) {
            return null;
        }
        try {
            return findAdminUserByContactEmail(contactEmail, request.getTenantId())
                    .map(adminUser -> new OnboardingDecisionResponse.AdminAccountInfo(
                            visibleAdminEmail(adminUser, contactEmail), request.getTenantId(),
                            request.getTenantName()))
                    .orElse(null);
        } catch (Exception e) {
            log.warn("관리자 계정 정보 조회 실패 (무시): {}", e.getMessage());
            return null;
        }
    }

    /**
     * 테넌트 관리자를 연락 이메일로 찾는다.
     *
     * @param contactEmail 정규화된 관리자 이메일
     * @param tenantId 테넌트 ID
     * @return 일치하는 사용자
     */
    private Optional<User> findAdminUserByContactEmail(String contactEmail, String tenantId) {
        Optional<User> byConverted = userRepository.findByEmailAndTenantId(contactEmail, tenantId);
        if (byConverted.isPresent()) {
            return byConverted;
        }
        List<User> users = userRepository.findByTenantId(tenantId);
        if (users == null || users.isEmpty()) {
            return Optional.empty();
        }
        for (User user : users) {
            if (user == null) {
                continue;
            }
            if (contactEmail.equals(OnboardingAdminContactEmailSupport.normalize(user.getEmail()))) {
                return Optional.of(user);
            }
        }
        return Optional.empty();
    }

    /**
     * 응답에 넣을 이메일. 암호문은 내보내지 않는다.
     *
     * @param adminUser 조회된 관리자
     * @param contactEmail 신청서의 정규화 이메일
     * @return 로그인에 쓰는 이메일
     */
    private static String visibleAdminEmail(User adminUser, String contactEmail) {
        String normalized = OnboardingAdminContactEmailSupport.visible(adminUser.getEmail());
        return normalized != null ? normalized : contactEmail;
    }
}
