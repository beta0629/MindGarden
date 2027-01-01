package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.dto.PartialRefundPreviewResponse;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 회기권 부분 환불 미리보기 — calculateRefundableAmount + 기환불액 + 원래 총회기.
 *
 * @author CoreSolution
 * @since 2027-01-01
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AdminServiceImpl 회기권 부분 환불 미리보기")
class AdminServiceImplPartialRefundPreviewTest {

    private static final String TENANT_ID = "tenant-preview-" + UUID.randomUUID();
    private static final Long MAPPING_ID = 77L;

    @Mock
    private ConsultantClientMappingRepository mappingRepository;
    @Mock
    private FinancialTransactionRepository financialTransactionRepository;

    @InjectMocks
    private AdminServiceImpl adminService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("2회 10만원에서 1회 부분 환불 후 남은 1회 미리보기는 5만원")
    void preview_afterOnePartialOfTwoSessions_isHalf() {
        ConsultantClientMapping mapping = sessionPass(1, 1, 100_000L);
        mapping.setNotes(String.format(
                AdminServiceUserFacingMessages.NOTES_PARTIAL_REFUND_LINE_FMT,
                "2026-12-01 10:00", "일부 환불", 1, 50_000L, 1));
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(mapping));
        when(financialTransactionRepository
                .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeStartingWithAndIsDeletedFalse(
                        eq(TENANT_ID), eq(MAPPING_ID), anyString()))
                .thenReturn(List.of(partialExpense(50_000L)));

        PartialRefundPreviewResponse preview = adminService.previewPartialRefund(MAPPING_ID, 1);

        assertThat(preview.refundSessions()).isEqualTo(1);
        assertThat(preview.refundAmount()).isEqualTo(50_000L);
        // 결제액 100,000 ÷ 원래 총회기 2 → 회기당 단가 50,000 (줄어든 totalSessions=1로 나누면 안 됨)
        assertThat(preview.perSessionPrice()).isEqualTo(50_000L);
        assertThat(AdminServiceImpl.calculateRefundableAmount(100_000L, 1, 2, 1, 50_000L))
                .isEqualTo(50_000L);
    }

    @Test
    @DisplayName("월 정액은 월 정액 미리보기를 쓰라고 거절한다")
    void preview_rejectsMonthly() {
        ConsultantClientMapping mapping = sessionPass(2, 2, 100_000L);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        when(mappingRepository.findByTenantIdAndId(eq(TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(mapping));

        assertThatThrownBy(() -> adminService.previewPartialRefund(MAPPING_ID, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AdminServiceUserFacingMessages.MSG_PARTIAL_REFUND_PREVIEW_NOT_SESSION_PASS);
    }

    private static ConsultantClientMapping sessionPass(int remaining, int total, long packagePrice) {
        User consultant = new User();
        consultant.setId(1L);
        User client = new User();
        client.setId(2L);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(MAPPING_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setTenantId(TENANT_ID);
        mapping.setStatus(ConsultantClientMapping.MappingStatus.ACTIVE);
        mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
        mapping.setRemainingSessions(remaining);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(0);
        mapping.setPackagePrice(packagePrice);
        mapping.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        return mapping;
    }

    private static FinancialTransaction partialExpense(long amount) {
        FinancialTransaction ft = new FinancialTransaction();
        ft.setTransactionType(FinancialTransaction.TransactionType.EXPENSE);
        ft.setRelatedEntityId(MAPPING_ID);
        ft.setRelatedEntityType(
                FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_PARTIAL_REFUND);
        ft.setAmount(BigDecimal.valueOf(amount));
        ft.setStatus(FinancialTransaction.TransactionStatus.COMPLETED);
        ft.setIsDeleted(false);
        return ft;
    }
}
