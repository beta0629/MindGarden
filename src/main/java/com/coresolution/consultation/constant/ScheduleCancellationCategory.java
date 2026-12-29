package com.coresolution.consultation.constant;

/**
 * 일정 취소 구분 ({@code schedules.cancellation_category}). 기존 취소 일정은 null 이며 추정해 채우지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public enum ScheduleCancellationCategory {

    /** 센터 사정. */
    CENTER,

    /** 내담자 사정. */
    CLIENT,

    /** 기타. */
    OTHER
}
