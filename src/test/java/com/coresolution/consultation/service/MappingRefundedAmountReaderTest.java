package com.coresolution.consultation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import com.coresolution.consultation.constant.ClientEventIdempotencyKeys;
import com.coresolution.consultation.constant.ClientEventSource;
import com.coresolution.consultation.constant.ClientEventType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.ClientEvent;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionStatus;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionType;
import com.coresolution.consultation.repository.ClientEventRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.support.ConsultationDepositIncomeLedger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link MappingRefundedAmountReader} 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MappingRefundedAmountReader")
class MappingRefundedAmountReaderTest {

    private static final String TENANT = "tenant-a";
    private static final Long MAPPING_ID = 10L;
    private static final Long ADDON_ID = 11L;

    @Mock
    private ClientEventRepository clientEventRepository;
    @Mock
    private ConsultantClientMappingRepository mappingRepository;
    @Mock
    private FinancialTransactionRepository financialTransactionRepository;
    @InjectMocks
    private MappingRefundedAmountReader reader;

    private ConsultantClientMapping mapping;

    @BeforeEach
    void setUp() {
        mapping = new ConsultantClientMapping();
        mapping.setId(MAPPING_ID);
        mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED);
    }

    @Test
    @DisplayName("부분 환불 후 강제 종료하면 두 환불을 합하고 같은 종료 환불을 두 번 세지 않는다")
    void partialThenTermination_sumsOnce() {
        stubEvent(event(300_000L, ClientEventSource.API));

        assertThat(reader.read(TENANT, mapping, List.of(income(TransactionStatus.COMPLETED),
                partial(100_000L), full(300_000L)))).isEqualTo(400_000L);
    }

    @Test
    @DisplayName("취소·거부된 환불 전표는 빼고, 이벤트가 없어도 전표 합을 쓴다")
    void ledgerOnly_excludesCancelled() {
        FinancialTransaction cancelled = full(999_000L);
        cancelled.setStatus(TransactionStatus.CANCELLED);
        FinancialTransaction pending = full(200_000L);
        pending.setStatus(TransactionStatus.PENDING);

        assertThat(reader.read(TENANT, mapping, List.of(partial(50_000L), cancelled, pending)))
                .isEqualTo(250_000L);
    }

    @Test
    @DisplayName("미사용 전액 무효는 종료 이벤트 금액을 쓴다")
    void unusedVoid_usesEvent() {
        stubEvent(event(500_000L, ClientEventSource.API));

        assertThat(reader.read(TENANT, mapping, List.of(income(TransactionStatus.CANCELLED))))
                .isEqualTo(500_000L);
    }

    @Test
    @DisplayName("되돌린 수입 전표가 없는 종료 이벤트는 확정하지 않는다")
    void eventWithoutCancelledIncome_hidden() {
        stubEvent(event(500_000L, ClientEventSource.API));

        assertThat(reader.read(TENANT, mapping, List.of())).isNull();
    }

    @Test
    @DisplayName("저장 출처가 없거나 백필 이벤트뿐이면 notes 금액이 있어도 null")
    void noSource_hidden() {
        mapping.setNotes("환불 금액: 180,000원");
        stubEvent(event(500_000L, ClientEventSource.BACKFILLED));

        assertThat(reader.read(TENANT, mapping, List.of(income(TransactionStatus.CANCELLED)))).isNull();
    }

    @Test
    @DisplayName("병합 추가 패키지를 되돌린 종료는 이벤트 금액을 쓴다")
    void mergedAddonTermination_usesEvent() {
        stubReversedAddon();
        stubEvent(event(700_000L, ClientEventSource.API));

        assertThat(reader.read(TENANT, mapping, List.of(full(200_000L)))).isEqualTo(700_000L);
    }

    @Test
    @DisplayName("병합 추가 패키지를 되돌렸는데 이벤트나 부분 환불 몫을 확정할 수 없으면 null")
    void mergedAddonIncompleteLedger_hidden() {
        stubReversedAddon();
        assertThat(reader.read(TENANT, mapping, List.of(full(200_000L)))).isNull();

        stubEvent(event(200_000L, ClientEventSource.API));
        assertThat(reader.read(TENANT, mapping, List.of(partial(50_000L), full(200_000L)))).isNull();
    }

    @Test
    @DisplayName("환불 완료가 아니면 조회하지 않는다")
    void notRefunded_skips() {
        mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);

        assertThat(reader.read(TENANT, mapping, List.of(partial(50_000L)))).isNull();
        verifyNoInteractions(clientEventRepository, mappingRepository, financialTransactionRepository);
    }

    private void stubEvent(ClientEvent event) {
        when(clientEventRepository.findByTenantIdAndMappingIdAndEventTypeOrderByOccurredAtDescIdDesc(
                TENANT, MAPPING_ID, ClientEventType.PAYMENT_REFUNDED)).thenReturn(List.of(event));
    }

    private void stubReversedAddon() {
        User consultant = new User();
        User client = new User();
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        ConsultantClientMapping addon = new ConsultantClientMapping();
        addon.setId(ADDON_ID);
        addon.setNotes(AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_MERGED_MARKER
                + " targetActiveMappingId=" + MAPPING_ID);
        when(mappingRepository.findByTenantIdAndConsultantAndClient(TENANT, consultant, client))
                .thenReturn(List.of(mapping, addon));
        when(financialTransactionRepository.findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeInAndIsDeletedFalse(
                TENANT, ADDON_ID, ConsultationDepositIncomeLedger.MAPPING_SLOT_RELATED_ENTITY_TYPES))
                .thenReturn(List.of(income(TransactionStatus.CANCELLED)));
    }

    private static ClientEvent event(long amount, ClientEventSource source) {
        BigDecimal value = BigDecimal.valueOf(amount);
        return ClientEvent.builder()
                .tenantId(TENANT)
                .mappingId(MAPPING_ID)
                .eventType(ClientEventType.PAYMENT_REFUNDED)
                .source(source)
                .amount(value)
                .idempotencyKey(ClientEventIdempotencyKeys.forMappingAction(ClientEventType.PAYMENT_REFUNDED,
                        TENANT, MAPPING_ID, ClientEventIdempotencyKeys.paymentRefundedActionUnit(value, "사유")))
                .build();
    }

    private static FinancialTransaction income(TransactionStatus status) {
        FinancialTransaction tx = tx(TransactionType.INCOME, 500_000L,
                FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING, null);
        tx.setStatus(status);
        return tx;
    }

    private static FinancialTransaction partial(long amount) {
        return tx(TransactionType.EXPENSE, amount,
                FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_PARTIAL_REFUND,
                "CONSULTATION_PARTIAL_REFUND");
    }

    private static FinancialTransaction full(long amount) {
        return tx(TransactionType.EXPENSE, amount,
                FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_REFUND, "CONSULTATION_REFUND");
    }

    private static FinancialTransaction tx(TransactionType type, long amount, String related, String subcategory) {
        FinancialTransaction tx = new FinancialTransaction();
        tx.setTransactionType(type);
        tx.setAmount(BigDecimal.valueOf(amount));
        tx.setRelatedEntityType(related);
        tx.setSubcategory(subcategory);
        tx.setStatus(TransactionStatus.COMPLETED);
        return tx;
    }
}
