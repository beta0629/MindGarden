package com.coresolution.consultation.service;

import com.coresolution.consultation.entity.User;

/**
 * 상담사 직함(전문가 유형) 라벨 해석.
 *
 * <p>테넌트 공통코드 {@code PROFESSIONAL_PROVIDER_TYPE} 에서
 * {@code users.professional_provider_type_code} 에 대응하는 표시명을 조회한다.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
public interface ConsultantTitleResolver {

    /**
     * 상담사 User 로부터 테넌트 스코프 직함 라벨을 해석한다.
     *
     * <p>우선순위:
     * <ol>
     *   <li>{@code professionalProviderTypeCode} 활성 행의 koreanName → codeLabel</li>
     *   <li>코드 미설정 시 테넌트 기본 유형({@code DEFAULT_COUNSELOR} / isDefault)</li>
     *   <li>그래도 없으면 빈 문자열 (호출부가 직함 생략)</li>
     * </ol>
     *
     * @param tenantId   테넌트 ID (null/blank 이면 빈 문자열)
     * @param consultant 상담사 User (null 이면 빈 문자열)
     * @return trim 된 직함 라벨, 없으면 빈 문자열 (never null)
     */
    String resolveTitleLabel(String tenantId, User consultant);
}
