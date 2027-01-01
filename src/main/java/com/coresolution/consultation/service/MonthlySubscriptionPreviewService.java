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
import org.springframework.beans.factory.annotation.Autowired;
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

    /** 회기권 소진 후 시작 여부. 기존 생성자를 유지하려고 필드 주입한다. */
    @Autowired(required = false)
    private MonthlySubscriptionDeferredStartService deferredStartService;

    /**
     * 현재 테넌트의 월 정액 패키지로 배정할 때의 이용 기간과 회기 수.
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
        if (deferredStartService != null && request.getClientId() != null) {
            int remaining = deferredStartService.remainingSessionPassSessions(tenantId, request.getClientId());
            if (remaining > 0) {
                return MonthlySubscriptionPreviewResponse.deferred(request.getConsultationWeekday(), remaining);
            }
        }
        return MonthlySubscriptionPreviewResponse.from(MonthlySubscriptionPlanResolver.resolve(
                mappingRepository, tenantId, request.getConsultantId(), request.getClientId(),
                request.getUsagePeriodStart(), request.getConsultationWeekday()));
    }
}
