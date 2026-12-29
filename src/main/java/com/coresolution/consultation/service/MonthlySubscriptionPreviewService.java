package com.coresolution.consultation.service;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewResponse;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.service.support.ConsultationPackageUsageTypeResolver;
import com.coresolution.consultation.util.MonthlySubscriptionPlan;
import com.coresolution.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 월 정액 배정 전 종료일·회기 수 미리보기. 저장하지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Service
@RequiredArgsConstructor
public class MonthlySubscriptionPreviewService {

    private final CommonCodeRepository commonCodeRepository;

    /**
     * 현재 테넌트의 월 정액 패키지로 배정할 때의 이용 기간과 회기 수.
     *
     * @param request 패키지 코드·이용 시작일·상담 요일
     * @return 계산 결과
     * @throws IllegalArgumentException 이 테넌트에 없는 패키지이거나 월 정액이 아니거나 입력이 올바르지 않은 경우
     */
    @Transactional(readOnly = true)
    public MonthlySubscriptionPreviewResponse preview(MonthlySubscriptionPreviewRequest request) {
        ConsultationPackageUsageType usageType = ConsultationPackageUsageTypeResolver.resolve(
                commonCodeRepository, TenantContextHolder.getRequiredTenantId(), request.getPackageCode(), null);
        if (usageType != ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PREVIEW_PACKAGE_REQUIRED);
        }
        return MonthlySubscriptionPreviewResponse.from(MonthlySubscriptionPlan.of(
                request.getUsagePeriodStart(), request.getConsultationWeekday()));
    }
}
