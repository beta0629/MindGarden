package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionRefundPreviewResponse;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionStatus;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionType;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.AmountManagementService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundPreviewService;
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
 * 월 정액 환불액과 환불 전표 — 실제 원장 저장까지 확인한다. 회기권의 비례 환불·15일 제한이 그대로인지도 본다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("월 정액 환불 통합")
class MonthlySubscriptionRefundIntegrationTest {

    private static final long PAID = 400_000L;
    private static final long SINGLE_PRICE = 90_000L;
    private static final int DAYS_AFTER_COOLING_OFF = 20;

    @Autowired private AdminService adminService;
    @Autowired private AmountManagementService amountManagementService;
    @Autowired private MonthlySubscriptionRefundPreviewService refundPreviewService;
    @Autowired private UserRepository userRepository;
    @Autowired private CommonCodeRepository commonCodeRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private ScheduleRepository scheduleRepository;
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
        tenantId = "monthly-rf-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        savePackage("PACKAGE_001", "단회기", "{\"sessions\":1,\"price\":" + SINGLE_PRICE + "}");
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("400,000원·1회 사용·1회 90,000원이면 310,000원을 환불한다")
    void refunds310000AfterOneUsedSession() {
        ConsultantClientMapping mapping = saveMonthly(4, 1, today.minusDays(25), today.plusDays(10));

        adminService.partialRefundMapping(mapping.getId(), 3, "개인 사정");

        assertThat(expenseAmounts()).containsExactly(310_000L);
    }

    @Test
    @DisplayName("400,000원·2회 사용·1회 90,000원이면 결제 20일 뒤에도 220,000원을 환불하고 재요청은 거절한다")
    void refundsPaidMinusUsedAtSinglePrice() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(25), today);

        adminService.partialRefundMapping(mapping.getId(), 2, "개인 사정");

        assertThat(expenseAmounts()).containsExactly(220_000L);
        ConsultantClientMapping refunded = reload(mapping);
        assertThat(refunded.getRemainingSessions()).isZero();
        assertThat(refunded.getUsedSessions()).isEqualTo(2);
        assertThat(refunded.getStatus()).isEqualTo(MappingStatus.CANCELLED);
        assertThat(refunded.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(refunded.getTerminationReason())
                .isEqualTo(MonthlySubscriptionConstants.TERMINATION_REASON_REFUNDED);
        assertThatThrownBy(() -> adminService.partialRefundMapping(mapping.getId(), 1, "재요청"))
                .isInstanceOf(com.coresolution.consultation.exception.MappingAlreadyProcessedException.class)
                .hasMessage(com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_REFUNDED);
        assertThat(expenseAmounts()).containsExactly(220_000L);
    }

    @Test
    @DisplayName("전체 종료도 같은 금액을 환불한다")
    void terminateUsesSameAmount() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(25), today.plusDays(3));

        adminService.terminateMapping(mapping.getId(), "개인 사정");

        assertThat(expenseAmounts()).containsExactly(220_000L);
        assertThat(reload(mapping).getStatus()).isEqualTo(MappingStatus.CANCELLED);
    }

    @Test
    @DisplayName("사용분이 결제 금액을 넘으면 환불액은 0원이고 전표를 만들지 않는다")
    void overusedSubscriptionRefundsNothing() {
        ConsultantClientMapping partial = saveMonthly(6, 5, today.minusDays(25), today.plusDays(3));
        ConsultantClientMapping whole = saveMonthly(6, 5, today.minusDays(25), today.plusDays(3));

        adminService.partialRefundMapping(partial.getId(), 1, "개인 사정");
        adminService.terminateMapping(whole.getId(), "개인 사정");

        assertThat(expenseAmounts()).isEmpty();
        ConsultantClientMapping partialReloaded = reload(partial);
        assertThat(partialReloaded.getRemainingSessions()).isZero();
        assertThat(partialReloaded.getStatus()).isEqualTo(MappingStatus.CANCELLED);
        assertThat(partialReloaded.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(partialReloaded.getTerminationReason())
                .isEqualTo(MonthlySubscriptionConstants.TERMINATION_REASON_REFUNDED);
        assertThat(reload(whole).getStatus()).isEqualTo(MappingStatus.CANCELLED);
    }

    @Test
    @DisplayName("이용 기간이 끝나면 부분 환불·종료를 모두 거절하고 아무것도 바꾸지 않는다")
    void rejectsAfterPeriodEnd() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(30), today.minusDays(1));

        assertThatThrownBy(() -> adminService.partialRefundMapping(mapping.getId(), 2, "개인 사정"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_PERIOD_ENDED);
        assertThatThrownBy(() -> adminService.terminateMapping(mapping.getId(), "개인 사정"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_PERIOD_ENDED);

        assertUnchanged(mapping, 2);
    }

    @Test
    @DisplayName("이용 시작 전 미사용이면 입금 수입을 취소해 전액 환불한다")
    void unusedBeforeStartCancelsIncome() {
        ConsultantClientMapping mapping = saveMonthly(4, 0, today.plusDays(5), today.plusDays(34));
        FinancialTransaction income = saveIncome(mapping);

        adminService.terminateMapping(mapping.getId(), "시작 전 취소");

        assertThat(financialTransactionRepository.findById(income.getId()).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.CANCELLED);
        assertThat(expenseAmounts()).isEmpty();
    }

    @Test
    @DisplayName("일부 회기만 환불하거나 오늘 이후 예약이 남아 있으면 거절한다")
    void rejectsPartialCountAndOpenBookings() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));

        assertThatThrownBy(() -> adminService.partialRefundMapping(mapping.getId(), 1, "개인 사정"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(String.format(MonthlySubscriptionMessages.MSG_REFUND_ALL_REMAINING_ONLY_FMT, 2));

        saveBooking(mapping, today.plusDays(2));
        String openBooking = String.format(MonthlySubscriptionMessages.MSG_REFUND_OPEN_BOOKING_EXISTS_FMT, 1);
        assertThatThrownBy(() -> adminService.partialRefundMapping(mapping.getId(), 2, "개인 사정"))
                .hasMessage(openBooking);
        assertThatThrownBy(() -> adminService.terminateMapping(mapping.getId(), "개인 사정"))
                .hasMessage(openBooking);

        assertUnchanged(mapping, 2);
    }

    @Test
    @DisplayName("매핑 스냅샷이 있으면 테넌트에 다른 1회기 가격이 있어도 같은 환불액이다")
    void refundUsesMappingSnapshotDespiteOtherSinglePackages() {
        savePackage("PACKAGE_002", "단회기 할인", "{\"sessions\":1,\"price\":70000}");
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));

        adminService.partialRefundMapping(mapping.getId(), 2, "개인 사정");

        assertThat(expenseAmounts()).containsExactly(220_000L);
    }

    @Test
    @DisplayName("매핑에 환불 기준 가격 스냅샷이 없으면 환불하지 않고 안내한다")
    void rejectsWhenRefundSnapshotMissing() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        mapping.setRefundSingleSessionPrice(null);
        mapping.setRefundSingleSessionCode(null);
        mappingRepository.saveAndFlush(mapping);

        assertThatThrownBy(() -> adminService.partialRefundMapping(mapping.getId(), 2, "개인 사정"))
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE);

        assertUnchanged(mapping, 2);
    }

    @Test
    @DisplayName("스냅샷 없는 매핑은 상품에 지정된 기준의 현재 가격으로 미리보고, 확정 시 스냅샷을 남긴다")
    void missingSnapshotUsesProductBasisAndPersistsOnConfirm() {
        savePackage("PACKAGE_010", "월 정액 상담",
                "{\"sessions\":4,\"price\":400000,\"usageType\":\"MONTHLY_SUBSCRIPTION\","
                        + "\"refundSingleSessionCode\":\"PACKAGE_001\"}");
        ConsultantClientMapping mapping = saveMonthly(4, 1, today.minusDays(10), today.plusDays(15));
        mapping.setPackageName("월 정액 상담");
        mapping.setRefundSingleSessionPrice(null);
        mapping.setRefundSingleSessionCode(null);
        mappingRepository.saveAndFlush(mapping);

        assertThat(refundPreviewService.preview(mapping.getId()))
                .isEqualTo(new MonthlySubscriptionRefundPreviewResponse(3, 310_000L, null));
        ConsultantClientMapping afterPreview = reload(mapping);
        assertThat(afterPreview.getRefundSingleSessionPrice()).isNull();

        adminService.partialRefundMapping(mapping.getId(), 3, "개인 사정");
        ConsultantClientMapping afterConfirm = reload(mapping);
        assertThat(afterConfirm.getRefundSingleSessionCode()).isEqualTo("PACKAGE_001");
        assertThat(afterConfirm.getRefundSingleSessionPrice()).isEqualTo(SINGLE_PRICE);
        assertThat(expenseAmounts()).containsExactly(310_000L);
    }

    @Test
    @DisplayName("스냅샷이 없고 상품에 환불 기준이 없으면 지정 안내로 거절한다")
    void missingSnapshotWithoutProductBasisRejected() {
        savePackage("PACKAGE_010", "월 정액 상담",
                "{\"sessions\":4,\"price\":400000,\"usageType\":\"MONTHLY_SUBSCRIPTION\"}");
        ConsultantClientMapping mapping = saveMonthly(4, 1, today.minusDays(10), today.plusDays(15));
        mapping.setPackageName("월 정액 상담");
        mapping.setRefundSingleSessionPrice(null);
        mapping.setRefundSingleSessionCode(null);
        mappingRepository.saveAndFlush(mapping);

        assertThat(refundPreviewService.preview(mapping.getId()).blockReason())
                .isEqualTo(MonthlySubscriptionMessages.MSG_REFUND_BASIS_SNAPSHOT_ON_MAPPING_MISSING);
        assertUnchanged(mapping, 3);
    }

    @Test
    @DisplayName("스냅샷이 없고 같은 이름의 월 정액 상품이 둘이면 거절한다")
    void missingSnapshotDuplicatePackageNameRejected() {
        savePackage("PACKAGE_010", "월 정액 상담",
                "{\"sessions\":4,\"price\":400000,\"usageType\":\"MONTHLY_SUBSCRIPTION\","
                        + "\"refundSingleSessionCode\":\"PACKAGE_001\"}");
        savePackage("PACKAGE_011", "월 정액 상담",
                "{\"sessions\":4,\"price\":400000,\"usageType\":\"MONTHLY_SUBSCRIPTION\","
                        + "\"refundSingleSessionCode\":\"PACKAGE_001\"}");
        ConsultantClientMapping mapping = saveMonthly(4, 1, today.minusDays(10), today.plusDays(15));
        mapping.setPackageName("월 정액 상담");
        mapping.setRefundSingleSessionPrice(null);
        mapping.setRefundSingleSessionCode(null);
        mappingRepository.saveAndFlush(mapping);

        assertThat(refundPreviewService.preview(mapping.getId()).blockReason())
                .isEqualTo(MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE);
    }

    @Test
    @DisplayName("스냅샷이 있는 매핑은 상품 가격이 바뀌어도 스냅샷을 쓴다")
    void snapshotIgnoresLaterProductPriceChange() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        CommonCode single = commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                tenantId, ConsultationPackageCodeConstants.CODE_GROUP, "PACKAGE_001").orElseThrow();
        single.setExtraData("{\"sessions\":1,\"price\":120000}");
        commonCodeRepository.saveAndFlush(single);

        assertThat(refundPreviewService.preview(mapping.getId()))
                .isEqualTo(new MonthlySubscriptionRefundPreviewResponse(2, 220_000L, null));
        adminService.partialRefundMapping(mapping.getId(), 2, "개인 사정");
        assertThat(expenseAmounts()).containsExactly(220_000L);
    }

    @Test
    @DisplayName("상담사를 바꾼 뒤 환불해도 이전 상담사에게 쓴 회기를 뺀다")
    void transferredSubscriptionKeepsUsedSessions() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        ConsultantClientMapping moved = transfer(mapping);
        assertThat(moved.getUsedSessions()).isZero();

        adminService.terminateMapping(moved.getId(), "개인 사정");

        assertThat(expenseAmounts()).containsExactly(220_000L);
    }

    @Test
    @DisplayName("상담사 변경 연결은 메모가 지워져도 유지되고, 이전 매핑의 예약이 남아 있으면 환불하지 않는다")
    void transferLinkDoesNotDependOnNotes() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        Schedule open = saveBooking(mapping, today.plusDays(2));
        ConsultantClientMapping moved = transfer(mapping);
        moved.setNotes(null);
        mappingRepository.saveAndFlush(moved);

        assertThatThrownBy(() -> adminService.terminateMapping(moved.getId(), "개인 사정"))
                .hasMessage(String.format(MonthlySubscriptionMessages.MSG_REFUND_OPEN_BOOKING_EXISTS_FMT, 1));
        open.setStatus(ScheduleStatus.COMPLETED);
        scheduleRepository.saveAndFlush(open);
        adminService.terminateMapping(moved.getId(), "개인 사정");

        assertThat(expenseAmounts()).containsExactly(220_000L);
    }

    @Test
    @DisplayName("상담사를 삭제하며 옮긴 월 정액도 사용 회기를 한 번만 뺀다")
    void deletedConsultantTransferCountsUsedSessionsOnce() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));

        ConsultantClientMapping moved = deleteConsultantAndFindMoved(mapping);

        assertThat(moved.getTransferredFromMappingId()).isEqualTo(mapping.getId());
        assertThat(moved.getTotalSessions()).isEqualTo(2);
        assertThat(moved.getUsedSessions()).isZero();
        assertThat(moved.getRemainingSessions()).isEqualTo(2);
        adminService.terminateMapping(moved.getId(), "개인 사정");
        assertThat(expenseAmounts()).containsExactly(220_000L);
    }

    @Test
    @DisplayName("부분 환불로 종료된 월 정액은 재종료·재환불할 수 없고 전표는 한 번만 남는다")
    void refundBeforeTransferIsNotPaidTwice() {
        ConsultantClientMapping mapping = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        adminService.partialRefundMapping(mapping.getId(), 2, "개인 사정");

        assertThatThrownBy(() -> adminService.terminateMapping(mapping.getId(), "정리"))
                .isInstanceOf(com.coresolution.consultation.exception.MappingAlreadyProcessedException.class);
        assertThatThrownBy(() -> adminService.partialRefundMapping(mapping.getId(), 1, "재시도"))
                .isInstanceOf(com.coresolution.consultation.exception.MappingAlreadyProcessedException.class)
                .hasMessage(com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_REFUNDED);
        assertThat(expenseAmounts()).containsExactly(220_000L);
    }

    @Test
    @DisplayName("미사용 월 정액을 다른 상담사로 옮긴 뒤 종료하면 전액을 환불 전표로 남긴다")
    void unusedTransferredSubscriptionRefundsByExpense() {
        ConsultantClientMapping mapping = saveMonthly(4, 0, today.plusDays(5), today.plusDays(34));
        FinancialTransaction income = saveIncome(mapping);

        adminService.terminateMapping(transfer(mapping).getId(), "시작 전 취소");

        assertThat(expenseAmounts()).containsExactly(PAID);
        assertThat(financialTransactionRepository.findById(income.getId()).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.COMPLETED);
    }

    @Test
    @DisplayName("환불 미리보기는 실제 환불·종료 금액과 같다")
    void previewMatchesActualRefund() {
        ConsultantClientMapping partial = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        ConsultantClientMapping whole = saveMonthly(4, 1, today.minusDays(10), today.plusDays(15));

        assertThat(refundPreviewService.preview(partial.getId()))
                .isEqualTo(new MonthlySubscriptionRefundPreviewResponse(2, 220_000L, null));
        assertThat(refundPreviewService.preview(whole.getId()))
                .isEqualTo(new MonthlySubscriptionRefundPreviewResponse(3, 310_000L, null));
        assertThat(expenseAmounts()).isEmpty();
        adminService.partialRefundMapping(partial.getId(), 2, "개인 사정");
        adminService.terminateMapping(whole.getId(), "개인 사정");

        assertThat(expenseAmounts()).containsExactlyInAnyOrder(220_000L, 310_000L);
    }

    @Test
    @DisplayName("환불할 수 없으면 미리보기가 환불과 같은 사유를 보여 주고, 회기권은 미리보기를 거절한다")
    void previewShowsBlockReason() {
        ConsultantClientMapping ended = saveMonthly(4, 2, today.minusDays(30), today.minusDays(1));
        assertThat(refundPreviewService.preview(ended.getId())).isEqualTo(
                new MonthlySubscriptionRefundPreviewResponse(
                        2, null, MonthlySubscriptionMessages.MSG_REFUND_PERIOD_ENDED));

        savePackage("PACKAGE_002", "단회기 할인", "{\"sessions\":1,\"price\":70000}");
        ConsultantClientMapping withSnapshot = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        assertThat(refundPreviewService.preview(withSnapshot.getId()))
                .isEqualTo(new MonthlySubscriptionRefundPreviewResponse(2, 220_000L, null));
        ConsultantClientMapping missingSnapshot = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        missingSnapshot.setRefundSingleSessionPrice(null);
        missingSnapshot.setRefundSingleSessionCode(null);
        mappingRepository.saveAndFlush(missingSnapshot);
        assertThat(refundPreviewService.preview(missingSnapshot.getId()).blockReason())
                .isEqualTo(MonthlySubscriptionMessages.MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE);

        ConsultantClientMapping pass = saveMapping(null, 10, 3, PAID, today.minusDays(10));
        assertThatThrownBy(() -> refundPreviewService.preview(pass.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_REFUND_PREVIEW_NOT_MONTHLY);
    }

    @Test
    @DisplayName("회기권은 기존처럼 회기 비례로 환불하고 결제 15일이 지나면 거절한다")
    void sessionPassKeepsProratedRefundAndCoolingOff() {
        ConsultantClientMapping recent = saveMapping(null, 10, 3, PAID, today.minusDays(10));
        ConsultantClientMapping old = saveMapping(null, 10, 3, PAID, today.minusDays(DAYS_AFTER_COOLING_OFF));

        adminService.partialRefundMapping(recent.getId(), 2, "개인 사정");
        assertThatThrownBy(() -> adminService.partialRefundMapping(old.getId(), 2, "개인 사정"))
                .hasMessageContaining("청약 철회 기간이 초과되었습니다");

        assertThat(expenseAmounts()).containsExactly(PAID * 2 / 10);
        assertThat(reload(recent).getRemainingSessions()).isEqualTo(5);
        assertThat(reload(old).getRemainingSessions()).isEqualTo(7);
    }

    @Test
    @DisplayName("상세 환불 금액은 실제 환불 경로가 저장한 금액을 보여 주고, 저장값이 없으면 비운다")
    void amountInfoShowsStoredRefundedAmount() {
        ConsultantClientMapping partial = saveMonthly(4, 2, today.minusDays(10), today.plusDays(15));
        ConsultantClientMapping whole = saveMonthly(4, 1, today.minusDays(10), today.plusDays(15));
        ConsultantClientMapping unused = saveMonthly(4, 0, today.plusDays(5), today.plusDays(34));
        ConsultantClientMapping overused = saveMonthly(6, 5, today.minusDays(25), today.plusDays(3));
        ConsultantClientMapping pass = saveMapping(null, 10, 3, PAID, today.minusDays(10));
        saveIncome(unused);
        assertThat(storedRefund(partial)).isNull();

        adminService.partialRefundMapping(partial.getId(), 2, "개인 사정");
        adminService.terminateMapping(whole.getId(), "개인 사정");
        adminService.terminateMapping(unused.getId(), "시작 전 취소");
        adminService.terminateMapping(overused.getId(), "개인 사정");
        adminService.partialRefundMapping(pass.getId(), 2, "개인 사정");
        adminService.terminateMapping(pass.getId(), "개인 사정");

        assertThat(storedRefund(partial)).isEqualTo(220_000L);
        assertThat(storedRefund(whole)).isEqualTo(310_000L);
        assertThat(storedRefund(unused)).isEqualTo(PAID);
        assertThat(storedRefund(overused)).isNull();
        assertThat(storedRefund(pass)).isEqualTo(PAID * 7 / 10);
    }

    private Object storedRefund(ConsultantClientMapping mapping) {
        return amountManagementService.getIntegratedAmountInfo(mapping.getId()).get("refundedAmount");
    }

    private ConsultantClientMapping transfer(ConsultantClientMapping mapping) {
        ConsultantTransferRequest request = new ConsultantTransferRequest();
        request.setCurrentMappingId(mapping.getId());
        request.setNewConsultantId(saveUser(UserRole.CONSULTANT).getId());
        request.setTransferReason("상담사 휴직");
        return adminService.transferConsultant(request);
    }

    private ConsultantClientMapping deleteConsultantAndFindMoved(ConsultantClientMapping mapping) {
        User target = saveUser(UserRole.CONSULTANT);
        adminService.deleteConsultantWithTransfer(consultant.getId(), target.getId(), "퇴사");
        assertThat(reload(mapping).getStatus()).isEqualTo(MappingStatus.TERMINATED);
        return mappingRepository.findByTenantId(tenantId).stream()
                .filter(m -> target.getId().equals(m.getConsultant().getId()))
                .findFirst().orElseThrow();
    }

    private void assertUnchanged(ConsultantClientMapping mapping, int remaining) {
        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(reloaded.getRemainingSessions()).isEqualTo(remaining);
        assertThat(expenseAmounts()).isEmpty();
    }

    private List<Long> expenseAmounts() {
        return financialTransactionRepository.findAll().stream()
                .filter(tx -> tenantId.equals(tx.getTenantId()))
                .filter(tx -> tx.getTransactionType() == TransactionType.EXPENSE)
                .map(tx -> tx.getAmount().longValue())
                .toList();
    }

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private ConsultantClientMapping saveMonthly(int total, int used, LocalDate start, LocalDate end) {
        ConsultantClientMapping mapping = saveMapping(
                ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, total, used, PAID,
                today.minusDays(DAYS_AFTER_COOLING_OFF));
        mapping.setUsagePeriodStart(start);
        mapping.setUsagePeriodEnd(end);
        mapping.setRefundSingleSessionCode("PACKAGE_001");
        mapping.setRefundSingleSessionPrice(SINGLE_PRICE);
        return mappingRepository.saveAndFlush(mapping);
    }

    private ConsultantClientMapping saveMapping(ConsultationPackageUsageType usageType, int total, int used,
            long paid, LocalDate paymentDate) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentDate(paymentDate.atTime(12, 0));
        mapping.setUsageType(usageType);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(total - used);
        mapping.setPackageName("환불 검증");
        mapping.setPackagePrice(paid);
        mapping.setPaymentAmount(paid);
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private Schedule saveBooking(ConsultantClientMapping mapping, LocalDate date) {
        Schedule schedule = new Schedule();
        schedule.setTenantId(tenantId);
        schedule.setConsultantId(consultant.getId());
        schedule.setClientId(client.getId());
        schedule.setMappingId(mapping.getId());
        schedule.setDate(date);
        schedule.setStartTime(LocalTime.of(10, 0));
        schedule.setEndTime(LocalTime.of(10, 50));
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setScheduleType("CONSULTATION");
        schedule.setTitle("월 정액");
        schedule.setIsDeleted(false);
        return scheduleRepository.saveAndFlush(schedule);
    }

    private FinancialTransaction saveIncome(ConsultantClientMapping mapping) {
        BigDecimal amount = BigDecimal.valueOf(PAID);
        FinancialTransaction tx = FinancialTransaction.builder()
                .transactionType(TransactionType.INCOME)
                .category("CONSULTATION")
                .amount(amount)
                .description("월 정액 입금")
                .transactionDate(today)
                .taxIncluded(false)
                .taxAmount(BigDecimal.ZERO)
                .withholdingTaxAmount(BigDecimal.ZERO)
                .amountBeforeTax(amount)
                .cardMerchantFeeAmount(BigDecimal.ZERO)
                .status(TransactionStatus.COMPLETED)
                .relatedEntityId(mapping.getId())
                .relatedEntityType(FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING)
                .build();
        tx.setTenantId(tenantId);
        tx.setIsDeleted(false);
        return financialTransactionRepository.saveAndFlush(tx);
    }

    private void savePackage(String codeValue, String name, String extraData) {
        CommonCode row = CommonCode.builder()
                .codeGroup(ConsultationPackageCodeConstants.CODE_GROUP)
                .codeValue(codeValue)
                .codeLabel(name)
                .koreanName(name)
                .isActive(true)
                .sortOrder(1)
                .extraData(extraData)
                .build();
        row.setTenantId(tenantId);
        row.setIsDeleted(false);
        row.setCreatedAt(LocalDateTime.now());
        commonCodeRepository.saveAndFlush(row);
    }

    private User saveUser(UserRole role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setTenantId(tenantId);
        user.setUserId("monthly-rf-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-rf-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
