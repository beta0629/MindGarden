package com.coresolution.consultation.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.support.MonthlySubscriptionPlanResolver;
import com.coresolution.consultation.service.support.MonthlySubscriptionTransferFamily;
import com.coresolution.consultation.util.MappingSessionCountInvariant;
import com.coresolution.consultation.util.MonthlySubscriptionPlan;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 회기권이 남은 내담자에게 배정한 월 정액의 시작을 미루고, 회기권이 끝나면 이용 기간을 확정한다.
 *
 * <p>대기 중인 월 정액은 이용 기간 없이 상담 요일만 가진다. 기간이 없는 월 정액은
 * {@link MonthlySubscriptionMappingResolver} 가 예약 후보에서 빼므로 예약은 회기권에서 차감된다.</p>
 *
 * <p>예약은 등록할 때 차감되므로, 잔여가 0이어도 끝나지 않은 회기권 예약이 있으면 확정하지 않는다. 확정은 호출한
 * 완료·환불·취소와 같은 트랜잭션에서 하며, 업무 조건 때문에 예외를 던지지 않는다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-31
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonthlySubscriptionDeferredStartService {

    /** 남은 회기를 세는 회기권 상태. */
    static final Set<MappingStatus> DEFERRING_PASS_STATUSES = Set.of(MappingStatus.ACTIVE);

    /** 끝나지 않은 예약이 확정을 막는 회기권 상태. 환불·종료된 회기권의 예약은 보지 않는다. */
    static final Set<MappingStatus> BOOKED_PASS_STATUSES = Set.of(MappingStatus.ACTIVE, MappingStatus.SESSIONS_EXHAUSTED);

    /** 시작일을 확정할 대기 월 정액 상태. */
    static final Set<MappingStatus> DEFERRED_STATUSES = Set.of(
            MappingStatus.PENDING_PAYMENT, MappingStatus.PAYMENT_CONFIRMED, MappingStatus.DEPOSIT_PENDING,
            MappingStatus.DEPOSIT_CONFIRMED, MappingStatus.ACTIVE, MappingStatus.INACTIVE, MappingStatus.SUSPENDED);

    private final ConsultantClientMappingRepository mappingRepository;
    private final ScheduleRepository scheduleRepository;

    private Clock clock = Clock.system(MonthlySubscriptionConstants.DEFERRED_START_ZONE);

    /**
     * 테스트용 시계 교체. 날짜는 시계의 시간대와 관계없이 Asia/Seoul 로 판단한다.
     *
     * @param clock 고정 시계
     */
    public void useClock(Clock clock) {
        this.clock = clock;
    }

    /**
     * 같은 테넌트·내담자의 활성 회기권 잔여 합. 상담사는 가리지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 잔여 합
     */
    @Transactional(readOnly = true)
    public int remainingSessionPassSessions(String tenantId, Long clientId) {
        if (!StringUtils.hasText(tenantId) || clientId == null) {
            return 0;
        }
        return remainingOf(sessionPassesOf(tenantId, clientId));
    }

    /**
     * 새 월 정액을 대기로 배정해야 하면 대기 배정에 쓸 임시 계획을 돌려준다.
     *
     * <p>임시 회기 수는 입금·승인·환불이 일반 월 정액과 같은 경로를 타도록 두는 값이며, 시작일을 확정할 때 다시
     * 계산한다. 내담자 행을 잠근 뒤 호출한다.</p>
     *
     * @param tenantId            테넌트 ID
     * @param consultantId        상담사 사용자 ID
     * @param clientId            내담자 사용자 ID
     * @param requestedStart      요청 시작일 (무시하되 요일을 고르지 않았을 때 요일만 가져온다)
     * @param consultationWeekday 상담 요일
     * @return 임시 계획. 남은 회기권이 없으면 empty
     * @throws IllegalArgumentException 요일을 정할 수 없거나 같은 상담사에게 대기 월 정액이 이미 있는 경우
     */
    @Transactional
    public Optional<MonthlySubscriptionPlan> planDeferredAssignment(String tenantId, Long consultantId,
            Long clientId, LocalDate requestedStart, Integer consultationWeekday) {
        boolean alreadyDeferred = deferredOf(tenantId, clientId).stream()
                .anyMatch(m -> m.getConsultant() != null && consultantId.equals(m.getConsultant().getId()));
        if (alreadyDeferred) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_DEFERRED_ALREADY_EXISTS);
        }
        if (remainingSessionPassSessions(tenantId, clientId) <= 0) {
            return Optional.empty();
        }
        Integer weekday = consultationWeekday;
        if (weekday == null && requestedStart != null) {
            weekday = requestedStart.getDayOfWeek().getValue();
        }
        if (weekday == null) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_DEFERRED_WEEKDAY_REQUIRED);
        }
        return Optional.of(MonthlySubscriptionPlan.of(startAfter(today()), weekday));
    }

    /**
     * 매핑을 대기 월 정액으로 만든다. 사용·잔여 회기는 건드리지 않는다.
     *
     * @param mapping 새 매핑
     * @param plan    {@link #planDeferredAssignment} 의 임시 계획
     */
    public static void applyDeferredAssignment(ConsultantClientMapping mapping, MonthlySubscriptionPlan plan) {
        plan.applyTo(mapping);
        mapping.setUsagePeriodStart(null);
        mapping.setUsagePeriodEnd(null);
        mapping.setUsagePeriodAnchorDay(null);
    }

    /**
     * 일정이 완료될 때 호출한다. 완료 상태로 저장하기 전에 불러도 그 일정은 끝난 것으로 본다.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 완료되는 일정
     * @return 확정한 매핑 수
     */
    @Transactional
    public int confirmAfterCompletion(String tenantId, Schedule schedule) {
        if (schedule == null || schedule.getClientId() == null) {
            return 0;
        }
        return confirm(tenantId, schedule.getClientId(), Trigger.COMPLETION, schedule);
    }

    /**
     * 환불·취소·정정으로 회기권 잔여가 줄었을 때 호출한다. 오늘(Asia/Seoul)을 소진일로 본다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping  잔여나 상태가 바뀐 매핑
     * @return 확정한 매핑 수
     */
    @Transactional
    public int confirmAfterSessionPassClosed(String tenantId, ConsultantClientMapping mapping) {
        if (mapping == null || mapping.isMonthlySubscription() || mapping.getClient() == null) {
            return 0;
        }
        return confirm(tenantId, mapping.getClient().getId(), Trigger.CLOSURE, null);
    }

    /**
     * {@link #confirmAfterSessionPassClosed(String, ConsultantClientMapping)} 의 ID 버전.
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     * @return 확정한 매핑 수
     */
    @Transactional
    public int confirmAfterSessionPassClosed(String tenantId, Long mappingId) {
        if (!StringUtils.hasText(tenantId) || mappingId == null) {
            return 0;
        }
        return mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .map(mapping -> confirmAfterSessionPassClosed(tenantId, mapping))
                .orElse(0);
    }

    /**
     * 회기가 돌아오지 않는 예약 취소 뒤 호출한다.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 확정한 매핑 수
     */
    @Transactional
    public int confirmAfterBookingCancelled(String tenantId, Long clientId) {
        return confirm(tenantId, clientId, Trigger.CLOSURE, null);
    }

    /**
     * 다른 경로로 회기권이 끝나 대기로 남은 월 정액을 확정한다. 소진일은 회기권 기록에서 찾는다.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 확정한 매핑 수
     */
    @Transactional
    public int reconcile(String tenantId, Long clientId) {
        return confirm(tenantId, clientId, Trigger.RECONCILE, null);
    }

    /**
     * @param tenantId 테넌트 ID
     * @return 대기 월 정액이 있는 내담자 ID
     */
    @Transactional(readOnly = true)
    public List<Long> findClientIdsWithDeferred(String tenantId) {
        return mappingRepository.findClientIdsWithDeferredUsagePeriod(
                tenantId, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, DEFERRED_STATUSES);
    }

    private enum Trigger { COMPLETION, CLOSURE, RECONCILE }

    private int confirm(String tenantId, Long clientId, Trigger trigger, Schedule completing) {
        if (!StringUtils.hasText(tenantId) || clientId == null) {
            return 0;
        }
        List<ConsultantClientMapping> deferred = deferredOf(tenantId, clientId);
        if (deferred.isEmpty()) {
            return 0;
        }
        // 같은 내담자의 확정과 환불이 겹치지 않도록 대기 매핑을 먼저 잠근다.
        deferred.forEach(mappingRepository::refreshWithLock);
        List<ConsultantClientMapping> targets = deferred.stream().filter(this::isConfirmable).toList();
        if (targets.isEmpty()) {
            return 0;
        }

        List<ConsultantClientMapping> passes = sessionPassesOf(tenantId, clientId);
        if (remainingOf(passes) > 0) {
            return 0;
        }
        List<Long> bookedPassIds = passes.stream()
                .filter(m -> BOOKED_PASS_STATUSES.contains(m.getStatus()))
                .map(ConsultantClientMapping::getId)
                .toList();
        List<Schedule> history = bookedPassIds.isEmpty() ? List.of()
                : scheduleRepository.findOccupyingSchedulesByMappingIds(tenantId, bookedPassIds,
                        ScheduleStatus.occupyingStatusesForConsultationScheduleHistory());
        Long completingId = completing != null ? completing.getId() : null;
        boolean hasOpenBooking = history.stream()
                .anyMatch(s -> s.getStatus() != ScheduleStatus.COMPLETED && !Objects.equals(s.getId(), completingId));
        if (hasOpenBooking) {
            return 0;
        }

        LocalDate lastSession = lastSessionDate(history, completing, bookedPassIds);
        int confirmed = 0;
        for (ConsultantClientMapping mapping : targets) {
            LocalDate exhaustedOn = exhaustedOn(trigger, lastSession, passes, mapping);
            if (confirmOne(tenantId, clientId, mapping, startAfter(exhaustedOn))) {
                confirmed++;
            }
        }
        return confirmed;
    }

    private LocalDate exhaustedOn(Trigger trigger, LocalDate lastSession, List<ConsultantClientMapping> passes,
            ConsultantClientMapping deferred) {
        LocalDate today = today();
        LocalDate assignedOn = dateOf(deferred.getAssignedAt());
        LocalDate base;
        switch (trigger) {
            case CLOSURE:
                return today;
            case COMPLETION:
                base = MonthlySubscriptionConstants.DEFERRED_START_USES_CONSULTATION_DATE ? lastSession : today;
                break;
            case RECONCILE:
                base = Stream.concat(Stream.of(lastSession), passes.stream().map(this::closedOn))
                        .filter(Objects::nonNull)
                        .max(Comparator.naturalOrder())
                        .filter(date -> !date.isAfter(today))
                        .orElse(today);
                break;
            default:
                throw new IllegalStateException("Unhandled trigger: " + trigger);
        }
        if (base == null) {
            return today;
        }
        // 배정 전 상담을 뒤늦게 완료해도 배정일보다 앞서 시작하지 않는다.
        return assignedOn != null && base.isBefore(assignedOn) ? assignedOn : base;
    }

    private LocalDate closedOn(ConsultantClientMapping pass) {
        if (pass.getStatus() == MappingStatus.ACTIVE) {
            return null;
        }
        return dateOf(pass.getTerminatedAt() != null ? pass.getTerminatedAt() : pass.getEndDate());
    }

    private static LocalDate lastSessionDate(List<Schedule> history, Schedule completing, List<Long> passIds) {
        Stream<LocalDate> dates = history.stream().map(Schedule::getDate);
        if (completing != null && completing.getMappingId() != null && passIds.contains(completing.getMappingId())) {
            dates = Stream.concat(dates, Stream.of(completing.getDate()));
        }
        return dates.filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
    }

    private boolean confirmOne(String tenantId, Long clientId, ConsultantClientMapping mapping, LocalDate start) {
        if (mapping.getConsultant() == null) {
            return false;
        }
        Long consultantId = mapping.getConsultant().getId();
        List<ConsultantClientMapping> family =
                MonthlySubscriptionTransferFamily.of(mappingRepository, tenantId, mapping);
        Set<Long> familyIds = Set.copyOf(family.stream().map(ConsultantClientMapping::getId).toList());
        Integer weekday = mapping.getConsultationWeekday();

        MonthlySubscriptionPlan plan = MonthlySubscriptionPlanResolver.resolve(
                mappingRepository, tenantId, consultantId, clientId, start, weekday);
        List<ConsultantClientMapping> overlapping = MonthlySubscriptionPlanResolver.findOverlapping(
                mappingRepository, tenantId, consultantId, clientId, plan, familyIds);
        while (!overlapping.isEmpty()) {
            LocalDate lastEnd = overlapping.stream().map(ConsultantClientMapping::getUsagePeriodEnd)
                    .max(Comparator.naturalOrder()).orElseThrow();
            plan = MonthlySubscriptionPlanResolver.resolve(
                    mappingRepository, tenantId, consultantId, clientId, startAfter(lastEnd), weekday);
            overlapping = MonthlySubscriptionPlanResolver.findOverlapping(
                    mappingRepository, tenantId, consultantId, clientId, plan, familyIds);
        }

        // 대기 중 상담사를 바꿨으면 이전 매핑에도 같은 기간을 적어 환불·주 1회 판정이 한 묶음으로 남게 한다.
        for (ConsultantClientMapping member : family) {
            if (member.getId().equals(mapping.getId())) {
                continue;
            }
            member.setUsagePeriodStart(plan.periodStart());
            member.setUsagePeriodEnd(plan.periodEnd());
            member.setUsagePeriodAnchorDay(plan.anchorDay());
            mappingRepository.save(member);
        }
        // 입금 전에는 잔여가 0이다. 이미 채워진 경우에만 확정 회기 수로 맞춘다.
        boolean charged = mapping.getRemainingSessions() > 0;
        plan.applyTo(mapping);
        if (charged) {
            mapping.setRemainingSessions(MappingSessionCountInvariant.unusedSessionsOf(mapping));
        }
        mappingRepository.save(mapping);
        log.info("대기 월 정액 이용 기간 확정: tenantId={}, mappingId={}, start={}, end={}, sessions={}",
                tenantId, mapping.getId(), plan.periodStart(), plan.periodEnd(), plan.totalSessions());
        return true;
    }

    private boolean isConfirmable(ConsultantClientMapping mapping) {
        return mapping.isUsagePeriodDeferred() && DEFERRED_STATUSES.contains(mapping.getStatus())
                && mapping.getPaymentStatus() != PaymentStatus.REFUNDED;
    }

    private List<ConsultantClientMapping> deferredOf(String tenantId, Long clientId) {
        return mappingRepository.findDeferredUsagePeriodMappings(
                tenantId, clientId, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, DEFERRED_STATUSES);
    }

    private List<ConsultantClientMapping> sessionPassesOf(String tenantId, Long clientId) {
        return mappingRepository.findAllByTenantIdAndClientIdWithDetails(tenantId, clientId).stream()
                .filter(m -> !Boolean.TRUE.equals(m.getIsDeleted()))
                .filter(m -> m.getStatus() != null && !m.isMonthlySubscription())
                .filter(m -> PaymentTimingConstants.usesSessionPackRemainingGate(m.getPaymentTiming()))
                .toList();
    }

    private static int remainingOf(List<ConsultantClientMapping> passes) {
        return passes.stream()
                .filter(m -> DEFERRING_PASS_STATUSES.contains(m.getStatus()))
                .mapToInt(ConsultantClientMapping::getRemainingSessions)
                .sum();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(MonthlySubscriptionConstants.DEFERRED_START_ZONE));
    }

    private static LocalDate startAfter(LocalDate date) {
        return date.plusDays(MonthlySubscriptionConstants.DEFERRED_START_OFFSET_DAYS);
    }

    private static LocalDate dateOf(LocalDateTime dateTime) {
        return dateTime != null ? dateTime.toLocalDate() : null;
    }
}
