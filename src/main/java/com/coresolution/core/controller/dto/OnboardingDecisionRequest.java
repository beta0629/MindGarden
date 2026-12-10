package com.coresolution.core.controller.dto;

import com.coresolution.core.domain.onboarding.OnboardingStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * 온보딩 요청 결정 DTO
 * 
 * @author CoreSolution
 * @version 1.0.0
 * @since 2025-01-XX
 */
public record OnboardingDecisionRequest(
    @NotNull(message = "상태(status)는 필수입니다. 가능한 값: PENDING, IN_REVIEW, APPROVED, REJECTED, ON_HOLD")
    OnboardingStatus status,
    
    @NotBlank(message = "승인자 ID(actorId)는 필수입니다")
    String actorId,
    
    String note  // 결정 노트
) {
    /**
     * Jackson 역직렬화용 compact constructor.
     *
     * <p>status null 에서 예외를 던지지 않는다 — 그렇지 않으면
     * {@code HttpMessageNotReadableException}(400) 이 {@code @PreAuthorize} 보다
     * 먼저 발생한다. null/형식 검증은 인가 후 {@code BeanValidationSupport} 가 수행한다.</p>
     */
    @JsonCreator
    public OnboardingDecisionRequest {
        // no-op: validation after authorization
    }
}

