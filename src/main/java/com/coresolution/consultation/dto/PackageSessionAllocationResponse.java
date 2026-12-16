package com.coresolution.consultation.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 패키지 회기 배분 현황.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PackageSessionAllocationResponse {
    private Long mappingId;
    private Long clientId;
    private String clientName;
    private Long consultantId;
    private String consultantName;
    private String packageName;
    private int totalSessions;
    private int usedSessions;
    private int remainingSessions;
    private boolean allocated;
    private List<PackageSessionAllocationItem> allocations;
}
