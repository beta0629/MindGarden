package com.coresolution.consultation.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link ConsultationPackageExtraData} 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@DisplayName("상담 패키지 extraData 이용 방식")
class ConsultationPackageExtraDataTest {

    private static final String GROUP = ConsultationPackageCodeConstants.CODE_GROUP;
    private static final String MONTHLY = "{\"price\":300000,\"usageType\":\"MONTHLY_SUBSCRIPTION\"}";

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "{}", "{\"sessions\":10}", "{\"usageType\":null}", "{\"usageType\":\"\"}",
            "{\"usageType\":\"SESSION_PASS\"}"})
    @DisplayName("값이 없거나 비어 있으면 회기권이다")
    void missingValueIsSessionPass(String extraData) {
        assertThat(ConsultationPackageExtraData.usageTypeOf(extraData))
                .isEqualTo(ConsultationPackageUsageType.SESSION_PASS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{broken", "{\"usageType\":\"WEEKLY\"}"})
    @DisplayName("깨진 JSON·모르는 이용 방식은 추측하지 않고 오류로 알린다")
    void invalidValueIsRejected(String extraData) {
        assertThatThrownBy(() -> ConsultationPackageExtraData.usageTypeOf(extraData))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_USAGE_TYPE_INVALID);
    }

    @Test
    @DisplayName("키가 빠진 저장 요청에는 저장된 이용 방식을 옮긴다")
    void preservesStoredUsageType() {
        String saved = ConsultationPackageExtraData.preserveUsageType(GROUP, MONTHLY, "{\"price\":310000}");

        assertThat(ConsultationPackageExtraData.usageTypeOf(saved))
                .isEqualTo(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        assertThat(saved).contains("310000");
    }

    @Test
    @DisplayName("이용 방식을 명시하면 요청 값을 따른다")
    void explicitUsageTypeWins() {
        String incoming = "{\"usageType\":\"SESSION_PASS\"}";

        assertThat(ConsultationPackageExtraData.preserveUsageType(GROUP, MONTHLY, incoming)).isEqualTo(incoming);
    }

    @Test
    @DisplayName("다른 코드 그룹·저장 값이 없는 패키지·깨진 JSON 은 그대로 둔다")
    void leavesOthersUntouched() {
        assertThat(ConsultationPackageExtraData.preserveUsageType("PAYMENT_METHOD", MONTHLY, "{}")).isEqualTo("{}");
        assertThat(ConsultationPackageExtraData.preserveUsageType(GROUP, "{}", "{ }")).isEqualTo("{ }");
        assertThat(ConsultationPackageExtraData.preserveUsageType(GROUP, null, "{}")).isEqualTo("{}");
        assertThat(ConsultationPackageExtraData.preserveUsageType(GROUP, MONTHLY, null)).isNull();
        assertThat(ConsultationPackageExtraData.preserveUsageType(GROUP, MONTHLY, "{broken")).isEqualTo("{broken");
    }
}
