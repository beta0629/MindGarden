package com.coresolution.consultation.service;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewResponse;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.support.ConsultationPackageUsageTypeResolver;
import com.coresolution.consultation.service.support.MonthlySubscriptionPlanResolver;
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
    private final ConsultantClientMappingRepository mappingRepository;
    private final MonthlySubscriptionDeferredStartService deferredStartService;

    /**
     * 현재 테넌트의 월 정액 패키지로 배정할 때의 이용 기간과 회기 수.
     *
     * <p>같은 내담자에게 회기권 잔여가 있으면 시작일 없이 대기 미리보기를 반환한다.</p>
     *
     * @param request 패키지 코드·이용 시작일·상담 요일·상담사·내담자
     * @return 계산 결과
     * @throws IllegalArgumentException 이 테넌트에 없는 패키지이거나 월 정액이 아니거나 입력이 올바르지 않은 경우
     */
    @Transactional(readOnly = true)
    public MonthlySubscriptionPreviewResponse preview(MonthlySubscriptionPreviewRequest request) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ConsultationPackageUsageType usageType = ConsultationPackageUsageTypeResolver.resolve(
                commonCodeRepository, tenantId, request.getPackageCode(), null);
        if (usageType != ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PREVIEW_PACKAGE_REQUIRED);
        }
        if (request.getClientId() != null
                && deferredStartService.shouldDeferPeriodStart(tenantId, request.getClientId())) {
            int remaining = deferredStartService.sumActiveSessionPassRemaining(tenantId, request.getClientId());
            return MonthlySubscriptionPreviewResponse.deferred(request.getConsultationWeekday(), remaining);
        }
        if (request.getUsagePeriodStart() == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        }
        return MonthlySubscriptionPreviewResponse.from(MonthlySubscriptionPlanResolver.resolve(
                mappingRepository, tenantId, request.getConsultantId(), request.getClientId(),
                request.getUsagePeriodStart(), request.getConsultationWeekday()));
    }
}
