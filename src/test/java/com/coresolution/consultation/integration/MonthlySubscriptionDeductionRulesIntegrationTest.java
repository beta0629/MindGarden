package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.SessionRecoveryAlert;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.SessionRecoveryAlertRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.scheduler.SessionDeductionRecoveryBatch;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.consultation.service.ScheduleService;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 이미 있는 일정에 월 정액 회기를 나중에 차감하는 경로(당일 결제, 누락 보정, 예약 확정)도 예약과 같은 규칙을 따르는지.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("월 정액 사후 차감 규칙 통합")
class MonthlySubscriptionDeductionRulesIntegrationTest {

    private static final int TOTAL_SESSIONS = 4;
    private static final long PRICE = 320_000L;

    @Autowired private AdminService adminService;
    @Autowired private ScheduleService scheduleService;
    @Autowired private SessionDeductionRecoveryBatch recoveryBatch;
    @Autowired private SessionRecoveryAlertRepository alertRepository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private ScheduleRepository scheduleRepository;
    @MockBean private SalaryTaxRateLookupService salaryTaxRateLookupService;

    private String tenantId;
    private User consultant;
    private User client;
    /** 이용 기간 첫날(월요일). 기간은 4주. */
    private LocalDate monday;
    private LocalDate periodEnd;

    @BeforeEach
    void setUp() {
        when(salaryTaxRateLookupService.getVatRate(anyString())).thenReturn(new BigDecimal("0.10"));
        tenantId = "monthly-dd-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        monday = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL)
                .with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        periodEnd = monday.plusWeeks(4).minusDays(1);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.setTenantId(tenantId);
        scheduleRepository.deleteAll(scheduleRepository.findAllByTenantId(tenantId));
        mappingRepository.deleteAll(mappingRepository.findByTenantId(tenantId));
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("당일 결제에 이용 기간 밖 일정을 지정하면 결제까지 되돌린다")
    void sameDayCheckoutRejectsScheduleOutsidePeriod() {
        ConsultantClientMapping mapping = saveMonthly(MappingStatus.PENDING_PAYMENT);
        Schedule outside = saveSchedule(periodEnd.plusDays(1), null);

        assertCheckoutRejected(mapping, outside, MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
    }

    @Test
    @DisplayName("당일 결제에 이미 예약이 있는 주의 다른 일정을 지정하면 결제까지 되돌린다")
    void sameDayCheckoutRejectsSecondScheduleInWeek() {
        ConsultantClientMapping mapping = saveMonthly(MappingStatus.PENDING_PAYMENT);
        Schedule tentative = saveSchedule(monday, mapping.getId());
        tentative.setStatus(ScheduleStatus.TENTATIVE_PENDING_PAYMENT);
        tentative.setSessionSequence(1);
        scheduleRepository.saveAndFlush(tentative);
        Schedule second = saveSchedule(monday.plusDays(2), null);

        assertCheckoutRejected(mapping, second, MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
    }

    @Test
    @DisplayName("당일 결제에 다른 내담자의 일정이나 다른 패키지의 예약을 지정하면 결제까지 되돌린다")
    void sameDayCheckoutRejectsUnrelatedSchedule() {
        ConsultantClientMapping mapping = saveMonthly(MappingStatus.PENDING_PAYMENT);
        ConsultantClientMapping pass = saveMonthly(MappingStatus.ACTIVE);
        pass.setUsageType(null);
        mappingRepository.saveAndFlush(pass);
        Schedule onPass = saveSchedule(monday, pass.getId());
        Schedule otherClient = saveSchedule(monday.plusWeeks(1), null);
        otherClient.setClientId(saveUser(UserRole.CLIENT).getId());
        scheduleRepository.saveAndFlush(otherClient);

        assertCheckoutRejected(mapping, onPass, MonthlySubscriptionMessages.MSG_SCHEDULE_NOT_LINKABLE);
        assertCheckoutRejected(mapping, otherClient, MonthlySubscriptionMessages.MSG_SCHEDULE_NOT_LINKABLE);
    }

    @Test
    @DisplayName("당일 결제에 기간 안의 빈 주 일정을 지정하면 1회 차감하고 일정을 월 정액에 묶는다")
    void sameDayCheckoutLinksBookableSchedule() {
        ConsultantClientMapping mapping = saveMonthly(MappingStatus.PENDING_PAYMENT);
        Schedule schedule = saveSchedule(monday, null);

        checkout(mapping, schedule);

        assertSessions(mapping, 1);
        assertThat(reload(mapping).getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(reload(schedule).getMappingId()).isEqualTo(mapping.getId());
    }

    @Test
    @DisplayName("누락 보정 배치는 규칙에 맞는 일정만 차감하고, 맞지 않는 일정은 알림만 남긴 채 나머지를 처리한다")
    void recoveryBatchFollowsWeeklyRule() {
        ConsultantClientMapping mapping = saveMonthly(MappingStatus.ACTIVE);
        book(monday);
        Schedule sameWeek = saveSchedule(monday.plusDays(2), null);
        Schedule emptyWeek = saveSchedule(monday.plusWeeks(1), null);

        recoveryBatch.runRecovery();

        assertSessions(mapping, 2);
        assertThat(reload(sameWeek).getMappingId()).isNull();
        assertThat(reload(sameWeek).getSessionSequence()).isNull();
        assertThat(reload(emptyWeek).getMappingId()).isEqualTo(mapping.getId());
        assertThat(alertRepository.findAll()).filteredOn(a -> sameWeek.getId().equals(a.getScheduleId()))
                .extracting(SessionRecoveryAlert::getReason)
                .containsExactly(SessionRecoveryAlert.REASON_MONTHLY_RULE_BLOCKED);
    }

    @Test
    @DisplayName("관리자 단건 보정도 기간 밖·같은 주 두 번째 일정은 차감하지 않는다")
    void manualRecoveryFollowsWeeklyRule() {
        ConsultantClientMapping mapping = saveMonthly(MappingStatus.ACTIVE);
        Schedule first = saveSchedule(monday, null);
        saveSchedule(monday.plusDays(2), null);
        saveSchedule(periodEnd.plusDays(1), null);

        scheduleService.recoverMissedSessionDeductionsForMapping(mapping);

        assertSessions(mapping, 1);
        assertThat(reload(first).getMappingId()).isEqualTo(mapping.getId());
    }

    @Test
    @DisplayName("회기권은 같은 주의 누락 일정을 기존처럼 모두 보정한다")
    void sessionPassRecoveryIsUnchanged() {
        ConsultantClientMapping pass = saveMonthly(MappingStatus.ACTIVE);
        pass.setUsageType(null);
        mappingRepository.saveAndFlush(pass);
        saveSchedule(monday, null);
        saveSchedule(monday.plusDays(2), null);
        saveSchedule(periodEnd.plusDays(1), null);

        recoveryBatch.runRecovery();

        assertSessions(pass, 3);
    }

    private void assertCheckoutRejected(ConsultantClientMapping mapping, Schedule schedule, String message) {
        assertThatThrownBy(() -> checkout(mapping, schedule))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(message);
        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.getStatus()).isEqualTo(MappingStatus.PENDING_PAYMENT);
        assertThat(reloaded.getUsedSessions()).isZero();
        assertThat(reload(schedule).getMappingId()).isEqualTo(schedule.getMappingId());
    }

    private void checkout(ConsultantClientMapping mapping, Schedule schedule) {
        adminService.checkoutSameDayCard(mapping.getId(), "CARD", "IT-CARD", PRICE, schedule.getId(), null);
    }

    private void book(LocalDate date) {
        transactionTemplate.executeWithoutResult(status -> scheduleService.createConsultantSchedule(
                consultant.getId(), client.getId(), date,
                LocalTime.of(10, 0), LocalTime.of(10, 50), "월 정액", "", "INDIVIDUAL", null, false));
    }

    private void assertSessions(ConsultantClientMapping mapping, int used) {
        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.getUsedSessions()).isEqualTo(used);
        assertThat(reloaded.getRemainingSessions()).isEqualTo(TOTAL_SESSIONS - used);
    }

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private Schedule reload(Schedule schedule) {
        return scheduleRepository.findByTenantIdAndId(tenantId, schedule.getId()).orElseThrow();
    }

    private Schedule saveSchedule(LocalDate date, Long mappingId) {
        Schedule schedule = new Schedule();
        schedule.setTenantId(tenantId);
        schedule.setConsultantId(consultant.getId());
        schedule.setClientId(client.getId());
        schedule.setMappingId(mappingId);
        schedule.setDate(date);
        schedule.setStartTime(LocalTime.of(14, 0));
        schedule.setEndTime(LocalTime.of(14, 50));
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setScheduleType("CONSULTATION");
        schedule.setTitle("월 정액");
        schedule.setIsDeleted(false);
        return scheduleRepository.saveAndFlush(schedule);
    }

    private ConsultantClientMapping saveMonthly(MappingStatus status) {
        boolean paid = status == MappingStatus.ACTIVE;
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(status);
        mapping.setPaymentStatus(paid ? PaymentStatus.APPROVED : PaymentStatus.PENDING);
        mapping.setPaymentTiming(paid ? PaymentTimingConstants.ADVANCE : PaymentTimingConstants.SAME_DAY_CARD);
        mapping.setPackageName("월 정액");
        mapping.setPackagePrice(PRICE);
        mapping.setTotalSessions(TOTAL_SESSIONS);
        mapping.setUsedSessions(0);
        mapping.setRemainingSessions(paid ? TOTAL_SESSIONS : 0);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(monday);
        mapping.setUsagePeriodEnd(periodEnd);
        mapping.setUsagePeriodAnchorDay(monday.getDayOfMonth());
        mapping.setConsultationWeekday(DayOfWeek.MONDAY.getValue());
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private User saveUser(UserRole role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setTenantId(tenantId);
        user.setUserId("monthly-dd-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-dd-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
