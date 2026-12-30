package com.coresolution.consultation.service;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.dto.MonthlySubscriptionRefundPreviewResponse;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.core.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 월 정액 환불 전 환불액 미리보기. 저장하지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Service
@RequiredArgsConstructor
public class MonthlySubscriptionRefundPreviewService {

    private final ConsultantClientMappingRepository mappingRepository;
    private final MonthlySubscriptionRefundCalculator refundCalculator;

    /**
     * 지금 환불하거나 종료할 때의 환불액. 환불할 수 없으면 사유를 담는다.
     *
     * @param mappingId 매핑 ID
     * @return 미리보기
     * @throws EntityNotFoundException  현재 테넌트에 없는 매핑인 경우
     * @throws IllegalArgumentException 월 정액이 아닌 매핑인 경우
     */
    @Transactional(readOnly = true)
    public MonthlySubscriptionRefundPreviewResponse preview(Long mappingId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new EntityNotFoundException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        if (!mapping.isMonthlySubscription()) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_REFUND_PREVIEW_NOT_MONTHLY);
        }
        try {
            refundCalculator.requireRefundable(tenantId, mapping);
            return new MonthlySubscriptionRefundPreviewResponse(
                    mapping.getRemainingSessions(), refundCalculator.calculate(tenantId, mapping), null);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return new MonthlySubscriptionRefundPreviewResponse(mapping.getRemainingSessions(), null, e.getMessage());
        }
    }
}
