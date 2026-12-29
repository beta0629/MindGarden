package com.coresolution.consultation.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.dto.shop.ShopCatalogPackageIdentity;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.util.ConsultationPackageExtraData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 테넌트의 1회 상담 금액을 패키지 요금(CONSULTATION_PACKAGE)에서 읽는다.
 *
 * <p>사용 중인 1회기 상담 회기권의 가격이 하나로 모일 때만 그 가격을 쓴다. 심리검사 상품은 상담 금액이 아니므로
 * 제외한다. 상품이 없거나 가격이 서로 다르면 추측하지 않고 오류로 알린다.</p>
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

    /**
     * 1회 상담 금액.
     *
     * @param tenantId 테넌트 ID
     * @return 금액(원)
     * @throws IllegalArgumentException tenantId 가 없거나, 1회기 상담 상품이 없거나 가격이 서로 다르거나, 가격이 올바르지 않은 경우
     */
    @Transactional(readOnly = true, noRollbackFor = IllegalArgumentException.class)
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
        Set<Long> prices = new HashSet<>();
        for (CommonCode row : singleSessionPackages) {
            Long price = packageOfferResolver.identityOf(row).unitPriceMinor();
            if (price == null) {
                throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_INVALID);
            }
            prices.add(price);
        }
        if (prices.size() > 1) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_AMBIGUOUS);
        }
        return prices.iterator().next();
    }

    private boolean isSingleSessionPass(CommonCode row) {
        ShopCatalogPackageIdentity identity = packageOfferResolver.identityOf(row);
        return identity.sessionCount() != null && identity.sessionCount() == SINGLE_SESSION_COUNT
                && !ShopCatalogCategory.ASSESSMENT.equals(identity.catalogCategory())
                && ConsultationPackageExtraData.usageTypeOf(row.getExtraData())
                        == ConsultationPackageUsageType.SESSION_PASS;
    }
}
