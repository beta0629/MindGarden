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
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopPackageCompositionItem;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.repository.ShopPackageCompositionItemRepository;
import com.coresolution.consultation.util.ConsultationPackageExtraData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 월 정액 환불 산정용 1회기 기준 상품 검증·가격 조회.
 *
 * @author CoreSolution
 * @since 2026-12-30
 */
@Service
@RequiredArgsConstructor
public class MonthlySubscriptionRefundBasisService {

    private static final int SINGLE_SESSION_COUNT = 1;

    private final CommonCodeRepository commonCodeRepository;
    private final ShopCatalogPackageOfferResolver packageOfferResolver;
    private final ShopCatalogSkuRepository shopCatalogSkuRepository;
    private final ShopPackageCompositionItemRepository compositionRepository;

    /**
     * 월 정액 extraData 저장 전 환불 기준 코드 검증.
     *
     * @param tenantId    테넌트 ID
     * @param extraData   저장할 extraData JSON
     * @throws IllegalArgumentException 월 정액인데 기준 코드가 없거나 후보 조건을 만족하지 않을 때
     */
    @Transactional(readOnly = true)
    public void requireValidMonthlyPackageExtra(String tenantId, String extraData) {
        if (ConsultationPackageExtraData.usageTypeOf(extraData) != ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
            return;
        }
        String code = ConsultationPackageExtraData.refundSingleSessionCodeOf(extraData);
        if (!StringUtils.hasText(code)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_REQUIRED);
        }
        resolveActiveRefundBasisPrice(tenantId, code.trim());
    }

    /**
     * 배정 시점 기준 상품 가격.
     *
     * @param tenantId          테넌트 ID
     * @param refundPackageCode 환불 기준 패키지 코드
     * @return 금액(원)
     */
    @Transactional(readOnly = true)
    public long resolveActiveRefundBasisPrice(String tenantId, String refundPackageCode) {
        CommonCode row = requireRefundBasisRow(tenantId, refundPackageCode);
        Long price = packageOfferResolver.identityOf(row).unitPriceMinor();
        if (price == null || price <= 0) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);
        }
        return price;
    }

    /**
     * 월 정액 패키지 코드에서 환불 기준 코드를 읽는다.
     *
     * @param tenantId        테넌트 ID
     * @param monthlyPackageCode 월 정액 패키지 코드
     * @return 기준 코드
     */
    /**
     * 월 정액 패키지 코드를 코드 값 또는 이름으로 찾는다.
     *
     * @param tenantId     테넌트 ID
     * @param packageCode  패키지 코드 (우선)
     * @param packageName  패키지 이름 (보조)
     * @return codeValue
     */
    @Transactional(readOnly = true)
    public String resolveMonthlyPackageCode(String tenantId, String packageCode, String packageName) {
        if (StringUtils.hasText(packageCode)) {
            return packageCode.trim();
        }
        if (!StringUtils.hasText(packageName)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PACKAGE_NOT_FOUND);
        }
        String target = packageName.trim();
        List<CommonCode> matches = commonCodeRepository
                .findTenantCodesByGroupIncludingInactive(tenantId, ConsultationPackageCodeConstants.CODE_GROUP)
                .stream()
                .filter(row -> !Boolean.TRUE.equals(row.getIsDeleted()))
                .filter(row -> target.equals(trimOrNull(row.getCodeValue()))
                        || target.equals(trimOrNull(row.getKoreanName()))
                        || target.equals(trimOrNull(row.getCodeLabel())))
                .toList();
        if (matches.size() != 1) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PACKAGE_NOT_FOUND);
        }
        return matches.get(0).getCodeValue().trim();
    }

    private static String trimOrNull(String value) {
        return value != null ? value.trim() : null;
    }

    @Transactional(readOnly = true)
    public String requireRefundBasisCodeFromMonthlyPackage(String tenantId, String monthlyPackageCode) {
        if (!StringUtils.hasText(monthlyPackageCode)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_BASIS_SNAPSHOT_MISSING);
        }
        CommonCode monthly = commonCodeRepository
                .findByTenantIdAndCodeGroupAndCodeValue(
                        tenantId.trim(),
                        ConsultationPackageCodeConstants.CODE_GROUP,
                        monthlyPackageCode.trim())
                .filter(row -> !Boolean.TRUE.equals(row.getIsDeleted()))
                .orElseThrow(() -> new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PACKAGE_NOT_FOUND));
        if (ConsultationPackageExtraData.usageTypeOf(monthly.getExtraData())
                != ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_PREVIEW_NOT_MONTHLY);
        }
        String basisCode = ConsultationPackageExtraData.refundSingleSessionCodeOf(monthly.getExtraData());
        if (!StringUtils.hasText(basisCode)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_BASIS_SNAPSHOT_MISSING);
        }
        return basisCode.trim();
    }

    /**
     * 매핑에 저장된 스냅샷 가격으로 1회 상담 금액.
     * 스냅샷이 없으면 월 정액 상품에 관리자가 지정한 기준의 현재 가격을 쓴다. 미리보기는 매핑을 바꾸지 않는다.
     *
     * @param mapping 월 정액 매핑
     * @return 금액(원)
     * @throws IllegalArgumentException 스냅샷이 없고 상품 기준도 정할 수 없을 때
     */
    public long requireRefundSingleSessionPriceFromMapping(ConsultantClientMapping mapping) {
        Long snapshot = mapping.getRefundSingleSessionPrice();
        if (snapshot != null && snapshot > 0) {
            return snapshot;
        }
        return resolveCurrentRefundBasisPriceFromProduct(mapping);
    }

    /**
     * 환불 확정 시에만 스냅샷이 없던 매핑에 기준 코드·현재 가격을 기록한다.
     *
     * @param mapping 월 정액 매핑
     */
    public void persistRefundBasisSnapshotOnConfirm(ConsultantClientMapping mapping) {
        if (mapping == null) {
            return;
        }
        Long snapshot = mapping.getRefundSingleSessionPrice();
        if (snapshot != null && snapshot > 0) {
            return;
        }
        String monthlyCode = resolveMonthlyPackageCodeForMapping(mapping);
        String basisCode = requireRefundBasisCodeForExistingMapping(mapping.getTenantId(), monthlyCode);
        long price = resolveActiveRefundBasisPrice(mapping.getTenantId(), basisCode);
        mapping.setRefundSingleSessionCode(basisCode);
        mapping.setRefundSingleSessionPrice(price);
    }

    private long resolveCurrentRefundBasisPriceFromProduct(ConsultantClientMapping mapping) {
        String monthlyCode = resolveMonthlyPackageCodeForMapping(mapping);
        String basisCode = requireRefundBasisCodeForExistingMapping(mapping.getTenantId(), monthlyCode);
        return resolveActiveRefundBasisPrice(mapping.getTenantId(), basisCode);
    }

    private String requireRefundBasisCodeForExistingMapping(String tenantId, String monthlyPackageCode) {
        try {
            return requireRefundBasisCodeFromMonthlyPackage(tenantId, monthlyPackageCode);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    MonthlySubscriptionMessages.MSG_REFUND_BASIS_SNAPSHOT_ON_MAPPING_MISSING);
        }
    }

    /**
     * 매핑의 월 정액 상품을 코드 또는 이름으로 유일하게 찾는다. 매핑에 패키지 코드 필드는 없다.
     *
     * @param mapping 월 정액 매핑
     * @return 월 정액 패키지 코드
     */
    @Transactional(readOnly = true)
    public String resolveMonthlyPackageCodeForMapping(ConsultantClientMapping mapping) {
        if (mapping == null || !StringUtils.hasText(mapping.getTenantId())) {
            throw new IllegalArgumentException(
                    MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE);
        }
        try {
            String code = resolveMonthlyPackageCode(mapping.getTenantId(), null, mapping.getPackageName());
            CommonCode monthly = commonCodeRepository
                    .findByTenantIdAndCodeGroupAndCodeValue(
                            mapping.getTenantId().trim(),
                            ConsultationPackageCodeConstants.CODE_GROUP,
                            code)
                    .filter(row -> !Boolean.TRUE.equals(row.getIsDeleted()))
                    .orElseThrow(() -> new IllegalArgumentException(
                            MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE));
            if (ConsultationPackageExtraData.usageTypeOf(monthly.getExtraData())
                    != ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
                throw new IllegalArgumentException(
                        MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE);
            }
            return code;
        } catch (IllegalArgumentException e) {
            if (MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE.equals(e.getMessage())
                    || MonthlySubscriptionMessages.MSG_REFUND_BASIS_SNAPSHOT_ON_MAPPING_MISSING.equals(
                            e.getMessage())) {
                throw e;
            }
            throw new IllegalArgumentException(
                    MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE);
        }
    }

    private CommonCode requireRefundBasisRow(String tenantId, String refundPackageCode) {
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(refundPackageCode)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);
        }
        CommonCode row = commonCodeRepository
                .findByTenantIdAndCodeGroupAndCodeValue(
                        tenantId.trim(),
                        ConsultationPackageCodeConstants.CODE_GROUP,
                        refundPackageCode.trim())
                .filter(code -> !Boolean.TRUE.equals(code.getIsDeleted()))
                .filter(CommonCode::getIsActive)
                .orElseThrow(() -> new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID));
        if (!isRefundBasisCandidate(row)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);
        }
        return row;
    }

    /**
     * 환불 기준 단회 상품 후보인지. 화면 후보 목록과 저장 검증이 이 판정 하나를 쓴다.
     *
     * @param row 패키지 공통코드
     * @return 후보면 true
     */
    public boolean isRefundBasisCandidate(CommonCode row) {
        if (row == null || Boolean.TRUE.equals(row.getIsDeleted()) || !Boolean.TRUE.equals(row.getIsActive())) {
            return false;
        }
        ShopCatalogPackageIdentity identity = packageOfferResolver.identityOf(row);
        if (identity.sessionCount() == null || identity.sessionCount() != SINGLE_SESSION_COUNT) {
            return false;
        }
        Long price = identity.unitPriceMinor();
        if (price == null || price <= 0) {
            return false;
        }
        ConsultationPackageUsageType usageType = ConsultationPackageExtraData.usageTypeOf(row.getExtraData());
        return usageType == ConsultationPackageUsageType.SESSION_PASS
                && !containsAssessment(row, identity, new HashSet<>());
    }

    /**
     * 패키지 자신·연결 SKU·구성 항목 중 하나라도 심리검사(ASSESSMENT) 분류인지.
     * 분류가 없거나 잘못 저장된 경우는 거르지 않는다. 이름·코드로는 판단하지 않는다.
     *
     * @param row      패키지 공통코드
     * @param identity 패키지 식별 값
     * @param visited  이미 확인한 패키지 코드 (레거시 구성의 순환 참조 방지)
     * @return ASSESSMENT 가 있으면 true
     */
    private boolean containsAssessment(CommonCode row, ShopCatalogPackageIdentity identity, Set<String> visited) {
        if (ShopCatalogCategory.ASSESSMENT.equals(identity.catalogCategory())) {
            return true;
        }
        if (!StringUtils.hasText(row.getTenantId()) || !StringUtils.hasText(row.getCodeValue())) {
            return false;
        }
        String tenantId = row.getTenantId().trim();
        String code = row.getCodeValue().trim();
        if (!visited.add(code)) {
            return false;
        }
        boolean linkedAssessment = shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(tenantId, code)
                .stream()
                .map(ShopCatalogSku::getCatalogCategory)
                .anyMatch(ShopCatalogCategory.ASSESSMENT::equals);
        return linkedAssessment
                || hasAssessmentCompositionSku(tenantId, code, visited)
                || hasAssessmentLegacyItem(tenantId, row.getExtraData(), visited);
    }

    private boolean hasAssessmentCompositionSku(String tenantId, String packageCode, Set<String> visited) {
        for (ShopPackageCompositionItem item
                : compositionRepository.findByTenantIdAndPackageCodeOrderBySortOrderAscIdAsc(tenantId, packageCode)) {
            ShopCatalogSku sku = shopCatalogSkuRepository
                    .findByIdAndTenantIdAndIsDeletedFalse(item.getItemSkuId(), tenantId)
                    .orElse(null);
            if (sku == null) {
                continue;
            }
            if (ShopCatalogCategory.ASSESSMENT.equals(sku.getCatalogCategory())
                    || referencedPackageContainsAssessment(tenantId, sku.getSourcePackageCode(), visited)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasAssessmentLegacyItem(String tenantId, String extraData, Set<String> visited) {
        for (ConsultationPackageExtraData.LegacyCompositionItem item
                : ConsultationPackageExtraData.legacyCompositionItemsOf(extraData)) {
            if (ShopCatalogCategory.ASSESSMENT.equals(item.category())
                    || referencedPackageContainsAssessment(tenantId, item.packageCode(), visited)) {
                return true;
            }
        }
        return false;
    }

    private boolean referencedPackageContainsAssessment(String tenantId, String packageCode, Set<String> visited) {
        if (!StringUtils.hasText(packageCode) || visited.contains(packageCode.trim())) {
            return false;
        }
        return commonCodeRepository
                .findByTenantIdAndCodeGroupAndCodeValue(
                        tenantId, ConsultationPackageCodeConstants.CODE_GROUP, packageCode.trim())
                .filter(code -> !Boolean.TRUE.equals(code.getIsDeleted()))
                .map(code -> containsAssessment(code, packageOfferResolver.identityOf(code), visited))
                .orElse(false);
    }

    /**
     * 테넌트의 환불 기준 단회 후보 목록.
     *
     * @param tenantId 테넌트 ID
     * @return 후보 공통코드
     */
    @Transactional(readOnly = true)
    public List<CommonCode> listRefundBasisCandidates(String tenantId) {
        return commonCodeRepository.findTenantCodesByGroup(tenantId, ConsultationPackageCodeConstants.CODE_GROUP)
                .stream()
                .filter(this::isListableRefundBasisCandidate)
                .toList();
    }

    /** 이용 방식 값이 깨진 한 행 때문에 목록 전체가 실패하지 않게 그 행만 뺀다. */
    private boolean isListableRefundBasisCandidate(CommonCode row) {
        try {
            return isRefundBasisCandidate(row);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}