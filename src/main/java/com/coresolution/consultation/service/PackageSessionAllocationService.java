package com.coresolution.consultation.service;

import java.util.List;
import java.util.Optional;

import com.coresolution.consultation.dto.ConsultantPackageAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationSaveRequest;

/**
 * 패키지 회기 상담사 배분. 원 매핑 행은 바꾸지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
public interface PackageSessionAllocationService {

    /**
     * 매핑의 배분 현황. 배분 전이면 원 상담사 1명에 남은 회기 전부로 미리 채운다.
     */
    PackageSessionAllocationResponse getAllocations(Long mappingId);

    /**
     * 배분 저장. 상담사별 0 이상 정수, 합계 == 매핑 남은 회기.
     */
    PackageSessionAllocationResponse saveAllocations(Long mappingId, PackageSessionAllocationSaveRequest request);

    /**
     * 배분 해제(soft delete). 원 매핑은 기존 동작으로 돌아간다.
     */
    PackageSessionAllocationResponse clearAllocations(Long mappingId);

    /**
     * 상담사가 배분받은 유효 패키지.
     */
    List<ConsultantPackageAllocationResponse> getAllocationsForConsultant(Long consultantId);

    /**
     * 일정 등록 시 묶을 원 패키지 매핑 ID.
     *
     * @return 배분이 없으면 empty (기존 경로 그대로)
     * @throws IllegalStateException 배분은 있으나 이 상담사 몫이 0일 때
     */
    Optional<Long> resolveBookingMappingId(String tenantId, Long consultantId, Long clientId);
}
