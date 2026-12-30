package com.coresolution.consultation.service;

import java.util.Arrays;
import java.util.List;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 테넌트 1회 상담 금액 해석 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TenantSingleSessionPriceResolver")
class TenantSingleSessionPriceResolverTest {

    private static final String TENANT = "tenant-single-price";

    @Mock
    private CommonCodeRepository commonCodeRepository;

    private TenantSingleSessionPriceResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new TenantSingleSessionPriceResolver(commonCodeRepository,
                new ShopCatalogPackageOfferResolver(commonCodeRepository, new ObjectMapper()));
    }

    @Test
    @DisplayName("1회기 상품이 하나면 그 가격을 돌려준다")
    void returnsPriceOfOnlySingleSessionPackage() {
        givenPackages("{\"sessions\":10,\"price\":700000}", "{\"sessions\":1,\"price\":83000}", null, "{broken");

        assertThat(resolver.resolveSingleSessionPrice(TENANT)).isEqualTo(83000L);
    }

    @Test
    @DisplayName("월 정액 상품은 회기 수가 1이어도 1회 상담 금액 후보가 아니다")
    void ignoresMonthlySubscriptionPackage() {
        givenPackages("{\"sessions\":1,\"price\":83000,\"usageType\":\"SESSION_PASS\"}",
                "{\"sessions\":1,\"price\":320000,\"usageType\":\"MONTHLY_SUBSCRIPTION\"}");

        assertThat(resolver.resolveSingleSessionPrice(TENANT)).isEqualTo(83000L);
    }

    @Test
    @DisplayName("1회기 상품이 없으면 오류")
    void failsWhenNoSingleSessionPackage() {
        givenPackages("{\"sessions\":10,\"price\":700000}");

        assertFailsWith(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_NOT_FOUND);
    }

    @Test
    @DisplayName("1회기 상담 상품이 여러 개여도 가격이 모두 같으면 그 가격을 돌려준다")
    void returnsCommonPriceOfSeveralPackages() {
        givenPackages("{\"sessions\":1,\"price\":83000}", "{\"sessions\":1,\"price\":\"83000\"}");

        assertThat(resolver.resolveSingleSessionPrice(TENANT)).isEqualTo(83000L);
    }

    @Test
    @DisplayName("심리검사 상품은 1회기여도 1회 상담 금액 후보가 아니다")
    void ignoresAssessmentPackage() {
        givenPackages("{\"sessions\":1,\"price\":83000,\"category\":\"CONSULTATION\"}",
                "{\"sessions\":1,\"price\":250000,\"category\":\"ASSESSMENT\"}");

        assertThat(resolver.resolveSingleSessionPrice(TENANT)).isEqualTo(83000L);
    }

    @Test
    @DisplayName("1회기 상품이 심리검사뿐이면 오류")
    void failsWhenOnlyAssessmentPackage() {
        givenPackages("{\"sessions\":1,\"price\":250000,\"category\":\"assessment\"}");

        assertFailsWith(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_NOT_FOUND);
    }

    @Test
    @DisplayName("1회기 상담 상품의 가격이 서로 다르면 오류")
    void failsWhenAmbiguous() {
        givenPackages("{\"sessions\":1,\"price\":83000}", "{\"sessions\":1,\"price\":90000}");

        assertFailsWith(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_AMBIGUOUS);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"sessions\":1}",
            "{\"sessions\":1,\"price\":0}",
            "{\"sessions\":1,\"price\":\"abc\"}"
    })
    @DisplayName("1회기 상품의 가격이 없거나 올바르지 않으면 오류")
    void failsWhenPriceInvalid(String extraData) {
        givenPackages(extraData);

        assertFailsWith(MonthlySubscriptionMessages.MSG_SINGLE_PRICE_INVALID);
    }

    @Test
    @DisplayName("정의되지 않은 이용 방식은 회기권으로 추측하지 않는다")
    void failsWhenUsageTypeUnknown() {
        givenPackages("{\"sessions\":1,\"price\":83000,\"usageType\":\"WEEKLY\"}");

        assertFailsWith(MonthlySubscriptionMessages.MSG_USAGE_TYPE_INVALID);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    @DisplayName("tenantId 가 없으면 조회하지 않고 실패한다")
    void failsWithoutTenant(String tenantId) {
        assertThatThrownBy(() -> resolver.resolveSingleSessionPrice(tenantId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_TENANT_REQUIRED);
        verifyNoInteractions(commonCodeRepository);
    }

    private void assertFailsWith(String message) {
        assertThatThrownBy(() -> resolver.resolveSingleSessionPrice(TENANT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    private void givenPackages(String... extraData) {
        List<CommonCode> rows = Arrays.stream(extraData).map(extra -> {
            CommonCode code = new CommonCode();
            code.setCodeValue("PACKAGE_001");
            code.setIsActive(true);
            code.setExtraData(extra);
            return code;
        }).toList();
        when(commonCodeRepository.findTenantCodesByGroup(TENANT, ConsultationPackageCodeConstants.CODE_GROUP))
                .thenReturn(rows);
    }
}
