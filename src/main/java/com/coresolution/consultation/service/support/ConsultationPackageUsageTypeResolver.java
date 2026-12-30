package com.coresolution.consultation.service.support;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.util.ConsultationPackageExtraData;
import org.springframework.util.StringUtils;

/**
 * 선택한 상담 패키지(CONSULTATION_PACKAGE)의 이용 방식 판정.
 *
 * <p>패키지 코드가 있으면 코드로, 없으면 화면이 보낸 패키지 이름으로 찾는다. 패키지 요금에 없는 이름은
 * 기존과 같이 회기권이다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class ConsultationPackageUsageTypeResolver {

    /** 여러 패키지를 함께 고를 때 화면이 이름을 잇는 문자. */
    private static final String COMBINED_NAME_SEPARATOR_REGEX = "\\+";

    private ConsultationPackageUsageTypeResolver() {
    }

    /**
     * 선택한 패키지의 이용 방식.
     *
     * @param commonCodeRepository 공통코드 저장소
     * @param tenantId             테넌트 ID
     * @param packageCode          패키지 코드 (null 허용)
     * @param packageName          패키지 이름 (null 허용)
     * @return 이용 방식
     * @throws IllegalArgumentException tenantId 가 없거나, 코드에 해당하는 패키지가 없거나, 이용 방식을 하나로
     *                                  정할 수 없거나, 월 정액을 다른 패키지와 함께 고른 경우
     */
    public static ConsultationPackageUsageType resolve(CommonCodeRepository commonCodeRepository,
            String tenantId, String packageCode, String packageName) {
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_TENANT_REQUIRED);
        }
        if (StringUtils.hasText(packageCode)) {
            return commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                            tenantId, ConsultationPackageCodeConstants.CODE_GROUP, packageCode.trim())
                    .filter(row -> !Boolean.TRUE.equals(row.getIsDeleted()))
                    .map(row -> ConsultationPackageExtraData.usageTypeOf(row.getExtraData()))
                    .orElseThrow(() -> new IllegalArgumentException(
                            MonthlySubscriptionMessages.MSG_PACKAGE_NOT_FOUND));
        }
        if (!StringUtils.hasText(packageName)) {
            return ConsultationPackageUsageType.SESSION_PASS;
        }
        // 방금 사용 중지된 월 정액도 회기권으로 새지 않도록 비활성 행까지 본다.
        List<CommonCode> packages = commonCodeRepository.findTenantCodesByGroupIncludingInactive(
                tenantId, ConsultationPackageCodeConstants.CODE_GROUP);
        Set<ConsultationPackageUsageType> exact = usageTypesByName(packages, packageName);
        if (exact.size() > 1) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_USAGE_TYPE_INVALID);
        }
        if (!exact.isEmpty()) {
            return exact.iterator().next();
        }
        boolean combinesMonthly = Arrays.stream(packageName.split(COMBINED_NAME_SEPARATOR_REGEX))
                .filter(StringUtils::hasText)
                .anyMatch(part -> usageTypesByName(packages, part)
                        .contains(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION));
        if (combinesMonthly) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_COMBINED_NOT_ALLOWED);
        }
        return ConsultationPackageUsageType.SESSION_PASS;
    }

    private static Set<ConsultationPackageUsageType> usageTypesByName(List<CommonCode> packages, String name) {
        String target = name.trim();
        return packages.stream()
                .filter(row -> isNamed(row, target))
                .map(row -> ConsultationPackageExtraData.usageTypeOf(row.getExtraData()))
                .collect(Collectors.toSet());
    }

    private static boolean isNamed(CommonCode row, String target) {
        return equalsTrimmed(row.getCodeValue(), target)
                || equalsTrimmed(row.getKoreanName(), target)
                || equalsTrimmed(row.getCodeLabel(), target);
    }

    private static boolean equalsTrimmed(String value, String target) {
        return value != null && value.trim().equals(target);
    }
}
