package com.coresolution.consultation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link MonthlySubscriptionRefundBasisService} 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MonthlySubscriptionRefundBasisService")
class MonthlySubscriptionRefundBasisServiceTest {

    private static final String TENANT = "tenant-a";

    @Mock
    private CommonCodeRepository commonCodeRepository;
    @Mock
    private ShopCatalogPackageOfferResolver packageOfferResolver;
    @Mock
    private ShopCatalogSkuRepository shopCatalogSkuRepository;
    @Mock
    private ShopPackageCompositionItemRepository compositionRepository;

    @InjectMocks
    private MonthlySubscriptionRefundBasisService service;

    private CommonCode singlePass;

    @BeforeEach
    void setUp() {
        singlePass = CommonCode.builder()
                .codeGroup(ConsultationPackageCodeConstants.CODE_GROUP)
                .codeValue("PACKAGE_001")
                .koreanName("1회기")
                .isActive(true)
                .extraData("{\"sessions\":1,\"price\":90000}")
                .build();
        singlePass.setTenantId(TENANT);
        singlePass.setIsDeleted(false);
        lenient().when(shopCatalogSkuRepository.findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(
                        anyString(), anyString()))
                .thenReturn(List.of());
    }

    @Test
    @DisplayName("월 정액 extraData 에 환불 기준 코드가 없으면 저장을 거절한다")
    void requireValidMonthlyPackageExtra_rejectsMissingBasis() {
        String extra = "{\"usageType\":\"MONTHLY_SUBSCRIPTION\",\"sessions\":0,\"price\":400000}";
        assertThatThrownBy(() -> service.requireValidMonthlyPackageExtra(TENANT, extra))
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_REQUIRED);
    }

    @Test
    @DisplayName("매핑 스냅샷 가격으로 1회 상담 금액을 읽는다")
    void requireRefundSingleSessionPriceFromMapping_usesSnapshot() {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setRefundSingleSessionPrice(90_000L);
        assertThat(service.requireRefundSingleSessionPriceFromMapping(mapping)).isEqualTo(90_000L);
    }

    @Test
    @DisplayName("활성 1회기 회기권만 환불 기준 후보로 본다")
    void isRefundBasisCandidate_acceptsSingleSessionPass() {
        when(packageOfferResolver.identityOf(singlePass))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "1회기", 90_000L, 1, true, true, "CONSULTATION"));
        when(shopCatalogSkuRepository.findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(
                TENANT, "PACKAGE_001"))
                .thenReturn(List.of());
        assertThat(service.isRefundBasisCandidate(singlePass)).isTrue();
    }

    @Test
    @DisplayName("extraData.category=ASSESSMENT 이면 환불 기준 후보에서 제외한다")
    void isRefundBasisCandidate_excludesAssessmentCategory() {
        when(packageOfferResolver.identityOf(singlePass))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "심리검사 1회", 90_000L, 1, true, true,
                        ShopCatalogCategory.ASSESSMENT));
        assertThat(service.isRefundBasisCandidate(singlePass)).isFalse();
    }

    @Test
    @DisplayName("연결 카탈로그 SKU 분류가 ASSESSMENT 이면 환불 기준 후보에서 제외한다")
    void isRefundBasisCandidate_excludesLinkedAssessmentSku() {
        when(packageOfferResolver.identityOf(singlePass))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "1회기", 90_000L, 1, true, true, "CONSULTATION"));
        ShopCatalogSku assessmentSku = ShopCatalogSku.builder()
                .skuCode("SKU_ASSESS")
                .title("심리검사")
                .unitPriceMinor(90_000L)
                .catalogCategory(ShopCatalogCategory.ASSESSMENT)
                .build();
        when(shopCatalogSkuRepository.findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(
                TENANT, "PACKAGE_001"))
                .thenReturn(List.of(assessmentSku));
        assertThat(service.isRefundBasisCandidate(singlePass)).isFalse();
    }

    @Test
    @DisplayName("구성 테이블의 항목 SKU 가 ASSESSMENT 이면 후보에서 빼고 저장도 거절한다")
    void compositionSkuAssessment_isExcludedAndRejected() {
        stubSinglePass();
        stubCompositionSku(ShopCatalogCategory.ASSESSMENT);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP, "PACKAGE_001"))
                .thenReturn(Optional.of(singlePass));

        assertThat(service.isRefundBasisCandidate(singlePass)).isFalse();
        assertThatThrownBy(() -> service.requireValidMonthlyPackageExtra(TENANT,
                "{\"usageType\":\"MONTHLY_SUBSCRIPTION\",\"refundSingleSessionCode\":\"PACKAGE_001\"}"))
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);
    }

    @Test
    @DisplayName("구성 항목이 상담뿐이면 이름에 '검사'가 있어도 후보로 둔다")
    void compositionSkuConsultation_isAccepted() {
        singlePass.setKoreanName("심리검사 TCI");
        stubSinglePass();
        stubCompositionSku(ShopCatalogCategory.CONSULTATION);

        assertThat(service.isRefundBasisCandidate(singlePass)).isTrue();
    }

    @Test
    @DisplayName("레거시 구성 항목은 가리키는 패키지의 분류로 판정한다")
    void legacyCompositionItem_usesReferencedPackageCategory() {
        singlePass.setExtraData("{\"sessions\":1,\"price\":90000,"
                + "\"items\":[{\"value\":\"PACKAGE_002\",\"label\":\"항목\",\"sessions\":0,\"price\":30000}]}");
        stubSinglePass();
        stubReferencedPackage("PACKAGE_002", "{\"sessions\":0,\"price\":30000}", ShopCatalogCategory.ASSESSMENT);

        assertThat(service.isRefundBasisCandidate(singlePass)).isFalse();
    }

    @Test
    @DisplayName("레거시 구성이 서로 참조해도 판정을 끝낸다")
    void legacyCompositionItem_cycleTerminates() {
        singlePass.setExtraData("{\"sessions\":1,\"price\":90000,\"items\":[{\"value\":\"PACKAGE_002\"}]}");
        stubSinglePass();
        stubReferencedPackage("PACKAGE_002", "{\"items\":[{\"value\":\"PACKAGE_001\"}]}", null);

        assertThat(service.isRefundBasisCandidate(singlePass)).isTrue();
    }

    @Test
    @DisplayName("레거시 구성 항목에 직접 적힌 ASSESSMENT 분류도 제외한다")
    void legacyCompositionItem_directCategoryExcluded() {
        singlePass.setExtraData("{\"sessions\":1,\"price\":90000,\"items\":[{\"category\":\"ASSESSMENT\"}]}");
        stubSinglePass();

        assertThat(service.isRefundBasisCandidate(singlePass)).isFalse();
    }

    @Test
    @DisplayName("이용 방식 값이 깨진 행은 후보 목록에서 그 행만 뺀다")
    void listRefundBasisCandidates_skipsBrokenUsageType() {
        CommonCode broken = CommonCode.builder()
                .codeValue("PACKAGE_003").isActive(true).extraData("{\"usageType\":\"UNKNOWN\"}").build();
        broken.setTenantId(TENANT);
        broken.setIsDeleted(false);
        when(packageOfferResolver.identityOf(broken)).thenReturn(new ShopCatalogPackageIdentity(
                "PACKAGE_003", "깨진 값", 90_000L, 1, true, true, null));
        stubSinglePass();
        when(commonCodeRepository.findTenantCodesByGroup(TENANT, ConsultationPackageCodeConstants.CODE_GROUP))
                .thenReturn(List.of(broken, singlePass));

        assertThat(service.listRefundBasisCandidates(TENANT)).containsExactly(singlePass);
    }

    private void stubSinglePass() {
        when(packageOfferResolver.identityOf(singlePass)).thenReturn(new ShopCatalogPackageIdentity(
                "PACKAGE_001", "1회기", 90_000L, 1, true, true, ShopCatalogCategory.CONSULTATION));
    }

    private void stubCompositionSku(String category) {
        ShopPackageCompositionItem item = new ShopPackageCompositionItem();
        item.setItemSkuId(7L);
        when(compositionRepository.findByTenantIdAndPackageCodeOrderBySortOrderAscIdAsc(TENANT, "PACKAGE_001"))
                .thenReturn(List.of(item));
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(7L, TENANT))
                .thenReturn(Optional.of(ShopCatalogSku.builder().skuCode("SKU_7").catalogCategory(category).build()));
    }

    private void stubReferencedPackage(String code, String extraData, String category) {
        CommonCode row = CommonCode.builder().codeValue(code).isActive(true).extraData(extraData).build();
        row.setTenantId(TENANT);
        row.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP, code)).thenReturn(Optional.of(row));
        when(packageOfferResolver.identityOf(row)).thenReturn(new ShopCatalogPackageIdentity(
                code, "항목", 30_000L, 0, true, true, category));
    }

    @Test
    @DisplayName("월 정액 패키지에서 환불 기준 코드를 읽는다")
    void requireRefundBasisCodeFromMonthlyPackage_readsExtra() {
        CommonCode monthly = CommonCode.builder()
                .codeValue("PACKAGE_010")
                .extraData("{\"usageType\":\"MONTHLY_SUBSCRIPTION\",\"refundSingleSessionCode\":\"PACKAGE_001\"}")
                .build();
        monthly.setTenantId(TENANT);
        monthly.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP, "PACKAGE_010"))
                .thenReturn(java.util.Optional.of(monthly));
        assertThat(service.requireRefundBasisCodeFromMonthlyPackage(TENANT, "PACKAGE_010"))
                .isEqualTo("PACKAGE_001");
    }

    @Test
    @DisplayName("비활성·0원·1회기 아님·다른 테넌트 후보는 거절한다")
    void resolveActiveRefundBasisPrice_rejectsInvalidCandidates() {
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP, "PACKAGE_001"))
                .thenReturn(java.util.Optional.empty());
        assertThatThrownBy(() -> service.resolveActiveRefundBasisPrice(TENANT, "PACKAGE_001"))
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);

        singlePass.setIsActive(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP, "PACKAGE_001"))
                .thenReturn(java.util.Optional.of(singlePass));
        assertThatThrownBy(() -> service.resolveActiveRefundBasisPrice(TENANT, "PACKAGE_001"))
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);

        singlePass.setIsActive(true);
        when(packageOfferResolver.identityOf(singlePass))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "1회기", 0L, 1, true, true, "CONSULTATION"));
        assertThatThrownBy(() -> service.resolveActiveRefundBasisPrice(TENANT, "PACKAGE_001"))
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);

        when(packageOfferResolver.identityOf(singlePass))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "10회기", 90_000L, 10, true, true, "CONSULTATION"));
        assertThatThrownBy(() -> service.resolveActiveRefundBasisPrice(TENANT, "PACKAGE_001"))
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_BASIS_CODE_INVALID);
    }

    @Test
    @DisplayName("테넌트 환불 기준 후보 목록을 조회한다")
    void listRefundBasisCandidates_filtersRows() {
        when(commonCodeRepository.findTenantCodesByGroup(TENANT, ConsultationPackageCodeConstants.CODE_GROUP))
                .thenReturn(List.of(singlePass));
        when(packageOfferResolver.identityOf(singlePass))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "1회기", 90_000L, 1, true, true, "CONSULTATION"));
        when(shopCatalogSkuRepository.findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(
                TENANT, "PACKAGE_001"))
                .thenReturn(List.of());
        assertThat(service.listRefundBasisCandidates(TENANT)).hasSize(1);
    }
}