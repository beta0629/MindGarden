package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.MappingStatusConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.MappingRefundedAmountReader;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

/**
 * 회기권 partial-refund 잔여 전량/일부 환불 후 status·paymentStatus·환불액 reader·completedPayments 집계.
 *
 * @author CoreSolution
 * @since 2027-01-01
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("회기권 부분 환불 — 잔여 전량 CANCELLED+REFUNDED / 일부 APPROVED")
class SessionPassPartialRefundStatusIntegrationTest {

    private static final long PACKAGE_PRICE = 100_000L;

    @Autowired private AdminService adminService;
    @Autowired private MappingRefundedAmountReader mappingRefundedAmountReader;
    @Autowired private UserRepository userRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private FinancialTransactionRepository financialTransactionRepository;

    @MockBean private SalaryTaxRateLookupService salaryTaxRateLookupService;
    @MockBean private NotificationService notificationService;
    @MockBean private RefundAutoCancelNotificationService refundAutoCancelNotificationService;

    private String tenantId;
    private User consultant;
    private User client;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        when(salaryTaxRateLookupService.getVatRate(anyString())).thenReturn(new BigDecimal("0.10"));
        when(salaryTaxRateLookupService.getWithholdingNationalRate(anyString())).thenReturn(new BigDecimal("0.03"));
        when(salaryTaxRateLookupService.getWithholdingLocalRate(anyString())).thenReturn(new BigDecimal("0.003"));
        tenantId = "sp-rf-" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("① 회기권 잔여 전량 환불 → CANCELLED + REFUNDED")
    void fullRemainingRefund_setsCancelledAndRefunded() {
        ConsultantClientMapping mapping = savePass(10, 0);

        adminService.partialRefundMapping(mapping.getId(), 10, "전액 환불");

        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.getRemainingSessions()).isZero();
        assertThat(reloaded.getStatus()).isEqualTo(MappingStatus.CANCELLED);
        assertThat(reloaded.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(reloaded.getTerminationReason())
                .isEqualTo(MappingStatusConstants.TERMINATION_REASON_PARTIAL_REFUND_EXHAUSTED);
        assertThat(reloaded.getTerminatedAt()).isNotNull();
    }

    @Test
    @DisplayName("② 회기권 일부 환불(잔여>0) → paymentStatus APPROVED 유지")
    void partialRemainingRefund_keepsApproved() {
        ConsultantClientMapping mapping = savePass(10, 0);

        adminService.partialRefundMapping(mapping.getId(), 3, "일부 환불");

        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.getRemainingSessions()).isEqualTo(7);
        assertThat(reloaded.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(reloaded.getPaymentStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    @DisplayName("③ 전액 환불 후 MappingRefundedAmountReader 가 환불액을 반환한다")
    void fullRemainingRefund_readerReturnsRefundAmount() {
        ConsultantClientMapping mapping = savePass(10, 0);

        adminService.partialRefundMapping(mapping.getId(), 10, "전액 환불");

        ConsultantClientMapping reloaded = reload(mapping);
        List<FinancialTransaction> txs = mappingLedger(reloaded);
        Long refunded = mappingRefundedAmountReader.read(tenantId, reloaded, txs);
        assertThat(refunded).isNotNull();
        assertThat(refunded).isEqualTo(PACKAGE_PRICE);
    }

    @Test
    @DisplayName("④ 전액 환불 후 completedPayments(APPROVED 건수)에 포함되지 않는다")
    void fullRemainingRefund_excludedFromCompletedPaymentsCount() {
        ConsultantClientMapping mapping = savePass(10, 0);
        assertThat(mappingRepository.countByTenantIdAndPaymentStatus(tenantId, PaymentStatus.APPROVED))
                .isEqualTo(1);

        adminService.partialRefundMapping(mapping.getId(), 10, "전액 환불");

        // FinancialTransactionServiceImpl#getPaymentFinancialData completedPayments SSOT
        assertThat(mappingRepository.countByTenantIdAndPaymentStatus(tenantId, PaymentStatus.APPROVED))
                .isZero();
        assertThat(mappingRepository.countByTenantIdAndPaymentStatus(tenantId, PaymentStatus.REFUNDED))
                .isEqualTo(1);
        assertThat(reload(mapping).getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    private List<FinancialTransaction> mappingLedger(ConsultantClientMapping mapping) {
        return financialTransactionRepository.findByTenantId(tenantId).stream()
                .filter(t -> mapping.getId().equals(t.getRelatedEntityId()))
                .filter(t -> t.getRelatedEntityType() != null && t.getRelatedEntityType()
                        .startsWith(FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING))
                .toList();
    }

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private ConsultantClientMapping savePass(int total, int used) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentDate(today.minusDays(3).atTime(12, 0));
        mapping.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(total - used);
        mapping.setPackageName("회기권 환불 상태 검증");
        mapping.setPackagePrice(PACKAGE_PRICE);
        mapping.setPaymentAmount(PACKAGE_PRICE);
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private User saveUser(UserRole role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setTenantId(tenantId);
        user.setUserId("sp-rf-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("sp-rf-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
