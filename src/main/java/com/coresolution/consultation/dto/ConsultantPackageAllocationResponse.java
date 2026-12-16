package com.coresolution.consultation.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 상담사가 배분받은 패키지 1건 (일정 등록 내담자 선택용).
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsultantPackageAllocationResponse {
    private Long mappingId;
    private Long clientId;
    private String clientName;
    private String packageName;
    private boolean originalConsultant;
    private int assignedSessions;
    private int usedSessions;
    private int remainingSessions;
}
