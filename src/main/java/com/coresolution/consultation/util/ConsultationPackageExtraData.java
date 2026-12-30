package com.coresolution.consultation.util;

import java.util.ArrayList;
import java.util.List;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ShopPackageCompositionConstants;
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
     * <p>JSON 이 아닌 예전 값도 회기권으로 본다. 다만 월 정액 표시가 남아 있으면 회기권으로 잘못 처리하지 않도록
     * 오류로 알린다.</p>
     *
     * @param extraData 공통코드 extraData JSON (null 허용)
     * @return 이용 방식
     * @throws IllegalArgumentException 정의되지 않은 이용 방식이거나, 월 정액으로 보이는데 JSON 이 깨진 경우
     */
    /**
     * extraData 의 환불 기준 단회 패키지 코드.
     *
     * @param extraData 공통코드 extraData JSON (null 허용)
     * @return 코드 또는 null
     */
    public static String refundSingleSessionCodeOf(String extraData) {
        if (!StringUtils.hasText(extraData)) {
            return null;
        }
        try {
            JsonNode value = MAPPER.readTree(extraData)
                    .path(ConsultationPackageCodeConstants.EXTRA_REFUND_SINGLE_SESSION_CODE);
            String text = value.asText(null);
            return StringUtils.hasText(text) ? text.trim() : null;
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    public static ConsultationPackageUsageType usageTypeOf(String extraData) {
        if (!StringUtils.hasText(extraData)) {
            return ConsultationPackageUsageType.SESSION_PASS;
        }
        try {
            JsonNode value = MAPPER.readTree(extraData).path(ConsultationPackageCodeConstants.EXTRA_USAGE_TYPE);
            return ConsultationPackageUsageType.fromExtraValue(value.asText(null));
        } catch (JsonProcessingException e) {
            if (extraData.contains(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION.name())) {
                throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_USAGE_TYPE_INVALID, e);
            }
            return ConsultationPackageUsageType.SESSION_PASS;
        }
    }

    /**
     * 레거시 구성 항목(extraData.items). 저장된 항목은 보통 패키지 코드만 갖고 분류는 없다.
     *
     * @param packageCode 항목이 가리키는 패키지 코드 (없으면 null)
     * @param category    항목에 직접 적힌 분류 (대문자, 없으면 null)
     */
    public record LegacyCompositionItem(String packageCode, String category) {
    }

    /**
     * extraData.items 의 레거시 구성 항목. 없거나 JSON 이 아니면 빈 목록.
     *
     * @param extraData 공통코드 extraData JSON (null 허용)
     * @return 구성 항목 목록
     */
    public static List<LegacyCompositionItem> legacyCompositionItemsOf(String extraData) {
        if (!StringUtils.hasText(extraData)) {
            return List.of();
        }
        try {
            JsonNode items = MAPPER.readTree(extraData).path(ShopPackageCompositionConstants.LEGACY_EXTRA_ITEMS_KEY);
            if (!items.isArray()) {
                return List.of();
            }
            List<LegacyCompositionItem> result = new ArrayList<>();
            for (JsonNode item : items) {
                if (!item.isObject()) {
                    continue;
                }
                String category = textOrNull(item.path(ShopPackageCompositionConstants.LEGACY_EXTRA_ITEM_CATEGORY_KEY));
                if (category == null) {
                    category = textOrNull(
                            item.path(ShopPackageCompositionConstants.LEGACY_EXTRA_ITEM_CATALOG_CATEGORY_KEY));
                }
                result.add(new LegacyCompositionItem(
                        textOrNull(item.path(ShopPackageCompositionConstants.LEGACY_EXTRA_ITEM_CODE_KEY)),
                        category != null ? category.toUpperCase() : null));
            }
            return result;
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private static String textOrNull(JsonNode node) {
        String text = node.isValueNode() ? node.asText(null) : null;
        return StringUtils.hasText(text) ? text.trim() : null;
    }

    /**
     * 저장할 extraData 에 이용 방식 키가 빠졌으면 저장돼 있던 값을 옮긴다.
     *
     * <p>이용 방식을 모르는 화면이 가격·공개 여부만 고쳐 저장해도 월 정액이 회기권으로 바뀌지 않게 한다.
     * 키를 명시해 보내면 그 값을 따른다. 패키지의 extraData 를 비워 보내면 저장돼 있던 값을 그대로 둔다. 패키지가
     * 아닌 코드 그룹과 JSON 객체가 아닌 값은 그대로 돌려준다.</p>
     *
     * <p>회기권(저장값에 이용 방식이 없거나 SESSION_PASS)이고 복사할 환불 기준 키도 없으면
     * incoming 원문을 그대로 돌려준다. 월 정액에서 빠진 키를 옮겨야 할 때만 직렬화한다.</p>
     *
     * @param codeGroup 공통코드 그룹
     * @param stored    저장돼 있던 extraData
     * @param incoming  새로 저장할 extraData
     * @return 저장할 extraData
     */
    public static String preserveUsageType(String codeGroup, String stored, String incoming) {
        if (!ConsultationPackageCodeConstants.CODE_GROUP.equals(codeGroup) || !StringUtils.hasText(stored)) {
            return incoming;
        }
        if (!StringUtils.hasText(incoming)) {
            return stored;
        }
        try {
            ObjectNode storedObject = asObjectNode(MAPPER.readTree(stored));
            ObjectNode nextObject = asObjectNode(MAPPER.readTree(incoming));
            if (storedObject == null || nextObject == null) {
                return incoming;
            }
            boolean monthlyStored = usageTypeOf(stored) == ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION;
            boolean copiedUsage = monthlyStored
                    && copyMissingKey(storedObject, nextObject, ConsultationPackageCodeConstants.EXTRA_USAGE_TYPE);
            boolean copiedRefund = monthlyStored
                    && copyMissingKey(
                            storedObject, nextObject, ConsultationPackageCodeConstants.EXTRA_REFUND_SINGLE_SESSION_CODE);
            if (!copiedUsage && !copiedRefund) {
                return incoming;
            }
            return MAPPER.writeValueAsString(nextObject);
        } catch (JsonProcessingException e) {
            return incoming;
        }
    }

    private static boolean copyMissingKey(ObjectNode stored, ObjectNode next, String key) {
        JsonNode storedValue = stored.get(key);
        if (storedValue == null || storedValue.isNull() || next.has(key)) {
            return false;
        }
        next.set(key, storedValue);
        return true;
    }

    private static ObjectNode asObjectNode(JsonNode node) {
        return node instanceof ObjectNode objectNode ? objectNode : null;
    }
}
