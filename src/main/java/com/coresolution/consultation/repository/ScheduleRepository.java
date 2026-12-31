package com.coresolution.consultation.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.dto.MonthlySubscriptionSlot;
import com.coresolution.consultation.entity.Schedule;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * 스케줄 리포지토리 인터페이스
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
@Repository
/**
 * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
 */
public interface ScheduleRepository extends BaseRepository<Schedule, Long> {

    /**
     * 일정 확정처럼 회기가 움직일 수 있는 쓰기 전에 행 잠금으로 읽는다.
     * 같은 일정에 동시 확정이 들어와도 두 번째 요청은 첫 요청 커밋 뒤의 상태를 본다.
     *
     * @param tenantId 테넌트 ID
     * @param id       일정 ID
     * @return 잠금 획득한 일정
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.id = :id AND s.isDeleted = false")
    Optional<Schedule> findByTenantIdAndIdForUpdate(@Param("tenantId") String tenantId, @Param("id") Long id);

    // ==================== 상담사별 스케줄 조회 ====================
    
    /**
     * 테넌트별 상담사 스케줄 조회 (테넌트 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId")
    List<Schedule> findByTenantIdAndConsultantId(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId);
    
    /**
     * @Deprecated - 🚨 극도로 위험: consultantId만으로 모든 테넌트 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantId(Long consultantId);
    
    /**
     * 테넌트별 상담사 스케줄 페이지네이션 조회 (테넌트 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId")
    Page<Schedule> findByTenantIdAndConsultantId(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, Pageable pageable);
    
    /**
     * @Deprecated - 🚨 극도로 위험: consultantId만으로 모든 테넌트 접근!
     */
    @Deprecated
    Page<Schedule> findByConsultantId(Long consultantId, Pageable pageable);
    
    /**
     * 테넌트별 상담사의 특정 날짜 스케줄 조회 (테넌트 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId AND s.date = :date AND s.isDeleted = false")
    List<Schedule> findByTenantIdAndConsultantIdAndDate(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("date") LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: 테넌트 필터링 없이 상담사 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndDate(Long consultantId, LocalDate date);
    
    /**
     * 상담사별 날짜 범위 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndDateBetween(String tenantId, Long consultantId, LocalDate startDate, LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndDateBetween(Long consultantId, LocalDate startDate, LocalDate endDate);
    
    /**
     * 상담사별 특정 날짜 이후 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndDateAfter(String tenantId, Long consultantId, LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndDateAfter(Long consultantId, LocalDate date);
    
    /**
     * 테넌트별 특정 날짜 스케줄 조회 (테넌트 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date AND s.isDeleted = false")
    List<Schedule> findByTenantIdAndDateAndIsDeletedFalse(@Param("tenantId") String tenantId, @Param("date") LocalDate date);
    
    /**
     * @Deprecated - 🚨 극도로 위험: 모든 테넌트의 특정 날짜 스케줄 노출!
     */
    @Deprecated
    List<Schedule> findByDateAndIsDeletedFalse(LocalDate date);
    
    /**
     * 테넌트별 상담사의 특정 날짜 스케줄 조회 (테넌트 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date AND s.consultantId = :consultantId AND s.isDeleted = false")
    List<Schedule> findByTenantIdAndDateAndConsultantIdAndIsDeletedFalse(@Param("tenantId") String tenantId, @Param("date") LocalDate date, @Param("consultantId") Long consultantId);
    
    /**
     * @Deprecated - 🚨 위험: 테넌트 필터링 없이 상담사 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByDateAndConsultantIdAndIsDeletedFalse(LocalDate date, Long consultantId);
    
    /**
     * 테넌트별 날짜별 스케줄 조회 (브랜치 개념 제거)
     * 
     * @param tenantId 테넌트 UUID
     * @param date 날짜
     * @return 스케줄 목록
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date AND s.isDeleted = false")
    List<Schedule> findByTenantIdAndDate(@Param("tenantId") String tenantId, @Param("date") LocalDate date);
    
    /**
     * 날짜별 지점 스케줄 조회 (tenantId 필터링)
     * 
     * @deprecated 브랜치 개념 제거됨 (표준화 2025-12-05). 레거시 호환용으로 유지되지만 새로운 코드에서는 사용하지 마세요.
     *             대신 {@link #findByTenantIdAndDate(String, LocalDate)}를 사용하세요.
     */
    @Deprecated
    List<Schedule> findByTenantIdAndDateAndBranchCode(String tenantId, LocalDate date, String branchCode);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByDateAndBranchCode(LocalDate date, String branchCode);
    
    /**
     * 상담사별 특정 날짜 이후 스케줄 조회 (해당 날짜 포함) (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndDateGreaterThanEqual(String tenantId, Long consultantId, LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndDateGreaterThanEqual(Long consultantId, LocalDate date);
    
    /**
     * 상담사별 활성 스케줄 조회 (삭제되지 않은) (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndIsDeletedFalse(String tenantId, Long consultantId);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndIsDeletedFalse(Long consultantId);

    /**
     * 상담사·내담자 쌍의 미삭제 일정 중 특정 상태 목록 (가예약 입금 확정 후 일괄 확정 등).
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param clientId 내담자 사용자 ID
     * @param status 스케줄 상태
     * @return 일정 목록
     */
    List<Schedule> findByTenantIdAndConsultantIdAndClientIdAndStatusAndIsDeletedFalse(
            String tenantId, Long consultantId, Long clientId, ScheduleStatus status);

    /**
     * 회기 차감 누락 보정용: 상담사·내담자 쌍 중 {@code sessionSequence IS NULL}(미차감)이고
     * 활성 상태(BOOKED/CONFIRMED/IN_PROGRESS/COMPLETED) 인 미삭제 일정 조회.
     *
     * <p>매핑 결제 확정 시 즉시 보정 (patch 7.1) 및 어드민 단건 트리거에서 사용.
     * 멱등성: {@code sessionSequence IS NULL} 가드로 중복 차감 방지.</p>
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param clientId 내담자 사용자 ID
     * @param statuses 처리 대상 상태 목록
     * @return 미차감 일정 목록
     * @since 2026-06-05
     */
    List<Schedule> findByTenantIdAndConsultantIdAndClientIdAndSessionSequenceIsNullAndStatusInAndIsDeletedFalse(
            String tenantId, Long consultantId, Long clientId, Collection<ScheduleStatus> statuses);

    /**
     * 입금 확정 후 이미 회차가 부여된(sessionSequence NOT NULL) 일정에 대해 remaining만 차감하기 위한 조회.
     *
     * <p>SAME_DAY_CARD 가예약에서 회차만 선부여된 BOOKED/COMPLETED 등은
     * {@code SessionSequenceIsNull} 보정에 잡히지 않으므로 본 메서드로 조회한다.
     * 멱등성: 호출부에서 {@code usedSessions &gt;= sessionSequence} 이면 skip.</p>
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param clientId 내담자 사용자 ID
     * @param statuses 처리 대상 상태 목록
     * @return 회차 부여된 일정 목록
     * @since 2026-09-23
     */
    List<Schedule> findByTenantIdAndConsultantIdAndClientIdAndSessionSequenceIsNotNullAndStatusInAndIsDeletedFalse(
            String tenantId, Long consultantId, Long clientId, Collection<ScheduleStatus> statuses);

    /**
     * 배치 잡: 전체 테넌트에서 {@code sessionSequence IS NULL} + 처리 대상 상태 + 상담사/내담자
     * 모두 존재하는 일정 페이지 조회. {@code COMPLETED} 인 경우는 {@link ConsultationRecord}
     * (consultation_id = schedule_id) 가 존재해야 보정 대상이다. 페이지 크기로 한 사이클 처리량 제한.
     *
     * <p>관련 합의: 매핑 회기 차감 누락 P1 — {@code SessionDeductionRecoveryBatch}.</p>
     *
     * @param statuses 처리 대상 상태 목록
     * @param pageable 페이징 (기본 200건)
     * @return 보정 후보 일정 목록 (tenantId, date, startTime ASC)
     * @since 2026-06-05
     */
    @Query("SELECT s FROM Schedule s "
            + "WHERE s.isDeleted = false "
            + "  AND s.sessionSequence IS NULL "
            + "  AND s.status IN :statuses "
            + "  AND s.consultantId IS NOT NULL "
            + "  AND s.clientId IS NOT NULL "
            + "  AND ("
            + "       s.status <> com.coresolution.consultation.constant.ScheduleStatus.COMPLETED "
            + "    OR EXISTS ("
            + "         SELECT 1 FROM ConsultationRecord r "
            + "          WHERE r.tenantId = s.tenantId "
            + "            AND r.consultationId = s.id "
            + "            AND r.isDeleted = false"
            + "       )"
            + "  ) "
            + "ORDER BY s.tenantId ASC, s.date ASC, s.startTime ASC")
    List<Schedule> findRecoveryCandidates(@Param("statuses") Collection<ScheduleStatus> statuses, Pageable pageable);

    /**
     * 상담사·내담자별 완료(COMPLETED) 일정 중 가장 최근 상담일(날짜 기준 MAX).
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param clientIds 내담자 사용자 ID 목록
     * @param status {@link ScheduleStatus#COMPLETED}
     * @return [0]=clientId, [1]=maxDate
     */
    @Query("SELECT s.clientId, MAX(s.date) FROM Schedule s WHERE s.tenantId = :tenantId "
            + "AND s.consultantId = :consultantId AND s.isDeleted = false AND s.status = :status "
            + "AND s.clientId IN :clientIds GROUP BY s.clientId")
    List<Object[]> findMaxCompletedSessionDateByConsultantAndClientIds(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientIds") List<Long> clientIds,
            @Param("status") ScheduleStatus status);

    /**
     * 내담자별 완료(COMPLETED) 일정 중 가장 최근 상담일(날짜 기준 MAX).
     * 어드민 with-stats 목록의 최근 활동 SSOT (상담사 스코프 없음).
     *
     * @param tenantId 테넌트 ID
     * @param clientIds 내담자 사용자 ID 목록
     * @param status {@link ScheduleStatus#COMPLETED}
     * @return [0]=clientId, [1]=maxDate
     * @author CoreSolution
     * @since 2026-09-10
     */
    @Query("SELECT s.clientId, MAX(s.date) FROM Schedule s WHERE s.tenantId = :tenantId "
            + "AND s.isDeleted = false AND s.status = :status "
            + "AND s.clientId IN :clientIds GROUP BY s.clientId")
    List<Object[]> findMaxCompletedSessionDateByClientIds(
            @Param("tenantId") String tenantId,
            @Param("clientIds") List<Long> clientIds,
            @Param("status") ScheduleStatus status);

    // ==================== 상태별 스케줄 조회 ====================
    
    /**
     * 특정 날짜와 상태 목록으로 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndDateAndStatusIn(String tenantId, LocalDate date, List<ScheduleStatus> statuses);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByDateAndStatusIn(LocalDate date, List<ScheduleStatus> statuses);
    
    // ==================== 내담자별 스케줄 조회 ====================
    
    /**
     * 내담자별 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndClientId(String tenantId, Long clientId);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByClientId(Long clientId);
    
    /**
     * 내담자별 스케줄 페이지네이션 조회 (tenantId 필터링)
     */
    Page<Schedule> findByTenantIdAndClientId(String tenantId, Long clientId, Pageable pageable);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    Page<Schedule> findByClientId(Long clientId, Pageable pageable);
    
    /**
     * 내담자별 특정 날짜 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndClientIdAndDate(String tenantId, Long clientId, LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByClientIdAndDate(Long clientId, LocalDate date);
    
    /**
     * 내담자별 날짜 범위 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndClientIdAndDateBetween(String tenantId, Long clientId, LocalDate startDate, LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByClientIdAndDateBetween(Long clientId, LocalDate startDate, LocalDate endDate);
    
    /**
     * 내담자별 특정 날짜 이후 스케줄 조회 (해당 날짜 포함) (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndClientIdAndDateGreaterThanEqual(String tenantId, Long clientId, LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByClientIdAndDateGreaterThanEqual(Long clientId, LocalDate date);
    
    /**
     * 상담사와 내담자별 특정 날짜 이후 스케줄 조회 (해당 날짜 포함) (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndClientIdAndDateGreaterThanEqual(String tenantId, Long consultantId, Long clientId, LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndClientIdAndDateGreaterThanEqual(Long consultantId, Long clientId, LocalDate date);

    /**
     * 지정일(포함) 이후, 점유 상태인 상담 일정이 있는 (상담사 ID, 내담자 ID) 쌍 목록.
     * 통합 스케줄 매칭 카드 «일정 등록» 중복 방지와 {@link ScheduleStatus#occupiesTimeForConflictCheck()} 정합.
     */
    @Query("SELECT s.consultantId, s.clientId FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.date >= :fromDate AND s.status IN :statuses "
            + "AND s.consultantId IS NOT NULL AND s.clientId IS NOT NULL "
            + "GROUP BY s.consultantId, s.clientId")
    List<Object[]> findConsultantClientPairsOccupyingSchedulesOnOrAfter(
            @Param("tenantId") String tenantId,
            @Param("fromDate") LocalDate fromDate,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 날짜 무관, 점유 상태인 상담 일정이 있는 (상담사 ID, 내담자 ID) 쌍 목록.
     * 호출부 status 인자 SSOT: {@code ScheduleStatus#occupyingStatusesForConsultationScheduleHistory}
     * (BOOKED / TENTATIVE_PENDING_PAYMENT / CONFIRMED / COMPLETED / IN_PROGRESS).
     * 레거시 {@code mapping_id IS NULL} COMPLETED 일정 등도 쌍 기준으로 잡기 위한
     * 카드 {@code hasConsultationSchedule} 이력 표시 enrich 용.
     */
    @Query("SELECT s.consultantId, s.clientId FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.status IN :statuses "
            + "AND s.consultantId IS NOT NULL AND s.clientId IS NOT NULL "
            + "GROUP BY s.consultantId, s.clientId")
    List<Object[]> findConsultantClientPairsOccupyingSchedules(
            @Param("tenantId") String tenantId,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 점유 상태 상담 일정이 1건 이상인 mappingId 목록 (과거·미래 무관).
     * 호출부 status 인자: 이력 enrich는
     * {@code ScheduleStatus#occupyingStatusesForConsultationScheduleHistory},
     * 가예약 OPEN 가드는 {@code occupyingStatusesForProvisionalMapping}.
     * <p>주의: {@code mapping_id IS NULL} 레거시 행은 결과에 포함되지 않음 —
     * 쌍 점유는 {@link #findConsultantClientPairsOccupyingSchedules} 병행.</p>
     */
    @Query("SELECT DISTINCT s.mappingId FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId IS NOT NULL AND s.status IN :statuses")
    List<Long> findDistinctMappingIdsWithOccupyingSchedules(
            @Param("tenantId") String tenantId,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * mappingId별 {@code fromDate}(포함) 이후 가장 이른 점유 상담일.
     * 통합 스케줄 카드 {@code nextConsultationDate} enrich 용.
     *
     * @return 각 행 {@code [mappingId, minDate]}
     */
    @Query("SELECT s.mappingId, MIN(s.date) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId IS NOT NULL AND s.date >= :fromDate AND s.status IN :statuses "
            + "GROUP BY s.mappingId")
    List<Object[]> findNextConsultationDateByMappingIdOnOrAfter(
            @Param("tenantId") String tenantId,
            @Param("fromDate") LocalDate fromDate,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * mappingId 집합의 {@code fromDate} 이후 점유 상담 일정 (날짜·시각 오름차순).
     * 다음 상담 schedule 단위 SMS 배지 enrich 용 — 호출부에서 mappingId별 첫 행을 사용.
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId IN :mappingIds AND s.date >= :fromDate AND s.status IN :statuses "
            + "ORDER BY s.mappingId ASC, s.date ASC, s.startTime ASC, s.id ASC")
    List<Schedule> findOccupyingSchedulesOnOrAfterByMappingIds(
            @Param("tenantId") String tenantId,
            @Param("mappingIds") Collection<Long> mappingIds,
            @Param("fromDate") LocalDate fromDate,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    // ==================== 시간 충돌 검사 ====================
    // 점유 상태: ScheduleServiceImpl.hasTimeConflict·ScheduleStatus#occupiesTimeForConflictCheck 와 동일
    // (BOOKED/CONFIRMED/IN_PROGRESS/TENTATIVE_PENDING_PAYMENT/COMPLETED).

    /**
     * 특정 시간대에 겹치는 스케줄 조회 (시간 충돌 검사용) (tenantId 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId " +
           "AND s.date = :date " +
           "AND s.isDeleted = false " +
           "AND s.status IN ('BOOKED', 'CONFIRMED', 'IN_PROGRESS', 'TENTATIVE_PENDING_PAYMENT', 'COMPLETED') " +
           "AND ((s.startTime < :endTime AND s.endTime > :startTime) " +
           "OR (s.startTime = :startTime) " +
           "OR (s.endTime = :endTime))")
    List<Schedule> findOverlappingSchedules(
        @Param("tenantId") String tenantId,
        @Param("consultantId") Long consultantId,
        @Param("date") LocalDate date,
        @Param("startTime") LocalTime startTime,
        @Param("endTime") LocalTime endTime
    );
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT s FROM Schedule s WHERE s.consultantId = :consultantId " +
           "AND s.date = :date " +
           "AND s.isDeleted = false " +
           "AND s.status IN ('BOOKED', 'CONFIRMED', 'IN_PROGRESS', 'TENTATIVE_PENDING_PAYMENT', 'COMPLETED') " +
           "AND ((s.startTime < :endTime AND s.endTime > :startTime) " +
           "OR (s.startTime = :startTime) " +
           "OR (s.endTime = :endTime))")
    List<Schedule> findOverlappingSchedulesDeprecated(
        @Param("consultantId") Long consultantId,
        @Param("date") LocalDate date,
        @Param("startTime") LocalTime startTime,
        @Param("endTime") LocalTime endTime
    );
    
    /**
     * 특정 시간대에 겹치는 스케줄 조회 (자기 자신 제외) (tenantId 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId " +
           "AND s.date = :date " +
           "AND s.id != :excludeScheduleId " +
           "AND s.isDeleted = false " +
           "AND s.status IN ('BOOKED', 'CONFIRMED', 'IN_PROGRESS', 'TENTATIVE_PENDING_PAYMENT', 'COMPLETED') " +
           "AND ((s.startTime < :endTime AND s.endTime > :startTime) " +
           "OR (s.startTime = :startTime) " +
           "OR (s.endTime = :endTime))")
    List<Schedule> findOverlappingSchedulesExcluding(
        @Param("tenantId") String tenantId,
        @Param("consultantId") Long consultantId,
        @Param("date") LocalDate date,
        @Param("startTime") LocalTime startTime,
        @Param("endTime") LocalTime endTime,
        @Param("excludeScheduleId") Long excludeScheduleId
    );
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT s FROM Schedule s WHERE s.consultantId = :consultantId " +
           "AND s.date = :date " +
           "AND s.id != :excludeScheduleId " +
           "AND s.isDeleted = false " +
           "AND s.status IN ('BOOKED', 'CONFIRMED', 'IN_PROGRESS', 'TENTATIVE_PENDING_PAYMENT', 'COMPLETED') " +
           "AND ((s.startTime < :endTime AND s.endTime > :startTime) " +
           "OR (s.startTime = :startTime) " +
           "OR (s.endTime = :endTime))")
    List<Schedule> findOverlappingSchedulesExcludingDeprecated(
        @Param("consultantId") Long consultantId,
        @Param("date") LocalDate date,
        @Param("startTime") LocalTime startTime,
        @Param("endTime") LocalTime endTime,
        @Param("excludeScheduleId") Long excludeScheduleId
    );

    // ==================== 전체 스케줄 조회 ====================
    
    /**
     * 테넌트별 전체 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantId(String tenantId);
    
    /**
     * 테넌트별 전체 스케줄 조회 (페이징, tenantId 필터링)
     */
    org.springframework.data.domain.Page<Schedule> findByTenantId(String tenantId, org.springframework.data.domain.Pageable pageable);
    
    // ==================== 상태별 스케줄 조회 ====================
    
    /**
     * 상태별 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndStatus(String tenantId, String status);

    /**
     * 관리자 스케줄 목록 — status·날짜·상담사 필터를 DB로 푸시 ({@code idx_schedules_tenant_status_date}).
     *
     * <p>null 인 조건은 무시한다. {@code isDeleted=false} 만 반환.</p>
     *
     * @param tenantId     테넌트 ID
     * @param consultantId 상담사 ID (nullable)
     * @param status       상태 (nullable)
     * @param startDate    시작일 포함 (nullable)
     * @param endDate      종료일 포함 (nullable)
     * @return 스케줄 목록
     * @since 2026-09-22
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND (:consultantId IS NULL OR s.consultantId = :consultantId) "
            + "AND (:status IS NULL OR s.status = :status) "
            + "AND (:startDate IS NULL OR s.date >= :startDate) "
            + "AND (:endDate IS NULL OR s.date <= :endDate) "
            + "ORDER BY s.date DESC, s.startTime DESC")
    List<Schedule> findFilteredByTenant(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("status") ScheduleStatus status,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * 관리자 스케줄 목록 DB 페이징 — {@link #findFilteredByTenant} 필터 + 내담자 필터 + countQuery.
     *
     * @param tenantId     테넌트 ID
     * @param consultantId 상담사 ID (nullable)
     * @param clientId     내담자 ID (nullable, 같은 테넌트 안에서만 좁힘)
     * @param status       상태 (nullable)
     * @param startDate    시작일 포함 (nullable)
     * @param endDate      종료일 포함 (nullable)
     * @param pageable     페이지 (Sort 없이 사용)
     * @return 스케줄 페이지
     * @author CoreSolution
     * @since 2026-09-23
     */
    @Query(value = "SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND (:consultantId IS NULL OR s.consultantId = :consultantId) "
            + "AND (:clientId IS NULL OR s.clientId = :clientId) "
            + "AND (:status IS NULL OR s.status = :status) "
            + "AND (:startDate IS NULL OR s.date >= :startDate) "
            + "AND (:endDate IS NULL OR s.date <= :endDate) "
            + "ORDER BY s.date DESC, s.startTime DESC, s.id DESC",
            countQuery = "SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
                    + "AND (:consultantId IS NULL OR s.consultantId = :consultantId) "
                    + "AND (:clientId IS NULL OR s.clientId = :clientId) "
                    + "AND (:status IS NULL OR s.status = :status) "
                    + "AND (:startDate IS NULL OR s.date >= :startDate) "
                    + "AND (:endDate IS NULL OR s.date <= :endDate)")
    Page<Schedule> findFilteredByTenant(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("status") ScheduleStatus status,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            Pageable pageable);

    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByStatus(String status);
    
    /**
     * 상담사별 상태별 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndStatus(String tenantId, Long consultantId, String status);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndStatus(Long consultantId, String status);
    
    /**
     * 상담사별 상태별 날짜 범위 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndStatusAndDateBetween(String tenantId, Long consultantId, ScheduleStatus status, LocalDate startDate, LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndStatusAndDateBetween(Long consultantId, ScheduleStatus status, LocalDate startDate, LocalDate endDate);
    
    /**
     * 내담자별 상태별 스케줄 조회 (문자열) (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndClientIdAndStatus(String tenantId, Long clientId, String status);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByClientIdAndStatus(Long clientId, String status);
    
    /**
     * 내담자별 상태별 스케줄 조회 (enum) (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndClientIdAndStatus(String tenantId, Long clientId, ScheduleStatus status);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByClientIdAndStatus(Long clientId, ScheduleStatus status);

    // ==================== 날짜별 스케줄 조회 ====================
    
    // findByTenantIdAndDate 메서드는 위에 이미 정의되어 있음 (116번째 줄)
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByDate(LocalDate date);
    
    /**
     * 날짜 범위의 모든 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndDateBetween(String tenantId, LocalDate startDate, LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByDateBetween(LocalDate startDate, LocalDate endDate);
    
    // ==================== 스케줄 타입별 조회 ====================
    
    /**
     * 스케줄 타입별 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndScheduleType(String tenantId, String scheduleType);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByScheduleType(String scheduleType);
    
    /**
     * 상담사별 스케줄 타입별 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultantIdAndScheduleType(String tenantId, Long consultantId, String scheduleType);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultantIdAndScheduleType(Long consultantId, String scheduleType);

    // ==================== 통계 및 분석 ====================
    
    /**
     * 상담사별 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId AND s.isDeleted = false")
    long countByConsultantId(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId);

    /**
     * 상담사 목록으로 스케줄 개수 집계 (배치용).
     *
     * <p>기존 N+1 제거용: consultant 루프에서 호출되던 {@link #countByConsultantId}
     * 를 group-by로 일괄 계산합니다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param consultantIds 상담사 사용자 ID 목록
     * @return [0]=consultantId(Long), [1]=count(Long)
     * @since 2026-09-04
     */
    @Query("SELECT s.consultantId, COUNT(s) FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "  AND s.consultantId IN :consultantIds "
            + "  AND s.isDeleted = false "
            + "GROUP BY s.consultantId")
    List<Object[]> countSchedulesByConsultantIds(
            @Param("tenantId") String tenantId,
            @Param("consultantIds") List<Long> consultantIds);

    /**
     * 상담사 목록의 기간 내 상태별 건수를 한 번에 집계한다.
     *
     * <p>{@code findByTenantIdAndConsultantIdAndStatusAndDateBetween} 와 같이
     * {@code isDeleted} 조건은 두지 않는다. tenantId 는 필수다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param status 집계 상태
     * @param consultantIds 상담사 ID. 비어 있으면 호출하지 않는다
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     * @return [0]=consultantId, [1]=count
     */
    @Query("SELECT s.consultantId, COUNT(s) FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "AND s.status = :status "
            + "AND s.consultantId IN :consultantIds "
            + "AND s.date BETWEEN :startDate AND :endDate "
            + "GROUP BY s.consultantId")
    List<Object[]> countCompletedByConsultantIdsAndDateBetween(
            @Param("tenantId") String tenantId,
            @Param("status") ScheduleStatus status,
            @Param("consultantIds") List<Long> consultantIds,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * 상담사 목록의 기간 내 상태별 건수를 일자 단위로 한 번에 집계한다.
     *
     * <p>추이 {@code completedCount} 의 상담사별 반복 조회를 대체한다.
     * {@code isDeleted} 조건은 두지 않는다. tenantId 는 필수다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param status 집계 상태
     * @param consultantIds 상담사 ID. 비어 있으면 호출하지 않는다
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     * @return [0]=date, [1]=count
     */
    @Query("SELECT s.date, COUNT(s) FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "AND s.status = :status "
            + "AND s.consultantId IN :consultantIds "
            + "AND s.date BETWEEN :startDate AND :endDate "
            + "GROUP BY s.date")
    List<Object[]> countCompletedByDateForConsultantIds(
            @Param("tenantId") String tenantId,
            @Param("status") ScheduleStatus status,
            @Param("consultantIds") List<Long> consultantIds,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.consultantId = :consultantId AND s.isDeleted = false")
    long countByConsultantIdDeprecated(@Param("consultantId") Long consultantId);
    
    /**
     * 내담자별 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.clientId = :clientId AND s.isDeleted = false")
    long countByClientId(@Param("tenantId") String tenantId, @Param("clientId") Long clientId);

    /**
     * 특정 일정의 시간 순서상 회차 계산 (sessionSequence NULL fallback).
     *
     * <p>같은 내담자의 비삭제 일정 중 (date &lt; targetDate) 이거나
     * (date = targetDate AND id &lt;= targetId) 인 일정 카운트 = 해당 일정까지의 누적 회차.
     * 모달 누적 라벨에서 sessionSequence 가 NULL/0 인 레거시 데이터의 fallback 으로 사용.</p>
     *
     * <p>2026-06-05 P1 픽스: {@code s.sessionSequence IS NOT NULL} 가드를 추가하여
     * 취소·환불·가예약(결제 전) 일정을 lifetime count 에서 제외한다.
     * {@code session_sequence} 는 PR #128 의 패치 7.1/7.3 + 회기 차감 복구 배치로
     * 회기 차감이 완료된 일정에만 부여되므로, 본 가드가 회기 차감 SSOT 와 일치한다.
     * (예: CANCELLED + 환불 처리된 일정, TENTATIVE_PENDING_PAYMENT 가예약 등은 제외)</p>
     *
     * <p>2026-09-14: 취소 후 {@code session_sequence} 가 클리어되지 않은 잔존 데이터도
     * lifetime 에 넣지 않도록 {@code status &lt;&gt; CANCELLED} 를 명시한다.</p>
     *
     * @param tenantId 멀티테넌트 ID
     * @param clientId 내담자 ID
     * @param scheduleDate 기준 일정의 date
     * @param scheduleId 기준 일정의 id (자기 자신 포함, 1-based 회차)
     * @return 본 일정 시점까지 회기 차감이 완료된 일정 카운트
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.clientId = :clientId AND s.isDeleted = false "
            + "AND s.sessionSequence IS NOT NULL "
            + "AND s.status <> com.coresolution.consultation.constant.ScheduleStatus.CANCELLED "
            + "AND (s.date < :scheduleDate OR (s.date = :scheduleDate AND s.id <= :scheduleId))")
    long countSequenceUpToSchedule(
            @Param("tenantId") String tenantId,
            @Param("clientId") Long clientId,
            @Param("scheduleDate") java.time.LocalDate scheduleDate,
            @Param("scheduleId") Long scheduleId);

    /**
     * 상담사·내담자가 같은 테넌트에서 비삭제 일정으로 연결된 적이 있는지.
     */
    boolean existsByTenantIdAndConsultantIdAndClientIdAndIsDeletedFalse(
            String tenantId, Long consultantId, Long clientId);

    /**
     * 통합 스케줄 — 월별 상담사별 {@link ScheduleStatus#COMPLETED} 일정 건수 집계.
     *
     * <p>{@code /admin/integrated-schedule} 페이지의 월별 카드(상담사별 완료 건수) SSOT.
     * 인덱스 {@code idx_schedules_tenant_status_date} (V60) 와 정합. 결과는 0건 상담사는
     * 포함되지 않으므로 호출 측에서 활성 상담사 목록과 합쳐 0건 폴백을 채워야 한다.</p>
     *
     * @param tenantId    테넌트 ID
     * @param status      집계 대상 상태 (운영상 {@link ScheduleStatus#COMPLETED} 만 사용)
     * @param startDate   시작일(포함)
     * @param endDate     종료일(포함, 월말일)
     * @return [0]=consultantId(Long), [1]=count(Long)
     * @since 2026-06-09
     */
    @Query("SELECT s.consultantId, COUNT(s) FROM Schedule s "
            + "WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.status = :status AND s.consultantId IS NOT NULL "
            + "AND s.date BETWEEN :startDate AND :endDate "
            + "GROUP BY s.consultantId")
    List<Object[]> countCompletedSchedulesByConsultantInDateRange(
            @Param("tenantId") String tenantId,
            @Param("status") ScheduleStatus status,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * 통합 스케줄 — 상담사별 «누적» COMPLETED 카운트 (전체 기간, 테넌트 격리).
     *
     * <p><b>R6 (2026-06-06)</b> — 어드민 대시보드 「상담사 별 통합데이터」 카드의
     * «누적 상담 건수» 섹션 SSOT. {@link #countCompletedSchedulesByConsultantInDateRange}
     * 의 날짜 범위 제거 버전이며, 같은 인덱스 {@code idx_schedules_tenant_status_date}
     * (V60) 의 prefix 부분(테넌트·상태)만 사용한다.</p>
     *
     * <p><b>도메인 정합</b>: 기존 {@code consultation-completion} API 의
     * {@code totalCount} 는 status 무관(BOOKED/CONFIRMED 포함)이라 「누적 완료」 의미와
     * 불일치한다 (q3-a 결정). 본 메서드는 {@link ScheduleStatus#COMPLETED} 만 카운트해
     * {@code schedules} SSOT 로 통일한다.</p>
     *
     * <p>결과는 0건 상담사는 포함되지 않으므로 호출 측에서 활성 상담사 목록과 합쳐
     * 0건 폴백을 채워야 한다(0건 톤다운 시각화 지원).</p>
     *
     * @param tenantId 테넌트 ID
     * @param status   집계 대상 상태 (운영상 {@link ScheduleStatus#COMPLETED} 만 사용)
     * @return [0]=consultantId(Long), [1]=count(Long)
     * @author CoreSolution
     * @since 2026-06-06
     */
    @Query("SELECT s.consultantId, COUNT(s) FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "  AND s.isDeleted = false "
            + "  AND s.status = :status "
            + "  AND s.consultantId IS NOT NULL "
            + "GROUP BY s.consultantId")
    List<Object[]> countCompletedSchedulesByConsultantCumulative(
            @Param("tenantId") String tenantId,
            @Param("status") ScheduleStatus status);

    /**
     * 통합 스케줄 — 월별 상담사별 «상담일지 미작성(누락)» 일정 조회.
     *
     * <p>{@code /admin/integrated-schedule} 캘린더 범례의 «상담일지 누락» 섹션 SSOT.
     * 같은 테넌트의 «지난 일정»({@code s.date < :today}) 중 상태가 {@code statuses}
     * 에 속하고 {@link com.coresolution.consultation.entity.ConsultationRecord}
     * (비삭제) 가 «일지 존재» 정의에 해당하지 않는 일정을 {@code NOT EXISTS} 로 추출한다.</p>
     *
     * <p><b>R5 (2026-06-06) — 도메인 SSOT 정합</b>: 본래 단일 {@code status =
     * COMPLETED} 필터였으나, {@link
     * com.coresolution.consultation.service.ScheduleAutoCompleteService} (L140)
     * 가 「지난 일정 + 상담일지 미작성」 케이스의 COMPLETED 승격을 의도적으로 보류하고
     * BOOKED/CONFIRMED 를 유지한다. 따라서 missing log 응답은 status ∈ {COMPLETED,
     * CONFIRMED, BOOKED} 모두 포함해야 한다. 또한 «오늘/미래» 일정은 누락 평가 대상이
     * 아니므로 {@code s.date < :today} 컷이 필수다. (debugger 분석 ID
     * {@code 265d0db3-c75c-4f01-954d-7ec7720994b0})</p>
     *
     * <p>일지 존재 SSOT (2026-09-14) — schedule id only, 회기권 {@code ConsultationRecord}
     * OR 타기관 {@code InstitutionLinkConsultationLog}. 과거 A|B 중 일자 B 제거됨.
     * {@code isSessionCompleted} 는 missing 판정에서 강제하지 않는다(레코드 존재면 제외).
     * 상태 literal 하드코딩 금지 — {@code :statuses} 파라미터만 사용.</p>
     *
     * <p>인덱스 정합: {@code idx_consultation_records_consultation_id} (CR 측),
     * {@code idx_schedules_tenant_status_date} (V60, Schedule 측). 멀티테넌트 격리는
     * 양쪽 모두 {@code tenantId} 필터로 강제한다.</p>
     *
     * @param tenantId  테넌트 ID
     * @param statuses  집계 대상 상태 집합 (운영상 {@code COMPLETED + CONFIRMED + BOOKED})
     * @param startDate 시작일(포함)
     * @param endDate   종료일(포함, 월말일)
     * @param today     오늘 일자 — {@code s.date < today} 컷. 호출부에서 SSOT 시계 주입.
     * @return [0]=consultantId(Long), [1]=date(LocalDate), [2]=scheduleId(Long), [3]=clientId(Long).
     *         상담사 → 일자 → 일정 ID 오름차순. 같은 날 미작성 일정이 여러 건이면 행이 여러 개.
     * @author CoreSolution
     * @since 2026-06-09
     */
    @Query("SELECT s.consultantId, s.date, s.id, s.clientId FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "  AND s.isDeleted = false "
            + "  AND s.status IN :statuses "
            + "  AND s.consultantId IS NOT NULL "
            + "  AND s.date BETWEEN :startDate AND :endDate "
            + "  AND s.date < :today "
            + "  AND NOT EXISTS ("
            + "    SELECT 1 FROM com.coresolution.consultation.entity.ConsultationRecord r "
            + "    WHERE r.isDeleted = false "
            + "      AND r.tenantId = s.tenantId "
            + "      AND r.consultationId = s.id "
            + "  ) "
            + "  AND NOT EXISTS ("
            + "    SELECT 1 FROM com.coresolution.consultation.entity.InstitutionLinkConsultationLog il "
            + "    WHERE il.isDeleted = false "
            + "      AND il.tenantId = s.tenantId "
            + "      AND il.scheduleId = s.id "
            + "  ) "
            + "ORDER BY s.consultantId ASC, s.date ASC, s.id ASC")
    List<Object[]> findMissingConsultationLogScheduleRowsInDateRange(
            @Param("tenantId") String tenantId,
            @Param("statuses") Collection<ScheduleStatus> statuses,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("today") LocalDate today);

    /**
     * 어드민 대시보드 — «상담일지 누락(누적, 전체 기간)» 일정 조회.
     *
     * <p>어드민 대시보드 {@code section.mg-v2-ad-b0kla__missing-logs-section} SSOT.
     * {@link #findMissingConsultationLogScheduleRowsInDateRange} 가 월(月) 범위로
     * 제한되는 것과 달리, 본 쿼리는 «지난 일정»({@code s.date < :today}) 전체를 대상으로
     * 한다. 대시보드 섹션은 특정 달이 아니라 «미작성 상담일지가 남아 있는지»를 상시
     * 경고하는 용도이므로, 달이 바뀌어도 이전 달 누락 건이 사라지면 안 된다.
     * (예: 7/3 접속 시 6/30 누락 건이 7월 범위 밖으로 빠져 미집계되던 버그 보정.)</p>
     *
     * <p>상태·일지 존재(schedule id only)·테넌트 격리·인덱스 정합은
     * {@link #findMissingConsultationLogScheduleRowsInDateRange} 와 동일하다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param statuses 집계 대상 상태 집합 (운영상 {@code COMPLETED + CONFIRMED + BOOKED})
     * @param today    오늘 일자 — {@code s.date < today} 컷. 호출부에서 SSOT 시계 주입.
     * @return [0]=consultantId(Long), [1]=date(LocalDate), [2]=scheduleId(Long), [3]=clientId(Long).
     *         상담사 → 일자 → 일정 ID 오름차순. 같은 날 미작성 일정이 여러 건이면 행이 여러 개.
     * @author CoreSolution
     * @since 2026-07-03
     */
    @Query("SELECT s.consultantId, s.date, s.id, s.clientId FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "  AND s.isDeleted = false "
            + "  AND s.status IN :statuses "
            + "  AND s.consultantId IS NOT NULL "
            + "  AND s.date < :today "
            + "  AND NOT EXISTS ("
            + "    SELECT 1 FROM com.coresolution.consultation.entity.ConsultationRecord r "
            + "    WHERE r.isDeleted = false "
            + "      AND r.tenantId = s.tenantId "
            + "      AND r.consultationId = s.id "
            + "  ) "
            + "  AND NOT EXISTS ("
            + "    SELECT 1 FROM com.coresolution.consultation.entity.InstitutionLinkConsultationLog il "
            + "    WHERE il.isDeleted = false "
            + "      AND il.tenantId = s.tenantId "
            + "      AND il.scheduleId = s.id "
            + "  ) "
            + "ORDER BY s.consultantId ASC, s.date ASC, s.id ASC")
    List<Object[]> findMissingConsultationLogScheduleRowsBeforeDate(
            @Param("tenantId") String tenantId,
            @Param("statuses") Collection<ScheduleStatus> statuses,
            @Param("today") LocalDate today);

    /**
     * 자동 등급 승급용: 테넌트 내 내담자별 완료된 상담 일정(스케줄) 건수 집계.
     * <p>
     * 정의: {@link com.coresolution.consultation.entity.Schedule} 중 {@code isDeleted == false},
     * {@code clientId != null}, {@code status == COMPLETED} 인 건만 센다. 취소·예약중 등은 제외.
     * {@link com.coresolution.consultation.service.impl.ClientStatsServiceImpl#calculateClientStats(Long)} 의
     * total/completed 동일 쿼리 이슈와 분리한다.
     * </p>
     *
     * @param tenantId 테넌트 ID
     * @param completedStatus {@link ScheduleStatus#COMPLETED}
     * @return [0]=clientId, [1]=count
     */
    @Query("SELECT s.clientId, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
        + "AND s.status = :completedStatus AND s.clientId IS NOT NULL GROUP BY s.clientId")
    List<Object[]> countCompletedConsultationSessionsGroupedByClientIdForAutoGrade(
        @Param("tenantId") String tenantId,
        @Param("completedStatus") ScheduleStatus completedStatus);

    /**
     * 내담자별 비삭제 스케줄에 연결된 고유 상담사 ID (tenantId·clientId 스코프, consultantId 비null만).
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 ID
     * @return distinct consultant_id 목록
     */
    @Query("SELECT DISTINCT s.consultantId FROM Schedule s WHERE s.tenantId = :tenantId AND s.clientId = :clientId "
        + "AND s.isDeleted = false AND s.consultantId IS NOT NULL")
    List<Long> findDistinctConsultantIdsByClientId(@Param("tenantId") String tenantId, @Param("clientId") Long clientId);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.clientId = :clientId AND s.isDeleted = false")
    long countByClientIdDeprecated(@Param("clientId") Long clientId);
    
    /**
     * 상담사별 특정 날짜의 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId AND s.date = :date AND s.isDeleted = false")
    long countByConsultantIdAndDate(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("date") LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.consultantId = :consultantId AND s.date = :date AND s.isDeleted = false")
    long countByConsultantIdAndDateDeprecated(@Param("consultantId") Long consultantId, @Param("date") LocalDate date);

    // ==================== 통계 조회 ====================
    
    /**
     * 상담사별 스케줄 수 통계 (tenantId 필터링)
     */
    @Query("SELECT s.consultantId, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false GROUP BY s.consultantId")
    List<Object[]> countSchedulesByConsultant(@Param("tenantId") String tenantId);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT s.consultantId, COUNT(s) FROM Schedule s WHERE s.isDeleted = false GROUP BY s.consultantId")
    List<Object[]> countSchedulesByConsultantDeprecated();
    
    /**
     * 날짜별 스케줄 수 통계 (tenantId 필터링)
     */
    @Query("SELECT s.date, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false AND s.date BETWEEN :startDate AND :endDate GROUP BY s.date ORDER BY s.date")
    List<Object[]> countSchedulesByDateBetween(@Param("tenantId") String tenantId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    /**
     * 날짜별 스케줄 수 (상태 목록 제외 — 요일별 상담 집계용).
     * CANCELLED·AVAILABLE·VACATION 등 비상담 상태를 제외한다.
     *
     * @param tenantId         테넌트 ID
     * @param startDate        시작일(포함)
     * @param endDate          종료일(포함)
     * @param excludedStatuses 제외할 상태 목록
     * @return Object[]{LocalDate date, Long count}
     */
    @Query("SELECT s.date, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.status NOT IN :excludedStatuses AND s.date BETWEEN :startDate AND :endDate "
            + "GROUP BY s.date ORDER BY s.date")
    List<Object[]> countSchedulesByDateBetweenExcludingStatuses(
            @Param("tenantId") String tenantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("excludedStatuses") List<ScheduleStatus> excludedStatuses);

    /**
     * 날짜별 스케줄 수 (포함 상태 목록 — 주간 예약 현황용).
     *
     * @param tenantId 테넌트 ID
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     * @param statuses 집계 대상 상태
     * @return Object[]{LocalDate date, Long count}
     */
    @Query("SELECT s.date, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.status IN :statuses AND s.date BETWEEN :startDate AND :endDate "
            + "GROUP BY s.date ORDER BY s.date")
    List<Object[]> countSchedulesByDateBetweenAndStatuses(
            @Param("tenantId") String tenantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("statuses") List<ScheduleStatus> statuses);

    /**
     * 상태별 스케줄 수 (기간·포함 상태 — 주간 예약 현황용).
     *
     * @param tenantId 테넌트 ID
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     * @param statuses 집계 대상 상태
     * @return Object[]{ScheduleStatus status, Long count}
     */
    @Query("SELECT s.status, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.status IN :statuses AND s.date BETWEEN :startDate AND :endDate "
            + "GROUP BY s.status")
    List<Object[]> countSchedulesByStatusBetweenAndStatuses(
            @Param("tenantId") String tenantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("statuses") List<ScheduleStatus> statuses);

    /**
     * 기간·상태 목록 내 스케줄 총건수 (주간 예약 현황용).
     *
     * @param tenantId 테넌트 ID
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     * @param statuses 집계 대상 상태
     * @return 건수
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.status IN :statuses AND s.date BETWEEN :startDate AND :endDate")
    long countByDateBetweenAndStatuses(
            @Param("tenantId") String tenantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("statuses") List<ScheduleStatus> statuses);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT s.date, COUNT(s) FROM Schedule s WHERE s.isDeleted = false AND s.date BETWEEN :startDate AND :endDate GROUP BY s.date ORDER BY s.date")
    List<Object[]> countSchedulesByDateBetweenDeprecated(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * 상태별 스케줄 수 통계 (tenantId 필터링)
     */
    @Query("SELECT s.status, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false GROUP BY s.status")
    List<Object[]> countSchedulesByStatus(@Param("tenantId") String tenantId);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT s.status, COUNT(s) FROM Schedule s WHERE s.isDeleted = false GROUP BY s.status")
    List<Object[]> countSchedulesByStatusDeprecated();

    // ==================== 자동 완료 처리 ====================
    
    /**
     * 시간이 지난 확정된 스케줄 조회 (자동 완료 처리용) (tenantId 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date " +
           "AND s.endTime < :currentTime " +
           "AND s.status = 'CONFIRMED' " +
           "AND s.isDeleted = false")
    List<Schedule> findExpiredConfirmedSchedules(
        @Param("tenantId") String tenantId,
        @Param("date") LocalDate date,
        @Param("currentTime") LocalTime currentTime
    );
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT s FROM Schedule s WHERE s.date = :date " +
           "AND s.endTime < :currentTime " +
           "AND s.status = 'CONFIRMED' " +
           "AND s.isDeleted = false")
    List<Schedule> findExpiredConfirmedSchedulesDeprecated(
        @Param("date") LocalDate date,
        @Param("currentTime") LocalTime currentTime
    );
    
    /**
     * 특정 날짜 이전의 특정 상태 스케줄 조회 (자동 완료 처리용) (tenantId 필터링)
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.date < :date " +
           "AND s.status = :status " +
           "AND s.isDeleted = false")
    List<Schedule> findByDateBeforeAndStatus(
        @Param("tenantId") String tenantId,
        @Param("date") LocalDate date,
        @Param("status") ScheduleStatus status
    );
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT s FROM Schedule s WHERE s.date < :date " +
           "AND s.status = :status " +
           "AND s.isDeleted = false")
    List<Schedule> findByDateBeforeAndStatusDeprecated(
        @Param("date") LocalDate date,
        @Param("status") ScheduleStatus status
    );

    // ==================== 오늘의 통계 ====================
    
    /**
     * 특정 날짜의 특정 상태 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date AND s.status = :status AND s.isDeleted = false")
    long countByDateAndStatus(@Param("tenantId") String tenantId, @Param("date") LocalDate date, @Param("status") ScheduleStatus status);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.date = :date AND s.status = :status AND s.isDeleted = false")
    long countByDateAndStatusDeprecated(@Param("date") LocalDate date, @Param("status") ScheduleStatus status);
    
    /**
     * 특정 날짜의 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date AND s.isDeleted = false")
    long countByDate(@Param("tenantId") String tenantId, @Param("date") LocalDate date);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.date = :date AND s.isDeleted = false")
    long countByDateDeprecated(@Param("date") LocalDate date);
    
    /**
     * 테넌트 전체 스케줄 개수 조회 (삭제 제외).
     *
     * @param tenantId 테넌트 ID
     * @return 스케줄 수
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false")
    long countByTenantId(@Param("tenantId") String tenantId);

    /**
     * 특정 상태의 스케줄 개수 조회 (tenantId 필터링).
     *
     * <p>status 는 엔티티 {@code Schedule.status}({@link ScheduleStatus} · {@code @Enumerated(STRING)})와
     * 동일 타입으로 바인딩한다. String 으로 넘기면 JPQL 타입 불일치로 500 이 난다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param status 스케줄 상태
     * @return 해당 상태 스케줄 수
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.status = :status AND s.isDeleted = false")
    long countByStatus(@Param("tenantId") String tenantId, @Param("status") ScheduleStatus status);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.status = :status AND s.isDeleted = false")
    long countByStatusDeprecated(@Param("status") String status);
    
    // ==================== 날짜 범위 통계 ====================
    
    /**
     * 날짜 범위 내 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countByDateBetween(@Param("tenantId") String tenantId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countByDateBetweenDeprecated(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * 시작일 이후 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date >= :startDate AND s.isDeleted = false")
    long countByDateGreaterThanEqual(@Param("tenantId") String tenantId, @Param("startDate") LocalDate startDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.date >= :startDate AND s.isDeleted = false")
    long countByDateGreaterThanEqualDeprecated(@Param("startDate") LocalDate startDate);
    
    /**
     * 종료일 이전 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date <= :endDate AND s.isDeleted = false")
    long countByDateLessThanEqual(@Param("tenantId") String tenantId, @Param("endDate") LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.date <= :endDate AND s.isDeleted = false")
    long countByDateLessThanEqualDeprecated(@Param("endDate") LocalDate endDate);
    
    /**
     * 날짜 범위 내 특정 상태 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.status = :status AND s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countByStatusAndDateBetween(@Param("tenantId") String tenantId, @Param("status") ScheduleStatus status, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.status = :status AND s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countByStatusAndDateBetweenDeprecated(@Param("status") String status, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * 시작일 이후 특정 상태 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.status = :status AND s.date >= :startDate AND s.isDeleted = false")
    long countByStatusAndDateGreaterThanEqual(@Param("tenantId") String tenantId, @Param("status") ScheduleStatus status, @Param("startDate") LocalDate startDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.status = :status AND s.date >= :startDate AND s.isDeleted = false")
    long countByStatusAndDateGreaterThanEqualDeprecated(@Param("status") String status, @Param("startDate") LocalDate startDate);
    
    /**
     * 종료일 이전 특정 상태 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.status = :status AND s.date <= :endDate AND s.isDeleted = false")
    long countByStatusAndDateLessThanEqual(@Param("tenantId") String tenantId, @Param("status") ScheduleStatus status, @Param("endDate") LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.status = :status AND s.date <= :endDate AND s.isDeleted = false")
    long countByStatusAndDateLessThanEqualDeprecated(@Param("status") String status, @Param("endDate") LocalDate endDate);
    
    // ==================== 상담 ID별 스케줄 조회 ====================
    
    /**
     * 상담 ID별 스케줄 조회 (tenantId 필터링)
     */
    List<Schedule> findByTenantIdAndConsultationId(String tenantId, Long consultationId);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    List<Schedule> findByConsultationId(Long consultationId);
    
    // ==================== 상세 통계 ====================
    
    /**
     * 날짜 범위 내 고유 내담자 수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(DISTINCT s.clientId) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countDistinctClientsByDateBetween(@Param("tenantId") String tenantId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(DISTINCT s.clientId) FROM Schedule s WHERE s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countDistinctClientsByDateBetweenDeprecated(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * 날짜 범위 내 고유 상담사 수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(DISTINCT s.consultantId) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countDistinctConsultantsByDateBetween(@Param("tenantId") String tenantId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(DISTINCT s.consultantId) FROM Schedule s WHERE s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countDistinctConsultantsByDateBetweenDeprecated(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    // ==================== 상담사별 오늘 통계 ====================
    
    /**
     * 특정 상담사의 특정 날짜 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId AND s.date = :date AND s.isDeleted = false")
    long countByDateAndConsultantId(@Param("tenantId") String tenantId, @Param("date") LocalDate date, @Param("consultantId") Long consultantId);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.consultantId = :consultantId AND s.date = :date AND s.isDeleted = false")
    long countByDateAndConsultantIdDeprecated(@Param("date") LocalDate date, @Param("consultantId") Long consultantId);
    
    /**
     * 특정 상담사의 특정 날짜 특정 상태 스케줄 개수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId AND s.date = :date AND s.status = :status AND s.isDeleted = false")
    long countByDateAndStatusAndConsultantId(@Param("tenantId") String tenantId, @Param("date") LocalDate date, @Param("status") ScheduleStatus status, @Param("consultantId") Long consultantId);

    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId AND s.status = :status AND s.date BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countByStatusAndDateBetweenAndConsultantId(@Param("tenantId") String tenantId, @Param("status") ScheduleStatus status, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate, @Param("consultantId") Long consultantId);

    /**
     * 상담사·테넌트·기간 내 완료(COMPLETED) 등 지정 상태 일정을 일자별 건수로 집계한다.
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param status 스케줄 상태(예: {@link ScheduleStatus#COMPLETED})
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     * @return [0]=일자, [1]=건수
     */
    @Query("SELECT s.date, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.consultantId = :consultantId "
            + "AND s.isDeleted = false AND s.status = :status AND s.date BETWEEN :startDate AND :endDate "
            + "GROUP BY s.date ORDER BY s.date ASC")
    List<Object[]> countByTenantConsultantStatusAndDateBetweenGroupedByDate(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("status") ScheduleStatus status,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.consultantId = :consultantId AND s.date = :date AND s.status = :status AND s.isDeleted = false")
    long countByDateAndStatusAndConsultantIdDeprecated(@Param("date") LocalDate date, @Param("status") ScheduleStatus status, @Param("consultantId") Long consultantId);
    
    // ==================== 통계 대시보드용 메서드 ====================
    
    /**
     * 특정 날짜 이후 생성된 스케줄 수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.createdAt > :dateTime AND s.isDeleted = false")
    long countByTenantIdAndCreatedAtAfter(@Param("tenantId") String tenantId, @Param("dateTime") java.time.LocalDateTime dateTime);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.createdAt > ?1 AND s.isDeleted = false")
    long countByCreatedAtAfterDeprecated(java.time.LocalDateTime dateTime);
    
    /**
     * 특정 날짜 이전 생성된 스케줄 수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.createdAt < :dateTime AND s.isDeleted = false")
    long countByTenantIdAndCreatedAtBefore(@Param("tenantId") String tenantId, @Param("dateTime") java.time.LocalDateTime dateTime);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.createdAt < ?1 AND s.isDeleted = false")
    long countByCreatedAtBeforeDeprecated(java.time.LocalDateTime dateTime);
    
    /**
     * 특정 기간에 생성된 스케줄 수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.createdAt BETWEEN :startDate AND :endDate AND s.isDeleted = false")
    long countByTenantIdAndCreatedAtBetween(@Param("tenantId") String tenantId, @Param("startDate") java.time.LocalDateTime startDate, @Param("endDate") java.time.LocalDateTime endDate);
    
    /**
     * @Deprecated - 🚨 위험: tenantId 필터링 없이 스케줄 접근!
     */
    @Deprecated
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.createdAt BETWEEN ?1 AND ?2 AND s.isDeleted = false")
    long countByCreatedAtBetweenDeprecated(java.time.LocalDateTime startDate, java.time.LocalDateTime endDate);
    
    // ==================== 테넌트별 통계 메서드 ====================
    
    /**
     * 테넌트별 전체 스케줄 건수 (삭제 제외, DB COUNT — 풀 리스트 로드 금지용).
     *
     * @param tenantId 테넌트 ID
     * @return 스케줄 건수
     * @author CoreSolution
     * @since 2026-09-08
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false")
    long countActiveSchedulesByTenantId(@Param("tenantId") String tenantId);

    /**
     * 테넌트별 특정 날짜 스케줄 개수 조회
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date AND s.isDeleted = false")
    long countByTenantIdAndDate(@Param("tenantId") String tenantId, @Param("date") LocalDate date);
    
    /**
     * 테넌트별 특정 날짜 특정 상태 스케줄 개수 조회
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.date = :date AND s.status = :status AND s.isDeleted = false")
    long countByTenantIdAndDateAndStatus(@Param("tenantId") String tenantId, @Param("date") LocalDate date, @Param("status") ScheduleStatus status);
    
    // ==================== Phase 1 대시보드 컨텐츠용 메서드 ====================
    
    /**
     * 미작성 상담일지 조회 (상담사 홈 incomplete KPI).
     *
     * <p>존재 판정·상태·오늘 컷은 {@link #findMissingConsultationLogScheduleRowsBeforeDate} 와
     * 동일 SSOT (schedule id only, {@code isSessionCompleted} 미강제, {@code s.date < :today}).
     * 상태 literal 하드코딩 금지 — {@code :statuses} 만 사용.</p>
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param statuses 집계 대상 상태 (운영상 {@code COMPLETED + CONFIRMED + BOOKED})
     * @param today 오늘 일자 — {@code s.date < today} 컷
     * @param pageable 페이징
     * @return 미작성 일정 목록 (일자 내림차순)
     * @author CoreSolution
     * @since 2026-09-04
     */
    @Query("SELECT s FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "AND s.consultantId = :consultantId "
            + "AND s.status IN :statuses "
            + "AND s.isDeleted = false "
            + "AND s.date < :today "
            + "AND NOT EXISTS ("
            + "  SELECT 1 FROM com.coresolution.consultation.entity.ConsultationRecord r "
            + "  WHERE r.isDeleted = false "
            + "    AND r.tenantId = s.tenantId "
            + "    AND r.consultationId = s.id "
            + ") "
            + "AND NOT EXISTS ("
            + "  SELECT 1 FROM com.coresolution.consultation.entity.InstitutionLinkConsultationLog il "
            + "  WHERE il.isDeleted = false "
            + "    AND il.tenantId = s.tenantId "
            + "    AND il.scheduleId = s.id "
            + ") "
            + "ORDER BY s.date DESC")
    List<Schedule> findIncompleteRecords(
        @Param("tenantId") String tenantId,
        @Param("consultantId") Long consultantId,
        @Param("statuses") Collection<ScheduleStatus> statuses,
        @Param("today") LocalDate today,
        Pageable pageable
    );
    
    /**
     * 다음 상담 준비 정보 조회 (특정 시간 이내 예정 상담)
     * 
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param startDate 시작 날짜
     * @param endDate 종료 날짜
     * @param currentTime 현재 시간
     * @return 다음 상담 목록
     */
    @Query("SELECT s FROM Schedule s " +
           "WHERE s.tenantId = :tenantId " +
           "AND s.consultantId = :consultantId " +
           "AND s.date BETWEEN :startDate AND :endDate " +
           "AND (s.date > :startDate OR (s.date = :startDate AND s.startTime >= :currentTime)) " +
           "AND s.status IN ('BOOKED', 'CONFIRMED') " +
           "AND s.isDeleted = false " +
           "ORDER BY s.date ASC, s.startTime ASC")
    List<Schedule> findUpcomingPreparation(
        @Param("tenantId") String tenantId,
        @Param("consultantId") Long consultantId,
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate,
        @Param("currentTime") LocalTime currentTime,
        Pageable pageable
    );
    
    // === BaseRepository 메서드 오버라이드 ===
    // Schedule 엔티티는 branchId 필드가 없음 (branchCode만 있음)
    // findAllByTenantIdAndBranchId 메서드를 오버라이드하여 branchId를 무시하도록 함
    
    /**
     * 테넌트 ID로 활성 스케줄 조회
     * Schedule 엔티티는 branchId 필드가 없으므로 branchId를 무시
     * 
     * @param tenantId 테넌트 UUID
     * @param branchId 지점 ID (무시됨, 쿼리에서 사용하지 않음)
     * @return 활성 스케줄 목록
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false AND (CAST(:branchId AS long) IS NULL OR 1=1)")
    List<Schedule> findAllByTenantIdAndBranchId(@Param("tenantId") String tenantId, @Param("branchId") Long branchId);
    
    /**
     * 테넌트 ID로 활성 스케줄 조회 (페이징)
     * Schedule 엔티티는 branchId 필드가 없으므로 branchId를 무시
     * 
     * @param tenantId 테넌트 UUID
     * @param branchId 지점 ID (무시됨, 쿼리에서 사용하지 않음)
     * @param pageable 페이징 정보
     * @return 활성 스케줄 페이지
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false AND (CAST(:branchId AS long) IS NULL OR 1=1)")
    Page<Schedule> findAllByTenantIdAndBranchId(@Param("tenantId") String tenantId, @Param("branchId") Long branchId, Pageable pageable);

    /**
     * 매핑 기준 점유 중인 상담 일정 수 (회기 used_sessions 정합용).
     * mapping_id 일치 또는 legacy(null mapping_id + 동일 상담사·내담자).
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId "
            + "AND s.isDeleted = false "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.status IN :statuses "
            + "AND (s.mappingId = :mappingId "
            + "     OR (s.mappingId IS NULL AND s.consultantId = :consultantId AND s.clientId = :clientId))")
    long countOccupyingConsultationSchedulesForMapping(
            @Param("tenantId") String tenantId,
            @Param("mappingId") Long mappingId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 패키지 회기 배분 — 원 매핑에 묶인 특정 상담사 일정 중 배분 저장 시각 이후 생성분 수.
     * mapping_id 일치만 센다(legacy null mapping_id 미포함).
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId "
            + "AND s.isDeleted = false "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.status IN :statuses "
            + "AND s.mappingId = :mappingId "
            + "AND s.consultantId = :consultantId "
            + "AND s.createdAt >= :since")
    long countAllocationUsedSchedules(
            @Param("tenantId") String tenantId,
            @Param("mappingId") Long mappingId,
            @Param("consultantId") Long consultantId,
            @Param("statuses") java.util.Collection<ScheduleStatus> statuses,
            @Param("since") java.time.LocalDateTime since);

    /**
     * leftover occupying 완료 rem 백필용: sessionSequence가 있는 상담 일정.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @param statuses 상태 목록
     * @return 차감된 상담 일정
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId "
            + "AND s.isDeleted = false "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.status IN :statuses "
            + "AND s.sessionSequence IS NOT NULL "
            + "AND (s.mappingId = :mappingId "
            + "     OR (s.mappingId IS NULL AND s.consultantId = :consultantId AND s.clientId = :clientId))")
    List<Schedule> findDeductedConsultationSchedulesForMapping(
            @Param("tenantId") String tenantId,
            @Param("mappingId") Long mappingId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 상담사·내담자 쌍 기준 점유 상담 일정 수 (mapping_id 값 무관, 과거·미래 무관).
     * 쌍 점유 카운트. 가예약 rem=0 차단은 현재 mappingId OPEN만 사용하며 이 쿼리를 호출하지 않는다.
     * 호출부 status 인자는 이력 enrich 등에서 전달.
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId "
            + "AND s.isDeleted = false "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.status IN :statuses "
            + "AND s.consultantId = :consultantId AND s.clientId = :clientId")
    long countOccupyingConsultationSchedulesForConsultantClient(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 옵션 B R4 — 매핑 ID + 상태 목록으로 활성 (미삭제) 일정 조회.
     *
     * <p>합의서: {@code docs/project-management/2026-05-28/OPTION_B_RESERVATION_FIRST_PLAN.md}.
     * PENDING_PAYMENT 매핑 정리 시 연관된 가예약(TENTATIVE_PENDING_PAYMENT) /
     * BOOKED 일정을 일괄 CANCELLED로 전이하기 위해 사용.</p>
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId = :mappingId AND s.status IN :statuses")
    List<Schedule> findByTenantIdAndMappingIdAndStatusIn(
            @Param("tenantId") String tenantId,
            @Param("mappingId") Long mappingId,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 월 정액 주 1회·보충 판단에 쓰는 일정: 점유 일정과 주어진 구분으로 취소된 일정.
     *
     * @param tenantId   테넌트 ID (필수)
     * @param mappingIds 매핑 ID 목록 (상담사 변경 전 매핑 포함)
     * @param occupying  점유 상태 목록
     * @param category   함께 조회할 취소 구분
     * @param from       시작일 (포함)
     * @param to         종료일 (포함)
     * @return 일정 목록
     */
    @Query("SELECT new com.coresolution.consultation.dto.MonthlySubscriptionSlot("
            + "s.id, s.date, s.status, s.replacementForScheduleId) "
            + "FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.mappingId IN :mappingIds AND s.date BETWEEN :from AND :to "
            + "AND (s.status IN :occupying OR (s.cancellationCategory = :category "
            + "AND s.status = com.coresolution.consultation.constant.ScheduleStatus.CANCELLED))")
    List<MonthlySubscriptionSlot> findMonthlySubscriptionSlots(
            @Param("tenantId") String tenantId,
            @Param("mappingIds") Collection<Long> mappingIds,
            @Param("occupying") Collection<ScheduleStatus> occupying,
            @Param("category") ScheduleCancellationCategory category,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * {@link #findMonthlySubscriptionSlots} 의 잠금 조회. 매핑 행을 잠근 뒤 호출한다.
     *
     * <p>MySQL REPEATABLE READ 에서 일반 조회는 트랜잭션 시작 시점의 스냅샷을 본다. 잠금을 기다리는 동안 다른
     * 요청이 커밋한 예약까지 보려면 잠금 조회여야 한다.</p>
     *
     * @param tenantId   테넌트 ID (필수)
     * @param mappingIds 매핑 ID 목록
     * @param occupying  점유 상태 목록
     * @param category   함께 조회할 취소 구분
     * @param from       시작일 (포함)
     * @param to         종료일 (포함)
     * @return 일정 목록
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT new com.coresolution.consultation.dto.MonthlySubscriptionSlot("
            + "s.id, s.date, s.status, s.replacementForScheduleId) "
            + "FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.mappingId IN :mappingIds AND s.date BETWEEN :from AND :to "
            + "AND (s.status IN :occupying OR (s.cancellationCategory = :category "
            + "AND s.status = com.coresolution.consultation.constant.ScheduleStatus.CANCELLED))")
    List<MonthlySubscriptionSlot> findMonthlySubscriptionSlotsForUpdate(
            @Param("tenantId") String tenantId,
            @Param("mappingIds") Collection<Long> mappingIds,
            @Param("occupying") Collection<ScheduleStatus> occupying,
            @Param("category") ScheduleCancellationCategory category,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * 여러 매핑에 묶인 상담 일정 중 날짜 이후(포함)이고 주어진 상태인 일정 수.
     *
     * @param tenantId   테넌트 ID (필수)
     * @param mappingIds 매핑 ID 목록
     * @param statuses   상태 목록
     * @param from       시작일 (포함)
     * @return 일정 수
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId IN :mappingIds AND s.status IN :statuses AND s.date >= :from")
    long countByMappingIdsAndStatusesFrom(
            @Param("tenantId") String tenantId,
            @Param("mappingIds") Collection<Long> mappingIds,
            @Param("statuses") Collection<ScheduleStatus> statuses,
            @Param("from") LocalDate from);

    /**
     * 여러 매핑에 묶인 상담 일정 중 주어진 상태인 일정 수 (날짜 제한 없음).
     *
     * @param tenantId   테넌트 ID
     * @param mappingIds 매핑 ID 목록
     * @param statuses   상태 목록
     * @return 일정 수
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId IN :mappingIds AND s.status IN :statuses")
    long countByMappingIdsAndStatuses(
            @Param("tenantId") String tenantId,
            @Param("mappingIds") Collection<Long> mappingIds,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 날짜 구간(양 끝 포함) 안의 매핑 상담 일정 수. mapping_id 가 없는 같은 상담사·내담자 일정도 센다.
     *
     * @param tenantId     테넌트 ID (필수)
     * @param mappingIds   매핑 ID 목록 (상담사 변경 전 매핑 포함)
     * @param consultantId 상담사 ID
     * @param clientId     내담자 ID
     * @param statuses     상태 목록
     * @param from         시작일
     * @param to           종료일
     * @return 일정 수
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND (s.scheduleType = 'CONSULTATION' OR s.scheduleType IS NULL) "
            + "AND s.status IN :statuses AND s.date BETWEEN :from AND :to "
            + "AND (s.mappingId IN :mappingIds "
            + "     OR (s.mappingId IS NULL AND s.consultantId = :consultantId AND s.clientId = :clientId))")
    long countConsultationSchedulesForMappingsBetween(
            @Param("tenantId") String tenantId,
            @Param("mappingIds") Collection<Long> mappingIds,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("statuses") Collection<ScheduleStatus> statuses,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * 매핑 ID + 상태별 활성(미삭제) 일정 수.
     *
     * <p>회기 라이프사이클 알림(SESSION_ENDING_SOON / SESSION_RENEW_PROMPT)의 실측 잔여
     * ({@code totalSessions - COMPLETED 수}) 계산용. {@code mapping.remainingSessions} 를 대체한다.</p>
     *
     * @param tenantId  테넌트 ID (필수)
     * @param mappingId 매핑 ID
     * @param status    일정 상태
     * @return 조건에 맞는 일정 수
     * @author MindGarden
     * @since 2026-12-07
     */
    @Query("SELECT COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId = :mappingId AND s.status = :status")
    long countByTenantIdAndMappingIdAndStatus(
            @Param("tenantId") String tenantId,
            @Param("mappingId") Long mappingId,
            @Param("status") ScheduleStatus status);

    /**
     * mappingId 집합의 점유 상담 일정 (과거·미래, 날짜·시각 오름차순).
     * 통합 스케줄 카드 청구용 {@code consultationSchedules} enrich.
     * 호출부 status 인자 SSOT:
     * {@code ScheduleStatus#occupyingStatusesForConsultationScheduleHistory} (COMPLETED 포함).
     * 목록 조회마다 재호출 — 완료일/월별 목록 스냅샷 고정 금지.
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.mappingId IN :mappingIds AND s.status IN :statuses "
            + "ORDER BY s.mappingId ASC, s.date ASC, s.startTime ASC, s.id ASC")
    List<Schedule> findOccupyingSchedulesByMappingIds(
            @Param("tenantId") String tenantId,
            @Param("mappingIds") Collection<Long> mappingIds,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * clientId 집합의 점유 상담 일정 (과거·미래, 날짜·시각 오름차순).
     * legacy {@code clientConsultationSchedules} enrich (카드 SSOT 아님).
     * 호출부 status 인자 SSOT:
     * {@code ScheduleStatus#occupyingStatusesForConsultationScheduleHistory} (COMPLETED 포함).
     */
    @Query("SELECT s FROM Schedule s WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.clientId IN :clientIds AND s.status IN :statuses "
            + "ORDER BY s.clientId ASC, s.date ASC, s.startTime ASC, s.id ASC")
    List<Schedule> findOccupyingSchedulesByClientIds(
            @Param("tenantId") String tenantId,
            @Param("clientIds") Collection<Long> clientIds,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    /**
     * 내담자별 COMPLETED 상담 일정 건수 (lifetime 누적 SSOT).
     * 기관연동 카드 「누적 N회」 enrich — 매핑 단회기 used/total 과 분리.
     *
     * @return [0]=clientId(Long), [1]=count(Long)
     */
    @Query("SELECT s.clientId, COUNT(s) FROM Schedule s WHERE s.tenantId = :tenantId "
            + "AND s.isDeleted = false AND s.status = :completedStatus "
            + "AND s.clientId IS NOT NULL AND s.clientId IN :clientIds "
            + "GROUP BY s.clientId")
    List<Object[]> countCompletedSchedulesByClientIds(
            @Param("tenantId") String tenantId,
            @Param("clientIds") Collection<Long> clientIds,
            @Param("completedStatus") ScheduleStatus completedStatus);

    /**
     * 매핑의 가장 빠른 (date·startTime ASC) 활성 스케줄을 1건 조회.
     *
     * <p>{@link com.coresolution.consultation.service.impl.BatchNotificationDispatchServiceImpl}
     * 의 신규 매칭 환영 SMS (CLIENT_WELCOME_FIRST) 에서 첫 상담 일정을 본문 변수로 채우기 위해
     * 사용한다 (테넌트가 본문에 {@code {{scheduleDate}}}/{@code {{scheduleTime}}} 자리표시자를
     * 추가한 경우 대비).</p>
     *
     * <p>일정이 아직 안 잡힌 매칭은 {@link java.util.Optional#empty()} 반환 — 호출자가 빈 문자열로
     * fallback 처리.</p>
     *
     * @param tenantId  테넌트
     * @param mappingId 매핑 ID
     * @return 가장 빠른 스케줄 (활성 = is_deleted=false) 또는 empty
     */
    java.util.Optional<Schedule> findFirstByTenantIdAndMappingIdAndIsDeletedFalseOrderByDateAscStartTimeAsc(
            String tenantId, Long mappingId);

    // ==================== 방문 예측(Visit Prediction) ====================

    /**
     * 테넌트 내 특정 날짜 범위에 점유(BOOKED/CONFIRMED/IN_PROGRESS) 상태인 (consultantId, clientId) 쌍 조회.
     *
     * <p>미예약 예상 방문 판정 시, 해당 기간에 이미 예약이 잡힌 내담자를 제외하기 위해 사용한다.</p>
     *
     * @param tenantId  테넌트 ID
     * @param startDate 시작일(포함)
     * @param endDate   종료일(포함)
     * @param statuses  점유 상태 목록
     * @return [0]=consultantId(Long), [1]=clientId(Long)
     * @since 2026-08-13
     */
    @Query("SELECT s.consultantId, s.clientId FROM Schedule s "
            + "WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "AND s.date BETWEEN :startDate AND :endDate "
            + "AND s.status IN :statuses "
            + "AND s.consultantId IS NOT NULL AND s.clientId IS NOT NULL "
            + "GROUP BY s.consultantId, s.clientId")
    List<Object[]> findBookedConsultantClientPairsInDateRange(
            @Param("tenantId") String tenantId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("statuses") Collection<ScheduleStatus> statuses);

    // ==================== 관리자(Admin) 스케줄 조회(스트림 후필터 제거) ====================

    /**
     * 관리자 스케줄 조회용 SSOT 필터 (Pageable).
     *
     * <p>{@code GET /api/v1/schedules/admin} 경로에서 unbounded List dump 후 per-row enrichment
     * 를 막기 위한 DB 페이지 조회. 정렬은 캘린더 ASC(date/startTime/id) — AdminController
     * {@code findFilteredByTenant} DESC 와 혼용 금지.</p>
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID (null이면 전체)
     * @param clientId 내담자 ID (null이면 전체)
     * @param status 상태 (null이면 전체)
     * @param startDate 시작일(포함, null 허용)
     * @param endDate 종료일(포함, null 허용)
     * @param pageable 페이지 (null 금지 — Controller 에서 resolve)
     * @return 스케줄 페이지 (date/startTime/id 오름차순)
     * @since 2026-09-23
     */
    @Query(value = "SELECT s FROM Schedule s "
            + "WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "  AND (:consultantId IS NULL OR s.consultantId = :consultantId) "
            + "  AND (:clientId IS NULL OR s.clientId = :clientId) "
            + "  AND (:status IS NULL OR s.status = :status) "
            + "  AND (:startDate IS NULL OR s.date >= :startDate) "
            + "  AND (:endDate IS NULL OR s.date <= :endDate) "
            + "ORDER BY s.date ASC, s.startTime ASC, s.id ASC",
            countQuery = "SELECT COUNT(s) FROM Schedule s "
            + "WHERE s.tenantId = :tenantId AND s.isDeleted = false "
            + "  AND (:consultantId IS NULL OR s.consultantId = :consultantId) "
            + "  AND (:clientId IS NULL OR s.clientId = :clientId) "
            + "  AND (:status IS NULL OR s.status = :status) "
            + "  AND (:startDate IS NULL OR s.date >= :startDate) "
            + "  AND (:endDate IS NULL OR s.date <= :endDate)")
    Page<Schedule> findAdminSchedulesWithFilters(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("status") ScheduleStatus status,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            Pageable pageable);

    // ==================== 관리자용(수명 카운트) 배치 후보 ====================

    /**
     * 클라이언트별 lifetime sequence 카운트 배치용 후보 로드.
     *
     * <p>{@link #countSequenceUpToSchedule(String, Long, LocalDate, Long)} 과 동일하게
     * {@code sessionSequence IS NOT NULL} 이고 {@code status &lt;&gt; CANCELLED} 인 일정만 대상으로 한다.
     * 이후 호출 측에서 (date, id) prefix 누적을 in-memory 로 계산해 scheduleId별 누적값을 만든다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param clientIds 내담자 ID 목록
     * @param maxDate 후보 상한일 (inclusive). 화면 범위 내 스케줄 date 최댓값을 사용한다.
     * @return [0]=clientId(Long), [1]=date(LocalDate), [2]=scheduleId(Long)
     * @since 2026-09-03
     */
    @Query("SELECT s.clientId, s.date, s.id FROM Schedule s "
            + "WHERE s.tenantId = :tenantId "
            + "  AND s.isDeleted = false "
            + "  AND s.sessionSequence IS NOT NULL "
            + "  AND s.status <> com.coresolution.consultation.constant.ScheduleStatus.CANCELLED "
            + "  AND s.clientId IS NOT NULL "
            + "  AND s.clientId IN :clientIds "
            + "  AND s.date <= :maxDate "
            + "ORDER BY s.clientId ASC, s.date ASC, s.id ASC")
    List<Object[]> findSessionSequenceCandidatesByClientIdsUpToDate(
            @Param("tenantId") String tenantId,
            @Param("clientIds") Collection<Long> clientIds,
            @Param("maxDate") LocalDate maxDate);
}
