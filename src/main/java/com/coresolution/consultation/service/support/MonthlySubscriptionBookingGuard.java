package com.coresolution.consultation.service.support;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.dto.MonthlySubscriptionSlot;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.MonthlySubscriptionMappingResolver;
import com.coresolution.consultation.util.MonthlySubscriptionPeriodCalculator;

/**
 * 월 정액 예약 규칙: 이용 기간 안에서만, 한 주(월~일)에 한 번만 예약한다. 회기권에는 적용하지 않는다.
 *
 * <ul>
 *   <li>주마다 예약 권리가 하나 있다. 내담자 사정·기타·구분 없는 취소는 그 주의 권리를 그대로 두므로 같은 주에
 *       다시 예약할 수 있다.</li>
 *   <li>센터 사정으로 취소하면 그 주의 권리가 보충 권리로 바뀐다. 이용 기간 안이면 이미 예약이 있는 주에도 한 번
 *       더 예약할 수 있고, 그 예약에 취소된 일정 ID
 *       ({@link com.coresolution.consultation.entity.Schedule#getReplacementForScheduleId()})를 기록한다.</li>
 *   <li>보충 권리는 그것을 쓴 예약이 점유하는 동안만 사용된 것이다. 보충 예약이 취소되면 취소 구분과 관계없이 원래
 *       권리로 돌아가며, 보충 예약의 취소가 새 권리를 만들지는 않는다.</li>
 * </ul>
 *
 * <p>상담사를 바꿔 이어진 매핑의 일정도 함께 센다({@link MonthlySubscriptionTransferFamily}).</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionBookingGuard {

    private MonthlySubscriptionBookingGuard() {
    }

    /**
     * 예약 판단 결과.
     *
     * @param blockReason              예약할 수 없는 사유 (사용자 안내 문구). 예약할 수 있으면 null
     * @param replacementForScheduleId 보충 권리를 쓰면 대신하는 센터 사정 취소 일정 ID, 아니면 null
     */
    public record Decision(String blockReason, Long replacementForScheduleId) {

        private static final Decision ALLOWED = new Decision(null, null);

        /**
         * 예약할 수 없는지.
         *
         * @return 사유가 있으면 true
         */
        public boolean isBlocked() {
            return blockReason != null;
        }
    }

    /**
     * 상담일이 이용 기간 안인지 확인한다.
     *
     * @param mapping 매핑 (null·회기권이면 통과)
     * @param date    상담일
     * @throws IllegalStateException 월 정액이고 이용 기간 밖인 경우
     */
    public static void requireWithinPeriod(ConsultantClientMapping mapping, LocalDate date) {
        if (mapping != null && !MonthlySubscriptionMappingResolver.isUsableOn(mapping, date)) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        }
    }

    /**
     * 매핑을 잠그고 상담일에 예약할 수 있는지 확인한다. 같은 월 정액의 동시 예약은 이 잠금으로 차례대로 처리된다.
     *
     * @param mappingRepository  매핑 저장소
     * @param scheduleRepository 일정 저장소
     * @param tenantId           테넌트 ID
     * @param mapping            매핑 (null·회기권이면 통과)
     * @param date               상담일
     * @param excludeScheduleId  셈에서 뺄 일정 (옮기는 일정 자신, 없으면 null)
     * @return 일정에 기록할 보충 대상 일정 ID. 보충 예약이 아니면 null
     * @throws IllegalStateException 이용 기간 밖이거나 그 주에 쓸 수 있는 예약 권리가 없는 경우
     */
    public static Long requireBookable(
            ConsultantClientMappingRepository mappingRepository,
            ScheduleRepository scheduleRepository,
            String tenantId,
            ConsultantClientMapping mapping,
            LocalDate date,
            Long excludeScheduleId) {
        Decision decision = decideWithLock(
                mappingRepository, scheduleRepository, tenantId, mapping, date, excludeScheduleId);
        if (decision.isBlocked()) {
            throw new IllegalStateException(decision.blockReason());
        }
        return decision.replacementForScheduleId();
    }

    /**
     * {@link #requireBookable} 과 같은 확인을 하되 예외 대신 결과로 돌려준다.
     *
     * @param mappingRepository  매핑 저장소
     * @param scheduleRepository 일정 저장소
     * @param tenantId           테넌트 ID
     * @param mapping            매핑 (null·회기권이면 통과)
     * @param date               상담일
     * @param excludeScheduleId  셈에서 뺄 일정
     * @return 판단 결과
     */
    public static Decision decideWithLock(
            ConsultantClientMappingRepository mappingRepository,
            ScheduleRepository scheduleRepository,
            String tenantId,
            ConsultantClientMapping mapping,
            LocalDate date,
            Long excludeScheduleId) {
        if (mapping == null || !mapping.isMonthlySubscription()) {
            return Decision.ALLOWED;
        }
        List<ConsultantClientMapping> family =
                MonthlySubscriptionTransferFamily.of(mappingRepository, tenantId, mapping);
        // 상담사를 바꾼 월 정액은 어느 매핑으로 들어와도 처음 매핑을 먼저 잠가 순서를 맞춘다.
        ConsultantClientMapping first = family.get(0);
        if (first != mapping) {
            mappingRepository.refreshWithLock(first);
        }
        mappingRepository.refreshWithLock(mapping);
        if (mapping.isUsagePeriodDeferred()) {
            return new Decision(MonthlySubscriptionMessages.MSG_DEFERRED_NOT_BOOKABLE, null);
        }
        if (!MonthlySubscriptionMappingResolver.isUsableOn(mapping, date)) {
            return new Decision(MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD, null);
        }
        return decide(scheduleRepository.findMonthlySubscriptionSlotsForUpdate(
                tenantId, family.stream().map(ConsultantClientMapping::getId).toList(),
                ScheduleStatus.occupyingStatusesForConsultationScheduleHistory(), ScheduleCancellationCategory.CENTER,
                mapping.getUsagePeriodStart(), mapping.getUsagePeriodEnd()), date, excludeScheduleId);
    }

    /**
     * 그 주에 예약할 수 없는 사유를 잠금 없이 확인한다. 화면 후보 표시·미리보기용이다.
     *
     * @param mappingRepository  매핑 저장소
     * @param scheduleRepository 일정 저장소
     * @param tenantId           테넌트 ID
     * @param mapping            매핑 (회기권이거나 상담일이 이용 기간 밖이면 항상 null)
     * @param date               상담일
     * @param excludeScheduleId  셈에서 뺄 일정
     * @return 사용자 안내 문구. 예약할 수 있으면 null
     */
    public static String findWeekBlockReason(
            ConsultantClientMappingRepository mappingRepository,
            ScheduleRepository scheduleRepository,
            String tenantId,
            ConsultantClientMapping mapping,
            LocalDate date,
            Long excludeScheduleId) {
        if (!mapping.isMonthlySubscription() || !MonthlySubscriptionMappingResolver.isUsableOn(mapping, date)) {
            return null;
        }
        return decide(scheduleRepository.findMonthlySubscriptionSlots(
                tenantId, MonthlySubscriptionTransferFamily.idsOf(mappingRepository, tenantId, mapping),
                ScheduleStatus.occupyingStatusesForConsultationScheduleHistory(), ScheduleCancellationCategory.CENTER,
                mapping.getUsagePeriodStart(), mapping.getUsagePeriodEnd()), date, excludeScheduleId).blockReason();
    }

    private static Decision decide(List<MonthlySubscriptionSlot> slots, LocalDate date, Long excludeScheduleId) {
        LocalDate week = MonthlySubscriptionPeriodCalculator.weekStart(date);
        List<MonthlySubscriptionSlot> others = slots.stream()
                .filter(slot -> slot.occupies() && !slot.id().equals(excludeScheduleId))
                .toList();
        Set<Long> usedRights = others.stream()
                .map(MonthlySubscriptionSlot::replacementForScheduleId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        // 취소를 되돌리는 일정은 아직 쓰지 않은 자기 권리를 되찾으므로 보충 권리로 세지 않는다.
        List<MonthlySubscriptionSlot> rights = slots.stream()
                .filter(slot -> !slot.occupies() && slot.replacementForScheduleId() == null)
                .filter(slot -> !slot.id().equals(excludeScheduleId) || usedRights.contains(slot.id()))
                .toList();

        boolean weekRightUsed = others.stream()
                .anyMatch(slot -> slot.replacementForScheduleId() == null && isInWeek(slot, week));
        boolean weekRightConverted = rights.stream().anyMatch(slot -> isInWeek(slot, week))
                || slots.stream().anyMatch(slot -> usedRights.contains(slot.id()) && isInWeek(slot, week));
        if (!weekRightUsed && !weekRightConverted) {
            return Decision.ALLOWED;
        }
        Optional<MonthlySubscriptionSlot> replaceable = rights.stream()
                .filter(slot -> !usedRights.contains(slot.id()))
                .min(Comparator.comparing((MonthlySubscriptionSlot slot) -> !isInWeek(slot, week))
                        .thenComparing(MonthlySubscriptionSlot::date)
                        .thenComparing(MonthlySubscriptionSlot::id));
        if (replaceable.isPresent()) {
            return new Decision(null, replaceable.get().id());
        }
        return new Decision(others.stream().anyMatch(slot -> isInWeek(slot, week))
                ? MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED
                : MonthlySubscriptionMessages.MSG_CENTER_CANCELLATION_ALREADY_REPLACED, null);
    }

    private static boolean isInWeek(MonthlySubscriptionSlot slot, LocalDate weekStart) {
        return MonthlySubscriptionPeriodCalculator.weekStart(slot.date()).equals(weekStart);
    }
}
