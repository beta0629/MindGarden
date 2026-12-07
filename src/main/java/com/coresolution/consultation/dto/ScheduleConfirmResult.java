package com.coresolution.consultation.dto;

import com.coresolution.consultation.entity.Schedule;

/**
 * 일정 확정 결과. {@code transitioned} 가 true 일 때만 이번 호출에서 BOOKED→CONFIRMED 등
 * 실제 상태 전이가 일어났다(이미 CONFIRMED 멱등 재호출이면 false).
 *
 * @param schedule     확정된(또는 이미 확정이었던) 스케줄
 * @param transitioned 이번 호출에서 상태가 전이했는지
 * @author MindGarden
 * @since 2026-12-07
 */
public record ScheduleConfirmResult(Schedule schedule, boolean transitioned) {
}
