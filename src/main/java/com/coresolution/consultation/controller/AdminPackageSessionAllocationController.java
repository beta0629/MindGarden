package com.coresolution.consultation.controller;

import java.util.List;

import com.coresolution.consultation.constant.PackageSessionAllocationConstants;
import com.coresolution.consultation.dto.ConsultantPackageAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationSaveRequest;
import com.coresolution.consultation.service.PackageSessionAllocationService;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 패키지 회기 상담사 배분 API. 테넌트는 서비스에서 TenantContext 로 고정한다.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminPackageSessionAllocationController extends BaseApiController {

    private final PackageSessionAllocationService packageSessionAllocationService;

    @GetMapping("/mappings/{mappingId}/session-allocations")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<PackageSessionAllocationResponse>> get(@PathVariable Long mappingId) {
        return success(packageSessionAllocationService.getAllocations(mappingId));
    }

    @PutMapping("/mappings/{mappingId}/session-allocations")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<PackageSessionAllocationResponse>> save(
            @PathVariable Long mappingId,
            @RequestBody PackageSessionAllocationSaveRequest request) {
        return success(PackageSessionAllocationConstants.MSG_SAVED,
                packageSessionAllocationService.saveAllocations(mappingId, request));
    }

    @DeleteMapping("/mappings/{mappingId}/session-allocations")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<PackageSessionAllocationResponse>> clear(@PathVariable Long mappingId) {
        return success(PackageSessionAllocationConstants.MSG_CLEARED,
                packageSessionAllocationService.clearAllocations(mappingId));
    }

    /**
     * 진행 중 패키지의 배분 요약 목록(통합스케줄 카드용, 읽기 전용).
     */
    @GetMapping("/session-allocations/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<List<PackageSessionAllocationResponse>>> summaries() {
        return success(packageSessionAllocationService.getActiveAllocationSummaries());
    }

    @GetMapping("/session-allocations/consultant/{consultantId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<List<ConsultantPackageAllocationResponse>>> forConsultant(
            @PathVariable Long consultantId) {
        return success(packageSessionAllocationService.getAllocationsForConsultant(consultantId));
    }
}
