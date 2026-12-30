package com.coresolution.consultation.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Objects;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;

/**
 * 상담 일정 엔티티
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
@Entity
@Table(name = "schedules", indexes = {
    @Index(name = "idx_schedules_consultant_id", columnList = "consultant_id"),
    @Index(name = "idx_schedules_date", columnList = "date"),
    @Index(name = "idx_schedules_status", columnList = "status"),
    @Index(name = "idx_schedules_is_deleted", columnList = "is_deleted"),
    @Index(name = "idx_schedules_tenant_mapping", columnList = "tenant_id, mapping_id")
})
@Data
public class Schedule extends BaseEntity {
    
    @NotNull(message = "상담사 ID는 필수입니다.")
    @Column(name = "consultant_id", nullable = false)
    private Long consultantId;
    
    @NotNull(message = "일정 일자는 필수입니다.")
    @Column(name = "date", nullable = false)
    private LocalDate date;
    
    @NotNull(message = "시작 시간은 필수입니다.")
    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;
    
    @NotNull(message = "종료 시간은 필수입니다.")
    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;
    
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ScheduleStatus status = ScheduleStatus.AVAILABLE;
    
    @Size(max = 100, message = "일정 유형은 100자 이하여야 합니다.")
    @Column(name = "schedule_type", length = 100)
    private String scheduleType; // CONSULTATION, BREAK, MEETING, TRAINING, OTHER
    
    @Size(max = 50, message = "상담 유형은 50자 이하여야 합니다.")
    @Column(name = "consultation_type", length = 50)
    private String consultationType; // INDIVIDUAL, FAMILY, COUPLE, GROUP, INITIAL, FOLLOW_UP, CRISIS, ASSESSMENT
    
    @Size(max = 500, message = "일정 제목은 500자 이하여야 합니다.")
    @Column(name = "title", length = 500)
    private String title;
    
    @Size(max = 1000, message = "일정 설명은 1000자 이하여야 합니다.")
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;
    
    @Column(name = "consultation_id")
    private Long consultationId; // 상담 ID (예약된 경우)
    
    @Column(name = "client_id")
    private Long clientId; // 내담자 ID (예약된 경우)

    /**
     * 예약 확정·회기 차감 시점의 회차 번호(1-based). 가예약·미차감 일정은 null.
     */
    @Column(name = "session_sequence")
    private Integer sessionSequence;

    /**
     * 예약·회기 차감 시점의 consultant_client_mappings.id (캘린더 회기 표기 SSOT).
     */
    @Column(name = "mapping_id")
    private Long mappingId;
    
    @Size(max = 20, message = "상담 방법은 20자 이하여야 합니다.")
    @Column(name = "consultation_method", length = 20)
    private String consultationMethod; // FACE_TO_FACE, ONLINE, PHONE
    
    @Size(max = 500, message = "상담 장소는 500자 이하여야 합니다.")
    @Column(name = "consultation_location", length = 500)
    private String consultationLocation;
    
    @Column(name = "duration_minutes")
    private Integer durationMinutes; // 일정 시간 (분)
    
    @Column(name = "is_recurring")
    private Boolean isRecurring = false; // 반복 일정 여부
    
    @Size(max = 20, message = "반복 주기는 20자 이하여야 합니다.")
    @Column(name = "recurrence_pattern", length = 20)
    private String recurrencePattern; // DAILY, WEEKLY, MONTHLY, YEARLY
    
    @Column(name = "recurrence_interval")
    private Integer recurrenceInterval; // 반복 간격 (1, 2, 3...)
    
    @Column(name = "recurrence_end_date")
    private LocalDate recurrenceEndDate; // 반복 종료일
    
    @Column(name = "is_all_day")
    private Boolean isAllDay = false; // 종일 일정 여부
    
    @Column(name = "is_private")
    private Boolean isPrivate = false; // 개인 일정 여부
    
    @Size(max = 100, message = "우선순위는 100자 이하여야 합니다.")
    @Column(name = "priority", length = 100)
    private String priority = "NORMAL"; // LOW, NORMAL, HIGH, URGENT
    
    @Size(max = 100, message = "색상은 100자 이하여야 합니다.")
    @Column(name = "color", length = 100)
    private String color; // 일정 색상 (CSS 색상 코드)
    
    @Size(max = 1000, message = "메모는 1000자 이하여야 합니다.")
    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;
    
    @Column(name = "reminder_time")
    private LocalDateTime reminderTime; // 알림 시간
    
    @Column(name = "is_reminder_sent")
    private Boolean isReminderSent = false; // 알림 발송 여부
    
    @Column(name = "created_by")
    private Long createdBy; // 일정 생성자 ID
    
    @Column(name = "last_modified_by")
    private Long lastModifiedBy; // 마지막 수정자 ID

    /**
     * @Deprecated - 🚨 레거시 호환: 브랜치 코드 기반 필터링 사용 금지
     * 레거시 데이터 호환을 위해 필드 유지 (NULL 허용)
     * 새로운 코드에서는 사용하지 마세요. 테넌트 ID만 사용하세요.
     */
    @Size(max = 20, message = "지점코드는 20자 이하여야 합니다.")
    /**
     * @Deprecated - 표준화 2025-12-07: 브랜치 개념 제거됨
     */
    @Deprecated
    @Column(name = "branch_code", length = 20)
    private String branchCode;

    /**
     * 일자·시작 시각(슬롯)이 마지막으로 바뀐 시각의 상한 — 이 시각 이후에는 일시 변경이 없다.
     *
     * <p>JPA 수정 시 {@link #trackSlotChange()} 가 기록한다. 일시가 바뀌면 수정 시각, 메모·상태 등
     * 일시 외 수정이면 값이 없을 때만 직전 {@code updated_at} (일시 변경은 항상 {@code updated_at} 을
     * 갱신하므로 마지막 일시 변경 시각의 상한)으로 채운다. 예약 리마인드 슬롯 미기록 발송 이력의
     * 발송 당시 슬롯 판정에 사용한다. {@code null} 이면 추적 전(판정 근거 없음).
     */
    @JsonIgnore
    @Column(name = "slot_changed_at")
    private LocalDateTime slotChangedAt;

    /**
     * 취소 구분. null 은 미기록(기존 취소 포함)이며 추정하지 않는다.
     *
     * <p>엔티티를 그대로 반환하는 일정 조회 API 응답이 바뀌지 않도록 직렬화에서 제외한다.</p>
     */
    @JsonIgnore
    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_category", length = 32)
    private ScheduleCancellationCategory cancellationCategory;

    /**
     * 월 정액 보충 예약이 대신하는 센터 사정 취소 일정 ID. 일반 예약과 회기권은 null.
     *
     * <p>이 일정이 취소되면 값은 남지만 점유하지 않으므로 보충 권리는 되돌아간 것으로 본다.
     * 응답이 바뀌지 않도록 직렬화에서 제외한다.</p>
     */
    @JsonIgnore
    @Column(name = "replacement_for_schedule_id")
    private Long replacementForScheduleId;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient boolean slotSnapshotCaptured;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient LocalDate loadedSlotDate;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient LocalTime loadedSlotStartTime;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient LocalDateTime loadedUpdatedAt;

    /**
     * 조회·저장 직후 슬롯(일자·시작 시각) 스냅샷 — {@link #trackSlotChange()} 비교 기준.
     */
    @PostLoad
    @PostPersist
    void captureSlotSnapshot() {
        this.loadedSlotDate = date;
        this.loadedSlotStartTime = startTime;
        this.loadedUpdatedAt = getUpdatedAt() != null ? getUpdatedAt() : getCreatedAt();
        this.slotSnapshotCaptured = true;
    }

    /**
     * 수정 flush 직전 슬롯 변경 추적 — {@link #slotChangedAt} 참고.
     */
    @PreUpdate
    void trackSlotChange() {
        if (!slotSnapshotCaptured) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        boolean slotChanged = !Objects.equals(loadedSlotDate, date)
                || !Objects.equals(loadedSlotStartTime, startTime);
        if (slotChanged) {
            this.slotChangedAt = now;
        } else if (this.slotChangedAt == null) {
            this.slotChangedAt = loadedUpdatedAt;
        }
        this.loadedSlotDate = date;
        this.loadedSlotStartTime = startTime;
        this.loadedUpdatedAt = now;
    }

    public String getBranchCode() {
        return branchCode;
    }

    public void setBranchCode(String branchCode) {
        this.branchCode = branchCode;
    }

    public Schedule() {
        super();
        this.status = ScheduleStatus.AVAILABLE;
        this.priority = "NORMAL";
        this.isRecurring = false;
        this.isAllDay = false;
        this.isPrivate = false;
        this.isReminderSent = false;
    }
    
    /**
     * 일정 예약
     */
    public void book(Long consultationId, Long clientId) {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        this.status = ScheduleStatus.BOOKED;
        this.consultationId = consultationId;
        this.clientId = clientId;
    }
    
    /**
     * 일정 차단 (상담 불가)
     */
    public void block(String reason) {
        this.status = ScheduleStatus.VACATION;
        this.description = reason;
    }
    
    /**
     * 휴식 시간 설정
     */
    public void setBreak(String title, String description) {
        this.status = ScheduleStatus.VACATION;
        this.scheduleType = "BREAK";
        this.title = title;
        this.description = description;
    }
    
    /**
     * 일정 시간 계산
     */
    public void calculateDuration() {
        if (startTime != null && endTime != null) {
            this.durationMinutes = endTime.getHour() * 60 + endTime.getMinute() - 
                                  startTime.getHour() * 60 - startTime.getMinute();
        }
    }
    
    /**
     * 일정 가능 여부 확인
     */
    public boolean isAvailable() {
        return ScheduleStatus.AVAILABLE.equals(status);
    }
    
    /**
     * 일정 예약 여부 확인
     */
    public boolean isBooked() {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        return ScheduleStatus.BOOKED.equals(status);
    }
    
    /**
     * 일정 차단 여부 확인
     */
    public boolean isBlocked() {
        return ScheduleStatus.VACATION.equals(status);
    }
    
    /**
     * 휴식 시간 여부 확인
     */
    public boolean isBreak() {
        return ScheduleStatus.VACATION.equals(status) && "BREAK".equals(scheduleType);
    }
    
    /**
     * 반복 일정 설정
     */
    public void setRecurring(String pattern, Integer interval, LocalDate endDate) {
        this.isRecurring = true;
        this.recurrencePattern = pattern;
        this.recurrenceInterval = interval;
        this.recurrenceEndDate = endDate;
    }
    
    /**
     * 알림 설정
     */
    public void setReminder(LocalDateTime reminderTime) {
        this.reminderTime = reminderTime;
        this.isReminderSent = false;
    }
    
    /**
     * 알림 발송 완료
     */
    public void markReminderSent() {
        this.isReminderSent = true;
    }
    
    public Long getConsultantId() {
        return consultantId;
    }
    
    public void setConsultantId(Long consultantId) {
        this.consultantId = consultantId;
    }
    
    public LocalDate getDate() {
        return date;
    }
    
    public void setDate(LocalDate date) {
        this.date = date;
    }
    
    public LocalTime getStartTime() {
        return startTime;
    }
    
    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }
    
    public LocalTime getEndTime() {
        return endTime;
    }
    
    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }
    
    public ScheduleStatus getStatus() {
        return status;
    }
    
    public void setStatus(ScheduleStatus status) {
        this.status = status;
    }
    
    public String getScheduleType() {
        return scheduleType;
    }
    
    public void setScheduleType(String scheduleType) {
        this.scheduleType = scheduleType;
    }
    
    public String getConsultationType() {
        return consultationType;
    }
    
    public void setConsultationType(String consultationType) {
        this.consultationType = consultationType;
    }
    
    public String getTitle() {
        return title;
    }
    
    public void setTitle(String title) {
        this.title = title;
    }
    
    public String getDescription() {
        return description;
    }
    
    public void setDescription(String description) {
        this.description = description;
    }
    
    public Long getConsultationId() {
        return consultationId;
    }
    
    public void setConsultationId(Long consultationId) {
        this.consultationId = consultationId;
    }
    
    public Long getClientId() {
        return clientId;
    }
    
    public void setClientId(Long clientId) {
        this.clientId = clientId;
    }
    
    public String getConsultationMethod() {
        return consultationMethod;
    }
    
    public void setConsultationMethod(String consultationMethod) {
        this.consultationMethod = consultationMethod;
    }
    
    public String getConsultationLocation() {
        return consultationLocation;
    }
    
    public void setConsultationLocation(String consultationLocation) {
        this.consultationLocation = consultationLocation;
    }
    
    public Integer getDurationMinutes() {
        return durationMinutes;
    }
    
    public void setDurationMinutes(Integer durationMinutes) {
        this.durationMinutes = durationMinutes;
    }
    
    public Boolean getIsRecurring() {
        return isRecurring;
    }
    
    public void setIsRecurring(Boolean isRecurring) {
        this.isRecurring = isRecurring;
    }
    
    public String getRecurrencePattern() {
        return recurrencePattern;
    }
    
    public void setRecurrencePattern(String recurrencePattern) {
        this.recurrencePattern = recurrencePattern;
    }
    
    public Integer getRecurrenceInterval() {
        return recurrenceInterval;
    }
    
    public void setRecurrenceInterval(Integer recurrenceInterval) {
        this.recurrenceInterval = recurrenceInterval;
    }
    
    public LocalDate getRecurrenceEndDate() {
        return recurrenceEndDate;
    }
    
    public void setRecurrenceEndDate(LocalDate recurrenceEndDate) {
        this.recurrenceEndDate = recurrenceEndDate;
    }
    
    public Boolean getIsAllDay() {
        return isAllDay;
    }
    
    public void setIsAllDay(Boolean isAllDay) {
        this.isAllDay = isAllDay;
    }
    
    public Boolean getIsPrivate() {
        return isPrivate;
    }
    
    public void setIsPrivate(Boolean isPrivate) {
        this.isPrivate = isPrivate;
    }
    
    public String getPriority() {
        return priority;
    }
    
    public void setPriority(String priority) {
        this.priority = priority;
    }
    
    public String getColor() {
        return color;
    }
    
    public void setColor(String color) {
        this.color = color;
    }
    
    public String getNotes() {
        return notes;
    }
    
    public void setNotes(String notes) {
        this.notes = notes;
    }
    
    public LocalDateTime getReminderTime() {
        return reminderTime;
    }
    
    public void setReminderTime(LocalDateTime reminderTime) {
        this.reminderTime = reminderTime;
    }
    
    public Boolean getIsReminderSent() {
        return isReminderSent;
    }
    
    public void setIsReminderSent(Boolean isReminderSent) {
        this.isReminderSent = isReminderSent;
    }
    
    public Long getCreatedBy() {
        return createdBy;
    }
    
    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }
    
    public Long getLastModifiedBy() {
        return lastModifiedBy;
    }
    
    public void setLastModifiedBy(Long lastModifiedBy) {
        this.lastModifiedBy = lastModifiedBy;
    }
    
    @Override
    public String toString() {
        return "Schedule{" +
                "id=" + getId() +
                ", consultantId=" + consultantId +
                ", date=" + date +
                ", startTime=" + startTime +
                ", endTime=" + endTime +
                ", status=" + status +
                ", title='" + title + '\'' +
                ", scheduleType='" + scheduleType + '\'' +
                ", isRecurring=" + isRecurring +
                '}';
    }
}
