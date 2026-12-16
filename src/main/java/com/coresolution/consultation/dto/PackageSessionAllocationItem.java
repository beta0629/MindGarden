package com.coresolution.consultation.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 상담사별 배정·사용·잔여 회기.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PackageSessionAllocationItem {
    private Long consultantId;
    private String consultantName;
    private boolean originalConsultant;
    private int assignedSessions;
    private int usedSessions;
    private int remainingSessions;
}
