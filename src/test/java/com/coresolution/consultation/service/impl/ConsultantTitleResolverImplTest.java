package com.coresolution.consultation.service.impl;

import java.util.List;
import java.util.Optional;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.coresolution.consultation.constant.ProfessionalProviderTypeConstants;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.CommonCodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ConsultantTitleResolverImpl} 단위 테스트 — 테넌트 스코프 라벨 해석.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConsultantTitleResolverImpl — 테넌트 PROFESSIONAL_PROVIDER_TYPE")
class ConsultantTitleResolverImplTest {

    private static final String TENANT_A = "tenant-a";
    private static final String TENANT_B = "tenant-b";

    @Mock
    private CommonCodeRepository commonCodeRepository;

    private ConsultantTitleResolverImpl resolver;

    @BeforeEach
    void setUp() {
        resolver = new ConsultantTitleResolverImpl(commonCodeRepository, new ObjectMapper());
    }

    @Test
    @DisplayName("코드 있으면 koreanName 우선")
    void resolve_withTypeCode_prefersKoreanName() {
        User consultant = userWithType("DIRECTOR");
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                eq(TENANT_A), eq(ProfessionalProviderTypeConstants.CODE_GROUP), eq("DIRECTOR")))
            .thenReturn(Optional.of(activeRow("DIRECTOR", "원장", "Director")));

        assertThat(resolver.resolveTitleLabel(TENANT_A, consultant)).isEqualTo("원장");
    }

    @Test
    @DisplayName("koreanName 비면 codeLabel 사용")
    void resolve_blankKoreanName_usesCodeLabel() {
        User consultant = userWithType("DIRECTOR");
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                eq(TENANT_A), eq(ProfessionalProviderTypeConstants.CODE_GROUP), eq("DIRECTOR")))
            .thenReturn(Optional.of(activeRow("DIRECTOR", "  ", "실장")));

        assertThat(resolver.resolveTitleLabel(TENANT_A, consultant)).isEqualTo("실장");
    }

    @Test
    @DisplayName("코드 없으면 테넌트 DEFAULT_COUNSELOR 기본 행")
    void resolve_blankTypeCode_usesTenantDefault() {
        User consultant = userWithType(null);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndIsActiveTrueOrderBySortOrderAsc(
                eq(TENANT_A), eq(ProfessionalProviderTypeConstants.CODE_GROUP)))
            .thenReturn(List.of(activeRow(
                ProfessionalProviderTypeConstants.DEFAULT_TYPE_CODE_VALUE, "상담사", "Counselor")));

        assertThat(resolver.resolveTitleLabel(TENANT_A, consultant)).isEqualTo("상담사");
        verify(commonCodeRepository, never()).findByTenantIdAndCodeGroupAndCodeValue(
            eq(TENANT_A), eq(ProfessionalProviderTypeConstants.CODE_GROUP), eq((String) null));
    }

    @Test
    @DisplayName("기본 행도 없으면 빈 문자열")
    void resolve_noDefault_returnsEmpty() {
        User consultant = userWithType(null);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndIsActiveTrueOrderBySortOrderAsc(
                eq(TENANT_A), eq(ProfessionalProviderTypeConstants.CODE_GROUP)))
            .thenReturn(List.of());

        assertThat(resolver.resolveTitleLabel(TENANT_A, consultant)).isEmpty();
    }

    @Test
    @DisplayName("다른 테넌트 공통코드를 교차 조회하지 않음")
    void resolve_neverCrossTenant() {
        User consultant = userWithType("DIRECTOR");
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                eq(TENANT_B), eq(ProfessionalProviderTypeConstants.CODE_GROUP), eq("DIRECTOR")))
            .thenReturn(Optional.of(activeRow("DIRECTOR", "원장-B", "Director-B")));

        assertThat(resolver.resolveTitleLabel(TENANT_B, consultant)).isEqualTo("원장-B");
        verify(commonCodeRepository).findByTenantIdAndCodeGroupAndCodeValue(
            TENANT_B, ProfessionalProviderTypeConstants.CODE_GROUP, "DIRECTOR");
        verify(commonCodeRepository, never()).findByTenantIdAndCodeGroupAndCodeValue(
            eq(TENANT_A), eq(ProfessionalProviderTypeConstants.CODE_GROUP), eq("DIRECTOR"));
    }

    private static User userWithType(String typeCode) {
        User user = new User();
        user.setId(1L);
        user.setProfessionalProviderTypeCode(typeCode);
        return user;
    }

    private static CommonCode activeRow(String codeValue, String koreanName, String codeLabel) {
        CommonCode row = new CommonCode();
        row.setCodeGroup(ProfessionalProviderTypeConstants.CODE_GROUP);
        row.setCodeValue(codeValue);
        row.setKoreanName(koreanName);
        row.setCodeLabel(codeLabel);
        row.setIsActive(true);
        row.setIsDeleted(false);
        return row;
    }
}
