package com.coresolution.consultation.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.coresolution.consultation.constant.ConsultationType;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.CumulativeConsultantCountsResponse;
import com.coresolution.consultation.dto.CumulativeMissingConsultationLogsResponse;
import com.coresolution.consultation.dto.MonthlyConsultantCountsResponse;
import com.coresolution.consultation.dto.MonthlyMissingConsultationLogsResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingCandidateResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingHistoryResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingPreviewResponse;
import com.coresolution.consultation.dto.ScheduleConfirmResult;
import com.coresolution.consultation.dto.ScheduleReassignMappingResponse;
import com.coresolution.consultation.dto.ScheduleResponse;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.Schedule;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * 스케줄 관리 서비스 인터페이스
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
public interface ScheduleService {

    // ==================== 기본 CRUD 메서드 ====================
    
    /**
     * 스케줄 생성
     */
    Schedule createSchedule(Schedule schedule);
    
    /**
     * 스케줄 수정
     */
    Schedule updateSchedule(Long id, Schedule updateData);
    
    /**
     * 현재 테넌트 컨텍스트({@link com.coresolution.core.context.TenantContextHolder#getRequiredTenantId()}) 기준으로 스케줄을 조회한다.
     * {@code findByTenantIdAndId}를 사용하므로 PK만으로 타 테넌트 행을 반환하지 않는다.
     */
    Schedule findById(Long id);

    /**
     * 주어진 테넌트 범위에서 스케줄을 찾는다. 없으면 빈 값 (예외를 던지지 않는다).
     *
     * @param tenantId 테넌트 ID
     * @param id       스케줄 ID
     * @return 스케줄
     */
    Optional<Schedule> findInTenant(String tenantId, Long id);
    
    /**
     * 모든 스케줄 조회
     */
    List<Schedule> findAll();
    
    /**
     * 페이징 스케줄 조회
     */
    Page<Schedule> findAll(Pageable pageable);

    // ==================== 상담사별 스케줄 관리 ====================
    
    /**
     * 상담사 스케줄 등록 (매핑 상태 검증 포함). {@code tentativeBeforeDeposit} false와 동일.
     */
    default Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description) {
        return createConsultantSchedule(consultantId, clientId, date, startTime, endTime, title, description, false);
    }

    /**
     * 상담사 스케줄 등록 (매핑·회기 검증 분기 포함).
     *
     * @param tentativeBeforeDeposit true면 입금 전 가예약(ACTIVE 또는 DEPOSIT_PENDING 매핑, 회기 차감 생략)
     */
    default Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description, boolean tentativeBeforeDeposit) {
        return createConsultantSchedule(consultantId, clientId, date, startTime, endTime, title, description,
                tentativeBeforeDeposit, null);
    }

    Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description, boolean tentativeBeforeDeposit,
            Long bookingMappingId);

    /**
     * 상담사 스케줄 등록 (상담 유형 포함). {@code tentativeBeforeDeposit} false와 동일.
     */
    default Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description, String consultationType,
            String branchCode) {
        return createConsultantSchedule(consultantId, clientId, date, startTime, endTime, title, description,
                consultationType, branchCode, false);
    }

    /**
     * 상담사 스케줄 등록 (상담 유형·가예약 플래그 포함)
     */
    default Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description, String consultationType,
            String branchCode, boolean tentativeBeforeDeposit) {
        return createConsultantSchedule(consultantId, clientId, date, startTime, endTime, title, description,
                consultationType, branchCode, tentativeBeforeDeposit, null);
    }

    Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description, String consultationType,
            String branchCode, boolean tentativeBeforeDeposit, Long bookingMappingId);
    
    /**
     * 상담사 스케줄 등록 (상담 유형 기반, 자동 종료 시간 계산)
     */
    Schedule createConsultantScheduleWithType(Long consultantId, Long clientId, LocalDate date, 
                                           LocalTime startTime, ConsultationType consultationType, 
                                           String title, String description);
    
    /**
     * 상담사별 스케줄 조회
     */
    List<Schedule> findByConsultantId(Long consultantId);
    
    /**
     * 상담사별 특정 날짜 스케줄 조회
     */
    List<Schedule> findByConsultantIdAndDate(Long consultantId, LocalDate date);
    
    /**
     * 상담사별 날짜 범위 스케줄 조회
     */
    List<Schedule> findByConsultantIdAndDateBetween(Long consultantId, LocalDate startDate, LocalDate endDate);

    // ==================== 내담자별 스케줄 관리 ====================
    
    /**
     * 내담자별 스케줄 조회
     */
    List<Schedule> findByClientId(Long clientId);
    
    /**
     * 내담자별 특정 날짜 스케줄 조회
     */
    List<Schedule> findByClientIdAndDate(Long clientId, LocalDate date);
    
    /**
     * 내담자별 날짜 범위 스케줄 조회
     */
    List<Schedule> findByClientIdAndDateBetween(Long clientId, LocalDate startDate, LocalDate endDate);

    // ==================== 스케줄 상태 관리 ====================
    
    /**
     * 스케줄 예약
     */
    Schedule bookSchedule(Long scheduleId, Long consultationId, Long clientId);
    
    /**
     * 스케줄 취소 (취소 구분 미기록)
     */
    Schedule cancelSchedule(Long scheduleId, String reason);

    /**
     * 스케줄 취소
     *
     * @param scheduleId           일정 ID
     * @param reason               취소 사유 (일정 설명에 저장)
     * @param cancellationCategory 취소 구분. null 이면 미기록으로 남긴다
     * @return 취소된 일정
     */
    Schedule cancelSchedule(Long scheduleId, String reason, ScheduleCancellationCategory cancellationCategory);

    /**
     * 일정을 해당 날짜에 예약하거나 옮겨도 되는지 월 정액 규칙(이용 기간 안, 한 주 한 번, 센터 사정 취소 보충)으로
     * 확인하고, 보충 예약이면 일정에 보충 대상을 기록한다. 회기권·상담 외 일정은 확인하지 않는다. 날짜를 바꾸기
     * 전에 호출한다.
     *
     * @param schedule   일정 (저장 전이면 ID 없음)
     * @param targetDate 예약하거나 옮길 날짜
     * @throws IllegalStateException 이용 기간 밖이거나 그 주에 쓸 수 있는 예약 권리가 없는 경우
     */
    void requireMonthlySubscriptionBookable(Schedule schedule, LocalDate targetDate);

    /**
     * 이미 있는 일정에 월 정액 회기를 쓰기 전에 매핑에 묶는다. 예약 때와 같은 규칙을 적용하며, 맞지 않으면 일정을
     * 바꾸지 않고 사유를 돌려준다. 트랜잭션 안에서 호출한다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping  회기를 쓸 매핑 (회기권이면 아무것도 하지 않음)
     * @param schedule 일정
     * @return 쓸 수 없는 사유 (사용자 안내 문구). 쓸 수 있거나 회기권이면 null
     */
    String linkToMonthlySubscription(String tenantId, ConsultantClientMapping mapping, Schedule schedule);
    
    /**
     * 예약 확정 (관리자·사무원 또는 담당 상담사). 호출자 역할은 확정 메모 접두사에 반영된다.
     * 이미 CONFIRMED 이면 멱등 no-op 이며 {@code transitioned=false}.
     *
     * <p>2-arg 오버로드·인터페이스 default 위임은 두지 않는다 — Spring 클래스 프록시에서
     * {@code @Transactional}/{@code PESSIMISTIC_WRITE} 누락을 막기 위함.</p>
     *
     * @param scheduleId 스케줄 ID
     * @param adminNote 확정 메모
     * @param confirmerRole 호출자 역할 ({@link UserRole#getDisplayName()} 사용). null 이면 관리자 표시명 접두사
     * @return 확정 결과(스케줄 + 이번 호출 전이 여부)
     */
    ScheduleConfirmResult confirmSchedule(Long scheduleId, String adminNote, UserRole confirmerRole);
    
    /**
     * 스케줄 완료
     */
    Schedule completeSchedule(Long scheduleId);
    
    /**
     * 스케줄 차단
     */
    Schedule blockSchedule(Long scheduleId, String reason);

    // ==================== 스케줄 검증 및 검사 ====================
    
    /**
     * 스케줄 시간 충돌 검사 (기본)
     */
    boolean hasTimeConflict(Long consultantId, LocalDate date, LocalTime startTime, LocalTime endTime, Long excludeScheduleId);
    
    /**
     * 스케줄 시간 충돌 검사 (상담 유형 기반, 쉬는 시간 포함)
     */
    boolean hasTimeConflictWithType(Long consultantId, LocalDate date, LocalTime startTime, 
                                  ConsultationType consultationType, Long excludeScheduleId);
    
    /**
     * 상담사-내담자 매핑 상태 검증
     */
    boolean validateMappingForSchedule(Long consultantId, Long clientId);
    
    /**
     * 회기 수 검증
     */
    boolean validateRemainingSessions(Long consultantId, Long clientId);

    // ==================== 시간 관리 ====================
    
    /**
     * 상담 시작 시간으로부터 종료 시간 계산 (상담 유형 + 쉬는 시간)
     */
    LocalTime calculateEndTime(LocalTime startTime, ConsultationType consultationType);
    
    /**
     * 상담 시작 시간으로부터 종료 시간 계산 (커스텀 시간 + 쉬는 시간)
     */
    LocalTime calculateEndTime(LocalTime startTime, int durationMinutes);
    
    /**
     * 상담사별 하루 최대 상담 가능 시간 계산
     */
    int calculateMaxConsultationTimePerDay(Long consultantId, LocalDate date);

    // ==================== 스케줄 통계 및 분석 ====================
    
    /**
     * 상담사별 스케줄 통계
     */
    Map<String, Object> getConsultantScheduleStats(Long consultantId, LocalDate startDate, LocalDate endDate);
    
    /**
     * 내담자별 스케줄 통계
     */
    Map<String, Object> getClientScheduleStats(Long clientId, LocalDate startDate, LocalDate endDate);
    
    /**
     * 전체 스케줄 통계
     */
    Map<String, Object> getOverallScheduleStats(LocalDate startDate, LocalDate endDate);

    // ==================== 권한 기반 스케줄 조회 ====================
    
    /**
     * 권한 기반 스케줄 조회 (상담사: 자신의 일정만, 관리자: 모든 일정)
     */
    List<Schedule> findSchedulesByUserRole(Long userId, String userRole);
    
    /**
     * 권한 기반 스케줄 조회 (상담사 이름 포함)
     */
    List<ScheduleResponse> findSchedulesWithNamesByUserRole(Long userId, String userRole);
    
    /**
     * 권한 기반 페이지네이션 스케줄 조회 (상담사 이름 포함)
     */
    Page<ScheduleResponse> findSchedulesWithNamesByUserRolePaged(Long userId, String userRole, Pageable pageable);

    /**
     * {@link #findSchedulesWithNamesByUserRole(Long, String)} 와 동일한 스코프로 단건 스케줄 접근 가능 여부.
     *
     * @param userId 요청 사용자 PK
     * @param userRole 요청 역할 문자열(목록 API와 동일)
     * @param schedule 테넌트 스코프로 조회된 스케줄
     * @return 조회 허용이면 true
     */
    boolean canAccessScheduleDetail(Long userId, String userRole, Schedule schedule);

    // ==================== 지점별 스케줄 관리 ====================

    /**
     * 지점별 상담사 스케줄 조회
     * @param branchId 지점 ID
     * @param consultantId 상담사 ID
     * @param startDate 시작일
     * @param endDate 종료일
     * @return 상담사 스케줄 목록
     */
    List<Schedule> getBranchConsultantSchedules(Long branchId, Long consultantId, LocalDate startDate, LocalDate endDate);

    /**
     * 지점별 상담사별 스케줄 현황 조회
     * @param branchId 지점 ID
     * @param date 조회일
     * @return 상담사별 스케줄 현황
     */
    Map<String, Object> getBranchConsultantScheduleStatus(Long branchId, LocalDate date);

    /**
     * 지점별 스케줄 중복 확인
     * @param branchId 지점 ID
     * @param consultantId 상담사 ID
     * @param startTime 시작 시간
     * @param endTime 종료 시간
     * @return 중복 여부
     */
    boolean isScheduleConflict(Long branchId, Long consultantId, LocalDateTime startTime, LocalDateTime endTime);
    
    /**
     * 지점별 스케줄 가능 시간 조회
     * @param branchId 지점 ID
     * @param consultantId 상담사 ID
     * @param date 조회일
     * @return 가능한 시간대 목록
     */
    List<Map<String, Object>> getAvailableTimeSlots(Long branchId, Long consultantId, LocalDate date);
    
    /**
     * 권한 기반 특정 날짜 스케줄 조회
     */
    List<Schedule> findSchedulesByUserRoleAndDate(Long userId, String userRole, LocalDate date);
    
    /**
     * 권한 기반 날짜 범위 스케줄 조회
     */
    List<Schedule> findSchedulesByUserRoleAndDateBetween(Long userId, String userRole, LocalDate startDate, LocalDate endDate);

    /**
     * 특정 날짜 스케줄을 목록 DTO(상담사·내담자 표시명, 상담 유형·일정 유형 한글 등)로 반환.
     * {@link #findSchedulesByUserRoleAndDate}와 동일 권한·필터.
     */
    List<ScheduleResponse> findScheduleResponsesByUserRoleAndDate(Long userId, String userRole, LocalDate date);

    /**
     * 날짜 범위 스케줄을 목록 DTO로 반환.
     * {@link #findSchedulesByUserRoleAndDateBetween}와 동일 권한·필터.
     */
    List<ScheduleResponse> findScheduleResponsesByUserRoleAndDateBetween(
        Long userId, String userRole, LocalDate startDate, LocalDate endDate);

    /**
     * {@link #findSchedulesWithNamesByUserRole(Long, String)} 의 날짜 범위 버전 (일정 + 휴가 병합).
     * 일정·휴가 모두 {@code startDate ≤ date ≤ endDate}(양끝 포함, 서버 LocalDate) 범위만 DB 에서 조회한다.
     * 권한 스코프는 {@link #findSchedulesByUserRoleAndDateBetween} 와 동일하다.
     *
     * @param userId 요청 사용자(또는 대상 상담사) PK
     * @param userRole 역할 문자열
     * @param startDate 시작일(포함)
     * @param endDate 종료일(포함)
     * @return 일정 DTO 뒤에 휴가 DTO 를 붙인 목록
     */
    List<ScheduleResponse> findSchedulesWithNamesByUserRoleAndDateBetween(
        Long userId, String userRole, LocalDate startDate, LocalDate endDate);

    /**
     * 관리자용 전체 스케줄 통계 조회
     */
    Map<String, Object> getScheduleStatisticsForAdmin(String startDate, String endDate);
    
    /**
     * 오늘의 스케줄 통계 조회
     */
    Map<String, Object> getTodayScheduleStatistics();
    
    /**
     * 테넌트별 오늘의 스케줄 통계 조회
     */
    Map<String, Object> getTodayScheduleStatisticsByTenant(String tenantId);
    
    List<Map<String, Object>> getConsultantWeeklyTrend(Long consultantId, int lastWeeks);
    
    /**
     * 특정 상담사의 오늘의 스케줄 통계 조회
     */
    Map<String, Object> getTodayScheduleStatisticsByConsultant(Long consultantId);
    
    /**
     * 특정 날짜의 스케줄 조회 (드래그 앤 드롭용)
     */
    List<Schedule> getSchedulesByDate(LocalDate date, Long consultantId);
    
    /**
     * 다가오는 상담 조회 (상담사 대시보드용)
     * 
     * @param consultantId 상담사 ID
     * @param startDate 시작 날짜 (기본값: 오늘)
     * @param endDate 종료 날짜 (기본값: 오늘 + 7일)
     * @param limit 최대 개수 (기본값: 5)
     * @return 다가오는 상담 목록
     */
    List<ScheduleResponse> getUpcomingSchedules(Long consultantId, LocalDate startDate, LocalDate endDate, Integer limit);

    // ==================== 자동 완료 처리 ====================
    
    /**
     * 시간이 지난 확정된 스케줄을 자동으로 완료 처리
     */
    void autoCompleteExpiredSchedules();

    /**
     * 입금(현금) 확인 직후: 해당 매핑 상담사·내담자 쌍의 {@code TENTATIVE_PENDING_PAYMENT} 일정을
     * {@code BOOKED}로 바꾸고, 일정 건수만큼 {@link #createConsultantSchedule} 비가예약 경로와 동일하게
     * 매핑 회기 차감·세션 동기화를 수행한다. 호출 스레드의 테넌트 컨텍스트가 유효해야 한다.
     *
     * @param mapping 입금 확인 처리된 매핑 (consultant·client·tenantId·id 필수)
     * @author CoreSolution
     * @since 2026-05-06
     */
    void finalizeTentativeSchedulesAfterDepositConfirmed(ConsultantClientMapping mapping);

    /**
     * 회기 차감 누락 보정: 결제 확정 *이전*에 이미 BOOKED/CONFIRMED/IN_PROGRESS/COMPLETED 로
     * 전환되었지만 {@code session_sequence IS NULL} 인 일정을 보정 차감한다.
     *
     * <p>매핑 단건 어드민 트리거(POST /api/v1/admin/maintenance/session-recovery) 와
     * {@link #finalizeTentativeSchedulesAfterDepositConfirmed} 내부에서 호출된다.
     * 멱등성은 {@code session_sequence IS NULL} 가드로 보장된다.</p>
     *
     * <p>관련 합의: 매핑 회기 차감 누락 P1 — 운영 사례 mapping#93 보정 후 영구 가드.</p>
     *
     * @param mapping 보정 대상 매핑 (consultant·client·tenantId·id 필수)
     * @return 실제 보정된 일정 수
     * @author CoreSolution
     * @since 2026-06-05
     */
    int recoverMissedSessionDeductionsForMapping(ConsultantClientMapping mapping);

    /**
     * 회기 차감 보정 1건: 매핑 id 와 일정을 받아 멱등 차감을 수행한다.
     *
     * <p>{@code SessionDeductionRecoveryBatch} 가 일정 단위로 호출한다.
     * 매핑 status 가드 위반·잔여 회기 부족 시 {@link IllegalStateException} 을 던지며
     * 호출자가 alert 분기 처리한다.</p>
     *
     * @param tenantId         테넌트 ID
     * @param mappingId        대상 매핑 ID
     * @param consultantUserId 상담사 사용자 ID
     * @param clientUserId     내담자 사용자 ID
     * @param schedule         차감 대상 일정 (sessionSequence IS NULL 인 일정)
     * @author CoreSolution
     * @since 2026-06-05
     */
    void useSessionForSpecificMapping(String tenantId, Long mappingId, Long consultantUserId,
            Long clientUserId, Schedule schedule);

    /**
     * 추가 패키지 병합: 소스 매핑에 라벨된 회기 소비 일정을 타깃 ACTIVE로 재귀속하고
     * 일정마다 타깃 회기를 정확히 1회 차감한다.
     *
     * <p>가예약({@code TENTATIVE_PENDING_PAYMENT})은 {@code BOOKED}로 확정한 뒤
     * {@link #useSessionForSpecificMapping} 으로 타깃 순번을 부여하며 차감한다.
     * 소스 행에 차감 없이 붙은 회차는 비운다. 남겨 두면 {@code used &gt;= sessionSequence}
     * 가드가 타깃 차감을 건너뛴다. 이미 타깃으로 옮겨진 일정은 소스 조회에 없으므로 재호출은 멱등이다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param sourceMappingId 추가 패키지 매핑 ID
     * @param targetActive 회기가 이미 합산된 타깃 ACTIVE 매핑
     * @return 차감한 상담 일정 수
     */
    int reassignConsumingSchedulesOntoTargetAndDeduct(
            String tenantId, Long sourceMappingId, ConsultantClientMapping targetActive);

    /**
     * 가예약 SAME_DAY_CARD 일정에 회기 차감 없이 {@code sessionSequence}를 부여한다.
     *
     * <p>PENDING_PAYMENT + SAME_DAY_CARD 매핑만 대상. remaining/used 는 유지한다.
     * 이미 회차가 있으면 no-op({@code false}). ACTIVE 매핑 차감 경로와 섞지 않는다.</p>
     *
     * <p>운영 보정: 어드민 {@code POST /api/v1/admin/maintenance/session-recovery} 및
     * {@link com.coresolution.consultation.scheduler.SessionDeductionRecoveryBatch} 가
     * CONFIRMED 가예약 매핑 일정의 회차 미부여를 재시도할 때 사용한다.</p>
     *
     * @param schedule 대상 일정 ({@code sessionSequence IS NULL})
     * @return 회차를 새로 부여했으면 true
     * @author CoreSolution
     * @since 2026-09-14
     */
    boolean assignProvisionalSessionSequenceWithoutDeduction(Schedule schedule);

    /**
     * 같은 매핑의 점유 상담 일정 회차를 날짜·시작 시각·id 순으로 1..N 재부여한다.
     *
     * <p>usedSessions·remainingSessions·매핑 상태는 바꾸지 않는다.
     * 회차가 바뀐 일정의 활성 상담일지 sessionNumber만 같은 테넌트에서 맞춘다.
     * 취소된 일정과 다른 매핑의 일정은 포함하지 않는다.</p>
     *
     * @param mapping 대상 매핑. null이면 focus의 mappingId로 찾는다
     * @param focus 이번에 포함할 일정. null이면 이미 회차가 있는 점유 일정만 재부여한다
     * @return focus에 부여된 회차. focus가 없거나 매핑을 못 찾으면 null
     * @author MindGarden
     * @since 2026-10-11
     */
    Integer reorderOccupyingSessionSequences(ConsultantClientMapping mapping, Schedule focus);

    /**
     * 관리자 일정 배정 변경(회기 정정). 원 매핑 차감분 복원 후 대상 매핑으로 라벨·차감·양쪽 회차 재번호.
     *
     * <p>단일 트랜잭션. 금액·전표·결제·취소·환불·자동취소·heal·SMS·푸시·알림은 수행하지 않는다.
     * 지난(완료) 일정도 허용. 사유는 공백 불가.</p>
     *
     * @param scheduleId 대상 일정 ID
     * @param targetMappingId 이동할 ACTIVE 매핑 ID (잔여 ≥ 1, 동일 상담사·내담자)
     * @param reason 변경 사유
     * @param actorUserId 이력 actor (nullable)
     * @return 실행 결과({@code cancelRecommended} 포함)
     * @author MindGarden
     * @since 2026-11-26
     */
    ScheduleReassignMappingResponse reassignScheduleMapping(
            Long scheduleId, Long targetMappingId, String reason, Long actorUserId);

    /**
     * 일정 배정 변경 후보 매핑 목록.
     *
     * <p>같은 clientId·consultantId 관련 매핑을 모두 반환한다(결제대기·일시중지·환불·소진·원 배정 포함).
     * {@code selectable=true} 는 ACTIVE·잔여 ≥ 1·원 제외와 같다. 그 외는 {@code blockReason}·{@code current}.</p>
     *
     * @param scheduleId 일정 ID
     * @return 후보 목록(고를 수 있는·없는 항목 혼합)
     * @author MindGarden
     * @since 2026-11-26
     */
    List<ScheduleReassignMappingCandidateResponse> findReassignMappingCandidates(Long scheduleId);

    /**
     * 일정 배정 변경 미리보기(미커밋).
     *
     * @param scheduleId 일정 ID
     * @param targetMappingId 대상 매핑 ID
     * @return 미리보기
     * @author MindGarden
     * @since 2026-11-26
     */
    ScheduleReassignMappingPreviewResponse previewReassignMapping(Long scheduleId, Long targetMappingId);

    /**
     * 일정 배정 변경 서버 이력(SESSION_REASSIGN_IN/OUT) 최신순.
     *
     * <p>일정의 상담사·내담자 쌍에 속한 배정들의 이력을 반환한다. ADMIN only 경로에서 호출.</p>
     *
     * @param scheduleId 일정 ID
     * @return 이력 목록(최신순)
     * @author MindGarden
     * @since 2026-11-26
     */
    List<ScheduleReassignMappingHistoryResponse> findReassignMappingHistory(Long scheduleId);

    /**
     * 일정 완료(COMPLETED) 전환 *직전* 멱등 회기 차감 시도.
     *
     * <p>패치 7.3: {@code ConsultationServiceImpl.syncScheduleStatus} 와
     * {@link #autoCompleteExpiredSchedules} 가 일정을 COMPLETED 로 마킹하기 전에 호출한다.
     * 이미 {@code sessionSequence} 가 있으면 no-op. 매핑이 활성·결제 승인이 아니면 silent skip
     * (배치 잡이 다음 사이클에 alert 적재).</p>
     *
     * @param schedule 완료 직전 일정
     * @author CoreSolution
     * @since 2026-06-05
     */
    void deductSessionAtCompletionIfNeeded(Schedule schedule);

    /**
     * 일정이 COMPLETED 로 저장된 직후 회기 라이프사이클 알림(SESSION_ENDING_SOON / SESSION_RENEW_PROMPT)
     * 평가를 예약한다.
     *
     * <p>활성 트랜잭션이 있으면 {@code afterCommit} 이후 실행하고, 없으면 즉시 실행한다.
     * 발송 직전 실측(총 회기 − COMPLETED 수)과 공통코드 임계값으로 판정하며 멱등이다.
     * 예약·차감 경로에서는 호출하지 않는다. {@code mappingId} 가 없으면 no-op.</p>
     *
     * @param schedule COMPLETED 로 저장된 일정
     * @author MindGarden
     * @since 2026-12-07
     */
    void dispatchSessionLifecycleAfterCompletion(Schedule schedule);
    
    /**
     * 특정 스케줄이 시간이 지났는지 확인
     */
    boolean isScheduleExpired(Schedule schedule);

    // ==================== 한글 변환 메서드 ====================
    
    /**
     * 통합 스케줄 — 월별 상담사별 {@link com.coresolution.consultation.constant.ScheduleStatus#COMPLETED}
     * 카운트 조회.
     *
     * <p>응답은 같은 테넌트의 활성 상담사(상담사 SSOT + 상담 겸직 관리자 활성)를 모두
     * 포함하며 COMPLETED 일정이 없는 상담사도 {@code count: 0} 으로 채워진다.
     * 상한 표기는 프론트 책임 — 절대값을 그대로 반환한다.</p>
     *
     * @param year  조회 연도 (1900~9999)
     * @param month 조회 월 (1~12)
     * @return 월 카드용 응답 DTO
     * @throws IllegalArgumentException {@code year}/{@code month} 범위 위반 시
     * @throws IllegalStateException    테넌트 컨텍스트 미설정 시
     * @author CoreSolution
     * @since 2026-06-09
     */
    MonthlyConsultantCountsResponse getMonthlyConsultantCompletedCounts(int year, int month);

    /**
     * 통합 스케줄 — 상담사별 «누적» COMPLETED 카운트 (전체 기간).
     *
     * <p><b>R6 (2026-06-06)</b> — 어드민 대시보드 「상담사 별 통합데이터」 카드의
     * «누적 상담 건수» 섹션 SSOT. 기존 {@code consultation-completion} API 의
     * {@code totalCount}(status 무관) 와 의미 불일치 — q3-a 결정으로 {@code schedules}
     * SSOT 로 통일.</p>
     *
     * <p>응답은 같은 테넌트의 활성 상담사(상담사 SSOT + 상담 겸직 관리자 활성) 모두를
     * 포함하며 COMPLETED 일정이 없는 상담사도 {@code count: 0} 으로 채워진다.
     * 정렬: count DESC, consultantName ASC (대시보드 ranking 정합). 상한 표기는
     * 프론트 책임 — 절대값을 그대로 반환한다.</p>
     *
     * @param tenantId 테넌트 ID
     * @return 누적 카운트 응답 DTO
     * @throws IllegalArgumentException {@code tenantId} 가 비어있을 때
     * @author CoreSolution
     * @since 2026-06-06
     */
    CumulativeConsultantCountsResponse getCumulativeConsultantCompletedCounts(String tenantId);

    /**
     * 통합 스케줄 — 월별 상담사별 «상담일지 미작성(누락)» 일자 조회.
     *
     * <p>같은 테넌트의 해당 월 {@link com.coresolution.consultation.constant.ScheduleStatus#COMPLETED}
     * 일정 중 {@link com.coresolution.consultation.entity.ConsultationRecord} (비삭제) 가
     * 존재하지 않는 일정을 상담사별로 그룹화해 반환한다. 누락 0건 상담사는 응답에서 제외한다.</p>
     *
     * <p>LEFT JOIN 키: {@code r.consultationId = s.id} (호출 SSOT 검증 결과 — 기존 코드에서
     * {@code schedule.id} 를 {@code consultationId} 자리로 전달).</p>
     *
     * @param year  조회 연도 (1900~9999)
     * @param month 조회 월 (1~12)
     * @return 상담사별 누락 일자 응답 DTO
     * @throws IllegalArgumentException {@code year}/{@code month} 범위 위반 시
     * @throws IllegalStateException    테넌트 컨텍스트 미설정 시
     * @author CoreSolution
     * @since 2026-06-09
     */
    MonthlyMissingConsultationLogsResponse getMonthlyMissingConsultationLogs(int year, int month);

    /**
     * 어드민·상담사 대시보드 — 상담사별 «상담일지 누락(누적, 전체 기간)» 조회.
     *
     * <p>{@link #getMonthlyMissingConsultationLogs(int, int)} 가 월 범위로 제한되는 것과
     * 달리, «지난 일정»({@code date < today}) 전체를 대상으로 누락 상담일지를 상담사별로
     * 그룹화한다. 대시보드 «상담일지 누락» 섹션은 달이 바뀌어도 이전 달 누락 건이 사라지면
     * 안 되므로 월 경계에 의존하지 않는다. 상태·LEFT JOIN·테넌트 격리 정합은 월별과 동일.</p>
     *
     * <p>{@code consultantId} 가 non-null 이면 해당 상담사 건만 반환한다 (CONSULTANT 본인
     * 스코프). null 이면 테넌트 전체(ADMIN/STAFF).</p>
     *
     * @param consultantId 상담사 스코프 (null = 테넌트 전체)
     * @return 상담사별 누락 일자 응답 DTO (누락 0건 상담사 제외)
     * @throws IllegalStateException 테넌트 컨텍스트 미설정 시
     * @author CoreSolution
     * @since 2026-07-03
     */
    CumulativeMissingConsultationLogsResponse getCumulativeMissingConsultationLogs(Long consultantId);

    /**
     * 테넌트 전체 누적 상담일지 누락 조회 (ADMIN/STAFF).
     *
     * @return 상담사별 누락 일자 응답 DTO
     * @see #getCumulativeMissingConsultationLogs(Long)
     */
    default CumulativeMissingConsultationLogsResponse getCumulativeMissingConsultationLogs() {
        return getCumulativeMissingConsultationLogs(null);
    }

    /**
     * 스케줄 단위 상담일지 존재 SSOT (회기권 + 타기관).
     *
     * @param tenantId 테넌트 ID
     * @param scheduleId 일정 ID
     * @return 일지 존재 여부
     * @author CoreSolution
     * @since 2026-09-14
     */
    boolean hasActiveConsultationLogSsot(String tenantId, Long scheduleId);

    /**
     * 상담일지 작성 후 열린 일정(BOOKED/CONFIRMED)을 COMPLETED 로 승격한다.
     *
     * <p>타기관·바우처 일지 저장 경로에서 호출. 회기 잔여 게이트는
     * {@link #deductSessionAtCompletionIfNeeded} 가 INSTITUTION_LINK/VOUCHER 를 스킵한다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param scheduleId 일정 ID
     * @author CoreSolution
     * @since 2026-09-14
     */
    void markCompletedAfterConsultationLogIfOpen(String tenantId, Long scheduleId);

    /**
     * 일정 시작 시각 이전인지 판정 (완료 처리 차단 SSOT).
     *
     * <p>시작 전이면 일지 내용만 저장하고 회기 차감·급여 반영·COMPLETED 전이를 하지 않는다.
     * 판정 규칙은 {@link com.coresolution.consultation.util.ScheduleSessionStartGate}.</p>
     *
     * @param schedule 링크 일정 (null 이면 false)
     * @return 시작 전이면 true
     * @author CoreSolution
     * @since 2026-10-04
     */
    boolean isBeforeSessionStart(Schedule schedule);

    /**
     * 테넌트 일정 ID 로 시작 전 여부 판정 ({@link #isBeforeSessionStart(Schedule)} 위임).
     *
     * @param tenantId   테넌트 ID
     * @param scheduleId 일정 ID (null·미존재면 false)
     * @return 시작 전이면 true
     * @author CoreSolution
     * @since 2026-10-04
     */
    boolean isBeforeSessionStart(String tenantId, Long scheduleId);

    /**
     * 원래 시작 또는 이동 후 시각이 현재(설정 시간대, 기본 KST)보다 이전이면 이동을 거부한다.
     *
     * <p>드래그·예약 변경 모달·API 등 일정 일시를 바꾸는 모든 경로가 이 판정만 쓴다.
     * 판정 규칙은 {@link com.coresolution.consultation.util.ScheduleSlotGuard}.
     * 상태만 바꾸는 요청(완료·취소·노쇼 등)은 호출하지 않는다.</p>
     *
     * @param scheduleId  대상 일정 ID (로그용, null 허용)
     * @param originStart 원래 시작 일시 (null 이면 원래 시각 판정 생략)
     * @param target      이동 후 판정 일시 (null 이면 이동 후 판정 생략)
     * @throws com.coresolution.consultation.exception.SchedulePastTimeException 둘 중 하나라도 과거이면
     * @author CoreSolution
     * @since 2026-10-06
     */
    void requireMoveTimesNotInPast(Long scheduleId, LocalDateTime originStart, LocalDateTime target);

    /**
     * 생성할 일정·가예약의 시작이 현재(설정 시간대, 기본 KST)보다 이전이면 거부한다.
     *
     * <p>판정 규칙은 {@link com.coresolution.consultation.util.ScheduleSlotGuard}.</p>
     *
     * @param date      시작 날짜 (null 이면 판정 생략)
     * @param startTime 시작 시각 (null 이면 자정)
     * @throws com.coresolution.consultation.exception.SchedulePastTimeException 과거이면
     * @author CoreSolution
     * @since 2026-10-06
     */
    void requireCreateStartNotInPast(LocalDate date, LocalTime startTime);

    /**
     * 관리자·수동 완료 요청 전 시작 여부를 강제한다 (시작 전이면 400, 상태·회기·급여 변경 없음).
     *
     * @param schedule 완료하려는 일정 (변경 예정 date/startTime 반영본)
     * @throws com.coresolution.consultation.exception.ScheduleSessionNotStartedException 시작 전이면
     * @author CoreSolution
     * @since 2026-10-04
     */
    void requireSessionStartedForCompletion(Schedule schedule);

    /**
     * 스케줄 상태를 한글로 변환
     */
    String getStatusInKorean(String status);
    
    /**
     * 스케줄 타입을 한글로 변환
     */
    String getScheduleTypeInKorean(String scheduleType);
    
    /**
     * 상담 유형을 한글로 변환
     */
    String getConsultationTypeInKorean(String consultationType);
}
