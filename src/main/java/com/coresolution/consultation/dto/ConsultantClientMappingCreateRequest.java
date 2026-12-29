package com.coresolution.consultation.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 상담사-내담자 매핑 생성 요청 DTO
 *
 * <p>P0 핫픽스 2026-05-28: CheckoutSameDayModal 자동 진입 NPE 방어를 위해
 * 컨트롤러 단계에서 packageName / totalSessions / packagePrice 누락을 차단한다.
 * 합의서: docs/project-management/2026-05-28/OPTION_B_RESERVATION_FIRST_PLAN.md
 *
 * @author MindGarden
 * @version 1.1.0
 * @since 2025-11-20
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultantClientMappingCreateRequest {

    @NotNull(message = "상담사 ID는 필수입니다.")
    private Long consultantId;

    @NotNull(message = "내담자 ID는 필수입니다.")
    private Long clientId;

    private LocalDate startDate;

    private LocalDate endDate;

    private String status;

    private String notes;

    private String responsibility;

    private String specialConsiderations;

    private String assignedBy;

    // 입금 승인 시스템 관련 필드
    private String paymentStatus;

    @NotNull(message = "회기 수는 필수입니다.")
    @Min(value = 0, message = "회기 수는 0 이상이어야 합니다.")
    private Integer totalSessions;

    private Integer remainingSessions;

    @NotBlank(message = "패키지명은 필수입니다.")
    private String packageName;

    /**
     * 선택한 패키지의 공통코드 값 (선택). 있으면 이름 대신 이 코드로 이용 방식을 판정한다.
     * 이름이 바뀌거나 겹쳐도 정확하므로 새 화면은 이 값을 함께 보낸다.
     */
    private String packageCode;

    @NotNull(message = "패키지 가격은 필수입니다.")
    @Min(value = 0, message = "패키지 가격은 0 이상이어야 합니다.")
    private Long packagePrice;

    private Long paymentAmount;

    private String paymentMethod;

    private String paymentReference;

    private LocalDateTime paymentDate;

    private String approvedBy;

    // 매핑 생성 시 필요한 정보
    private String mappingType; // "NEW", "EXTENSION", "TRANSFER"

    private String paymentConfirmationNote; // 입금 확인 메모

    /**
     * 결제 방식 의도 (선택값).
     * <ul>
     *   <li>ADVANCE — 선납 입금 회기권 (기본/현행)</li>
     *   <li>SAME_DAY_CARD — 당일 방문 시 카드 결제 + 활성화 (옵션 B)</li>
     *   <li>INSTITUTION_LINK — 타기관 연계. 회기권·바우처와 별 파이프라인. 결제 주기는 후속</li>
     *   <li>null — 레거시/명시되지 않음 (서비스에서 ADVANCE 와 동등 취급)</li>
     * </ul>
     */
    private String paymentTiming;

    /**
     * 월 정액 이용 시작일 (월 정액 패키지에서만 사용).
     *
     * <p>월 정액의 회기 수·종료일은 이 값과 {@link #consultationWeekday} 로 서버가 계산하며,
     * {@link #totalSessions}·{@link #remainingSessions} 요청값은 사용하지 않는다(필수 검증만 유지). 이용 방식도 요청으로 받지 않고
     * 패키지 설정에서 읽는다.</p>
     */
    private LocalDate usagePeriodStart;

    /**
     * 월 정액 상담 요일. ISO 1=월 .. 7=일 (월 정액 패키지에서만 사용). 고르지 않으면 보내지 않는다 — 이어지는 직전
     * 월 정액의 요일, 없으면 시작일의 요일을 쓴다.
     */
    @Min(value = MonthlySubscriptionConstants.MIN_CONSULTATION_WEEKDAY,
            message = MonthlySubscriptionMessages.MSG_WEEKDAY_INVALID)
    @Max(value = MonthlySubscriptionConstants.MAX_CONSULTATION_WEEKDAY,
            message = MonthlySubscriptionMessages.MSG_WEEKDAY_INVALID)
    private Integer consultationWeekday;
}

