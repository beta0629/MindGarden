package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.ScheduleReassignMappingCandidateResponse;
import com.coresolution.consultation.entity.Consultation;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultationRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.ConsultationService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 월 정액 예약 규칙 — 이용 기간, 한 주 한 번, 센터 사정 취소, 동시 예약. 요청마다 트랜잭션이 끝나는 운영과 같은
 * 조건으로 확인하려고 테스트 트랜잭션을 쓰지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("월 정액 예약 규칙 통합")
class MonthlySubscriptionBookingRulesIntegrationTest {

    private static final int TOTAL_SESSIONS = 4;

    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private ScheduleRepository scheduleRepository;
    @Autowired private ConsultationRepository consultationRepository;
    @Autowired private AdminService adminService;
    @Autowired private ScheduleService scheduleService;
    @Autowired private ConsultationService consultationService;

    private String tenantId;
    private User consultant;
    private User client;
    /** 이용 기간 첫날(월요일). 기간은 4주, 마지막 날은 일요일. */
    private LocalDate monday;
    private LocalDate periodEnd;
    private ConsultantClientMapping mapping;

    @BeforeEach
    void setUp() {
        tenantId = "monthly-rule-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        monday = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL)
                .with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        periodEnd = monday.plusWeeks(4).minusDays(1);
        mapping = saveMapping(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
    }

    @AfterEach
    void tearDown() {
        scheduleRepository.deleteAll(scheduleRepository.findAllByTenantId(tenantId));
        mappingRepository.deleteAll(mappingRepository.findByTenantId(tenantId));
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("이용 기간 앞뒤 날짜는 예약·이동을 모두 거절하고 일정·회기는 그대로다")
    void rejectsDatesOutsidePeriod() {
        assertRejected(() -> book(periodEnd.plusDays(1)), MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        Schedule booked = book(periodEnd);

        assertRejected(() -> move(booked, periodEnd.plusDays(1)),
                MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        assertRejected(() -> move(booked, monday.minusDays(1)),
                MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);

        assertThat(reload(booked).getDate()).isEqualTo(periodEnd);
        assertSessions(1, TOTAL_SESSIONS - 1);
    }

    @Test
    @DisplayName("같은 주(월~일) 두 번째 예약은 거절하고 다음 주 월요일은 예약된다")
    void rejectsSecondBookingInWeek() {
        book(monday);

        assertRejected(() -> book(monday.plusDays(6)), MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertSessions(1, TOTAL_SESSIONS - 1);

        book(monday.plusDays(7));
        assertSessions(2, TOTAL_SESSIONS - 2);
    }

    @Test
    @DisplayName("예약이 있는 주로는 옮길 수 없고, 같은 주 안·빈 주로는 옮길 수 있다")
    void moveCountsOtherBookingsOnly() {
        book(monday);
        Schedule second = book(monday.plusWeeks(1));

        assertRejected(() -> move(second, monday.plusDays(3)), MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertThat(reload(second).getDate()).isEqualTo(monday.plusWeeks(1));

        move(second, monday.plusWeeks(1).plusDays(4));
        move(second, monday.plusWeeks(2));
        assertThat(reload(second).getDate()).isEqualTo(monday.plusWeeks(2));
        assertSessions(2, TOTAL_SESSIONS - 2);
    }

    @Test
    @DisplayName("완료된 상담도 그 주의 예약으로 센다")
    void completedScheduleOccupiesWeek() {
        Schedule booked = book(monday);
        booked.setStatus(ScheduleStatus.COMPLETED);
        scheduleRepository.saveAndFlush(booked);

        assertRejected(() -> book(monday.plusDays(2)), MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
    }

    @Test
    @DisplayName("월 정액과 회기권이 함께 있으면 고른 매핑만 차감하고, 취소하면 같은 쪽만 복원한다")
    void chosenMappingOnlyIsDeductedAndRestored() {
        ConsultantClientMapping pass = saveMapping(ConsultationPackageUsageType.SESSION_PASS);
        pass.setRemainingSessions(10);
        pass.setTotalSessions(10);
        mappingRepository.saveAndFlush(pass);

        Schedule booked = transactionTemplate.execute(status -> scheduleService.createConsultantSchedule(
                consultant.getId(), client.getId(), monday,
                LocalTime.of(11, 0), LocalTime.of(11, 50), "회기권", "", "INDIVIDUAL", null, false,
                pass.getId()));

        assertThat(reload(booked).getMappingId()).isEqualTo(pass.getId());
        assertThat(mappingRepository.findByTenantIdAndId(tenantId, pass.getId()).orElseThrow()
                .getRemainingSessions()).isEqualTo(9);
        assertSessions(0, TOTAL_SESSIONS);

        scheduleService.cancelSchedule(booked.getId(), "취소", ScheduleCancellationCategory.CLIENT);
        assertThat(mappingRepository.findByTenantIdAndId(tenantId, pass.getId()).orElseThrow()
                .getRemainingSessions()).isEqualTo(10);
        assertSessions(0, TOTAL_SESSIONS);
    }

    @Test
    @DisplayName("센터 사정으로 취소된 주는 기간 안에서 한 번만 다시 예약되고, 기간 밖은 거절한다")
    void centerCancellationAllowsOneRebooking() {
        Schedule original = book(monday.plusWeeks(3));
        scheduleService.cancelSchedule(original.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);

        Schedule cancelled = reload(original);
        assertThat(cancelled.getCancellationCategory()).isEqualTo(ScheduleCancellationCategory.CENTER);
        assertThat(cancelled.getDescription()).isEqualTo("상담사 병가");
        assertSessions(0, TOTAL_SESSIONS);

        assertRejected(() -> book(periodEnd.plusDays(1)), MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        book(monday.plusWeeks(3).plusDays(2));
        assertRejected(() -> book(monday.plusWeeks(3).plusDays(4)),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertSessions(1, TOTAL_SESSIONS - 1);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = ScheduleCancellationCategory.class, names = "CENTER", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("센터 사정이 아닌 취소(구분 없음 포함)로 빈 주에는 한 번 다시 예약하고, 다른 주에 더 잡을 권리는 없다")
    void nonCenterCancellationReopensOnlyThatWeek(ScheduleCancellationCategory category) {
        Schedule first = book(monday);
        book(monday.plusWeeks(1));
        scheduleService.cancelSchedule(first.getId(), "취소", category);
        assertThat(reload(first).getCancellationCategory()).isEqualTo(category);
        assertSessions(1, TOTAL_SESSIONS - 1);

        assertRejected(() -> book(monday.plusWeeks(1).plusDays(2)),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        Schedule rebooked = book(monday.plusDays(6));
        assertThat(reload(rebooked).getReplacementForScheduleId()).isNull();
        assertRejected(() -> book(monday.plusDays(3)), MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertSessions(2, TOTAL_SESSIONS - 2);
    }

    @Test
    @DisplayName("센터 사정 취소는 이미 예약이 있는 다른 주에 한 번 보충하고, 같은 취소를 두 번 쓰지 못한다")
    void centerCancellationIsReplacedOnceInBookedWeek() {
        Schedule cancelled = book(monday);
        book(monday.plusWeeks(1));
        scheduleService.cancelSchedule(cancelled.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);

        Schedule replacement = book(monday.plusWeeks(1).plusDays(3));

        assertThat(reload(replacement).getReplacementForScheduleId()).isEqualTo(cancelled.getId());
        assertRejected(() -> book(monday.plusWeeks(1).plusDays(5)),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertRejected(() -> book(monday.plusDays(2)),
                MonthlySubscriptionMessages.MSG_CENTER_CANCELLATION_ALREADY_REPLACED);
        book(monday.plusWeeks(2));
        assertRejected(() -> book(monday.plusWeeks(2).plusDays(1)),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertSessions(3, TOTAL_SESSIONS - 3);
    }

    @Test
    @DisplayName("예약이 없는 주는 그 주의 권리로 잡히고 보충 권리는 남는다")
    void emptyWeekDoesNotSpendReplacement() {
        Schedule cancelled = book(monday);
        scheduleService.cancelSchedule(cancelled.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);

        assertThat(reload(book(monday.plusWeeks(1))).getReplacementForScheduleId()).isNull();
        assertThat(reload(book(monday.plusWeeks(1).plusDays(1))).getReplacementForScheduleId())
                .isEqualTo(cancelled.getId());
        assertSessions(2, TOTAL_SESSIONS - 2);
    }

    @Test
    @DisplayName("센터 사정 취소가 두 건이면 두 번 보충한다")
    void eachCenterCancellationGivesOneReplacement() {
        Schedule first = book(monday);
        Schedule second = book(monday.plusWeeks(1));
        book(monday.plusWeeks(2));
        scheduleService.cancelSchedule(first.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);
        scheduleService.cancelSchedule(second.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);

        assertThat(List.of(
                reload(book(monday.plusWeeks(2).plusDays(1))).getReplacementForScheduleId(),
                reload(book(monday.plusWeeks(2).plusDays(2))).getReplacementForScheduleId()))
                .containsExactly(first.getId(), second.getId());
        assertRejected(() -> book(monday.plusWeeks(2).plusDays(3)),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertSessions(3, TOTAL_SESSIONS - 3);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(ScheduleCancellationCategory.class)
    @DisplayName("보충 예약을 취소하면 구분과 관계없이 원래 권리 하나로 돌아가고, 권리가 늘지 않는다")
    void cancellingReplacementReturnsTheSameRight(ScheduleCancellationCategory category) {
        Schedule cancelled = book(monday);
        book(monday.plusWeeks(1));
        scheduleService.cancelSchedule(cancelled.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);
        Schedule replacement = book(monday.plusWeeks(1).plusDays(1));
        scheduleService.cancelSchedule(replacement.getId(), "보충 취소", category);
        assertSessions(1, TOTAL_SESSIONS - 1);

        Schedule again = book(monday.plusWeeks(1).plusDays(2));

        assertThat(reload(again).getReplacementForScheduleId()).isEqualTo(cancelled.getId());
        assertRejected(() -> book(monday.plusWeeks(1).plusDays(3)),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertRejected(() -> book(monday.plusDays(1)),
                MonthlySubscriptionMessages.MSG_CENTER_CANCELLATION_ALREADY_REPLACED);
    }

    @Test
    @DisplayName("보충 예약을 빈 주로 옮기면 보충 권리가 돌아오고, 다시 예약 있는 주로 옮기면 쓴다")
    void movingReplacementReleasesAndSpendsRight() {
        Schedule cancelled = book(monday);
        book(monday.plusWeeks(1));
        scheduleService.cancelSchedule(cancelled.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);
        Schedule replacement = book(monday.plusWeeks(1).plusDays(1));

        move(replacement, monday.plusWeeks(2));
        assertThat(reload(replacement).getReplacementForScheduleId()).isNull();

        move(replacement, monday.plusWeeks(1).plusDays(4));
        assertThat(reload(replacement).getReplacementForScheduleId()).isEqualTo(cancelled.getId());
        assertSessions(2, TOTAL_SESSIONS - 2);
    }

    @Test
    @DisplayName("보충에 쓰인 취소 일정은 되살릴 수 없고, 쓰지 않은 취소 일정은 되살릴 수 있다")
    void revivingCancelledScheduleTakesBackItsRight() {
        Schedule cancelled = book(monday);
        book(monday.plusWeeks(1));
        scheduleService.cancelSchedule(cancelled.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);
        Schedule replacement = book(monday.plusWeeks(1).plusDays(1));
        assertRejected(() -> scheduleService.requireMonthlySubscriptionBookable(reload(cancelled), monday),
                MonthlySubscriptionMessages.MSG_CENTER_CANCELLATION_ALREADY_REPLACED);

        scheduleService.cancelSchedule(replacement.getId(), "내담자 요청", ScheduleCancellationCategory.CLIENT);

        assertThatCode(() -> scheduleService.requireMonthlySubscriptionBookable(reload(cancelled), monday))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("상담사를 바꿔도 이전 상담사와의 예약이 있는 주에는 더 잡지 못하고, 그 예약의 센터 취소는 보충한다")
    void weeklyRuleFollowsConsultantTransfer() {
        Schedule before = book(monday);
        ConsultantTransferRequest request = new ConsultantTransferRequest();
        request.setCurrentMappingId(mapping.getId());
        request.setNewConsultantId(saveUser(UserRole.CONSULTANT).getId());
        request.setTransferReason("상담사 휴직");
        ConsultantClientMapping moved = adminService.transferConsultant(request);
        consultant = moved.getConsultant();
        mapping = moved;

        assertRejected(() -> book(monday.plusDays(2)), MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        book(monday.plusWeeks(1));
        assertSessions(1, 2);

        scheduleService.cancelSchedule(before.getId(), "상담사 휴직", ScheduleCancellationCategory.CENTER);
        assertSessions(1, 3);
        Schedule replacement = book(monday.plusWeeks(1).plusDays(2));

        assertThat(reload(replacement).getReplacementForScheduleId()).isEqualTo(before.getId());
        assertRejected(() -> book(monday.plusDays(2)),
                MonthlySubscriptionMessages.MSG_CENTER_CANCELLATION_ALREADY_REPLACED);
        assertSessions(2, 2);
    }

    @Test
    @DisplayName("같은 주에 내담자 취소 이력이 있어도 이미 그 주에 있는 예약은 주 안에서 옮길 수 있다")
    void bookedScheduleMovesWithinWeekDespiteCancellation() {
        Schedule booked = book(monday);
        Schedule cancelled = scheduleOn(mapping, monday.plusDays(3));
        cancelled.setStatus(ScheduleStatus.CANCELLED);
        cancelled.setCancellationCategory(ScheduleCancellationCategory.CLIENT);
        scheduleRepository.saveAndFlush(cancelled);

        move(booked, monday.plusDays(4));

        assertThat(reload(booked).getDate()).isEqualTo(monday.plusDays(4));
    }

    @Test
    @DisplayName("일정 수정으로 취소할 때도 취소 구분을 저장하고, 이미 취소된 일정의 구분은 바꾸지 않는다")
    void updateToCancelledStoresCategory() {
        Schedule booked = book(monday);

        scheduleService.updateSchedule(booked.getId(), cancelRequest(ScheduleCancellationCategory.CENTER));
        scheduleService.updateSchedule(booked.getId(), cancelRequest(null));

        assertThat(reload(booked).getCancellationCategory()).isEqualTo(ScheduleCancellationCategory.CENTER);
        assertSessions(0, TOTAL_SESSIONS);
    }

    @Test
    @DisplayName("상담 예약 변경도 연결된 일정을 기간 밖·예약 있는 주로 옮기지 않는다")
    void consultationRescheduleFollowsSameRules() {
        book(monday);
        Schedule linked = book(monday.plusWeeks(1));
        Consultation consultation = new Consultation();
        consultation.setTenantId(tenantId);
        consultation.setConsultantId(consultant.getId());
        consultation.setClientId(client.getId());
        consultation.setConsultationDate(linked.getDate());
        consultation.setStartTime(linked.getStartTime());
        consultation.setEndTime(linked.getEndTime());
        consultation.setStatus("CONFIRMED");
        consultation.setTitle("월 정액 상담");
        Long consultationId = consultationRepository.saveAndFlush(consultation).getId();
        linked.setConsultationId(consultationId);
        scheduleRepository.saveAndFlush(linked);

        assertRejected(() -> consultationService.rescheduleConsultation(
                        consultationId, periodEnd.plusDays(1).atTime(10, 0)),
                MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        assertRejected(() -> consultationService.rescheduleConsultation(
                        consultationId, monday.plusDays(2).atTime(10, 0)),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertThat(reload(linked).getDate()).isEqualTo(monday.plusWeeks(1));
    }

    @Test
    @DisplayName("배정 변경은 같은 주에 예약이 있는 월 정액으로 옮기지 않고 후보에도 사유를 표시한다")
    void reassignFollowsWeeklyRule() {
        book(monday);
        ConsultantClientMapping pass = saveMapping(ConsultationPackageUsageType.SESSION_PASS);
        Schedule onPass = scheduleOn(pass, monday.plusDays(2));

        assertRejected(() -> scheduleService.reassignScheduleMapping(
                        onPass.getId(), mapping.getId(), "배정 정정", consultant.getId()),
                MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        ScheduleReassignMappingCandidateResponse candidate = scheduleService
                .findReassignMappingCandidates(onPass.getId()).stream()
                .filter(c -> mapping.getId().equals(c.getMappingId())).findFirst().orElseThrow();
        assertThat(candidate.isSelectable()).isFalse();
        assertThat(candidate.getBlockReason()).isEqualTo(MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertThat(reload(onPass).getMappingId()).isEqualTo(pass.getId());
    }

    @Test
    @DisplayName("배정 변경으로 월 정액에 옮긴 일정도 보충 대상을 기록하고, 회기권으로 옮기면 권리를 돌려준다")
    void reassignTracksReplacement() {
        Schedule cancelled = book(monday);
        book(monday.plusWeeks(1));
        scheduleService.cancelSchedule(cancelled.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);
        ConsultantClientMapping pass = saveMapping(ConsultationPackageUsageType.SESSION_PASS);
        Schedule onPass = scheduleOn(pass, monday.plusWeeks(1).plusDays(2));

        scheduleService.reassignScheduleMapping(onPass.getId(), mapping.getId(), "배정 정정", consultant.getId());
        assertThat(reload(onPass).getReplacementForScheduleId()).isEqualTo(cancelled.getId());
        assertSessions(2, TOTAL_SESSIONS - 2);

        scheduleService.reassignScheduleMapping(onPass.getId(), pass.getId(), "배정 정정", consultant.getId());
        assertThat(reload(onPass).getReplacementForScheduleId()).isNull();
        assertSessions(1, TOTAL_SESSIONS - 1);
    }

    @Test
    @DisplayName("회기권은 같은 주에 여러 번 예약하고 날짜 제한 없이 옮긴다")
    void sessionPassHasNoWeeklyOrPeriodRule() {
        mappingRepository.delete(mapping);
        mapping = saveMapping(ConsultationPackageUsageType.SESSION_PASS);

        book(monday);
        Schedule second = book(monday.plusDays(1));
        move(second, periodEnd.plusWeeks(3));

        assertThat(reload(second).getDate()).isEqualTo(periodEnd.plusWeeks(3));
        assertSessions(2, TOTAL_SESSIONS - 2);
    }

    @Test
    @DisplayName("같은 주 예약이 동시에 들어오면 하나만 잡히고 회기도 한 번만 차감된다")
    void concurrentBookingsInSameWeek() throws Exception {
        List<Throwable> failures = bookConcurrently(monday, monday.plusDays(3));

        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).hasMessage(MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertThat(scheduleRepository.findAllByTenantId(tenantId)).hasSize(1);
        assertSessions(1, TOTAL_SESSIONS - 1);
    }

    @Test
    @DisplayName("서로 다른 주의 동시 예약은 둘 다 잡히고 회기는 두 번 차감된다")
    void concurrentBookingsInDifferentWeeks() throws Exception {
        assertThat(bookConcurrently(monday, monday.plusWeeks(1))).isEmpty();
        assertSessions(2, TOTAL_SESSIONS - 2);
    }

    @Test
    @DisplayName("보충 권리 하나를 두 예약이 동시에 쓰려 하면 하나만 잡힌다")
    void concurrentReplacementsSpendOneRight() throws Exception {
        Schedule cancelled = book(monday);
        book(monday.plusWeeks(1));
        book(monday.plusWeeks(2));
        scheduleService.cancelSchedule(cancelled.getId(), "상담사 병가", ScheduleCancellationCategory.CENTER);

        List<Throwable> failures = bookConcurrently(
                monday.plusWeeks(1).plusDays(1), monday.plusWeeks(2).plusDays(1));

        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).hasMessage(MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        assertThat(scheduleRepository.findAllByTenantId(tenantId))
                .filteredOn(s -> cancelled.getId().equals(s.getReplacementForScheduleId())).hasSize(1);
        assertSessions(3, TOTAL_SESSIONS - 3);
    }

    private List<Throwable> bookConcurrently(LocalDate first, LocalDate second) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Throwable> failures = new ArrayList<>();
        try {
            List<Future<Throwable>> futures = new ArrayList<>();
            for (LocalDate date : List.of(first, second)) {
                Callable<Throwable> task = () -> {
                    TenantContextHolder.setTenantId(tenantId);
                    try {
                        barrier.await();
                        book(date);
                        return null;
                    } catch (RuntimeException e) {
                        return e;
                    } finally {
                        TenantContextHolder.clear();
                    }
                };
                futures.add(pool.submit(task));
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

    private static void assertRejected(Runnable action, String message) {
        assertThatThrownBy(action::run).isInstanceOf(IllegalStateException.class).hasMessage(message);
    }

    private Schedule book(LocalDate date) {
        return transactionTemplate.execute(status -> scheduleService.createConsultantSchedule(
                consultant.getId(), client.getId(), date,
                LocalTime.of(10, 0), LocalTime.of(10, 50), "월 정액", "", "INDIVIDUAL", null, false));
    }

    private void move(Schedule schedule, LocalDate date) {
        Schedule request = new Schedule();
        request.setStatus(null);
        request.setDate(date);
        scheduleService.updateSchedule(schedule.getId(), request);
    }

    private static Schedule cancelRequest(ScheduleCancellationCategory category) {
        Schedule request = new Schedule();
        request.setStatus(ScheduleStatus.CANCELLED);
        request.setDescription("취소 사유");
        request.setCancellationCategory(category);
        return request;
    }

    private Schedule reload(Schedule schedule) {
        return scheduleRepository.findByTenantIdAndId(tenantId, schedule.getId()).orElseThrow();
    }

    private void assertSessions(int used, int remaining) {
        ConsultantClientMapping reloaded =
                mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
        assertThat(reloaded.getUsedSessions()).isEqualTo(used);
        assertThat(reloaded.getRemainingSessions()).isEqualTo(remaining);
    }

    private Schedule scheduleOn(ConsultantClientMapping target, LocalDate date) {
        Schedule schedule = new Schedule();
        schedule.setTenantId(tenantId);
        schedule.setConsultantId(consultant.getId());
        schedule.setClientId(client.getId());
        schedule.setMappingId(target.getId());
        schedule.setDate(date);
        schedule.setStartTime(LocalTime.of(14, 0));
        schedule.setEndTime(LocalTime.of(14, 50));
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setScheduleType("CONSULTATION");
        schedule.setTitle("회기권");
        schedule.setIsDeleted(false);
        return scheduleRepository.saveAndFlush(schedule);
    }

    private ConsultantClientMapping saveMapping(ConsultationPackageUsageType usageType) {
        ConsultantClientMapping saved = new ConsultantClientMapping();
        saved.setTenantId(tenantId);
        saved.setConsultant(consultant);
        saved.setClient(client);
        saved.setStartDate(LocalDateTime.now());
        saved.setStatus(MappingStatus.ACTIVE);
        saved.setPaymentStatus(PaymentStatus.APPROVED);
        saved.setPaymentTiming(PaymentTimingConstants.ADVANCE);
        saved.setPackageName(usageType.name());
        saved.setTotalSessions(TOTAL_SESSIONS);
        saved.setUsedSessions(0);
        saved.setRemainingSessions(TOTAL_SESSIONS);
        saved.setUsageType(usageType);
        if (usageType == ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
            saved.setUsagePeriodStart(monday);
            saved.setUsagePeriodEnd(periodEnd);
        }
        saved.setIsDeleted(false);
        return mappingRepository.saveAndFlush(saved);
    }

    private User saveUser(UserRole role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setTenantId(tenantId);
        user.setUserId("monthly-rule-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-rule-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
