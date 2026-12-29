package com.coresolution.consultation.service.support;

import java.time.LocalDate;
import java.util.List;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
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
 * 센다. 취소된 일정은 자리를 차지하지 않으므로 센터 사정으로 취소된 주에도 이용 기간 안에서 한 번 다시 예약할 수
 * 있고, 다시 예약한 뒤에는 추가 예약이 막힌다.</p>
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
     * @throws IllegalStateException 이용 기간 밖이거나 같은 주에 다른 예약이 있는 경우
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
        List<Long> booked = scheduleRepository.findIdsByMappingAndDateBetweenForUpdate(
                tenantId, mapping.getId(), ScheduleStatus.occupyingStatusesForConsultationScheduleHistory(),
                MonthlySubscriptionPeriodCalculator.weekStart(date),
                MonthlySubscriptionPeriodCalculator.weekEnd(date));
        if (hasOther(booked, excludeScheduleId)) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_WEEK_ALREADY_BOOKED);
        }
    }

    /**
     * 같은 주에 다른 예약이 있는지 잠금 없이 확인한다. 화면 후보 표시·미리보기용이다.
     *
     * @param scheduleRepository 일정 저장소
     * @param tenantId           테넌트 ID
     * @param mapping            매핑 (회기권이면 항상 false)
     * @param date               상담일
     * @param excludeScheduleId  뺄 일정
     * @return 다른 예약이 있으면 true
     */
    public static boolean isWeekBooked(
            ScheduleRepository scheduleRepository,
            String tenantId,
            ConsultantClientMapping mapping,
            LocalDate date,
            Long excludeScheduleId) {
        if (!mapping.isMonthlySubscription() || date == null) {
            return false;
        }
        return hasOther(scheduleRepository.findIdsByMappingAndDateBetween(
                tenantId, mapping.getId(), ScheduleStatus.occupyingStatusesForConsultationScheduleHistory(),
                MonthlySubscriptionPeriodCalculator.weekStart(date),
                MonthlySubscriptionPeriodCalculator.weekEnd(date)), excludeScheduleId);
    }

    private static boolean hasOther(List<Long> scheduleIds, Long excludeScheduleId) {
        return scheduleIds.stream().anyMatch(id -> !id.equals(excludeScheduleId));
    }
}
