package com.coresolution.consultation.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import com.coresolution.consultation.util.MappingSessionsExhaustedRule;

 /**
 * 상담사-내담자 매핑 엔티티
 /**
 * 
 /**
 * @author MindGarden
 /**
 * @version 1.0.0
 /**
 * @since 2024-12-19
 */
@Entity
@Table(name = "consultant_client_mappings", indexes = {
    @Index(name = "idx_mapping_consultant", columnList = "consultant_id"),
    @Index(name = "idx_mapping_client", columnList = "client_id"),
    @Index(name = "idx_mapping_status", columnList = "status"),
    @Index(name = "idx_mapping_start_date", columnList = "start_date"),
    @Index(name = "idx_mapping_payment_status", columnList = "payment_status"),
    @Index(name = "idx_mapping_remaining_sessions", columnList = "remaining_sessions"),
    // Flyway V20260923_003 — DB source of truth; entity docs for hotspot list paging
    @Index(name = "idx_mapping_tenant_updated", columnList = "tenant_id, updated_at"),
    @Index(name = "idx_mapping_tenant_client_deleted", columnList = "tenant_id, is_deleted, client_id"),
    // Flyway V20261229_001 — 월 정액 기간 만료 배치 조회
    @Index(name = "idx_mapping_tenant_usage_period_status",
            columnList = "tenant_id, usage_type, usage_period_end, status"),
    // Flyway V20261229_001 — 상담사 변경 뒤 이어진 매핑 조회
    @Index(name = "idx_mapping_tenant_transferred_from",
            columnList = "tenant_id, transferred_from_mapping_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultantClientMapping extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consultant_id", nullable = false)
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private User consultant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    @JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
    private User client;

    @Column(name = "start_date", nullable = false)
    private LocalDateTime startDate;

    @Column(name = "end_date")
    private LocalDateTime endDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 50, nullable = false)
    private MappingStatus status = MappingStatus.PENDING_PAYMENT; // TEST WARNING

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", length = 50, nullable = false)
    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

    @Column(name = "total_sessions", nullable = false)
    private Integer totalSessions = 0; // 총 회기 수

    @Column(name = "remaining_sessions", nullable = false)
    private Integer remainingSessions = 0; // 남은 회기 수

    @Column(name = "used_sessions")
    private Integer usedSessions = 0; // 사용된 회기 수

    @Column(name = "package_name", length = 100)
    private String packageName; // 패키지명 (예: "10회기 패키지", "20회기 패키지")

    @Column(name = "package_price")
    private Long packagePrice; // 패키지 가격

    @Column(name = "payment_amount")
    private Long paymentAmount; // 실제 결제 금액

    @Column(name = "payment_date")
    private LocalDateTime paymentDate; // 결제일

    @Column(name = "payment_method", length = 50)
    private String paymentMethod; // 결제 방법 (CARD, BANK_TRANSFER, CASH 등)

    @Column(name = "payment_reference", length = 200)
    private String paymentReference; // 결제 참조번호

    /**
     * 결제 방식 의도. 매핑 생성 시점에 어떤 결제 흐름을 따를지 보존한다.
     * - ADVANCE: 선납 입금 회기권 (현행 기본 흐름)
     * - SAME_DAY_CARD: 당일 방문 시 카드 결제 + 활성화 (옵션 B)
     * - INSTITUTION_LINK: 타기관 연계. 회기 remainingSessions 파이프라인과 분리. 결제 주기는 고정하지 않음.
     * - NULL: 레거시 매핑 (마이그레이션 V20260606_006 이전 생성). 코드에서는 ADVANCE 와 동등하게 취급.
     */
    @Column(name = "payment_timing", length = 32)
    private String paymentTiming;

    @Column(name = "deposit_confirmed")
    private Boolean depositConfirmed = false; // 입금 확인 여부

    @Column(name = "admin_approval_date")
    private LocalDateTime adminApprovalDate; // 관리자 승인일

    @Column(name = "approved_by", length = 100)
    private String approvedBy; // 승인한 관리자

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "responsibility", length = 500)
    private String responsibility;

    @Column(name = "special_considerations", columnDefinition = "TEXT")
    private String specialConsiderations;

    @Column(name = "assigned_by", length = 100)
    private String assignedBy;

    @Column(name = "assigned_at")
    private LocalDateTime assignedAt;

    @Column(name = "termination_reason", length = 500)
    private String terminationReason;

    @Column(name = "terminated_by", length = 100)
    private String terminatedBy;

    @Column(name = "terminated_at")
    private LocalDateTime terminatedAt;

     /**
     * @Deprecated - 🚨 레거시 호환: 브랜치 코드 기반 필터링 사용 금지
     /**
     * 레거시 데이터 호환을 위해 필드 유지 (NULL 허용)
     /**
     * 새로운 코드에서는 사용하지 마세요. 테넌트 ID만 사용하세요.
      * @Deprecated - 표준화 2025-12-07: 브랜치 개념 제거됨
  * @Deprecated - 표준화 2025-12-07: 브랜치 개념 제거됨
  * @Deprecated - 표준화 2025-12-07: 브랜치 개념 제거됨
  * @Deprecated - 표준화 2025-12-07: 브랜치 개념 제거됨
 */
    @Column(name = "branch_code", length = 20)
    private String branchCode;
    
    @Column(name = "discount_code", length = 50)
    private String discountCode; // 할인 코드
    
    @Column(name = "discount_amount")
    private Long discountAmount; // 할인 금액
    
    @Column(name = "original_amount")
    private Long originalAmount; // 원래 금액
    
    @Column(name = "final_amount")
    private Long finalAmount; // 최종 금액
    
    @Column(name = "discount_applied_at")
    private LocalDateTime discountAppliedAt; // 할인 적용일

    /** 이용 방식. null 은 기존 회기권({@link ConsultationPackageUsageType#SESSION_PASS})과 동등. */
    @Enumerated(EnumType.STRING)
    @Column(name = "usage_type", length = 32)
    private ConsultationPackageUsageType usageType;

    @Column(name = "usage_period_start")
    private LocalDate usagePeriodStart; // 월 정액 이용 시작일

    @Column(name = "usage_period_end")
    private LocalDate usagePeriodEnd; // 월 정액 이용 종료일(포함)

    /** 최초 이용 시작일의 '일'(1~31). 말일 보정된 기간 뒤에도 원래 날짜로 돌아오도록 유지한다. */
    @Column(name = "usage_period_anchor_day")
    private Integer usagePeriodAnchorDay;

    @Column(name = "consultation_weekday")
    private Integer consultationWeekday; // 상담 요일 (java.time.DayOfWeek 값, 1=월 .. 7=일)

    /** 기간 만료로 소멸한 회기 수. 사용 회기와 구분하며, 소멸 처리한 적이 없으면 null. */
    @Column(name = "expired_sessions")
    private Integer expiredSessions;

    /** 상담사 변경으로 이어받은 이전 매핑 ID. 이전하지 않았거나 컬럼 추가 전에 옮긴 매핑은 null. */
    @JsonIgnore
    @Column(name = "transferred_from_mapping_id")
    private Long transferredFromMappingId;

    /** 월 정액 환불 산정용 1회기 기준 패키지 코드(배정 시점 스냅샷). */
    @Column(name = "refund_single_session_code", length = 64)
    private String refundSingleSessionCode;

    /** 월 정액 환불 산정용 1회 상담 금액(배정 시점 스냅샷, 원). */
    @Column(name = "refund_single_session_price")
    private Long refundSingleSessionPrice;

     /**
     * 매핑 상태 enum
     */
    public enum MappingStatus {
        PENDING_PAYMENT,        // 결제 대기
        PAYMENT_CONFIRMED,      // 결제 확인됨 (미수금 상태)
        DEPOSIT_PENDING,        // 입금 대기
        DEPOSIT_CONFIRMED,      // 입금 확인됨
        ACTIVE,                 // 활성 (승인 후)
        INACTIVE,               // 비활성
        SUSPENDED,              // 중단
        TERMINATED,             // 종료 (이관·병합·자연 종료 등)
        CANCELLED,              // 취소 (관리자 강제 종료·결제대기 취소 — TERMINATED와 구분)
        SESSIONS_EXHAUSTED;     // 회기 소진

        /**
         * 같은 상담사·내담자 쌍에 새 매핑을 만들 때 자동 종료하는 진행 중 상태.
         * 종료 상태(TERMINATED·CANCELLED·SESSIONS_EXHAUSTED)는 종료 시각·메모를 보존해야 하므로 넣지 않는다.
         * ACTIVE 는 추가 패키지로 이어지고, PENDING_PAYMENT·PAYMENT_CONFIRMED 는 사후 결제 대기라 제외한다.
         */
        public static final Set<MappingStatus> AUTO_TERMINATE_ON_NEW_MAPPING = Collections.unmodifiableSet(
                EnumSet.of(DEPOSIT_PENDING, DEPOSIT_CONFIRMED, INACTIVE, SUSPENDED));
    }

     /**
     * 결제 상태 enum
     */
    public enum PaymentStatus {
        PENDING,                    // 대기
        CONFIRMED,                  // 확인됨 (기존 호환성)
        PAY,                        // 결제 확인됨 (미수금 상태) - 최단
        DEP,                        // 입금 확인됨 (현금 수입) - 최단
        APPROVED,                   // 승인됨 (기존 호환성)
        REJECTED,                   // 거부됨
        REFUNDED                    // 환불됨
    }

     /**
     * 결제 확인 처리 (미수금 상태)
     */
    public void confirmPayment(String paymentMethod, String paymentReference) {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        this.paymentStatus = PaymentStatus.CONFIRMED;
        this.paymentMethod = paymentMethod;
        this.paymentReference = paymentReference;
        this.paymentDate = LocalDateTime.now();
        this.status = MappingStatus.PAYMENT_CONFIRMED;
    }
    
     /**
     * 입금 확인 처리 (현금 수입)
     */
    public void confirmDeposit(String depositReference) {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        if (this.paymentStatus != PaymentStatus.CONFIRMED && this.paymentStatus != PaymentStatus.PAY) {
            throw new IllegalStateException("결제 확인이 완료되지 않았습니다. 현재 상태: " + this.paymentStatus);
        }
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        this.paymentStatus = PaymentStatus.APPROVED;  // APPROVED 상태로 변경 (입금 확인됨)
        this.paymentReference = this.paymentReference + " (입금: " + depositReference + ")";
        this.depositConfirmed = true;  // 입금 확인 플래그 설정
        this.status = MappingStatus.DEPOSIT_PENDING;  // DEPOSIT_PENDING 상태로 변경 (관리자 승인 대기)
    }

     /**
     * 관리자 승인 (입금 확인 후 활성화)
     */
    public void approveByAdmin(String adminName) {
        if (this.status != MappingStatus.DEPOSIT_PENDING) {
            throw new IllegalStateException("입금 확인이 완료되지 않았습니다. 현재 상태: " + this.status);
        }
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        if (this.paymentStatus != PaymentStatus.APPROVED) {
            throw new IllegalStateException("결제 승인이 완료되지 않았습니다.");
        }
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        this.status = MappingStatus.ACTIVE;  // 최종 승인 후 활성화
        this.adminApprovalDate = LocalDateTime.now();
        this.approvedBy = adminName;
        this.startDate = LocalDateTime.now();
        // 입금 단계에서 DEPOSIT_PENDING 중 차감된 rem=0 은 규칙상 소진되지 않음 → 승인 직후 ACTIVE에서 소진 전이
        if (MappingSessionsExhaustedRule.shouldMarkExhausted(this.status, this.remainingSessions)) {
            this.status = MappingStatus.SESSIONS_EXHAUSTED;
            this.endDate = LocalDateTime.now();
        }
    }

     /**
     * 회기 사용
     */
    public void useSession() {
        if (this.remainingSessions <= 0) {
            throw new IllegalStateException("사용 가능한 회기가 없습니다.");
        }
        this.remainingSessions--;
        this.usedSessions++;
        
        if (MappingSessionsExhaustedRule.shouldMarkExhausted(this.status, this.remainingSessions)) {
            this.status = MappingStatus.SESSIONS_EXHAUSTED;
            this.endDate = LocalDateTime.now();
        }
    }

     /**
     * 회기 복원 (예약 취소 시 1회 복원). 소멸 처리가 끝난 월 정액은 되살리지 않는다.
     */
    public void restoreSession() {
        if (isExpirySettled() || this.usedSessions == null || this.usedSessions <= 0) {
            return;
        }
        this.usedSessions--;
        this.remainingSessions = (this.remainingSessions == null ? 0 : this.remainingSessions) + 1;
        if (this.status == MappingStatus.SESSIONS_EXHAUSTED) {
            this.status = MappingStatus.ACTIVE;
            this.endDate = null;
        }
    }

    /**
     * 상담사를 바꾸기 전 매핑의 예약이 취소돼 돌아온 회기를 이 매핑의 잔여로 받는다.
     *
     * @throws IllegalStateException 월 정액 매핑이 아닌 경우
     */
    public void receiveSessionReturnedBeforeTransfer() {
        if (!isMonthlySubscription()) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        }
        this.totalSessions = (this.totalSessions == null ? 0 : this.totalSessions) + 1;
        this.remainingSessions = getRemainingSessions() + 1;
        if (this.status == MappingStatus.SESSIONS_EXHAUSTED) {
            this.status = MappingStatus.ACTIVE;
            this.endDate = null;
        }
    }

    /**
     * 기존 패키지에 회기를 추가한다.
     *
     * <p>패키지명·패키지 가격·기존 결제 정보는 변경하지 않고 통합 회기 수만 증가시킨다.</p>
     *
     * @param additionalSessions 추가할 회기 수
     * @throws IllegalArgumentException 추가 회기 수가 1 미만이거나 합산 결과가 정수 범위를 초과하는 경우
     * @throws IllegalStateException 월 정액 매핑인 경우 (기간마다 새 매핑을 만든다)
     */
    public void addSessions(Integer additionalSessions) {
        if (isMonthlySubscription()) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        }
        if (additionalSessions == null || additionalSessions < 1) {
            throw new IllegalArgumentException("추가 회기 수는 1 이상이어야 합니다.");
        }

        int currentTotalSessions = this.totalSessions == null ? 0 : this.totalSessions;
        int currentRemainingSessions = this.remainingSessions == null ? 0 : this.remainingSessions;
        int updatedTotalSessions;
        int updatedRemainingSessions;
        try {
            updatedTotalSessions = Math.addExact(currentTotalSessions, additionalSessions);
            updatedRemainingSessions = Math.addExact(currentRemainingSessions, additionalSessions);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("회기 수 합산 결과가 허용 범위를 초과합니다.", exception);
        }

        this.totalSessions = updatedTotalSessions;
        this.remainingSessions = updatedRemainingSessions;
        
        if (this.status == MappingStatus.SESSIONS_EXHAUSTED) {
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            this.status = MappingStatus.ACTIVE;
            this.endDate = null;
        }
    }

    /**
     * 쇼핑 PAID 이행으로 가산된 회기를 전액 환불 시 원복(차감)한다.
     *
     * <p>{@link #addSessions} 의 대칭 연산. usedSessions 는 유지하고 total/remaining 만 줄인다.
     * remaining 이 부족하면 0 으로 클램프하고, total 은 used 미만으로 내려가지 않게 한다.</p>
     *
     * @param sessionsToReverse 원복할 회기 수 (1 이상)
     * @throws IllegalArgumentException 회기 수가 유효하지 않은 경우
     * @author MindGarden
     * @since 2026-09-17
     */
    public void reverseGrantedSessions(Integer sessionsToReverse) {
        if (sessionsToReverse == null || sessionsToReverse < 1) {
            throw new IllegalArgumentException("원복 회기 수는 1 이상이어야 합니다.");
        }
        int currentTotal = this.totalSessions == null ? 0 : this.totalSessions;
        int currentRemaining = this.remainingSessions == null ? 0 : this.remainingSessions;
        int currentUsed = this.usedSessions == null ? 0 : this.usedSessions;

        int newRemaining = Math.max(0, currentRemaining - sessionsToReverse);
        int newTotal = Math.max(currentUsed, Math.max(0, currentTotal - sessionsToReverse));
        this.remainingSessions = newRemaining;
        this.totalSessions = newTotal;
        if (MappingSessionsExhaustedRule.shouldMarkExhausted(this.status, newRemaining)) {
            this.status = MappingStatus.SESSIONS_EXHAUSTED;
            this.endDate = LocalDateTime.now();
        }
    }

    /**
     * 회기 승계용 소스 차감. usedSessions는 변경하지 않고 remaining·total만 N만큼 줄인다.
     *
     * <p>PLAN §8: remaining→0이면 {@link MappingStatus#SESSIONS_EXHAUSTED}로 전이(활성 매핑만,
     * {@link MappingSessionsExhaustedRule}).</p>
     *
     * @param sessionCount 차감할 회기 수 (1 이상, remaining 이하)
     * @throws IllegalArgumentException 회기 수가 유효하지 않거나 remaining 초과
     */
    public void deductSessionsForSuccession(Integer sessionCount) {
        if (sessionCount == null || sessionCount < 1) {
            throw new IllegalArgumentException("이전 회기 수는 1 이상이어야 합니다.");
        }
        int currentRemaining = this.remainingSessions == null ? 0 : this.remainingSessions;
        int currentTotal = this.totalSessions == null ? 0 : this.totalSessions;
        if (sessionCount > currentRemaining) {
            throw new IllegalArgumentException("남은 회기를 초과하여 차감할 수 없습니다.");
        }
        this.remainingSessions = currentRemaining - sessionCount;
        this.totalSessions = Math.max(0, currentTotal - sessionCount);
        if (MappingSessionsExhaustedRule.shouldMarkExhausted(this.status, this.remainingSessions)) {
            this.status = MappingStatus.SESSIONS_EXHAUSTED;
            this.endDate = LocalDateTime.now();
        }
    }

    /**
     * 승계 leftover occupying 1회 소진.
     *
     * <p>leftover occupying rem은 불변식 {@code total == used + remaining}에서 아직 used에
     * 잡히지 않은 슬롯이다. rem을 1 줄일 때 usedSessions도 1 증가시키고 totalSessions는
     * 유지한다. rem→0이면 {@link MappingStatus#SESSIONS_EXHAUSTED}로 전이한다(활성 매핑만,
     * {@link MappingSessionsExhaustedRule}).</p>
     *
     * @return rem이 1 줄었으면 true
     * @author MindGarden
     * @since 2026-09-12
     */
    public boolean exhaustLeftoverOccupyingSession() {
        int currentRemaining = this.remainingSessions == null ? 0 : this.remainingSessions;
        if (currentRemaining <= 0) {
            return false;
        }
        this.remainingSessions = currentRemaining - 1;
        int currentUsed = this.usedSessions == null ? 0 : this.usedSessions;
        this.usedSessions = currentUsed + 1;
        if (MappingSessionsExhaustedRule.shouldMarkExhausted(this.status, this.remainingSessions)) {
            this.status = MappingStatus.SESSIONS_EXHAUSTED;
            this.endDate = LocalDateTime.now();
        }
        return true;
    }

    /**
     * 월 정액 매핑 여부.
     *
     * @return 월 정액이면 true (null 은 회기권)
     */
    @JsonIgnore
    public boolean isMonthlySubscription() {
        return this.usageType == ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION;
    }

    /**
     * 회기권을 다 쓴 뒤 시작하기로 배정해 이용 기간이 아직 없는 월 정액(대기)인지.
     *
     * <p>일반 월 정액은 배정할 때 이용 기간과 상담 요일을 함께 저장하므로, 요일만 있고 기간이 없으면 대기다.</p>
     *
     * @return 대기 중이면 true
     */
    @JsonIgnore
    public boolean isUsagePeriodDeferred() {
        return isMonthlySubscription() && this.usagePeriodStart == null && this.usagePeriodEnd == null
                && this.consultationWeekday != null;
    }

    /**
     * 기간 만료 소멸 처리가 끝난 월 정액인지. 소멸할 회기가 없었던 경우(0회)도 포함한다.
     *
     * @return 소멸 처리가 끝났으면 true
     */
    @JsonIgnore
    public boolean isExpirySettled() {
        return isMonthlySubscription() && this.expiredSessions != null;
    }

    /**
     * 같은 이용권을 새 매핑으로 옮길 때 이용 방식과 이용 기간을 복사한다. 회기 수는 호출측이 정한다.
     *
     * @param source 원 매핑
     */
    public void copyUsagePeriodFrom(ConsultantClientMapping source) {
        this.usageType = source.usageType;
        this.usagePeriodStart = source.usagePeriodStart;
        this.usagePeriodEnd = source.usagePeriodEnd;
        this.usagePeriodAnchorDay = source.usagePeriodAnchorDay;
        this.consultationWeekday = source.consultationWeekday;
        copyRefundBasisFrom(source);
    }

    /**
     * 월 정액 환불 기준 스냅샷을 옮긴다.
     *
     * @param source 원본 매핑
     */
    public void copyRefundBasisFrom(ConsultantClientMapping source) {
        if (source == null) {
            return;
        }
        this.refundSingleSessionCode = source.refundSingleSessionCode;
        this.refundSingleSessionPrice = source.refundSingleSessionPrice;
    }

    /**
     * 이용 기간이 끝난 월 정액의 남은 회기를 환불 없이 소멸시킨다.
     *
     * <p>소멸 후에는 {@code total == used + remaining + expired} 가 된다. 결제 상태는 바꾸지 않으며, 상태 전이는
     * 호출측이 {@link #terminate(String, String)} 로 따로 한다. 남은 회기가 없으면 0 을 기록하고, 다시 호출해도
     * 소멸 회기가 중복으로 늘지 않는다.</p>
     *
     * @return 이번 호출로 소멸한 회기 수
     * @throws IllegalStateException 월 정액 매핑이 아닌 경우
     */
    public int expireRemainingSessionsWithoutRefund() {
        if (!isMonthlySubscription()) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_EXPIRE_NOT_MONTHLY);
        }
        int expiring = getRemainingSessions();
        this.expiredSessions = (this.expiredSessions == null ? 0 : this.expiredSessions) + expiring;
        this.remainingSessions = 0;
        return expiring;
    }

     /**
     * 매핑 활성화
     */
    public void activate() {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        if (this.paymentStatus != PaymentStatus.APPROVED) {
            throw new IllegalStateException("관리자 승인이 필요합니다.");
        }
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        this.status = MappingStatus.ACTIVE;
        this.startDate = LocalDateTime.now();
    }

     /**
     * 매핑 비활성화
     */
    public void deactivate() {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        this.status = MappingStatus.INACTIVE;
        this.endDate = LocalDateTime.now();
    }

     /**
     * 매핑 중단
     */
    public void suspend(String reason) {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        this.status = MappingStatus.SUSPENDED;
        this.notes = reason;
    }

     /**
     * 매핑 종료
     */
    public void terminate(String reason, String terminatedBy) {
        this.status = MappingStatus.TERMINATED;
        this.terminationReason = reason;
        this.terminatedBy = terminatedBy;
        this.terminatedAt = LocalDateTime.now();
        this.endDate = LocalDateTime.now();
    }

     /**
     * 상담사 변경 (이전)
     */
    public void transferToNewConsultant(String reason, String transferredBy) {
        this.status = MappingStatus.TERMINATED;
        this.terminationReason = reason;
        this.terminatedBy = transferredBy;
        this.terminatedAt = LocalDateTime.now();
        this.endDate = LocalDateTime.now();
    }

     /**
     * 스케줄 작성 가능 여부 확인
     */
    public boolean canCreateSchedule() {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        return this.status == MappingStatus.ACTIVE && this.remainingSessions > 0;
    }

     /**
     * 남은 회기 수 확인
     */
    public Integer getRemainingSessions() {
        if (this.remainingSessions == null) {
            return 0;
        }
        return Math.max(0, this.remainingSessions);
    }

     /**
     * 진행률 계산 (백분율)
     */
    public Double getProgressPercentage() {
        if (this.totalSessions == 0) return 0.0;
        return ((double) this.usedSessions / this.totalSessions) * 100;
    }

    @PrePersist
    protected void onCreate() {
        if (this.assignedAt == null) {
            this.assignedAt = LocalDateTime.now();
        }
        if (this.status == null) {
            this.status = MappingStatus.PENDING_PAYMENT;
        }
        if (this.paymentStatus == null) {
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            this.paymentStatus = PaymentStatus.PENDING;
        }
    }
}
