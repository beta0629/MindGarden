package com.coresolution.consultation.service;

import java.util.List;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 테넌트의 1회 상담 금액을 패키지 요금(CONSULTATION_PACKAGE)에서 읽는다.
 *
 * <p>사용 중인 1회기 회기권이 정확히 하나일 때만 그 가격을 쓴다. 없거나 여러 개면 추측하지 않고 오류로 알린다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Service
@RequiredArgsConstructor
public class TenantSingleSessionPriceResolver {

    private static final int SINGLE_SESSION_COUNT = 1;

    private final CommonCodeRepository commonCodeRepository;
    private final ShopCatalogPackageOfferResolver packageOfferResolver;
    private final ObjectMapper objectMapper;

    /**
     * 1회 상담 금액.
     *
     * @param tenantId 테넌트 ID
     * @return 금액(원)
     * @throws IllegalArgumentException tenantId 가 없거나, 1회기 상품이 하나로 정해지지 않거나, 가격이 올바르지 않은 경우
     */
    @Transactional(readOnly = true)
    public long resolveSingleSessionPrice(String tenantId) {
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_TENANT_REQUIRED);
        }
        List<CommonCode> singleSessionPackages = commonCodeRepository
                .findTenantCodesByGroup(tenantId.trim(), ConsultationPackageCodeConstants.CODE_GROUP)
                .stream()
                .filter(this::isSingleSessionPass)
                .toList();
        if (singleSessionPackages.isEmpty()) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_NOT_FOUND);
        }
        if (singleSessionPackages.size() > 1) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_AMBIGUOUS);
        }
        Long price = packageOfferResolver.identityOf(singleSessionPackages.get(0)).unitPriceMinor();
        if (price == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_INVALID);
        }
        return price;
    }

    private boolean isSingleSessionPass(CommonCode row) {
        Integer sessions = packageOfferResolver.identityOf(row).sessionCount();
        return sessions != null && sessions == SINGLE_SESSION_COUNT
                && readUsageType(row) == ConsultationPackageUsageType.SESSION_PASS;
    }

    private ConsultationPackageUsageType readUsageType(CommonCode row) {
        try {
            JsonNode value = objectMapper.readTree(row.getExtraData())
                    .path(ConsultationPackageCodeConstants.EXTRA_USAGE_TYPE);
            return ConsultationPackageUsageType.fromExtraValue(value.asText(null));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_USAGE_TYPE_INVALID, e);
        }
    }
}
