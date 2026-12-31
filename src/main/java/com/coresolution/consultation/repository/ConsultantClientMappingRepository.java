package com.coresolution.consultation.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MappingStatusConstants;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
/**
 * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
 */
public interface ConsultantClientMappingRepository extends BaseRepository<ConsultantClientMapping, Long>,
        ConsultantClientMappingLockRepository {

    // 테넌트별 모든 매칭 조회 (tenantId 필터링)
    List<ConsultantClientMapping> findByTenantId(String tenantId);
    
    // 상담사별 매칭 조회 (tenantId 필터링 필수)
    List<ConsultantClientMapping> findByTenantIdAndConsultant(String tenantId, User consultant);
    
    // 내담자별 매칭 조회 (tenantId 필터링 필수)
    List<ConsultantClientMapping> findByTenantIdAndClient(String tenantId, User client);
    
    // 활성 상태의 매칭만 조회 (tenantId 필터링 필수)
    List<ConsultantClientMapping> findByTenantIdAndStatus(String tenantId, ConsultantClientMapping.MappingStatus status);
    
    // 상담사와 내담자로 특정 매칭 조회 (tenantId 필터링 필수)
    List<ConsultantClientMapping> findByTenantIdAndConsultantAndClient(String tenantId, User consultant, User client);

    /**
     * 상담사·내담자 쌍의 매핑 중 지정한 상태만 조회 (tenantId 필터링 필수).
     *
     * @param tenantId   테넌트 ID
     * @param consultant 상담사
     * @param client     내담자
     * @param statuses   조회할 상태 (비어 있으면 결과 없음)
     * @return 해당 상태의 매핑 목록
     */
    /**
     * 매칭 종료·결제 확인처럼 돈이 움직이는 쓰기 전에 행 잠금(PESSIMISTIC_WRITE)으로 읽는다.
     * 같은 매칭에 동시 요청이 들어와도 두 번째 요청은 첫 요청 커밋 뒤의 상태를 본다.
     *
     * @param tenantId 테넌트 ID
     * @param id       매칭 ID
     * @return 잠금 획득한 매칭
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.id = :id")
    Optional<ConsultantClientMapping> findByTenantIdAndIdForUpdate(@Param("tenantId") String tenantId,
            @Param("id") Long id);

    /**
     * 이용 기간이 끝난 월 정액 매핑 ID (기간 만료 배치 대상).
     *
     * @param tenantId  테넌트 ID (필수)
     * @param usageType 이용 방식 (월 정액)
     * @param statuses  대상 상태
     * @param today     기준일. 종료일이 이 날짜보다 빠른 매핑만 조회한다
     * @return 매핑 ID (종료일이 빠른 순)
     */
    @Query("SELECT m.id FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.isDeleted = false "
            + "AND m.usageType = :usageType AND m.usagePeriodEnd < :today AND m.status IN :statuses "
            + "ORDER BY m.usagePeriodEnd ASC, m.id ASC")
    List<Long> findIdsWithEndedUsagePeriod(
            @Param("tenantId") String tenantId,
            @Param("usageType") ConsultationPackageUsageType usageType,
            @Param("statuses") Collection<ConsultantClientMapping.MappingStatus> statuses,
            @Param("today") LocalDate today);

    /**
     * 상담사 변경으로 이 매핑을 이어받은 매핑.
     *
     * @param tenantId                 테넌트 ID (필수)
     * @param transferredFromMappingId 이전 매핑 ID
     * @return 이어받은 매핑, 없으면 empty
     */
    Optional<ConsultantClientMapping> findFirstByTenantIdAndTransferredFromMappingIdOrderByIdDesc(
            String tenantId, Long transferredFromMappingId);

    /**
     * 주어진 날 이용 기간이 끝나는 월 정액 (이어지는 다음 기간의 직전 기간). 취소·환불한 배정은 제외한다.
     *
     * @param tenantId     테넌트 ID (필수)
     * @param consultantId 상담사 사용자 ID
     * @param clientId     내담자 사용자 ID
     * @param usageType    이용 방식 (월 정액)
     * @param periodEnd    이용 종료일
     * @return 매핑 목록 (최근 배정 순)
     */
    @Query("SELECT m FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.isDeleted = false "
            + "AND m.consultant.id = :consultantId AND m.client.id = :clientId "
            + "AND m.usageType = :usageType AND m.usagePeriodEnd = :periodEnd "
            + "AND m.status <> 'CANCELLED' "
            + "AND (m.paymentStatus IS NULL OR m.paymentStatus <> 'REFUNDED') "
            + "ORDER BY m.id DESC")
    List<ConsultantClientMapping> findByUsagePeriodEnd(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("usageType") ConsultationPackageUsageType usageType,
            @Param("periodEnd") LocalDate periodEnd);

    /**
     * 이용 기간이 겹치는 월 정액을 잠그고 조회한다. 호출 전에 내담자 행을 잠가 같은 내담자의 등록을 차례대로 처리한다.
     *
     * @param tenantId     테넌트 ID (필수)
     * @param consultantId 상담사 사용자 ID
     * @param clientId     내담자 사용자 ID
     * @param usageType    이용 방식 (월 정액)
     * @param statuses     대상 상태
     * @param from         새 이용 시작일
     * @param to           새 이용 종료일
     * @return 겹치는 매핑 (시작일 순)
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.isDeleted = false "
            + "AND m.consultant.id = :consultantId AND m.client.id = :clientId "
            + "AND m.usageType = :usageType AND m.status IN :statuses "
            + "AND (m.paymentStatus IS NULL OR m.paymentStatus <> 'REFUNDED') "
            + "AND m.usagePeriodStart <= :to AND m.usagePeriodEnd >= :from "
            + "ORDER BY m.usagePeriodStart ASC, m.id ASC")
    List<ConsultantClientMapping> findOverlappingUsagePeriodForUpdate(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId,
            @Param("usageType") ConsultationPackageUsageType usageType,
            @Param("statuses") Collection<ConsultantClientMapping.MappingStatus> statuses,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * 같은 테넌트·내담자의 ACTIVE 회기권 잔여 합. 월 정액은 제외한다.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 잔여 합 (없으면 0)
     */
    @Query("SELECT COALESCE(SUM(m.remainingSessions), 0) FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.isDeleted = false "
            + "AND m.client.id = :clientId AND m.status = 'ACTIVE' "
            + "AND m.remainingSessions IS NOT NULL AND m.remainingSessions > 0 "
            + "AND (m.usageType IS NULL OR m.usageType = 'SESSION_PASS')")
    Long sumActiveSessionPassRemainingSessions(
            @Param("tenantId") String tenantId, @Param("clientId") Long clientId);

    /**
     * 내담자의 회기권 매핑 ID (월 정액 제외). 점유 일정 집계용.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @return 매핑 ID 목록
     */
    @Query("SELECT m.id FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.isDeleted = false "
            + "AND m.client.id = :clientId "
            + "AND (m.usageType IS NULL OR m.usageType = 'SESSION_PASS')")
    List<Long> findSessionPassMappingIdsByTenantIdAndClientId(
            @Param("tenantId") String tenantId, @Param("clientId") Long clientId);

    /**
     * 이용 시작일이 아직 없는 월 정액(회기권 소진 대기).
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 사용자 ID
     * @param statuses 대상 상태
     * @return 대기 중 월 정액 (오래된 순)
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.isDeleted = false "
            + "AND m.client.id = :clientId AND m.usageType = 'MONTHLY_SUBSCRIPTION' "
            + "AND m.usagePeriodStart IS NULL AND m.status IN :statuses "
            + "AND (m.paymentStatus IS NULL OR m.paymentStatus <> 'REFUNDED') "
            + "ORDER BY m.id ASC")
    List<ConsultantClientMapping> findDeferredMonthlySubscriptions(
            @Param("tenantId") String tenantId,
            @Param("clientId") Long clientId,
            @Param("statuses") Collection<ConsultantClientMapping.MappingStatus> statuses);

    List<ConsultantClientMapping> findByTenantIdAndConsultantAndClientAndStatusIn(String tenantId, User consultant,
            User client, Collection<ConsultantClientMapping.MappingStatus> statuses);
    
    // 상담사와 내담자로 활성 상태의 매칭 존재 여부 확인 (tenantId 필터링 필수)
    boolean existsByTenantIdAndConsultantAndClientAndStatus(String tenantId, User consultant, User client, ConsultantClientMapping.MappingStatus status);
    
    // 상담사별 활성 매칭 수 조회 (tenantId 필터링)
    @Query("SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.consultant = :consultant AND m.status = 'ACTIVE'")
    long countActiveMappingsByConsultant(@Param("tenantId") String tenantId, @Param("consultant") User consultant);
    
    // 내담자별 활성 매칭 수 조회 (tenantId 필터링)
    @Query("SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.client = :client AND m.status = 'ACTIVE'")
    long countActiveMappingsByClient(@Param("tenantId") String tenantId, @Param("client") User client);
    
    // 날짜 범위로 매칭 조회 (tenantId 필터링)
    @Query("SELECT m FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.startDate >= :startDate AND m.endDate <= :endDate")
    List<ConsultantClientMapping> findByDateRange(@Param("tenantId") String tenantId,
                                                 @Param("startDate") java.time.LocalDate startDate, 
                                                 @Param("endDate") java.time.LocalDate endDate);

    /**
     * 내담자별 매핑 건수 배치 집계 (summary view용 — JOIN FETCH 없이 COUNT).
     *
     * @param tenantId 테넌트 ID
     * @return [0]=clientId(Long), [1]=count(Long)
     * @since 2026-09-22
     */
    @Query("SELECT m.client.id, COUNT(m) FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.isDeleted = false AND m.client.id IS NOT NULL "
            + "GROUP BY m.client.id")
    List<Object[]> countMappingsGroupedByClientId(@Param("tenantId") String tenantId);
    
    // 테넌트별 모든 매칭을 관련 엔티티와 함께 조회 (tenantId 필터링 필수)
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client WHERE m.tenantId = :tenantId ORDER BY m.updatedAt DESC, m.createdAt DESC")
    List<ConsultantClientMapping> findAllWithDetailsByTenantId(@Param("tenantId") String tenantId);

    /**
     * 매핑 LIST DB 페이징 1단계 — ID만 (JOIN FETCH + Pageable 안티패턴 회피).
     *
     * @param tenantId 테넌트 ID
     * @param pageable 페이지 (Sort 없이 사용 — ORDER BY 는 쿼리 고정)
     * @return mapping id 페이지
     * @author CoreSolution
     * @since 2026-09-23
     */
    @Query(value = "SELECT m.id FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId "
            + "ORDER BY m.updatedAt DESC, m.createdAt DESC, m.id DESC",
            countQuery = "SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId")
    Page<Long> findIdsByTenantIdOrderByUpdatedAtDesc(
            @Param("tenantId") String tenantId,
            Pageable pageable);

    /**
     * 매핑 LIST DB 페이징 2단계 — ID IN + consultant/client JOIN FETCH.
     * 호출부에서 ID 페이지 순서를 재정렬한다.
     *
     * @param tenantId 테넌트 ID
     * @param ids      매핑 ID 집합
     * @return fetch-join 된 매핑 (순서 미보장)
     * @author CoreSolution
     * @since 2026-09-23
     */
    @Query("SELECT DISTINCT m FROM ConsultantClientMapping m "
            + "LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId AND m.id IN :ids")
    List<ConsultantClientMapping> findWithDetailsByTenantIdAndIdIn(
            @Param("tenantId") String tenantId,
            @Param("ids") Collection<Long> ids);

    /**
     * with-mapping-info full 페이지 — 페이지 내담자 ID 집합의 매핑만 JOIN FETCH.
     *
     * @param tenantId  테넌트 ID
     * @param clientIds 내담자(user) ID 집합
     * @return fetch-join 된 매핑
     * @author CoreSolution
     * @since 2026-09-23
     */
    @Query("SELECT DISTINCT m FROM ConsultantClientMapping m "
            + "LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId AND m.client.id IN :clientIds")
    List<ConsultantClientMapping> findAllWithDetailsByTenantIdAndClientIdIn(
            @Param("tenantId") String tenantId,
            @Param("clientIds") Collection<Long> clientIds);
    
    // 테넌트별 활성 매칭을 관련 엔티티와 함께 조회 (tenantId 필터링 필수)
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client WHERE m.tenantId = :tenantId AND m.status = 'ACTIVE'")
    List<ConsultantClientMapping> findActiveMappingsWithDetailsByTenantId(@Param("tenantId") String tenantId);
    
    // 상담사 ID로 매칭 조회 (특정 상태 제외, tenantId 필터링)
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.status != :status")
    List<ConsultantClientMapping> findByConsultantIdAndStatusNot(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("status") ConsultantClientMapping.MappingStatus status);
    
    // 상담사 ID와 브랜치 코드로 매칭 조회 (특정 상태 제외, tenantId 필터링)
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.branchCode = :branchCode AND m.status != :status")
    List<ConsultantClientMapping> findByConsultantIdAndBranchCodeAndStatusNot(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("branchCode") String branchCode, @Param("status") ConsultantClientMapping.MappingStatus status);
    
    // 내담자 ID로 매칭 조회 (특정 상태 제외, tenantId 필터링)
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client WHERE m.tenantId = :tenantId AND m.client.id = :clientId AND m.status != :status")
    List<ConsultantClientMapping> findByClientIdAndStatusNot(@Param("tenantId") String tenantId, @Param("clientId") Long clientId, @Param("status") ConsultantClientMapping.MappingStatus status);

    /**
     * 내담자 매핑 전체 조회 (TERMINATED 포함, 패키지 결제 이력용).
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 ID
     * @return consultant/client fetch join 된 매핑 목록
     * @since 2026-07-28
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId AND m.client.id = :clientId "
            + "ORDER BY m.createdAt DESC")
    List<ConsultantClientMapping> findAllByTenantIdAndClientIdWithDetails(
            @Param("tenantId") String tenantId,
            @Param("clientId") Long clientId);

    /**
     * 내담자의 테넌트 내 첫 매핑 ID (삭제 제외, TERMINATED 포함).
     *
     * <p>CLIENT_WELCOME_FIRST 가 첫 매핑에서만 발송되도록 판정하는 데 쓴다.</p>
     *
     * @param tenantId 테넌트 ID (필수)
     * @param clientId 내담자 ID
     * @return 가장 작은 매핑 ID, 매핑이 없으면 {@code null}
     * @since 2026-12-07
     */
    @Query("SELECT MIN(m.id) FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.client.id = :clientId AND m.isDeleted = false")
    Long findFirstMappingIdByTenantIdAndClientId(
            @Param("tenantId") String tenantId, @Param("clientId") Long clientId);

    /**
     * 내담자({@code clientId}) 의 모든 매핑(TERMINATED 포함) {@code usedSessions} 합산.
     *
     * <p>일정 상세 모달의 "누적 상담 N회" 라벨 SSOT. {@code users.past_session_count} 와 합쳐서
     * {@code clientLifetimeSessionCount} 산출.</p>
     *
     * @param tenantId 멀티테넌트 ID
     * @param clientId 내담자 ID
     * @return 매핑 {@code used_sessions} 합. 매핑 없거나 모두 0 이면 0.
     * @since 2026-06-08
     */
    @Query("SELECT COALESCE(SUM(m.usedSessions), 0) FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.client.id = :clientId")
    long sumUsedSessionsByClientId(@Param("tenantId") String tenantId, @Param("clientId") Long clientId);
    
    // 상담사 ID로 매칭 조회 (문자열 상태로 특정 상태 제외, tenantId 필터링)
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.status != :status")
    List<ConsultantClientMapping> findByConsultantIdAndStatusNotString(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("status") String status);
    
    // 상담사 ID로 특정 상태의 매칭 조회 (tenantId 필터링)
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.status = :status")
    List<ConsultantClientMapping> findByConsultantIdAndStatus(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("status") ConsultantClientMapping.MappingStatus status);

    /**
     * 상담사·상태 목록(앱 AT_RISK=복수 매핑 상태 등)으로 매핑 조회 (tenantId 필터링)
     */
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.status IN :statuses")
    List<ConsultantClientMapping> findByConsultantIdAndStatusIn(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("statuses") List<ConsultantClientMapping.MappingStatus> statuses);

    // 상담사 ID로 모든 매핑 조회 (tenantId 필터링)
    @Query("SELECT m FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId")
    List<ConsultantClientMapping> findByConsultantId(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId);

    // 상담사·내담자·테넌트·상태로 매칭 1건 조회 (예약 취소 시 회기 복원용)
    @Query("SELECT m FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.client.id = :clientId AND m.status IN ('ACTIVE', 'SESSIONS_EXHAUSTED')")
    java.util.Optional<ConsultantClientMapping> findActiveOrExhaustedByTenantIdAndConsultantIdAndClientId(
        @Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("clientId") Long clientId);

    /**
     * 상담사·내담자·테넌트·ACTIVE/SESSIONS_EXHAUSTED 매칭 목록 조회 (복수 매핑 시 NonUnique 방지).
     *
     * @since 2026-06-26
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.client.id = :clientId "
            + "AND m.status IN ('ACTIVE', 'SESSIONS_EXHAUSTED') "
            + "ORDER BY m.updatedAt DESC, m.createdAt DESC")
    List<ConsultantClientMapping> findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId);

    /**
     * 예약 즉시/리마인더 SMS 전용: ACTIVE·SESSIONS_EXHAUSTED·PENDING_PAYMENT 매핑 목록.
     *
     * <p>현장결제(SAME_DAY) 가예약은 매핑이 {@code PENDING_PAYMENT} 인 채 등록되므로
     * {@link #findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId} 로는 {@code totalSessions}
     * 를 읽지 못해 즉시 SMS 가 skip 된다. 회기 차감 등 기존 ACTIVE-only 호출처에는 사용하지 말 것.
     *
     * @param tenantId     테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param clientId     내담자 사용자 ID
     * @return 후보 매핑 (없으면 empty)
     * @since 2026-07-19
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.client.id = :clientId "
            + "AND m.status IN ('ACTIVE', 'SESSIONS_EXHAUSTED', 'PENDING_PAYMENT') "
            + "ORDER BY m.updatedAt DESC, m.createdAt DESC")
    List<ConsultantClientMapping> findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId);

    /**
     * 회기 차감 보정 배치용: 결제 승인된 활성/입금대기 매핑 1건 조회.
     *
     * <p>상태가 ACTIVE 또는 DEPOSIT_PENDING 이고 paymentStatus 가 APPROVED 인 매핑만 회기 차감을
     * 시도할 수 있다. {@code remainingSessions} 가 0 이면 alert 로 분기 (배치 잡).</p>
     *
     * @param tenantId     테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param clientId     내담자 사용자 ID
     * @return 활성·결제 승인 매핑 (없으면 empty)
     * @since 2026-06-05
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId "
            + "  AND m.consultant.id = :consultantId "
            + "  AND m.client.id = :clientId "
            + "  AND m.status IN ('ACTIVE', 'DEPOSIT_PENDING') "
            + "  AND m.paymentStatus = 'APPROVED'")
    java.util.Optional<ConsultantClientMapping> findActiveByConsultantAndClient(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId);

    /**
     * 회기 차감 보정 배치용: {@link #findActiveByConsultantAndClient} 와 같은 조건의 목록 조회.
     *
     * <p>월 정액은 이번 기간과 다음 기간이 함께 있을 수 있어 1건 조회로는 NonUnique 가 난다.</p>
     *
     * @param tenantId     테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param clientId     내담자 사용자 ID
     * @return 활성·결제 승인 매핑 목록 (없으면 빈 목록)
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId "
            + "  AND m.consultant.id = :consultantId "
            + "  AND m.client.id = :clientId "
            + "  AND m.status IN ('ACTIVE', 'DEPOSIT_PENDING') "
            + "  AND m.paymentStatus = 'APPROVED' "
            + "ORDER BY m.updatedAt DESC, m.createdAt DESC")
    List<ConsultantClientMapping> findActiveListByConsultantAndClient(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId);

    /**
     * 테넌트별 ACTIVE·SESSIONS_EXHAUSTED 매칭 일괄 조회 (스케줄 목록 N+1 방지).
     */
    @Query("SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId AND m.status IN ('ACTIVE', 'SESSIONS_EXHAUSTED')")
    List<ConsultantClientMapping> findActiveOrExhaustedByTenantId(@Param("tenantId") String tenantId);

    /**
     * 상담사·내담자 매칭 전체(TERMINATED 포함) — 일정 created_at 기준 매칭 역산용.
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.client.id = :clientId "
            + "ORDER BY m.createdAt DESC")
    List<ConsultantClientMapping> findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
            @Param("tenantId") String tenantId,
            @Param("consultantId") Long consultantId,
            @Param("clientId") Long clientId);
    
    // 테넌트별 결제 상태별 매칭 수 조회 (tenantId 필터링 필수)
    @Query("SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.paymentStatus = :paymentStatus")
    long countByTenantIdAndPaymentStatus(@Param("tenantId") String tenantId, @Param("paymentStatus") ConsultantClientMapping.PaymentStatus paymentStatus);
    
    // 테넌트별 결제 상태별 매칭 조회 (tenantId 필터링 필수)
    @Query("SELECT m FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.paymentStatus = :paymentStatus")
    List<ConsultantClientMapping> findByTenantIdAndPaymentStatus(@Param("tenantId") String tenantId, @Param("paymentStatus") ConsultantClientMapping.PaymentStatus paymentStatus);
    
    // 상담사 ID와 상태 목록으로 매칭 수 조회 (tenantId 필터링)
    @Query("SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.consultant.id = :consultantId AND m.status IN :statuses")
    long countByConsultantIdAndStatusIn(@Param("tenantId") String tenantId, @Param("consultantId") Long consultantId, @Param("statuses") List<ConsultantClientMapping.MappingStatus> statuses);

    /**
     * 상담사 목록으로 현재 내담자 수 집계 (배치용).
     *
     * <p>기존 N+1 제거용: consultant 루프에서 호출되던 {@link #countByConsultantIdAndStatusIn}
     * 를 group-by로 일괄 계산합니다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param consultantIds 상담사 사용자 ID 목록
     * @param statuses 매칭 상태 목록 (예: ACTIVE, PAYMENT_CONFIRMED)
     * @return [0]=consultantId(Long), [1]=count(Long)
     * @since 2026-09-04
     */
    @Query("SELECT m.consultant.id, COUNT(m) FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId "
            + "  AND m.consultant.id IN :consultantIds "
            + "  AND m.status IN :statuses "
            + "GROUP BY m.consultant.id")
    List<Object[]> countCurrentClientsByConsultantIdsAndStatusIn(
            @Param("tenantId") String tenantId,
            @Param("consultantIds") List<Long> consultantIds,
            @Param("statuses") List<ConsultantClientMapping.MappingStatus> statuses);
    
    // ==================== 통계 대시보드용 메서드 ====================

    /**
     * 테넌트별 매칭 건수 (상태 무관, DB COUNT — 풀 리스트 로드 금지용).
     *
     * @param tenantId 테넌트 ID
     * @return 매칭 건수
     * @author CoreSolution
     * @since 2026-09-08
     */
    @Query("SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId")
    long countAllByTenantId(@Param("tenantId") String tenantId);

    /**
     * 테넌트별 특정 상태 매칭 건수 (DB COUNT).
     *
     * @param tenantId 테넌트 ID
     * @param status 매핑 상태
     * @return 해당 상태 매칭 건수
     * @author CoreSolution
     * @since 2026-09-08
     */
    @Query("SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.status = :status")
    long countByTenantIdAndStatus(
            @Param("tenantId") String tenantId,
            @Param("status") ConsultantClientMapping.MappingStatus status);
    
    /**
     * 특정 상태 목록의 매칭 수 조회 (tenantId 필터링)
     */
    @Query("SELECT COUNT(m) FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId AND m.status IN :statuses")
    long countByStatusIn(@Param("tenantId") String tenantId, @Param("statuses") List<String> statuses);
    
    /**
     * 최근 매칭 조회 (이름, 생성일시) - tenantId 필터링
     */
    @Query(value = "SELECT CONCAT(m.consultant.name, ' - ', m.client.name), m.createdAt FROM ConsultantClientMapping m WHERE m.tenantId = :tenantId ORDER BY m.createdAt DESC LIMIT :limit", nativeQuery = false)
    List<Object[]> findRecentMappings(@Param("tenantId") String tenantId, @Param("limit") int limit);

    /**
     * 옵션 B R4 — 디러티 PENDING_PAYMENT 매핑 페이지 조회.
     *
     * <p>합의서: {@code docs/project-management/2026-05-28/OPTION_B_RESERVATION_FIRST_PLAN.md}.
     * 어드민이 매칭 생성 후 {@code ageHours} 시간 이상 결제가 들어오지 않은 PENDING_PAYMENT
     * 매핑을 페이지 단위로 조회한다. tenantId 격리 필수.
     * {@code paymentStatus=REFUNDED} 는 결제대기 큐와 동일하게 제외한다.</p>
     *
     * @param tenantId  테넌트 ID (필수)
     * @param threshold 기준 시각 (LOCAL_DATE_TIME, NOW - ageHours)
     * @param pageable  페이지·정렬 정보
     * @return PENDING_PAYMENT + non-REFUNDED + createdAt &lt; threshold 페이지 (consultant/client fetch join)
     */
    @Query(value = "SELECT m FROM ConsultantClientMapping m LEFT JOIN FETCH m.consultant LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId AND m.status = 'PENDING_PAYMENT' "
            + "AND (m.paymentStatus IS NULL OR m.paymentStatus <> '"
            + MappingStatusConstants.REFUNDED + "') "
            + "AND m.createdAt < :threshold "
            + "ORDER BY m.createdAt ASC",
        countQuery = "SELECT COUNT(m) FROM ConsultantClientMapping m "
                + "WHERE m.tenantId = :tenantId AND m.status = 'PENDING_PAYMENT' "
                + "AND (m.paymentStatus IS NULL OR m.paymentStatus <> '"
                + MappingStatusConstants.REFUNDED + "') "
                + "AND m.createdAt < :threshold")
    Page<ConsultantClientMapping> findDirtyPendingPaymentMappings(
            @Param("tenantId") String tenantId,
            @Param("threshold") LocalDateTime threshold,
            Pageable pageable);

    // ==================== 관리자용 매핑 배치(스케줄 N+1 제거) ====================

    /**
     * 일정(createdAt 기준) 시점 역산(totalSessions) 배치를 위한 매핑 후보 일괄 조회.
     *
     * <p>기존 {@code ScheduleMappingContextResolver#resolveMappingForScheduleAtBookingTime} 경로에서
     * schedule row 별로 {@code findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc}
     * 를 호출하던 N+1을 제거하기 위한 용도다.</p>
     *
     * <p>원본 resolver 쿼리와 동일하게 {@code isDeleted} 필터를 포함하지 않는다. UI/도메인
     * 정합성을 우선한다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param consultantIds 상담사 ID 목록
     * @param clientIds 내담자 ID 목록
     * @return 매핑 후보 목록 (createdAt DESC)
     * @since 2026-09-03
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "LEFT JOIN FETCH m.consultant "
            + "LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId "
            + "  AND m.consultant.id IN :consultantIds "
            + "  AND m.client.id IN :clientIds "
            + "ORDER BY m.createdAt DESC")
    List<ConsultantClientMapping> findAllByTenantIdAndConsultantIdInAndClientIdInOrderByCreatedAtDesc(
            @Param("tenantId") String tenantId,
            @Param("consultantIds") List<Long> consultantIds,
            @Param("clientIds") List<Long> clientIds);

    /**
     * 매핑Id 기반(totalSessions 조회) 배치용 일괄 조회.
     *
     * <p>기존 {@code mappingRepository.findByTenantIdAndId}와 동일하게 {@code isDeleted=false}만
     * 반환한다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param ids 매핑 ID 목록
     * @return 매핑 목록
     * @since 2026-09-03
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId AND m.isDeleted = false AND m.id IN :ids")
    List<ConsultantClientMapping> findByTenantIdAndIdInAndIsDeletedFalse(
            @Param("tenantId") String tenantId,
            @Param("ids") java.util.Collection<Long> ids);

    /**
     * leftover occupying 완료 rem 백필 후보. ACTIVE + rem&gt;0 + 승계 notes만.
     * CANCELLED leftover 복구 쿼리와 분리한다.
     *
     * @param tenantId 테넌트 ID
     * @param status ACTIVE
     * @param targetArrow 소스 notes 타깃 화살표
     * @param sourceMarker 승계 마커
     * @return 후보 매핑
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "LEFT JOIN FETCH m.consultant "
            + "LEFT JOIN FETCH m.client "
            + "WHERE m.tenantId = :tenantId "
            + "AND m.status = :status "
            + "AND m.remainingSessions > 0 "
            + "AND m.notes IS NOT NULL "
            + "AND (m.notes LIKE CONCAT('%', :targetArrow, '%') "
            + "     OR m.notes LIKE CONCAT('%', :sourceMarker, '%'))")
    List<ConsultantClientMapping> findActiveWithRemainingAndSuccessionNotes(
            @Param("tenantId") String tenantId,
            @Param("status") ConsultantClientMapping.MappingStatus status,
            @Param("targetArrow") String targetArrow,
            @Param("sourceMarker") String sourceMarker);

    /**
     * 짧은 시간창 내 동일 상담사·내담자·패키지명 매칭 중복 생성 가드.
     *
     * <p>관리자 매칭 배정 UI 다중 클릭/중복 제출 시 같은 tenant·상담사·내담자·packageName 조합의
     * 매칭이 짧은 시간창(예: 30초) 안에 이미 존재하면 신규 생성을 거부하기 위한 존재 여부 조회.
     * 서로 다른 packageName 은 이 메서드의 조건에 포함되지 않으므로 짧은 시간 안에도 허용된다.</p>
     *
     * @param tenantId    테넌트 ID
     * @param consultantId 상담사 사용자 ID
     * @param clientId    내담자 사용자 ID
     * @param packageName 패키지명 (trim 정규화된 값)
     * @param createdAt   이 시각 이후(포함) 생성된 매핑만 대상
     * @return 조건을 만족하는 매핑이 하나라도 있으면 true
     * @author MindGarden
     * @since 2026-10-14
     */
    /**
     * 병합 완료된 추가 패키지 매핑 배치 조회 (표시명 조합 전용, tenantId·clientId 격리).
     *
     * @param tenantId     테넌트 ID
     * @param clientIds    내담자 ID 집합
     * @param mergedMarker 병합 완료 마커 ({@code AdminServiceUserFacingMessages#NOTES_ADDITIONAL_MAPPING_MERGED_MARKER})
     * @return TERMINATED + 미삭제 + 병합 완료 notes 보유 매핑 (병합 순)
     */
    @Query("SELECT m FROM ConsultantClientMapping m "
            + "WHERE m.tenantId = :tenantId "
            + "AND m.client.id IN :clientIds "
            + "AND m.isDeleted = false "
            + "AND m.status = 'TERMINATED' "
            + "AND m.notes LIKE CONCAT('%', :mergedMarker, '%') "
            + "ORDER BY m.terminatedAt ASC, m.createdAt ASC, m.id ASC")
    List<ConsultantClientMapping> findMergedAdditionalMappingsByTenantIdAndClientIdIn(
            @Param("tenantId") String tenantId,
            @Param("clientIds") java.util.Collection<Long> clientIds,
            @Param("mergedMarker") String mergedMarker);

    boolean existsByTenantIdAndConsultant_IdAndClient_IdAndPackageNameAndCreatedAtGreaterThanEqual(
            String tenantId, Long consultantId, Long clientId, String packageName, LocalDateTime createdAt);
}
