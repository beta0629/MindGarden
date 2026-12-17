package com.coresolution.consultation.repository;

import java.util.List;
import java.util.Optional;

import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.PackageSessionAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * 패키지 회기 배분 저장소. 모든 조회는 tenant_id 로 거른다.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@Repository
public interface PackageSessionAllocationRepository extends JpaRepository<PackageSessionAllocation, Long> {

    List<PackageSessionAllocation> findByTenantIdAndMappingIdAndIsDeletedFalseOrderByIdAsc(
            String tenantId, Long mappingId);

    /** soft delete 행 포함 — UNIQUE 재사용용. */
    List<PackageSessionAllocation> findByTenantIdAndMappingIdOrderByIdAsc(String tenantId, Long mappingId);

    boolean existsByTenantIdAndMappingIdAndIsDeletedFalse(String tenantId, Long mappingId);

    Optional<PackageSessionAllocation> findByTenantIdAndMappingIdAndConsultantIdAndIsDeletedFalse(
            String tenantId, Long mappingId, Long consultantId);

    /**
     * 상담사·내담자 기준 유효 배분 (원 매핑이 같은 테넌트·지정 상태일 때만).
     */
    @Query("SELECT a FROM PackageSessionAllocation a, ConsultantClientMapping m "
            + "WHERE a.mappingId = m.id "
            + "AND a.tenantId = :tenantId AND m.tenantId = :tenantId "
            + "AND a.isDeleted = false "
            + "AND a.consultantId = :consultantId "
            + "AND m.client.id = :clientId "
            + "AND m.status IN :statuses "
            + "ORDER BY a.mappingId ASC, a.id ASC")
    List<PackageSessionAllocation> findActiveForConsultantAndClient(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("statuses") List<ConsultantClientMapping.MappingStatus> statuses);

    /**
     * 상담사 기준 유효 배분 (일정 등록 내담자 선택용).
     */
    @Query("SELECT a FROM PackageSessionAllocation a, ConsultantClientMapping m "
            + "WHERE a.mappingId = m.id "
            + "AND a.tenantId = :tenantId AND m.tenantId = :tenantId "
            + "AND a.isDeleted = false "
            + "AND a.consultantId = :consultantId "
            + "AND m.status IN :statuses "
            + "ORDER BY a.mappingId ASC, a.id ASC")
    List<PackageSessionAllocation> findActiveForConsultant(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("statuses") List<ConsultantClientMapping.MappingStatus> statuses);

    /**
     * 테넌트의 진행 중 패키지에 걸린 활성 배분 행(카드 요약용).
     */
    @Query("SELECT a FROM PackageSessionAllocation a, ConsultantClientMapping m "
            + "WHERE a.mappingId = m.id "
            + "AND a.tenantId = :tenantId AND m.tenantId = :tenantId "
            + "AND a.isDeleted = false "
            + "AND m.status IN :statuses "
            + "ORDER BY a.mappingId ASC, a.id ASC")
    List<PackageSessionAllocation> findActiveForTenant(
            @Param("tenantId") String tenantId,
            @Param("statuses") List<ConsultantClientMapping.MappingStatus> statuses);

    /**
     * 활성 배분 행별 사용 회기 수를 한 번에 센다(카드 요약 N+1 방지).
     * 기준은 {@code ScheduleRepository#countAllocationUsedSchedules}와 같다
     * (같은 매핑·상담사, 배분 저장 시각 이후 생성, 상담 일정, 지정 상태).
     *
     * @return [allocationId(Long), count(Long)] 목록. 사용 0건인 행은 없다.
     */
    @Query("SELECT a.id, COUNT(s) FROM PackageSessionAllocation a, Schedule s "
            + "WHERE a.tenantId = :tenantId AND s.tenantId = :tenantId "
            + "AND a.isDeleted = false AND s.isDeleted = false "
            + "AND s.mappingId = a.mappingId AND s.consultantId = a.consultantId "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.status IN :statuses "
            + "AND s.createdAt >= a.updatedAt "
            + "GROUP BY a.id")
    List<Object[]> countUsedPerActiveAllocation(
            @Param("tenantId") String tenantId,
            @Param("statuses") java.util.Collection<com.coresolution.consultation.constant.ScheduleStatus> statuses);
}
