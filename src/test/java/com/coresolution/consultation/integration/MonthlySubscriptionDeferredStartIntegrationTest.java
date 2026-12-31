package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.ConsultantClientMappingResponse;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewResponse;
import com.coresolution.consultation.dto.MonthlySubscriptionRefundPreviewResponse;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.ConsultationRecord;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionStatus;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionType;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.MonthlySubscriptionDeferredStartService;
import com.coresolution.consultation.service.MonthlySubscriptionExpiryService;
import com.coresolution.consultation.service.MonthlySubscriptionPreviewService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundPreviewService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.util.MonthlySubscriptionPlan;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 회기권이 남은 내담자의 월 정액 — 대기 배정, 회기권 우선 차감, 시작일 확정, 대기 중 환불.
 *
 * @author CoreSolution
 * @since 2026-12-31
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("회기권 소진 후 시작하는 월 정액 통합")
class MonthlySubscriptionDeferredStartIntegrationTest {

    private static final String PACKAGE_CODE = "PACKAGE_010";
    private static final String SINGLE_CODE = "PACKAGE_001";
    private static final long PAID = 400_000L;
    private static final long PASS_PAID = 180_000L;
    private static final int WEDNESDAY = 3;
    /** 월요일. */
    private static final LocalDate FIRST = LocalDate.of(2099, 3, 2);
    private static final LocalDate SECOND = LocalDate.of(2099, 3, 9);

    @Autowired private AdminService adminService;
    @Autowired private ScheduleService scheduleService;
    @Autowired private MonthlySubscriptionDeferredStartService deferredStartService;
    @Autowired private MonthlySubscriptionPreviewService previewService;
    @Autowired private MonthlySubscriptionRefundPreviewService refundPreviewService;
    @Autowired private MonthlySubscriptionExpiryService expiryService;
    @Autowired private UserRepository userRepository;
    @Autowired private CommonCodeRepository commonCodeRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private ScheduleRepository scheduleRepository;
    @Autowired private ConsultationRecordRepository consultationRecordRepository;
    @Autowired private FinancialTransactionRepository financialTransactionRepository;
    @MockBean private SalaryTaxRateLookupService salaryTaxRateLookupService;
    @MockBean private NotificationService notificationService;
    @MockBean private RefundAutoCancelNotificationService refundAutoCancelNotificationService;

    private String tenantId;
    private User consultant;
    private User client;

    @BeforeEach
    void setUp() {
        when(salaryTaxRateLookupService.getVatRate(anyString())).thenReturn(new BigDecimal("0.10"));
        tenantId = "monthly-df-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        savePackage(SINGLE_CODE, "단회기", "{\"sessions\":1,\"price\":90000}");
        savePackage(PACKAGE_CODE, "월 정액 상담", "{\"sessions\":4,\"price\":400000,"
                + "\"usageType\":\"MONTHLY_SUBSCRIPTION\",\"refundSingleSessionCode\":\"" + SINGLE_CODE + "\"}");
        pinClock(FIRST.minusDays(1).atTime(12, 0));
    }

    @AfterEach
    void tearDown() {
        deferredStartService.useClock(Clock.system(MonthlySubscriptionConstants.DEFERRED_START_ZONE));
        setScheduleClock(null);
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("잔여 2회 + 월 정액: 두 번은 회기권에서 차감하고, 두 번째 완료 다음 날 시작해 이후엔 월 정액에서 차감한다")
    void consumesSessionPassFirstThenStartsMonthly() {
        ConsultantClientMapping pass = savePass(consultant, 2);

        MonthlySubscriptionPreviewResponse preview = previewService.preview(new MonthlySubscriptionPreviewRequest(
                PACKAGE_CODE, null, null, consultant.getId(), client.getId()));
        assertThat(preview.deferredStart()).isTrue();
        assertThat(preview.remainingSessionPassSessions()).isEqualTo(2);
        assertThat(preview.usagePeriodStart()).isNull();

        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        assertDeferred(monthly);
        assertThat(ConsultantClientMappingResponse.fromEntity(reload(monthly)).getUsagePeriodDeferred()).isTrue();

        Schedule first = book(FIRST, null);
        Schedule second = book(SECOND, null);
        assertThat(first.getMappingId()).isEqualTo(pass.getId());
        assertThat(second.getMappingId()).isEqualTo(pass.getId());
        assertThat(reload(pass).getRemainingSessions()).isZero();
        assertDeferred(monthly);

        // 예약만으로 잔여가 0이 된 동안에는 월 정액으로 예약할 수 없다.
        assertThatThrownBy(() -> book(SECOND.plusDays(7), null))
                .hasMessage(MonthlySubscriptionMessages.MSG_DEFERRED_NOT_BOOKABLE);
        assertThatThrownBy(() -> book(SECOND.plusDays(7), monthly.getId()))
                .hasMessage(MonthlySubscriptionMessages.MSG_DEFERRED_NOT_BOOKABLE);

        complete(first);
        assertDeferred(monthly);
        complete(second);

        ConsultantClientMapping confirmed = reload(monthly);
        assertThat(confirmed.getUsagePeriodStart()).isEqualTo(LocalDate.of(2099, 3, 10));
        assertThat(confirmed.getUsagePeriodEnd()).isEqualTo(LocalDate.of(2099, 4, 9));
        assertThat(confirmed.getUsagePeriodAnchorDay()).isEqualTo(10);
        assertThat(confirmed.getConsultationWeekday()).isEqualTo(WEDNESDAY);
        assertThat(confirmed.getTotalSessions()).isEqualTo(5);
        assertThat(confirmed.getRemainingSessions()).isEqualTo(5);
        assertThat(confirmed.getStatus()).isEqualTo(MappingStatus.ACTIVE);

        Schedule third = book(LocalDate.of(2099, 3, 11), null);
        assertThat(third.getMappingId()).isEqualTo(monthly.getId());
        assertThat(reload(monthly).getRemainingSessions()).isEqualTo(4);
        assertThat(reload(pass).getUsedSessions()).isEqualTo(2);
    }

    @Test
    @DisplayName("앞선 상담을 나중에, 자정을 넘겨 완료해도 마지막 상담일 다음 날 시작한다")
    void outOfOrderCompletionUsesLastSessionDate() {
        savePass(consultant, 2);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        Schedule first = book(FIRST, null);
        Schedule second = book(SECOND, null);

        complete(second);
        assertDeferred(monthly);
        saveRecord(first);
        pinClock(SECOND.plusDays(1).atTime(0, 5));
        scheduleService.markCompletedAfterConsultationLogIfOpen(tenantId, first.getId());

        assertThat(reload(monthly).getUsagePeriodStart()).isEqualTo(SECOND.plusDays(1));
    }

    @Test
    @DisplayName("예약을 취소해 회기가 돌아오면 계속 대기한다")
    void cancelledBookingKeepsWaiting() {
        ConsultantClientMapping pass = savePass(consultant, 1);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        Schedule booked = book(FIRST, null);

        scheduleService.cancelSchedule(booked.getId(), "취소");

        assertThat(reload(pass).getRemainingSessions()).isEqualTo(1);
        assertDeferred(monthly);
    }

    @ParameterizedTest
    @CsvSource({"2099-03-05T23:59, 2099-03-06", "2099-03-06T00:01, 2099-03-07", "2099-03-31T23:59, 2099-04-01"})
    @DisplayName("회기권 환불로 잔여가 0이 되면 KST 기준 다음 날 시작한다 (자정 전후·월말)")
    void refundOfPassConfirmsNextKstDay(String nowKst, String expectedStart) {
        ConsultantClientMapping pass = savePass(consultant, 2);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        pinClock(LocalDateTime.parse(nowKst));

        adminService.partialRefundMapping(pass.getId(), 1, "일부 환불");
        assertDeferred(monthly);
        adminService.partialRefundMapping(pass.getId(), 1, "나머지 환불");

        assertConfirmed(monthly, LocalDate.parse(expectedStart));
    }

    @Test
    @DisplayName("회기권을 취소(종료 환불)하면 남은 예약과 관계없이 다음 날 시작한다")
    void terminationOfPassConfirms() {
        ConsultantClientMapping pass = savePass(consultant, 2);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        book(FIRST, null);
        pinClock(FIRST.minusDays(1).atTime(23, 59));

        adminService.terminateMapping(pass.getId(), "취소 요청");

        assertConfirmed(monthly, FIRST);
    }

    @Test
    @DisplayName("회기권 상태 종료·수동 차감으로 잔여가 없어져도 확정한다")
    void closeAndManualUseConfirm() {
        ConsultantClientMapping pass = savePass(consultant, 2);
        ConsultantClientMapping other = savePass(saveUser(UserRole.CONSULTANT), 1);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);

        adminService.closeMappingStatusOnly(pass.getId(), "종료", "admin");
        assertDeferred(monthly);
        adminService.useSession(other.getId());

        assertConfirmed(monthly, FIRST);
    }

    @Test
    @DisplayName("결제 전에 회기권이 끝나면 기간만 정하고 회기는 입금 때 채운다")
    void confirmedBeforeDepositIsChargedOnDeposit() {
        ConsultantClientMapping pass = savePass(consultant, 2);
        ConsultantClientMapping monthly = adminService.createMappingFromAdmin(request(null, WEDNESDAY));

        adminService.terminateMapping(pass.getId(), "취소 요청");
        assertThat(reload(monthly).getUsagePeriodStart()).isEqualTo(FIRST);
        assertThat(reload(monthly).getRemainingSessions()).isZero();

        pay(monthly);
        assertConfirmed(monthly, FIRST);
    }

    @Test
    @DisplayName("대기 중 환불은 사용 0회 기준 전액이고 재요청은 거절한다")
    void refundWhileDeferredIsFull() {
        ConsultantClientMapping pass = savePass(consultant, 2);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);

        MonthlySubscriptionRefundPreviewResponse preview = refundPreviewService.preview(monthly.getId());
        assertThat(preview.blockReason()).isNull();
        assertThat(preview.refundAmount()).isEqualTo(PAID);

        adminService.partialRefundMapping(monthly.getId(), preview.refundSessions(), "대기 중 환불");

        assertThat(expenseAmounts()).containsExactly(PAID);
        assertThat(reload(monthly).getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThatThrownBy(() -> adminService.partialRefundMapping(monthly.getId(), 1, "재요청"))
                .isInstanceOf(RuntimeException.class);
        assertThat(expenseAmounts()).containsExactly(PAID);

        adminService.terminateMapping(pass.getId(), "취소 요청");
        assertThat(reload(monthly).getUsagePeriodStart()).isNull();
        assertThat(reload(monthly).getStatus()).isEqualTo(MappingStatus.CANCELLED);
    }

    @Test
    @DisplayName("대기 중 전체 종료는 입금 수입을 취소해 전액 환불한다")
    void terminateWhileDeferredVoidsIncome() {
        savePass(consultant, 2);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        FinancialTransaction income = saveIncome(monthly);

        adminService.terminateMapping(monthly.getId(), "대기 중 취소");

        assertThat(financialTransactionRepository.findById(income.getId()).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.CANCELLED);
        assertThat(expenseAmounts()).isEmpty();
    }

    @Test
    @DisplayName("대기 중 상담사를 바꿔도 대기가 이어지고, 확정 뒤에도 한 묶음으로 전액 환불된다")
    void transferWhileDeferredKeepsFamily() {
        ConsultantClientMapping pass = savePass(consultant, 2);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        ConsultantTransferRequest transfer = new ConsultantTransferRequest();
        transfer.setCurrentMappingId(monthly.getId());
        transfer.setNewConsultantId(saveUser(UserRole.CONSULTANT).getId());
        transfer.setTransferReason("이동");
        ConsultantClientMapping moved = adminService.transferConsultant(transfer);
        assertDeferred(moved);

        adminService.terminateMapping(pass.getId(), "취소 요청");

        assertConfirmed(moved, FIRST);
        assertThat(reload(monthly).getUsagePeriodStart()).isEqualTo(FIRST);
        assertThat(refundPreviewService.preview(moved.getId()).refundAmount()).isEqualTo(PAID);
    }

    @Test
    @DisplayName("같은 상담사의 다른 월 정액과 겹치면 그 기간 다음 날로 미룬다")
    void shiftsAfterOverlappingMonthly() {
        ConsultantClientMapping current = registerPaid(FIRST, WEDNESDAY);
        ConsultantClientMapping pass = savePass(consultant, 2);
        ConsultantClientMapping monthly = pay(adminService.createMapping(request(null, WEDNESDAY)));

        adminService.terminateMapping(pass.getId(), "취소 요청");

        assertThat(reload(monthly).getUsagePeriodStart()).isEqualTo(current.getUsagePeriodEnd().plusDays(1));
    }

    @Test
    @DisplayName("요일이 없거나 대기 월 정액이 이미 있으면 거절하고, 동시 등록은 하나만 저장한다")
    void rejectsInvalidAndDuplicateDeferred() throws Exception {
        savePass(consultant, 2);
        assertThatThrownBy(() -> adminService.createMappingFromAdmin(request(null, null)))
                .hasMessage(MonthlySubscriptionMessages.MSG_DEFERRED_WEEKDAY_REQUIRED);

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Boolean>> results = new ArrayList<>();
        int saved = 0;
        try {
            for (int i = 0; i < 2; i++) {
                results.add(pool.submit(() -> {
                    TenantContextHolder.setTenantId(tenantId);
                    try {
                        barrier.await();
                        adminService.createMappingFromAdmin(request(null, WEDNESDAY));
                        return true;
                    } catch (IllegalArgumentException e) {
                        return false;
                    } finally {
                        TenantContextHolder.clear();
                    }
                }));
            }
            for (Future<Boolean> result : results) {
                saved += result.get() ? 1 : 0;
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(saved).isEqualTo(1);
        assertThatThrownBy(() -> adminService.createMapping(request(FIRST, WEDNESDAY)))
                .hasMessage(MonthlySubscriptionMessages.MSG_DEFERRED_ALREADY_EXISTS);
    }

    @Test
    @DisplayName("다른 경로로 회기권이 끝났으면 배치나 다음 예약에서 확정하고, 다시 불러도 그대로다")
    void reconcilesMissedConfirmation() {
        ConsultantClientMapping pass = savePass(consultant, 1);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        expiryService.expireForTenant(tenantId, FIRST);
        assertDeferred(monthly);

        pass.setUsedSessions(1);
        pass.setRemainingSessions(0);
        pass.setStatus(MappingStatus.SESSIONS_EXHAUSTED);
        pass.setEndDate(FIRST.atTime(10, 0));
        mappingRepository.saveAndFlush(pass);
        pinClock(SECOND.atTime(2, 0));

        expiryService.expireForTenant(tenantId, SECOND);
        assertConfirmed(monthly, FIRST.plusDays(1));
        assertThat(deferredStartService.reconcile(tenantId, client.getId())).isZero();
        assertConfirmed(monthly, FIRST.plusDays(1));
    }

    @Test
    @DisplayName("확정이 빠진 대기 월 정액은 다음 예약 때 확정되어 그 월 정액에서 차감한다")
    void bookingReconcilesMissedConfirmation() {
        ConsultantClientMapping pass = savePass(consultant, 1);
        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        pass.setStatus(MappingStatus.TERMINATED);
        pass.setTerminatedAt(FIRST.atTime(10, 0));
        mappingRepository.saveAndFlush(pass);
        pinClock(FIRST.plusDays(2).atTime(9, 0));

        assertThat(book(SECOND, null).getMappingId()).isEqualTo(monthly.getId());
        assertThat(reload(monthly).getUsagePeriodStart()).isEqualTo(FIRST.plusDays(1));
    }

    @Test
    @DisplayName("회기권이 없거나 소진·종료·타기관 연계뿐이면 기존처럼 고른 시작일로 배정한다")
    void withoutRemainingPassBehavesAsBefore() {
        ConsultantClientMapping exhausted = savePass(consultant, 1);
        exhausted.setUsedSessions(1);
        exhausted.setRemainingSessions(0);
        exhausted.setStatus(MappingStatus.SESSIONS_EXHAUSTED);
        mappingRepository.saveAndFlush(exhausted);
        ConsultantClientMapping closed = savePass(consultant, 3);
        closed.setStatus(MappingStatus.TERMINATED);
        mappingRepository.saveAndFlush(closed);
        ConsultantClientMapping institution = savePass(saveUser(UserRole.CONSULTANT), 3);
        institution.setPaymentTiming(PaymentTimingConstants.INSTITUTION_LINK);
        mappingRepository.saveAndFlush(institution);

        MonthlySubscriptionPlan plan = MonthlySubscriptionPlan.of(FIRST, null);
        assertThat(previewService.preview(new MonthlySubscriptionPreviewRequest(
                PACKAGE_CODE, FIRST, null, consultant.getId(), client.getId())))
                .isEqualTo(new MonthlySubscriptionPreviewResponse(FIRST, plan.periodEnd(), 1, plan.totalSessions()));
        assertThatThrownBy(() -> adminService.createMappingFromAdmin(request(null, WEDNESDAY)))
                .hasMessage(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);

        ConsultantClientMapping monthly = registerPaid(FIRST, null);
        assertThat(monthly.getUsagePeriodStart()).isEqualTo(FIRST);
        assertThat(monthly.getTotalSessions()).isEqualTo(plan.totalSessions());
        assertThat(ConsultantClientMappingResponse.fromEntity(monthly).getUsagePeriodDeferred()).isNull();
        assertThat(book(FIRST, null).getMappingId()).isEqualTo(monthly.getId());
    }

    @Test
    @DisplayName("다른 테넌트·다른 내담자의 회기권은 세지 않고, 다른 테넌트에서는 확정할 수 없다")
    void isolatedByTenantAndClient() {
        ConsultantClientMapping pass = savePass(consultant, 2);
        String otherTenant = tenantId + "-x";

        assertThat(deferredStartService.remainingSessionPassSessions(otherTenant, client.getId())).isZero();
        assertThat(deferredStartService.remainingSessionPassSessions(tenantId, saveUser(UserRole.CLIENT).getId()))
                .isZero();

        ConsultantClientMapping monthly = registerPaid(null, WEDNESDAY);
        pass.setStatus(MappingStatus.TERMINATED);
        mappingRepository.saveAndFlush(pass);
        assertThat(deferredStartService.reconcile(otherTenant, client.getId())).isZero();
        assertDeferred(monthly);
    }

    private void pinClock(LocalDateTime kst) {
        Instant instant = kst.atZone(MonthlySubscriptionConstants.DEFERRED_START_ZONE).toInstant();
        // 서버 시계가 UTC 여도 KST 날짜로 판단하는지 함께 본다.
        deferredStartService.useClock(Clock.fixed(instant, ZoneOffset.UTC));
        setScheduleClock(Clock.fixed(instant, MonthlySubscriptionConstants.DEFERRED_START_ZONE));
    }

    private void setScheduleClock(Clock clock) {
        Object target = AopTestUtils.getUltimateTargetObject(scheduleService);
        ReflectionTestUtils.setField(target, "sessionStartClock", clock);
    }

    private void assertDeferred(ConsultantClientMapping mapping) {
        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.isUsagePeriodDeferred()).isTrue();
        assertThat(reloaded.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(reloaded.getUsedSessions()).isZero();
    }

    private void assertConfirmed(ConsultantClientMapping mapping, LocalDate start) {
        MonthlySubscriptionPlan plan = MonthlySubscriptionPlan.of(start, WEDNESDAY);
        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.getUsagePeriodStart()).isEqualTo(start);
        assertThat(reloaded.getUsagePeriodEnd()).isEqualTo(plan.periodEnd());
        assertThat(reloaded.getConsultationWeekday()).isEqualTo(WEDNESDAY);
        assertThat(reloaded.getTotalSessions()).isEqualTo(plan.totalSessions());
        assertThat(reloaded.getRemainingSessions()).isEqualTo(plan.totalSessions());
    }

    private ConsultantClientMapping registerPaid(LocalDate start, Integer weekday) {
        return pay(adminService.createMappingFromAdmin(request(start, weekday)));
    }

    private ConsultantClientMapping pay(ConsultantClientMapping created) {
        ConsultantClientMapping mapping = reload(created);
        // 입금 전표 없이 회기 처리만 거친 뒤 결제 금액을 채운다.
        mapping.setPackagePrice(0L);
        mapping.setPaymentStatus(PaymentStatus.CONFIRMED);
        mappingRepository.saveAndFlush(mapping);
        adminService.confirmDeposit(mapping.getId(), "IT-DEPOSIT");
        adminService.approveMapping(mapping.getId(), "it-admin");
        ConsultantClientMapping approved = reload(mapping);
        approved.setPackagePrice(PAID);
        approved.setPaymentAmount(PAID);
        approved.setPaymentMethod("CARD");
        approved.setPaymentDate(LocalDateTime.now());
        return mappingRepository.saveAndFlush(approved);
    }

    private ConsultantClientMappingCreateRequest request(LocalDate start, Integer weekday) {
        return ConsultantClientMappingCreateRequest.builder()
                .consultantId(consultant.getId())
                .clientId(client.getId())
                .packageCode(PACKAGE_CODE)
                .packageName("월 정액 상담")
                .packagePrice(PAID)
                .totalSessions(0)
                .remainingSessions(0)
                .paymentTiming(PaymentTimingConstants.ADVANCE)
                .usagePeriodStart(start)
                .consultationWeekday(weekday)
                .build();
    }

    private Schedule book(LocalDate date, Long mappingId) {
        return scheduleService.createConsultantSchedule(consultant.getId(), client.getId(), date,
                LocalTime.of(10, 0), LocalTime.of(10, 50), "상담", "", "INDIVIDUAL", null, false, mappingId);
    }

    private void complete(Schedule schedule) {
        saveRecord(schedule);
        pinClock(schedule.getDate().atTime(11, 0));
        scheduleService.completeSchedule(schedule.getId());
        assertThat(scheduleRepository.findByTenantIdAndId(tenantId, schedule.getId()).orElseThrow().getStatus())
                .isEqualTo(ScheduleStatus.COMPLETED);
    }

    private void saveRecord(Schedule schedule) {
        ConsultationRecord record = new ConsultationRecord();
        record.setTenantId(tenantId);
        record.setConsultationId(schedule.getId());
        record.setClientId(client.getId());
        record.setConsultantId(consultant.getId());
        record.setSessionDate(schedule.getDate());
        record.setSessionNumber(1);
        record.setIsDeleted(false);
        consultationRecordRepository.saveAndFlush(record);
    }

    private ConsultantClientMapping savePass(User owner, int sessions) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(owner);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentTiming(PaymentTimingConstants.ADVANCE);
        mapping.setPaymentDate(LocalDateTime.now());
        mapping.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        mapping.setTotalSessions(sessions);
        mapping.setUsedSessions(0);
        mapping.setRemainingSessions(sessions);
        mapping.setPackageName("회기권");
        mapping.setPackagePrice(PASS_PAID);
        mapping.setPaymentAmount(PASS_PAID);
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private List<Long> expenseAmounts() {
        return financialTransactionRepository.findAll().stream()
                .filter(tx -> tenantId.equals(tx.getTenantId()))
                .filter(tx -> tx.getTransactionType() == TransactionType.EXPENSE)
                .map(tx -> tx.getAmount().longValue())
                .toList();
    }

    private FinancialTransaction saveIncome(ConsultantClientMapping mapping) {
        BigDecimal amount = BigDecimal.valueOf(PAID);
        FinancialTransaction tx = FinancialTransaction.builder()
                .transactionType(TransactionType.INCOME)
                .category("CONSULTATION")
                .amount(amount)
                .description("월 정액 입금")
                .transactionDate(LocalDate.now())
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

    private void savePackage(String code, String name, String extraData) {
        CommonCode row = CommonCode.builder()
                .codeGroup(ConsultationPackageCodeConstants.CODE_GROUP)
                .codeValue(code)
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
        user.setUserId("monthly-df-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-df-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
