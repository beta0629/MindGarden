package com.coresolution.consultation.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.coresolution.consultation.dto.AdminListPageResult;
import com.coresolution.consultation.dto.ClientRegistrationRequest;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.ConsultantClientMappingResponse;
import com.coresolution.consultation.dto.ConsultantRegistrationRequest;
import com.coresolution.consultation.dto.MappingStatusCloseResponse;
import com.coresolution.consultation.dto.PartialRefundPreviewResponse;
import com.coresolution.consultation.dto.PendingPaymentPackageUpdateRequest;
import com.coresolution.consultation.dto.StaffRegistrationRequest;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.ConsultationsByDayOfWeekResponse;
import com.coresolution.consultation.dto.NewClientsStatisticsResponse;
import com.coresolution.consultation.dto.WeeklyReservationsResponse;
import com.coresolution.consultation.entity.Client;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import org.springframework.data.domain.Pageable;
import com.coresolution.consultation.service.support.MergedPackageDisplayResolver.MergedPackageDisplay;

/**
 * 관리자 서비스 인터페이스
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
public interface AdminService {

    /**
     * 상담사 등록
     */
    User registerConsultant(ConsultantRegistrationRequest request);

    /**
     * 내담자 등록
     */
    Client registerClient(ClientRegistrationRequest request);

    /**
     * 스태프(사무원) 등록 - 신규 사용자 생성 후 role=STAFF 부여
     */
    User registerStaff(StaffRegistrationRequest request);

    /**
     * 상담사-내담자 매칭 생성. 결제(PaymentServiceImpl)·TestData 등 기존 호출자 호환용이며,
     * 짧은 시간창 중복 생성 가드가 없다. 관리자 수동 배정 UI 경로는 {@link #createMappingFromAdmin}을 사용한다.
     */
    ConsultantClientMapping createMapping(ConsultantClientMappingCreateRequest request);

    /**
     * 관리자 수동 매칭 배정(AdminController) 전용 매칭 생성.
     *
     * <p>내담자 users 행을 FOR UPDATE로 잠가 동시 요청을 직렬화한 뒤, 짧은 시간창(기본 30초) 내
     * 동일 상담사·내담자·packageName 매칭이 이미 있으면 신규 생성을 거부한다. 그 외 동작은
     * {@link #createMapping}과 동일하다.</p>
     *
     * @param request 매칭 생성 요청
     * @return 생성된 매칭
     * @author MindGarden
     * @since 2026-10-14
     */
    ConsultantClientMapping createMappingFromAdmin(ConsultantClientMappingCreateRequest request);

    /**
     * 월 정액 연결 온라인 회기권 구매용 배정. 같은 쌍의 DEPOSIT_PENDING·INACTIVE·SUSPENDED 회기권을
     * 자동 종료하지 않고, 기존 ACTIVE 회기권에 추가 패키지로 합산하지 않는다.
     * 관리자 신규 배정({@link #createMappingFromAdmin})의 자동 종료·합산 규칙은 바꾸지 않는다.
     *
     * @param request 매칭 생성 요청
     * @return 생성된 매칭
     */
    ConsultantClientMapping createSessionPassMappingWithoutAutoTerminate(
            ConsultantClientMappingCreateRequest request);

    /**
     * 모든 상담사 조회
     */
    List<User> getAllConsultants();
    
    /**
     * 모든 상담사 조회 (전문분야 상세 정보 포함)
     */
    List<Map<String, Object>> getAllConsultantsWithSpecialty();
    
    /**
     * 휴무 정보를 포함한 상담사 목록 조회 (관리자 스케줄링·선생님 색 팔레트용).
     * 비활성 포함, {@code isDeleted=false}(삭제)만 제외. 응답 {@code isActive} 유지.
     *
     * @param date 휴무 조회 기준일 (yyyy-MM-dd)
     * @return 상담사 Map 목록 (비활성 포함)
     */
    List<Map<String, Object>> getAllConsultantsWithVacationInfo(String date);

    /**
     * 모든 내담자 조회
     */
    List<Client> getAllClients();

    /**
     * 통합 내담자 데이터 조회 (매칭 정보, 결제 상태, 남은 세션 등 포함)
     */
    List<Map<String, Object>> getAllClientsWithMappingInfo();

    /**
     * 통합 내담자 데이터 조회.
     *
     * @param view {@code summary} 이면 매칭 큐/KPI 용 슬림 페이로드, 그 외·null 이면 기존 fat 페이로드
     * @return 내담자 Map 목록
     * @since 2026-09-22
     */
    List<Map<String, Object>> getAllClientsWithMappingInfo(String view);

    /**
     * 통합 내담자 데이터 DB 페이징 조회 (목록 엔드포인트용).
     *
     * @param view     summary/matching-queue 이면 슬림, 그 외 full
     * @param pageable 페이지 (tenant 격리, 가시 lifecycle 필터)
     * @return content + totalCount
     * @author CoreSolution
     * @since 2026-09-23
     */
    AdminListPageResult<Map<String, Object>> getClientsWithMappingInfoPage(String view, Pageable pageable);

    /**
     * 모든 매칭 조회 (엔티티만 — per-row initialize/reopen 없음).
     * LIST 엔드포인트는 {@link #getMappingsPage} 사용.
     */
    List<ConsultantClientMapping> getAllMappings();

    /**
     * 매칭 목록 DB 페이징 (ID 페이지 → JOIN FETCH, updatedAt DESC 순서 유지).
     *
     * @param pageable 페이지
     * @return content + totalCount
     * @author CoreSolution
     * @since 2026-09-23
     */
    AdminListPageResult<ConsultantClientMapping> getMappingsPage(Pageable pageable);

    /**
     * mappings LIST 응답용 — 슬라이스된 페이지에만 reopenIfLeftover + Hibernate.initialize.
     * 완료 상담 일정이 있는 단회기(ACTIVE)는 같은 경로에서 회기 소진으로 맞춘다.
     *
     * @param pageMappings 이미 슬라이스된 매핑 목록 (null/empty 무시)
     * @author CoreSolution
     * @since 2026-09-23
     */
    void prepareMappingsPageForListResponse(List<ConsultantClientMapping> pageMappings);

    /**
     * 상담사·내담자 쌍 중 {@code fromDate}(포함) 이후 점유 상담 일정이 있는 쌍의 키 집합
     * ({@code consultantId + "_" + clientId}). 통합 스케줄 «일정 등록» 중복 진입 방지용.
     */
    Set<String> getConsultantClientKeysWithOccupyingSchedulesOnOrAfter(String tenantId, LocalDate fromDate);

    /**
     * mappingId 기준 상담 일정 이력(OPEN + COMPLETED)이 1건 이상인 ID 집합.
     * 점유 SSOT: {@code ScheduleStatus#occupyingStatusesForConsultationScheduleHistory}
     * 통합 스케줄 카드 {@code hasConsultationSchedule}(일정 이력 있음) enrich 용.
     * <p>레거시 {@code mapping_id IS NULL} 행은 포함되지 않음 —
     * {@link #getConsultantClientKeysWithOccupyingConsultationSchedules} 와 OR enrich.</p>
     */
    Set<Long> getMappingIdsWithOccupyingConsultationSchedules(String tenantId);

    /**
     * mappingId 기준 OPEN 점유(TENTATIVE/BOOKED/CONFIRMED/IN_PROGRESS, COMPLETED 제외)가 있는 ID 집합.
     * 가예약 rem=0 일정등록 차단 {@code hasOpenOccupyingConsultationSchedule} enrich 용.
     * 현재 매핑만 — 쌍(pair) 이력은 포함하지 않음.
     */
    Set<Long> getMappingIdsWithOpenOccupyingConsultationSchedules(String tenantId);

    /**
     * 날짜 무관 상담 일정 이력이 있는 상담사·내담자 쌍 키 집합
     * ({@code consultantId + "_" + clientId}).
     * 점유 SSOT: {@code ScheduleStatus#occupyingStatusesForConsultationScheduleHistory}
     * (COMPLETED 포함). 레거시 null mapping_id·다른 mappingId 이력을
     * 카드 {@code hasConsultationSchedule} 표시에 반영하기 위함. 가예약 일정등록 차단에는 쓰지 않음.
     */
    Set<String> getConsultantClientKeysWithOccupyingConsultationSchedules(String tenantId);

    /**
     * mappingId별 {@code fromDate}(포함) 이후 가장 이른 점유 상담일.
     * 통합 스케줄 카드 {@code nextConsultationDate} enrich 용.
     */
    Map<Long, LocalDate> getNextConsultationDateByMappingId(String tenantId, LocalDate fromDate);

    /**
     * mappingId별 점유 상담 일정 요약 목록 (청구 스캔용 카드 enrich).
     * 각 항목: id, mappingId, date, startTime, status, sessionSequence.
     * 점유 SSOT: {@code ScheduleStatus#occupyingStatusesForConsultationScheduleHistory}
     * (COMPLETED 포함). 목록 API 호출마다 schedules 를 재조회 — 스냅샷·캐시 고정 금지.
     * 표시 상한·「외 N건」은 FE에서 처리. mappingIds 가 비면 빈 맵.
     * 기관연동 카드 누적·월별 한눈은 이 매핑 스코프만 사용 (형제 매핑 혼입 금지).
     * Side Peek 월 청구 union 은 {@code institutionLinkConsultationSchedules} 별도 enrich.
     */
    Map<Long, List<Map<String, Object>>> getConsultationSchedulesByMappingId(
            String tenantId, Collection<Long> mappingIds);

    /**
     * clientId별 점유 상담 일정 요약 (legacy enrich·호환).
     * 카드 누적 SSOT 아님 — 형제 IL·SAME_DAY 혼입 가능.
     * Side Peek 월 청구는 {@code institutionLinkConsultationSchedules} 로 필터해 사용.
     * 상태 SSOT는 {@link #getConsultationSchedulesByMappingId} 와 동일(COMPLETED 포함).
     */
    Map<Long, List<Map<String, Object>>> getConsultationSchedulesByClientId(
            String tenantId, Collection<Long> clientIds);

    /**
     * clientId별 COMPLETED 상담 일정 건수 (legacy lifetime).
     * 기관연동 카드 「이 연동 누적」표시 SSOT 아님 —
     * 카드는 mapping {@code consultationSchedules} COMPLETED 건수를 쓴다.
     */
    Map<Long, Long> getCompletedConsultationCountByClientId(
            String tenantId, Collection<Long> clientIds);

    /**
     * 내담자별 초기상담 결제 요약 (재무 FT SSOT).
     * <p>
     * 우선 {@code INSTITUTION_LINK_PREPAID} INCOME, 없으면 IL 내담자에 한해
     * {@code CONSULTANT_CLIENT_MAPPING} INCOME. contract {@code prepaid_amount}·
     * client denorm·하드코딩 10만 사용 금지. 형제 IL 매핑에도 동일 내담자 FT를 노출.
     * </p>
     *
     * @param tenantId                 테넌트 ID
     * @param mappingIdToClientId      mappingId → clientId
     * @param institutionLinkClientIds IL 매핑/engagement 내담자 (fallback FT 스코프)
     * @return clientId →
     *         financialTransactionId / amount / transactionDate / status /
     *         relatedMappingId / relatedEntityType
     */
    Map<Long, Map<String, Object>> getInitialConsultationPaymentByClientId(
            String tenantId,
            Map<Long, Long> mappingIdToClientId,
            Collection<Long> institutionLinkClientIds);

    /**
     * 내담자별 타기관 연계 ACTIVE 계약 월결제 금액 (계약 SSOT).
     * <p>
     * {@code monthly_amount &lt;= 0} 이면 맵에 넣지 않는다. prepaid_amount·DATAFIX 금지.
     * 동일 내담자 복수 ACTIVE 시 최신(id 큰) 계약을 쓴다.
     * </p>
     *
     * @param tenantId  테넌트 ID
     * @param clientIds 내담자 ID 목록
     * @return clientId → monthlyAmount
     */
    Map<Long, Long> getInstitutionLinkMonthlyAmountByClientId(
            String tenantId, Collection<Long> clientIds);

    /**
     * 상담사 정보 수정
     */
    User updateConsultant(Long id, ConsultantRegistrationRequest request);

    /**
     * 상담사 등급 업데이트
     */
    User updateConsultantGrade(Long id, String grade);

    /**
     * 내담자 정보 수정
     */
    Client updateClient(Long id, ClientRegistrationRequest request);

    /**
     * 매칭 정보 수정 (JPA 만 — ERP 동기화는 {@link MappingUpdateService} 가 트랜잭션 밖에서 먼저 실행)
     */
    ConsultantClientMappingResponse updateMapping(Long id, ConsultantClientMappingCreateRequest request, String updatedBy);

    /**
     * 매칭 수정 전 ERP 동기화(UpdateMappingInfo) 필요 여부·인자 (읽기 트랜잭션).
     *
     * @param id 매칭 ID
     * @param request 수정 요청
     * @param updatedBy 수정자
     * @return 동기화 인자, 불필요하면 empty
     */
    java.util.Optional<com.coresolution.consultation.dto.MappingPackageErpSyncPlan> planMappingPackageErpSync(
            Long id, ConsultantClientMappingCreateRequest request, String updatedBy);

    /**
     * 매칭 회기 수 변경 요청의 dry-run 불변식 검증 (엔티티 mutate/save 없음).
     *
     * <p>ERP UpdateMappingInfo 호출 전에 선행해야 한다. 위반 시 {@link IllegalArgumentException}(HTTP 400).</p>
     *
     * @param id 매칭 ID
     * @param request 수정 요청
     * @throws IllegalArgumentException 회기 불변식·파생 규칙 위반
     */
    void assertMappingSessionUpdate(Long id, ConsultantClientMappingCreateRequest request);

    /**
     * 가계약(PENDING_PAYMENT) 매칭의 패키지·가격·총 회기만 동일 매핑에 갱신한다.
     *
     * <p>허용: {@code MappingStatus.PENDING_PAYMENT} (+ paymentStatus PENDING).
     * remainingSessions/usedSessions 는 변경하지 않는다 (0 유지).
     * UpdateMappingInfo·수입 FT·스케줄 create/update/cancel·ScheduleSlotGuard 호출 금지.</p>
     *
     * @param id        매핑 ID
     * @param request   패키지명·가격·총 회기
     * @param updatedBy 수정자 표시명 (감사 로그용, 선택)
     * @return 갱신된 매핑 DTO (트랜잭션 내 fromEntity — LAZY 직렬화 방지)
     * @throws IllegalArgumentException 요청 누락·검증 실패
     * @throws IllegalStateException    허용되지 않은 매핑/결제 상태
     */
    ConsultantClientMappingResponse updatePendingPaymentPackage(
            Long id,
            PendingPaymentPackageUpdateRequest request,
            String updatedBy);

    /**
     * 상담사 삭제 (USER_LIFECYCLE_TERMINATION_POLICY §0.1 Q5 — 7일 보존 윈도우 진입).
     *
     * <p>Phase 2-β 정착(v1.1) 이후 본 메서드는 하드/소프트 삭제를 직접 수행하지 않고
     * {@code UserLifecycleService.transitionTo(..., DELETED_BY_ADMIN, ...)} 단일 진입점으로
     * 위임한다. 활성 매핑·미래 스케줄 가드는 기존대로 유지한다.</p>
     *
     * @param id            대상 상담사 users.id
     * @param adminUserId   강제 종료를 수행한 어드민 users.id (감사 추적 필수)
     * @param adminRoleCode 어드민 행위자 role 코드 (예: ADMIN / HQ_ADMIN / BRANCH_SUPER_ADMIN)
     * @param reason        강제 종료 사유 (audit_logs / destruction_logs 적재, 필수)
     */
    void deleteConsultant(Long id, Long adminUserId, String adminRoleCode, String reason);

    /**
     * 상담사 삭제 — 레거시 시그니처(기본 reason 자동 채움) 호환 위임.
     *
     * @deprecated Phase 2-β 이후 모든 호출은 {@link #deleteConsultant(Long, Long, String, String)}
     *     을 사용해야 한다. 본 시그니처는 컨트롤러 마이그레이션 동안 후방 호환만 유지하며,
     *     adminUserId/reason 누락 시 audit 추적이 약화되므로 호출 금지.
     */
    @Deprecated
    void deleteConsultant(Long id);

    /**
     * 상담사 삭제 (다른 상담사로 이전 포함)
     */
    void deleteConsultantWithTransfer(Long consultantId, Long transferToConsultantId, String reason);
    
    /**
     * 상담사 삭제 가능 여부 확인
     */
    Map<String, Object> checkConsultantDeletionStatus(Long consultantId);

    /**
     * 내담자 삭제 (USER_LIFECYCLE_TERMINATION_POLICY §0.1 Q5 — 7일 보존 윈도우 진입).
     *
     * <p>Phase 2-β 정착(v1.1) 이후 본 메서드는 하드/소프트 삭제를 직접 수행하지 않고
     * {@code UserLifecycleService.transitionTo(..., DELETED_BY_ADMIN, ...)} 단일 진입점으로
     * 위임한다. 활성 매핑·결제 대기·미래 스케줄 가드는 기존대로 유지한다.</p>
     *
     * @param id            대상 내담자 users.id
     * @param adminUserId   강제 종료를 수행한 어드민 users.id (감사 추적 필수)
     * @param adminRoleCode 어드민 행위자 role 코드 (예: ADMIN / HQ_ADMIN / STAFF / BRANCH_SUPER_ADMIN)
     * @param reason        강제 종료 사유 (audit_logs / destruction_logs 적재, 필수)
     */
    void deleteClient(Long id, Long adminUserId, String adminRoleCode, String reason);

    /**
     * 내담자 삭제 — 레거시 시그니처(기본 reason 자동 채움) 호환 위임.
     *
     * @deprecated Phase 2-β 이후 모든 호출은 {@link #deleteClient(Long, Long, String, String)}
     *     을 사용해야 한다. 본 시그니처는 컨트롤러 마이그레이션 동안 후방 호환만 유지하며,
     *     adminUserId/reason 누락 시 audit 추적이 약화되므로 호출 금지.
     */
    @Deprecated
    void deleteClient(Long id);
    
    /**
     * 내담자 삭제 가능 여부 확인
     */
    Map<String, Object> checkClientDeletionStatus(Long clientId);

    /**
     * 스태프(사무원/관리자) 강제 종료 — DELETED_BY_ADMIN 7일 보존 윈도우 진입.
     *
     * <p>USER_LIFECYCLE_TERMINATION_POLICY §0.1 Q5. 본 메서드는 STAFF·ADMIN role 사용자만
     * 삭제 가능하며, 자기 자신·테넌트 마지막 활성 ADMIN 삭제를 가드한다.
     * UserLifecycleService 단일 진입점으로 위임한다.</p>
     *
     * @param id            대상 스태프/관리자 users.id
     * @param adminUserId   강제 종료를 수행한 어드민 users.id (감사 추적 필수)
     * @param adminRoleCode 어드민 행위자 role 코드 (예: ADMIN / HQ_ADMIN)
     * @param reason        강제 종료 사유 (audit_logs / destruction_logs 적재, 필수)
     */
    void deleteStaff(Long id, Long adminUserId, String adminRoleCode, String reason);

    /**
     * 매칭 삭제
     */
    void deleteMapping(Long id);
    
    /**
     * 매칭 강제 종료 (환불 처리)
     */
    void terminateMapping(Long id, String reason);

    /**
     * 매칭 상태-only 종료 (환불·회기·결제·ERP 변경 없음).
     *
     * <p>{@link com.coresolution.consultation.entity.ConsultantClientMapping#terminate(String, String)}
     * 를 재사용한다. 이미 TERMINATED/CANCELLED면 멱등 성공을 반환한다
     * (환불 terminate의 ALREADY_CLOSED 409와 구분).</p>
     *
     * @param id           매핑 ID
     * @param reason       종료 사유 (blank 불가)
     * @param terminatedBy 종료 처리자 (이메일·이름 등)
     * @return 종료 결과 (멱등 여부·취소된 미래 일정 수 포함)
     */
    MappingStatusCloseResponse closeMappingStatusOnly(Long id, String reason, String terminatedBy);

    /**
     * desync-cleanup — 매핑 상태와 무관하게 미래 점유 일정만 CANCELLED 전이.
     * terminate/환불을 호출하지 않는다. 이미 TERMINATED여도 스케줄만 정리한다.
     *
     * @param mappingId 대상 매핑 ID
     * @return 취소된 스케줄 개수
     */
    int cleanupFutureSchedulesForMapping(Long mappingId);
    
    /**
     * 부분 환불 처리 (지정된 회기수만 환불).
     *
     * @param id 매핑 ID
     * @param refundSessions 환불할 회기수
     * @param reason 환불 사유
     * @throws com.coresolution.consultation.exception.MappingAlreadyProcessedException
     *         이미 환불 완료·종료된 배정에 대한 재요청 (HTTP 409)
     */
    void partialRefundMapping(Long id, int refundSessions, String reason);

    /**
     * 회기권 부분 환불 예상액 미리보기. 전표 기록 없이
     * {@code calculateRefundableAmount} + 기환불액 + 원래 총회기로 계산한다.
     * 월 정액은 월 정액 환불 미리보기 API를 사용해야 한다.
     *
     * @param id             매핑 ID
     * @param refundSessions 환불할 회기수
     * @return 예상 환불액
     */
    PartialRefundPreviewResponse previewPartialRefund(Long id, int refundSessions);

    /**
     * 환불 통계 조회
     */
    Map<String, Object> getRefundStatistics(String period);
    
    /**
     * 환불 통계 조회 (지점별 필터링)
     */
    /**
     * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
     */
    @Deprecated
    Map<String, Object> getRefundStatistics(String period, String branchCode);
    
    /**
     * 환불 이력 조회
     */
    Map<String, Object> getRefundHistory(int page, int size, String period, String status);
    
    /**
     * 환불 이력 조회 (지점별 필터링)
     */
    /**
     * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
     */
    @Deprecated
    Map<String, Object> getRefundHistory(int page, int size, String period, String status, String branchCode);
    
    /**
     * ERP 동기화 상태 확인
     */
    Map<String, Object> getErpSyncStatus();
    
    // ==================== 휴가 통계 ====================
    
    /**
     * 상담사별 휴가 통계 조회
     */
    Map<String, Object> getConsultantVacationStats(String period);
    
    /**
     * 지점별 상담사 휴가 통계 조회
     */
    /**
     * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
     */
    @Deprecated
    Map<String, Object> getConsultantVacationStatsByBranch(String period, String branchCode);
    
    /**
     * 지점별 상담 완료 건수 통계 조회
     */
    /**
     * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
     */
    @Deprecated
    List<Map<String, Object>> getConsultationCompletionStatisticsByBranch(String period, String branchCode);

    // ==================== 입금 승인 시스템 ====================

    /**
     * 입금 확인 처리
     */
    ConsultantClientMapping confirmPayment(Long mappingId, String paymentMethod, String paymentReference, Long paymentAmount);

    /**
     * 결제 대기(PENDING_PAYMENT) 매칭만 결제 확인한다. 행 잠금 후 상태를 다시 보므로 같은 매칭에 대한
     * 반복·동시 요청은 두 번째부터 409 로 거부된다.
     *
     * @param mappingId        매칭 ID
     * @param paymentMethod    결제 수단
     * @param paymentReference 결제 참조값
     * @param paymentAmount    결제 금액
     * @return 결제 확인된 매칭
     * @throws com.coresolution.consultation.exception.MappingAlreadyProcessedException 결제 대기가 아닐 때
     */
    ConsultantClientMapping confirmPendingPayment(Long mappingId, String paymentMethod, String paymentReference,
            Long paymentAmount);

    /**
     * 매칭이 쇼핑 주문(PG) 결제로 연결되어 종료 시 PortOne 취소가 필요한지 여부.
     *
     * @param mappingId 매칭 ID
     * @return 쇼핑 주문 환불 경로 대상이면 true
     */
    boolean requiresShopOrderRefund(Long mappingId);

    /**
     * 단건 종료 경로 판정 — 쇼핑 주문(Path B)으로 결제된 매칭이면 그 주문 공개 ID.
     * 결제 대기 매칭·원장 결제 매칭은 empty ({@link #terminateMapping(Long, String)} 경로).
     *
     * @param mappingId 매칭 ID
     * @return Path B 주문 공개 ID (없으면 empty)
     * @throws com.coresolution.consultation.exception.MappingAlreadyProcessedException 이미 종료·취소된 매칭
     */
    java.util.Optional<String> findTerminationShopOrderPublicId(Long mappingId);

    /**
     * 결제 확인 처리 (미수금 상태)
     */
    ConsultantClientMapping confirmPayment(Long mappingId, String paymentMethod, String paymentReference);

    /**
     * 입금 확인 처리 (현금 수입)
     */
    ConsultantClientMapping confirmDeposit(Long mappingId, String depositReference);

    /**
     * Path B PAID 후 상담 매핑 입금 INCOME 존재·금액 SSOT 보장.
     * 없거나 posted 합이 주문 PAID SSOT(cashDue/PG APPROVED 우선)와 다르면
     * 동기 {@code createConsultationIncomeTransaction} 으로 수리(잘못된 INCOME CANCEL 후 재생성).
     * 존재만으로 COMPLETED 하지 않는다.
     * 존재 검증은 입금 쓰기와 같은 {@code REQUIRES_NEW} 안에서만 한다.
     * 부모 트랜잭션(MySQL REPEATABLE READ) 재조회는 커밋된 전표를 못 봐 false-fail 이 되므로 하지 않는다.
     * <p>레거시 Path A — claim=null 위임.</p>
     *
     * @param mapping 상담 매핑
     * @throws IllegalStateException posted 입금 INCOME을 보장할 수 없을 때
     * @throws IllegalArgumentException mapping 이 없거나 테넌트를 결정할 수 없을 때
     * @author MindGarden
     * @since 2026-09-19
     */
    void ensureConsultationDepositIncome(ConsultantClientMapping mapping);

    /**
     * Path B PAID 입금 INCOME 보장 — 현재 주문 claim SSOT.
     * <p>
     * claim 이 있으면 최신 라인 id DESC 가로채기 없이 claim.orderPublicId 라인·금액·적요를 사용한다.
     * Path B(claim 또는 shop-linked)에서 shop identity 없으면 fail-closed.
     * create/heal 후 금액·attribution(remarks orderPublicId) 재검증.
     * </p>
     *
     * @param mapping 상담 매핑
     * @param claim   Path B 주문 claim (null 이면 Path A 레거시)
     * @throws IllegalStateException posted 입금 INCOME을 보장할 수 없을 때
     * @throws IllegalArgumentException mapping 이 없거나 테넌트를 결정할 수 없을 때
     * @author MindGarden
     * @since 2026-09-19
     */
    void ensureConsultationDepositIncome(
            ConsultantClientMapping mapping,
            com.coresolution.consultation.dto.shop.ShopOrderIncomeClaim claim);

    /**
     * Path B 입금 INCOME 보장 — 현재 트랜잭션에 참여(nested {@code REQUIRES_NEW} 없음).
     * <p>
     * 회기 가산과 동일 커밋/롤백 단위로 묶을 때 사용한다. fulfill 원자 TX 전용.
     * heal/재시도 단독 호출은 {@link #ensureConsultationDepositIncome} 을 쓴다.
     * </p>
     *
     * @param mapping 상담 매핑
     * @param claim   Path B 주문 claim (null 이면 Path A 레거시)
     * @throws IllegalStateException posted 입금 INCOME을 보장할 수 없을 때
     * @throws IllegalArgumentException mapping 이 없거나 테넌트를 결정할 수 없을 때
     * @author MindGarden
     * @since 2026-09-22
     */
    void ensureConsultationDepositIncomeInCurrentTransaction(
            ConsultantClientMapping mapping,
            com.coresolution.consultation.dto.shop.ShopOrderIncomeClaim claim);

    /**
     * Path B(쇼핑 주문) 전액 환불 — 매핑 입금 INCOME에 대응하는 EXPENSE 환불 전표 생성.
     * <p>
     * 원본 INCOME은 유지하고 {@code createConsultationRefundTransaction} SSOT로
     * CONSULTATION_REFUND / CONSULTANT_CLIENT_MAPPING_REFUND EXPENSE만 추가한다.
     * 입금 INCOME이 없으면 동일 SSOT로 수리한 뒤 EXPENSE를 만든다(EXPENSE-only 금지).
     * 미사용 전액 무효(INCOME CANCEL) 경로는 사용하지 않는다. 멱등·tenant fail-closed.
     * 적요 SSOT는 주문 라인 titleSnapshot·회기(스냅샷×qty) — mapping.packageName·0회기 fallback 금지.
     * </p>
     *
     * @param tenantId 테넌트 ID (필수)
     * @param mappingId 상담 매핑 ID
     * @param reason 환불 사유 (null이면 기본 문구)
     * @author MindGarden
     * @since 2026-09-19
     */
    void createShopOrderMappingRefundExpense(String tenantId, Long mappingId, String reason);

    /**
     * Path B 전액 환불 EXPENSE — reverse 전 캡처한 titleSnapshot·grantSessions 전달.
     * <p>
     * {@code titleSnapshot}/{@code grantSessions} 가 유효하면 주문 라인 재조회보다 우선한다.
     * 둘 다 없으면 주문 라인 스냅샷을 조회하고, 그래도 없으면 fail-closed.
     * 기존 posted EXPENSE 적요가 SSOT와 다르면 CANCEL 후 재생성(멱등 short-circuit 전 heal).
     * </p>
     *
     * @param tenantId 테넌트 ID (필수)
     * @param mappingId 상담 매핑 ID
     * @param reason 환불 사유
     * @param titleSnapshot 주문 라인 상품명 스냅샷 (null이면 라인 조회)
     * @param grantSessions 회기수 sessionCountSnapshot×qty (null/≤0이면 라인 조회)
     * @author MindGarden
     * @since 2026-09-19
     */
    void createShopOrderMappingRefundExpense(
            String tenantId,
            Long mappingId,
            String reason,
            String titleSnapshot,
            Integer grantSessions);

    /**
     * Path B 전액 환불 EXPENSE — 환불 대상 주문 귀속 claim 포함.
     * <p>
     * {@code orderPublicId} 가 있으면 매핑의 <em>다른</em> 주문 INCOME 을 현재 환불 입금으로
     * 오인하지 않는다. 현재 주문 귀속 INCOME 이 없으면 먼저 생성한 뒤 EXPENSE 를 만든다.
     * </p>
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param reason 환불 사유
     * @param titleSnapshot 주문 라인 상품명
     * @param grantSessions 회기수
     * @param orderPublicId 환불 대상 주문 공개 ID (null이면 라인 최신 조회)
     * @param cashDueMinor 주문 결제 금액 SSOT (null이면 resolve)
     * @author MindGarden
     * @since 2026-09-22
     */
    void createShopOrderMappingRefundExpense(
            String tenantId,
            Long mappingId,
            String reason,
            String titleSnapshot,
            Integer grantSessions,
            String orderPublicId,
            Long cashDueMinor);

    /**
     * Path B — 주문(orderPublicId)에 엄격 귀속된 posted 입금 INCOME 존재 여부.
     * <p>
     * fulfillmentEvents 가 비어 있어도 PAID 이행이 끝난 주문(고아 INCOME)을
     * 환불 EXPENSE·회기 원복 증거로 판정할 때 사용한다. orphan/타주문 INCOME 은 제외.
     * </p>
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 상담 매핑 ID
     * @param orderPublicId 주문 공개 ID
     * @return 해당 주문 귀속 posted INCOME 이 1건 이상이면 true
     * @author MindGarden
     * @since 2026-09-23
     */
    boolean hasPostedOrderScopedConsultationDepositIncome(
            String tenantId, Long mappingId, String orderPublicId);

    /**
     * 관리자 승인
     */
    ConsultantClientMapping approveMapping(Long mappingId, String adminName);

    /**
     * 옵션 B (예약 우선 매칭) — 당일 카드 결제 단일 트랜잭션 진입점.
     * <p>
     * confirmPayment + confirmDeposit + approveMapping을 자동 연속 호출하여 매핑 상태를
     * PENDING_PAYMENT → PAYMENT_CONFIRMED → DEPOSIT_PENDING → ACTIVE로 전이시킨다.
     * confirmDeposit 직후 finalizeTentativeSchedulesAfterDepositConfirmed가 호출되어
     * TENTATIVE_PENDING_PAYMENT 가예약 일정 1건이 BOOKED로 전환되고 회기 1회가 즉시 차감된다.
     * (단회기 패키지: 잔여 0 + SESSIONS_EXHAUSTED 자동 전이 / n회 패키지: 잔여 n-1 + ACTIVE)
     *
     * @param mappingId 대상 매핑 ID
     * @param paymentMethod 결제 방식 (신용카드/체크카드/계좌이체/기타)
     * @param paymentReference 결제 승인번호 또는 참조
     * @param paymentAmount 결제 금액
     * @param sameDaySessionScheduleId 당일 세션 일정 ID (nullable — rem 부여 후 타겟 차감; null 이면 라벨 배치만)
     * @return 최종 ACTIVE 또는 SESSIONS_EXHAUSTED 상태 매핑 (회기 카운터 반영)
     */
    ConsultantClientMapping checkoutSameDayCard(Long mappingId, String paymentMethod,
            String paymentReference, Long paymentAmount, Long sameDaySessionScheduleId);

    /**
     * 옵션 B 당일 카드 결제 — 멱등성 가드 (X-Request-Id) 포함 진입점.
     *
     * <p>v2.0 합의서 §4·§6 Q11 (2026-05-28): 클라이언트 요청 ID 가 5분 윈도우 내 재사용된 경우
     * 또는 매칭 status 가 {@code PENDING_PAYMENT} 가 아닌 경우 HTTP 409 응답 (
     * {@link com.coresolution.consultation.exception.MappingAlreadyProcessedException}) 으로 차단한다.</p>
     *
     * <p>{@code requestId} 가 {@code null}/빈 문자열이면 X-Request-Id 가드는 생략하고 매칭 status 가드만 적용한다
     * (v1.0 호환). 컨트롤러에서 헤더 누락 시 UUID 자동 생성을 권장한다.</p>
     *
     * @param mappingId 대상 매핑 ID
     * @param paymentMethod 결제 방식
     * @param paymentReference 결제 승인번호
     * @param paymentAmount 결제 금액
     * @param sameDaySessionScheduleId 당일 세션 일정 ID (nullable — rem 부여 후 타겟 차감)
     * @param requestId 클라이언트 요청 ID (Idempotency Key, nullable — null 이면 가드 생략)
     * @return 최종 매핑
     * @since 2026-05-28
     */
    ConsultantClientMapping checkoutSameDayCard(Long mappingId, String paymentMethod,
            String paymentReference, Long paymentAmount, Long sameDaySessionScheduleId,
            String requestId);

    /**
     * PENDING_PAYMENT 매칭 원샷 결제 확인 + 활성화.
     * <p>
     * confirmPayment + confirmDeposit + approveMapping을 단일 트랜잭션으로 연속 호출한다.
     * 기존 {@link #checkoutSameDayCard} 와 동일 코어를 사용하며, ADVANCE/일반 결제 타이밍용
     * 공개 API다. {@code sameDaySessionScheduleId} 는 전달하지 않는다.
     *
     * @param mappingId 대상 매핑 ID (PENDING_PAYMENT)
     * @param paymentMethod 결제 방식
     * @param paymentReference 결제 승인번호/참조
     * @param paymentAmount 결제 금액
     * @param requestId 멱등 키 (nullable — null 이면 request-id 가드 생략)
     * @return 최종 ACTIVE 또는 SESSIONS_EXHAUSTED 매핑
     * @since 2026-09-07
     */
    ConsultantClientMapping confirmAndActivate(Long mappingId, String paymentMethod,
            String paymentReference, Long paymentAmount, String requestId);

    /**
     * 관리자 거부
     *
     * @return 갱신된 매핑 DTO (트랜잭션 내 fromEntity — LAZY 직렬화 방지)
     */
    ConsultantClientMappingResponse rejectMapping(Long mappingId, String reason);

    /**
     * 회기 사용 처리
     *
     * @return 갱신된 매핑 DTO (트랜잭션 내 fromEntity — LAZY 직렬화 방지)
     */
    ConsultantClientMappingResponse useSession(Long mappingId);

    /**
     * 회기 추가 (연장)
     *
     * @return 갱신된 매핑 DTO (트랜잭션 내 fromEntity — LAZY 직렬화 방지)
     */
    ConsultantClientMappingResponse extendSessions(Long mappingId, Integer additionalSessions, String packageName, Long packagePrice);

    // ==================== 매칭 상태별 조회 ====================

    /**
     * 입금 대기 중인 매칭 목록 조회
     *
     * @return DTO 목록 (트랜잭션 내 fromEntity — LAZY 직렬화 방지)
     */
    List<ConsultantClientMappingResponse> getPendingPaymentMappings();

    /**
     * 입금 확인된 매칭 목록 조회
     *
     * @return DTO 목록 (트랜잭션 내 fromEntity — LAZY 직렬화 방지)
     */
    List<ConsultantClientMappingResponse> getPaymentConfirmedMappings();

    /**
     * 입금 확인 대기 중인 매칭 목록 조회 (결제 확인 완료, 입금 확인 대기)
     */
    List<ConsultantClientMapping> getPendingDepositMappings();

    /**
     * 활성 매칭 목록 조회 (승인 완료)
     */
    List<ConsultantClientMapping> getActiveMappings();

    /**
     * 회기 소진된 매칭 목록 조회
     */
    List<ConsultantClientMapping> getSessionsExhaustedMappings();

    /**
     * 회기관리 통계 조회
     */
    Map<String, Object> getSessionStatistics();

    /**
     * 회기관리 목록 조회
     */
    List<Map<String, Object>> getSessions();

    /**
     * 상담사별 매칭 목록 조회
     */
    List<ConsultantClientMapping> getMappingsByConsultantId(Long consultantId);
    /**
     * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
     */
    @Deprecated
    List<ConsultantClientMapping> getMappingsByConsultantId(Long consultantId, String branchCode);
    
    /**
     * 상담사 이메일로 매칭 목록 조회
     */
    List<ConsultantClientMapping> getMappingsByConsultantEmail(String consultantEmail);

    /**
     * 내담자별 매칭 목록 조회
     */
    List<ConsultantClientMapping> getMappingsByClient(Long clientId);

    /**
     * 개별 매칭 조회
     */
    ConsultantClientMapping getMappingById(Long mappingId);

    /**
     * 매핑 단건 상세 응답. 트랜잭션 안에서 상담사·내담자 이름까지 채워 반환한다(OSIV 비활성).
     *
     * @param mappingId 매핑 ID
     * @return 세션 테넌트의 매핑 상세, 없으면 null
     */
    ConsultantClientMappingResponse getMappingDetail(Long mappingId);

    /**
     * 매핑 목록에 대해 추가 패키지 병합 이력을 반영한 파생 표시명을 일괄 산출한다.
     *
     * @param tenantId 테넌트 ID
     * @param mappings 대상 매핑 목록
     * @return {@code mappingId -> MergedPackageDisplay}
     */
    default Map<Long, MergedPackageDisplay> resolveMergedPackageDisplayMap(
            String tenantId,
            Collection<ConsultantClientMapping> mappings) {
        return java.util.Collections.emptyMap();
    }


    // ==================== 상담사 변경 시스템 ====================

    /**
     * 상담사 변경 처리
     */
    ConsultantClientMapping transferConsultant(ConsultantTransferRequest request);

    /**
     * 내담자별 상담사 변경 이력 조회
     */
    List<ConsultantClientMapping> getTransferHistory(Long clientId);

    /**
     * 상담사별 스케줄 조회
     */
    List<Map<String, Object>> getSchedulesByConsultantId(Long consultantId);

    /**
     * 관리자 스케줄 목록 — status·날짜·상담사 필터를 저장소로 푸시하고 사용자명 배치 로드.
     *
     * @param consultantId 상담사 ID (nullable)
     * @param status       상태 문자열 (nullable, ALL 무시)
     * @param startDate    시작일 (nullable)
     * @param endDate      종료일 (nullable)
     * @return 스케줄 Map 목록 (ScheduleList 호환 필드 유지)
     * @since 2026-09-22
     */
    List<Map<String, Object>> getSchedulesFiltered(
            Long consultantId, String status, LocalDate startDate, LocalDate endDate);

    /**
     * 관리자 스케줄 목록 DB 페이징 — 필터를 저장소로 푸시.
     *
     * @param consultantId 상담사 ID (nullable)
     * @param clientId     내담자 ID (nullable, 호출자 테넌트 안에서만 좁힘)
     * @param status       상태 문자열 (nullable, ALL 무시)
     * @param startDate    시작일 (nullable)
     * @param endDate      종료일 (nullable)
     * @param pageable     페이지
     * @return content + totalCount
     * @author CoreSolution
     * @since 2026-09-23
     */
    AdminListPageResult<Map<String, Object>> getSchedulesFilteredPaged(
            Long consultantId, Long clientId, String status, LocalDate startDate, LocalDate endDate,
            Pageable pageable);

    /**
     * 상담사별 상담 완료 건수 통계 조회
     */
    List<Map<String, Object>> getConsultationCompletionStatistics(String period);

    /**
     * 최근 N개월 월별 상담 완료 건수 추이 (전체 상담사 합계, tenantId 기준)
     *
     * @param lastMonths 최근 개월 수 (예: 12)
     * @return period("YYYY-MM"), bookedCount, inProgressCount, completedCount 포함 Map 리스트 (과거→현재 순)
     */
    List<Map<String, Object>> getConsultationMonthlyTrend(int lastMonths);

    /**
     * 최근 N주 주간 상담 완료 건수 추이 (전체 상담사 합계, tenantId 기준)
     *
     * @param lastWeeks 최근 주 수 (예: 6)
     * @return period("MM/dd"), bookedCount, inProgressCount, completedCount 포함 Map 리스트 (과거→현재 순)
     */
    List<Map<String, Object>> getConsultationWeeklyTrend(int lastWeeks);

    /**
     * 최근 N일 일별 상담 추이 (전체 상담사 합계, tenantId 기준)
     *
     * @param lastDays 최근 일수 (예: 14)
     * @return period("MM/dd"), bookedCount, inProgressCount, completedCount 포함 Map 리스트 (과거→현재 순)
     */
    List<Map<String, Object>> getConsultationDailyTrend(int lastDays);

    /**
     * 최근 N년 연별 상담 추이 (전체 상담사 합계, tenantId 기준)
     *
     * @param lastYears 최근 연수 (예: 5)
     * @return period("yyyy"), bookedCount, inProgressCount, completedCount 포함 Map 리스트 (과거→현재 순)
     */
    List<Map<String, Object>> getConsultationYearlyTrend(int lastYears);

    /**
     * 해당 월의 테넌트 전체 완료율 조회 (해당 월 스케줄 중 완료 건수 / 해당 월 전체 스케줄)
     * TenantContextHolder의 tenantId 사용.
     *
     * @param year  연도
     * @param month 월 (1–12)
     * @return 완료율 (0–100, 소수 첫째자리)
     */
    double getCompletionRateForMonth(int year, int month);

    /**
     * 월별 신규 내담자(CLIENT) 유입 집계 (tenant 격리, created_at 기준).
     *
     * @param lastMonths 최근 개월 수 (예: 12)
     * @return period / newClientCount / growthRate 포함 응답
     */
    NewClientsStatisticsResponse getNewClientMonthlyStatistics(int lastMonths);

    /**
     * 요일별(월~일) 상담 건수 집계 (tenant 격리, 취소 제외).
     *
     * @param lastMonths 최근 개월 수 범위 (예: 12)
     * @return 요일 항목 + peakDayOfWeek
     */
    ConsultationsByDayOfWeekResponse getConsultationsByDayOfWeek(int lastMonths);

    /**
     * 주간 예약 현황 집계 (월~일 캘린더 주, tenant 격리, DB COUNT).
     *
     * @param weekOffset 0=이번 주, -1=지난주
     * @return 총량·전주 대비·요일별·상태별
     */
    WeeklyReservationsResponse getWeeklyReservations(int weekOffset);

    /**
     * 모든 스케줄 조회
     */
    List<Map<String, Object>> getAllSchedules();

    /**
     * 스케줄 상태별 통계 조회
     */
    Map<String, Object> getScheduleStatistics();
    
    /**
     * 스케줄 상태별 통계 조회 (지점별 필터링)
     */
    /**
     * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
     */
    @Deprecated
    Map<String, Object> getScheduleStatisticsByBranch(String branchCode);
    
    /**
     * 스케줄 자동 완료 처리 (상담일지 미작성 시 메시지 발송 포함)
     */
    Map<String, Object> autoCompleteSchedulesWithReminder();
    
    /**
     * 사용자 목록 조회
     */
    /**
     * @Deprecated - 표준화 2025-12-07: branchCode 파라미터는 레거시 호환용
     */
    @Deprecated
    List<User> getUsers(boolean includeInactive, String role, String branchCode);
    
    /**
     * 사용자 ID로 사용자 조회
     */
    User getUserById(Long id);
    
    /**
     * 사용자 역할 변경
     */
    User changeUserRole(Long userId, String newRole);

    /**
     * 관리자(ADMIN) 계정의 상담 겸직(counseling_enabled) 플래그를 설정합니다.
     *
     * @param userId 사용자 PK
     * @param counselingEnabled 겸직 여부
     * @return 저장된 사용자
     */
    User updateCounselingEnabled(Long userId, boolean counselingEnabled);
    
    /**
     * 중복 매칭 통합
     */
    Map<String, Object> mergeDuplicateMappings();
    
    /**
     * 중복 매칭 조회
     */
    List<Map<String, Object>> findDuplicateMappings();

    /**
     * 통합 사용자 관리 KPI용 count-only 집계 (풀 mappings/schedules 리스트 금지).
     *
     * <p>응답 키: {@code activeMappings}, {@code totalMappings},
     * {@code totalSchedules}, {@code todaySchedules}.</p>
     *
     * @param tenantId 테넌트 ID (필수)
     * @return KPI 카운트 맵
     * @throws IllegalArgumentException tenantId 가 비어 있을 때
     * @author CoreSolution
     * @since 2026-09-08
     */
    Map<String, Object> getUserManagementKpiCounts(String tenantId);
}
