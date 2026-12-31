package com.coresolution.consultation.dto;

import java.time.LocalDate;

import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 월 정액 배정 미리보기 요청.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MonthlySubscriptionPreviewRequest {

    /** 선택한 패키지의 공통코드 값. */
    @NotBlank(message = MonthlySubscriptionMessages.MSG_PREVIEW_PACKAGE_REQUIRED)
    private String packageCode;

    @NotNull(message = MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED)
    private LocalDate usagePeriodStart;

    /** 상담 요일. ISO 1=월 .. 7=일. null 이면 이어지는 직전 월 정액의 요일, 없으면 시작일의 요일. */
    @Min(value = MonthlySubscriptionConstants.MIN_CONSULTATION_WEEKDAY,
            message = MonthlySubscriptionMessages.MSG_WEEKDAY_INVALID)
    @Max(value = MonthlySubscriptionConstants.MAX_CONSULTATION_WEEKDAY,
            message = MonthlySubscriptionMessages.MSG_WEEKDAY_INVALID)
    private Integer consultationWeekday;

    /** 상담사 사용자 ID. 내담자와 함께 보내면 직전 월 정액에 이어지는 기간을 배정 생성과 같게 계산한다. */
    private Long consultantId;

    /** 내담자 사용자 ID. */
    private Long clientId;
}
