package com.coresolution.consultation.service.impl;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.coresolution.consultation.constant.ProfessionalProviderTypeConstants;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.service.ConsultantTitleResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link ConsultantTitleResolver} 구현 — 테넌트 스코프 공통코드만 조회한다.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConsultantTitleResolverImpl implements ConsultantTitleResolver {

    private final CommonCodeRepository commonCodeRepository;
    private final ObjectMapper objectMapper;

    @Override
    public String resolveTitleLabel(String tenantId, User consultant) {
        if (tenantId == null || tenantId.isBlank() || consultant == null) {
            return "";
        }
        String typeCode = consultant.getProfessionalProviderTypeCode();
        if (typeCode != null && !typeCode.isBlank()) {
            Optional<String> fromCode = findActiveTypeRow(tenantId, typeCode.trim())
                .map(this::extractLabel)
                .filter(label -> !label.isEmpty());
            if (fromCode.isPresent()) {
                return fromCode.get();
            }
        }
        return findDefaultTypeRow(tenantId)
            .map(this::extractLabel)
            .filter(label -> !label.isEmpty())
            .orElse("");
    }

    private Optional<CommonCode> findActiveTypeRow(String tenantId, String codeValue) {
        return commonCodeRepository
            .findByTenantIdAndCodeGroupAndCodeValue(
                tenantId, ProfessionalProviderTypeConstants.CODE_GROUP, codeValue)
            .filter(cc -> Boolean.TRUE.equals(cc.getIsActive()) && !Boolean.TRUE.equals(cc.getIsDeleted()));
    }

    private Optional<CommonCode> findDefaultTypeRow(String tenantId) {
        List<CommonCode> rows = commonCodeRepository
            .findByTenantIdAndCodeGroupAndIsActiveTrueOrderBySortOrderAsc(
                tenantId, ProfessionalProviderTypeConstants.CODE_GROUP);
        for (CommonCode cc : rows) {
            if (Boolean.TRUE.equals(cc.getIsDeleted())) {
                continue;
            }
            if (ProfessionalProviderTypeConstants.DEFAULT_TYPE_CODE_VALUE.equals(cc.getCodeValue())) {
                return Optional.of(cc);
            }
            if (parseIsDefaultFlag(cc.getExtraData())) {
                return Optional.of(cc);
            }
        }
        return Optional.empty();
    }

    private String extractLabel(CommonCode row) {
        if (row == null) {
            return "";
        }
        if (row.getKoreanName() != null && !row.getKoreanName().isBlank()) {
            return row.getKoreanName().trim();
        }
        if (row.getCodeLabel() != null && !row.getCodeLabel().isBlank()) {
            return row.getCodeLabel().trim();
        }
        return "";
    }

    private boolean parseIsDefaultFlag(String extraDataJson) {
        if (extraDataJson == null || extraDataJson.isBlank()) {
            return false;
        }
        try {
            Map<String, Object> m = objectMapper.readValue(extraDataJson, new TypeReference<>() {});
            Object v = m.get(ProfessionalProviderTypeConstants.EXTRA_KEY_IS_DEFAULT);
            return v instanceof Boolean b && b;
        } catch (Exception e) {
            log.debug("extra_data isDefault 파싱 실패: {}", e.getMessage());
            return false;
        }
    }
}
