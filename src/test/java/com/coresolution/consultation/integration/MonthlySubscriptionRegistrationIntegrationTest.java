package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewResponse;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.MonthlySubscriptionPreviewService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

/**
 * 월 정액 등록 — 이어지는 기간의 기준일·요일, 기간이 겹치는 등록 거절, 동시 등록. 운영처럼 요청마다 트랜잭션이
 * 끝나도록 테스트 트랜잭션을 쓰지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("월 정액 등록 통합")
class MonthlySubscriptionRegistrationIntegrationTest {

    private static final String PACKAGE_CODE = "PACKAGE_010";
    private static final String SINGLE_SESSION_PACKAGE = "PACKAGE_001";
    private static final long MONTHLY_PAID = 400_000L;
    private static final long SINGLE_PRICE = 90_000L;
    private static final String OVERLAP_MESSAGE = "이미 같은 기간에 이용 중인 월 정액";
    private static final LocalDate JANUARY_31 = LocalDate.of(2099, 1, 31);
    private static final int MONDAY = 1;
    private static final int WEDNESDAY = 3;

    @Autowired private AdminService adminService;
    @Autowired private MonthlySubscriptionPreviewService previewService;
    @Autowired private UserRepository userRepository;
    @Autowired private CommonCodeRepository commonCodeRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private ScheduleRepository scheduleRepository;
    @MockBean private SalaryTaxRateLookupService salaryTaxRateLookupService;
    @MockBean private NotificationService notificationService;
    @MockBean private RefundAutoCancelNotificationService refundAutoCancelNotificationService;

    private String tenantId;
    private LocalDate today;
    private User consultant;
    private User client;

    @BeforeEach
    void setUp() {
        when(salaryTaxRateLookupService.getVatRate(anyString())).thenReturn(new BigDecimal("0.10"));
        tenantId = "monthly-rg-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        savePackage();
        saveSingleSessionPackage();
    }

    @AfterEach
    void tearDown() {
        scheduleRepository.deleteAll(scheduleRepository.findAllByTenantId(tenantId));
        mappingRepository.deleteAll(mappingRepository.findByTenantId(tenantId));
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("1/31 → 2/28 → 3/31 로 이어 등록하면 기준일 31일과 처음 고른 요일을 잇고, 미리보기도 같다")
    void consecutivePeriodsKeepAnchorDayAndWeekday() {
        ConsultantClientMapping january = register(JANUARY_31, WEDNESDAY);
        assertPlan(january, "2099-01-31", "2099-02-27", 31, WEDNESDAY);

        ConsultantClientMapping february = register(january.getUsagePeriodEnd().plusDays(1), null);
        assertPlan(february, "2099-02-28", "2099-03-30", 31, WEDNESDAY);

        ConsultantClientMapping march = register(february.getUsagePeriodEnd().plusDays(1), null);
        assertPlan(march, "2099-03-31", "2099-04-29", 31, WEDNESDAY);
    }

    @Test
    @DisplayName("이어지는 기간에도 고른 요일은 바꾸지 않고, 그다음 기간은 바꾼 요일을 잇는다")
    void requestedWeekdayWins() {
        ConsultantClientMapping first = register(JANUARY_31, WEDNESDAY);
        ConsultantClientMapping second = register(first.getUsagePeriodEnd().plusDays(1), MONDAY);
        ConsultantClientMapping third = register(second.getUsagePeriodEnd().plusDays(1), null);

        assertThat(second.getConsultationWeekday()).isEqualTo(MONDAY);
        assertThat(second.getUsagePeriodAnchorDay()).isEqualTo(31);
        assertThat(third.getConsultationWeekday()).isEqualTo(MONDAY);
    }

    @Test
    @DisplayName("하루라도 끊기거나 직전 기간이 취소됐거나 상담사가 다르면 새 시작일이 기준일이다")
    void interruptedPeriodStartsNewAnchor() {
        ConsultantClientMapping first = register(JANUARY_31, WEDNESDAY);
        LocalDate gapStart = first.getUsagePeriodEnd().plusDays(2);
        ConsultantClientMapping afterGap = register(gapStart, null);
        assertThat(afterGap.getUsagePeriodAnchorDay()).isEqualTo(gapStart.getDayOfMonth());
        assertThat(afterGap.getConsultationWeekday()).isEqualTo(gapStart.getDayOfWeek().getValue());

        mappingRepository.delete(afterGap);
        first.setStatus(MappingStatus.CANCELLED);
        first = mappingRepository.saveAndFlush(first);
        LocalDate nextStart = first.getUsagePeriodEnd().plusDays(1);
        ConsultantClientMapping afterCancelled = register(nextStart, null);
        assertThat(afterCancelled.getUsagePeriodAnchorDay()).isEqualTo(nextStart.getDayOfMonth());

        first.setStatus(MappingStatus.ACTIVE);
        mappingRepository.saveAndFlush(first);
        consultant = saveUser(UserRole.CONSULTANT);
        assertThat(register(nextStart, null).getUsagePeriodAnchorDay()).isEqualTo(nextStart.getDayOfMonth());
    }

    @ParameterizedTest
    @EnumSource(value = MappingStatus.class, names = {"PENDING_PAYMENT", "ACTIVE", "SUSPENDED"})
    @DisplayName("같은 상담사·내담자의 유효한 월 정액과 하루라도 겹치면 거절하고, 바로 다음 날부터는 등록된다")
    void overlappingPeriodIsRejected(MappingStatus status) {
        ConsultantClientMapping existing = register(JANUARY_31, null);
        existing.setStatus(status);
        mappingRepository.saveAndFlush(existing);

        assertOverlapRejected(existing.getUsagePeriodEnd());
        assertOverlapRejected(JANUARY_31.minusDays(20));
        register(existing.getUsagePeriodEnd().plusDays(1), null);

        assertThat(mappingRepository.findByTenantId(tenantId)).hasSize(2);
    }

    @Test
    @DisplayName("취소·환불·소멸 종료된 월 정액과 회기권, 다른 상담사의 월 정액은 겹쳐도 등록을 막지 않는다")
    void closedOrUnrelatedMappingsDoNotBlock() {
        ConsultantClientMapping cancelled = register(JANUARY_31, null);
        cancelled.setStatus(MappingStatus.CANCELLED);
        mappingRepository.saveAndFlush(cancelled);
        ConsultantClientMapping expired = register(JANUARY_31, null);
        expired.setStatus(MappingStatus.TERMINATED);
        expired.setExpiredSessions(0);
        mappingRepository.saveAndFlush(expired);
        ConsultantClientMapping refunded = register(JANUARY_31, null);
        refunded.setPaymentStatus(PaymentStatus.REFUNDED);
        mappingRepository.saveAndFlush(refunded);
        ConsultantClientMapping pass = register(JANUARY_31, null);
        pass.setUsageType(null);
        mappingRepository.saveAndFlush(pass);

        ConsultantClientMapping current = register(JANUARY_31, null);
        consultant = saveUser(UserRole.CONSULTANT);
        register(JANUARY_31, null);

        assertThat(current.getStatus()).isEqualTo(MappingStatus.PENDING_PAYMENT);
    }

    @Test
    @DisplayName("월 정액 잔여 전량 부분 환불 후 같은 기간에 다시 등록할 수 있다")
    void partialRefundAllowsOverlappingReRegistration() {
        ConsultantClientMapping refunded = savePaidMonthly(4, 2, JANUARY_31);
        adminService.partialRefundMapping(refunded.getId(), 2, "기간 겹침 해제");

        ConsultantClientMapping replacement = register(JANUARY_31, WEDNESDAY);
        assertThat(replacement.getStatus()).isEqualTo(MappingStatus.PENDING_PAYMENT);
        assertThat(reload(refunded).getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(reload(refunded).getTerminationReason())
                .isEqualTo(MonthlySubscriptionConstants.TERMINATION_REASON_REFUNDED);
        assertThat(mappingRepository.findByTenantId(tenantId)).hasSize(2);
    }

    @Test
    @DisplayName("환불액 0원인 월 정액 부분 환불 후에도 같은 기간에 다시 등록할 수 있다")
    void zeroAmountPartialRefundAllowsReRegistration() {
        ConsultantClientMapping overused = savePaidMonthly(6, 5, JANUARY_31);
        adminService.partialRefundMapping(overused.getId(), 1, "잔여 전량");

        register(JANUARY_31, WEDNESDAY);
        assertThat(reload(overused).getStatus()).isEqualTo(MappingStatus.CANCELLED);
        assertThat(mappingRepository.findByTenantId(tenantId)).hasSize(2);
    }

    @Test
    @DisplayName("회기를 모두 쓴 월 정액도 같은 기간에 새로 등록할 수 없다")
    void exhaustedMappingRejectsOverlappingRegistration() {
        ConsultantClientMapping exhausted = register(JANUARY_31, null);
        exhausted.setStatus(MappingStatus.SESSIONS_EXHAUSTED);
        mappingRepository.saveAndFlush(exhausted);

        assertOverlapRejected(JANUARY_31);
    }

    @Test
    @DisplayName("회기 소진 월 정액과 겹치지 않는 다음 기간은 등록할 수 있다")
    void exhaustedMappingAllowsNonOverlappingNextPeriod() {
        ConsultantClientMapping exhausted = register(JANUARY_31, null);
        exhausted.setStatus(MappingStatus.SESSIONS_EXHAUSTED);
        mappingRepository.saveAndFlush(exhausted);

        register(exhausted.getUsagePeriodEnd().plusDays(1), null);
        assertThat(mappingRepository.findByTenantId(tenantId)).hasSize(2);
    }

    @Test
    @DisplayName("대상 상담사에 겹치는 월 정액이 있으면 상담사 변경을 거절한다")
    void transferRejectsWhenTargetHasOverlappingMonthly() {
        ConsultantClientMapping onSource = register(JANUARY_31, null);
        onSource.setStatus(MappingStatus.ACTIVE);
        mappingRepository.saveAndFlush(onSource);
        User targetConsultant = saveUser(UserRole.CONSULTANT);
        registerOnConsultant(targetConsultant, JANUARY_31, null);

        ConsultantTransferRequest request = new ConsultantTransferRequest();
        request.setCurrentMappingId(onSource.getId());
        request.setNewConsultantId(targetConsultant.getId());
        request.setTransferReason("겹침 검증");

        assertThatThrownBy(() -> adminService.transferConsultant(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(OVERLAP_MESSAGE);
    }

    @Test
    @DisplayName("대상 상담사에 겹치지 않으면 월 정액 상담사 변경을 허용한다")
    void transferSucceedsWhenTargetHasNoOverlap() {
        ConsultantClientMapping onSource = register(JANUARY_31, null);
        onSource.setStatus(MappingStatus.ACTIVE);
        mappingRepository.saveAndFlush(onSource);
        User targetConsultant = saveUser(UserRole.CONSULTANT);

        ConsultantTransferRequest request = new ConsultantTransferRequest();
        request.setCurrentMappingId(onSource.getId());
        request.setNewConsultantId(targetConsultant.getId());
        request.setTransferReason("기간 분리");

        ConsultantClientMapping moved = adminService.transferConsultant(request);

        assertThat(moved.getConsultant().getId()).isEqualTo(targetConsultant.getId());
        assertThat(moved.getUsagePeriodEnd()).isEqualTo(onSource.getUsagePeriodEnd());
    }

    @Test
    @DisplayName("겹치는 월 정액이 동시에 등록되면 하나만 저장된다")
    void concurrentOverlappingRegistrationsKeepOne() throws Exception {
        List<Throwable> failures = registerConcurrently(JANUARY_31, JANUARY_31.plusDays(10));

        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).hasMessageContaining(OVERLAP_MESSAGE);
        assertThat(mappingRepository.findByTenantId(tenantId)).hasSize(1);
    }

    private List<Throwable> registerConcurrently(LocalDate... starts) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(starts.length);
        ExecutorService pool = Executors.newFixedThreadPool(starts.length);
        List<Throwable> failures = new ArrayList<>();
        try {
            List<Future<Throwable>> futures = new ArrayList<>();
            for (LocalDate start : starts) {
                futures.add(pool.submit(() -> {
                    TenantContextHolder.setTenantId(tenantId);
                    try {
                        barrier.await();
                        adminService.createMappingFromAdmin(request(start, null));
                        return null;
                    } catch (RuntimeException e) {
                        return e;
                    } finally {
                        TenantContextHolder.clear();
                    }
                }));
            }
            for (Future<Throwable> future : futures) {
                Throwable failure = future.get();
                if (failure != null) {
                    failures.add(failure);
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return failures;
    }

    private void assertOverlapRejected(LocalDate start) {
        assertThatThrownBy(() -> adminService.createMapping(request(start, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(OVERLAP_MESSAGE);
    }

    private static void assertPlan(
            ConsultantClientMapping mapping, String start, String end, int anchorDay, int weekday) {
        assertThat(mapping.getUsagePeriodStart()).isEqualTo(LocalDate.parse(start));
        assertThat(mapping.getUsagePeriodEnd()).isEqualTo(LocalDate.parse(end));
        assertThat(mapping.getUsagePeriodAnchorDay()).isEqualTo(anchorDay);
        assertThat(mapping.getConsultationWeekday()).isEqualTo(weekday);
    }

    /** 등록 직전 미리보기가 실제 등록 결과와 같은지도 함께 확인한다. */
    private ConsultantClientMapping registerOnConsultant(User targetConsultant, LocalDate start, Integer weekday) {
        MonthlySubscriptionPreviewResponse preview = previewService.preview(new MonthlySubscriptionPreviewRequest(
                PACKAGE_CODE, start, weekday, targetConsultant.getId(), client.getId()));
        ConsultantClientMappingCreateRequest dto = request(start, weekday);
        dto.setConsultantId(targetConsultant.getId());
        ConsultantClientMapping mapping = adminService.createMapping(dto);
        assertThat(preview).isEqualTo(new MonthlySubscriptionPreviewResponse(
                mapping.getUsagePeriodStart(), mapping.getUsagePeriodEnd(),
                mapping.getConsultationWeekday(), mapping.getTotalSessions(), false, null));
        return mapping;
    }

    private ConsultantClientMapping register(LocalDate start, Integer weekday) {
        MonthlySubscriptionPreviewResponse preview = previewService.preview(new MonthlySubscriptionPreviewRequest(
                PACKAGE_CODE, start, weekday, consultant.getId(), client.getId()));
        ConsultantClientMapping mapping = adminService.createMapping(request(start, weekday));
        assertThat(preview).isEqualTo(new MonthlySubscriptionPreviewResponse(
                mapping.getUsagePeriodStart(), mapping.getUsagePeriodEnd(),
                mapping.getConsultationWeekday(), mapping.getTotalSessions(), false, null));
        assertThat(mapping.getRefundSingleSessionCode()).isEqualTo(SINGLE_SESSION_PACKAGE);
        assertThat(mapping.getRefundSingleSessionPrice()).isEqualTo(SINGLE_PRICE);
        return mapping;
    }

    private ConsultantClientMappingCreateRequest request(LocalDate start, Integer weekday) {
        return ConsultantClientMappingCreateRequest.builder()
                .consultantId(consultant.getId())
                .clientId(client.getId())
                .packageCode(PACKAGE_CODE)
                .packageName("월 정액 상담")
                .packagePrice(1000L)
                .totalSessions(0)
                .remainingSessions(0)
                .paymentTiming(PaymentTimingConstants.ADVANCE)
                .usagePeriodStart(start)
                .consultationWeekday(weekday)
                .build();
    }

    private Schedule saveSchedule(ConsultantClientMapping mapping, LocalDate date) {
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

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private ConsultantClientMapping savePaidMonthly(int total, int used, LocalDate periodStart) {
        ConsultantClientMapping mapping = register(periodStart, WEDNESDAY);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentDate(today.minusDays(10).atTime(12, 0));
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(total - used);
        mapping.setPackagePrice(MONTHLY_PAID);
        mapping.setPaymentAmount(MONTHLY_PAID);
        return mappingRepository.saveAndFlush(mapping);
    }

    private void saveSingleSessionPackage() {
        CommonCode row = CommonCode.builder()
                .codeGroup(ConsultationPackageCodeConstants.CODE_GROUP)
                .codeValue(SINGLE_SESSION_PACKAGE)
                .codeLabel("단회기")
                .koreanName("단회기")
                .isActive(true)
                .sortOrder(2)
                .extraData("{\"sessions\":1,\"price\":" + SINGLE_PRICE + "}")
                .build();
        row.setTenantId(tenantId);
        row.setIsDeleted(false);
        row.setCreatedAt(LocalDateTime.now());
        commonCodeRepository.saveAndFlush(row);
    }

    private void savePackage() {
        CommonCode row = CommonCode.builder()
                .codeGroup(ConsultationPackageCodeConstants.CODE_GROUP)
                .codeValue(PACKAGE_CODE)
                .codeLabel("월 정액 상담")
                .koreanName("월 정액 상담")
                .isActive(true)
                .sortOrder(1)
                .extraData("{\"sessions\":4,\"price\":1000,\"usageType\":\"MONTHLY_SUBSCRIPTION\","
                        + "\"refundSingleSessionCode\":\"" + SINGLE_SESSION_PACKAGE + "\"}")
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
        user.setUserId("monthly-rg-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-rg-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
