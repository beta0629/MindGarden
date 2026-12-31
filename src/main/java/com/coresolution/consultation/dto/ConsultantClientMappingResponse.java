package com.coresolution.consultation.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.service.support.MergedPackageDisplayResolver.MergedPackageDisplay;
import com.coresolution.consultation.util.PaymentReferenceVisibility;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 상담사-내담자 매핑 응답 DTO
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-11-20
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultantClientMappingResponse {
    
    private Long id;
    private Long consultantId;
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
    private Integer totalSessions;
    private Integer remainingSessions;
    private String packageName;
    /** 추가 패키지 병합 시 원 상품 + 병합 상품을 조합한 UI 표시명 (로직 입력용 packageName은 불변). */
    private String displayPackageName;
    /** 병합된 추가 패키지명 목록 (병합 순, 없으면 빈 리스트). */
    private List<String> mergedPackageNames;
    private Long packagePrice;
    private Long paymentAmount;
    private String paymentMethod;
    private String paymentReference;
    private LocalDateTime paymentDate;
    private LocalDateTime adminApprovalDate;
    private String approvedBy;
    
    // 매핑 타입
    private String mappingType; // "NEW", "EXTENSION", "TRANSFER"
    private String paymentConfirmationNote;

    /**
     * 옵션 B 결제 방식 의도 (ADVANCE / SAME_DAY_CARD / null).
     * 사이드바 카드의 액션 분기와 드래그 허용 여부를 결정하는 데 사용된다.
     */
    private String paymentTiming;

    /** 이용 방식 코드 (null 은 회기권). 화면에는 한글 이름으로 바꿔 표시한다. */
    private String usageType;
    private LocalDate usagePeriodStart;
    /** 이용 종료일(포함). */
    private LocalDate usagePeriodEnd;
    private Integer usagePeriodAnchorDay;
    /** 상담 요일. ISO 1=월 .. 7=일. */
    private Integer consultationWeekday;
    /** 기간 만료로 소멸한 회기 수 (사용 회기와 구분, 소멸 처리 전에는 null). */
    private Integer expiredSessions;
    /** 회기권을 다 쓴 뒤 시작하는 대기 월 정액이면 true. 아니면 싣지 않는다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean usagePeriodDeferred;

    /** 단건 상세 전용: 복호화된 상담사 이름 (목록 응답에서는 null). */
    private String consultantName;

    /** 단건 상세 전용: 복호화된 내담자 이름 (목록 응답에서는 null). */
    private String clientName;

    private LocalDateTime assignedAt;
    private LocalDateTime createdAt;
    
    /**
     * 파생 병합 패키지 표시 정보를 적용한다. ({@code packageName} 은 유지)
     *
     * @param display 파생 표시 정보
     */
    public void applyMergedPackageDisplay(MergedPackageDisplay display) {
        if (display == null) {
            return;
        }
        this.displayPackageName = display.displayPackageName();
        this.mergedPackageNames = display.mergedPackageNames() != null
                ? display.mergedPackageNames()
                : Collections.emptyList();
    }

    /**
     * ConsultantClientMapping 엔티티로부터 변환 (서비스 계층 — 결제 참조 원문 유지).
     *
     * <p>뷰어 역할이 없는 서비스/내부 변환용이다. API 응답 경계에서는
     * {@link #fromEntity(ConsultantClientMapping, UserRole)} 또는
     * {@link PaymentReferenceVisibility#visibleFor} 로 역할을 넘겨야 한다.
     * null 역할을 {@code visibleFor} 에 넘기지 않는다(fail-closed 로 원문이 사라짐).</p>
     *
     * @param mapping ConsultantClientMapping 엔티티
     * @return ConsultantClientMappingResponse
     */
    public static ConsultantClientMappingResponse fromEntity(ConsultantClientMapping mapping) {
        return toResponse(mapping, mapping != null ? mapping.getPaymentReference() : null);
    }

    /**
     * ConsultantClientMapping 엔티티로부터 변환. 역할에 따라 {@code paymentReference} 를 숨긴다.
     *
     * @param mapping ConsultantClientMapping 엔티티
     * @param viewerRole 호출자 역할 (null 이면 숨김 — fail-closed)
     * @return ConsultantClientMappingResponse
     */
    public static ConsultantClientMappingResponse fromEntity(ConsultantClientMapping mapping, UserRole viewerRole) {
        if (mapping == null) {
            return null;
        }
        return toResponse(mapping, PaymentReferenceVisibility.visibleFor(viewerRole, mapping.getPaymentReference()));
    }

    /**
     * ConsultantClientMappingDto로부터 변환 (하위 호환성)
     *
     * <p><b>주의:</b> 이 메서드는 deprecated된 ConsultantClientMappingDto를 사용하므로
     * 컴파일 경고가 발생할 수 있습니다. 하위 호환성을 위해 제공되며,
     * 새로운 코드에서는 사용하지 마세요.</p>
     *
     * @param dto ConsultantClientMappingDto (deprecated)
     * @return ConsultantClientMappingResponse
     * @deprecated 하위 호환성을 위해 제공되며, 새로운 코드에서는 사용하지 마세요.
     */
    @Deprecated
    public static ConsultantClientMappingResponse fromDto(ConsultantClientMappingDto dto) {
        return toResponseFromDto(dto, dto != null ? dto.getPaymentReference() : null);
    }

    /**
     * ConsultantClientMappingDto로부터 변환. 역할에 따라 {@code paymentReference} 를 숨긴다.
     *
     * @param dto ConsultantClientMappingDto (deprecated)
     * @param viewerRole 호출자 역할 (null 이면 숨김 — fail-closed)
     * @return ConsultantClientMappingResponse
     * @deprecated 하위 호환성을 위해 제공되며, 새로운 코드에서는 사용하지 마세요.
     */
    @Deprecated
    public static ConsultantClientMappingResponse fromDto(ConsultantClientMappingDto dto, UserRole viewerRole) {
        if (dto == null) {
            return null;
        }
        return toResponseFromDto(dto, PaymentReferenceVisibility.visibleFor(viewerRole, dto.getPaymentReference()));
    }

    private static ConsultantClientMappingResponse toResponse(
            ConsultantClientMapping mapping, String paymentReference) {
        if (mapping == null) {
            return null;
        }

        return ConsultantClientMappingResponse.builder()
            .id(mapping.getId())
            .consultantId(mapping.getConsultant() != null ? mapping.getConsultant().getId() : null)
            .clientId(mapping.getClient() != null ? mapping.getClient().getId() : null)
            .startDate(mapping.getStartDate() != null ? mapping.getStartDate().toLocalDate() : null)
            .endDate(mapping.getEndDate() != null ? mapping.getEndDate().toLocalDate() : null)
            .status(mapping.getStatus() != null ? mapping.getStatus().toString() : null)
            .notes(mapping.getNotes())
            .responsibility(mapping.getResponsibility())
            .specialConsiderations(mapping.getSpecialConsiderations())
            .assignedBy(mapping.getAssignedBy())
            .paymentStatus(mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().toString() : null)
            .totalSessions(mapping.getTotalSessions())
            .remainingSessions(mapping.getRemainingSessions())
            .packageName(mapping.getPackageName())
            .displayPackageName(mapping.getPackageName())
            .mergedPackageNames(Collections.emptyList())
            .packagePrice(mapping.getPackagePrice())
            .paymentAmount(mapping.getPaymentAmount())
            .paymentMethod(mapping.getPaymentMethod())
            .paymentReference(paymentReference)
            .paymentDate(mapping.getPaymentDate())
            .adminApprovalDate(mapping.getAdminApprovalDate())
            .approvedBy(mapping.getApprovedBy())
            .paymentTiming(mapping.getPaymentTiming())
            .usageType(mapping.getUsageType() != null ? mapping.getUsageType().name() : null)
            .usagePeriodStart(mapping.getUsagePeriodStart())
            .usagePeriodEnd(mapping.getUsagePeriodEnd())
            .usagePeriodAnchorDay(mapping.getUsagePeriodAnchorDay())
            .consultationWeekday(mapping.getConsultationWeekday())
            .expiredSessions(mapping.getExpiredSessions())
            .usagePeriodDeferred(mapping.isUsagePeriodDeferred() ? Boolean.TRUE : null)
            .assignedAt(mapping.getAssignedAt())
            .createdAt(mapping.getCreatedAt())
            .build();
    }

    @Deprecated
    private static ConsultantClientMappingResponse toResponseFromDto(
            ConsultantClientMappingDto dto, String paymentReference) {
        if (dto == null) {
            return null;
        }

        return ConsultantClientMappingResponse.builder()
            .consultantId(dto.getConsultantId())
            .clientId(dto.getClientId())
            .startDate(dto.getStartDate())
            .endDate(dto.getEndDate())
            .status(dto.getStatus())
            .notes(dto.getNotes())
            .responsibility(dto.getResponsibility())
            .specialConsiderations(dto.getSpecialConsiderations())
            .assignedBy(dto.getAssignedBy())
            .paymentStatus(dto.getPaymentStatus())
            .totalSessions(dto.getTotalSessions())
            .remainingSessions(dto.getRemainingSessions())
            .packageName(dto.getPackageName())
            .displayPackageName(dto.getPackageName())
            .mergedPackageNames(Collections.emptyList())
            .packagePrice(dto.getPackagePrice())
            .paymentAmount(dto.getPaymentAmount())
            .paymentMethod(dto.getPaymentMethod())
            .paymentReference(paymentReference)
            .paymentDate(dto.getPaymentDate())
            .adminApprovalDate(dto.getAdminApprovalDate())
            .approvedBy(dto.getApprovedBy())
            .mappingType(dto.getMappingType())
            .paymentConfirmationNote(dto.getPaymentConfirmationNote())
            .build();
    }
}

