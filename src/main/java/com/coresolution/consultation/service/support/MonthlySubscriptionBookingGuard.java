package com.coresolution.consultation.service.support;

import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.MonthlySubscriptionMappingResolver;
import com.coresolution.consultation.util.MonthlySubscriptionPeriodCalculator;

/**
 * 월 정액 예약 규칙: 이용 기간 안에서만, 한 주(월~일)에 한 번만 예약한다. 회기권에는 적용하지 않는다.
 *
 * <p>주당 횟수는 매핑에 묶인 점유 일정({@link ScheduleStatus#occupyingStatusesForConsultationScheduleHistory()})으로
 * 센다. 센터 사정으로 취소된 주는 이용 기간 안에서 한 번 다시 예약할 수 있다. 내담자 사정·기타·구분 없는 취소가
 * 하나라도 있는 주는 그 주의 예약을 이미 쓴 것으로 보고 다시 예약하지 않는다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionBookingGuard {

    private MonthlySubscriptionBookingGuard() {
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
     * 매핑을 잠그고 상담일에 예약할 수 있는지 확인한다. 같은 매핑의 동시 예약은 이 잠금으로 차례대로 처리된다.
     *
     * @param mappingRepository  매핑 저장소
     * @param scheduleRepository 일정 저장소
     * @param tenantId           테넌트 ID
     * @param mapping            매핑 (null·회기권이면 통과)
     * @param date               상담일
     * @param excludeScheduleId  주당 횟수에서 뺄 일정 (옮기는 일정 자신, 없으면 null)
     * @throws IllegalStateException 이용 기간 밖이거나, 같은 주에 다른 예약 또는 센터 사정이 아닌 취소가 있는 경우
     */
    public static void requireBookable(
            ConsultantClientMappingRepository mappingRepository,
            ScheduleRepository scheduleRepository,
            String tenantId,
            ConsultantClientMapping mapping,
            LocalDate date,
            Long excludeScheduleId) {
        if (mapping == null || !mapping.isMonthlySubscription()) {
            return;
        }
        mappingRepository.refreshWithLock(mapping);
        requireWithinPeriod(mapping, date);
        LocalDate from = MonthlySubscriptionPeriodCalculator.weekStart(date);
        LocalDate to = MonthlySubscriptionPeriodCalculator.weekEnd(date);
        String blockReason = weekBlockReason(
                scheduleRepository.findIdsByMappingAndDateBetweenForUpdate(
                        tenantId, mapping.getId(),
                        ScheduleStatus.occupyingStatusesForConsultationScheduleHistory(), from, to),
                () -> scheduleRepository.findCancelledIdsNotInCategoryForUpdate(
                        tenantId, mapping.getId(), ScheduleCancellationCategory.CENTER, from, to),
                excludeScheduleId);
        if (blockReason != null) {
            throw new IllegalStateException(blockReason);
        }
    }

    /**
     * 같은 주에 예약할 수 없는 사유를 잠금 없이 확인한다. 화면 후보 표시·미리보기용이다.
     *
     * @param scheduleRepository 일정 저장소
     * @param tenantId           테넌트 ID
     * @param mapping            매핑 (회기권이면 항상 null)
     * @param date               상담일
     * @param excludeScheduleId  뺄 일정
     * @return 사용자 안내 문구. 예약할 수 있으면 null
     */
    public static String findWeekBlockReason(
            ScheduleRepository scheduleRepository,
            String tenantId,
            ConsultantClientMapping mapping,
            LocalDate date,
            Long excludeScheduleId) {
        if (!mapping.isMonthlySubscription() || date == null) {
            return null;
        }
        LocalDate from = MonthlySubscriptionPeriodCalculator.weekStart(date);
        LocalDate to = MonthlySubscriptionPeriodCalculator.weekEnd(date);
        return weekBlockReason(
                scheduleRepository.findIdsByMappingAndDateBetween(
                        tenantId, mapping.getId(),
                        ScheduleStatus.occupyingStatusesForConsultationScheduleHistory(), from, to),
                () -> scheduleRepository.findCancelledIdsNotInCategory(
                        tenantId, mapping.getId(), ScheduleCancellationCategory.CENTER, from, to),
                excludeScheduleId);
    }

    private static String weekBlockReason(
            List<Long> bookedIds, Supplier<List<Long>> nonCenterCancelledIds, Long excludeScheduleId) {
        if (bookedIds.stream().anyMatch(id -> !id.equals(excludeScheduleId))) {
            return MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED;
        }
        // 이미 그 주를 차지한 일정을 같은 주 안에서 옮기는 것은 다시 예약하는 것이 아니다.
        if (excludeScheduleId != null && bookedIds.contains(excludeScheduleId)) {
            return null;
        }
        return nonCenterCancelledIds.get().isEmpty()
                ? null : MonthlySubscriptionMessages.MSG_WEEK_CANCELLED_NOT_BY_CENTER;
    }
}
