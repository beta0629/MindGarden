package com.coresolution.consultation.dto;

import java.util.List;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 회기 배분 저장 요청. 선택 순서대로 상담사·회기 수.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PackageSessionAllocationSaveRequest {

    private List<Entry> allocations;

    /**
     * 상담사 1명 배분.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Entry {
        private Long consultantId;
        /** JSON 정수만 허용. 소수는 400(자르지 않음). */
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
        private Integer assignedSessions;
    }
}
