package com.coresolution.consultation.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.support.MonthlySubscriptionPlanResolver;
import com.coresolution.consultation.util.MappingSessionCountInvariant;
import com.coresolution.consultation.util.MonthlySubscriptionPlan;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회기권 잔여가 남아 있을 때 배정한 월 정액의 이용 시작일을 미뤄 두고, 회기권이 비면 시작일을 확정한다.
 *
 * <p>날짜는 Asia/Seoul({@link ReservationSmsBusinessHours#ZONE_SEOUL}) 기준이다. 테스트는
 * {@link #useClock(Clock)} 으로 고정한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-31
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonthlySubscriptionDeferredStartService {

    private static final Set<MappingStatus> DEFERRED_LIVE_STATUSES = EnumSet.of(
            MappingStatus.PENDING_PAYMENT,
            MappingStatus.PAYMENT_CONFIRMED,
            MappingStatus.DEPOSIT_PENDING,
            MappingStatus.DEPOSIT_CONFIRMED,
            MappingStatus.ACTIVE,
            MappingStatus.INACTIVE,
            MappingStatus.SUSPENDED);

    private final ConsultantClientMappingRepository mappingRepository;
    private final ScheduleRepository scheduleRepository;

    private Clock clock = Clock.system(ReservationSmsBusinessHours.ZONE_SEOUL);

    /**
     * 테스트용 고정 Clock.
     *
     * @param clock Asia/Seoul 등 판정에 쓸 시계
     */
    void useClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.system(ReservationSmsBusinessHours.ZONE_SEOUL);
    }

    /**
     * 같은 테넌트·내담자의 ACTIVE 회기권 잔여 합.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 잔여 합 (없으면 0)
     */
    @Transactional(readOnly = true)
    public int sumActiveSessionPassRemaining(String tenantId, Long clientId) {
        if (tenantId == null || clientId == null) {
            return 0;
        }
        Long sum = mappingRepository.sumActiveSessionPassRemainingSessions(tenantId, clientId);
        return sum == null ? 0 : Math.toIntExact(sum);
    }

    /**
     * 회기권 잔여가 남아 월 정액 시작을 미뤄야 하는지.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 잔여 &gt; 0 이면 true
     */
    @Transactional(readOnly = true)
    public boolean shouldDeferPeriodStart(String tenantId, Long clientId) {
        return sumActiveSessionPassRemaining(tenantId, clientId) > 0;
    }

    /**
     * 회기권 잔여가 0이고, 아직 끝나지 않은 회기권 점유 일정이 없을 때 true.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 시작일을 확정할 수 있으면 true
     */
    @Transactional(readOnly = true)
    public boolean isReadyToConfirm(String tenantId, Long clientId) {
        return sumActiveSessionPassRemaining(tenantId, clientId) == 0
                && !hasOpenSessionPassOccupying(tenantId, clientId);
    }

    /**
     * 미완료 회기권 점유 일정(예약·확정·진행·가예약)이 있는지.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 있으면 true
     */
    @Transactional(readOnly = true)
    public boolean hasOpenSessionPassOccupying(String tenantId, Long clientId) {
        List<Long> sessionPassIds = mappingRepository.findSessionPassMappingIdsByTenantIdAndClientId(
                tenantId, clientId);
        if (sessionPassIds == null || sessionPassIds.isEmpty()) {
            return false;
        }
        return scheduleRepository.countByMappingIdsAndStatuses(
                tenantId, sessionPassIds, ScheduleStatus.occupyingStatusesForProvisionalMapping()) > 0;
    }

    /**
     * 시작일이 아직 없는 월 정액(대기) 목록.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 대기 중 월 정액
     */
    @Transactional(readOnly = true)
    public List<ConsultantClientMapping> findDeferredMonthlies(String tenantId, Long clientId) {
        return mappingRepository.findDeferredMonthlySubscriptions(tenantId, clientId, DEFERRED_LIVE_STATUSES);
    }

    /**
     * 회기권이 비었을 때 대기 중 월 정액의 이용 시작일을 확정한다.
     *
     * @param tenantId    테넌트 ID
     * @param clientId    내담자 사용자 ID
     * @param periodStart 확정할 시작일 (보통 마지막 회기 완료일 다음 날 또는 오늘 다음 날)
     * @return 확정한 매핑 수
     */
    @Transactional(rollbackFor = Exception.class)
    public int confirmDeferredStarts(String tenantId, Long clientId, LocalDate periodStart) {
        if (tenantId == null || clientId == null || periodStart == null) {
            return 0;
        }
        if (!isReadyToConfirm(tenantId, clientId)) {
            return 0;
        }
        int confirmed = 0;
        for (ConsultantClientMapping deferred : findDeferredMonthlies(tenantId, clientId)) {
            if (confirmOne(tenantId, deferred, periodStart)) {
                confirmed++;
            }
        }
        return confirmed;
    }

    /**
     * 환불·취소 등으로 회기권이 비었을 때, Asia/Seoul 기준 내일로 시작일을 확정한다.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 확정한 매핑 수
     */
    @Transactional(rollbackFor = Exception.class)
    public int confirmDeferredStartsFromTomorrow(String tenantId, Long clientId) {
        return confirmDeferredStarts(tenantId, clientId, LocalDate.now(clock).plusDays(1));
    }

    /**
     * 회기권 일정이 완료된 뒤, 그 상담일 다음 날로 시작일을 확정한다.
     *
     * @param tenantId         테넌트 ID
     * @param clientId         내담자 사용자 ID
     * @param completedOnDate  완료된 상담일
     * @return 확정한 매핑 수
     */
    @Transactional(rollbackFor = Exception.class)
    public int confirmDeferredStartsAfterCompletion(
            String tenantId, Long clientId, LocalDate completedOnDate) {
        if (completedOnDate == null) {
            return confirmDeferredStartsFromTomorrow(tenantId, clientId);
        }
        return confirmDeferredStarts(tenantId, clientId, completedOnDate.plusDays(1));
    }

    private boolean confirmOne(String tenantId, ConsultantClientMapping mapping, LocalDate periodStart) {
        if (mapping == null || !mapping.isUsagePeriodDeferred()) {
            return false;
        }
        if (mapping.getPaymentStatus() == PaymentStatus.REFUNDED) {
            return false;
        }
        Integer weekday = mapping.getConsultationWeekday();
        if (weekday == null) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_WEEKDAY_REQUIRED);
        }
        Long consultantId = mapping.getConsultant() != null ? mapping.getConsultant().getId() : null;
        Long clientId = mapping.getClient() != null ? mapping.getClient().getId() : null;
        if (consultantId == null || clientId == null) {
            return false;
        }
        MonthlySubscriptionPlan plan = MonthlySubscriptionPlanResolver.resolve(
                mappingRepository, tenantId, consultantId, clientId, periodStart, weekday);
        MonthlySubscriptionPlanResolver.requireNoOverlap(
                mappingRepository, tenantId, consultantId, clientId, plan,
                mapping.getId() != null ? Set.of(mapping.getId()) : Set.of());
        plan.applyTo(mapping);
        int used = MappingSessionCountInvariant.nullToZero(mapping.getUsedSessions());
        int remaining = Math.max(0, plan.totalSessions() - used);
        if (mapping.getStatus() == MappingStatus.ACTIVE
                || mapping.getStatus() == MappingStatus.DEPOSIT_PENDING
                || mapping.getStatus() == MappingStatus.DEPOSIT_CONFIRMED) {
            mapping.setRemainingSessions(remaining);
        }
        if (mapping.getStatus() == MappingStatus.SESSIONS_EXHAUSTED && remaining > 0) {
            mapping.setStatus(MappingStatus.ACTIVE);
            mapping.setEndDate(null);
            mapping.setRemainingSessions(remaining);
        }
        mappingRepository.save(mapping);
        log.info("월 정액 이용 시작일 확정: mappingId={}, start={}, end={}, sessions={}",
                mapping.getId(), plan.periodStart(), plan.periodEnd(), plan.totalSessions());
        return true;
    }

    /**
     * 대기 배정용 — 시작일·회기 수 없이 요일만 저장한다.
     *
     * @param mapping 새 매핑
     * @param weekday 상담 요일 ISO 1~7
     */
    public static void applyDeferredAssignment(ConsultantClientMapping mapping, int weekday) {
        Objects.requireNonNull(mapping, "mapping");
        if (weekday < 1 || weekday > 7) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_WEEKDAY_INVALID);
        }
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(null);
        mapping.setUsagePeriodEnd(null);
        mapping.setUsagePeriodAnchorDay(null);
        mapping.setConsultationWeekday(weekday);
        mapping.setTotalSessions(0);
    }

}
