package com.coresolution.core.validation;

import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;

/**
 * Bean Validation 호출 헬퍼 — {@code @PreAuthorize} 이후 수동 검증용.
 *
 * <p>컨트롤러 인자 {@code @Valid} 는 메서드 보안보다 먼저 실행되어 비인가자에게 400 을 줄 수 있다.
 * 인가 후에 본 헬퍼로 검증하면 비OPS 는 403 이 유지된다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class BeanValidationSupport {

    private BeanValidationSupport() {
    }

    /**
     * 대상이 null 이거나 제약 위반이면 예외.
     *
     * @param validator Jakarta Validator
     * @param target 검증 대상
     * @param <T> 타입
     * @throws IllegalArgumentException target null
     * @throws ConstraintViolationException 제약 위반
     */
    public static <T> void validateRequired(Validator validator, T target) {
        if (target == null) {
            throw new IllegalArgumentException("요청 본문이 필요합니다.");
        }
        Set<ConstraintViolation<T>> violations = validator.validate(target);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
    }
}
