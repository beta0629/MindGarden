package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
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
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * 월 정액 배정부터 예약 차감까지 — 두 기간이 함께 ACTIVE 일 때 상담일에 맞는 매핑만 차감되는지.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@Transactional
@DisplayName("월 정액 배정·예약 통합")
class MonthlySubscriptionBookingIntegrationTest {

    private static final String PACKAGE_NAME = "월 정액 상담";
    private static final String SINGLE_SESSION_PACKAGE = "PACKAGE_001";
    private static final long SINGLE_PRICE = 90_000L;
    private static final int CLIENT_SENT_SESSIONS = 99;

    @Autowired private UserRepository userRepository;
    @Autowired private CommonCodeRepository commonCodeRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private ScheduleRepository scheduleRepository;
    @Autowired private AdminService adminService;
    @Autowired private ScheduleService scheduleService;

    private String tenantId;
    private User consultant;
    private User client;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        tenantId = "monthly-" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        savePackage();
        saveSingleSessionPackage();
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("두 기간 ACTIVE — 상담일이 든 기간에서만 1회 차감하고, 기간 밖 날짜는 예약을 막는다")
    void booksAgainstThePeriodCoveringTheDate() {
        ConsultantClientMapping current = registerPaid(today);
        ConsultantClientMapping next = registerPaid(current.getUsagePeriodEnd().plusDays(1));
        int currentTotal = current.getTotalSessions();
        int nextTotal = next.getTotalSessions();
        assertThat(currentTotal).isBetween(4, 5);
        assertSessions(current, currentTotal, 0, currentTotal);
        assertSessions(next, nextTotal, 0, nextTotal);

        Schedule inCurrent = book(today.plusDays(1));
        Schedule inNext = book(next.getUsagePeriodStart());
        Schedule onLastDay = book(current.getUsagePeriodEnd());

        assertThat(inCurrent.getMappingId()).isEqualTo(current.getId());
        assertThat(onLastDay.getMappingId()).isEqualTo(current.getId());
        assertThat(inNext.getMappingId()).isEqualTo(next.getId());
        assertSessions(current, currentTotal, 2, currentTotal - 2);
        assertSessions(next, nextTotal, 1, nextTotal - 1);

        long schedulesBefore = scheduleRepository.count();
        assertThatThrownBy(() -> book(next.getUsagePeriodEnd().plusDays(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        assertThat(scheduleRepository.count()).isEqualTo(schedulesBefore);
        assertSessions(next, nextTotal, 1, nextTotal - 1);
    }

    @Test
    @DisplayName("다음 기간 입금 확인이 이전 기간의 미차감 일정으로 회기를 쓰지 않는다")
    void depositOfNextPeriodIgnoresEarlierSchedules() {
        ConsultantClientMapping current = registerPaid(today);
        Schedule missed = saveUnlabeledSchedule(today);

        ConsultantClientMapping next = registerPaid(current.getUsagePeriodEnd().plusDays(1));

        assertSessions(next, next.getTotalSessions(), 0, next.getTotalSessions());
        Schedule reloaded = scheduleRepository.findByTenantIdAndId(tenantId, missed.getId()).orElseThrow();
        assertThat(reloaded.getMappingId()).isNull();
        assertThat(mappingRepository.findActiveListByConsultantAndClient(
                tenantId, consultant.getId(), client.getId())).hasSize(2);
    }

    private ConsultantClientMapping registerPaid(LocalDate periodStart) {
        ConsultantClientMappingCreateRequest request = ConsultantClientMappingCreateRequest.builder()
                .consultantId(consultant.getId())
                .clientId(client.getId())
                .packageName(PACKAGE_NAME)
                .packagePrice(1000L)
                .totalSessions(CLIENT_SENT_SESSIONS)
                .remainingSessions(CLIENT_SENT_SESSIONS)
                .paymentTiming(PaymentTimingConstants.ADVANCE)
                .usagePeriodStart(periodStart)
                .build();
        ConsultantClientMapping mapping = adminService.createMapping(request);
        assertThat(mapping.isMonthlySubscription()).isTrue();
        // 금액을 0 으로 두어 ERP 전표(운영 전용 프로시저) 없이 입금 확인·승인의 회기 처리만 검증한다.
        mapping.setPackagePrice(0L);
        mapping.setPaymentStatus(PaymentStatus.CONFIRMED);
        mappingRepository.saveAndFlush(mapping);
        adminService.confirmDeposit(mapping.getId(), "IT-DEPOSIT");
        ConsultantClientMapping approved = adminService.approveMapping(mapping.getId(), "it-admin");
        assertThat(approved.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        return approved;
    }

    private Schedule book(LocalDate date) {
        return scheduleService.createConsultantSchedule(consultant.getId(), client.getId(), date,
                LocalTime.of(23, 0), LocalTime.of(23, 50), "월 정액", "", "INDIVIDUAL", null, false);
    }

    private void assertSessions(ConsultantClientMapping mapping, int total, int used, int remaining) {
        ConsultantClientMapping reloaded =
                mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
        assertThat(reloaded.getTotalSessions()).isEqualTo(total);
        assertThat(reloaded.getUsedSessions()).isEqualTo(used);
        assertThat(reloaded.getRemainingSessions()).isEqualTo(remaining);
    }

    private Schedule saveUnlabeledSchedule(LocalDate date) {
        Schedule schedule = new Schedule();
        schedule.setTenantId(tenantId);
        schedule.setConsultantId(consultant.getId());
        schedule.setClientId(client.getId());
        schedule.setDate(date);
        schedule.setStartTime(LocalTime.of(10, 0));
        schedule.setEndTime(LocalTime.of(10, 50));
        schedule.setStatus(ScheduleStatus.COMPLETED);
        schedule.setScheduleType("CONSULTATION");
        schedule.setTitle("monthly-it");
        schedule.setIsDeleted(false);
        return scheduleRepository.saveAndFlush(schedule);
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
                .codeValue("PACKAGE_010")
                .codeLabel(PACKAGE_NAME)
                .koreanName(PACKAGE_NAME)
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
        user.setUserId("monthly-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
