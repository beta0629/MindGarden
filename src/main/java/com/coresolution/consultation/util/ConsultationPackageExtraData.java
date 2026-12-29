package com.coresolution.consultation.util;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.util.StringUtils;

/**
 * 상담 패키지(CONSULTATION_PACKAGE) extraData 의 이용 방식(usageType) 읽기·보존.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class ConsultationPackageExtraData {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ConsultationPackageExtraData() {
    }

    /**
     * extraData 의 이용 방식. extraData 나 값이 없으면 회기권이다.
     *
     * @param extraData 공통코드 extraData JSON (null 허용)
     * @return 이용 방식
     * @throws IllegalArgumentException JSON 이 깨졌거나 정의되지 않은 이용 방식인 경우
     */
    public static ConsultationPackageUsageType usageTypeOf(String extraData) {
        if (!StringUtils.hasText(extraData)) {
            return ConsultationPackageUsageType.SESSION_PASS;
        }
        try {
            JsonNode value = MAPPER.readTree(extraData).path(ConsultationPackageCodeConstants.EXTRA_USAGE_TYPE);
            return ConsultationPackageUsageType.fromExtraValue(value.asText(null));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_USAGE_TYPE_INVALID, e);
        }
    }

    /**
     * 저장할 extraData 에 이용 방식 키가 빠졌으면 저장돼 있던 값을 옮긴다.
     *
     * <p>이용 방식을 모르는 화면이 가격·공개 여부만 고쳐 저장해도 월 정액이 회기권으로 바뀌지 않게 한다.
     * 키를 명시해 보내면 그 값을 따른다. 패키지가 아닌 코드 그룹과 JSON 객체가 아닌 값은 그대로 돌려준다.</p>
     *
     * @param codeGroup 공통코드 그룹
     * @param stored    저장돼 있던 extraData
     * @param incoming  새로 저장할 extraData
     * @return 저장할 extraData
     */
    public static String preserveUsageType(String codeGroup, String stored, String incoming) {
        if (!ConsultationPackageCodeConstants.CODE_GROUP.equals(codeGroup)
                || !StringUtils.hasText(stored) || !StringUtils.hasText(incoming)) {
            return incoming;
        }
        try {
            JsonNode storedValue = MAPPER.readTree(stored).get(ConsultationPackageCodeConstants.EXTRA_USAGE_TYPE);
            JsonNode next = MAPPER.readTree(incoming);
            if (storedValue == null || storedValue.isNull() || !(next instanceof ObjectNode nextObject)
                    || nextObject.has(ConsultationPackageCodeConstants.EXTRA_USAGE_TYPE)) {
                return incoming;
            }
            nextObject.set(ConsultationPackageCodeConstants.EXTRA_USAGE_TYPE, storedValue);
            return MAPPER.writeValueAsString(nextObject);
        } catch (JsonProcessingException e) {
            return incoming;
        }
    }
}
