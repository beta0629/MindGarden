package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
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
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.MonthlySubscriptionExpiryService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.consultation.service.MonthlySubscriptionExpiryService.ExpiryResult;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.SessionSyncService;
import com.coresolution.consultation.service.support.ClientEventWriteSupport;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.service.TenantService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.context.ActiveProfiles;

/**
 * 월 정액 이용 기간 만료 처리 — 소멸·멱등·연기·격리, 이후 보정이나 취소로 회기가 되살아나지 않는지.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("월 정액 기간 만료 통합")
class MonthlySubscriptionExpiryIntegrationTest {

    private static final int TOTAL_SESSIONS = 4;
    private static final long MONTHLY_PAID = 400_000L;
    private static final long SINGLE_PRICE = 90_000L;

    @Autowired private AdminService adminService;
    @Autowired private MonthlySubscriptionExpiryService expiryService;
    @Autowired private CommonCodeRepository commonCodeRepository;
    @Autowired private ScheduleService scheduleService;
    @Autowired private SessionSyncService sessionSyncService;
    @Autowired private UserRepository userRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private ScheduleRepository scheduleRepository;
    @Autowired private FinancialTransactionRepository financialTransactionRepository;
    @SpyBean private TenantService tenantService;
    @SpyBean private ClientEventWriteSupport clientEventWriteSupport;
    @MockBean private SalaryTaxRateLookupService salaryTaxRateLookupService;
    @MockBean private NotificationService notificationService;
    @MockBean private RefundAutoCancelNotificationService refundAutoCancelNotificationService;

    private final List<String> tenantIds = new ArrayList<>();
    private String tenantId;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        when(salaryTaxRateLookupService.getVatRate(anyString())).thenReturn(new BigDecimal("0.10"));
        tenantId = newTenant();
        TenantContextHolder.setTenantId(tenantId);
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        saveSingleSessionPackage();
    }

    @AfterEach
    void tearDown() {
        for (String id : tenantIds) {
            scheduleRepository.deleteAll(scheduleRepository.findAllByTenantId(id));
            mappingRepository.deleteAll(mappingRepository.findByTenantId(id));
        }
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("부분 환불로 종료된 월 정액은 기간 만료 소멸 처리를 하지 않는다")
    void refundedByPartialRefundSkipsExpiry() {
        ConsultantClientMapping mapping = saveRefundableMonthly(4, 2, today.plusDays(10));
        adminService.partialRefundMapping(mapping.getId(), 2, "환불 종료");
        mapping = reload(mapping);
        mapping.setUsagePeriodEnd(today.minusDays(1));
        mappingRepository.saveAndFlush(mapping);

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(ExpiryResult.EMPTY);
        ConsultantClientMapping reloaded = reload(mapping);
        assertThat(reloaded.getStatus()).isEqualTo(MappingStatus.CANCELLED);
        assertThat(reloaded.getTerminationReason())
                .isEqualTo(MonthlySubscriptionConstants.TERMINATION_REASON_REFUNDED);
        assertThat(reloaded.getExpiredSessions()).isNull();
    }

    @Test
    @DisplayName("잔여 1회면 1회 소멸하고 환불 전표는 없으며, 다시 실행해도 결과가 같다")
    void expiresRemainingOnceWithoutRefund() {
        ConsultantClientMapping mapping = saveMonthly(tenantId, 3, today.minusDays(1));

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(1, 1, 0, 0));
        LocalDateTime terminatedAt = reload(mapping).getTerminatedAt();
        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(ExpiryResult.EMPTY);

        ConsultantClientMapping expired = reload(mapping);
        assertExpired(expired, 3, 1);
        assertThat(expired.getTerminatedAt()).isEqualTo(terminatedAt);
        assertThat(expired.getPaymentStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(financialTransactionRepository.findAll().stream()
                .filter(tx -> tenantId.equals(tx.getTenantId()))).isEmpty();
    }

    @Test
    @DisplayName("종료일 당일과 회기권은 소멸하지 않는다")
    void keepsActivePeriodAndSessionPass() {
        ConsultantClientMapping lastDay = saveMonthly(tenantId, 3, today);
        ConsultantClientMapping pass = saveMonthly(tenantId, 3, today.minusDays(1));
        pass.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        mappingRepository.saveAndFlush(pass);

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(ExpiryResult.EMPTY);

        assertThat(reload(lastDay).getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(reload(pass).getRemainingSessions()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(value = ScheduleStatus.class, names = {"BOOKED", "CONFIRMED", "IN_PROGRESS"})
    @DisplayName("완료되지 않은 지난 상담이 있으면 소멸을 미루고, 완료된 다음 실행에서 남은 회기만 소멸한다")
    void postponesWhileConsultationIsUnfinished(ScheduleStatus status) {
        ConsultantClientMapping mapping = saveMonthly(tenantId, 3, today.minusDays(1));
        Schedule unfinished = saveSchedule(mapping, today.minusDays(2), status, 3);

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(0, 0, 1, 0));
        ConsultantClientMapping postponed = reload(mapping);
        assertThat(postponed.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(postponed.getRemainingSessions()).isEqualTo(1);
        assertThat(postponed.getExpiredSessions()).isNull();

        unfinished.setStatus(ScheduleStatus.COMPLETED);
        scheduleRepository.saveAndFlush(unfinished);
        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(1, 1, 0, 0));
        assertExpired(reload(mapping), 3, 1);
    }

    @Test
    @DisplayName("미뤄진 상담을 취소하면 돌아온 회기까지 다음 실행에서 소멸한다")
    void cancelledUnfinishedConsultationExpiresNextRun() {
        ConsultantClientMapping mapping = saveMonthly(tenantId, 3, today.minusDays(1));
        Schedule unfinished = saveSchedule(mapping, today.minusDays(2), ScheduleStatus.BOOKED, 3);
        expiryService.expireForTenant(tenantId, today);

        scheduleService.cancelSchedule(unfinished.getId(), "불참", ScheduleCancellationCategory.CLIENT);

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(1, 2, 0, 0));
        assertExpired(reload(mapping), 2, 2);
    }

    @Test
    @DisplayName("회기를 모두 쓴 매핑의 지난 예약을 기간이 끝난 뒤 취소하면, 돌아온 회기를 소멸 기록하고 다시 예약하지 못한다")
    void exhaustedMappingExpiresSessionReturnedAfterPeriod() {
        ConsultantClientMapping mapping = saveExhausted(today.minusDays(1));
        Schedule unfinished = saveSchedule(mapping, today.minusDays(2), ScheduleStatus.BOOKED, TOTAL_SESSIONS);
        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(0, 0, 1, 0));

        scheduleService.cancelSchedule(unfinished.getId(), "뒤늦은 취소", ScheduleCancellationCategory.CENTER);
        assertThat(reload(mapping).getRemainingSessions()).isEqualTo(1);
        assertCannotBook(mapping, MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(1, 1, 0, 0));
        assertExpired(reload(mapping), TOTAL_SESSIONS - 1, 1);
        assertCannotBook(mapping, ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);
    }

    @Test
    @DisplayName("회기를 모두 쓴 매핑도 기간이 끝나면 소멸 0회로 종료하고, 그 뒤 취소해도 회기가 되살아나지 않는다")
    void exhaustedMappingIsSettledSoLateCancelCannotRevive() {
        ConsultantClientMapping mapping = saveExhausted(today.minusDays(1));
        Schedule completed = saveSchedule(mapping, today.minusDays(2), ScheduleStatus.COMPLETED, TOTAL_SESSIONS);

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(1, 0, 0, 0));
        assertExpired(reload(mapping), TOTAL_SESSIONS, 0);
        scheduleService.cancelSchedule(completed.getId(), "뒤늦은 취소", ScheduleCancellationCategory.CENTER);

        assertExpired(reload(mapping), TOTAL_SESSIONS, 0);
        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(ExpiryResult.EMPTY);
    }

    @Test
    @DisplayName("상담사를 바꾸기 전 매핑에 끝나지 않은 상담이 있으면 소멸을 미루고, 취소하면 돌아온 회기까지 소멸한다")
    void unfinishedConsultationBeforeTransferPostponesExpiry() {
        ConsultantClientMapping before = saveMonthly(tenantId, 1, today.minusDays(1));
        before.setStatus(MappingStatus.TERMINATED);
        mappingRepository.saveAndFlush(before);
        ConsultantClientMapping current = saveMonthly(tenantId, 0, today.minusDays(1));
        current.setClient(before.getClient());
        current.setTotalSessions(TOTAL_SESSIONS - 1);
        current.setRemainingSessions(TOTAL_SESSIONS - 1);
        current.setTransferredFromMappingId(before.getId());
        mappingRepository.saveAndFlush(current);
        Schedule unfinished = saveSchedule(before, today.minusDays(2), ScheduleStatus.CONFIRMED, 1);

        assertThat(expiryService.expireForTenant(tenantId, today)).isEqualTo(new ExpiryResult(0, 0, 1, 0));

        scheduleService.cancelSchedule(unfinished.getId(), "불참", ScheduleCancellationCategory.CLIENT);
        assertThat(expiryService.expireForTenant(tenantId, today))
                .isEqualTo(new ExpiryResult(1, TOTAL_SESSIONS, 0, 0));
        assertExpired(reload(current), 0, TOTAL_SESSIONS);
        assertThat(reload(before).getUsedSessions()).isZero();
    }

    @Test
    @DisplayName("소멸한 뒤 회기 보정과 일정 취소를 해도 회기가 되살아나지 않는다")
    void expiredSessionsAreNotRevived() {
        ConsultantClientMapping mapping = saveMonthly(tenantId, 3, today.minusDays(1));
        ConsultantClientMapping fullyUsed = saveMonthly(tenantId, TOTAL_SESSIONS, today.minusDays(1));
        expiryService.expireForTenant(tenantId, today);
        assertExpired(reload(fullyUsed), TOTAL_SESSIONS, 0);
        Schedule late = saveSchedule(mapping, today.minusDays(2), ScheduleStatus.BOOKED, 3);

        sessionSyncService.fixSessionMismatches();
        scheduleService.cancelSchedule(late.getId(), "뒤늦은 취소");
        sessionSyncService.fixSessionMismatches();

        assertExpired(reload(mapping), 3, 1);
        assertExpired(reload(fullyUsed), TOTAL_SESSIONS, 0);
    }

    @Test
    @DisplayName("한 매핑이나 한 테넌트가 실패해도 나머지는 처리하고 호출 전 테넌트로 되돌린다")
    void failuresAreIsolated() {
        ConsultantClientMapping broken = saveMonthly(tenantId, 3, today.minusDays(2));
        doThrow(new IllegalStateException("기록 실패")).when(clientEventWriteSupport)
                .recordMappingStatusChanged(argThat(m -> broken.getId().equals(m.getId())), anyString());
        ConsultantClientMapping healthy = saveMonthly(tenantId, 3, today.minusDays(1));
        String otherTenantId = newTenant();
        ConsultantClientMapping other = saveMonthly(otherTenantId, 2, today.minusDays(1));
        doReturn(List.of("", tenantId, otherTenantId)).when(tenantService).getAllActiveTenantIds();

        ExpiryResult result = expiryService.expireForAllActiveTenants(today);

        assertThat(result).isEqualTo(new ExpiryResult(2, 3, 0, 2));
        assertThat(reload(healthy).getStatus()).isEqualTo(MappingStatus.TERMINATED);
        assertThat(mappingRepository.findByTenantIdAndId(otherTenantId, other.getId()).orElseThrow()
                .getExpiredSessions()).isEqualTo(2);
        assertThat(reload(broken).getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(TenantContextHolder.getTenantId()).isEqualTo(tenantId);
    }

    private void assertCannotBook(ConsultantClientMapping mapping, String message) {
        assertThatThrownBy(() -> scheduleService.createConsultantSchedule(
                mapping.getConsultant().getId(), mapping.getClient().getId(), today.plusDays(1),
                LocalTime.of(10, 0), LocalTime.of(10, 50), "월 정액", "", "INDIVIDUAL", null, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(message);
    }

    private ConsultantClientMapping saveExhausted(LocalDate periodEnd) {
        ConsultantClientMapping mapping = saveMonthly(tenantId, TOTAL_SESSIONS, periodEnd);
        mapping.setStatus(MappingStatus.SESSIONS_EXHAUSTED);
        return mappingRepository.saveAndFlush(mapping);
    }

    private void assertExpired(ConsultantClientMapping mapping, int used, int expired) {
        assertThat(mapping.getStatus()).isEqualTo(MappingStatus.TERMINATED);
        assertThat(mapping.getTerminationReason())
                .isEqualTo(MonthlySubscriptionConstants.TERMINATION_REASON_PERIOD_EXPIRED);
        assertThat(mapping.getUsedSessions()).isEqualTo(used);
        assertThat(mapping.getRemainingSessions()).isZero();
        assertThat(mapping.getExpiredSessions()).isEqualTo(expired);
    }

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private String newTenant() {
        String id = "monthly-ex-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        tenantIds.add(id);
        return id;
    }

    private ConsultantClientMapping saveRefundableMonthly(int total, int used, LocalDate periodEnd) {
        ConsultantClientMapping mapping = saveMonthly(tenantId, used, periodEnd);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(total - used);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentDate(today.minusDays(10).atTime(12, 0));
        mapping.setPackagePrice(MONTHLY_PAID);
        mapping.setPaymentAmount(MONTHLY_PAID);
        return mappingRepository.saveAndFlush(mapping);
    }

    private void saveSingleSessionPackage() {
        CommonCode row = CommonCode.builder()
                .codeGroup(ConsultationPackageCodeConstants.CODE_GROUP)
                .codeValue("PACKAGE_001")
                .codeLabel("단회기")
                .koreanName("단회기")
                .isActive(true)
                .sortOrder(1)
                .extraData("{\"sessions\":1,\"price\":" + SINGLE_PRICE + "}")
                .build();
        row.setTenantId(tenantId);
        row.setIsDeleted(false);
        row.setCreatedAt(LocalDateTime.now());
        commonCodeRepository.saveAndFlush(row);
    }

    private ConsultantClientMapping saveMonthly(String ownerTenantId, int used, LocalDate periodEnd) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(ownerTenantId);
        mapping.setConsultant(saveUser(ownerTenantId, UserRole.CONSULTANT));
        mapping.setClient(saveUser(ownerTenantId, UserRole.CLIENT));
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPackageName("월 정액");
        mapping.setTotalSessions(TOTAL_SESSIONS);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(TOTAL_SESSIONS - used);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(periodEnd.minusDays(27));
        mapping.setUsagePeriodEnd(periodEnd);
        mapping.setRefundSingleSessionCode("PACKAGE_001");
        mapping.setRefundSingleSessionPrice(SINGLE_PRICE);
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private Schedule saveSchedule(
            ConsultantClientMapping mapping, LocalDate date, ScheduleStatus status, int sequence) {
        Schedule schedule = new Schedule();
        schedule.setTenantId(tenantId);
        schedule.setConsultantId(mapping.getConsultant().getId());
        schedule.setClientId(mapping.getClient().getId());
        schedule.setMappingId(mapping.getId());
        schedule.setSessionSequence(sequence);
        schedule.setDate(date);
        schedule.setStartTime(LocalTime.of(10, 0));
        schedule.setEndTime(LocalTime.of(10, 50));
        schedule.setStatus(status);
        schedule.setScheduleType("CONSULTATION");
        schedule.setTitle("월 정액");
        schedule.setIsDeleted(false);
        return scheduleRepository.saveAndFlush(schedule);
    }

    private User saveUser(String ownerTenantId, UserRole role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setTenantId(ownerTenantId);
        user.setUserId("monthly-ex-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-ex-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
