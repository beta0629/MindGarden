package com.coresolution.consultation.dto;

import java.time.LocalDate;

import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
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

    /** 이용 시작일. 내담자를 함께 보내 회기권 소진 후 시작인지 확인할 때만 비울 수 있다. */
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

    /**
     * @return 시작일이 있거나, 대기 여부를 확인할 내담자가 있으면 true
     */
    @JsonIgnore
    @AssertTrue(message = MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED)
    public boolean isUsagePeriodStartPresent() {
        return usagePeriodStart != null || clientId != null;
    }
}
