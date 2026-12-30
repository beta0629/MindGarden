package com.coresolution.consultation.service;

import java.time.LocalDate;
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
     * 테넌트의 진행 중(ACTIVE·SESSIONS_EXHAUSTED) 패키지 중 배분이 저장된 패키지들의 배분 요약.
     * 통합스케줄 카드에 배분 상태를 한 번의 호출로 보여 주기 위한 읽기 전용 조회.
     *
     * @return 배분된 패키지별 응답 목록(배분 없는 패키지는 포함하지 않음)
     */
    List<PackageSessionAllocationResponse> getActiveAllocationSummaries();

    /**
     * 일정 등록 시 묶을 원 패키지 매핑 ID. 월 정액은 상담일이 이용 기간 안인 매핑만 본다.
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @param consultationDate 상담일
     * @return 배분이 없으면 empty (기존 경로 그대로)
     * @throws IllegalStateException 배분은 있으나 이 상담사 몫이 0일 때
     */
    Optional<Long> resolveBookingMappingId(
            String tenantId, Long consultantId, Long clientId, LocalDate consultationDate);

    /**
     * 명시 mappingId 가 이 상담사 배분 몫으로 차감 가능한지 확인한다.
     * 배분이 없는 매핑은 통과한다. 월 정액은 배분 대상이 아니므로 통과한다.
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param mappingId 명시 매핑 ID
     * @throws IllegalStateException 이 상담사 몫이 소진된 경우
     */
    void requireExplicitMappingShareAvailable(String tenantId, Long consultantId, Long mappingId);

    /**
     * 원 상담사가 아닌 예약자가 명시 mappingId 로 차감할 때 배분 몫이 있는지 확인한다.
     * 배분 행이 없거나 몫이 없으면 거절한다(배분 없는 매핑도 통과하지 않음).
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 예약 상담사 ID
     * @param mappingId 원 매핑 ID
     * @throws IllegalStateException 배분 몫이 없을 때
     */
    void requireRecipientShareAvailable(String tenantId, Long consultantId, Long mappingId);
}
