package com.coresolution.consultation.dto;

import java.time.LocalDate;

import com.coresolution.consultation.constant.ScheduleStatus;

/**
 * 월 정액 주 1회·보충 판단에 쓰는 일정 한 건.
 *
 * @param id                       일정 ID
 * @param date                     상담일
 * @param status                   상태
 * @param replacementForScheduleId 보충 예약이면 대신하는 센터 사정 취소 일정 ID, 아니면 null
 * @author CoreSolution
 * @since 2026-12-29
 */
public record MonthlySubscriptionSlot(
        Long id, LocalDate date, ScheduleStatus status, Long replacementForScheduleId) {

    /**
     * 그 주의 예약으로 세는 상태인지.
     *
     * @return 예약·완료 상태면 true
     */
    public boolean occupies() {
        return status.occupiesForConsultationScheduleHistory();
    }
}
