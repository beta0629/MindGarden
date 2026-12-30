package com.coresolution.consultation.service;

import java.util.List;

import com.coresolution.consultation.constant.ClientEventIdempotencyKeys;
import com.coresolution.consultation.constant.ClientEventSource;
import com.coresolution.consultation.constant.ClientEventType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.entity.ClientEvent;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.repository.ClientEventRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.support.ConsultationDepositIncomeLedger;
import com.coresolution.consultation.util.MappingPartialRefundLedger;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 환불 완료 배정에 저장된 누적 환불액을 읽는다. 표시 전용이며 환불액을 다시 계산하지 않는다.
 *
 * <p>출처는 환불 EXPENSE 전표와, 강제 종료 때 남긴 배정 단위 PAYMENT_REFUNDED 이벤트다.
 * 이벤트는 전표가 생기지 않는 미사용 전액 무효와 병합 추가 패키지 몫까지 담는다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-30
 */
@Service
@RequiredArgsConstructor
public class MappingRefundedAmountReader {

    private final ClientEventRepository clientEventRepository;
    private final ConsultantClientMappingRepository mappingRepository;
    private final FinancialTransactionRepository financialTransactionRepository;

    /**
     * 이 배정에서 환불된 금액의 합.
     *
     * @param tenantId     테넌트 ID
     * @param mapping      배정
     * @param transactions 배정에 연결된 재무 거래
     * @return 누적 환불액. 환불 완료가 아니거나 저장된 값으로 확정할 수 없으면 null
     */
    @Transactional(readOnly = true)
    public Long read(String tenantId, ConsultantClientMapping mapping, List<FinancialTransaction> transactions) {
        if (mapping.getPaymentStatus() != ConsultantClientMapping.PaymentStatus.REFUNDED) {
            return null;
        }
        long partial = 0L;
        long full = 0L;
        for (FinancialTransaction tx : transactions) {
            if (!isActiveRefundExpense(tx)) {
                continue;
            }
            long amount = tx.getAmount().longValue();
            if (isPartialRefund(tx)) {
                partial += amount;
            } else {
                full += amount;
            }
        }
        long termination = terminationEventAmount(tenantId, mapping.getId());
        boolean addonReversed = hasReversedMergedAddon(tenantId, mapping);
        if (addonReversed && (partial > 0L || termination <= 0L)) {
            // 추가 패키지 몫은 수입 취소로만 남아 전표 합이 실제보다 작을 수 있다.
            return null;
        }
        if (termination > 0L && full <= 0L && !addonReversed && !hasCancelledIncome(transactions)) {
            // 되돌린 수입 전표가 없는 종료(입금 확인 전 등)는 환불로 확정하지 않는다.
            return null;
        }
        long total = partial + Math.max(full, termination);
        return total > 0L ? total : null;
    }

    private long terminationEventAmount(String tenantId, Long mappingId) {
        String keyPrefix = ClientEventIdempotencyKeys.forMapping(
                ClientEventType.PAYMENT_REFUNDED, tenantId, mappingId) + ":";
        List<ClientEvent> events = clientEventRepository
                .findByTenantIdAndMappingIdAndEventTypeOrderByOccurredAtDescIdDesc(
                        tenantId, mappingId, ClientEventType.PAYMENT_REFUNDED);
        return events.stream()
                .filter(event -> event.getSource() != ClientEventSource.BACKFILLED)
                .filter(event -> event.getPaymentId() == null)
                .filter(event -> event.getIdempotencyKey() != null && event.getIdempotencyKey().startsWith(keyPrefix))
                .filter(event -> event.getAmount() != null)
                .mapToLong(event -> event.getAmount().longValue())
                .findFirst()
                .orElse(0L);
    }

    private boolean hasReversedMergedAddon(String tenantId, ConsultantClientMapping mapping) {
        if (mapping.isMonthlySubscription() || mapping.getConsultant() == null || mapping.getClient() == null) {
            return false;
        }
        List<ConsultantClientMapping> pair = mappingRepository.findByTenantIdAndConsultantAndClient(
                tenantId, mapping.getConsultant(), mapping.getClient());
        return ConsultationDepositIncomeLedger.mappingIdsWhoseIncomeIsReversedOnTermination(mapping, pair)
                .stream()
                .filter(id -> !id.equals(mapping.getId()))
                .anyMatch(id -> hasCancelledIncome(financialTransactionRepository
                        .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeInAndIsDeletedFalse(
                                tenantId, id, ConsultationDepositIncomeLedger.MAPPING_SLOT_RELATED_ENTITY_TYPES)));
    }

    private static boolean hasCancelledIncome(List<FinancialTransaction> transactions) {
        return transactions.stream().anyMatch(tx ->
                tx.getTransactionType() == FinancialTransaction.TransactionType.INCOME
                        && tx.getStatus() == FinancialTransaction.TransactionStatus.CANCELLED);
    }

    private static boolean isActiveRefundExpense(FinancialTransaction tx) {
        if (tx == null || Boolean.TRUE.equals(tx.getIsDeleted())
                || tx.getTransactionType() != FinancialTransaction.TransactionType.EXPENSE
                || tx.getStatus() == FinancialTransaction.TransactionStatus.CANCELLED
                || tx.getStatus() == FinancialTransaction.TransactionStatus.REJECTED
                || tx.getAmount() == null || tx.getAmount().signum() <= 0) {
            return false;
        }
        return FinancialTransactionConstants.isRefundSubcategory(tx.getSubcategory())
                || MappingPartialRefundLedger.isPartialRefundRelatedEntityType(tx.getRelatedEntityType())
                || FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_REFUND
                        .equals(tx.getRelatedEntityType());
    }

    private static boolean isPartialRefund(FinancialTransaction tx) {
        return MappingPartialRefundLedger.isPartialRefundRelatedEntityType(tx.getRelatedEntityType())
                || FinancialTransactionConstants.isPartialRefundSubcategory(tx.getSubcategory());
    }
}
