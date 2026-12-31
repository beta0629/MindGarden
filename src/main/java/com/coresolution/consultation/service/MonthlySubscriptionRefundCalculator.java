package com.coresolution.consultation.service;

import java.time.LocalDate;
import java.util.List;

import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.support.MonthlySubscriptionTransferFamily;
import com.coresolution.consultation.util.MappingPartialRefundLedger;
import com.coresolution.consultation.util.MappingSessionCountInvariant;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 월 정액 환불액: {@code 결제 금액 - 사용 회기 × 1회 상담 금액 - 이미 환불한 금액}, 최소 0원.
 *
 * <p>회기권의 비례 환불과 결제 후 15일 제한은 적용하지 않는다. 대신 이용 기간이 끝나면 환불할 수 없다. 상담사를
 * 바꿨으면 이전 매핑의 예약·사용 회기·환불액까지 합쳐 계산한다.</p>
 *
 * <p>미리보기는 거절 사유를 예외로 받아 화면에 보여 주므로, 이 예외가 바깥 트랜잭션을 롤백 상태로 만들지 않게 한다.
 * 실제 환불은 예외를 그대로 던져 바깥에서 롤백한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Service
@RequiredArgsConstructor
public class MonthlySubscriptionRefundCalculator {

    private final ConsultantClientMappingRepository mappingRepository;
    private final ScheduleRepository scheduleRepository;
    private final FinancialTransactionRepository financialTransactionRepository;
    private final MonthlySubscriptionRefundBasisService refundBasisService;

    /**
     * 환불할 수 있는 상태인지 확인한다. 이용 시작 전·회기권 소진 대기 중에도 환불할 수 있다.
     *
     * <p>예약은 등록할 때 사용 회기로 차감된다. 오늘 이후 예약이 남아 있으면 받지 않은 상담까지 사용분으로 계산되므로
     * 먼저 정리하게 한다. 시작일이 아직 없는 대기 월 정액은 이용 기간 종료 검사를 하지 않는다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param mapping  월 정액 매핑
     * @throws IllegalStateException 이용 기간이 끝났거나 오늘 이후 예약이 남은 경우
     */
    @Transactional(readOnly = true, noRollbackFor = IllegalStateException.class)
    public void requireRefundable(String tenantId, ConsultantClientMapping mapping) {
        LocalDate today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        if (!mapping.isUsagePeriodDeferred()) {
            if (mapping.getUsagePeriodEnd() == null || today.isAfter(mapping.getUsagePeriodEnd())) {
                throw new IllegalStateException(MonthlySubscriptionMessages.MSG_REFUND_PERIOD_ENDED);
            }
        }
        long openBookings = scheduleRepository.countByMappingIdsAndStatusesFrom(
                tenantId, MonthlySubscriptionTransferFamily.idsOf(mappingRepository, tenantId, mapping),
                ScheduleStatus.occupyingStatusesForProvisionalMapping(), today);
        if (openBookings > 0) {
            throw new IllegalStateException(String.format(
                    MonthlySubscriptionMessages.MSG_REFUND_OPEN_BOOKING_EXISTS_FMT, openBookings));
        }
    }

    /**
     * 환불액을 계산한다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping  월 정액 매핑
     * @return 환불액 (0 이상, 결제 금액 이하)
     * @throws IllegalArgumentException 사용 회기가 있는데 1회 상담 금액을 정할 수 없는 경우
     */
    @Transactional(readOnly = true, noRollbackFor = IllegalArgumentException.class)
    public long calculate(String tenantId, ConsultantClientMapping mapping) {
        List<ConsultantClientMapping> family =
                MonthlySubscriptionTransferFamily.of(mappingRepository, tenantId, mapping);
        long used = family.stream().mapToLong(m -> MappingSessionCountInvariant.nullToZero(m.getUsedSessions())).sum();
        long usedValue = used > 0
                ? Math.multiplyExact(used, refundBasisService.requireRefundSingleSessionPriceFromMapping(mapping))
                : 0L;
        long alreadyRefunded = family.stream().mapToLong(m -> refundedAmountOf(tenantId, m.getId())).sum();
        return Math.max(0L, paidAmountOf(mapping) - usedValue - alreadyRefunded);
    }

    private long refundedAmountOf(String tenantId, Long mappingId) {
        return MappingPartialRefundLedger.sumActivePartialRefundAmount(financialTransactionRepository
                .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeStartingWithAndIsDeletedFalse(
                        tenantId, mappingId,
                        FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_PARTIAL_REFUND),
                null);
    }

    private static long paidAmountOf(ConsultantClientMapping mapping) {
        Long paid = mapping.getPaymentAmount() != null && mapping.getPaymentAmount() > 0
                ? mapping.getPaymentAmount()
                : mapping.getPackagePrice();
        return paid == null ? 0L : paid;
    }
}
