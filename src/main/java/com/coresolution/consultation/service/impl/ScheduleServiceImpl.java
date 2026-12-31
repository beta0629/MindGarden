package com.coresolution.consultation.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.constant.ClientEventWriteConstants;
import com.coresolution.consultation.constant.ConsultationType;
import com.coresolution.consultation.constant.MappingHistoryEventType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleCancellationCategory;
import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.ShopSessionCountConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.constant.consultation.ConsultationServiceUserFacingMessages;
import com.coresolution.consultation.dto.CumulativeConsultantCountsResponse;
import com.coresolution.consultation.dto.CumulativeMissingConsultationLogsResponse;
import com.coresolution.consultation.dto.MonthlyConsultantCountsResponse;
import com.coresolution.consultation.dto.MonthlyConsultantCountsResponse.ConsultantCount;
import com.coresolution.consultation.dto.MonthlyMissingConsultationLogsResponse;
import com.coresolution.consultation.dto.MonthlyMissingConsultationLogsResponse.ConsultantMissingLogs;
import com.coresolution.consultation.dto.ScheduleReassignMappingCandidateResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingHistoryResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingPreviewResponse;
import com.coresolution.consultation.dto.ScheduleConfirmResult;
import com.coresolution.consultation.dto.ScheduleReassignMappingResponse;
import com.coresolution.consultation.entity.ConsultantClientMappingHistory;
import com.coresolution.consultation.dto.ScheduleResponse;
import com.coresolution.consultation.entity.Branch;
import com.coresolution.consultation.entity.ClientScheduleNote;
import com.coresolution.consultation.entity.Consultant;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultationRecord;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.Vacation;
import com.coresolution.consultation.exception.ScheduleSessionNotStartedException;
import com.coresolution.consultation.exception.ScheduleTimeConflictException;
import com.coresolution.consultation.exception.ScheduleStatusTransitionException;
import com.coresolution.consultation.repository.BranchRepository;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.ClientScheduleNoteRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultantRepository;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.VacationRepository;
import com.coresolution.consultation.constant.ProfessionalProviderTypeConstants;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultantAvailabilityService;
import com.coresolution.consultation.service.ConsultantClientMappingHistoryService;
import com.coresolution.consultation.service.ConsultationMessageService;
import com.coresolution.consultation.service.ImmediateReservationSmsDeferralService;
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.MonthlySubscriptionMappingResolver;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.PlSqlScheduleValidationService;
import com.coresolution.consultation.service.ScheduleChangeNotificationDebounceService;
import com.coresolution.consultation.service.ScheduleCreatedNotificationHelper;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.consultation.service.ScheduleMappingContextResolver;
import com.coresolution.consultation.service.ScheduleMappingContextResolver.ScheduleMappingResponseContext;
import com.coresolution.consultation.service.SalaryLateSessionAutoSyncService;
import com.coresolution.consultation.service.ConsultationLogExistenceSsot;
import com.coresolution.consultation.service.ReservationReminderRescheduleService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.ScheduleListBatchLoader;
import com.coresolution.consultation.service.SessionSyncService;
import com.coresolution.consultation.util.ConsultationMessageTypeCodes;
import com.coresolution.consultation.util.LeftoverOccupyingCompleteExhaust;
import com.coresolution.consultation.util.MappingOccupyingSessionSequenceOrder;
import com.coresolution.consultation.util.MappingPaymentScheduleGate;
import com.coresolution.consultation.util.MappingSessionCountInvariant;
import com.coresolution.consultation.util.ProvisionalConsultationLogSession;
import com.coresolution.consultation.util.ScheduleCancelLinkedMappingReopen;
import com.coresolution.consultation.util.ScheduleCancelMappingStatusRule;
import com.coresolution.consultation.util.ScheduleSessionStartGate;
import com.coresolution.consultation.util.ScheduleSlotGuard;
import com.coresolution.consultation.service.support.ClientEventWriteSupport;
import com.coresolution.consultation.service.support.DeferredExternalCalls;
import com.coresolution.consultation.service.MonthlySubscriptionDeferredStartService;
import com.coresolution.consultation.service.support.MonthlySubscriptionBookingGuard;
import com.coresolution.consultation.service.support.MonthlySubscriptionTransferFamily;
import com.coresolution.consultation.util.ScheduleStatusTransitionPolicy;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.consultation.service.StatisticsService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.impl.BaseTenantEntityServiceImpl;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import lombok.extern.slf4j.Slf4j;

/**
 /**
 * 스케줄 관리 서비스 구현체
 /**
 * BaseTenantEntityServiceImpl을 상속하여 테넌트 필터링 및 접근 제어 지원
 /**
 * 
 /**
 * @author CoreSolution
 /**
 * @version 2.0.0
 /**
 * @since 2024-12-19
 */
@Slf4j
@Service
@Transactional
public class ScheduleServiceImpl extends BaseTenantEntityServiceImpl<Schedule, Long> 
        implements ScheduleService {

    private final ScheduleRepository scheduleRepository;
    private final ConsultantClientMappingRepository mappingRepository;
    private final ConsultantRepository consultantRepository;
    private final ClientRepository clientRepository;
    private final UserRepository userRepository;
    private final VacationRepository vacationRepository;
    private final BranchRepository branchRepository;
    private final CommonCodeService commonCodeService;
    private final ConsultantAvailabilityService consultantAvailabilityService;
    private final SessionSyncService sessionSyncService;
    private final StatisticsService statisticsService;
    private final ConsultationMessageService consultationMessageService;
    private final com.coresolution.core.service.DashboardIntegrationService dashboardIntegrationService;
    private final ConsultationLogExistenceSsot consultationLogExistenceSsot;
    private final PlSqlScheduleValidationService plSqlScheduleValidationService;
    private final com.coresolution.consultation.service.UserPersonalDataCacheService userPersonalDataCacheService;
    private final NotificationService notificationService;
    private final ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;
    private final ScheduleListBatchLoader scheduleListBatchLoader;
    private final MobilePushDispatchService mobilePushDispatchService;
    private final ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper;
    private final BatchNotificationDispatchService batchNotificationDispatchService;
    private final ConsultantClientMappingHistoryService consultantClientMappingHistoryService;
    private final ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService;
    private final ImmediateReservationSmsDeferralService immediateReservationSmsDeferralService;
    private final SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService;
    private final ObjectMapper sessionHistoryObjectMapper = new ObjectMapper();

    /**
     * 회차 재정렬 때 상담일지 sessionNumber를 맞춘다.
     * 생성자 인자를 늘리면 기존 {@code @InjectMocks} 단위 테스트가 깨지므로 필드 주입한다.
     * 이 빈이 없으면 일정 회차만 재부여하고 일지 동기화는 건너뛴다.
     */
    @Autowired(required = false)
    private ConsultationRecordRepository consultationRecordRepository;

    /**
     * 배정 변경 시 일정에 묶인 특이사항({@code client_schedule_notes})의 mappingId를 맞춘다.
     * 생성자 인자를 늘리면 기존 {@code @InjectMocks} 단위 테스트가 깨지므로 필드 주입한다.
     */
    @Autowired(required = false)
    private ClientScheduleNoteRepository clientScheduleNoteRepository;

    /**
     * 일시 변경 후 새 슬롯 D-1 리마인드 대상화 (드래그·수정 모달·상담 재예약 공통 모듈).
     * 기존 {@code @InjectMocks} 단위 테스트 생성자를 유지하려고 필드 주입한다.
     */
    @Autowired(required = false)
    private ReservationReminderRescheduleService reservationReminderRescheduleService;

    /**
     * 상담사 직함(전문가 유형) 라벨 — SMS slash 표시용.
     * 생성자 인자를 늘리면 기존 {@code @InjectMocks} 단위 테스트가 깨지므로 필드 주입한다.
     */
    @Autowired(required = false)
    private com.coresolution.consultation.service.ConsultantTitleResolver consultantTitleResolver;

    /**
     * 내담자 타임라인({@code client_event}) 실시간 기록.
     * 생성자 인자를 늘리면 기존 {@code @InjectMocks} 단위 테스트가 깨지므로 필드 주입한다.
     * 빈이 없으면 기록을 건너뛴다(단위 테스트). 운영에서는 필수 빈이다.
     */
    @Autowired(required = false)
    private ClientEventWriteSupport clientEventWriteSupport;

    /**
     * 패키지 회기 상담사 배분. 배분 행이 있는 상담사·내담자만 원 패키지 매핑으로 묶는다.
     * 생성자 인자를 늘리면 기존 {@code @InjectMocks} 단위 테스트가 깨지므로 필드 주입한다.
     * 빈이 없거나 배분이 없으면 기존 경로 그대로다.
     */
    @Autowired(required = false)
    private com.coresolution.consultation.service.PackageSessionAllocationService packageSessionAllocationService;

    /**
     * 회기권 소진 후 시작하는 월 정액의 기간 확정. 생성자 호환을 위해 필드 주입하며, 빈이 없으면 건너뛴다.
     */
    @Autowired(required = false)
    private MonthlySubscriptionDeferredStartService monthlySubscriptionDeferredStartService;

    /**
     * 옵션 B 결제 의도 코드 — 매핑 {@code payment_timing} 컬럼 값.
     * <ul>
     *   <li>{@code "ADVANCE"} — 선납 입금 (기본/현행 흐름)</li>
     *   <li>{@link #PAYMENT_TIMING_SAME_DAY_CARD} — 당일 방문 카드 결제 후 활성화 (옵션 B)</li>
     *   <li>{@code null} — 레거시 매핑(마이그레이션 V20260606_006 이전). ADVANCE 와 동등 취급.</li>
     * </ul>
     * 신규 코드는 새 상수 클래스 분리 시 {@code PaymentTimingConstants} 로 이전될 예정.
     */
    private static final String PAYMENT_TIMING_SAME_DAY_CARD = "SAME_DAY_CARD";

    /** 가예약 회차 부여 시 첫 회차(1-based). 일지 표시의 null→1 폴백과 구분한다. */
    private static final int PROVISIONAL_FIRST_SESSION_SEQUENCE = 1;

    /**
     * R5 (2026-06-06) — «상담일지 미작성(누락)» 응답 대상 상태 집합 SSOT.
     *
     * <p><b>도메인 정합</b>: {@link
     * com.coresolution.consultation.service.ScheduleAutoCompleteService}
     * (L140 부근) 은 「지난 일정 + 상담일지 미작성」 일정의 COMPLETED 자동 승격을
     * 의도적으로 보류하고 CONFIRMED/BOOKED 를 유지한다. 따라서 missing log 응답은
     * COMPLETED 만으로 충분하지 않고 status ∈ {COMPLETED, CONFIRMED, BOOKED} 모두
     * 포함해야 한다.</p>
     *
     * <p>(debugger 분석 ID {@code 265d0db3-c75c-4f01-954d-7ec7720994b0} — G2 확정)</p>
     */
    private static final Set<ScheduleStatus> MISSING_LOG_TARGET_STATUSES =
            EnumSet.of(ScheduleStatus.COMPLETED, ScheduleStatus.CONFIRMED, ScheduleStatus.BOOKED);

    /** 시작 전 완료 차단 판정 시간대 — 자동완료 배치와 동일 설정 */
    @Value("${mindgarden.scheduler.schedule-auto-complete.zone:}")
    private String sessionStartZoneId;

    private Clock sessionStartClock;

    public ScheduleServiceImpl(
            ScheduleRepository scheduleRepository,
            TenantAccessControlService accessControlService,
            ConsultantClientMappingRepository mappingRepository,
            ConsultantRepository consultantRepository,
            ClientRepository clientRepository,
            UserRepository userRepository,
            VacationRepository vacationRepository,
            BranchRepository branchRepository,
            CommonCodeService commonCodeService,
            ConsultantAvailabilityService consultantAvailabilityService,
            SessionSyncService sessionSyncService,
            StatisticsService statisticsService,
            ConsultationMessageService consultationMessageService,
            com.coresolution.core.service.DashboardIntegrationService dashboardIntegrationService,
            ConsultationLogExistenceSsot consultationLogExistenceSsot,
            PlSqlScheduleValidationService plSqlScheduleValidationService,
            com.coresolution.consultation.service.UserPersonalDataCacheService userPersonalDataCacheService,
            NotificationService notificationService,
            ScheduleListUserFieldsResolver scheduleListUserFieldsResolver,
            ScheduleListBatchLoader scheduleListBatchLoader,
            MobilePushDispatchService mobilePushDispatchService,
            ScheduleCreatedNotificationHelper scheduleCreatedNotificationHelper,
            BatchNotificationDispatchService batchNotificationDispatchService,
            ConsultantClientMappingHistoryService consultantClientMappingHistoryService,
            ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService,
            ImmediateReservationSmsDeferralService immediateReservationSmsDeferralService,
            SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService) {
        super(scheduleRepository, accessControlService);
        this.scheduleRepository = scheduleRepository;
        this.mappingRepository = mappingRepository;
        this.consultantRepository = consultantRepository;
        this.clientRepository = clientRepository;
        this.userRepository = userRepository;
        this.vacationRepository = vacationRepository;
        this.branchRepository = branchRepository;
        this.commonCodeService = commonCodeService;
        this.consultantAvailabilityService = consultantAvailabilityService;
        this.sessionSyncService = sessionSyncService;
        this.statisticsService = statisticsService;
        this.consultationMessageService = consultationMessageService;
        this.dashboardIntegrationService = dashboardIntegrationService;
        this.consultationLogExistenceSsot = consultationLogExistenceSsot;
        this.plSqlScheduleValidationService = plSqlScheduleValidationService;
        this.userPersonalDataCacheService = userPersonalDataCacheService;
        this.notificationService = notificationService;
        this.scheduleListUserFieldsResolver = scheduleListUserFieldsResolver;
        this.scheduleListBatchLoader = scheduleListBatchLoader;
        this.mobilePushDispatchService = mobilePushDispatchService;
        this.scheduleCreatedNotificationHelper = scheduleCreatedNotificationHelper;
        this.batchNotificationDispatchService = batchNotificationDispatchService;
        this.consultantClientMappingHistoryService = consultantClientMappingHistoryService;
        this.scheduleChangeNotificationDebounceService = scheduleChangeNotificationDebounceService;
        this.immediateReservationSmsDeferralService = immediateReservationSmsDeferralService;
        this.salaryLateSessionAutoSyncService = salaryLateSessionAutoSyncService;
    }
    
    
    @Override
    protected Optional<Schedule> findEntityById(Long id) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("findEntityById: 테넌트 컨텍스트 없음, 스케줄 id={} 조회 생략", id);
            return Optional.empty();
        }
        return scheduleRepository.findByTenantIdAndId(tenantId, id);
    }

    /**
     * 엔티티에 담긴 tenantId(없으면 현재 컨텍스트)로 사용자를 테넌트 스코프 조회한다.
     * tenantId·userId가 없으면 빈 Optional (null tenant로 Repository 호출 금지).
     */
    private Optional<User> findUserByTenantContext(String primaryTenantId, Long userId) {
        String tenantId = primaryTenantId;
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        if (tenantId == null || tenantId.isEmpty() || userId == null) {
            return Optional.empty();
        }
        return userRepository.findByTenantIdAndId(tenantId, userId);
    }
    
    @Override
    protected List<Schedule> findEntitiesByTenantAndBranch(String tenantId, Long branchId) {
        // 표준화 2025-12-06: deprecated 메서드 대체 - branchId는 더 이상 사용하지 않음
        return scheduleRepository.findAllByTenantId(tenantId);
    }
    


    @Override
    public Schedule createSchedule(Schedule schedule) {
        log.info("📅 스케줄 생성: {}", schedule.getTitle());
        requireCreateStartNotInPast(schedule.getDate(), schedule.getStartTime());
        if (schedule.getStatus() != null && schedule.getStatus().occupiesForConsultationScheduleHistory()) {
            requireMonthlySubscriptionBookable(schedule, schedule.getDate());
        }
        
        String tenantId = TenantContextHolder.getTenantId();
        Schedule createdSchedule;
        if (tenantId != null) {
            createdSchedule = create(tenantId, schedule);
        } else {
            createdSchedule = scheduleRepository.save(schedule);
        }
        
        notifyScheduleCreated(createdSchedule);
        
        try {
            if (tenantId != null) {
                Long mappingId = null;
                if (schedule.getConsultantId() != null && schedule.getClientId() != null) {
                }
                
                dashboardIntegrationService.handleScheduleCreated(
                    createdSchedule.getId(), 
                    tenantId, 
                    mappingId
                );
            }
        } catch (Exception e) {
            log.error("❌ 대시보드 통합 처리 실패: scheduleId={}", createdSchedule.getId(), e);
        }
        
        return createdSchedule;
    }

    @Override
    public Schedule updateSchedule(Long id, Schedule updateData) {
        log.info("📝 스케줄 수정: ID {}", id);
        Schedule existingSchedule = findById(id);
        
        if (existingSchedule.getTenantId() != null) {
            accessControlService.validateTenantAccess(existingSchedule.getTenantId());
        }
        
        ScheduleStatus previousStatus = existingSchedule.getStatus();
        Long consultantId = existingSchedule.getConsultantId();
        Long clientId = existingSchedule.getClientId();
        LocalDate previousDate = existingSchedule.getDate();
        LocalTime previousStartTime = existingSchedule.getStartTime();
        LocalTime previousEndTime = existingSchedule.getEndTime();
        ScheduleStatus intendedStatus = updateData.getStatus() != null
                ? updateData.getStatus() : previousStatus;
        rejectUnpaidPendingConfirmTransition(existingSchedule, previousStatus, intendedStatus);

        // 완료·취소 스케줄: 슬롯(date/start/end)이 실제로 바뀔 때만 거부 (동일 값 재저장·상태만 변경은 허용)
        LocalDate intendedDate = updateData.getDate() != null ? updateData.getDate() : previousDate;
        LocalTime intendedStartTime = updateData.getStartTime() != null
                ? updateData.getStartTime() : previousStartTime;
        LocalTime intendedEndTime = updateData.getEndTime() != null
                ? updateData.getEndTime() : previousEndTime;
        boolean slotWouldChange = !Objects.equals(previousDate, intendedDate)
                || !Objects.equals(previousStartTime, intendedStartTime)
                || !Objects.equals(previousEndTime, intendedEndTime);
        rejectSlotChangeIfLocked(previousStatus, slotWouldChange);
        if (slotWouldChange) {
            requireMoveTimesNotInPast(id,
                    ScheduleSlotGuard.toDateTime(previousDate, previousStartTime),
                    ScheduleSlotGuard.resolveMoveTarget(
                            previousDate, previousStartTime, intendedDate, intendedStartTime, intendedEndTime));
        }

        if (previousStatus != ScheduleStatus.COMPLETED && updateData.getStatus() == ScheduleStatus.COMPLETED) {
            Schedule intendedSlot = new Schedule();
            intendedSlot.setId(id);
            intendedSlot.setDate(intendedDate);
            intendedSlot.setStartTime(intendedStartTime);
            requireSessionStartedForCompletion(intendedSlot);
        }
        
        boolean willOccupy = intendedStatus != null && intendedStatus.occupiesForConsultationScheduleHistory();
        boolean didOccupy = previousStatus != null && previousStatus.occupiesForConsultationScheduleHistory();
        if (willOccupy && (!didOccupy || !Objects.equals(previousDate, intendedDate))) {
            requireMonthlySubscriptionBookable(existingSchedule, intendedDate);
        }

        copyScheduleFields(updateData, existingSchedule);
        if (intendedStatus == ScheduleStatus.CANCELLED && previousStatus != ScheduleStatus.CANCELLED) {
            existingSchedule.setCancellationCategory(updateData.getCancellationCategory());
        }
        
        // 완료(COMPLETED)로 변경 시 상담일지 작성 여부 검증: 미작성이면 완료 불가 + 상담사에게 리마인드
        if (existingSchedule.getStatus() == ScheduleStatus.COMPLETED) {
            String tenantIdForCheck = TenantContextHolder.getTenantId();
            if (tenantIdForCheck == null && existingSchedule.getTenantId() != null) {
                tenantIdForCheck = existingSchedule.getTenantId();
            }
            if (tenantIdForCheck != null) {
                boolean hasRecord = hasConsultationRecordSsot(tenantIdForCheck, existingSchedule);
                if (!hasRecord) {
                    try {
                        plSqlScheduleValidationService.createConsultationRecordReminder(
                            id, existingSchedule.getConsultantId(), existingSchedule.getClientId(),
                            existingSchedule.getDate(),
                            "상담일지 누락 안내"
                        );
                    } catch (Exception e) {
                        log.warn("상담일지 미작성 알림 생성 실패(무시): scheduleId={}, {}", id, e.getMessage());
                    }
                    try {
                        consultationMessageService.sendMessage(
                            existingSchedule.getConsultantId(),
                            existingSchedule.getClientId(),
                            id,
                            getRoleCodeFromCommonCode(UserRole.CONSULTANT.name()),
                            "상담일지 누락 안내",
                            "상담일지가 누락되었습니다. 상담일지를 작성한 후 완료 처리해 주세요.",
                            getMessageTypeFromCommonCode("COMPLETION"),
                            true,
                            false
                        );
                    } catch (Exception e) {
                        log.warn("상담일지 누락 리마인드 메시지 발송 실패(무시): scheduleId={}, {}", id, e.getMessage());
                    }
                    throw new IllegalStateException("상담일지를 작성한 후 완료 처리할 수 있습니다.");
                }
            }
        }
        
        Schedule saved;
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null && existingSchedule.getTenantId() != null) {
            saved = update(tenantId, existingSchedule);
        } else {
            saved = scheduleRepository.save(existingSchedule);
        }

        // COMPLETED 전이 직후: leftover occupying 소진·확정 급여 재계산/추가정산 (fail-soft)
        if (previousStatus != ScheduleStatus.COMPLETED
                && saved.getStatus() == ScheduleStatus.COMPLETED) {
            deductSessionAtCompletionIfNeeded(saved);
            salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(saved);
            dispatchSessionLifecycleAfterCompletion(saved);
        }
        
        // 상태가 CANCELLED로 바뀐 경우 회기 1회 복원 (예약·확정·진행 중이었을 때만) 후 매칭 동기 취소
        if (updateData.getStatus() == ScheduleStatus.CANCELLED
                && previousStatus != ScheduleStatus.CANCELLED) {
            if (previousStatus == ScheduleStatus.BOOKED || previousStatus == ScheduleStatus.CONFIRMED
                    || previousStatus == ScheduleStatus.IN_PROGRESS) {
                restoreSessionForMappingIfDeducted(saved);
            }
            syncCancelLinkedMappingOnScheduleCancelled(saved);
            confirmDeferredMonthlyAfterCancel(saved);
        }

        boolean slotChanged = !Objects.equals(previousDate, saved.getDate())
                || !Objects.equals(previousStartTime, saved.getStartTime())
                || !Objects.equals(previousEndTime, saved.getEndTime());
        boolean chronologyChanged = !Objects.equals(previousDate, saved.getDate())
                || !Objects.equals(previousStartTime, saved.getStartTime());
        boolean cancellingNow = updateData.getStatus() == ScheduleStatus.CANCELLED;
        if (cancellingNow && previousStatus != ScheduleStatus.CANCELLED) {
            recordClientScheduleCancelled(saved,
                    previousStatus != null ? previousStatus.name() : null,
                    updateData.getDescription());
        } else if (slotChanged && !cancellingNow) {
            recordClientScheduleUpdated(saved, previousDate, previousStartTime, previousEndTime, previousStatus);
        }
        if (slotChanged && !cancellingNow && saved.getStatus() != ScheduleStatus.CANCELLED) {
            try {
                String pushTenantId = tenantId != null ? tenantId : saved.getTenantId();
                mobilePushDispatchService.dispatchBookingRescheduled(
                        pushTenantId, saved, previousDate, previousStartTime, previousEndTime,
                        SessionUtils.getCurrentUserId());
            } catch (Exception ex) {
                log.warn("예약 일정 변경 푸시 실패: scheduleId={}", saved.getId(), ex);
            }
            // SCHEDULE_CHANGED 외부채널(알림톡/SMS)은 10분 디바운스 pending 등록.
            // 실제 발송은 ScheduleChangeNotificationScheduler 가 fire_at 경과 후 수행.
            tryEnqueueScheduleChangedExternalChannels(saved, previousDate, previousStartTime);
            cancelPendingReservationRemindersIfSlotChanged(saved);
            if (chronologyChanged && reservationReminderRescheduleService != null) {
                reservationReminderRescheduleService.onSlotChanged(
                        tenantId != null ? tenantId : saved.getTenantId(), saved);
            }
        }

        // 날짜·시작 시각이 바뀐 점유 일정만 회차를 다시 매긴다.
        // 가예약 재등록 차단은 생성 경로 전용이라 이동에서 호출하지 않는다.
        // 과거·완료·취소 슬롯 변경은 rejectSlotChangeIfLocked 가 위에서 이미 거부한다.
        if (chronologyChanged && !cancellingNow
                && saved.getSessionSequence() != null
                && saved.getMappingId() != null
                && saved.getStatus() != null
                && saved.getStatus().occupiesForConsultationScheduleHistory()) {
            reorderOccupyingSessionSequences(null, saved);
        }

        boolean wasOccupyingConsultation = previousStatus != null
                && previousStatus.occupiesTimeForConflictCheck()
                && previousStatus != ScheduleStatus.TENTATIVE_PENDING_PAYMENT;
        boolean nowOccupyingConsultation = saved.getStatus() != null
                && saved.getStatus().occupiesTimeForConflictCheck()
                && saved.getStatus() != ScheduleStatus.TENTATIVE_PENDING_PAYMENT;
        if (nowOccupyingConsultation && !wasOccupyingConsultation) {
            deductSessionForScheduleIfNeeded(saved);
        }

        return saved;
    }

    /**
     * 스케줄 슬롯 변경 시 SCHEDULE_CHANGED 외부 채널을 즉시 발송하지 않고 디바운스 pending 등록 (비차단).
     *
     * <p>푸시({@code dispatchBookingRescheduled})는 호출부에서 즉시 유지한다.
     * 실제 알림톡/SMS 발송은 {@link ScheduleChangeNotificationDebounceService} 스케줄러가 수행한다.</p>
     *
     * @param saved          저장 완료된 스케줄 (slot 변경 후)
     * @param previousDate   변경 전 일자
     * @param previousStart  변경 전 시작 시각
     */
    private void tryEnqueueScheduleChangedExternalChannels(
            Schedule saved, LocalDate previousDate, LocalTime previousStart) {
        if (saved == null || saved.getClientId() == null || saved.getId() == null) {
            return;
        }
        String resolvedTenantId = TenantContextHolder.getTenantId();
        if (resolvedTenantId == null || resolvedTenantId.isEmpty()) {
            resolvedTenantId = saved.getTenantId();
        }
        if (resolvedTenantId == null || resolvedTenantId.isEmpty()) {
            log.warn(
                    "일정 변경 디바운스: TenantContext/Schedule.tenantId 모두 비어 있음, 생략 scheduleId={}",
                    saved.getId());
            return;
        }
        try {
            scheduleChangeNotificationDebounceService.enqueueScheduleChanged(
                    resolvedTenantId, saved, previousDate, previousStart);
        } catch (Exception e) {
            log.warn(
                    "일정 변경 디바운스 pending 등록 실패(본 처리 롤백 없음): scheduleId={}, {}",
                    saved.getId(),
                    e.getMessage());
        }
    }

    /**
     * 예약 일시(슬롯) 변경 시 이전 슬롯 기준으로 지연 등록된 D-2/D-1 PENDING 을 취소한다.
     *
     * <p>발송 이력({@code notification_batch_send_log})은 수정·삭제하지 않는다. D-2/D-1 멱등 키가
     * (스케줄 + 시작 일시) 슬롯 단위이므로, 다음 09:00 {@code ReservationReminderScheduler} 가
     * 새 일시 기준으로 D-2/D-1 을 다시 발송하고, 일시가 같으면 재발송하지 않는다.
     * 즉시 SMS 재발송은 하지 않는다.
     *
     * @param saved 슬롯 변경 후 스케줄
     * @author MindGarden
     * @since 2026-08-19
     */
    private void cancelPendingReservationRemindersIfSlotChanged(Schedule saved) {
        if (saved == null || saved.getId() == null) {
            return;
        }
        String resolvedTenantId = TenantContextHolder.getTenantId();
        if (resolvedTenantId == null || resolvedTenantId.isEmpty()) {
            resolvedTenantId = saved.getTenantId();
        }
        if (resolvedTenantId == null || resolvedTenantId.isEmpty()) {
            log.warn(
                    "예약 리마인드 PENDING 취소 생략: tenantId 없음, scheduleId={}",
                    saved.getId());
            return;
        }
        try {
            int cancelled = immediateReservationSmsDeferralService
                    .cancelPendingReservationReminders(
                            resolvedTenantId,
                            saved.getId(),
                            BatchNotificationTemplateCodes.RESERVATION_REMINDER_DN_CODES);
            log.info(
                    "예약 리마인드 PENDING 취소(슬롯 변경): scheduleId={}, newDate={}, newStartTime={}, cancelledPending={}",
                    saved.getId(),
                    saved.getDate(),
                    saved.getStartTime(),
                    cancelled);
        } catch (Exception e) {
            log.warn(
                    "예약 리마인드 PENDING 취소 실패(본 처리 롤백 없음): scheduleId={}, {}",
                    saved.getId(),
                    e.getMessage());
        }
    }

    /**
     * 완료·취소 스케줄의 일시(슬롯) 변경을 거부한다.
     *
     * <p>원래·이동 후 시각의 과거 여부는 {@link #requireMoveTimesNotInPast} 가 판정한다.</p>
     *
     * @param previousStatus 변경 전 상태
     * @param slotWouldChange date/startTime/endTime 중 하나라도 변경되는지
     * @throws IllegalStateException 잠금 대상에서 슬롯 변경 시
     */
    private void rejectSlotChangeIfLocked(ScheduleStatus previousStatus, boolean slotWouldChange) {
        if (!slotWouldChange) {
            return;
        }
        String denyMessage = com.coresolution.consultation.util.ScheduleSlotGuard
                .resolveSlotChangeDenyMessage(previousStatus);
        if (denyMessage != null) {
            log.warn("❌ 스케줄 슬롯 변경 거부: status={}, message={}", previousStatus, denyMessage);
            throw new IllegalStateException(denyMessage);
        }
    }

    /**
     * Asia/Seoul 기준 스케줄 슬롯이 과거인지 여부.
     *
     * @param date 스케줄 날짜
     * @param endTime 종료 시각 (null이면 당일 종료 판정 생략, 날짜만 비교)
     * @return 과거이면 true
     * @see com.coresolution.consultation.util.ScheduleSlotGuard#isScheduleSlotInPast
     */
    static boolean isScheduleSlotInPast(LocalDate date, LocalTime endTime) {
        return com.coresolution.consultation.util.ScheduleSlotGuard.isScheduleSlotInPast(date, endTime);
    }

    private void copyScheduleFields(Schedule source, Schedule target) {
        if (source.getDate() != null) target.setDate(source.getDate());
        if (source.getStartTime() != null) target.setStartTime(source.getStartTime());
        if (source.getEndTime() != null) target.setEndTime(source.getEndTime());
        if (source.getTitle() != null) target.setTitle(source.getTitle());
        if (source.getDescription() != null) target.setDescription(source.getDescription());
        if (source.getStatus() != null) target.setStatus(source.getStatus());
    }
    
    @Override
    protected void copyNonNullFields(Schedule source, Schedule target) {
        copyScheduleFields(source, target);
    }

    @Override
    public Schedule findById(Long id) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return scheduleRepository.findByTenantIdAndId(tenantId, id)
                .orElseThrow(() -> {
                    log.warn("일정 없음: tenantId={}, scheduleId={}", tenantId, id);
                    return new com.coresolution.consultation.exception.EntityNotFoundException(
                            ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND);
                });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Schedule> findInTenant(String tenantId, Long id) {
        if (tenantId == null || id == null) {
            return Optional.empty();
        }
        return scheduleRepository.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<Schedule> findAll() {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return findAllByTenant(tenantId, null);
    }

    @Override
    public org.springframework.data.domain.Page<Schedule> findAll(org.springframework.data.domain.Pageable pageable) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return scheduleRepository.findAllByTenantId(tenantId, pageable);
    }


    @Override
    public Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description, boolean tentativeBeforeDeposit,
            Long bookingMappingId) {
        requireCreateStartNotInPast(date, startTime);
        if (tentativeBeforeDeposit && hasInstitutionLinkMappingForPair(consultantId, clientId)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_INSTITUTION_LINK_NOT_PROVISIONAL);
        }
        boolean effectiveTentative = resolveEffectiveTentativeBeforeDeposit(consultantId, clientId, date,
                tentativeBeforeDeposit, bookingMappingId);
        log.info("📅 상담사 스케줄 생성: 상담사 {}, 내담자 {}, 날짜 {}, 가예약={} (요청={})", consultantId, clientId, date,
                effectiveTentative, tentativeBeforeDeposit);

        rejectIfTimeSlotOccupied(
                hasTimeConflict(consultantId, date, startTime, endTime, null),
                ScheduleServiceUserFacingMessages.MSG_TIME_SLOT_ALREADY_OCCUPIED);

        Long allocatedMappingId = null;
        Long replacementForScheduleId = null;
        if (effectiveTentative) {
            assertTentativeMappingPresent(consultantId, clientId, date);
        } else {
            allocatedMappingId = resolveBookingMappingIdForCreate(
                    bookingMappingId, consultantId, clientId, date);
            if (allocatedMappingId == null) {
                assertBookableMappingWithRemainingSessions(consultantId, clientId, date);
            }
            replacementForScheduleId = requireMonthlySubscriptionSessionAvailable(
                    allocatedMappingId, consultantId, clientId, date);
        }

        Schedule schedule = new Schedule();
        schedule.setConsultantId(consultantId);
        schedule.setClientId(clientId);
        schedule.setDate(date);
        schedule.setStartTime(startTime);
        schedule.setEndTime(endTime);
        schedule.setTitle(title);
        schedule.setDescription(description);
        schedule.setScheduleType("CONSULTATION");
        schedule.setStatus(effectiveTentative ? ScheduleStatus.TENTATIVE_PENDING_PAYMENT : ScheduleStatus.BOOKED);
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null) {
            schedule.setTenantId(tenantId);
        }
        schedule.setIsDeleted(false);

        // 옵션 B v2.0 결함 B fix: 가예약 분기 진입 시 mapping_id 명시적 wiring (프론트 캘린더 점선 분기 의존).
        // 비-가예약 분기는 useSessionForMapping → persistSessionSequenceBeforeDeduction 이 setMappingId 책임.
        // 제품 정책: SAME_DAY_CARD/가예약은 사용한 일정을 모아 월말 결제하므로 점유 일정 유무로 추가 등록을 막지 않음.
        // 동일 슬롯 충돌은 hasTimeConflict 가드가 유지한다.
        if (effectiveTentative) {
            ConsultantClientMapping resolvedMapping = resolveTentativeMappingForCreate(
                    bookingMappingId, consultantId, clientId, date);
            if (resolvedMapping != null) {
                replacementForScheduleId = MonthlySubscriptionBookingGuard.requireBookable(
                        mappingRepository, scheduleRepository,
                        TenantContextHolder.getRequiredTenantId(), resolvedMapping, date, null);
                schedule.setMappingId(resolvedMapping.getId());
                applyProvisionalSessionSequenceWithoutDeduction(schedule, resolvedMapping, false);
            }
            assertProvisionalMappingNotAlreadyOccupied(resolvedMapping);
        }

        if (allocatedMappingId != null) {
            schedule.setMappingId(allocatedMappingId);
        }
        schedule.setReplacementForScheduleId(replacementForScheduleId);
        Schedule savedSchedule = scheduleRepository.save(schedule);

        if (!effectiveTentative) {
            useSessionForMapping(consultantId, clientId, savedSchedule);
            notifyScheduleCreated(savedSchedule);
        } else {
            // 2026-06-04 사용자 정책: 가예약(TENTATIVE_PENDING_PAYMENT)도 등록 즉시 안내 발송.
            // 현장/당일카드결제 예약이 등록 시점에 SMS 안내를 받지 못하는 누락을 해소한다.
            // 채널 정책(알림톡 OFF)·CANCELLED 가드는 notifyScheduleCreated → dispatchImmediateReservationNotification 에서 처리.
            notifyTentativeScheduleCreated(savedSchedule);
        }
        recordClientScheduleCreated(savedSchedule, effectiveTentative);

        log.info("✅ 상담사 스케줄 생성 완료: ID {}, mappingId={}", savedSchedule.getId(), savedSchedule.getMappingId());
        return savedSchedule;
    }

    /**
     * 옵션 B SAME_DAY_CARD 자동 강제 분기 — 프론트가 {@code tentativeBeforeDeposit} 플래그 누락 시 fallback.
     * 매핑이 PENDING_PAYMENT + paymentTiming=SAME_DAY_CARD 인 경우 가예약 분기로 자동 진입한다.
     * 비-SAME_DAY_CARD PENDING_PAYMENT (= ADVANCE 입금 대기) 는 강제 분기하지 않으며 기존 가드로 차단된다.
     *
     * <p>동일 상담사·내담자 쌍에 remaining≥1 인 ACTIVE 매핑이 있으면 자동 강제 진입을 하지 않는다.
     * (박혜선 케이스: ACTIVE 잔여가 있는데 PENDING 단회기 SAME_DAY_CARD 로 가예약이 붙는 재발 방지).
     * 관리자가 미결제 당일결제 카드를 명시하면 ACTIVE 잔여가 있어도 가예약으로 두고 다른 매핑에서 차감하지 않는다.</p>
     *
     * @param consultantId 상담사 사용자 ID
     * @param clientId 내담자 사용자 ID
     * @param date 상담일 (월 정액은 이용 기간이 맞는 매핑만 본다)
     * @param requestedTentative 요청 페이로드의 {@code tentativeBeforeDeposit} 값
     * @param bookingMappingId 관리자가 고른 매핑 ID (없으면 null)
     * @return 실제 적용할 가예약 여부
     */
    private boolean resolveEffectiveTentativeBeforeDeposit(Long consultantId, Long clientId, LocalDate date,
            boolean requestedTentative, Long bookingMappingId) {
        if (requestedTentative) {
            return true;
        }
        if (isExplicitUnpaidSameDayCardMapping(bookingMappingId)) {
            log.info("⚙️ 명시 SAME_DAY_CARD pending — 가예약 유지: mappingId={}, 상담사 {}, 내담자 {}",
                    bookingMappingId, consultantId, clientId);
            return true;
        }
        if (hasActiveMappingWithRemainingSessions(consultantId, clientId, date)) {
            log.info("⚙️ ACTIVE 잔여 회기 존재 — SAME_DAY_CARD 자동 가예약 강제 분기 생략: 상담사 {}, 내담자 {}",
                    consultantId, clientId);
            return false;
        }
        if (hasPendingPaymentSameDayCardMapping(consultantId, clientId, date)) {
            log.info("⚙️ 옵션 B SAME_DAY_CARD 자동 가예약 분기 진입: 상담사 {}, 내담자 {} (요청 tentative=false)",
                    consultantId, clientId);
            return true;
        }
        return false;
    }

    /**
     * 관리자가 고른 매핑이 미결제 당일결제 카드인지.
     *
     * @param bookingMappingId 명시 매핑 ID
     * @return 미결제 SAME_DAY_CARD 이면 true
     */
    private boolean isExplicitUnpaidSameDayCardMapping(Long bookingMappingId) {
        if (bookingMappingId == null) {
            return false;
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, bookingMappingId)
                .orElse(null);
        if (mapping == null) {
            return false;
        }
        return mapping.getStatus() == MappingStatus.PENDING_PAYMENT && isSameDayCardPaymentTiming(mapping);
    }

    /**
     * 상담사 스케줄 생성
     * 표준화 2025-12-06: branchCode 파라미터는 레거시 호환용으로 유지되지만 사용하지 않음
     */
    @Override
    public Schedule createConsultantSchedule(Long consultantId, Long clientId, LocalDate date,
            LocalTime startTime, LocalTime endTime, String title, String description, String consultationType,
            String branchCode, boolean tentativeBeforeDeposit, Long bookingMappingId) {
        // 표준화 2025-12-06: branchCode 무시
        if (branchCode != null) {
            log.warn("⚠️ Deprecated 파라미터: branchCode는 더 이상 사용하지 않음. branchCode={}", branchCode);
        }
        String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        requireCreateStartNotInPast(date, startTime);
        if (tentativeBeforeDeposit && hasInstitutionLinkMappingForPair(consultantId, clientId)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_INSTITUTION_LINK_NOT_PROVISIONAL);
        }
        boolean effectiveTentative = resolveEffectiveTentativeBeforeDeposit(consultantId, clientId, date,
                tentativeBeforeDeposit, bookingMappingId);
        log.info("📅 상담사 스케줄 생성 (상담유형 포함): 상담사 {}, 내담자 {}, 날짜 {}, 상담유형 {}, tenantId={}, 가예약={} (요청={})",
                consultantId, clientId, date, consultationType, tenantId, effectiveTentative, tentativeBeforeDeposit);

        rejectIfTimeSlotOccupied(
                hasTimeConflict(consultantId, date, startTime, endTime, null),
                ScheduleServiceUserFacingMessages.MSG_TIME_SLOT_ALREADY_OCCUPIED);

        Long allocatedMappingId = null;
        Long replacementForScheduleId = null;
        if (effectiveTentative) {
            assertTentativeMappingPresent(consultantId, clientId, date);
        } else {
            allocatedMappingId = resolveBookingMappingIdForCreate(
                    bookingMappingId, consultantId, clientId, date);
            if (allocatedMappingId == null) {
                assertBookableMappingWithRemainingSessions(consultantId, clientId, date);
            }
            replacementForScheduleId = requireMonthlySubscriptionSessionAvailable(
                    allocatedMappingId, consultantId, clientId, date);
        }

        Schedule schedule = new Schedule();
        schedule.setConsultantId(consultantId);
        schedule.setClientId(clientId);
        schedule.setDate(date);
        schedule.setStartTime(startTime);
        schedule.setEndTime(endTime);
        schedule.setTitle(title);
        schedule.setDescription(description);
        schedule.setScheduleType("CONSULTATION");
        schedule.setStatus(effectiveTentative ? ScheduleStatus.TENTATIVE_PENDING_PAYMENT : ScheduleStatus.BOOKED);
        schedule.setConsultationType(consultationType);
        schedule.setBranchCode(null);

        schedule.setTenantId(tenantId);
        schedule.setIsDeleted(false);

        // 옵션 B v2.0 결함 B fix: 가예약 분기 진입 시 mapping_id 명시적 wiring (프론트 캘린더 점선 분기 의존).
        // 비-가예약 분기는 useSessionForMapping → persistSessionSequenceBeforeDeduction 이 setMappingId 책임.
        // 제품 정책: SAME_DAY_CARD/가예약은 사용한 일정을 모아 월말 결제하므로 점유 일정 유무로 추가 등록을 막지 않음.
        // 동일 슬롯 충돌은 hasTimeConflict 가드가 유지한다.
        if (effectiveTentative) {
            ConsultantClientMapping resolvedMapping = resolveTentativeMappingForCreate(
                    bookingMappingId, consultantId, clientId, date);
            if (resolvedMapping != null) {
                replacementForScheduleId = MonthlySubscriptionBookingGuard.requireBookable(
                        mappingRepository, scheduleRepository,
                        TenantContextHolder.getRequiredTenantId(), resolvedMapping, date, null);
                schedule.setMappingId(resolvedMapping.getId());
                applyProvisionalSessionSequenceWithoutDeduction(schedule, resolvedMapping, false);
            }
            assertProvisionalMappingNotAlreadyOccupied(resolvedMapping);
        }

        log.info("📅 스케줄 엔티티 생성: tenantId={}, isDeleted={}, consultantId={}, clientId={}, date={}, mappingId={}",
                tenantId, schedule.getIsDeleted(), consultantId, clientId, date, schedule.getMappingId());

        if (allocatedMappingId != null) {
            schedule.setMappingId(allocatedMappingId);
        }
        schedule.setReplacementForScheduleId(replacementForScheduleId);
        Schedule savedSchedule = scheduleRepository.save(schedule);

        log.info("✅ 스케줄 저장 완료: id={}, tenantId={}, isDeleted={}, mappingId={}",
                savedSchedule.getId(), savedSchedule.getTenantId(), savedSchedule.getIsDeleted(),
                savedSchedule.getMappingId());

        if (!effectiveTentative) {
            useSessionForMapping(consultantId, clientId, savedSchedule);
            log.info("✅ 회기 사용 처리 완료: consultantId={}, clientId={}", consultantId, clientId);
            notifyScheduleCreated(savedSchedule);
        } else {
            // 2026-06-04 사용자 정책: 가예약(TENTATIVE_PENDING_PAYMENT)도 등록 즉시 SMS 안내 발송.
            notifyTentativeScheduleCreated(savedSchedule);
        }
        recordClientScheduleCreated(savedSchedule, effectiveTentative);

        log.info("✅ 상담사 스케줄 생성 완료 (상담유형 포함): ID {}, 상담유형: {}, mappingId={}",
                savedSchedule.getId(), consultationType, savedSchedule.getMappingId());
        return savedSchedule;
    }

    @Override
    public Schedule createConsultantScheduleWithType(Long consultantId, Long clientId, LocalDate date, 
                                                  LocalTime startTime, ConsultationType consultationType, 
                                                  String title, String description) {
        log.info("📅 상담사 스케줄 생성 (유형 기반): 상담사 {}, 내담자 {}, 날짜 {}, 유형 {}", 
                consultantId, clientId, date, consultationType.getDisplayName());
        requireCreateStartNotInPast(date, startTime);
        
        Long allocatedMappingId = resolveAllocatedBookingMappingId(consultantId, clientId, date);
        if (allocatedMappingId == null) {
            assertBookableMappingWithRemainingSessions(consultantId, clientId, date);
        }
        
        rejectIfTimeSlotOccupied(
                hasTimeConflictWithType(consultantId, date, startTime, consultationType, null),
                ScheduleServiceUserFacingMessages.MSG_TIME_SLOT_CONFLICT_OR_TOO_CLOSE);
        Long replacementForScheduleId = requireMonthlySubscriptionSessionAvailable(
                allocatedMappingId, consultantId, clientId, date);
        
        LocalTime endTime = calculateEndTime(startTime, consultationType);
        
        Schedule schedule = new Schedule();
        schedule.setConsultantId(consultantId);
        schedule.setClientId(clientId);
        schedule.setDate(date);
        schedule.setStartTime(startTime);
        schedule.setEndTime(endTime);
        schedule.setTitle(title);
        schedule.setDescription(description);
        schedule.setScheduleType("CONSULTATION");
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setNotes("상담 유형: " + consultationType.getDisplayName() + " (" + consultationType.getDefaultDurationMinutes() + "분)");
        
        if (allocatedMappingId != null) {
            schedule.setMappingId(allocatedMappingId);
        }
        schedule.setReplacementForScheduleId(replacementForScheduleId);
        Schedule savedSchedule = scheduleRepository.save(schedule);
        
        useSessionForMapping(consultantId, clientId, savedSchedule);
        notifyScheduleCreated(savedSchedule);
        recordClientScheduleCreated(savedSchedule, false);

        log.info("✅ 상담사 스케줄 생성 완료 (유형 기반): ID {}, 상담 유형: {}, 시간: {} - {}", 
                savedSchedule.getId(), consultationType.getDisplayName(), startTime, endTime);
        return savedSchedule;
    }

    /**
     * 입금 확인 후 가예약 일정 확정 및 지정 매핑에 대한 회기 차감·동기화.
     * {@link #useSessionForMapping}은 ACTIVE 매핑만 조회하므로, 입금 직후 {@code DEPOSIT_PENDING}인 매핑은
     * 본 메서드의 {@link #useSessionForSpecificMapping}으로 동일한 차감·동기화 경로를 탄다.
     *
     * <p>동일 상담사·내담자 쌍의 다른 매핑에 붙은 가예약은 끌어오지 않는다.
     * 입금 확정 대상 {@code mapping.id} 에 연결된 가예약만 날짜·시각 순으로 확정한다.</p>
     */
    @Override
    public void finalizeTentativeSchedulesAfterDepositConfirmed(ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getId() == null) {
            return;
        }
        if (mapping.getConsultant() == null || mapping.getClient() == null) {
            log.warn("finalizeTentativeSchedulesAfterDepositConfirmed: consultant/client 없음, mappingId={}",
                    mapping.getId());
            return;
        }
        String tenantId = mapping.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = TenantContextHolder.getRequiredTenantId();
        }
        Long consultantUserId = mapping.getConsultant().getId();
        Long clientUserId = mapping.getClient().getId();
        // 해당 배정(mappingId)에 붙은 가예약만 확정 — 쌍 단위 조회는 다른 매핑 가예약을 끌어올 수 있음.
        List<Schedule> tentativesRaw = scheduleRepository.findByTenantIdAndMappingIdAndStatusIn(
                tenantId, mapping.getId(), List.of(ScheduleStatus.TENTATIVE_PENDING_PAYMENT));
        if (tentativesRaw == null || tentativesRaw.isEmpty()) {
            log.debug("finalizeTentativeSchedulesAfterDepositConfirmed: 가예약 일정 없음, mappingId={}",
                    mapping.getId());
        } else {
            // immutable list 방어: production 에서는 보통 ArrayList 지만 List.of 가 전달될 수 있어 복사.
            List<Schedule> tentatives = new ArrayList<>(tentativesRaw);
            tentatives.sort(Comparator.comparing(Schedule::getDate).thenComparing(Schedule::getStartTime));
            log.info("finalizeTentativeSchedulesAfterDepositConfirmed: 가예약 {}건 확정 처리, mappingId={}",
                    tentatives.size(), mapping.getId());
            for (Schedule schedule : tentatives) {
                ScheduleStatus previousStatus = schedule.getStatus();
                schedule.setStatus(ScheduleStatus.BOOKED);
                Schedule booked = scheduleRepository.save(schedule);
                useSessionForSpecificMapping(tenantId, mapping.getId(), consultantUserId, clientUserId, booked);
                recordClientTempReservationConfirmed(booked,
                        previousStatus != null ? previousStatus.name() : null);
                notifyTentativeScheduleBookedAfterDeposit(booked, tenantId);
            }
        }

        // 패치 7.1: 결제 확정 *이전*에 이미 BOOKED/CONFIRMED/IN_PROGRESS/COMPLETED 로 전환된
        // session_sequence IS NULL 인 일정도 보정 차감 (mapping#93 운영 사례 대응).
        // 멱등성: session_sequence IS NULL 가드. COMPLETED 일정은 status 유지·매핑/회차만 채움.
        recoverMissedSessionDeductionsInternal(tenantId, mapping.getId(), consultantUserId, clientUserId);

        // SAME_DAY 등: 이미 sessionSequence 가 부여된(라벨만) BOOKED/COMPLETED 는 IS NULL 보정에
        // 잡히지 않으므로, 입금 후 remaining 이 채워진 뒤 라벨 일정에 대해 잔여만 차감한다.
        deductRemainingForAlreadyLabeledSchedulesAfterDeposit(
                tenantId, mapping.getId(), consultantUserId, clientUserId);
    }

    /**
     * 입금 확정 후 이미 회차만 부여된(sessionSequence NOT NULL) 일정에 remaining을 차감한다.
     *
     * <p>SAME_DAY_CARD 가예약에서 회차만 선부여된 COMPLETED/BOOKED 등은
     * {@link #recoverMissedSessionDeductionsInternal}({@code sessionSequence IS NULL})에
     * 잡히지 않는다. 기존 {@link #deductRemainingForLabeledScheduleIfStillUnpaid} 를 재사용해
     * {@code usedSessions &gt;= sessionSequence} 이면 멱등 skip.</p>
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param consultantUserId 상담사 사용자 ID
     * @param clientUserId 내담자 사용자 ID
     * @return 차감 시도(또는 idempotent skip 포함 후보) 건수
     */
    private int deductRemainingForAlreadyLabeledSchedulesAfterDeposit(String tenantId, Long mappingId,
            Long consultantUserId, Long clientUserId) {
        List<Schedule> queried = scheduleRepository
                .findByTenantIdAndConsultantIdAndClientIdAndSessionSequenceIsNotNullAndStatusInAndIsDeletedFalse(
                        tenantId, consultantUserId, clientUserId,
                        List.of(ScheduleStatus.BOOKED, ScheduleStatus.CONFIRMED,
                                ScheduleStatus.IN_PROGRESS, ScheduleStatus.COMPLETED));
        if (queried == null || queried.isEmpty()) {
            return 0;
        }
        ConsultantClientMapping paidMapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElse(null);
        List<Schedule> labeled = new ArrayList<>(queried);
        labeled.sort(Comparator.comparing(Schedule::getDate).thenComparing(Schedule::getStartTime));
        int processed = 0;
        for (Schedule schedule : labeled) {
            // 다른 매핑에 묶인 라벨 일정은 건너뛴다 (동일 consultant+client 다중 매핑 방어).
            if (schedule.getMappingId() != null && !schedule.getMappingId().equals(mappingId)) {
                continue;
            }
            if (isOutsideMonthlyPeriod(paidMapping, schedule)) {
                continue;
            }
            try {
                deductRemainingForLabeledScheduleIfStillUnpaid(
                        tenantId, mappingId, consultantUserId, clientUserId, schedule);
                processed++;
            } catch (RuntimeException ex) {
                log.warn("labeled schedule remaining deduct skipped: scheduleId={}, mappingId={}, reason={}",
                        schedule.getId(), mappingId, ex.getMessage());
            }
        }
        log.info("labeled schedule remaining deduct summary: mappingId={}, candidates={}, processed={}",
                mappingId, labeled.size(), processed);
        return processed;
    }

    /**
     * 매핑이 월 정액이고, 이 매핑에 직접 묶이지 않은 일정의 상담일이 이용 기간 밖인지.
     * 다음 기간을 입금 확인할 때 이전 기간 일정이 새 회기를 쓰지 않게 한다.
     *
     * @param mapping 매핑 (null 허용)
     * @param schedule 일정
     * @return 차감 대상에서 빼야 하면 true
     */
    private static boolean isOutsideMonthlyPeriod(ConsultantClientMapping mapping, Schedule schedule) {
        return mapping != null
                && !Objects.equals(mapping.getId(), schedule.getMappingId())
                && !MonthlySubscriptionMappingResolver.isUsableOn(mapping, schedule.getDate());
    }

    @Override
    public int recoverMissedSessionDeductionsForMapping(ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getId() == null) {
            return 0;
        }
        if (mapping.getConsultant() == null || mapping.getClient() == null) {
            log.warn("session deduction recovery: consultant/client 없음, mappingId={}", mapping.getId());
            return 0;
        }
        String tenantId = mapping.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = TenantContextHolder.getRequiredTenantId();
        }
        return recoverMissedSessionDeductionsInternal(tenantId, mapping.getId(),
                mapping.getConsultant().getId(), mapping.getClient().getId());
    }

    /**
     * 패치 7.1 본문: 보정 차감 루프. {@link #finalizeTentativeSchedulesAfterDepositConfirmed} 와
     * {@link #recoverMissedSessionDeductionsForMapping}(어드민 단건 트리거) 공통 사용.
     *
     * @return 보정된(차감 성공) 일정 수
     */
    private int recoverMissedSessionDeductionsInternal(String tenantId, Long mappingId,
            Long consultantUserId, Long clientUserId) {
        List<Schedule> queried = scheduleRepository
                .findByTenantIdAndConsultantIdAndClientIdAndSessionSequenceIsNullAndStatusInAndIsDeletedFalse(
                        tenantId, consultantUserId, clientUserId,
                        List.of(ScheduleStatus.BOOKED, ScheduleStatus.CONFIRMED,
                                ScheduleStatus.IN_PROGRESS, ScheduleStatus.COMPLETED,
                                ScheduleStatus.TENTATIVE_PENDING_PAYMENT));
        if (queried.isEmpty()) {
            return 0;
        }
        // immutable list 방어: production 에서는 보통 ArrayList 지만 List.of 가 전달될 수 있어 복사.
        List<Schedule> missed = new ArrayList<>(queried);
        missed.sort(Comparator.comparing(Schedule::getDate).thenComparing(Schedule::getStartTime));
        int recovered = 0;
        for (Schedule s : missed) {
            try {
                ConsultantClientMapping mappingForAssign = mappingRepository
                        .findByTenantIdAndId(tenantId, mappingId)
                        .orElse(null);
                if (isOutsideMonthlyPeriod(mappingForAssign, s)) {
                    continue;
                }
                if (applyProvisionalSessionSequenceWithoutDeduction(s, mappingForAssign, true)) {
                    recovered++;
                    log.info("session deduction recovery: scheduleId={}, mappingId={}, "
                                    + "provisional_sequence_only=true",
                            s.getId(), mappingId);
                    continue;
                }
                useSessionForSpecificMapping(tenantId, mappingId, consultantUserId, clientUserId, s);
                recovered++;
                log.info("session deduction recovery: scheduleId={}, mappingId={}, manual_recovery=patch7.1",
                        s.getId(), mappingId);
            } catch (IllegalStateException ex) {
                log.warn("session deduction recovery skipped: scheduleId={}, mappingId={}, reason={}",
                        s.getId(), mappingId, ex.getMessage());
                // 회기 부족·매핑 status 가드 등 → 배치 잡이 다음 사이클에 alert 로그
            } catch (RuntimeException ex) {
                log.error("session deduction recovery error: scheduleId={}, mappingId={}, reason={}",
                        s.getId(), mappingId, ex.getMessage(), ex);
            }
        }
        log.info("session deduction recovery summary: mappingId={}, candidates={}, recovered={}",
                mappingId, missed.size(), recovered);
        return recovered;
    }

    /**
     * 가예약 입금 확정 후 BOOKED 전환 시 예약 확정 알림·푸시(멱등·본 트랜잭션 비차단).
     */
    private void notifyTentativeScheduleBookedAfterDeposit(Schedule schedule, String tenantId) {
        if (schedule == null || schedule.getClientId() == null) {
            return;
        }
        // 입금 확정이 일정 시작 이후면 확정 SMS·첫 상담 안내·예약 확정 푸시 모두 생략(서버 시계 기준).
        boolean startAlreadyPassed = hasScheduleStartPassed(schedule);
        if (startAlreadyPassed) {
            log.info("가예약 입금 확정 안내 skip(일정 시작 경과): tenantId={}, scheduleId={}",
                    tenantId, schedule.getId());
        } else {
            try {
                // 가예약 자동 확정 흐름은 입금 확인 이벤트 처리(actor=어드민/시스템)에서 트리거되므로
                // 내담자 본인이 actor인 경우는 없다. actorUserId는 현재 SecurityContext 기준으로 전달.
                mobilePushDispatchService.dispatchBookingConfirmed(
                        tenantId, schedule, SessionUtils.getCurrentUserId());
            } catch (Exception ex) {
                log.warn("가예약 확정 푸시 실패: scheduleId={}", schedule.getId(), ex);
            }
        }
        String previousTenant = TenantContextHolder.getTenantId();
        try {
            if (tenantId != null && !tenantId.isBlank()) {
                TenantContextHolder.setTenantId(tenantId);
            }
            if (!startAlreadyPassed) {
                tryDispatchScheduleConfirmedExternalNotification(schedule);
            }
        } catch (Exception ex) {
            log.warn("가예약 확정 외부 알림 실패: scheduleId={}", schedule.getId(), ex);
        } finally {
            if (previousTenant != null && !previousTenant.isBlank()) {
                TenantContextHolder.setTenantId(previousTenant);
            } else {
                TenantContextHolder.clear();
            }
        }
        try {
            notifyScheduleCreated(schedule, false, !startAlreadyPassed);
        } catch (Exception ex) {
            log.warn("가예약 확정 인앱 알림 실패: scheduleId={}", schedule.getId(), ex);
        }
    }

    /**
     * 일정 등록(BOOKED) 시 내담자·상담사 인앱 메시지 및 내담자 예약 확정 푸시.
     * {@link #createSchedule(Schedule)}·{@link #createConsultantSchedule} 공통.
     */
    private void notifyScheduleCreated(Schedule schedule) {
        notifyScheduleCreated(schedule, true);
    }

    private void notifyScheduleCreated(Schedule schedule, boolean includeMobilePush) {
        notifyScheduleCreated(schedule, includeMobilePush, true);
    }

    private void notifyScheduleCreated(Schedule schedule, boolean includeMobilePush,
            boolean includeInitialGuide) {
        scheduleCreatedNotificationHelper.notifyScheduleCreated(schedule, includeMobilePush);
        dispatchImmediateReservationNotification(schedule);
        if (includeInitialGuide) {
            dispatchInitialGuideNotification(schedule);
        }
    }

    /**
     * 일정 시작 시각(date + startTime)이 서버 시계 기준으로 이미 지났는지.
     * 일자가 없으면 판정하지 않고 {@code false}.
     *
     * @param schedule 일정
     * @return 시작 시각이 지났으면 {@code true}
     */
    private boolean hasScheduleStartPassed(Schedule schedule) {
        return schedule != null && schedule.getDate() != null && !isBeforeSessionStart(schedule);
    }

    /**
     * 가예약(TENTATIVE_PENDING_PAYMENT) 등록 직후 즉시 SMS 안내 발송 분기.
     *
     * <p>2026-06-04 사용자 정책: "현장결제도 예약이 취소된 게 아니면 문자 발송." TENTATIVE 분기는
     * 회기 차감 전이므로 인앱/푸시 알림(NotificationServiceImpl 경로) 은 호출하지 않고, 외부 채널
     * (SMS) 만 {@link BatchNotificationDispatchService} 를 통해 멱등 발송한다. CANCELLED 상태는
     * {@link #dispatchImmediateReservationNotification} 내부 가드에서 차단된다.
     *
     * @param schedule 신규 저장된 TENTATIVE_PENDING_PAYMENT 일정
     */
    private void notifyTentativeScheduleCreated(Schedule schedule) {
        dispatchImmediateReservationNotification(schedule);
    }

    /**
     * 스케줄 등록 직후 첫 상담 안내({@code INITIAL_GUIDE_*}) 발송 분기.
     *
     * <p>트랙 C (NOTIFICATION_BATCH_MESSAGE_DESIGN §12):
     * <ul>
     *   <li>호출자는 첫 상담 여부를 검증하지 않고 무조건 위임 — 첫 상담 판정은
     *       {@link BatchNotificationDispatchService#dispatchInitialGuide(Long)} 내부에서
     *       client 누적 스케줄 카운트(=1) 로 수행한다.</li>
     *   <li>온/오프라인 분기는 {@link Schedule#getConsultationMethod()} (=ONLINE) 로 결정.</li>
     *   <li>예외/실패는 전체 스케줄 등록 흐름을 막지 않도록 swallow.</li>
     * </ul>
     *
     * @param schedule 신규/입금확정 직후 BOOKED 일정
     */
    private void dispatchInitialGuideNotification(Schedule schedule) {
        try {
            if (schedule == null || schedule.getId() == null
                || schedule.getClientId() == null || schedule.getConsultantId() == null) {
                return;
            }
            ScheduleStatus status = schedule.getStatus();
            if (status != ScheduleStatus.BOOKED && status != ScheduleStatus.CONFIRMED) {
                return;
            }
            batchNotificationDispatchService.dispatchInitialGuide(schedule.getId());
        } catch (Exception e) {
            log.warn("INITIAL_GUIDE 발송 분기 실패(무시): scheduleId={}, error={}",
                schedule != null ? schedule.getId() : null, e.getMessage());
        }
    }

    /**
     * 스케줄 등록 직후 D-2/D-1/D-0 즉시 SMS 발송 분기.
     *
     * <p>2026-06-04 사용자 정책: "스케줄에 등록된 상태면 발송이 되어야 해. D-2, D-1, 당일은 스케줄에
     * 등록이 되면 바로 발송. 알림톡은 사용 안 함, 현장결제도 예약이 취소된 게 아니면 문자 발송."
     * 매트릭스:
     * <ul>
     *   <li>BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT 단발성({@code totalSessions == 1}) →
     *       {@code RESERVATION_IMMEDIATE_SINGLE} (등록일/잔여 회기 무관). D-2/D-1/D-0 09:00 배치도
     *       별도 대상이며 멱등 키로 중복 차단.</li>
     *   <li>BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT 다회기 + D-2 →
     *       {@code RESERVATION_REMINDER_D2} (09:00 D-2 배치와 멱등 키 공유 → 중복 차단).</li>
     *   <li>BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT 다회기 + D-1/D-0 →
     *       {@code RESERVATION_IMMEDIATE_LATE} (예약 임박 본문).</li>
     *   <li>다회기 + D-3 이상 → 즉시 발송 없음. D-2/D-1/D-0 09:00 배치
     *       ({@link com.coresolution.consultation.scheduler.ReservationReminderScheduler}) 가 처리.</li>
     *   <li>CANCELLED → 발송 안 함 (status 가드).</li>
     * </ul>
     *
     * <p>채널 정책: {@code notification.batch.alimtalk-enabled=false} 영구화로 알림톡 매핑 lookup 자체가
     * skip 되며, SMS-only 폴백 경로(F1)로 발송된다.
     *
     * <p>활성 트랜잭션이 있으면 {@code afterCommit} 이후 실행한다. 커밋 전 조회 시
     * {@code TARGET_NOT_FOUND} silent skip 이 재발하지 않도록 한다. 트랜잭션이 없으면 즉시 동기 실행.
     *
     * <p>업무시간(기본 09:00~18:00 Asia/Seoul) 밖이면
     * {@link ImmediateReservationSmsDeferralService} 로 지연 enqueue 하고 즉시 발송하지 않는다.
     * 등록 시점 템플릿 코드를 pending 에 보존한다(발송 시각 재계산 방지).
     *
     * <p>발송 자체는 {@link BatchNotificationDispatchService} 가 멱등 로그로 중복을 차단하므로,
     * 본 메서드는 사전 분기만 담당한다. 매핑 lookup 실패·기타 예외는 전체 흐름을 막지 않도록 swallow.
     *
     * @param schedule 신규/입금확정 직후 BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT 일정
     */
    private void dispatchImmediateReservationNotification(Schedule schedule) {
        if (schedule == null || schedule.getId() == null) {
            return;
        }
        final Schedule scheduleAfterCommit = schedule;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executeImmediateReservationNotification(scheduleAfterCommit);
                }
            });
            return;
        }
        executeImmediateReservationNotification(schedule);
    }

    /**
     * 즉시 예약 SMS 템플릿 판정용 매핑. 일정의 {@code mappingId} 가 있으면 그 매핑(테넌트 범위)만 사용하고,
     * 없는 일정에 한해 상담사·내담자 쌍의 최신 매핑으로 폴백한다. mappingId 가 있는데 매핑이 없으면
     * 추측하지 않고 비어 있는 결과를 돌려준다.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 일정
     * @param status   일정 상태
     * @return 템플릿 판정에 쓸 매핑
     */
    private Optional<ConsultantClientMapping> resolveMappingForImmediateReservationSms(
            String tenantId, Schedule schedule, ScheduleStatus status) {
        if (schedule.getMappingId() != null) {
            Optional<ConsultantClientMapping> byMappingId =
                mappingRepository.findByTenantIdAndId(tenantId, schedule.getMappingId());
            return byMappingId != null ? byMappingId : Optional.empty();
        }
        // SMS 전용 lookup: PENDING_PAYMENT(SAME_DAY 현장결제) 포함. 회기 차감용 ACTIVE-only 와 분리.
        List<ConsultantClientMapping> mappingCandidates = mappingRepository
            .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                tenantId, schedule.getConsultantId(), schedule.getClientId());
        boolean preferPendingPayment = status == ScheduleStatus.TENTATIVE_PENDING_PAYMENT;
        return ScheduleMappingContextResolver
            .selectLatestMappingForReservationSms(mappingCandidates, preferPendingPayment);
    }

    /**
     * 즉시 예약 안내 SMS 실제 디스패치 (afterCommit 또는 비트랜잭션 동기 경로).
     *
     * @param schedule BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT 일정
     */
    private void executeImmediateReservationNotification(Schedule schedule) {
        try {
            if (schedule == null || schedule.getId() == null
                || schedule.getClientId() == null || schedule.getConsultantId() == null
                || schedule.getDate() == null) {
                return;
            }
            ScheduleStatus status = schedule.getStatus();
            if (status != ScheduleStatus.BOOKED
                && status != ScheduleStatus.CONFIRMED
                && status != ScheduleStatus.TENTATIVE_PENDING_PAYMENT) {
                // CANCELLED/COMPLETED/IN_PROGRESS 등은 즉시 발송 대상 아님.
                return;
            }
            // 세션 시작 이후(시작 시각 포함)에는 SINGLE/LATE/D2 즉시 SMS 미발송.
            if (hasScheduleStartPassed(schedule)) {
                log.info("즉시 예약 SMS skip(일정 시작 경과): scheduleId={}, date={}, startTime={}",
                        schedule.getId(), schedule.getDate(), schedule.getStartTime());
                return;
            }
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId == null || tenantId.isBlank()) {
                tenantId = schedule.getTenantId();
            }
            if (tenantId == null || tenantId.isBlank()) {
                log.debug("즉시 발송 분기 skip — tenant context 없음: scheduleId={}", schedule.getId());
                return;
            }

            Optional<ConsultantClientMapping> opt =
                resolveMappingForImmediateReservationSms(tenantId, schedule, status);
            if (opt.isEmpty()) {
                log.debug("즉시 발송 분기 skip — 매핑 없음: scheduleId={}", schedule.getId());
                return;
            }
            ConsultantClientMapping mapping = opt.get();
            Integer total = mapping.getTotalSessions();

            long daysUntil = ChronoUnit.DAYS.between(sessionStartLocalDate(), schedule.getDate());

            String templateCode = null;
            if (total != null && total == 1) {
                // 단발성 결제 — 등록 시점·D-N 무관 즉시 안내(기존 동작 유지).
                templateCode = BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_SINGLE;
            } else if (daysUntil == 2L) {
                // D-2 — 09:00 배치와 동일 본문/멱등 키(target_id=scheduleId) → 09:00 배치 중복 자동 차단.
                templateCode = BatchNotificationTemplateCodes.RESERVATION_REMINDER_D2;
            } else if (daysUntil < 2L) {
                // D-1/D-0 — 예약 임박 안내 본문.
                templateCode = BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_LATE;
            }
            // 그 외 (다회기 + D-3 이상) → 09:00 D-2/D-1/D-0 배치(ReservationReminderScheduler) 가 처리.
            if (templateCode == null) {
                return;
            }

            // 업무시간 외 → 지연 enqueue (심야/새벽 문자 방지). InjectMocks 단위테스트 null-safe.
            if (immediateReservationSmsDeferralService != null) {
                Optional<LocalDateTime> deferredFireAt =
                    immediateReservationSmsDeferralService.resolveDeferredFireAt();
                if (deferredFireAt.isPresent()) {
                    immediateReservationSmsDeferralService.enqueue(
                        tenantId, schedule.getId(), templateCode, deferredFireAt.get());
                    log.info(
                        "즉시 SMS 업무시간 외 지연 enqueue: scheduleId={}, templateCode={}, fireAt={}",
                        schedule.getId(), templateCode, deferredFireAt.get());
                    return;
                }
            }

            if (BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_SINGLE.equals(templateCode)) {
                batchNotificationDispatchService
                    .dispatchReservationImmediateSingle(schedule.getId());
            } else if (BatchNotificationTemplateCodes.RESERVATION_REMINDER_D2.equals(templateCode)) {
                batchNotificationDispatchService
                    .dispatchReservationReminderD2(schedule.getId());
            } else if (BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_LATE.equals(templateCode)) {
                batchNotificationDispatchService
                    .dispatchReservationImmediateLate(schedule.getId());
            }
        } catch (Exception e) {
            log.warn("즉시 발송 분기 실패(무시): scheduleId={}, error={}",
                schedule != null ? schedule.getId() : null, e.getMessage());
        }
    }

    /**
     * 일정이 COMPLETED 로 저장된 직후 회기 라이프사이클 알림(SESSION_ENDING_SOON / SESSION_RENEW_PROMPT)
     * 평가를 예약한다.
     *
     * <p>예약·가예약·회기 차감 경로에서는 호출하지 않는다. 활성 트랜잭션이 있으면
     * {@code afterCommit} 이후에 실행하여, 발송 직전 DB 재조회가 커밋된 COMPLETED 수를 읽게 한다.
     * 트랜잭션이 없으면 즉시 동기 실행. 실제 발송 여부는
     * {@link BatchNotificationDispatchService} 가 실측(총 회기 − COMPLETED 수)과 공통코드 임계값으로
     * 판정하며, 멱등 로그로 중복 발송을 차단한다.
     *
     * @param schedule COMPLETED 로 저장된 일정
     */
    @Override
    public void dispatchSessionLifecycleAfterCompletion(Schedule schedule) {
        if (schedule == null || schedule.getMappingId() == null) {
            return;
        }
        final Long mappingId = schedule.getMappingId();
        final String tenantId = resolveTenantIdForLifecycleNotification(schedule);
        if (tenantId == null) {
            log.debug("회기 라이프사이클 알림 skip — tenant context 없음: mappingId={}", mappingId);
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executeSessionLifecycleNotification(tenantId, mappingId);
                }
            });
            return;
        }
        executeSessionLifecycleNotification(tenantId, mappingId);
    }

    private String resolveTenantIdForLifecycleNotification(Schedule schedule) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = schedule.getTenantId();
        }
        return (tenantId == null || tenantId.isBlank()) ? null : tenantId;
    }

    /**
     * afterCommit 시점 실제 디스패치. 각 dispatch 메서드가 실측 가드를 수행하므로 여기서는 둘 다 호출한다.
     * ENDING_SOON / RENEW_PROMPT 는 각각 별도 try/catch — 한쪽 실패가 다른 쪽 평가를 막지 않는다.
     * 예외는 swallow (완료 처리 본 흐름을 막지 않음, PII 로그 금지).
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     */
    private void executeSessionLifecycleNotification(String tenantId, Long mappingId) {
        String previousTenantId = TenantContextHolder.peekTenantId();
        TenantContextHolder.setTenantId(tenantId);
        try {
            try {
                batchNotificationDispatchService.dispatchSessionEndingSoon(mappingId);
            } catch (Exception e) {
                log.warn("회기 종료 예고 알림 분기 실패(무시): tenantId={}, mappingId={}, error={}",
                    tenantId, mappingId, e.getClass().getSimpleName());
            }
            try {
                batchNotificationDispatchService.dispatchSessionRenewPrompt(mappingId);
            } catch (Exception e) {
                log.warn("회기 갱신 유도 알림 분기 실패(무시): tenantId={}, mappingId={}, error={}",
                    tenantId, mappingId, e.getClass().getSimpleName());
            }
        } finally {
            TenantContextHolder.setTenantIdOrClear(previousTenantId);
        }
    }

    /**
     * 지정 매핑 ID에 대해 회기 1회 사용 및 동기화 ({@link #useSessionForMapping} 내부와 동일 처리).
     * 입금 확인 직후 매핑이 DEPOSIT_PENDING인 경우에도 허용한다.
     *
     * <p>2026-06-05: 회기 차감 누락 보정 P1 — {@code SessionDeductionRecoveryBatch} 및 어드민
     * 트리거에서 호출 가능하도록 public + 인터페이스 노출.</p>
     */
    @Override
    public void useSessionForSpecificMapping(String tenantId, Long mappingId, Long consultantUserId,
            Long clientUserId, Schedule scheduleForSequence) {
        if (scheduleForSequence != null && scheduleForSequence.getSessionSequence() != null) {
            deductRemainingForLabeledScheduleIfStillUnpaid(
                    tenantId, mappingId, consultantUserId, clientUserId, scheduleForSequence);
            return;
        }
        log.debug("매핑 단건 회기 사용: mappingId={}, 상담사 {}, 내담자 {}", mappingId, consultantUserId, clientUserId);
        ConsultantClientMapping freshMapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new RuntimeException("매핑을 찾을 수 없습니다: " + mappingId));
        if (freshMapping.getConsultant() == null || freshMapping.getClient() == null) {
            throw new IllegalStateException("매핑에 상담사 또는 내담자가 없습니다: " + mappingId);
        }
        if (!freshMapping.getConsultant().getId().equals(consultantUserId)
                || !freshMapping.getClient().getId().equals(clientUserId)) {
            throw new IllegalStateException(
                    "일정의 상담사·내담자와 매핑이 일치하지 않습니다. mappingId=" + mappingId);
        }
        MappingStatus mappingStatus = freshMapping.getStatus();
        if (mappingStatus != MappingStatus.ACTIVE && mappingStatus != MappingStatus.DEPOSIT_PENDING) {
            throw new IllegalStateException(
                    "가예약 확정 시 회기 차감은 활성·입금대기 매핑에서만 가능합니다. mappingId="
                            + mappingId + ", status=" + mappingStatus);
        }
        requireLinkedToMonthlySubscription(tenantId, freshMapping, scheduleForSequence);
        if (PaymentTimingConstants.isInstitutionLink(freshMapping.getPaymentTiming())) {
            persistInstitutionLinkVisitSequence(scheduleForSequence, freshMapping);
            log.info("타기관 연계 방문 회차 저장(회기 차감 없음): mappingId={}, scheduleId={}",
                    mappingId, scheduleForSequence != null ? scheduleForSequence.getId() : null);
            return;
        }
        Integer remaining = freshMapping.getRemainingSessions();
        if (remaining == null || remaining <= 0) {
            throw new IllegalStateException(
                    "사용 가능한 회기가 없습니다. mappingId=" + mappingId + ", remaining=" + remaining);
        }
        log.info("매핑 회기 차감: mappingId={}, totalSessions={}, usedSessions={}, remainingSessions={}",
                freshMapping.getId(), freshMapping.getTotalSessions(),
                freshMapping.getUsedSessions(), freshMapping.getRemainingSessions());
        persistSessionSequenceBeforeDeduction(scheduleForSequence, freshMapping);
        // 옵션 B: SESSION_USED history 기록을 위해 차감 전 스냅샷 캡처
        Integer remBefore = freshMapping.getRemainingSessions();
        Integer usedBefore = freshMapping.getUsedSessions();
        String beforeStateJson = serializeSessionSnapshot(freshMapping);
        freshMapping.useSession();
        mappingRepository.save(freshMapping);
        sessionSyncService.syncAfterSessionUsage(mappingId, consultantUserId, clientUserId);
        log.info("회기 사용 후 동기화 완료: mappingId={}", mappingId);
        recordSessionUsedHistory(tenantId, freshMapping, beforeStateJson,
                scheduleForSequence != null ? scheduleForSequence.getId() : null);
        // client_event 는 mapping history warn-ignore 밖에서 실패 전파
        recordClientSessionDeducted(tenantId, clientUserId, mappingId,
                scheduleForSequence != null ? scheduleForSequence.getId() : null,
                remBefore, freshMapping.getRemainingSessions(),
                usedBefore, freshMapping.getUsedSessions(),
                beforeStateJson, serializeSessionSnapshot(freshMapping));
        try {
            Integer rem = freshMapping.getRemainingSessions();
            if (rem != null && rem > 0 && rem <= 2) {
                mobilePushDispatchService.dispatchSessionLow(tenantId, mappingId, clientUserId, rem);
            }
        } catch (Exception pushEx) {
            log.warn("회기 임박 푸시 실패: mappingId={}", mappingId, pushEx);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int reassignConsumingSchedulesOntoTargetAndDeduct(
            String tenantId, Long sourceMappingId, ConsultantClientMapping targetActive) {
        if (sourceMappingId == null || targetActive == null || targetActive.getId() == null) {
            return 0;
        }
        if (sourceMappingId.equals(targetActive.getId())) {
            return 0;
        }
        if (targetActive.getConsultant() == null || targetActive.getClient() == null
                || targetActive.getConsultant().getId() == null
                || targetActive.getClient().getId() == null) {
            log.warn("추가 패키지 일정 재귀속 skip: target consultant/client 없음. sourceMappingId={}, targetId={}",
                    sourceMappingId, targetActive.getId());
            return 0;
        }
        String resolvedTenantId = tenantId;
        if (resolvedTenantId == null || resolvedTenantId.isBlank()) {
            resolvedTenantId = targetActive.getTenantId();
        }
        if (resolvedTenantId == null || resolvedTenantId.isBlank()) {
            resolvedTenantId = TenantContextHolder.getTenantId();
        }
        if (resolvedTenantId == null || resolvedTenantId.isBlank()) {
            log.warn("추가 패키지 일정 재귀속 skip: tenantId 없음. sourceMappingId={}", sourceMappingId);
            return 0;
        }

        List<Schedule> queried = scheduleRepository.findByTenantIdAndMappingIdAndStatusIn(
                resolvedTenantId,
                sourceMappingId,
                ScheduleStatus.occupyingStatusesForConsultationScheduleHistory());
        if (queried == null || queried.isEmpty()) {
            return 0;
        }
        List<Schedule> schedules = new ArrayList<>(queried);
        schedules.sort(Comparator
                .comparing(Schedule::getDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Schedule::getStartTime, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Schedule::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        Long consultantId = targetActive.getConsultant().getId();
        Long clientId = targetActive.getClient().getId();
        int deducted = 0;
        for (Schedule schedule : schedules) {
            if (schedule == null) {
                continue;
            }
            if (schedule.getStatus() == ScheduleStatus.TENTATIVE_PENDING_PAYMENT) {
                ScheduleStatus previousStatus = schedule.getStatus();
                schedule.setStatus(ScheduleStatus.BOOKED);
                scheduleRepository.save(schedule);
                recordClientTempReservationConfirmed(schedule, previousStatus.name());
                notifyTentativeScheduleBookedAfterDeposit(schedule, resolvedTenantId);
            }
            if (!isConsultationScheduleForSessionDeduction(schedule)) {
                schedule.setMappingId(targetActive.getId());
                scheduleRepository.save(schedule);
                continue;
            }
            // 소스 행 회차는 차감 없이 붙은 라벨이다. 남겨 두면 타깃 used >= seq 가 차감을 건너뛴다.
            if (schedule.getSessionSequence() != null && sourceMappingId.equals(schedule.getMappingId())) {
                schedule.setSessionSequence(null);
                scheduleRepository.save(schedule);
            }
            useSessionForSpecificMapping(
                    resolvedTenantId, targetActive.getId(), consultantId, clientId, schedule);
            deducted++;
        }
        log.info("추가 패키지 일정 재귀속·차감: sourceMappingId={}, targetMappingId={}, deducted={}",
                sourceMappingId, targetActive.getId(), deducted);
        return deducted;
    }

    /**
     * 가예약에서 이미 회차만 부여된 일정이 결제 후 잔여가 채워지면, 회차 재부여 없이 remaining만 차감한다.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param consultantUserId 상담사 사용자 ID
     * @param clientUserId 내담자 사용자 ID
     * @param schedule 회차가 있는 일정
     */
    private void deductRemainingForLabeledScheduleIfStillUnpaid(String tenantId, Long mappingId,
            Long consultantUserId, Long clientUserId, Schedule schedule) {
        if (schedule == null || schedule.getSessionSequence() == null || mappingId == null) {
            return;
        }
        ConsultantClientMapping freshMapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElse(null);
        if (freshMapping == null) {
            return;
        }
        MappingStatus mappingStatus = freshMapping.getStatus();
        if (mappingStatus != MappingStatus.ACTIVE && mappingStatus != MappingStatus.DEPOSIT_PENDING) {
            log.debug("가예약 라벨 일정 잔여 차감 skip(매핑 상태): scheduleId={}, mappingId={}, status={}",
                    schedule.getId(), mappingId, mappingStatus);
            return;
        }
        requireLinkedToMonthlySubscription(tenantId, freshMapping, schedule);
        Integer remaining = freshMapping.getRemainingSessions();
        if (remaining == null || remaining <= 0) {
            return;
        }
        int used = freshMapping.getUsedSessions() != null ? freshMapping.getUsedSessions() : 0;
        if (used >= schedule.getSessionSequence()) {
            log.debug("회기 이미 차감됨(idempotent skip): scheduleId={}, mappingId={}, sequence={}, used={}",
                    schedule.getId(), mappingId, schedule.getSessionSequence(), used);
            return;
        }
        log.info("가예약 라벨 일정 잔여 차감: scheduleId={}, mappingId={}, sequence={}, used={}, remaining={}",
                schedule.getId(), mappingId, schedule.getSessionSequence(), used, remaining);
        Integer remBefore = freshMapping.getRemainingSessions();
        Integer usedBefore = freshMapping.getUsedSessions();
        String beforeStateJson = serializeSessionSnapshot(freshMapping);
        freshMapping.useSession();
        mappingRepository.save(freshMapping);
        sessionSyncService.syncAfterSessionUsage(mappingId, consultantUserId, clientUserId);
        recordSessionUsedHistory(tenantId, freshMapping, beforeStateJson, schedule.getId());
        recordClientSessionDeducted(tenantId, clientUserId, mappingId, schedule.getId(),
                remBefore, freshMapping.getRemainingSessions(),
                usedBefore, freshMapping.getUsedSessions(),
                beforeStateJson, serializeSessionSnapshot(freshMapping));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean assignProvisionalSessionSequenceWithoutDeduction(Schedule schedule) {
        if (schedule == null || schedule.getSessionSequence() != null) {
            return false;
        }
        if (!isConsultationScheduleForSessionDeduction(schedule)) {
            return false;
        }
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = schedule.getTenantId();
        }
        if (tenantId == null || tenantId.isBlank()) {
            log.warn("가예약 회차 부여 skip: tenantId 없음 scheduleId={}", schedule.getId());
            return false;
        }
        ConsultantClientMapping mapping = resolveMappingForProvisionalSequence(tenantId, schedule);
        return applyProvisionalSessionSequenceWithoutDeduction(schedule, mapping, true);
    }

    /**
     * 결제 대기 회기권 매핑 일정에 회기 차감 없이 sessionSequence를 부여한다.
     *
     * @param schedule 대상 일정
     * @param mapping 결제 대기 회기권 매핑
     * @param persist true이면 repository save
     * @return 새로 부여했으면 true
     */
    private boolean applyProvisionalSessionSequenceWithoutDeduction(Schedule schedule,
            ConsultantClientMapping mapping, boolean persist) {
        if (!canAssignProvisionalSessionSequence(schedule, mapping)) {
            return false;
        }
        if (schedule.getMappingId() == null && schedule.getId() != null) {
            String blockReason = linkToMonthlySubscription(
                    resolveTenantIdForLeftoverOccupyingExhaust(schedule), mapping, schedule);
            if (blockReason != null) {
                log.info("월 정액 가예약 회차 부여 skip: scheduleId={}, mappingId={}, reason={}",
                        schedule.getId(), mapping.getId(), blockReason);
                return false;
            }
        }
        Integer preview = computeNextProvisionalSessionSequence(schedule, mapping);
        if (preview == null) {
            return false;
        }
        Integer nextSequence = planOccupyingSessionSequences(mapping, schedule, true, false);
        if (nextSequence == null) {
            // 매핑 id 가 아직 없는 생성 직전 가예약은 날짜순 재정렬 대상이 없다. 차감 없는 미리보기 번호를 쓴다.
            nextSequence = preview;
        }
        if (mapping.getId() != null) {
            schedule.setMappingId(mapping.getId());
        }
        if (schedule.getSessionSequence() == null) {
            schedule.setSessionSequence(nextSequence);
        }
        if (persist && schedule.getId() != null && nextSequence.equals(schedule.getSessionSequence())) {
            scheduleRepository.save(schedule);
        }
        log.info("가예약 회차 부여(차감 없음): scheduleId={}, mappingId={}, sessionSequence={}, remaining={}",
                schedule.getId(), mapping.getId(), nextSequence, mapping.getRemainingSessions());
        return true;
    }

    /**
     * 차감 없는 회차 부여 대상인지 — MappingPaymentScheduleGate#allowsProvisionalSequenceWithoutDeduction + 회차 없음.
     *
     * @param schedule 일정
     * @param mapping 매핑
     * @return 부여 가능하면 true
     */
    private boolean canAssignProvisionalSessionSequence(Schedule schedule, ConsultantClientMapping mapping) {
        if (schedule == null || mapping == null) {
            return false;
        }
        if (schedule.getSessionSequence() != null) {
            return false;
        }
        if (!ProvisionalConsultationLogSession.isProvisionalWithoutDeduction(mapping)) {
            return false;
        }
        return isConsultationScheduleForSessionDeduction(schedule);
    }

    /**
     * 가예약 매핑의 다음 회차. 차감 없이 날짜·시작 시각·id 순 재정렬 결과만 본다.
     *
     * @param schedule 대상 일정
     * @param mapping 매핑
     * @return 부여할 회차
     */
    private Integer computeNextProvisionalSessionSequence(Schedule schedule, ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getId() == null) {
            Integer fromMapping = ProvisionalConsultationLogSession.computeSequenceWithoutDeduction(mapping);
            return fromMapping != null ? fromMapping : PROVISIONAL_FIRST_SESSION_SEQUENCE;
        }
        Integer planned = planOccupyingSessionSequences(mapping, schedule, false, false);
        if (planned != null) {
            return planned;
        }
        Integer fromMapping = ProvisionalConsultationLogSession.computeSequenceWithoutDeduction(mapping);
        return fromMapping != null ? fromMapping : PROVISIONAL_FIRST_SESSION_SEQUENCE;
    }

    /**
     * 가예약 회차 부여용 매핑 resolve. mappingId 우선, 없으면 SAME_DAY_CARD PENDING_PAYMENT 쌍.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 일정
     * @return 매핑 또는 null
     */
    private ConsultantClientMapping resolveMappingForProvisionalSequence(String tenantId, Schedule schedule) {
        if (schedule.getMappingId() != null) {
            Optional<ConsultantClientMapping> byId = mappingRepository.findByTenantIdAndId(
                    tenantId, schedule.getMappingId());
            if (byId.isPresent()) {
                return byId.get();
            }
        }
        return resolveMappingForTentativeBeforeDeposit(
                schedule.getConsultantId(), schedule.getClientId(), schedule.getDate());
    }

    /**
     * 회기 차감 전·후 스냅샷 직렬화.
     * remainingSessions, usedSessions, totalSessions, status 핵심 필드만 캡처(LAZY 프록시 회피).
     *
     * @param mapping 매핑 엔티티
     * @return JSON 문자열 (실패 시 null)
     */
    private String serializeSessionSnapshot(ConsultantClientMapping mapping) {
        if (mapping == null) {
            return null;
        }
        try {
            Map<String, Object> snapshot = new HashMap<>();
            snapshot.put("totalSessions", mapping.getTotalSessions());
            snapshot.put("usedSessions", mapping.getUsedSessions());
            snapshot.put("remainingSessions", mapping.getRemainingSessions());
            snapshot.put("status", mapping.getStatus() != null ? mapping.getStatus().name() : null);
            snapshot.put("paymentStatus",
                    mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().name() : null);
            return sessionHistoryObjectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            log.warn("세션 스냅샷 직렬화 실패: mappingId={}, error={}",
                    mapping.getId(), e.getMessage());
            return null;
        }
    }

    /**
     * 회기 사용(SESSION_USED) 이력 한 건 기록. 동일 트랜잭션에서 실행되어 실패 시 부모 트랜잭션을 보호한다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 차감 후 매핑 (after 스냅샷용)
     * @param beforeStateJson 차감 전 스냅샷
     * @param scheduleId 회기를 사용한 스케줄 ID (nullable)
     */
    private void recordSessionUsedHistory(String tenantId, ConsultantClientMapping mapping,
            String beforeStateJson, Long scheduleId) {
        if (mapping == null || mapping.getId() == null) {
            return;
        }
        try {
            String afterStateJson = serializeSessionSnapshot(mapping);
            Long consultantUserId = mapping.getConsultant() != null
                    ? mapping.getConsultant().getId() : null;
            Long clientUserId = mapping.getClient() != null
                    ? mapping.getClient().getId() : null;
            String reason = scheduleId != null
                    ? ("SESSION_USED via schedule " + scheduleId)
                    : "SESSION_USED";
            consultantClientMappingHistoryService.record(
                    tenantId,
                    mapping.getId(),
                    clientUserId,
                    consultantUserId,
                    MappingHistoryEventType.SESSION_USED,
                    beforeStateJson,
                    afterStateJson,
                    null,
                    reason);
        } catch (Exception historyError) {
            log.warn("SESSION_USED 이력 기록 실패(무시): mappingId={}, error={}",
                    mapping.getId(), historyError.getMessage());
        }
    }

    private void recordClientScheduleCreated(Schedule schedule, boolean tentative) {
        if (clientEventWriteSupport == null || schedule == null) {
            return;
        }
        clientEventWriteSupport.recordScheduleCreated(schedule, tentative);
    }

    private void recordClientTempReservationConfirmed(Schedule schedule, String previousStatusName) {
        if (clientEventWriteSupport == null || schedule == null) {
            return;
        }
        clientEventWriteSupport.recordTempReservationConfirmed(schedule, previousStatusName);
    }

    private void recordClientScheduleUpdated(
            Schedule schedule,
            LocalDate previousDate,
            LocalTime previousStartTime,
            LocalTime previousEndTime,
            ScheduleStatus previousStatus) {
        if (clientEventWriteSupport == null || schedule == null) {
            return;
        }
        Map<String, Object> before = new HashMap<>();
        before.put(ClientEventWriteConstants.JSON_KEY_STATUS,
                previousStatus != null ? previousStatus.name() : null);
        before.put(ClientEventWriteConstants.JSON_KEY_DATE,
                previousDate != null ? previousDate.toString() : null);
        before.put(ClientEventWriteConstants.JSON_KEY_START_TIME,
                previousStartTime != null ? previousStartTime.toString() : null);
        before.put(ClientEventWriteConstants.JSON_KEY_END_TIME,
                previousEndTime != null ? previousEndTime.toString() : null);
        String beforeJson;
        try {
            beforeJson = sessionHistoryObjectMapper.writeValueAsString(before);
        } catch (Exception e) {
            beforeJson = null;
        }
        clientEventWriteSupport.recordScheduleUpdated(schedule, beforeJson);
    }

    private void recordClientScheduleCancelled(Schedule schedule, String previousStatusName, String reason) {
        if (clientEventWriteSupport == null || schedule == null) {
            return;
        }
        clientEventWriteSupport.recordScheduleCancelled(schedule, previousStatusName, reason);
    }

    private void recordClientSessionDeducted(
            String tenantId,
            Long clientId,
            Long mappingId,
            Long scheduleId,
            Integer remBefore,
            Integer remAfter,
            Integer usedBefore,
            Integer usedAfter,
            String beforeJson,
            String afterJson) {
        if (clientEventWriteSupport == null || clientId == null) {
            return;
        }
        clientEventWriteSupport.recordSessionDeducted(
                tenantId, clientId, mappingId, scheduleId,
                remBefore, remAfter, usedBefore, usedAfter, beforeJson, afterJson);
    }

    private void recordClientSessionRestored(
            String tenantId,
            Long clientId,
            ConsultantClientMapping mapping,
            Long scheduleId,
            Integer remBefore,
            Integer usedBefore,
            String beforeJson) {
        if (clientEventWriteSupport == null || clientId == null || mapping == null) {
            return;
        }
        clientEventWriteSupport.recordSessionRestored(
                tenantId, clientId, mapping, scheduleId, remBefore, usedBefore, beforeJson);
    }

    private void recordClientMappingReassigned(
            Schedule schedule,
            Long originMappingId,
            ConsultantClientMapping target,
            String originBeforeJson,
            String targetBeforeJson,
            Integer remBefore,
            Integer usedBefore,
            String reason) {
        if (clientEventWriteSupport == null || schedule == null || target == null) {
            return;
        }
        clientEventWriteSupport.recordMappingReassigned(
                schedule, originMappingId, target, originBeforeJson, targetBeforeJson,
                remBefore, usedBefore, reason);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findByConsultantId(Long consultantId) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return scheduleRepository.findByTenantIdAndConsultantId(tenantId, consultantId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findByConsultantIdAndDate(Long consultantId, LocalDate date) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return scheduleRepository.findByTenantIdAndConsultantIdAndDate(tenantId, consultantId, date);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findByConsultantIdAndDateBetween(Long consultantId, LocalDate startDate, LocalDate endDate) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            return new ArrayList<>();
        }
        return scheduleRepository.findByTenantIdAndConsultantIdAndDateBetween(tenantId, consultantId, startDate, endDate);
    }


    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findByClientId(Long clientId) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return scheduleRepository.findByTenantIdAndClientId(tenantId, clientId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findByClientIdAndDate(Long clientId, LocalDate date) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return scheduleRepository.findByTenantIdAndClientIdAndDate(tenantId, clientId, date);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findByClientIdAndDateBetween(Long clientId, LocalDate startDate, LocalDate endDate) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return scheduleRepository.findByTenantIdAndClientIdAndDateBetween(tenantId, clientId, startDate, endDate);
    }


    @Override
    public Schedule bookSchedule(Long scheduleId, Long consultationId, Long clientId) {
        log.info("📋 스케줄 예약: ID {}, 상담 {}, 내담자 {}", scheduleId, consultationId, clientId);
        Schedule schedule = findById(scheduleId);
        schedule.book(consultationId, clientId);
        requireMonthlySubscriptionBookable(schedule, schedule.getDate());
        return scheduleRepository.save(schedule);
    }

    @Override
    @Transactional
    public Schedule cancelSchedule(Long scheduleId, String reason) {
        return cancelSchedule(scheduleId, reason, null);
    }

    @Override
    @Transactional
    public Schedule cancelSchedule(
            Long scheduleId, String reason, ScheduleCancellationCategory cancellationCategory) {
        log.info("❌ 스케줄 취소: ID {}, 사유: {}, 구분: {}", scheduleId, reason, cancellationCategory);
        Schedule schedule = findById(scheduleId);
        ScheduleStatus previousStatus = schedule.getStatus();
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        schedule.setStatus(ScheduleStatus.CANCELLED);
        schedule.setDescription(reason);
        if (previousStatus != ScheduleStatus.CANCELLED) {
            schedule.setCancellationCategory(cancellationCategory);
        }
        Schedule saved = scheduleRepository.save(schedule);
        // 예약 취소 시 회기 1회 복원 (실제 차감(sessionSequence)된 일정만) → 매칭 동기 취소
        if (previousStatus != ScheduleStatus.CANCELLED) {
            if (previousStatus == ScheduleStatus.BOOKED || previousStatus == ScheduleStatus.CONFIRMED
                    || previousStatus == ScheduleStatus.IN_PROGRESS) {
                restoreSessionForMappingIfDeducted(schedule);
            }
            syncCancelLinkedMappingOnScheduleCancelled(saved);
            confirmDeferredMonthlyAfterCancel(saved);
            recordClientScheduleCancelled(saved,
                    previousStatus != null ? previousStatus.name() : null, reason);
        }
        try {
            mobilePushDispatchService.dispatchBookingCancelled(
                    saved.getTenantId(), saved, SessionUtils.getCurrentUserId());
        } catch (Exception ex) {
            log.warn("예약 취소 푸시 실패: scheduleId={}", saved.getId(), ex);
        }
        return saved;
    }

    /**
     * {@link MappingPaymentScheduleGate#allowsScheduleConfirm} 이 거절하는 일정의 확정·점유 전환을 막는다.
     * 취소·가예약 유지·이미 같은 상태 재저장은 막지 않는다.
     *
     * <p>의도: 일반 PUT/{@code updateSchedule} 경로의 {@code status=CONFIRMED} 는
     * {@code IllegalStateException}(HTTP 400 / ILLEGAL_STATE) 으로 거부한다.
     * 확정은 {@link #confirmSchedule} 전용. 역할·타인 데이터 거부는 {@code AccessDeniedException}(403)
     * 경로를 유지하며 여기와 섞지 않는다.</p>
     *
     * @param schedule 저장 전 일정
     * @param previousStatus 변경 전 상태
     * @param intendedStatus 요청 상태. null 이면 변경 없음
     */
    private void rejectUnpaidPendingConfirmTransition(Schedule schedule, ScheduleStatus previousStatus,
            ScheduleStatus intendedStatus) {
        if (schedule == null || intendedStatus == null || previousStatus == intendedStatus) {
            return;
        }
        // 일반 update 경로로는 CONFIRMED 전이 불가 — confirmSchedule 전용 (400 ILLEGAL_STATE).
        if (intendedStatus == ScheduleStatus.CONFIRMED) {
            throw new IllegalStateException(
                    ScheduleServiceUserFacingMessages.MSG_CONFIRM_VIA_CONFIRM_ENDPOINT_ONLY);
        }
        if (!ScheduleStatusTransitionPolicy.allowsReoccupy(previousStatus, intendedStatus)) {
            throw new ScheduleStatusTransitionException(schedule.getId(), previousStatus,
                    ScheduleStatusTransitionPolicy.REOCCUPY_NOT_ALLOWED_ERROR_CODE,
                    ScheduleServiceUserFacingMessages.MSG_SCHEDULE_TERMINAL_REOCCUPY_DENIED);
        }
        boolean confirming = intendedStatus == ScheduleStatus.BOOKED
                || intendedStatus == ScheduleStatus.IN_PROGRESS;
        if (!confirming) {
            return;
        }
        if (!scheduleConfirmAllowed(schedule)) {
            throw new IllegalStateException(
                    ScheduleServiceUserFacingMessages.MSG_TENTATIVE_WITHOUT_MAPPING_CONFIRM_DENIED);
        }
    }

    /**
     * 일정에 묶인 매핑이 확정을 허용하는지. 매핑이 없고 가예약 상태이면 거절한다.
     * 결제 대기 매핑의 확정은 허용하며, 회기 차감은 {@link #useSessionForMapping} 의 결제 게이트가 막는다.
     *
     * @param schedule 일정
     * @return 확정해도 되면 true
     */
    private boolean scheduleConfirmAllowed(Schedule schedule) {
        if (schedule == null) {
            return false;
        }
        ConsultantClientMapping linked = resolveMappingForPaymentGate(schedule);
        if (linked != null) {
            return MappingPaymentScheduleGate.allowsScheduleConfirm(
                    linked.getStatus(), linked.getPaymentTiming());
        }
        return schedule.getStatus() != ScheduleStatus.TENTATIVE_PENDING_PAYMENT;
    }

    /**
     * 결제 게이트용 매핑. {@code mappingId} 가 없으면 null. 테넌트 밖으로 조회하지 않는다.
     *
     * @param schedule 일정
     * @return 같은 테넌트의 매핑, 없으면 null
     */
    private ConsultantClientMapping resolveMappingForPaymentGate(Schedule schedule) {
        if (schedule == null || schedule.getMappingId() == null) {
            return null;
        }
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = schedule.getTenantId();
        }
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        Optional<ConsultantClientMapping> found = mappingRepository.findByTenantIdAndId(
                tenantId, schedule.getMappingId());
        if (found == null || found.isEmpty()) {
            return null;
        }
        return found.get();
    }

    /**
     * 예약 확정. FOR UPDATE 잠금·회기 1회 차감·이미 CONFIRMED 멱등(no-op, transitioned=false) 유지.
     *
     * @param scheduleId 스케줄 ID
     * @param adminNote 확정 메모
     * @param confirmerRole 호출자 역할. null 이면 관리자 표시명 접두사
     * @return 확정 결과(스케줄 + 이번 호출 전이 여부)
     */
    @Override
    public ScheduleConfirmResult confirmSchedule(
            Long scheduleId, String adminNote, UserRole confirmerRole) {
        log.info("✅ 예약 확정: ID {}, 메모: {}, 역할: {}", scheduleId, adminNote,
                confirmerRole != null ? confirmerRole.name() : null);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Schedule schedule = scheduleRepository.findByTenantIdAndIdForUpdate(tenantId, scheduleId)
                .orElseThrow(() -> {
                    log.warn("일정 없음: tenantId={}, scheduleId={}", tenantId, scheduleId);
                    return new com.coresolution.consultation.exception.EntityNotFoundException(
                            ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND);
                });
        ScheduleStatus currentStatus = schedule.getStatus();
        if (ScheduleStatusTransitionPolicy.isAlreadyConfirmed(currentStatus)) {
            log.info("이미 확정된 일정 재확정 요청 — 변경 없음: scheduleId={}", scheduleId);
            return new ScheduleConfirmResult(schedule, false);
        }
        if (!ScheduleStatusTransitionPolicy.allowsConfirm(currentStatus)) {
            throw new ScheduleStatusTransitionException(scheduleId, currentStatus,
                    ScheduleStatusTransitionPolicy.CONFIRM_NOT_ALLOWED_ERROR_CODE,
                    ScheduleServiceUserFacingMessages.MSG_SCHEDULE_STATUS_NOT_CONFIRMABLE);
        }
        if (!scheduleConfirmAllowed(schedule)) {
            throw new IllegalStateException(
                    ScheduleServiceUserFacingMessages.MSG_TENTATIVE_WITHOUT_MAPPING_CONFIRM_DENIED);
        }

        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        schedule.setStatus(ScheduleStatus.CONFIRMED);
        
        String currentDescription = schedule.getDescription() != null ? schedule.getDescription() : "";
        String newDescription = currentDescription + 
            (currentDescription.isEmpty() ? "" : "\n") + 
            ScheduleServiceUserFacingMessages.confirmNotePrefix(confirmerRole) + adminNote;
        schedule.setDescription(newDescription);
        
        Schedule saved = scheduleRepository.save(schedule);
        deductSessionForScheduleIfNeeded(saved);
        if (currentStatus == ScheduleStatus.TENTATIVE_PENDING_PAYMENT) {
            recordClientTempReservationConfirmed(saved, currentStatus.name());
        }
        Runnable confirmedExternalCalls = buildScheduleConfirmedExternalCalls(saved);
        if (!DeferredExternalCalls.deferIfActive(confirmedExternalCalls)) {
            confirmedExternalCalls.run();
        }
        return new ScheduleConfirmResult(saved, true);
    }

    /**
     * 확정 트랜잭션 안에서 수신자·문구를 준비하고, 실제 알림·푸시는 반환된 Runnable 에서만 보낸다.
     * 컨트롤러가 {@link DeferredExternalCalls#run} 으로 감싸면 커밋·커넥션 반환 뒤에 실행된다.
     *
     * @param schedule 확정된 일정
     * @return 외부 호출 Runnable
     */
    private Runnable buildScheduleConfirmedExternalCalls(Schedule schedule) {
        User client = null;
        String consultantName = "";
        String consultantTitle = "";
        String dateStr = "";
        String timeStr = "";
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("예약 확정 알림: TenantContext 비어 있음, 발송 생략 scheduleId={}", schedule.getId());
        } else if (schedule.getClientId() == null) {
            log.debug("예약 확정 알림: clientId 없음 scheduleId={}", schedule.getId());
        } else {
            client = findUserByTenantContext(schedule.getTenantId(), schedule.getClientId()).orElse(null);
            if (client == null) {
                log.warn("예약 확정 알림: 내담자 User 미조회 scheduleId={}, clientId={}",
                        schedule.getId(), schedule.getClientId());
            } else {
                ConsultantNameTitle consultant = resolveConsultantForExternalNotification(schedule);
                consultantName = consultant.name();
                consultantTitle = consultant.title();
                dateStr = schedule.getDate() != null ? schedule.getDate().toString() : "";
                if (schedule.getStartTime() != null && schedule.getEndTime() != null) {
                    timeStr = schedule.getStartTime() + "-" + schedule.getEndTime();
                } else if (schedule.getStartTime() != null) {
                    timeStr = schedule.getStartTime().toString();
                }
            }
        }
        User notificationClient = client;
        String notificationConsultantName = consultantName;
        String notificationConsultantTitle = consultantTitle;
        String notificationDate = dateStr;
        String notificationTime = timeStr;
        Long actorUserId = SessionUtils.getCurrentUserId();
        // 확정 시점 기준 — Runnable 캡처 시점에 판정해 SMS만 생략하고 푸시는 유지한다.
        boolean startAlreadyPassed = hasScheduleStartPassed(schedule);
        return () -> {
            if (notificationClient != null) {
                if (startAlreadyPassed) {
                    log.info(
                            "관리자 예약 확정 외부 알림 skip(일정 시작 경과): tenantId={}, scheduleId={}",
                            schedule.getTenantId(),
                            schedule.getId());
                } else {
                    try {
                        notificationService.sendConsultationConfirmed(
                                notificationClient,
                                notificationConsultantName,
                                notificationConsultantTitle,
                                notificationDate,
                                notificationTime);
                    } catch (Exception e) {
                        log.warn("예약 확정 알림 발송 실패(본 처리 롤백 없음): scheduleId={}, {}",
                                schedule.getId(), e.getMessage());
                    }
                }
            }
            try {
                mobilePushDispatchService.dispatchBookingConfirmed(
                        schedule.getTenantId(), schedule, actorUserId);
            } catch (Exception ex) {
                log.warn("예약 확정 푸시 실패: scheduleId={}", schedule.getId(), ex);
            }
        };
    }
    
    /**
     * 관리자 예약 확정 후 내담자에게 알림톡→SMS 폴백(비차단). 테넌트 컨텍스트가 없으면 생략.
     * TODO(§1 회의): 수신자 매트릭스·멱등 키·트랜잭션 커밋 후 비동기 발송 여부 확정.
     */
    private void tryDispatchScheduleConfirmedExternalNotification(Schedule schedule) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("예약 확정 알림: TenantContext 비어 있음, 발송 생략 scheduleId={}", schedule.getId());
            return;
        }
        if (schedule.getClientId() == null) {
            log.debug("예약 확정 알림: clientId 없음 scheduleId={}", schedule.getId());
            return;
        }
        try {
            User client = findUserByTenantContext(schedule.getTenantId(), schedule.getClientId()).orElse(null);
            if (client == null) {
                log.warn("예약 확정 알림: 내담자 User 미조회 scheduleId={}, clientId={}",
                    schedule.getId(), schedule.getClientId());
                return;
            }
            ConsultantNameTitle consultant = resolveConsultantForExternalNotification(schedule);
            String dateStr = schedule.getDate() != null ? schedule.getDate().toString() : "";
            String timeStr;
            if (schedule.getStartTime() != null && schedule.getEndTime() != null) {
                timeStr = schedule.getStartTime() + "-" + schedule.getEndTime();
            } else if (schedule.getStartTime() != null) {
                timeStr = schedule.getStartTime().toString();
            } else {
                timeStr = "";
            }
            // 제품 정책: 인앱·이메일 등 기존 안내와 병행될 수 있음(채널 단일화는 §1 정책 확정 후).
            notificationService.sendConsultationConfirmed(
                client, consultant.name(), consultant.title(), dateStr, timeStr);
        } catch (Exception e) {
            log.warn("예약 확정 알림 발송 실패(본 처리 롤백 없음): scheduleId={}, {}", schedule.getId(), e.getMessage());
        }
    }
    
    private String resolveConsultantDisplayNameForAlimTalk(Schedule schedule) {
        return resolveConsultantForExternalNotification(schedule).name();
    }

    /**
     * 예약 확정 외부 알림용 상담사 이름·직함.
     *
     * @param schedule 일정
     * @return 이름(알림톡용)·직함(SMS slash용)
     */
    private ConsultantNameTitle resolveConsultantForExternalNotification(Schedule schedule) {
        if (schedule.getConsultantId() == null) {
            return ConsultantNameTitle.fallback();
        }
        try {
            User consultant = findUserByTenantContext(schedule.getTenantId(), schedule.getConsultantId())
                .orElse(null);
            if (consultant == null) {
                return ConsultantNameTitle.fallback();
            }
            String name;
            Map<String, String> decrypted = userPersonalDataCacheService.getDecryptedUserData(consultant);
            if (decrypted != null && decrypted.get("name") != null && !decrypted.get("name").isEmpty()) {
                name = decrypted.get("name");
            } else {
                name = consultant.getName() != null ? consultant.getName() : "상담사";
            }
            return new ConsultantNameTitle(name, resolveConsultantTitleLabel(consultant));
        } catch (Exception e) {
            log.warn("예약 확정 알림: 상담사명 조회 실패 scheduleId={}", schedule.getId(), e);
            return ConsultantNameTitle.fallback();
        }
    }

    private String resolveConsultantTitleLabel(User consultant) {
        if (consultantTitleResolver == null || consultant == null) {
            return "";
        }
        try {
            String title = consultantTitleResolver.resolveTitleLabel(
                TenantContextHolder.getTenantId(), consultant);
            return title != null ? title : "";
        } catch (Exception e) {
            log.warn("예약 확정 알림: 상담사 직함 해석 실패 consultantId={}", consultant.getId(), e);
            return "";
        }
    }

    private record ConsultantNameTitle(String name, String title) {
        static ConsultantNameTitle fallback() {
            return new ConsultantNameTitle("상담사", "");
        }
    }

    @Override
    public Schedule completeSchedule(Long scheduleId) {
        log.info("✅ 스케줄 완료: ID {}", scheduleId);
        Schedule schedule = findById(scheduleId);
        if (schedule.getStatus() != ScheduleStatus.COMPLETED) {
            requireSessionStartedForCompletion(schedule);
        }
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null && schedule.getTenantId() != null) tenantId = schedule.getTenantId();
        if (tenantId != null) {
            boolean hasRecord = hasConsultationRecordSsot(tenantId, schedule);
            if (!hasRecord) {
                try {
                    plSqlScheduleValidationService.createConsultationRecordReminder(
                        scheduleId, schedule.getConsultantId(), schedule.getClientId(),
                        schedule.getDate(), "상담일지 누락 안내");
                } catch (Exception e) { log.warn("상담일지 리마인더 생성 실패: {}", e.getMessage()); }
                try {
                    consultationMessageService.sendMessage(
                        schedule.getConsultantId(), schedule.getClientId(), scheduleId,
                        getRoleCodeFromCommonCode(UserRole.CONSULTANT.name()),
                        "상담일지 누락 안내",
                        "상담일지가 누락되었습니다. 상담일지를 작성한 후 완료 처리해 주세요.",
                        getMessageTypeFromCommonCode("COMPLETION"), true, false);
                } catch (Exception e) { log.warn("상담일지 누락 리마인드 발송 실패: {}", e.getMessage()); }
                throw new IllegalStateException("상담일지를 작성한 후 완료 처리할 수 있습니다.");
            }
        }
        deductSessionAtCompletionIfNeeded(schedule);
        schedule.setStatus(ScheduleStatus.COMPLETED);
        
        Schedule completedSchedule = scheduleRepository.save(schedule);
        salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(completedSchedule);
        dispatchSessionLifecycleAfterCompletion(completedSchedule);
        
        try {
            log.info("📊 상담 완료 후 통계 자동 업데이트 시작: scheduleId={}", scheduleId);
            statisticsService.updateDailyStatistics(schedule.getDate(), null);
            statisticsService.updateConsultantPerformance(schedule.getConsultantId(), schedule.getDate());
            
            log.info("🔔 상담 완료 후 성과 알림 자동 발송: consultantId={}", schedule.getConsultantId());
            String message = String.format("상담이 완료되었습니다. (일시: %s %s-%s)", 
                schedule.getDate(), schedule.getStartTime(), schedule.getEndTime());
            
            consultationMessageService.sendMessage(
                schedule.getConsultantId(), 
                schedule.getClientId(), 
                null, // consultationId
                getRoleCodeFromCommonCode(UserRole.CONSULTANT.name()), 
                "상담 완료", 
                message,
                getMessageTypeFromCommonCode("COMPLETION"),
                false, // isImportant
                false  // isUrgent
            );
            
            String ratingMessage = "상담이 완료되었습니다. 상담사에 대한 평가를 남겨주세요.";
            consultationMessageService.sendMessage(
                schedule.getClientId(), 
                schedule.getConsultantId(), 
                null, // consultationId
                getRoleCodeFromCommonCode(UserRole.CLIENT.name()), 
                "평가 요청", 
                ratingMessage,
                getMessageTypeFromCommonCode("RATING_REQUEST"),
                false, // isImportant
                false  // isUrgent
            );
            
            log.info("✅ 워크플로우 자동화 완료: scheduleId={}", scheduleId);
            
        } catch (Exception e) {
            log.error("❌ 워크플로우 자동화 실패: scheduleId={}", scheduleId, e);
        }
        
        return completedSchedule;
    }

    @Override
    public Schedule blockSchedule(Long scheduleId, String reason) {
        log.info("🚫 스케줄 차단: ID {}, 사유: {}", scheduleId, reason);
        Schedule schedule = findById(scheduleId);
        schedule.setStatus(ScheduleStatus.VACATION);
        return scheduleRepository.save(schedule);
    }


    /**
     * 시간 겹침은 비즈니스 충돌이다. {@link ScheduleTimeConflictException} 으로 올려 409 와 사유를 돌려준다.
     *
     * @param occupied 겹침·간격 부족이면 true
     * @param message  사용자 사유
     */
    private void rejectIfTimeSlotOccupied(boolean occupied, String message) {
        if (occupied) {
            throw new ScheduleTimeConflictException(message);
        }
    }

    @Override
    public boolean hasTimeConflict(Long consultantId, LocalDate date, LocalTime startTime, LocalTime endTime, Long excludeScheduleId) {
        log.debug("⏰ 시간 충돌 검사 (기본): 상담사 {}, 날짜 {}, 시간 {} - {}", consultantId, date, startTime, endTime);
        
        if (consultantAvailabilityService.isConsultantOnVacation(consultantId, date, startTime, endTime)) {
            log.warn("🚫 휴가 중인 상담사: 상담사 {}, 날짜 {}", consultantId, date);
            return true;
        }
        
        List<Schedule> existingSchedules = findByConsultantIdAndDate(consultantId, date);
        
        for (Schedule existing : existingSchedules) {
            if (excludeScheduleId != null && existing.getId().equals(excludeScheduleId)) {
                continue; // 자기 자신은 제외
            }
            if (!isScheduleOccupyingTimeSlot(existing)) {
                continue;
            }
            
            if (isTimeOverlapping(startTime, endTime, existing.getStartTime(), existing.getEndTime())) {
                log.debug("시간 충돌 발견: 기존 스케줄 {} ({} - {})", existing.getId(), existing.getStartTime(), existing.getEndTime());
                return true;
            }
        }
        
        return false;
    }

    @Override
    public boolean hasTimeConflictWithType(Long consultantId, LocalDate date, LocalTime startTime, 
                                        ConsultationType consultationType, Long excludeScheduleId) {
        log.debug("⏰ 시간 충돌 검사 (유형 기반): 상담사 {}, 날짜 {}, 시작시간 {}, 상담유형 {}", 
                consultantId, date, startTime, consultationType.getDisplayName());
        
        LocalTime endTime = calculateEndTime(startTime, consultationType);
        
        if (consultantAvailabilityService.isConsultantOnVacation(consultantId, date, startTime, endTime)) {
            log.warn("🚫 휴가 중인 상담사: 상담사 {}, 날짜 {}", consultantId, date);
            return true;
        }
        
        if (hasTimeConflict(consultantId, date, startTime, endTime, excludeScheduleId)) {
            return true;
        }
        
        List<Schedule> existingSchedules = findByConsultantIdAndDate(consultantId, date);
        
        for (Schedule existing : existingSchedules) {
            if (excludeScheduleId != null && existing.getId().equals(excludeScheduleId)) {
                continue; // 자기 자신은 제외
            }
            if (!isScheduleOccupyingTimeSlot(existing)) {
                continue;
            }
            
            if (isTimeTooClose(startTime, endTime, existing.getStartTime(), existing.getEndTime())) {
                log.debug("시간 간격 부족 발견: 기존 스케줄 {} ({} - {})", existing.getId(), existing.getStartTime(), existing.getEndTime());
                return true;
            }
        }
        
        return false;
    }

    /**
     * 예약 점유로 간주하는 스케줄만 충돌 후보에 포함한다.
     * {@link com.coresolution.consultation.repository.ScheduleRepository#findOverlappingSchedules} JPQL status 집합과 동일 정책.
     *
     * @param schedule 검사 대상
     * @return 점유(충돌 검사 대상)이면 true
     */
    private boolean isScheduleOccupyingTimeSlot(Schedule schedule) {
        if (schedule == null || schedule.getStatus() == null) {
            return false;
        }
        return schedule.getStatus().occupiesTimeForConflictCheck();
    }

    @Override
    public boolean validateMappingForSchedule(Long consultantId, Long clientId) {
        log.debug("🔗 매칭 상태 검증: 상담사 {}, 내담자 {}", consultantId, clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();

        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantIdAndStatus(
            tenantId, MappingStatus.ACTIVE);

        for (ConsultantClientMapping mapping : activeMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)) {
                log.debug("유효한 매칭 발견: ID {}", mapping.getId());
                return true;
            }
        }

        if (tryReopenLeftoverCancelledMappingForPair(tenantId, consultantId, clientId)) {
            return true;
        }

        log.warn("유효한 매칭을 찾을 수 없음: 상담사 {}, 내담자 {}", consultantId, clientId);
        return false;
    }

    /**
     * 패키지 회기 배분이 있는 상담사·내담자면 묶을 원 패키지 매핑 ID.
     *
     * <p>배분이 없으면 null 을 돌려 기존 가드·차감 경로를 그대로 탄다. 배분은 있으나 이 상담사 몫이
     * 0이면 {@link IllegalStateException}(4xx)으로 막는다.</p>
     *
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @param date 상담일
     * @return 원 패키지 매핑 ID 또는 null
     */
    private Long resolveAllocatedBookingMappingId(Long consultantId, Long clientId, LocalDate date) {
        if (packageSessionAllocationService == null || consultantId == null || clientId == null) {
            return null;
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return packageSessionAllocationService.resolveBookingMappingId(tenantId, consultantId, clientId, date)
                .orElse(null);
    }

    /**
     * 예약 생성 시 회기를 차감할 매핑 ID. 패키지 배분·명시 mappingId·모호성 가드를 통합한다.
     */
    private Long resolveBookingMappingIdForCreate(
            Long explicitMappingId, Long consultantId, Long clientId, LocalDate date) {
        if (monthlySubscriptionDeferredStartService != null && clientId != null) {
            // 다른 경로로 회기권이 끝나 대기로 남은 월 정액이 있으면 예약 전에 확정한다.
            monthlySubscriptionDeferredStartService.reconcile(TenantContextHolder.getRequiredTenantId(), clientId);
        }
        if (explicitMappingId != null) {
            requireValidatedBookingMapping(explicitMappingId, consultantId, clientId, date);
            if (packageSessionAllocationService != null) {
                packageSessionAllocationService.requireExplicitMappingShareAvailable(
                        TenantContextHolder.getRequiredTenantId(), consultantId, explicitMappingId);
            }
            return explicitMappingId;
        }
        assertNoAmbiguousMonthlyAndSessionPassChoice(consultantId, clientId, date);
        Long allocated = resolveAllocatedBookingMappingId(consultantId, clientId, date);
        if (allocated != null) {
            return allocated;
        }
        return null;
    }

    private ConsultantClientMapping resolveTentativeMappingForCreate(
            Long explicitMappingId, Long consultantId, Long clientId, LocalDate date) {
        if (explicitMappingId != null) {
            requireValidatedBookingMapping(explicitMappingId, consultantId, clientId, date);
            return mappingRepository.findByTenantIdAndId(
                    TenantContextHolder.getRequiredTenantId(), explicitMappingId)
                    .orElseThrow(() -> new IllegalStateException(
                            ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING));
        }
        return resolveMappingForTentativeBeforeDeposit(consultantId, clientId, date);
    }

    private void requireValidatedBookingMapping(
            Long mappingId, Long consultantId, Long clientId, LocalDate date) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new IllegalStateException(
                        ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING));
        if (mapping.getClient() == null || !clientId.equals(mapping.getClient().getId())) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);
        }
        boolean ownerConsultant = mapping.getConsultant() != null
                && consultantId.equals(mapping.getConsultant().getId());
        if (!ownerConsultant) {
            // 배분받은 상담사는 원 매핑 id로 예약한다. 배분 행·몫이 없으면 거절.
            if (packageSessionAllocationService == null) {
                throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);
            }
            packageSessionAllocationService.requireRecipientShareAvailable(
                    tenantId, consultantId, mappingId);
        }
        MappingStatus status = mapping.getStatus();
        if (status == MappingStatus.CANCELLED
                && ScheduleCancelLinkedMappingReopen.reopenIfLeftover(mapping)) {
            mappingRepository.save(mapping);
            status = mapping.getStatus();
        }
        boolean sameDayPending = status == MappingStatus.PENDING_PAYMENT && isSameDayCardPaymentTiming(mapping);
        if (status != MappingStatus.ACTIVE && status != MappingStatus.SESSIONS_EXHAUSTED && !sameDayPending) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);
        }
        if (!sameDayPending
                && !isInstitutionLinkPaymentTiming(mapping)
                && !mappingHasRemainingSessions(mapping)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_REMAINING_SESSIONS);
        }
        if (mapping.isUsagePeriodDeferred()) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_DEFERRED_NOT_BOOKABLE);
        }
        if (mapping.isMonthlySubscription() && !MonthlySubscriptionMappingResolver.isUsableOn(mapping, date)) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        }
    }

    private void assertNoAmbiguousMonthlyAndSessionPassChoice(
            Long consultantId, Long clientId, LocalDate date) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<ConsultantClientMapping> candidates = new ArrayList<>(mappingRepository
                .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                        tenantId, consultantId, clientId));
        // 다른 상담사에게서 배분받은 회기권도 공존 검사에 포함한다.
        appendAllocatedSessionPassMappings(candidates, tenantId, consultantId, clientId);
        List<ConsultantClientMapping> usable = MonthlySubscriptionMappingResolver.usableOn(candidates, date);
        boolean hasMonthly = usable.stream()
                .anyMatch(m -> m.isMonthlySubscription() && mappingHasRemainingSessions(m));
        boolean hasSessionPass = usable.stream()
                .anyMatch(m -> !m.isMonthlySubscription()
                        && (isInstitutionLinkPaymentTiming(m) || mappingHasRemainingSessions(m)));
        if (hasMonthly && hasSessionPass) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_MAPPING_BOOKING_CHOICE_REQUIRED);
        }
    }

    private void appendAllocatedSessionPassMappings(
            List<ConsultantClientMapping> candidates,
            String tenantId,
            Long consultantId,
            Long clientId) {
        if (packageSessionAllocationService == null || consultantId == null || clientId == null) {
            return;
        }
        Set<Long> seen = candidates.stream()
                .map(ConsultantClientMapping::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        for (com.coresolution.consultation.dto.ConsultantPackageAllocationResponse alloc
                : packageSessionAllocationService.getAllocationsForConsultant(consultantId)) {
            if (alloc == null || alloc.getMappingId() == null || !clientId.equals(alloc.getClientId())) {
                continue;
            }
            if (alloc.getRemainingSessions() <= 0 || seen.contains(alloc.getMappingId())) {
                continue;
            }
            mappingRepository.findByTenantIdAndId(tenantId, alloc.getMappingId()).ifPresent(mapping -> {
                if (!mapping.isMonthlySubscription()) {
                    candidates.add(mapping);
                    seen.add(mapping.getId());
                }
            });
        }
    }

    /**
     * 비가예약 일정 생성 전 매핑·잔여 회기 공통 가드.
     *
     * <p>{@link #validateMappingForSchedule} 는 ACTIVE(또는 잔여 복구 가능한 CANCELLED)만
     * 본다. #1870 이후 잔여 0 매핑은 {@link MappingStatus#SESSIONS_EXHAUSTED} 로 전이되므로
     * 이를 "매핑 없음" {@code RuntimeException}(HTTP 500)으로 다루면 안 되고,
     * {@link ScheduleServiceUserFacingMessages#MSG_NO_REMAINING_SESSIONS} 의
     * {@link IllegalStateException}(HTTP 400)으로 분류한다.</p>
     *
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @param date 상담일
     */
    private void assertBookableMappingWithRemainingSessions(Long consultantId, Long clientId, LocalDate date) {
        boolean hasActiveOrReopened = validateMappingForSchedule(consultantId, clientId);
        if (!hasActiveOrReopened && !hasSessionsExhaustedMappingForPair(consultantId, clientId)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_VALID_MAPPING);
        }
        if (!validateRemainingSessions(consultantId, clientId)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_REMAINING_SESSIONS);
        }
        assertMonthlySubscriptionBookableOn(consultantId, clientId, date);
    }

    /**
     * 월 정액이 있는 쌍은 상담일에 차감할 매핑이 있어야 예약할 수 있다.
     *
     * <p>쌍 단위 잔여 검사만으로는 다른 기간의 월 정액 잔여 때문에 통과한 뒤 차감 없이 예약될 수 있다.
     * 월 정액이 없는 쌍은 검사하지 않는다.</p>
     *
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @param date 상담일
     */
    private void assertMonthlySubscriptionBookableOn(Long consultantId, Long clientId, LocalDate date) {
        List<ConsultantClientMapping> candidates = mappingRepository
                .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                        TenantContextHolder.getRequiredTenantId(), consultantId, clientId);
        if (!MonthlySubscriptionMappingResolver.hasMonthlySubscription(candidates)) {
            return;
        }
        List<ConsultantClientMapping> usable = MonthlySubscriptionMappingResolver.usableOn(candidates, date);
        if (usable.stream().anyMatch(m -> isInstitutionLinkPaymentTiming(m) || mappingHasRemainingSessions(m))) {
            return;
        }
        if (MonthlySubscriptionMappingResolver.hasMonthlySubscription(usable)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_REMAINING_SESSIONS);
        }
        throw new IllegalStateException(
                candidates.stream().anyMatch(ConsultantClientMapping::isUsagePeriodDeferred)
                        ? MonthlySubscriptionMessages.MSG_DEFERRED_NOT_BOOKABLE
                        : MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
    }

    /**
     * 월 정액 회기로 예약될 새 일정이면 매핑을 잠그고 이용 기간·주 1회·잔여 회기를 확인한다.
     *
     * @param allocatedMappingId 패키지 회기 배분으로 정해진 매핑 ID (없으면 null)
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @param date 상담일
     * @return 보충 예약이면 대신하는 센터 사정 취소 일정 ID, 아니면 null
     */
    private Long requireMonthlySubscriptionSessionAvailable(
            Long allocatedMappingId, Long consultantId, Long clientId, LocalDate date) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ConsultantClientMapping mapping = (allocatedMappingId != null
                ? mappingRepository.findByTenantIdAndId(tenantId, allocatedMappingId)
                : MonthlySubscriptionMappingResolver.selectForSessionUse(
                        mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                                tenantId, consultantId, clientId), date)).orElse(null);
        if (mapping == null || !mapping.isMonthlySubscription()) {
            return null;
        }
        Long replacementForScheduleId = MonthlySubscriptionBookingGuard.requireBookable(
                mappingRepository, scheduleRepository, tenantId, mapping, date, null);
        // 잠금을 기다리는 동안 다른 예약·환불로 회기가 없어졌을 수 있다.
        if (mapping.getStatus() != MappingStatus.ACTIVE || !mappingHasRemainingSessions(mapping)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_REMAINING_SESSIONS);
        }
        return replacementForScheduleId;
    }

    @Override
    public void requireMonthlySubscriptionBookable(Schedule schedule, LocalDate targetDate) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = schedule.getTenantId();
        }
        if (tenantId == null || tenantId.isBlank() || targetDate == null
                || !isConsultationScheduleForSessionDeduction(schedule)) {
            return;
        }
        schedule.setReplacementForScheduleId(MonthlySubscriptionBookingGuard.requireBookable(
                mappingRepository, scheduleRepository, tenantId,
                resolveMonthlySubscriptionForSchedule(tenantId, schedule, targetDate), targetDate, schedule.getId()));
    }

    @Override
    public String linkToMonthlySubscription(
            String tenantId, ConsultantClientMapping mapping, Schedule schedule) {
        if (mapping == null || schedule == null || !mapping.isMonthlySubscription()) {
            return null;
        }
        boolean linkable = !isHeldByOtherMapping(tenantId, mapping, schedule)
                && mappingMatchesConsultantClientPair(mapping, schedule.getConsultantId(), schedule.getClientId())
                && schedule.getStatus() != null
                && schedule.getStatus().occupiesForConsultationScheduleHistory();
        if (!linkable) {
            return MonthlySubscriptionMessages.MSG_SCHEDULE_NOT_LINKABLE;
        }
        MonthlySubscriptionBookingGuard.Decision decision = MonthlySubscriptionBookingGuard.decideWithLock(
                mappingRepository, scheduleRepository, tenantId, mapping, schedule.getDate(), schedule.getId());
        if (!decision.isBlocked()) {
            schedule.setMappingId(mapping.getId());
            schedule.setReplacementForScheduleId(decision.replacementForScheduleId());
        }
        return decision.blockReason();
    }

    /**
     * 일정이 다른 매핑의 회기로 잡혀 있는지. 이미 종료·취소된 매핑에 회차 없이 남은 일정은 옮겨 쓸 수 있다.
     */
    private boolean isHeldByOtherMapping(String tenantId, ConsultantClientMapping mapping, Schedule schedule) {
        if (schedule.getMappingId() == null || schedule.getMappingId().equals(mapping.getId())) {
            return false;
        }
        return schedule.getSessionSequence() != null
                || mappingRepository.findByTenantIdAndId(tenantId, schedule.getMappingId())
                        .map(ConsultantClientMapping::getStatus)
                        .filter(status -> status != MappingStatus.TERMINATED && status != MappingStatus.CANCELLED)
                        .isPresent();
    }

    /**
     * 월 정액 회기를 쓰기 전에 일정을 매핑에 묶는다. 이용 기간·주 1회·보충 규칙에 맞지 않으면 차감하지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 차감할 매핑 (회기권이면 확인하지 않음)
     * @param schedule 일정
     * @throws IllegalStateException 규칙에 맞지 않는 일정인 경우
     */
    private void requireLinkedToMonthlySubscription(
            String tenantId, ConsultantClientMapping mapping, Schedule schedule) {
        String blockReason = linkToMonthlySubscription(tenantId, mapping, schedule);
        if (blockReason != null) {
            throw new IllegalStateException(blockReason);
        }
    }

    /**
     * 일정에 적용할 월 정액. 묶인 매핑이 있으면 그 매핑만 보고, 없으면 상담일에 쓸 매핑을 고른다.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 일정
     * @param date 상담일
     * @return 매핑. 회기권으로 이용할 수 있거나 매핑이 없으면 null 또는 회기권
     */
    private ConsultantClientMapping resolveMonthlySubscriptionForSchedule(
            String tenantId, Schedule schedule, LocalDate date) {
        if (schedule.getMappingId() != null) {
            return mappingRepository.findByTenantIdAndId(tenantId, schedule.getMappingId()).orElse(null);
        }
        List<ConsultantClientMapping> candidates = mappingRepository
                .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                        tenantId, schedule.getConsultantId(), schedule.getClientId());
        if (!MonthlySubscriptionMappingResolver.hasMonthlySubscription(candidates)) {
            return null;
        }
        // 쓸 수 있는 매핑이 하나도 없으면 월 정액을 그대로 돌려줘 기간 밖으로 거절되게 한다.
        List<ConsultantClientMapping> usable = MonthlySubscriptionMappingResolver.usableOn(candidates, date);
        return MonthlySubscriptionMappingResolver.selectForSessionUse(usable, date)
                .orElseGet(() -> usable.isEmpty() ? candidates.get(0) : usable.get(0));
    }

    /**
     * 가예약 일정 생성 전 매핑 가드. 비즈니스 거부는 {@link IllegalStateException}으로 공통 4xx 처리한다.
     *
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @param date 상담일
     */
    private void assertTentativeMappingPresent(Long consultantId, Long clientId, LocalDate date) {
        if (!validateMappingForTentativeBeforeDepositSchedule(consultantId, clientId)) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_NO_TENTATIVE_MAPPING);
        }
        List<ConsultantClientMapping> candidates = mappingRepository
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        TenantContextHolder.getRequiredTenantId(), consultantId, clientId);
        if (MonthlySubscriptionMappingResolver.hasMonthlySubscription(candidates)
                && resolveMappingForTentativeBeforeDeposit(consultantId, clientId, date) == null) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        }
    }

    /**
     * 상담사·내담자 쌍에 {@link MappingStatus#SESSIONS_EXHAUSTED} 매핑이 있는지.
     *
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @return 소진 매핑이 있으면 true
     */
    private boolean hasSessionsExhaustedMappingForPair(Long consultantId, Long clientId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<ConsultantClientMapping> exhaustedMappings = mappingRepository.findByTenantIdAndStatus(
                tenantId, MappingStatus.SESSIONS_EXHAUSTED);
        if (exhaustedMappings == null || exhaustedMappings.isEmpty()) {
            return false;
        }
        for (ConsultantClientMapping mapping : exhaustedMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 입금 전 가예약: 동일 테넌트에서 상담사·내담자 쌍에 대한 매핑이 {@link MappingStatus#ACTIVE} 인 경우 통과.
     * 옵션 B SAME_DAY_CARD 정책: {@link MappingStatus#PENDING_PAYMENT} + {@code paymentTiming=SAME_DAY_CARD}
     * 매핑은 결제 확정 전이지만 가예약 일정 생성을 허용한다 (결제 확정 시 회기 부여 + TENTATIVE → CONFIRMED 전환).
     * 비-SAME_DAY_CARD 의 PENDING_PAYMENT (= ADVANCE 입금 대기) 는 기존 정책대로 차단한다.
     * {@code DEPOSIT_PENDING}(승인 대기)은 관리자 승인 전이므로 일정 생성·드롭 경로에서 제외한다.
     *
     * @param consultantId 상담사 사용자 ID
     * @param clientId 내담자 사용자 ID
     * @return 허용되면 true
     */
    private boolean validateMappingForTentativeBeforeDepositSchedule(Long consultantId, Long clientId) {
        log.debug("🔗 가예약 매칭 검증: 상담사 {}, 내담자 {}", consultantId, clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();

        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantIdAndStatus(tenantId,
                MappingStatus.ACTIVE);
        for (ConsultantClientMapping mapping : activeMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)
                    && MappingPaymentScheduleGate.allowsTentativeBeforeDeposit(
                            mapping.getStatus(), mapping.getPaymentTiming())) {
                log.debug("가예약 허용 매칭: status=ACTIVE, mappingId={}", mapping.getId());
                return true;
            }
        }

        // 옵션 B SAME_DAY_CARD: PENDING_PAYMENT + paymentTiming=SAME_DAY_CARD 매핑은 가예약 일정 생성을 허용.
        // 결제 확정(checkoutSameDayCard)이 회기 부여 + TENTATIVE → CONFIRMED 전환을 책임진다.
        List<ConsultantClientMapping> pendingPaymentMappings = mappingRepository.findByTenantIdAndStatus(tenantId,
                MappingStatus.PENDING_PAYMENT);
        for (ConsultantClientMapping mapping : pendingPaymentMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)
                    && MappingPaymentScheduleGate.allowsTentativeBeforeDeposit(
                            mapping.getStatus(), mapping.getPaymentTiming())) {
                log.debug("가예약 허용 매칭: status=PENDING_PAYMENT, paymentTiming=SAME_DAY_CARD, mappingId={}",
                        mapping.getId());
                return true;
            }
        }

        log.warn("가예약 매칭 검증 실패: tenantId={}, 상담사 {}, 내담자 {}", tenantId, consultantId, clientId);
        return false;
    }

    /**
     * 일정 취소 동기로 CANCELLED된 rem&gt;0 매칭을 ACTIVE로 복구한다.
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @return 복구했으면 true
     */
    private boolean tryReopenLeftoverCancelledMappingForPair(String tenantId, Long consultantId, Long clientId) {
        List<ConsultantClientMapping> cancelledMappings = mappingRepository.findByTenantIdAndStatus(
                tenantId, MappingStatus.CANCELLED);
        if (cancelledMappings == null || cancelledMappings.isEmpty()) {
            return false;
        }
        for (ConsultantClientMapping mapping : cancelledMappings) {
            if (!mappingMatchesConsultantClientPair(mapping, consultantId, clientId)) {
                continue;
            }
            if (ScheduleCancelLinkedMappingReopen.reopenIfLeftover(mapping)) {
                mappingRepository.save(mapping);
                log.info("일정 취소 잔여 매칭 ACTIVE 복구: mappingId={}, remainingSessions={}",
                        mapping.getId(), mapping.getRemainingSessions());
                return true;
            }
        }
        return false;
    }

    private boolean mappingMatchesConsultantClientPair(ConsultantClientMapping mapping, Long consultantId,
            Long clientId) {
        if (mapping == null || mapping.getConsultant() == null || mapping.getClient() == null) {
            return false;
        }
        return mapping.getConsultant().getId().equals(consultantId)
                && mapping.getClient().getId().equals(clientId);
    }

    /**
     * 옵션 B SAME_DAY_CARD 결제 의도 매핑 여부 — null/대소문자 안전.
     * 레거시(NULL paymentTiming)는 ADVANCE 동등 취급이므로 false 를 반환한다.
     */
    private boolean isSameDayCardPaymentTiming(ConsultantClientMapping mapping) {
        return mapping != null && PaymentTimingConstants.isSameDayCard(mapping.getPaymentTiming());
    }

    private boolean isInstitutionLinkPaymentTiming(ConsultantClientMapping mapping) {
        return mapping != null && PaymentTimingConstants.isInstitutionLink(mapping.getPaymentTiming());
    }

    /**
     * 상담사·내담자 쌍에 기관연계 배정이 있는지. 가예약과 교차하지 않는다.
     *
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @return 기관연계 매핑이 있으면 true
     */
    private boolean hasInstitutionLinkMappingForPair(Long consultantId, Long clientId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantIdAndStatus(
                tenantId, MappingStatus.ACTIVE);
        for (ConsultantClientMapping mapping : activeMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)
                    && isInstitutionLinkPaymentTiming(mapping)) {
                return true;
            }
        }
        List<ConsultantClientMapping> pendingMappings = mappingRepository.findByTenantIdAndStatus(
                tenantId, MappingStatus.PENDING_PAYMENT);
        for (ConsultantClientMapping mapping : pendingMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)
                    && isInstitutionLinkPaymentTiming(mapping)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 옵션 B SAME_DAY_CARD: 상담사·내담자 쌍에 PENDING_PAYMENT + paymentTiming=SAME_DAY_CARD 매핑이 있으면 true.
     * 일정 생성 API 진입 시 가예약 분기 자동 강제(fallback)에 사용한다.
     */
    private boolean hasPendingPaymentSameDayCardMapping(Long consultantId, Long clientId, LocalDate date) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<ConsultantClientMapping> pendingPaymentMappings = mappingRepository.findByTenantIdAndStatus(tenantId,
                MappingStatus.PENDING_PAYMENT);
        for (ConsultantClientMapping mapping : pendingPaymentMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)
                    && isSameDayCardPaymentTiming(mapping)
                    && MonthlySubscriptionMappingResolver.isUsableOn(mapping, date)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 옵션 B v2.0 결함 B fix: 일정 생성 시 매핑 resolve.
     *
     * <p>{@code createConsultantSchedule} 가 가예약 분기로 진입할 때(tentativeBeforeDeposit=true 또는
     * {@link #resolveEffectiveTentativeBeforeDeposit} 자동 강제 분기), 일정 엔티티의 {@code mapping_id}
     * 컬럼을 명시적으로 채워 프론트 캘린더 데코레이터({@code sameDayPendingEventDecorator}) 가
     * 결제 의도(SAME_DAY_CARD) 기반 점선 분기를 정상 수행하도록 한다.</p>
     *
     * <p>resolve 정책 SSOT:
     * <ol>
     *   <li>remaining≥1 ACTIVE 매핑이 있으면 ACTIVE 우선 (PENDING SAME_DAY_CARD 보다 앞)</li>
     *   <li>그 외 PENDING_PAYMENT + paymentTiming=SAME_DAY_CARD 매핑 중 (consultant, client) 일치</li>
     *   <li>다수 후보 시 {@code createdAt} 내림차순(가장 최근) 1건 선택</li>
     *   <li>SAME_DAY_CARD 후보 없으면 ACTIVE 매핑 fallback (validateMappingForTentativeBeforeDepositSchedule
     *       이 ACTIVE 매핑도 통과시키므로 정합 유지)</li>
     *   <li>모든 후보 없으면 {@code null} 반환 → 일정 {@code mapping_id} = NULL 보존 (회귀 0)</li>
     * </ol>
     * 월 정액은 상담일이 이용 기간 안인 매핑만 후보이며, 잔여 ACTIVE 중에서는 회기권보다 먼저 고른다.
     * </p>
     *
     * @param consultantId 상담사 사용자 ID
     * @param clientId 내담자 사용자 ID
     * @param date 상담일
     * @return resolve 된 매핑, 매칭 후보 없으면 {@code null}
     */
    private ConsultantClientMapping resolveMappingForTentativeBeforeDeposit(
            Long consultantId, Long clientId, LocalDate date) {
        String tenantId = TenantContextHolder.getRequiredTenantId();

        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantIdAndStatus(
                        tenantId, MappingStatus.ACTIVE).stream()
                .filter(m -> mappingMatchesConsultantClientPair(m, consultantId, clientId))
                .filter(m -> MonthlySubscriptionMappingResolver.isUsableOn(m, date))
                .toList();
        ConsultantClientMapping activeWithRemaining = MonthlySubscriptionMappingResolver
                .resolveForDate(activeMappings, date)
                .or(() -> activeMappings.stream()
                        .filter(this::mappingHasRemainingSessions)
                        .max(Comparator.comparing(
                                ConsultantClientMapping::getCreatedAt,
                                Comparator.nullsFirst(Comparator.naturalOrder()))))
                .orElse(null);
        if (activeWithRemaining != null) {
            log.debug("🔗 가예약 매핑 resolve: status=ACTIVE remaining≥1 우선, mappingId={}",
                    activeWithRemaining.getId());
            return activeWithRemaining;
        }

        List<ConsultantClientMapping> pendingPaymentMappings = mappingRepository.findByTenantIdAndStatus(
                tenantId, MappingStatus.PENDING_PAYMENT);
        ConsultantClientMapping sameDayCandidate = pendingPaymentMappings.stream()
                .filter(m -> mappingMatchesConsultantClientPair(m, consultantId, clientId))
                .filter(this::isSameDayCardPaymentTiming)
                .filter(m -> MonthlySubscriptionMappingResolver.isUsableOn(m, date))
                .max(Comparator.comparing(
                        ConsultantClientMapping::getCreatedAt,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
        if (sameDayCandidate != null) {
            log.debug("🔗 가예약 매핑 resolve: status=PENDING_PAYMENT, paymentTiming=SAME_DAY_CARD, mappingId={}",
                    sameDayCandidate.getId());
            return sameDayCandidate;
        }

        ConsultantClientMapping activeCandidate = activeMappings.stream()
                .max(Comparator.comparing(
                        ConsultantClientMapping::getCreatedAt,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
        if (activeCandidate != null) {
            log.debug("🔗 가예약 매핑 resolve: status=ACTIVE fallback, mappingId={}", activeCandidate.getId());
            return activeCandidate;
        }

        log.debug("🔗 가예약 매핑 resolve 실패 — 후보 없음, consultantId={}, clientId={}",
                consultantId, clientId);
        return null;
    }

    /**
     * 동일 상담사·내담자 쌍에 remaining≥1 인 ACTIVE 매핑이 있는지.
     *
     * @param consultantId 상담사 사용자 ID
     * @param clientId 내담자 사용자 ID
     * @param date 상담일
     * @return 상담일에 쓸 수 있는 잔여 ACTIVE 가 있으면 true
     */
    private boolean hasActiveMappingWithRemainingSessions(Long consultantId, Long clientId, LocalDate date) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantIdAndStatus(
                tenantId, MappingStatus.ACTIVE);
        if (activeMappings == null || activeMappings.isEmpty()) {
            return false;
        }
        for (ConsultantClientMapping mapping : activeMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)
                    && mappingHasRemainingSessions(mapping)
                    && MonthlySubscriptionMappingResolver.isUsableOn(mapping, date)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 매핑 remainingSessions ≥ 1 여부 — null 은 0 취급.
     *
     * @param mapping 매핑
     * @return 잔여 회기가 1 이상이면 true
     */
    private boolean mappingHasRemainingSessions(ConsultantClientMapping mapping) {
        if (mapping == null) {
            return false;
        }
        Integer remaining = mapping.getRemainingSessions();
        return remaining != null && remaining >= 1;
    }

    /**
     * 가예약(effectiveTentative) 생성 시 현재 매핑에 OPEN 점유 일정이 있으면 fail-closed.
     *
     * <p>점유 SSOT: {@link ScheduleStatus#occupyingStatusesForProvisionalMapping()}
     * (BOOKED / TENTATIVE_PENDING_PAYMENT / CONFIRMED / IN_PROGRESS; COMPLETED·CANCELLED 제외).
     * 단회기 당일카드는 매 회기 새 매핑이므로 과거 COMPLETED(다른 mappingId·레거시 null mapping_id)는 이력이며 차단하지 않는다.
     * remainingSessions &gt; 0 이면 복수 스케줄 허용(의도적 예외).
     * 시간 슬롯 충돌({@link ScheduleStatus#occupiesTimeForConflictCheck()})과는 별도.</p>
     *
     * @param mapping resolve된 매핑 (null이면 스킵)
     * @throws IllegalStateException 현재 매핑 OPEN 점유 + rem &lt;= 0 (API 400)
     */
    private void assertProvisionalMappingNotAlreadyOccupied(ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getId() == null) {
            return;
        }
        int remaining = mapping.getRemainingSessions() != null ? mapping.getRemainingSessions() : 0;
        if (remaining > 0) {
            return;
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<ScheduleStatus> occupyingStatuses = ScheduleStatus.occupyingStatusesForProvisionalMapping();
        Long consultantId = mapping.getConsultant() != null ? mapping.getConsultant().getId() : null;
        Long clientId = mapping.getClient() != null ? mapping.getClient().getId() : null;
        // 현재 mapping_id 또는 legacy(null mapping_id + 동일 상담사·내담자) OPEN만.
        // 다른 mappingId 의 COMPLETED/OPEN 쌍 점유는 #991 범위 — 여기서 머지하지 않음.
        if (consultantId != null && clientId != null) {
            long forMapping = scheduleRepository.countOccupyingConsultationSchedulesForMapping(
                    tenantId, mapping.getId(), consultantId, clientId, occupyingStatuses);
            if (forMapping > 0) {
                throw new IllegalStateException(
                        ScheduleServiceUserFacingMessages.MSG_PROVISIONAL_ALREADY_HAS_SCHEDULE);
            }
            return;
        }
        List<Long> occupiedMappingIds = scheduleRepository.findDistinctMappingIdsWithOccupyingSchedules(
                tenantId, occupyingStatuses);
        if (occupiedMappingIds != null && occupiedMappingIds.contains(mapping.getId())) {
            throw new IllegalStateException(
                    ScheduleServiceUserFacingMessages.MSG_PROVISIONAL_ALREADY_HAS_SCHEDULE);
        }
    }

    @Override
    public boolean validateRemainingSessions(Long consultantId, Long clientId) {
        log.debug("📊 회기 수 검증: 상담사 {}, 내담자 {}", consultantId, clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        
        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantIdAndStatus(
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            tenantId, ConsultantClientMapping.MappingStatus.ACTIVE);
        
        for (ConsultantClientMapping mapping : activeMappings) {
            if (!mappingMatchesConsultantClientPair(mapping, consultantId, clientId)) {
                continue;
            }

            if (isInstitutionLinkPaymentTiming(mapping)) {
                log.debug("타기관 연계 매핑 — 회기 잔여 게이트 생략: mappingId={}", mapping.getId());
                return true;
            }
            Integer remainingSessions = mapping.getRemainingSessions();
            log.debug("남은 회기 수: mappingId={}, remaining={}", mapping.getId(), remainingSessions);
            if (remainingSessions != null && remainingSessions > 0) {
                return true;
            }
        }

        if (tryReopenLeftoverCancelledMappingForPair(tenantId, consultantId, clientId)) {
            return true;
        }

        // 옵션 B SAME_DAY_CARD: PENDING_PAYMENT + paymentTiming=SAME_DAY_CARD 매핑은 회기 부여 전이므로 검증 우회.
        // 결제 확정(checkoutSameDayCard)이 회기 부여 + 즉시 1회 차감을 책임진다.
        List<ConsultantClientMapping> pendingPaymentMappings = mappingRepository.findByTenantIdAndStatus(
                tenantId, ConsultantClientMapping.MappingStatus.PENDING_PAYMENT);
        for (ConsultantClientMapping mapping : pendingPaymentMappings) {
            if (mappingMatchesConsultantClientPair(mapping, consultantId, clientId)
                    && isSameDayCardPaymentTiming(mapping)) {
                log.debug("회기 검증 우회: status=PENDING_PAYMENT, paymentTiming=SAME_DAY_CARD, mappingId={}",
                        mapping.getId());
                return true;
            }
        }

        log.warn("활성 매칭을 찾을 수 없음: 상담사 {}, 내담자 {}", consultantId, clientId);
        return false;
    }


    @Override
    public LocalTime calculateEndTime(LocalTime startTime, ConsultationType consultationType) {
        int durationMinutes = consultationType.getDefaultDurationMinutes() + 10; // BREAK_TIME_MINUTES = 10
        return startTime.plus(durationMinutes, ChronoUnit.MINUTES);
    }

    @Override
    public LocalTime calculateEndTime(LocalTime startTime, int durationMinutes) {
        int totalMinutes = durationMinutes + 10; // BREAK_TIME_MINUTES = 10
        return startTime.plus(totalMinutes, ChronoUnit.MINUTES);
    }

    @Override
    public int calculateMaxConsultationTimePerDay(Long consultantId, LocalDate date) {
        int maxWorkMinutes = 8 * 60; // WORKDAY_TOTAL_HOURS = 8, MINUTES_PER_HOUR = 60
        
        List<Schedule> existingSchedules = findByConsultantIdAndDate(consultantId, date);
        int usedMinutes = existingSchedules.stream()
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            .filter(s -> ScheduleStatus.BOOKED.equals(s.getStatus()))
            .mapToInt(s -> {
                if (s.getStartTime() != null && s.getEndTime() != null) {
                    return (int) ChronoUnit.MINUTES.between(s.getStartTime(), s.getEndTime());
                }
                return 0;
            })
            .sum();
        
        return maxWorkMinutes - usedMinutes;
    }


    @Override
    public Map<String, Object> getConsultantScheduleStats(Long consultantId, LocalDate startDate, LocalDate endDate) {
        log.info("📊 상담사 스케줄 통계: ID {}, 기간 {} - {}", consultantId, startDate, endDate);
        
        List<Schedule> schedules = findByConsultantIdAndDateBetween(consultantId, startDate, endDate);
        
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalSchedules", schedules.size());
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        stats.put("bookedSchedules", schedules.stream().filter(s -> ScheduleStatus.BOOKED.equals(s.getStatus())).count());
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        stats.put("completedSchedules", schedules.stream().filter(s -> ScheduleStatus.COMPLETED.equals(s.getStatus())).count());
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        stats.put("cancelledSchedules", schedules.stream().filter(s -> ScheduleStatus.CANCELLED.equals(s.getStatus())).count());
        
        return stats;
    }

    @Override
    public Map<String, Object> getClientScheduleStats(Long clientId, LocalDate startDate, LocalDate endDate) {
        log.info("📊 내담자 스케줄 통계: ID {}, 기간 {} - {}", clientId, startDate, endDate);
        
        List<Schedule> schedules = findByClientIdAndDateBetween(clientId, startDate, endDate);
        
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalSchedules", schedules.size());
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        stats.put("bookedSchedules", schedules.stream().filter(s -> ScheduleStatus.BOOKED.equals(s.getStatus())).count());
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        stats.put("completedSchedules", schedules.stream().filter(s -> ScheduleStatus.COMPLETED.equals(s.getStatus())).count());
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        stats.put("cancelledSchedules", schedules.stream().filter(s -> ScheduleStatus.CANCELLED.equals(s.getStatus())).count());
        
        return stats;
    }

    @Override
    public Map<String, Object> getOverallScheduleStats(LocalDate startDate, LocalDate endDate) {
        log.info("📊 전체 스케줄 통계: 기간 {} - {}", startDate, endDate);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        
        List<Schedule> allSchedules = scheduleRepository.findByTenantIdAndDateBetween(tenantId, startDate, endDate);
        
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalSchedules", allSchedules.size());
        stats.put("bookedSchedules", allSchedules.stream().filter(s -> ScheduleStatus.BOOKED.name().equals(s.getStatus())).count());
        stats.put("completedSchedules", allSchedules.stream().filter(s -> ScheduleStatus.COMPLETED.name().equals(s.getStatus())).count());
        stats.put("cancelledSchedules", allSchedules.stream().filter(s -> ScheduleStatus.CANCELLED.name().equals(s.getStatus())).count());
        
        return stats;
    }


    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findSchedulesByUserRole(Long userId, String userRole) {
        log.info("🔐 권한 기반 스케줄 조회: 사용자 {}, 역할 {}", userId, userRole);

        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            return new ArrayList<>();
        }
        
        if (scheduleAdminSeesAllTenant(userId, userRole)) {
            log.info("👑 관리자 권한으로 모든 스케줄 조회");
            return scheduleRepository.findByTenantId(tenantId);
        } else if (scheduleUsesConsultantOwnScope(userId, userRole)) {
            log.info("👨‍⚕️ 상담사 권한으로 자신의 스케줄만 조회: {}", userId);
            return scheduleRepository.findByTenantIdAndConsultantId(tenantId, userId);
        } else {
            rejectUnsupportedScheduleQueryRole(userId, userRole);
            return new ArrayList<>();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<Schedule> findSchedulesByUserRoleAndDate(Long userId, String userRole, LocalDate date) {
        log.info("🔐 권한 기반 특정 날짜 스케줄 조회: 사용자 {}, 역할 {}, 날짜 {}", userId, userRole, date);

        String tenantId = TenantContextHolder.getRequiredTenantId();
        if (scheduleAdminSeesAllTenant(userId, userRole)) {
            return scheduleRepository.findByTenantIdAndDate(tenantId, date);
        } else if (scheduleUsesConsultantOwnScope(userId, userRole)) {
            return scheduleRepository.findByTenantIdAndConsultantIdAndDate(tenantId, userId, date);
        } else {
            rejectUnsupportedScheduleQueryRole(userId, userRole);
            return new ArrayList<>();
        }
    }

    @Override
    public List<Schedule> findSchedulesByUserRoleAndDateBetween(Long userId, String userRole, LocalDate startDate, LocalDate endDate) {
        log.info("🔐 권한 기반 날짜 범위 스케줄 조회: 사용자 {}, 역할 {}, 기간 {} ~ {}", userId, userRole, startDate, endDate);

        // 읽기 경로에서 autoCompleteExpiredSchedules write 루프 제외 (배치/POST /auto-complete 로 분리)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        if (scheduleAdminSeesAllTenant(userId, userRole)) {
            return scheduleRepository.findByTenantIdAndDateBetween(tenantId, startDate, endDate);
        } else if (scheduleUsesConsultantOwnScope(userId, userRole)) {
            return scheduleRepository.findByTenantIdAndConsultantIdAndDateBetween(tenantId, userId, startDate, endDate);
        } else {
            rejectUnsupportedScheduleQueryRole(userId, userRole);
            return new ArrayList<>();
        }
    }

    @Override
    public List<ScheduleResponse> findScheduleResponsesByUserRoleAndDate(
        Long userId, String userRole, LocalDate date) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<Schedule> schedules = findSchedulesByUserRoleAndDate(userId, userRole, date);
        Map<String, ConsultantClientMapping> mappingLookup =
                ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(tenantId, mappingRepository);
        return convertToScheduleDtosBatched(tenantId, schedules, mappingLookup);
    }

    @Override
    public List<ScheduleResponse> findScheduleResponsesByUserRoleAndDateBetween(
        Long userId, String userRole, LocalDate startDate, LocalDate endDate) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<Schedule> schedules = findSchedulesByUserRoleAndDateBetween(userId, userRole, startDate, endDate);
        Map<String, ConsultantClientMapping> mappingLookup =
                ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(tenantId, mappingRepository);
        return convertToScheduleDtosBatched(tenantId, schedules, mappingLookup);
    }

    @Override
    public Map<String, Object> getScheduleStatisticsForAdmin(String startDate, String endDate) {
        log.info("📊 관리자용 전체 스케줄 통계 조회 시작 - 시작일: {}, 종료일: {}", startDate, endDate);
        
        try {
            Map<String, Object> statistics = new HashMap<>();
            
            LocalDate start = startDate != null ? LocalDate.parse(startDate) : null;
            LocalDate end = endDate != null ? LocalDate.parse(endDate) : null;
            
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                throw new IllegalArgumentException("테넌트 정보가 없습니다. 로그아웃 후 다시 로그인해 주세요.");
            }
            
            log.info("📊 전체 스케줄 수 조회 중...");
            long totalSchedules;
            if (start != null && end != null) {
                totalSchedules = scheduleRepository.countByDateBetween(tenantId, start, end);
            } else if (start != null) {
                totalSchedules = scheduleRepository.countByDateGreaterThanEqual(tenantId, start);
            } else if (end != null) {
                totalSchedules = scheduleRepository.countByDateLessThanEqual(tenantId, end);
            } else {
                // 날짜 없음(FE 기본 호출): 테넌트 스코프 카운트 (전역 count() 금지)
                totalSchedules = scheduleRepository.countByTenantId(tenantId);
            }
            statistics.put("totalSchedules", totalSchedules);
            log.info("📊 전체 스케줄 수: {}", totalSchedules);
            
            log.info("📊 상태별 스케줄 수 조회 중...");
            long bookedSchedules, completedSchedules, cancelledSchedules, inProgressSchedules;
            
            if (start != null && end != null) {
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                bookedSchedules = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.BOOKED, start, end);
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                completedSchedules = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.COMPLETED, start, end);
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                cancelledSchedules = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.CANCELLED, start, end);
                inProgressSchedules = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.IN_PROGRESS, start, end);
            } else if (start != null) {
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                bookedSchedules = scheduleRepository.countByStatusAndDateGreaterThanEqual(tenantId, ScheduleStatus.BOOKED, start);
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                completedSchedules = scheduleRepository.countByStatusAndDateGreaterThanEqual(tenantId, ScheduleStatus.COMPLETED, start);
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                cancelledSchedules = scheduleRepository.countByStatusAndDateGreaterThanEqual(tenantId, ScheduleStatus.CANCELLED, start);
                inProgressSchedules = scheduleRepository.countByStatusAndDateGreaterThanEqual(tenantId, ScheduleStatus.IN_PROGRESS, start);
            } else if (end != null) {
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                bookedSchedules = scheduleRepository.countByStatusAndDateLessThanEqual(tenantId, ScheduleStatus.BOOKED, end);
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                completedSchedules = scheduleRepository.countByStatusAndDateLessThanEqual(tenantId, ScheduleStatus.COMPLETED, end);
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                cancelledSchedules = scheduleRepository.countByStatusAndDateLessThanEqual(tenantId, ScheduleStatus.CANCELLED, end);
                inProgressSchedules = scheduleRepository.countByStatusAndDateLessThanEqual(tenantId, ScheduleStatus.IN_PROGRESS, end);
            } else {
                // 날짜 없음(FE 기본 호출): enum 바인딩 (String .name() 금지 — JPQL 타입 불일치 500)
                bookedSchedules = scheduleRepository.countByStatus(tenantId, ScheduleStatus.BOOKED);
                completedSchedules = scheduleRepository.countByStatus(tenantId, ScheduleStatus.COMPLETED);
                cancelledSchedules = scheduleRepository.countByStatus(tenantId, ScheduleStatus.CANCELLED);
                inProgressSchedules = scheduleRepository.countByStatus(tenantId, ScheduleStatus.IN_PROGRESS);
            }
            
            statistics.put("bookedSchedules", bookedSchedules);
            statistics.put("completedSchedules", completedSchedules);
            statistics.put("cancelledSchedules", cancelledSchedules);
            statistics.put("inProgressSchedules", inProgressSchedules);
            
            log.info("📊 상태별 스케줄 수 - 예약: {}, 완료: {}, 취소: {}, 진행중: {}", 
                    bookedSchedules, completedSchedules, cancelledSchedules, inProgressSchedules);
            
            LocalDate today = LocalDate.now();
            log.info("📊 오늘의 통계 조회 중... (날짜: {})", today);
            long totalToday = scheduleRepository.countByDate(tenantId, today);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            long bookedToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.BOOKED);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            long completedToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.COMPLETED);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            long cancelledToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.CANCELLED);
            long inProgressToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.IN_PROGRESS);
            
            statistics.put("totalToday", totalToday);
            statistics.put("bookedToday", bookedToday);
            statistics.put("completedToday", completedToday);
            statistics.put("cancelledToday", cancelledToday);
            statistics.put("inProgressToday", inProgressToday);
            
            log.info("📊 오늘의 통계 - 총: {}, 예약: {}, 완료: {}, 취소: {}, 진행중: {}", 
                    totalToday, bookedToday, completedToday, cancelledToday, inProgressToday);
            
            log.info("📊 추가 상세 통계 조회 중...");
            
            LocalDate thisMonthStart = today.withDayOfMonth(1);
            LocalDate lastMonthStart = thisMonthStart.minusMonths(1);
            LocalDate lastMonthEnd = thisMonthStart.minusDays(1);
            
            long thisMonthClients = scheduleRepository.countDistinctClientsByDateBetween(tenantId, thisMonthStart, today);
            long lastMonthClients = scheduleRepository.countDistinctClientsByDateBetween(tenantId, lastMonthStart, lastMonthEnd);
            long clientGrowth = thisMonthClients - lastMonthClients;
            double clientGrowthRate = lastMonthClients > 0 ? ((double) clientGrowth / lastMonthClients) * 100 : 0;
            
            statistics.put("thisMonthClients", thisMonthClients);
            statistics.put("lastMonthClients", lastMonthClients);
            statistics.put("clientGrowth", clientGrowth);
            statistics.put("clientGrowthRate", Math.round(clientGrowthRate * 100.0) / 100.0);
            
            long thisMonthConsultants = scheduleRepository.countDistinctConsultantsByDateBetween(tenantId, thisMonthStart, today);
            long lastMonthConsultants = scheduleRepository.countDistinctConsultantsByDateBetween(tenantId, lastMonthStart, lastMonthEnd);
            long consultantGrowth = thisMonthConsultants - lastMonthConsultants;
            double consultantGrowthRate = lastMonthConsultants > 0 ? ((double) consultantGrowth / lastMonthConsultants) * 100 : 0;
            
            statistics.put("thisMonthConsultants", thisMonthConsultants);
            statistics.put("lastMonthConsultants", lastMonthConsultants);
            statistics.put("consultantGrowth", consultantGrowth);
            statistics.put("consultantGrowthRate", Math.round(consultantGrowthRate * 100.0) / 100.0);
            
            long totalSchedulesInPeriod = scheduleRepository.countByDateBetween(tenantId, thisMonthStart, today);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            long completedSchedulesInPeriod = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.COMPLETED, thisMonthStart, today);
            double completionRate = totalSchedulesInPeriod > 0 ? ((double) completedSchedulesInPeriod / totalSchedulesInPeriod) * 100 : 0;
            
            statistics.put("totalSchedulesInPeriod", totalSchedulesInPeriod);
            statistics.put("completedSchedulesInPeriod", completedSchedulesInPeriod);
            statistics.put("completionRate", Math.round(completionRate * 100.0) / 100.0);
            
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            long cancelledSchedulesInPeriod = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.CANCELLED, thisMonthStart, today);
            double cancellationRate = totalSchedulesInPeriod > 0 ? ((double) cancelledSchedulesInPeriod / totalSchedulesInPeriod) * 100 : 0;
            
            statistics.put("cancelledSchedulesInPeriod", cancelledSchedulesInPeriod);
            statistics.put("cancellationRate", Math.round(cancellationRate * 100.0) / 100.0);
            
            LocalDate weekAgo = today.minusDays(7);
            long weeklySchedules = scheduleRepository.countByDateBetween(tenantId, weekAgo, today);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            long weeklyCompleted = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.COMPLETED, weekAgo, today);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            long weeklyCancelled = scheduleRepository.countByStatusAndDateBetween(tenantId, ScheduleStatus.CANCELLED, weekAgo, today);
            
            statistics.put("weeklySchedules", weeklySchedules);
            statistics.put("weeklyCompleted", weeklyCompleted);
            statistics.put("weeklyCancelled", weeklyCancelled);
            
            log.info("📊 상세 통계 - 이번달 내담자: {} (증감: {}), 이번달 상담사: {} (증감: {}), 완료율: {}%, 취소율: {}%", 
                    thisMonthClients, clientGrowth, thisMonthConsultants, consultantGrowth, completionRate, cancellationRate);
            
            log.info("✅ 관리자용 스케줄 통계 조회 완료: 총 {}개 스케줄", totalSchedules);
            return statistics;
            
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("❌ 관리자용 스케줄 통계 조회 실패: {}", e.getMessage(), e);
            throw new RuntimeException("통계 조회 중 오류가 발생했습니다: " + e.getMessage(), e);
        }
    }

     /**
     * 오늘의 스케줄 통계 조회
     */
    @Override
    public Map<String, Object> getTodayScheduleStatistics() {
        log.info("📊 오늘의 스케줄 통계 조회");
        
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("❌ 테넌트 컨텍스트 없음 - 오늘 통계 빈 결과 반환");
            Map<String, Object> empty = new HashMap<>();
            empty.put("totalToday", 0L);
            empty.put("completedToday", 0L);
            empty.put("inProgressToday", 0L);
            empty.put("cancelledToday", 0L);
            empty.put("bookedToday", 0L);
            empty.put("confirmedToday", 0L);
            empty.put("bookedGrowthRate", 0.0);
            empty.put("totalUsersGrowthRate", 0.0);
            return empty;
        }
        LocalDate today = LocalDate.now();
        Map<String, Object> statistics = new HashMap<>();
        
        long totalToday = scheduleRepository.countByDate(tenantId, today);
        statistics.put("totalToday", totalToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long completedToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.COMPLETED);
        statistics.put("completedToday", completedToday);
        
        long inProgressToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.IN_PROGRESS);
        statistics.put("inProgressToday", inProgressToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long cancelledToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.CANCELLED);
        statistics.put("cancelledToday", cancelledToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long bookedToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.BOOKED);
        statistics.put("bookedToday", bookedToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long confirmedToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.CONFIRMED);
        statistics.put("confirmedToday", confirmedToday);

        // 전주 동일 요일 대비 예약 건수 증감 (KPI 배지용)
        LocalDate lastWeekSameDay = today.minusWeeks(1);
        long lastWeekBooked = scheduleRepository.countByDateAndStatus(tenantId, lastWeekSameDay, ScheduleStatus.BOOKED);
        double bookedGrowthRate = lastWeekBooked > 0
                ? Math.round(((double) (bookedToday - lastWeekBooked) / lastWeekBooked * 100.0) * 10.0) / 10.0
                : (bookedToday > 0 ? 100.0 : 0.0);
        statistics.put("bookedGrowthRate", bookedGrowthRate);

        // 총 사용자(상담사+내담자) 증감률: 전일 0시 시점 대비 (KPI 배지용)
        double totalUsersGrowthRate = computeTotalUsersGrowthRate(tenantId);
        statistics.put("totalUsersGrowthRate", totalUsersGrowthRate);
        
        log.info("✅ 오늘의 스케줄 통계 조회 완료: 총 {}개, 완료 {}개, 진행중 {}개, 취소 {}개, 예약 {}개, 확인 {}개, 예약증감 {}%, 사용자증감 {}%", 
                totalToday, completedToday, inProgressToday, cancelledToday, bookedToday, confirmedToday, bookedGrowthRate, totalUsersGrowthRate);
        
        return statistics;
    }
    
     /**
     * 테넌트별 오늘의 스케줄 통계 조회
     */
    @Override
    public Map<String, Object> getTodayScheduleStatisticsByTenant(String tenantId) {
        log.info("📊 테넌트별 오늘의 스케줄 통계 조회 - 테넌트 ID: {}", tenantId);
        
        LocalDate today = LocalDate.now();
        Map<String, Object> statistics = new HashMap<>();
        
        long totalToday = scheduleRepository.countByTenantIdAndDate(tenantId, today);
        statistics.put("totalToday", totalToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long completedToday = scheduleRepository.countByTenantIdAndDateAndStatus(tenantId, today, ScheduleStatus.COMPLETED);
        statistics.put("completedToday", completedToday);
        
        long inProgressToday = scheduleRepository.countByDateAndStatus(tenantId, today, ScheduleStatus.IN_PROGRESS);
        statistics.put("inProgressToday", inProgressToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long cancelledToday = scheduleRepository.countByTenantIdAndDateAndStatus(tenantId, today, ScheduleStatus.CANCELLED);
        statistics.put("cancelledToday", cancelledToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long bookedToday = scheduleRepository.countByTenantIdAndDateAndStatus(tenantId, today, ScheduleStatus.BOOKED);
        statistics.put("bookedToday", bookedToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long confirmedToday = scheduleRepository.countByTenantIdAndDateAndStatus(tenantId, today, ScheduleStatus.CONFIRMED);
        statistics.put("confirmedToday", confirmedToday);

        LocalDate lastWeekSameDay = today.minusWeeks(1);
        long lastWeekBooked = scheduleRepository.countByTenantIdAndDateAndStatus(tenantId, lastWeekSameDay, ScheduleStatus.BOOKED);
        double bookedGrowthRate = lastWeekBooked > 0
                ? Math.round(((double) (bookedToday - lastWeekBooked) / lastWeekBooked * 100.0) * 10.0) / 10.0
                : (bookedToday > 0 ? 100.0 : 0.0);
        statistics.put("bookedGrowthRate", bookedGrowthRate);

        // 총 사용자(상담사+내담자) 증감률: 전일 0시 시점 대비 (KPI 배지용)
        double totalUsersGrowthRate = computeTotalUsersGrowthRate(tenantId);
        statistics.put("totalUsersGrowthRate", totalUsersGrowthRate);
        
        log.info("📊 테넌트별 오늘의 통계 - 테넌트: {}, 총: {}, 완료: {}, 진행중: {}, 취소: {}, 예약: {}, 확인: {}, 예약증감: {}%, 사용자증감: {}%", 
                tenantId, totalToday, completedToday, inProgressToday, cancelledToday, bookedToday, confirmedToday, bookedGrowthRate, totalUsersGrowthRate);
        
        return statistics;
    }

    /**
     * 총 사용자(상담사+내담자) 수 전일 0시 대비 증감률 계산.
     * 비교 시점(전일 0시) 이전 생성 건수와 현재 건수를 비교해 증가율 반환. 비교 데이터 없으면 0.0.
     *
     * @param tenantId 테넌트 UUID (필수)
     * @return 증감률 (소수점 1자리, 비교 불가 시 0.0)
     */
    private double computeTotalUsersGrowthRate(String tenantId) {
        if (tenantId == null || tenantId.isEmpty()) {
            return 0.0;
        }
        try {
            LocalDateTime todayStart = LocalDate.now().atStartOfDay();
            long currentConsultants = consultantRepository.countByTenantId(tenantId);
            long currentClients = clientRepository.countByTenantId(tenantId);
            long currentTotal = currentConsultants + currentClients;
            long previousConsultants = consultantRepository.countByTenantIdAndIsDeletedFalseAndCreatedAtBefore(tenantId, todayStart);
            long previousClients = clientRepository.countByTenantIdAndIsDeletedFalseAndCreatedAtBefore(tenantId, todayStart);
            long previousTotal = previousConsultants + previousClients;
            if (previousTotal <= 0) {
                return 0.0;
            }
            return Math.round(((double) (currentTotal - previousTotal) / previousTotal * 100.0) * 10.0) / 10.0;
        } catch (Exception e) {
            log.warn("총 사용자 증감률 계산 스킵: tenantId={}, {}", tenantId, e.getMessage());
            return 0.0;
        }
    }
    
    @Override
    public List<Map<String, Object>> getConsultantWeeklyTrend(Long consultantId, int lastWeeks) {
        log.info("📊 상담사 주간 상담 추이 조회 - 상담사 ID: {}, 주간: {}, tenantId={}", consultantId, lastWeeks, TenantContextHolder.getTenantId());
        
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("❌ 테넌트 컨텍스트 없음 - 빈 통계 반환. consultantId={}", consultantId);
            return new ArrayList<>();
        }
        
        List<Map<String, Object>> weeklyData = new ArrayList<>();
        LocalDate now = LocalDate.now();
        for (int i = lastWeeks - 1; i >= 0; i--) {
            LocalDate weekEnd = now.minusWeeks(i);
            LocalDate weekStart = weekEnd.minusDays(6);
            
            long completedCount = scheduleRepository.countByStatusAndDateBetweenAndConsultantId(
                    tenantId, ScheduleStatus.COMPLETED, weekStart, weekEnd, consultantId);
            
            Map<String, Object> row = new HashMap<>();
            row.put("period", weekEnd.format(java.time.format.DateTimeFormatter.ofPattern("MM/dd")));
            row.put("completedCount", completedCount);
            weeklyData.add(row);
        }
        log.info("✅ 상담사 주간 상담 추이 조회 완료: {}주", weeklyData.size());
        return weeklyData;
    }

     /**
     * 특정 상담사의 오늘의 스케줄 통계 조회
     */
    @Override
    public Map<String, Object> getTodayScheduleStatisticsByConsultant(Long consultantId) {
        log.info("📊 상담사 오늘의 스케줄 통계 조회 - 상담사 ID: {}, tenantId={}", consultantId, TenantContextHolder.getTenantId());
        
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("❌ 테넌트 컨텍스트 없음 - 빈 통계 반환. consultantId={}", consultantId);
            Map<String, Object> empty = new HashMap<>();
            empty.put("totalToday", 0L);
            empty.put("completedToday", 0L);
            empty.put("inProgressToday", 0L);
            empty.put("cancelledToday", 0L);
            empty.put("bookedToday", 0L);
            empty.put("confirmedToday", 0L);
            return empty;
        }
        LocalDate today = LocalDate.now();
        Map<String, Object> statistics = new HashMap<>();
        
        long totalToday = scheduleRepository.countByDateAndConsultantId(tenantId, today, consultantId);
        statistics.put("totalToday", totalToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long completedToday = scheduleRepository.countByDateAndStatusAndConsultantId(tenantId, today, ScheduleStatus.COMPLETED, consultantId);
        statistics.put("completedToday", completedToday);
        
        long inProgressToday = scheduleRepository.countByDateAndStatusAndConsultantId(
                tenantId, today, ScheduleStatus.IN_PROGRESS, consultantId);
        statistics.put("inProgressToday", inProgressToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long cancelledToday = scheduleRepository.countByDateAndStatusAndConsultantId(tenantId, today, ScheduleStatus.CANCELLED, consultantId);
        statistics.put("cancelledToday", cancelledToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long bookedToday = scheduleRepository.countByDateAndStatusAndConsultantId(tenantId, today, ScheduleStatus.BOOKED, consultantId);
        statistics.put("bookedToday", bookedToday);
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        long confirmedToday = scheduleRepository.countByDateAndStatusAndConsultantId(tenantId, today, ScheduleStatus.CONFIRMED, consultantId);
        statistics.put("confirmedToday", confirmedToday);
        
        log.info("✅ 상담사 오늘의 스케줄 통계 조회 완료 - 상담사 ID: {}, 총 {}개, 완료 {}개, 진행중 {}개, 취소 {}개, 예약 {}개, 확인 {}개", 
                consultantId, totalToday, completedToday, inProgressToday, cancelledToday, bookedToday, confirmedToday);
        
        return statistics;
    }


     /**
     * 시간 겹침 여부 확인
     */
    private boolean isTimeOverlapping(LocalTime start1, LocalTime end1, LocalTime start2, LocalTime end2) {
        return start1.isBefore(end2) && start2.isBefore(end1);
    }

     /**
     * 시간 간격이 너무 가까운지 확인 (최소 10분 간격 필요)
     */
    private boolean isTimeTooClose(LocalTime start1, LocalTime end1, LocalTime start2, LocalTime end2) {
        if (end1.isBefore(start2)) {
            long gapMinutes = ChronoUnit.MINUTES.between(end1, start2);
            return gapMinutes < 10; // BREAK_TIME_MINUTES = 10
        }
        
        if (end2.isBefore(start1)) {
            long gapMinutes = ChronoUnit.MINUTES.between(end2, start1);
            return gapMinutes < 10; // BREAK_TIME_MINUTES = 10
        }
        
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Integer reorderOccupyingSessionSequences(ConsultantClientMapping mapping, Schedule focus) {
        ConsultantClientMapping resolved = resolveMappingForSequenceReorder(mapping, focus);
        if (resolved == null) {
            return null;
        }
        return planOccupyingSessionSequences(resolved, focus, true, false);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ScheduleReassignMappingResponse reassignScheduleMapping(
            Long scheduleId, Long targetMappingId, String reason, Long actorUserId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        String trimmedReason = requireReassignReason(reason);
        Schedule schedule = requireScheduleForReassign(tenantId, scheduleId);
        Long originMappingId = schedule.getMappingId();
        ConsultantClientMapping origin = loadOriginMappingForReassign(tenantId, schedule, originMappingId);
        ConsultantClientMapping target = requireEligibleReassignTarget(
                tenantId, schedule, originMappingId, targetMappingId);
        Long replacementForScheduleId = MonthlySubscriptionBookingGuard.requireBookable(
                mappingRepository, scheduleRepository, tenantId, target, schedule.getDate(), scheduleId);

        String originBeforeJson = serializeSessionSnapshot(origin);
        String targetBeforeJson = serializeSessionSnapshot(target);

        boolean shouldRestore = origin != null && scheduleConsumedSessionOnMapping(origin, schedule);
        restoreSessionForMappingIfDeducted(schedule);
        if (shouldRestore && schedule.getSessionSequence() != null) {
            throw new IllegalStateException("원 매핑 회기 복원에 실패했습니다. scheduleId=" + scheduleId);
        }
        if (origin != null && origin.getId() != null) {
            origin = mappingRepository.findByTenantIdAndId(tenantId, origin.getId())
                    .orElse(origin);
        }

        schedule.setSessionSequence(null);
        schedule.setMappingId(target.getId());
        schedule.setReplacementForScheduleId(replacementForScheduleId);
        scheduleRepository.save(schedule);
        syncClientScheduleNotesMapping(tenantId, scheduleId, target.getId());

        Integer rem = target.getRemainingSessions();
        if (rem == null || rem < 1) {
            throw new IllegalStateException(ScheduleServiceUserFacingMessages.MSG_REASSIGN_MAPPING_TARGET_INVALID);
        }
        // 회기 불변식 깨진 매핑은 useSession/sync 전 400으로 차단 (500 RuntimeException 방지)
        MappingSessionCountInvariant.assertInvariant(target);
        if (origin != null) {
            MappingSessionCountInvariant.assertInvariant(origin);
        }
        Integer remBefore = target.getRemainingSessions();
        Integer usedBefore = target.getUsedSessions();
        Integer assignedSequence = planOccupyingSessionSequences(target, schedule, true, true);
        if (assignedSequence == null) {
            throw new IllegalStateException(
                    "대상 매핑 회차 부여에 실패했습니다. targetMappingId=" + target.getId());
        }
        target.useSession();
        mappingRepository.save(target);
        if (schedule.getConsultantId() != null && schedule.getClientId() != null) {
            sessionSyncService.syncAfterSessionUsage(
                    target.getId(), schedule.getConsultantId(), schedule.getClientId());
        }

        if (origin != null && origin.getId() != null && !origin.getId().equals(target.getId())) {
            planOccupyingSessionSequences(origin, null, true, false);
            origin = mappingRepository.findByTenantIdAndId(tenantId, origin.getId()).orElse(origin);
        }
        target = mappingRepository.findByTenantIdAndId(tenantId, target.getId()).orElse(target);
        schedule = scheduleRepository.findByTenantIdAndId(tenantId, scheduleId).orElse(schedule);

        recordReassignMappingHistory(
                tenantId,
                origin,
                target,
                schedule,
                originBeforeJson,
                targetBeforeJson,
                actorUserId,
                trimmedReason);
        // MAPPING_REASSIGNED 1행만 — SESSION_DEDUCTED 중복 기록 금지(회기 차감은 재배정 스냅샷에 포함).
        recordClientMappingReassigned(schedule, originMappingId, target,
                originBeforeJson, targetBeforeJson, remBefore, usedBefore, trimmedReason);

        // 자동취소 없음. UI 힌트만: 원 배정이 결제대기로 비면(used=0) 취소 권장.
        boolean cancelRecommended = isCancelRecommendedForEmptiedPendingOrigin(
                origin, origin != null ? origin.getUsedSessions() : null);

        log.info("일정 배정 변경(회기 정정): scheduleId={}, originMappingId={}, targetMappingId={}, "
                        + "sessionSequence={}, cancelRecommended={}",
                scheduleId, originMappingId, target.getId(), schedule.getSessionSequence(), cancelRecommended);

        return ScheduleReassignMappingResponse.builder()
                .scheduleId(scheduleId)
                .originMappingId(originMappingId)
                .targetMappingId(target.getId())
                .sessionSequence(schedule.getSessionSequence())
                .originTotalSessions(origin != null ? origin.getTotalSessions() : null)
                .originUsedSessions(origin != null ? origin.getUsedSessions() : null)
                .originRemainingSessions(origin != null ? origin.getRemainingSessions() : null)
                .targetTotalSessions(target.getTotalSessions())
                .targetUsedSessions(target.getUsedSessions())
                .targetRemainingSessions(target.getRemainingSessions())
                .targetPackageName(target.getPackageName())
                .cancelRecommended(cancelRecommended)
                .build();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<ScheduleReassignMappingCandidateResponse> findReassignMappingCandidates(Long scheduleId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Schedule schedule = requireScheduleForReassign(tenantId, scheduleId);
        Long consultantId = schedule.getConsultantId();
        Long clientId = schedule.getClientId();
        if (consultantId == null || clientId == null) {
            return List.of();
        }
        Long originMappingId = schedule.getMappingId();
        List<ConsultantClientMapping> mappings =
                mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        tenantId, consultantId, clientId);
        if (mappings == null) {
            mappings = new ArrayList<>();
        } else {
            mappings = new ArrayList<>(mappings);
        }
        ensureOriginMappingIncluded(tenantId, originMappingId, mappings);
        if (mappings.isEmpty()) {
            return List.of();
        }
        List<ScheduleReassignMappingCandidateResponse> candidates = new ArrayList<>();
        for (ConsultantClientMapping mapping : mappings) {
            candidates.add(toReassignCandidateResponse(mapping, originMappingId, schedule,
                    MonthlySubscriptionBookingGuard.findWeekBlockReason(
                            mappingRepository, scheduleRepository, tenantId, mapping, schedule.getDate(), scheduleId)));
        }
        return candidates;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public List<ScheduleReassignMappingHistoryResponse> findReassignMappingHistory(Long scheduleId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Schedule schedule = requireScheduleForReassign(tenantId, scheduleId);
        Long consultantId = schedule.getConsultantId();
        Long clientId = schedule.getClientId();
        if (consultantId == null || clientId == null) {
            return List.of();
        }
        List<ConsultantClientMapping> pairMappings =
                mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        tenantId, consultantId, clientId);
        ensureOriginMappingIncluded(tenantId, schedule.getMappingId(), pairMappings);
        List<Long> mappingIds = pairMappings.stream()
                .filter(Objects::nonNull)
                .map(ConsultantClientMapping::getId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (mappingIds.isEmpty()) {
            return List.of();
        }
        Map<Long, String> packageNameByMappingId = pairMappings.stream()
                .filter(m -> m != null && m.getId() != null)
                .collect(Collectors.toMap(
                        ConsultantClientMapping::getId,
                        m -> m.getPackageName() != null ? m.getPackageName() : "",
                        (a, b) -> a,
                        LinkedHashMap::new));
        // IN+OUT는 동일 변경의 쌍이므로 응답은 IN 1행만(변경 1건=1행). 고아 OUT만 fallback.
        List<ConsultantClientMappingHistory> rows =
                consultantClientMappingHistoryService.findByTenantIdAndMappingIdsAndEventTypes(
                        tenantId,
                        mappingIds,
                        EnumSet.of(
                                MappingHistoryEventType.SESSION_REASSIGN_IN,
                                MappingHistoryEventType.SESSION_REASSIGN_OUT));
        List<ConsultantClientMappingHistory> displayRows = selectReassignHistoryDisplayRows(rows);
        Map<Long, String> actorNames = resolveActorNames(
                tenantId,
                displayRows.stream()
                        .map(ConsultantClientMappingHistory::getTriggeredByUserId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
        List<ScheduleReassignMappingHistoryResponse> result = new ArrayList<>();
        for (ConsultantClientMappingHistory row : displayRows) {
            result.add(toReassignHistoryResponse(row, packageNameByMappingId, actorNames));
        }
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public ScheduleReassignMappingPreviewResponse previewReassignMapping(
            Long scheduleId, Long targetMappingId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Schedule schedule = requireScheduleForReassign(tenantId, scheduleId);
        Long originMappingId = schedule.getMappingId();
        ConsultantClientMapping origin = loadOriginMappingForReassign(tenantId, schedule, originMappingId);
        ConsultantClientMapping target = requireEligibleReassignTarget(
                tenantId, schedule, originMappingId, targetMappingId);
        String weekBlockReason = MonthlySubscriptionBookingGuard.findWeekBlockReason(
                mappingRepository, scheduleRepository, tenantId, target, schedule.getDate(), scheduleId);
        if (weekBlockReason != null) {
            throw new IllegalStateException(weekBlockReason);
        }

        boolean wouldRestore = origin != null && scheduleConsumedSessionOnMapping(origin, schedule);
        int originUsed = origin != null && origin.getUsedSessions() != null ? origin.getUsedSessions() : 0;
        int originRem = origin != null && origin.getRemainingSessions() != null
                ? origin.getRemainingSessions() : 0;
        if (wouldRestore) {
            originUsed = Math.max(0, originUsed - 1);
            originRem = originRem + 1;
        }
        int targetUsed = target.getUsedSessions() != null ? target.getUsedSessions() : 0;
        int targetRem = target.getRemainingSessions() != null ? target.getRemainingSessions() : 0;

        Long previousMappingId = schedule.getMappingId();
        Integer previousSequence = schedule.getSessionSequence();
        Integer plannedSequence;
        try {
            // 미리보기: 복원·이동 후(회차 해제·대상 매핑 라벨) 부여될 회차만 계산. 영속화하지 않는다.
            schedule.setMappingId(target.getId());
            schedule.setSessionSequence(null);
            plannedSequence = planOccupyingSessionSequences(target, schedule, false, true);
        } finally {
            schedule.setMappingId(previousMappingId);
            schedule.setSessionSequence(previousSequence);
        }
        boolean cancelRecommended = isCancelRecommendedForEmptiedPendingOrigin(origin, originUsed);

        return ScheduleReassignMappingPreviewResponse.builder()
                .scheduleId(scheduleId)
                .originMappingId(originMappingId)
                .targetMappingId(target.getId())
                .sessionWouldRestoreOnOrigin(wouldRestore)
                .plannedSessionSequence(plannedSequence)
                .originRemainingAfter(originRem)
                .originUsedAfter(originUsed)
                .targetRemainingAfter(Math.max(0, targetRem - 1))
                .targetUsedAfter(targetUsed + 1)
                .originTotalSessions(origin != null ? origin.getTotalSessions() : null)
                .targetTotalSessions(target.getTotalSessions())
                .cancelRecommended(cancelRecommended)
                .build();
    }

    /**
     * 원 배정이 결제대기(PENDING_PAYMENT)이면서 사용 회기가 0이면 취소 권장 UI 힌트.
     *
     * <p>자동 취소는 하지 않는다. ACTIVE 등 잔여만 남은 경우는 false.</p>
     *
     * @param origin 원 매핑(없으면 false)
     * @param usedSessionsAfter 이동·복원 후 usedSessions
     * @return 취소 권장이면 true
     */
    private static boolean isCancelRecommendedForEmptiedPendingOrigin(
            ConsultantClientMapping origin, Integer usedSessionsAfter) {
        if (origin == null) {
            return false;
        }
        if (origin.getStatus() != MappingStatus.PENDING_PAYMENT) {
            return false;
        }
        int used = usedSessionsAfter != null ? usedSessionsAfter : 0;
        return used == 0;
    }

    /**
     * 배정 변경 사유 필수·공백 불가.
     *
     * @param reason 요청 사유
     * @return trim 된 사유
     */
    private static String requireReassignReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException(
                    ScheduleServiceUserFacingMessages.MSG_REASSIGN_MAPPING_REASON_REQUIRED);
        }
        return reason.trim();
    }

    /**
     * 테넌트 범위 일정 로드. 취소된 일정은 배정 변경 불가(완료·과거는 허용).
     *
     * @param tenantId 테넌트 ID
     * @param scheduleId 일정 ID
     * @return 일정
     */
    private Schedule requireScheduleForReassign(String tenantId, Long scheduleId) {
        if (scheduleId == null) {
            throw new IllegalArgumentException(ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND);
        }
        Schedule schedule = scheduleRepository.findByTenantIdAndId(tenantId, scheduleId)
                .orElseThrow(() -> new IllegalArgumentException(
                        ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND));
        if (schedule.getStatus() == ScheduleStatus.CANCELLED) {
            throw new IllegalArgumentException(
                    ScheduleServiceUserFacingMessages.MSG_REASSIGN_MAPPING_CANCELLED_DENIED);
        }
        return schedule;
    }

    /**
     * 원 매핑 로드. mappingId 없으면 null(복원 skip).
     *
     * @param tenantId 테넌트 ID
     * @param schedule 일정
     * @param originMappingId 원 매핑 ID
     * @return 원 매핑 또는 null
     */
    private ConsultantClientMapping loadOriginMappingForReassign(
            String tenantId, Schedule schedule, Long originMappingId) {
        if (originMappingId == null) {
            return null;
        }
        return mappingRepository.findByTenantIdAndId(tenantId, originMappingId).orElse(null);
    }

    /**
     * 배정 변경 대상 매핑 검증: ACTIVE, remaining ≥ 1, 동일 상담사·내담자, 원과 다름.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 일정
     * @param originMappingId 원 매핑 ID
     * @param targetMappingId 대상 매핑 ID
     * @return 대상 매핑
     */
    private ConsultantClientMapping requireEligibleReassignTarget(
            String tenantId, Schedule schedule, Long originMappingId, Long targetMappingId) {
        if (targetMappingId == null) {
            throw new IllegalArgumentException(
                    ScheduleServiceUserFacingMessages.MSG_REASSIGN_MAPPING_TARGET_NOT_FOUND);
        }
        if (originMappingId != null && originMappingId.equals(targetMappingId)) {
            throw new IllegalArgumentException(
                    ScheduleServiceUserFacingMessages.MSG_REASSIGN_MAPPING_SAME_TARGET);
        }
        ConsultantClientMapping target = mappingRepository.findByTenantIdAndId(tenantId, targetMappingId)
                .orElseThrow(() -> new IllegalArgumentException(
                        ScheduleServiceUserFacingMessages.MSG_REASSIGN_MAPPING_TARGET_NOT_FOUND));
        if (!isEligibleReassignCandidate(target, originMappingId, schedule)) {
            throw new IllegalArgumentException(
                    ScheduleServiceUserFacingMessages.MSG_REASSIGN_MAPPING_TARGET_INVALID);
        }
        return target;
    }

    /**
     * 후보·대상 공통 적격성: ACTIVE, rem ≥ 1, 동일 상담사·내담자, 원 매핑 제외.
     *
     * @param mapping 후보 매핑
     * @param originMappingId 원 매핑 ID
     * @param schedule 옮길 일정 (월 정액은 상담일이 이용 기간 안이어야 한다)
     * @return 적격이면 true
     */
    private static boolean isEligibleReassignCandidate(
            ConsultantClientMapping mapping,
            Long originMappingId,
            Schedule schedule) {
        if (mapping == null || mapping.getId() == null) {
            return false;
        }
        Long consultantId = schedule.getConsultantId();
        Long clientId = schedule.getClientId();
        if (originMappingId != null && originMappingId.equals(mapping.getId())) {
            return false;
        }
        if (mapping.getStatus() != MappingStatus.ACTIVE) {
            return false;
        }
        Integer remaining = mapping.getRemainingSessions();
        if (remaining == null || remaining < 1) {
            return false;
        }
        Long mappingConsultantId = mapping.getConsultant() != null ? mapping.getConsultant().getId() : null;
        Long mappingClientId = mapping.getClient() != null ? mapping.getClient().getId() : null;
        if (consultantId == null || clientId == null
                || !consultantId.equals(mappingConsultantId)
                || !clientId.equals(mappingClientId)) {
            return false;
        }
        return MonthlySubscriptionMappingResolver.isUsableOn(mapping, schedule.getDate());
    }

    /**
     * 원 매핑이 쌍 조회 결과에 없으면 목록 앞에 추가한다.
     *
     * @param tenantId 테넌트 ID
     * @param originMappingId 원 매핑 ID
     * @param mappings 후보 목록(가변)
     */
    private void ensureOriginMappingIncluded(
            String tenantId, Long originMappingId, List<ConsultantClientMapping> mappings) {
        if (originMappingId == null) {
            return;
        }
        boolean alreadyPresent = mappings.stream()
                .anyMatch(m -> m != null && originMappingId.equals(m.getId()));
        if (alreadyPresent) {
            return;
        }
        mappingRepository.findByTenantIdAndId(tenantId, originMappingId).ifPresent(origin -> {
            mappings.add(0, origin);
        });
    }

    /**
     * 후보 응답 DTO 변환. 적격·부적격·원 배정을 모두 포함한다.
     *
     * @param mapping 매핑
     * @param originMappingId 원 매핑 ID
     * @param schedule 옮길 일정
     * @param weekBlockReason 월 정액이고 같은 주에 예약할 수 없으면 그 사유, 아니면 null
     * @return 후보 DTO
     */
    private static ScheduleReassignMappingCandidateResponse toReassignCandidateResponse(
            ConsultantClientMapping mapping,
            Long originMappingId,
            Schedule schedule,
            String weekBlockReason) {
        Long consultantId = mapping.getConsultant() != null ? mapping.getConsultant().getId() : null;
        Long clientId = mapping.getClient() != null ? mapping.getClient().getId() : null;
        boolean current = originMappingId != null && originMappingId.equals(mapping.getId());
        boolean eligible = isEligibleReassignCandidate(mapping, originMappingId, schedule);
        boolean selectable = eligible && weekBlockReason == null;
        String blockReason = eligible
                ? weekBlockReason : resolveReassignBlockReason(mapping, current, schedule.getDate());
        return ScheduleReassignMappingCandidateResponse.builder()
                .mappingId(mapping.getId())
                .clientId(clientId)
                .consultantId(consultantId)
                .status(mapping.getStatus() != null ? mapping.getStatus().name() : null)
                .packageName(mapping.getPackageName())
                .totalSessions(mapping.getTotalSessions())
                .usedSessions(mapping.getUsedSessions())
                .remainingSessions(mapping.getRemainingSessions())
                .sessionSequence(schedule.getSessionSequence())
                .selectable(selectable)
                .blockReason(blockReason)
                .current(current)
                .build();
    }

    /**
     * 선택 불가 사유(시안 SSOT). 원 배정·환불·일시중지·결제대기·소진·잔여 0 순.
     *
     * @param mapping 매핑
     * @param current 원 배정 여부
     * @param scheduleDate 상담일
     * @return 한글 사유
     */
    private static String resolveReassignBlockReason(
            ConsultantClientMapping mapping, boolean current, LocalDate scheduleDate) {
        if (current) {
            return ScheduleServiceUserFacingMessages.MSG_REASSIGN_CANDIDATE_CURRENT;
        }
        if (isRefundedReassignCandidate(mapping)) {
            return ScheduleServiceUserFacingMessages.MSG_REASSIGN_CANDIDATE_REFUNDED;
        }
        MappingStatus status = mapping != null ? mapping.getStatus() : null;
        if (status == MappingStatus.SUSPENDED) {
            return ScheduleServiceUserFacingMessages.MSG_REASSIGN_CANDIDATE_SUSPENDED;
        }
        // 결제 전·입금 대기(DEPOSIT_PENDING)는 잔여 회기보다 상태 분기를 우선한다.
        if (status == MappingStatus.PENDING_PAYMENT
                || status == MappingStatus.DEPOSIT_PENDING) {
            return ScheduleServiceUserFacingMessages.MSG_REASSIGN_CANDIDATE_PENDING_PAYMENT;
        }
        if (status == MappingStatus.SESSIONS_EXHAUSTED
                || status == MappingStatus.TERMINATED
                || status == MappingStatus.INACTIVE) {
            return ScheduleServiceUserFacingMessages.MSG_REASSIGN_CANDIDATE_EXHAUSTED;
        }
        if (mapping != null && mapping.isUsagePeriodDeferred()) {
            return MonthlySubscriptionMessages.MSG_DEFERRED_NOT_BOOKABLE;
        }
        if (mapping != null && !MonthlySubscriptionMappingResolver.isUsableOn(mapping, scheduleDate)) {
            return MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD;
        }
        return ScheduleServiceUserFacingMessages.MSG_REASSIGN_CANDIDATE_NO_REMAINING;
    }

    /**
     * 전액 환불 배정 여부. SSOT: CANCELLED + paymentStatus REFUNDED (또는 REFUNDED만).
     *
     * @param mapping 매핑
     * @return 환불이면 true
     */
    private static boolean isRefundedReassignCandidate(ConsultantClientMapping mapping) {
        if (mapping == null) {
            return false;
        }
        if (mapping.getPaymentStatus() == ConsultantClientMapping.PaymentStatus.REFUNDED) {
            return true;
        }
        return mapping.getStatus() == MappingStatus.CANCELLED;
    }

    /**
     * 원·대상 매핑에 배정 변경 이력 기록. 실패해도 부모 트랜잭션을 깨지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param origin 원 매핑(nullable)
     * @param target 대상 매핑
     * @param schedule 일정
     * @param originBeforeJson 원 before 스냅샷
     * @param targetBeforeJson 대상 before 스냅샷
     * @param actorUserId actor
     * @param reason 사유
     */
    private void recordReassignMappingHistory(
            String tenantId,
            ConsultantClientMapping origin,
            ConsultantClientMapping target,
            Schedule schedule,
            String originBeforeJson,
            String targetBeforeJson,
            Long actorUserId,
            String reason) {
        try {
            if (origin != null && origin.getId() != null) {
                Long originConsultantId = origin.getConsultant() != null
                        ? origin.getConsultant().getId() : (schedule != null ? schedule.getConsultantId() : null);
                Long originClientId = origin.getClient() != null
                        ? origin.getClient().getId() : (schedule != null ? schedule.getClientId() : null);
                consultantClientMappingHistoryService.record(
                        tenantId,
                        origin.getId(),
                        originClientId,
                        originConsultantId,
                        MappingHistoryEventType.SESSION_REASSIGN_OUT,
                        originBeforeJson,
                        serializeReassignSnapshot(origin, target),
                        actorUserId,
                        reason);
            }
            if (target != null && target.getId() != null) {
                Long targetConsultantId = target.getConsultant() != null
                        ? target.getConsultant().getId() : (schedule != null ? schedule.getConsultantId() : null);
                Long targetClientId = target.getClient() != null
                        ? target.getClient().getId() : (schedule != null ? schedule.getClientId() : null);
                consultantClientMappingHistoryService.record(
                        tenantId,
                        target.getId(),
                        targetClientId,
                        targetConsultantId,
                        MappingHistoryEventType.SESSION_REASSIGN_IN,
                        targetBeforeJson,
                        serializeReassignSnapshot(target, origin),
                        actorUserId,
                        reason);
            }
        } catch (Exception historyError) {
            log.warn("배정 변경 이력 기록 실패(무시): scheduleId={}, error={}",
                    schedule != null ? schedule.getId() : null, historyError.getMessage());
        }
    }

    /**
     * 배정 변경 이력 after JSON — 회기 스냅샷 + 상대 배정 ID/패키지명.
     *
     * @param subject 이력 주체 배정
     * @param counterpart 상대 배정(nullable)
     * @return JSON 문자열
     */
    private String serializeReassignSnapshot(
            ConsultantClientMapping subject, ConsultantClientMapping counterpart) {
        if (subject == null) {
            return null;
        }
        try {
            Map<String, Object> snapshot = new HashMap<>();
            snapshot.put("totalSessions", subject.getTotalSessions());
            snapshot.put("usedSessions", subject.getUsedSessions());
            snapshot.put("remainingSessions", subject.getRemainingSessions());
            snapshot.put("status", subject.getStatus() != null ? subject.getStatus().name() : null);
            snapshot.put("paymentStatus",
                    subject.getPaymentStatus() != null ? subject.getPaymentStatus().name() : null);
            snapshot.put("packageName", subject.getPackageName());
            if (counterpart != null) {
                snapshot.put("counterpartMappingId", counterpart.getId());
                snapshot.put("counterpartPackageName", counterpart.getPackageName());
            }
            return sessionHistoryObjectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            log.warn("배정 변경 스냅샷 직렬화 실패: mappingId={}, error={}",
                    subject.getId(), e.getMessage());
            return serializeSessionSnapshot(subject);
        }
    }

    /**
     * 이력 actor 표시명 일괄 조회.
     *
     * @param tenantId 테넌트 ID
     * @param actorIds actor ID 집합
     * @return actorId → 이름
     */
    private Map<Long, String> resolveActorNames(String tenantId, Set<Long> actorIds) {
        if (tenantId == null || actorIds == null || actorIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, actorIds)) {
            if (user != null && user.getId() != null) {
                names.put(user.getId(), user.getName());
            }
        }
        return names;
    }

    /**
     * 배정 변경 이력 표시 행 선택.
     * <p>{@code SESSION_REASSIGN_IN}/{@code SESSION_REASSIGN_OUT} 페어는 IN 1행만 노출하고,
     * IN이 없는 고아 OUT만 fallback으로 포함한다. 원본 최신순을 유지한다.</p>
     *
     * @param rows IN/OUT 이력(최신순)
     * @return 표시용 이력(변경 1건=1행)
     */
    private List<ConsultantClientMappingHistory> selectReassignHistoryDisplayRows(
            List<ConsultantClientMappingHistory> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Set<String> inPairKeys = new HashSet<>();
        for (ConsultantClientMappingHistory row : rows) {
            if (row == null || row.getEventType() != MappingHistoryEventType.SESSION_REASSIGN_IN) {
                continue;
            }
            Long toMappingId = row.getMappingId();
            Long fromMappingId = readJsonLong(row.getAfterStateJson(), "counterpartMappingId");
            inPairKeys.add(reassignPairKey(fromMappingId, toMappingId));
        }
        List<ConsultantClientMappingHistory> displayRows = new ArrayList<>();
        for (ConsultantClientMappingHistory row : rows) {
            if (row == null || row.getEventType() == null) {
                continue;
            }
            if (row.getEventType() == MappingHistoryEventType.SESSION_REASSIGN_IN) {
                displayRows.add(row);
            } else if (row.getEventType() == MappingHistoryEventType.SESSION_REASSIGN_OUT) {
                Long fromMappingId = row.getMappingId();
                Long toMappingId = readJsonLong(row.getAfterStateJson(), "counterpartMappingId");
                if (!inPairKeys.contains(reassignPairKey(fromMappingId, toMappingId))) {
                    displayRows.add(row);
                }
            }
        }
        return displayRows;
    }

    /**
     * 배정 변경 from→to 페어 키.
     *
     * @param fromMappingId 원 배정 ID
     * @param toMappingId 대상 배정 ID
     * @return 페어 키
     */
    private static String reassignPairKey(Long fromMappingId, Long toMappingId) {
        return String.valueOf(fromMappingId) + "->" + String.valueOf(toMappingId);
    }

    /**
     * 이력 엔티티 → 응답 DTO.
     *
     * @param row 이력
     * @param packageNameByMappingId 배정 ID → 패키지명
     * @param actorNames actor ID → 이름
     * @return 응답
     */
    private ScheduleReassignMappingHistoryResponse toReassignHistoryResponse(
            ConsultantClientMappingHistory row,
            Map<Long, String> packageNameByMappingId,
            Map<Long, String> actorNames) {
        String eventType = row.getEventType() != null ? row.getEventType().name() : null;
        Long subjectId = row.getMappingId();
        String subjectName = packageNameByMappingId.getOrDefault(subjectId, null);
        Long counterpartId = readJsonLong(row.getAfterStateJson(), "counterpartMappingId");
        String counterpartName = readJsonText(row.getAfterStateJson(), "counterpartPackageName");
        if (counterpartName == null && counterpartId != null) {
            counterpartName = packageNameByMappingId.get(counterpartId);
        }
        if (subjectName == null || subjectName.isBlank()) {
            subjectName = readJsonText(row.getAfterStateJson(), "packageName");
        }
        Long fromMappingId = null;
        String fromMappingName = null;
        Long toMappingId = null;
        String toMappingName = null;
        if (row.getEventType() == MappingHistoryEventType.SESSION_REASSIGN_OUT) {
            fromMappingId = subjectId;
            fromMappingName = subjectName;
            toMappingId = counterpartId;
            toMappingName = counterpartName;
        } else if (row.getEventType() == MappingHistoryEventType.SESSION_REASSIGN_IN) {
            toMappingId = subjectId;
            toMappingName = subjectName;
            fromMappingId = counterpartId;
            fromMappingName = counterpartName;
        }
        Long actorId = row.getTriggeredByUserId();
        return ScheduleReassignMappingHistoryResponse.builder()
                .when(row.getCreatedAt())
                .actorUserId(actorId)
                .actorUserName(actorId != null ? actorNames.get(actorId) : null)
                .reason(row.getReason())
                .eventType(eventType)
                .fromMappingId(fromMappingId)
                .fromMappingName(fromMappingName)
                .toMappingId(toMappingId)
                .toMappingName(toMappingName)
                .build();
    }

    private Long readJsonLong(String json, String field) {
        if (json == null || json.isBlank() || field == null) {
            return null;
        }
        try {
            JsonNode node = sessionHistoryObjectMapper.readTree(json);
            JsonNode value = node != null ? node.get(field) : null;
            if (value == null || value.isNull() || !value.isNumber()) {
                return null;
            }
            return value.asLong();
        } catch (Exception ignored) {
            return null;
        }
    }

    private String readJsonText(String json, String field) {
        if (json == null || json.isBlank() || field == null) {
            return null;
        }
        try {
            JsonNode node = sessionHistoryObjectMapper.readTree(json);
            JsonNode value = node != null ? node.get(field) : null;
            if (value == null || value.isNull() || !value.isTextual()) {
                return null;
            }
            String text = value.asText();
            return text != null && !text.isBlank() ? text : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 회기 차감 직전 부여할 sessionSequence.
     *
     * <p>같은 매핑의 점유 일정을 날짜·시작 시각·id 순으로 1..N에 다시 매긴 뒤,
     * 이번 일정에 돌아갈 번호를 미리 본다. 저장과 차감 횟수는 바꾸지 않는다.</p>
     *
     * @param schedule 순번을 부여할 일정
     * @param mapping 매핑(rem&gt;0·total 유효할 때만 진행)
     * @return 부여할 회차, 가드 실패 시 null
     * @throws IllegalStateException 새 회차가 totalSessions를 넘을 때
     */
    private Integer computeSessionSequenceBeforeDeduction(Schedule schedule, ConsultantClientMapping mapping) {
        if (!hasDeductibleSessionBalance(mapping)) {
            return null;
        }
        return planOccupyingSessionSequences(mapping, schedule, false, true);
    }

    /**
     * 잔여 회기가 있어 차감 직전 회차를 매길 수 있는지.
     *
     * @param mapping 매핑
     * @return total·remaining이 차감 가능하면 true
     */
    private static boolean hasDeductibleSessionBalance(ConsultantClientMapping mapping) {
        if (mapping == null) {
            return false;
        }
        Integer totalSessions = mapping.getTotalSessions();
        Integer remainingSessions = mapping.getRemainingSessions();
        return totalSessions != null && totalSessions >= 1
                && remainingSessions != null && remainingSessions > 0;
    }

    /**
     * 같은 매핑의 점유 일정 회차를 날짜·시작 시각·id 순 1..N으로 계산한다.
     * writeChanges가 true일 때만 바뀐 번호와 상담일지 sessionNumber를 저장한다.
     * usedSessions·remainingSessions는 바꾸지 않는다.
     *
     * @param mapping 대상 매핑
     * @param focus 이번에 포함할 일정. null이면 기존 라벨만
     * @param writeChanges true이면 변경분을 저장
     * @param enforceTotalCap true이면 새 회차가 총 회기를 넘을 때 예외
     * @return focus에 부여된 회차
     */
    private Integer planOccupyingSessionSequences(ConsultantClientMapping mapping, Schedule focus,
            boolean writeChanges, boolean enforceTotalCap) {
        if (mapping == null || mapping.getId() == null) {
            return null;
        }
        String tenantId = resolveTenantIdForSequenceReorder(mapping, focus);
        if (tenantId == null) {
            log.warn("회차 재정렬 skip: tenantId 없음 mappingId={}", mapping.getId());
            return null;
        }
        if (focus != null) {
            focus.setMappingId(mapping.getId());
        }
        List<Schedule> targets = collectReorderTargets(tenantId, mapping, focus);
        if (targets.isEmpty()) {
            return null;
        }
        Map<Schedule, Integer> planned = MappingOccupyingSessionSequenceOrder.assignSequences(targets);
        Integer focusSequence = focus == null ? null : planned.get(focus);
        if (enforceTotalCap && focusSequence != null) {
            Integer totalSessions = mapping.getTotalSessions();
            if (totalSessions != null && totalSessions >= MappingOccupyingSessionSequenceOrder.FIRST_OCCUPYING_SESSION_SEQUENCE
                    && focusSequence > totalSessions) {
                throw new IllegalStateException(
                        "부여 가능한 회기 순번이 없습니다. mappingId=" + mapping.getId()
                                + ", totalSessions=" + totalSessions + ", next=" + focusSequence);
            }
        }
        if (!writeChanges) {
            return focusSequence;
        }
        for (Map.Entry<Schedule, Integer> entry : planned.entrySet()) {
            Schedule schedule = entry.getKey();
            Integer next = entry.getValue();
            if (schedule == null || next == null || next.equals(schedule.getSessionSequence())) {
                continue;
            }
            Integer previous = schedule.getSessionSequence();
            schedule.setSessionSequence(next);
            if (schedule.getMappingId() == null) {
                schedule.setMappingId(mapping.getId());
            }
            if (schedule.getId() == null) {
                continue;
            }
            scheduleRepository.save(schedule);
            syncConsultationRecordSessionNumber(tenantId, schedule, next);
            log.info("매핑 회차 재정렬: mappingId={}, scheduleId={}, sessionSequence {} -> {}",
                    mapping.getId(), schedule.getId(), previous, next);
        }
        return focusSequence;
    }

    /**
     * 재정렬에 쓸 테넌트. 컨텍스트, 매핑, 일정 순으로 보고 없으면 null.
     *
     * @param mapping 매핑
     * @param focus 일정
     * @return 테넌트 ID
     */
    private String resolveTenantIdForSequenceReorder(ConsultantClientMapping mapping, Schedule focus) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = mapping != null ? mapping.getTenantId() : null;
        }
        if ((tenantId == null || tenantId.isBlank()) && focus != null) {
            tenantId = focus.getTenantId();
        }
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        return tenantId;
    }

    /**
     * 인자 매핑이 없으면 일정의 mappingId로 같은 테넌트 매핑을 찾는다.
     *
     * @param mapping 호출자가 넘긴 매핑
     * @param focus 일정
     * @return 매핑, 없으면 null
     */
    private ConsultantClientMapping resolveMappingForSequenceReorder(
            ConsultantClientMapping mapping, Schedule focus) {
        if (mapping != null && mapping.getId() != null) {
            return mapping;
        }
        if (focus == null || focus.getMappingId() == null) {
            return null;
        }
        String tenantId = resolveTenantIdForSequenceReorder(mapping, focus);
        if (tenantId == null) {
            return null;
        }
        Optional<ConsultantClientMapping> found = mappingRepository.findByTenantIdAndId(tenantId, focus.getMappingId());
        if (found == null || found.isEmpty()) {
            return null;
        }
        return found.get();
    }

    /**
     * 이 매핑 id에 라벨된 점유 일정과, 회차가 아직 없는 focus를 한 목록으로 모은다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @param focus 포함 일정
     * @return 재부여 대상
     */
    private List<Schedule> collectReorderTargets(String tenantId, ConsultantClientMapping mapping, Schedule focus) {
        Map<Long, Schedule> byId = new LinkedHashMap<>();
        List<Schedule> withoutId = new ArrayList<>();
        Long consultantId = mapping.getConsultant() != null
                ? mapping.getConsultant().getId()
                : (focus != null ? focus.getConsultantId() : null);
        Long clientId = mapping.getClient() != null
                ? mapping.getClient().getId()
                : (focus != null ? focus.getClientId() : null);
        if (consultantId != null && clientId != null) {
            List<Schedule> labeled = scheduleRepository.findDeductedConsultationSchedulesForMapping(
                    tenantId,
                    mapping.getId(),
                    consultantId,
                    clientId,
                    ScheduleStatus.occupyingStatusesForConsultationScheduleHistory());
            if (labeled != null) {
                for (Schedule existing : labeled) {
                    if (!belongsToMappingSequence(existing, mapping.getId()) || existing.getSessionSequence() == null) {
                        continue;
                    }
                    if (existing.getId() == null) {
                        withoutId.add(existing);
                    } else {
                        byId.put(existing.getId(), existing);
                    }
                }
            }
        }
        if (focus != null && belongsToMappingSequence(focus, mapping.getId())
                && focus.getStatus() != ScheduleStatus.CANCELLED) {
            if (focus.getId() == null) {
                if (!withoutId.contains(focus)) {
                    withoutId.add(focus);
                }
            } else {
                byId.put(focus.getId(), focus);
            }
        }
        List<Schedule> targets = new ArrayList<>(byId.values());
        targets.addAll(withoutId);
        return targets;
    }

    /**
     * 삭제되지 않았고 이 매핑 id에 속한 상담 이력 점유 일정인지.
     *
     * @param schedule 일정
     * @param mappingId 매핑 ID
     * @return 재정렬 대상이면 true
     */
    private static boolean belongsToMappingSequence(Schedule schedule, Long mappingId) {
        if (schedule == null || mappingId == null || schedule.isDeleted()) {
            return false;
        }
        if (!mappingId.equals(schedule.getMappingId())) {
            return false;
        }
        if (schedule.getStatus() != null && !schedule.getStatus().occupiesForConsultationScheduleHistory()) {
            return false;
        }
        return true;
    }

    /**
     * 배정 변경된 일정에 묶인 미삭제 특이사항의 mappingId를 대상 매핑으로 맞춘다.
     * 목록이 mappingId로 필터되므로 일정 mapping과 어긋나면 메모가 보이지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param scheduleId 일정 ID
     * @param targetMappingId 대상 매핑 ID
     */
    private void syncClientScheduleNotesMapping(String tenantId, Long scheduleId, Long targetMappingId) {
        if (clientScheduleNoteRepository == null || tenantId == null || scheduleId == null
                || targetMappingId == null) {
            return;
        }
        List<ClientScheduleNote> notes = clientScheduleNoteRepository.listBySchedule(
                tenantId, scheduleId, false);
        if (notes == null || notes.isEmpty()) {
            return;
        }
        for (ClientScheduleNote note : notes) {
            if (note == null || targetMappingId.equals(note.getMappingId())) {
                continue;
            }
            note.setMappingId(targetMappingId);
            clientScheduleNoteRepository.save(note);
            log.info("일정 특이사항 mapping 동기화: scheduleId={}, noteId={}, targetMappingId={}",
                    scheduleId, note.getId(), targetMappingId);
        }
    }

    /**
     * 회차가 바뀐 일정의 활성 상담일지 sessionNumber를 같은 값으로 맞춘다.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 회차가 바뀐 일정
     * @param sessionSequence 새 회차
     */
    private void syncConsultationRecordSessionNumber(String tenantId, Schedule schedule, Integer sessionSequence) {
        if (consultationRecordRepository == null || tenantId == null || schedule == null
                || schedule.getId() == null || sessionSequence == null) {
            return;
        }
        List<ConsultationRecord> records = consultationRecordRepository
                .findByTenantIdAndConsultationIdAndIsDeletedFalse(tenantId, schedule.getId());
        if (records == null || records.isEmpty()) {
            return;
        }
        for (ConsultationRecord record : records) {
            if (record == null || sessionSequence.equals(record.getSessionNumber())) {
                continue;
            }
            record.setSessionNumber(sessionSequence);
            consultationRecordRepository.save(record);
            log.info("상담일지 회차 정합: scheduleId={}, recordId={}, sessionNumber={}",
                    schedule.getId(), record.getId(), sessionSequence);
        }
    }

    /**
     * 상담 일정이 회기 차감 대상인지 (CONSULTATION·내담자·상담사 존재).
     */
    private static boolean isConsultationScheduleForSessionDeduction(Schedule schedule) {
        if (schedule == null || schedule.getClientId() == null || schedule.getConsultantId() == null) {
            return false;
        }
        String scheduleType = schedule.getScheduleType();
        return scheduleType == null || "CONSULTATION".equalsIgnoreCase(scheduleType);
    }

    /**
     * 예약 확정·BOOKED 전환 등에서 회기 미차감 일정에 대해 멱등 차감·sessionSequence 저장.
     * 이미 {@code sessionSequence}가 있으면 중복 차감하지 않는다.
     */
    private void deductSessionForScheduleIfNeeded(Schedule schedule) {
        if (!isConsultationScheduleForSessionDeduction(schedule)) {
            return;
        }
        if (schedule.getSessionSequence() != null) {
            log.debug("회기 이미 차감됨(sessionSequence): scheduleId={}", schedule.getId());
            return;
        }
        useSessionForMapping(schedule.getConsultantId(), schedule.getClientId(), schedule);
        if (schedule.getSessionSequence() == null) {
            assignProvisionalSessionSequenceWithoutDeduction(schedule);
        }
    }

    /**
     * 패치 7.3: 일정 COMPLETED 전환 직전 멱등 회기 차감.
     *
     * <p>{@code syncScheduleStatus}·{@link #autoCompleteExpiredSchedules} 가 호출.
     * 매핑이 활성·결제 승인이 아닌 경우 {@link IllegalStateException} 을 던지지 않고 silent skip
     * (배치 잡의 다음 사이클이 정상 처리하므로 부모 트랜잭션을 막을 필요 없음).</p>
     *
     * <p>{@code sessionSequence}가 있으면 다회기 일반 차감은 건너뛰고,
     * 승계 leftover occupying 완료 소진만 {@link LeftoverOccupyingCompleteExhaust}로 처리한다.
     * 단회기({@code totalSessions == 1})는 가예약 회차만 부여된 채 잔여가 남아 있으면
     * 일지 완료 시 1회 소진한다. 기관연동·바우처·다회기 패키지는 이 분기에서 바꾸지 않는다.</p>
     */
    @Override
    public void deductSessionAtCompletionIfNeeded(Schedule schedule) {
        if (schedule == null || schedule.getId() == null) {
            return;
        }
        if (!isConsultationScheduleForSessionDeduction(schedule)) {
            return;
        }
        deductSessionAtCompletion(schedule);
        // 모든 완료 경로가 이 메서드를 거치므로 여기서 대기 월 정액의 시작일을 확정한다.
        if (monthlySubscriptionDeferredStartService != null) {
            monthlySubscriptionDeferredStartService.confirmAfterCompletion(
                    resolveTenantIdForLifecycleNotification(schedule), schedule);
        }
    }

    private void deductSessionAtCompletion(Schedule schedule) {
        if (schedule.getSessionSequence() != null) {
            exhaustLeftoverOccupyingAtCompletion(schedule);
            deductUnconsumedSingleSessionAtCompletion(schedule);
            return;
        }
        try {
            // mappingId 가 있으면 특정 매핑 우선 — consultant+client 최신 매핑 오인 차감 방지.
            // leftover occupying / sessionSequence 멱등은 위 early-return 으로 유지.
            if (schedule.getMappingId() != null) {
                String tenantId = resolveTenantIdForLeftoverOccupyingExhaust(schedule);
                if (tenantId == null) {
                    return;
                }
                useSessionForSpecificMapping(
                        tenantId,
                        schedule.getMappingId(),
                        schedule.getConsultantId(),
                        schedule.getClientId(),
                        schedule);
            } else {
                useSessionForMapping(schedule.getConsultantId(), schedule.getClientId(), schedule);
            }
        } catch (IllegalStateException ex) {
            log.warn("session deduction at completion skipped: scheduleId={}, reason={}",
                    schedule.getId(), ex.getMessage());
        } catch (RuntimeException ex) {
            // useSessionForMapping / useSessionForSpecificMapping 은 내부에서 RuntimeException 으로 래핑한다.
            // 본 시점에 부모 트랜잭션(상담 완료·자동 완료)을 막지 않기 위해 swallow + 로그.
            log.warn("session deduction at completion failed (will be retried by batch): scheduleId={}, reason={}",
                    schedule.getId(), ex.getMessage());
        }
        if (schedule.getSessionSequence() == null) {
            assignProvisionalSessionSequenceWithoutDeduction(schedule);
        }
    }

    /**
     * 승계 leftover occupying 완료 시 소스 rem 1회 소진.
     *
     * <p>tenantId 없는 조회/차감은 하지 않는다. 산식·CANCELLED leftover 복구와 분리한다.</p>
     *
     * @param schedule 완료되는 occupying 일정
     */
    private void exhaustLeftoverOccupyingAtCompletion(Schedule schedule) {
        try {
            String tenantId = resolveTenantIdForLeftoverOccupyingExhaust(schedule);
            if (tenantId == null) {
                return;
            }
            Optional<ConsultantClientMapping> mappingOpt = resolveMappingForSessionRestore(
                    tenantId, schedule, schedule.getConsultantId(), schedule.getClientId());
            if (mappingOpt.isEmpty()) {
                return;
            }
            ConsultantClientMapping mapping = mappingOpt.get();
            if (LeftoverOccupyingCompleteExhaust.exhaustIfLeftoverOccupying(mapping, schedule)) {
                mappingRepository.save(mapping);
                log.info("승계 leftover occupying 완료 소진: scheduleId={}, mappingId={}, remaining={}, status={}",
                        schedule.getId(), mapping.getId(), mapping.getRemainingSessions(), mapping.getStatus());
            }
        } catch (RuntimeException ex) {
            log.warn("leftover occupying exhaust skipped: scheduleId={}, reason={}",
                    schedule.getId(), ex.getMessage());
        }
    }

    /**
     * 단회기 매핑에 회차만 있고 잔여가 남은 채 일지가 완료되면 1회 소진한다.
     *
     * <p>가예약은 {@code sessionSequence} 를 차감 없이 부여한다. 완료 경로는 회차가 있으면
     * 일반 차감을 건너뛰므로, 입금 후 라벨 차감이 빠지면 used=0·remaining=1 로 남는다.
     * {@code totalSessions == 1} 이고 회기 잔여 게이트 대상(기관연동·바우처 제외)일 때만
     * {@link #deductRemainingForLabeledScheduleIfStillUnpaid} 를 호출한다.
     * tenantId 가 없으면 차감하지 않는다. 다회기 패키지 잔여·금액은 변경하지 않는다.</p>
     *
     * @param schedule 회차가 이미 있는 완료 대상 일정
     */
    private void deductUnconsumedSingleSessionAtCompletion(Schedule schedule) {
        if (schedule == null || schedule.getId() == null || schedule.getSessionSequence() == null) {
            return;
        }
        if (schedule.getMappingId() == null
                || schedule.getConsultantId() == null
                || schedule.getClientId() == null) {
            return;
        }
        String tenantId = resolveTenantIdForLeftoverOccupyingExhaust(schedule);
        if (tenantId == null) {
            return;
        }
        Optional<ConsultantClientMapping> mappingOpt = mappingRepository.findByTenantIdAndId(
                tenantId, schedule.getMappingId());
        if (mappingOpt.isEmpty()) {
            return;
        }
        ConsultantClientMapping mapping = mappingOpt.get();
        if (!PaymentTimingConstants.usesSessionPackRemainingGate(mapping.getPaymentTiming())) {
            return;
        }
        Integer totalSessions = mapping.getTotalSessions();
        int total = totalSessions == null ? 0 : totalSessions;
        if (!ShopSessionCountConstants.isSingleSession(total)) {
            return;
        }
        try {
            deductRemainingForLabeledScheduleIfStillUnpaid(
                    tenantId,
                    schedule.getMappingId(),
                    schedule.getConsultantId(),
                    schedule.getClientId(),
                    schedule);
        } catch (RuntimeException ex) {
            log.warn("단회기 일지 완료 소진 skip: scheduleId={}, mappingId={}, reason={}",
                    schedule.getId(), schedule.getMappingId(), ex.getMessage());
        }
    }

    /**
     * leftover occupying 소진용 tenantId. 컨텍스트 우선, 없으면 일정 tenant.
     *
     * @param schedule 일정
     * @return tenantId, 없으면 null
     */
    private String resolveTenantIdForLeftoverOccupyingExhaust(Schedule schedule) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = schedule.getTenantId();
        }
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("leftover occupying exhaust skip: tenantId 없음 scheduleId={}", schedule.getId());
            return null;
        }
        return tenantId;
    }

    private void persistSessionSequenceBeforeDeduction(Schedule schedule, ConsultantClientMapping mapping) {
        if (schedule == null || schedule.getId() == null || mapping == null) {
            return;
        }
        Integer sequence = computeSessionSequenceBeforeDeduction(schedule, mapping);
        if (sequence == null) {
            return;
        }
        planOccupyingSessionSequences(mapping, schedule, true, true);
        log.info("예약 시점 회차·매칭 저장: scheduleId={}, mappingId={}, sessionSequence={}",
                schedule.getId(), mapping.getId(), schedule.getSessionSequence());
    }

    /**
     * 타기관 연계 방문 회차. 회기 {@code remainingSessions} 가 아니라 점유 상담 일정 건수로 매긴다.
     * 일지 {@code sessionNumber} 가 {@code sessionSequence} 와 맞도록 일정 저장 시 스탬프한다.
     *
     * @param schedule 저장된 일정
     * @param mapping 타기관 연계 매핑
     */
    private void persistInstitutionLinkVisitSequence(Schedule schedule, ConsultantClientMapping mapping) {
        if (schedule == null || schedule.getId() == null || mapping == null || mapping.getId() == null) {
            return;
        }
        if (schedule.getSessionSequence() != null) {
            if (schedule.getMappingId() == null) {
                schedule.setMappingId(mapping.getId());
                scheduleRepository.save(schedule);
            }
            return;
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Long consultantId = mapping.getConsultant() != null
                ? mapping.getConsultant().getId() : schedule.getConsultantId();
        Long clientId = mapping.getClient() != null
                ? mapping.getClient().getId() : schedule.getClientId();
        long occupyingCount = 0L;
        if (consultantId != null && clientId != null) {
            occupyingCount = scheduleRepository.countOccupyingConsultationSchedulesForMapping(
                    tenantId,
                    mapping.getId(),
                    consultantId,
                    clientId,
                    ScheduleStatus.occupyingStatusesForProvisionalMapping());
        }
        int sequence = occupyingCount < 1L ? 1 : (int) occupyingCount;
        schedule.setMappingId(mapping.getId());
        schedule.setSessionSequence(sequence);
        scheduleRepository.save(schedule);
        log.info("타기관 연계 방문 회차 저장: scheduleId={}, mappingId={}, sessionSequence={}",
                schedule.getId(), mapping.getId(), sequence);
    }

     /**
     * 매칭의 회기 사용 처리
     */
    private void useSessionForMapping(Long consultantId, Long clientId, Schedule scheduleForSequence) {
        log.debug("📅 매칭 회기 사용 처리: 상담사 {}, 내담자 {}", consultantId, clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();

        Optional<ConsultantClientMapping> mappingOpt = Optional.empty();
        if (scheduleForSequence != null && scheduleForSequence.getMappingId() != null) {
            Optional<ConsultantClientMapping> byScheduleMapping = mappingRepository.findByTenantIdAndId(
                    tenantId, scheduleForSequence.getMappingId());
            if (byScheduleMapping.isPresent()) {
                ConsultantClientMapping linkedMapping = byScheduleMapping.get();
                MappingStatus scheduleMappingStatus = linkedMapping.getStatus();
                if (MappingPaymentScheduleGate.blocksSessionConsumeFallback(
                        scheduleMappingStatus, linkedMapping.getPaymentTiming())) {
                    log.warn("미결제 매핑은 회기 차감·다른 매핑 대체 차감 없음: "
                                    + "scheduleId={}, mappingId={}, status={}, paymentTiming={}",
                            scheduleForSequence.getId(), linkedMapping.getId(),
                            scheduleMappingStatus, linkedMapping.getPaymentTiming());
                    return;
                }
                if (scheduleMappingStatus == MappingStatus.ACTIVE
                        || scheduleMappingStatus == MappingStatus.SESSIONS_EXHAUSTED) {
                    mappingOpt = byScheduleMapping;
                } else {
                    log.warn("일정 mappingId 매핑이 ACTIVE/SESSIONS_EXHAUSTED 아님 — pair 최신 fallback: "
                                    + "scheduleId={}, mappingId={}, status={}",
                            scheduleForSequence.getId(), scheduleForSequence.getMappingId(),
                            scheduleMappingStatus);
                }
            }
        }
        if (mappingOpt.isEmpty()) {
            List<ConsultantClientMapping> mappingCandidates = mappingRepository
                    .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                            tenantId, consultantId, clientId);
            mappingOpt = MonthlySubscriptionMappingResolver.selectForSessionUse(
                    mappingCandidates, scheduleForSequence != null ? scheduleForSequence.getDate() : null);
        }
        if (mappingOpt.isEmpty()) {
            log.warn("회기 차감 대상 매핑 없음: consultantId={}, clientId={}", consultantId, clientId);
            return;
        }
        requireLinkedToMonthlySubscription(tenantId, mappingOpt.get(), scheduleForSequence);

        try {
            Long mappingId = mappingOpt.get().getId();
            ConsultantClientMapping freshMapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                    .orElseThrow(() -> new RuntimeException("매칭을 찾을 수 없습니다: " + mappingId));

            MappingStatus mappingStatus = freshMapping.getStatus();
            if (mappingStatus != MappingStatus.ACTIVE && mappingStatus != MappingStatus.SESSIONS_EXHAUSTED) {
                log.warn("회기 차감 불가 매핑 상태: mappingId={}, status={}", mappingId, mappingStatus);
                return;
            }
            if (isInstitutionLinkPaymentTiming(freshMapping)) {
                persistInstitutionLinkVisitSequence(scheduleForSequence, freshMapping);
                log.info("타기관 연계 방문 회차 저장(회기 차감 없음): mappingId={}, scheduleId={}",
                        mappingId, scheduleForSequence != null ? scheduleForSequence.getId() : null);
                return;
            }
            Integer remaining = freshMapping.getRemainingSessions();
            if (remaining == null || remaining <= 0) {
                log.warn("사용 가능한 회기 없음: mappingId={}, remaining={}", mappingId, remaining);
                return;
            }

            log.info("🔍 매칭 상태 확인: mappingId={}, totalSessions={}, usedSessions={}, remainingSessions={}",
                    freshMapping.getId(), freshMapping.getTotalSessions(),
                    freshMapping.getUsedSessions(), freshMapping.getRemainingSessions());

            persistSessionSequenceBeforeDeduction(scheduleForSequence, freshMapping);

            // 옵션 B: SESSION_USED history 기록을 위해 차감 전 스냅샷 캡처
            Integer remBefore = freshMapping.getRemainingSessions();
            Integer usedBefore = freshMapping.getUsedSessions();
            String beforeStateJson = serializeSessionSnapshot(freshMapping);

            freshMapping.useSession();
            mappingRepository.save(freshMapping);

            sessionSyncService.syncAfterSessionUsage(mappingId, consultantId, clientId);
            log.info("✅ 회기 사용 후 동기화 완료: mappingId={}", mappingId);

            recordSessionUsedHistory(tenantId, freshMapping, beforeStateJson,
                    scheduleForSequence != null ? scheduleForSequence.getId() : null);
            // client_event 는 mapping history warn-ignore 밖에서 실패 전파
            recordClientSessionDeducted(tenantId, clientId, mappingId,
                    scheduleForSequence != null ? scheduleForSequence.getId() : null,
                    remBefore, freshMapping.getRemainingSessions(),
                    usedBefore, freshMapping.getUsedSessions(),
                    beforeStateJson, serializeSessionSnapshot(freshMapping));

            log.info("✅ 회기 사용 완료: 남은 회기 수 {}", freshMapping.getRemainingSessions());
        } catch (Exception e) {
            log.error("❌ 회기 사용 처리 실패: {}", e.getMessage(), e);
            throw new RuntimeException("회기 사용 처리에 실패했습니다: " + e.getMessage());
        }
    }

    /**
     * 예약 취소 시 실제로 차감된 회기만 1회 복원한다.
     *
     * <p>차감 판정은 일정이 라벨된 매핑에서 {@code usedSessions &gt;= sessionSequence} 이고
     * 그 매핑이 회기 차감 대상일 때다. 차감 없이 붙은 회차(가예약·추가 패키지 행)는
     * 회차를 해제만 하고 잔여를 올리지 않는다. 라벨된 매핑이 있으면 다른 ACTIVE로
     * 원복을 넘기지 않는다. 복원 또는 회차 해제에 성공한 일정의 {@code sessionSequence}만
     * 비워 재취소가 한 번 더 원복하지 않게 한다.</p>
     */
    private void restoreSessionForMappingIfDeducted(Schedule schedule) {
        if (schedule == null || schedule.getSessionSequence() == null) {
            if (schedule != null && schedule.getId() != null) {
                log.debug("회기 복원 생략(sessionSequence 없음): scheduleId={}", schedule.getId());
            }
            return;
        }
        Long consultantId = schedule.getConsultantId();
        Long clientId = schedule.getClientId();
        if (consultantId == null || clientId == null) {
            return;
        }
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            return;
        }
        Integer restoredSequence = schedule.getSessionSequence();
        ConsultantClientMapping mapping = resolveMappingForConsumedSessionRestore(
                tenantId, schedule, consultantId, clientId);
        if (mapping == null) {
            log.warn("⚠️ 회기 복원 대상 매핑 없음: scheduleId={}, consultantId={}, clientId={}",
                    schedule.getId(), consultantId, clientId);
            return;
        }
        if (MappingPaymentScheduleGate.blocksSessionConsumeFallback(
                mapping.getStatus(), mapping.getPaymentTiming())) {
            clearScheduleSessionSequence(schedule);
            log.info("가예약 회차 해제(잔여 복원 없음): scheduleId={}, mappingId={}, remaining={}",
                    schedule.getId(), mapping.getId(), mapping.getRemainingSessions());
            return;
        }
        if (restoreSessionAfterConsultantTransfer(tenantId, mapping, schedule)) {
            return;
        }
        if (!scheduleConsumedSessionOnMapping(mapping, schedule)) {
            if (schedule.getMappingId() != null) {
                clearScheduleSessionSequence(schedule);
                log.info("회기 미차감 일정 취소 — 원복 없음: scheduleId={}, mappingId={}, sequence={}, used={}",
                        schedule.getId(), mapping.getId(), restoredSequence, mapping.getUsedSessions());
            }
            return;
        }
        Integer remBefore = mapping.getRemainingSessions();
        Integer usedBefore = mapping.getUsedSessions();
        String beforeStateJson = serializeSessionSnapshot(mapping);
        mapping.restoreSession();
        mappingRepository.save(mapping);
        clearScheduleSessionSequence(schedule);
        log.info("✅ 예약 취소로 회기 1회 복원: scheduleId={}, mappingId={}, clearedSessionSequence={}, 남은 회기={}",
                schedule.getId(), mapping.getId(), restoredSequence, mapping.getRemainingSessions());
        // 복원 실패는 상위로 전파해 cancelSchedule TX 롤백. client_event 실패도 동일.
        recordClientSessionRestored(tenantId, clientId, mapping, schedule.getId(),
                remBefore, usedBefore, beforeStateJson);
    }

    /**
     * 상담사를 바꾼 월 정액에서 이전 상담사와의 예약이 취소되면, 이미 종료된 이전 매핑 대신 지금 이용 중인 매핑에
     * 회기를 돌려준다. 회기권과 상담사를 바꾸지 않은 월 정액은 처리하지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 일정이 묶인 매핑
     * @param schedule 취소된 일정
     * @return 돌려줬으면 true
     */
    private boolean restoreSessionAfterConsultantTransfer(
            String tenantId, ConsultantClientMapping mapping, Schedule schedule) {
        if (!mapping.isMonthlySubscription() || mapping.getStatus() != MappingStatus.TERMINATED
                || mapping.isExpirySettled() || !hasUsedSessionFor(mapping, schedule)) {
            return false;
        }
        List<ConsultantClientMapping> family =
                MonthlySubscriptionTransferFamily.of(mappingRepository, tenantId, mapping);
        ConsultantClientMapping current = family.get(family.size() - 1);
        if (current == mapping || (current.getStatus() != MappingStatus.ACTIVE
                && current.getStatus() != MappingStatus.SESSIONS_EXHAUSTED)) {
            return false;
        }
        Integer remBefore = current.getRemainingSessions();
        Integer usedBefore = current.getUsedSessions();
        String beforeStateJson = serializeSessionSnapshot(current);
        mapping.restoreSession();
        current.receiveSessionReturnedBeforeTransfer();
        mappingRepository.save(mapping);
        mappingRepository.save(current);
        clearScheduleSessionSequence(schedule);
        log.info("상담사 변경 전 예약 취소 — 현재 매핑으로 회기 복원: scheduleId={}, fromMappingId={}, toMappingId={}, "
                + "남은 회기={}", schedule.getId(), mapping.getId(), current.getId(), current.getRemainingSessions());
        recordClientSessionRestored(tenantId, schedule.getClientId(), current, schedule.getId(),
                remBefore, usedBefore, beforeStateJson);
        return true;
    }

    /**
     * 이 일정이 해당 매핑에서 회기를 실제로 소비했는지.
     *
     * <p>차감 경로의 멱등 가드({@code usedSessions &gt;= sessionSequence})와 같은 기준이다.
     * 회기 차감 대상이 아닌 매핑(종료·결제 대기)은 소비로 보지 않는다.</p>
     *
     * @param mapping 일정에 라벨된 매핑
     * @param schedule 회차가 있는 일정
     * @return 소비했으면 true
     */
    private boolean scheduleConsumedSessionOnMapping(ConsultantClientMapping mapping, Schedule schedule) {
        if (mapping == null || schedule == null || schedule.getSessionSequence() == null) {
            return false;
        }
        if (!MappingPaymentScheduleGate.allowsSessionConsume(
                mapping.getStatus(), mapping.getPaymentTiming())) {
            return false;
        }
        return hasUsedSessionFor(mapping, schedule);
    }

    private static boolean hasUsedSessionFor(ConsultantClientMapping mapping, Schedule schedule) {
        int used = mapping.getUsedSessions() == null ? 0 : mapping.getUsedSessions();
        return used > 0 && used >= schedule.getSessionSequence();
    }

    /**
     * 원복 대상 매핑. 일정에 mappingId가 있으면 그 행만 보고 다른 ACTIVE로 넘기지 않는다.
     * mappingId가 없는 과거 일정만 최신 ACTIVE/소진 매핑으로 폴백한다.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 취소 일정
     * @param consultantId 상담사 ID
     * @param clientId 내담자 ID
     * @return 원복 후보 매핑, 없으면 null
     */
    private ConsultantClientMapping resolveMappingForConsumedSessionRestore(
            String tenantId, Schedule schedule, Long consultantId, Long clientId) {
        if (schedule.getMappingId() != null) {
            return mappingRepository.findByTenantIdAndId(tenantId, schedule.getMappingId()).orElse(null);
        }
        return resolveMappingForSessionRestore(tenantId, schedule, consultantId, clientId).orElse(null);
    }

    /**
     * 취소된 일정의 회차를 비우고, 같은 매핑의 남은 점유 일정을 날짜순으로 다시 매긴다.
     * 차감 횟수는 호출 전에 이미 복원된 값을 유지한다.
     *
     * @param schedule 대상 일정
     */
    private void clearScheduleSessionSequence(Schedule schedule) {
        if (schedule == null) {
            return;
        }
        Long mappingId = schedule.getMappingId();
        schedule.setSessionSequence(null);
        if (schedule.getId() != null) {
            scheduleRepository.save(schedule);
        }
        if (mappingId == null) {
            return;
        }
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = schedule.getTenantId();
        }
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        Optional<ConsultantClientMapping> mappingOpt = mappingRepository.findByTenantIdAndId(tenantId, mappingId);
        if (mappingOpt == null || mappingOpt.isEmpty()) {
            return;
        }
        planOccupyingSessionSequences(mappingOpt.get(), null, true, false);
    }

    /**
     * 일정 CANCELLED 전이 후 연결 매핑 상태를 바꿀지 판정한다.
     *
     * <p>순서: 일정 취소 → 회기 복원(호출부) → 본 메서드.
     * {@link ScheduleCancelMappingStatusRule} 이 거절하면 매핑 상태·형제 일정을 건드리지 않는다.
     * 매핑 종료·INCOME 취소는 {@code terminateMapping} 만 한다.</p>
     *
     * @param schedule CANCELLED 로 전이된 일정
     * @author MindGarden
     * @since 2026-09-08
     */
    private void confirmDeferredMonthlyAfterCancel(Schedule schedule) {
        if (monthlySubscriptionDeferredStartService != null && schedule != null && schedule.getClientId() != null) {
            monthlySubscriptionDeferredStartService.confirmAfterBookingCancelled(
                    resolveTenantIdForLifecycleNotification(schedule), schedule.getClientId());
        }
    }

    private void syncCancelLinkedMappingOnScheduleCancelled(Schedule schedule) {
        if (schedule == null) {
            return;
        }
        String tenantId = resolveRequiredTenantIdForMappingSync(schedule);
        if (schedule.getTenantId() != null) {
            accessControlService.validateTenantAccess(schedule.getTenantId());
        }

        Optional<ConsultantClientMapping> mappingOpt = resolveMappingForCancelSync(tenantId, schedule);
        if (mappingOpt.isEmpty()) {
            log.debug("일정 취소 매칭 동기 skip: 연결 매핑 없음 scheduleId={}", schedule.getId());
            return;
        }

        ConsultantClientMapping mapping = mappingOpt.get();
        MappingStatus status = mapping.getStatus();
        if (!ScheduleCancelMappingStatusRule.allowsMappingStatusChangeFromScheduleCancel(status)) {
            log.info("일정 취소는 매핑 상태를 바꾸지 않음: scheduleId={}, mappingId={}, status={}",
                    schedule.getId(), mapping.getId(), status);
        }
    }

    /**
     * 매칭 동기용 테넌트 ID — context 우선, schedule.tenantId fallback. 없으면 fail-closed.
     *
     * @param schedule 대상 일정
     * @return 테넌트 ID
     */
    private String resolveRequiredTenantIdForMappingSync(Schedule schedule) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = schedule.getTenantId();
        }
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalStateException(
                    "테넌트 컨텍스트 없이 일정 취소 매칭 동기를 수행할 수 없습니다. scheduleId="
                            + schedule.getId());
        }
        return tenantId;
    }

    /**
     * 일정 취소 동기용 매핑 resolve: mappingId 우선, 없으면 동일 상담사·내담자 open 매핑.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 대상 일정
     * @return 매핑 Optional
     */
    private Optional<ConsultantClientMapping> resolveMappingForCancelSync(
            String tenantId, Schedule schedule) {
        Long mappingId = schedule.getMappingId();
        if (mappingId != null) {
            Optional<ConsultantClientMapping> byId = mappingRepository.findByTenantIdAndId(tenantId, mappingId);
            if (byId.isPresent()) {
                return byId;
            }
            log.warn("일정 mappingId 매핑 없음 — open 매핑 fallback: scheduleId={}, mappingId={}",
                    schedule.getId(), mappingId);
        }
        Long consultantId = schedule.getConsultantId();
        Long clientId = schedule.getClientId();
        if (consultantId == null || clientId == null) {
            return Optional.empty();
        }
        List<ConsultantClientMapping> candidates = mappingRepository
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        tenantId, consultantId, clientId);
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        // 최신 createdAt 우선
        return candidates.stream()
                .filter(m -> m.getStatus() != MappingStatus.CANCELLED
                        && m.getStatus() != MappingStatus.TERMINATED)
                .max(Comparator.comparing(
                        ConsultantClientMapping::getCreatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())));
    }

    /**
     * 연결된 매칭의 남은 점유 일정을 CANCELLED 전이 (현재 일정 제외).
     * mappingId 일치 또는 legacy null + 동일 상담사·내담자.
     *
     * @param mapping         대상 매핑
     * @param tenantId        테넌트 ID
     * @param triggerSchedule 이미 취소된 트리거 일정 (consultant/client fallback)
     * @return 추가로 취소한 일정 수
     */
    private int cancelRemainingOccupyingSchedulesForLinkedMapping(
            ConsultantClientMapping mapping, String tenantId, Schedule triggerSchedule) {
        Long consultantId = null;
        Long clientId = null;
        if (mapping.getConsultant() != null) {
            consultantId = mapping.getConsultant().getId();
        }
        if (mapping.getClient() != null) {
            clientId = mapping.getClient().getId();
        }
        if (consultantId == null && triggerSchedule != null) {
            consultantId = triggerSchedule.getConsultantId();
        }
        if (clientId == null && triggerSchedule != null) {
            clientId = triggerSchedule.getClientId();
        }
        if (consultantId == null || clientId == null) {
            log.warn("매칭 동기 점유 일정 취소 skip: consultant/client 미확인 mappingId={}", mapping.getId());
            return 0;
        }
        Long mappingId = mapping.getId();
        Long excludeScheduleId = triggerSchedule != null ? triggerSchedule.getId() : null;

        List<Schedule> futureSchedules = scheduleRepository
                .findByTenantIdAndConsultantIdAndClientIdAndDateGreaterThanEqual(
                        tenantId, consultantId, clientId, LocalDate.now());
        if (futureSchedules == null || futureSchedules.isEmpty()) {
            return 0;
        }
        String notesPrefix = AdminServiceUserFacingMessages.SCHEDULE_NOTES_PREFIX_SCHEDULE_CANCEL_LINKED_MAPPING;
        String reason = AdminServiceUserFacingMessages.SCHEDULE_CANCEL_LINKED_MAPPING_REASON_CODE;
        int cancelled = 0;
        for (Schedule sibling : futureSchedules) {
            if (excludeScheduleId != null && excludeScheduleId.equals(sibling.getId())) {
                continue;
            }
            Long scheduleMappingId = sibling.getMappingId();
            boolean mappingMatches = mappingId != null
                    && (mappingId.equals(scheduleMappingId) || scheduleMappingId == null);
            if (!mappingMatches) {
                continue;
            }
            ScheduleStatus st = sibling.getStatus();
            boolean occupying = st == ScheduleStatus.BOOKED
                    || st == ScheduleStatus.CONFIRMED
                    || st == ScheduleStatus.TENTATIVE_PENDING_PAYMENT;
            if (!occupying) {
                continue;
            }
            sibling.setStatus(ScheduleStatus.CANCELLED);
            sibling.setNotes(sibling.getNotes() != null
                    ? sibling.getNotes() + "\n" + notesPrefix + reason
                    : notesPrefix + reason);
            sibling.setUpdatedAt(LocalDateTime.now());
            scheduleRepository.save(sibling);
            cancelled++;
        }
        return cancelled;
    }

    /**
     * 회기 복원 대상 매핑 resolve: 일정 {@code mappingId} 우선, 없으면 ACTIVE 최신 1건 fallback.
     */
    private Optional<ConsultantClientMapping> resolveMappingForSessionRestore(
            String tenantId, Schedule schedule, Long consultantId, Long clientId) {
        Long mappingId = schedule.getMappingId();
        if (mappingId != null) {
            Optional<ConsultantClientMapping> byId = mappingRepository.findByTenantIdAndId(tenantId, mappingId);
            if (byId.isPresent()) {
                ConsultantClientMapping mapping = byId.get();
                if (mapping.getStatus() == ConsultantClientMapping.MappingStatus.ACTIVE
                        || mapping.getStatus() == ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED) {
                    return byId;
                }
                // 결제 대기 매핑의 회차는 차감 없이 붙은 것이라 다른 결제 매핑으로 복원을 넘기지 않는다.
                if (MappingPaymentScheduleGate.blocksSessionConsumeFallback(
                        mapping.getStatus(), mapping.getPaymentTiming())) {
                    return byId;
                }
                log.warn("일정 mappingId 매핑이 ACTIVE/SESSIONS_EXHAUSTED 아님 — fallback: scheduleId={}, mappingId={}, status={}",
                        schedule.getId(), mappingId, mapping.getStatus());
            } else {
                log.warn("일정 mappingId 매핑 없음 — fallback: scheduleId={}, mappingId={}",
                        schedule.getId(), mappingId);
            }
        }
        List<ConsultantClientMapping> candidates = mappingRepository
                .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(tenantId, consultantId, clientId);
        return ScheduleMappingContextResolver.selectLatestActiveOrExhaustedMapping(
                MonthlySubscriptionMappingResolver.usableOn(candidates, schedule.getDate()));
    }

     /**
     * 관리자 역할 여부 확인
     */
    private boolean isAdminRole(String userRole) {
        if (userRole == null) {
            return false;
        }
        try {
            UserRole role = UserRole.fromString(userRole);
            return role != null && role.isAdmin();
        } catch (Exception e) {
            log.warn("역할 확인 실패: {}", userRole, e);
            return false;
        }
    }

    private boolean isStaffRole(String userRole) {
        if (userRole == null) {
            return false;
        }
        try {
            UserRole role = UserRole.fromString(userRole);
            return role != null && role.isStaff();
        } catch (Exception e) {
            log.warn("역할 확인 실패: {}", userRole, e);
            return false;
        }
    }

     /**
     * 상담사 역할 여부 확인
     */
    private boolean isConsultantRole(String userRole) {
        if (userRole == null) {
            return false;
        }
        try {
            UserRole role = UserRole.fromString(userRole);
            return role != null && role.isConsultant();
        } catch (Exception e) {
            log.warn("역할 확인 실패: {}", userRole, e);
            return false;
        }
    }

    private boolean adminCounselingOwnSchedulesOnly(Long userId, String userRole) {
        if (userId == null || userRole == null) {
            return false;
        }
        UserRole r = UserRole.fromString(userRole);
        if (r != UserRole.ADMIN) {
            return false;
        }
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            return false;
        }
        return userRepository.findByTenantIdAndId(tenantId, userId)
                .map(u -> Boolean.TRUE.equals(u.getCounselingEnabled()))
                .orElse(false);
    }

    private boolean scheduleAdminSeesAllTenant(Long userId, String userRole) {
        if (adminCounselingOwnSchedulesOnly(userId, userRole)) {
            return false;
        }
        return isAdminRole(userRole) || isStaffRole(userRole);
    }

    private boolean scheduleUsesConsultantOwnScope(Long userId, String userRole) {
        return isConsultantRole(userRole) || adminCounselingOwnSchedulesOnly(userId, userRole);
    }

    private boolean matchesClientScheduleRole(String userRole) {
        if (userRole == null) {
            return false;
        }
        String clientRoleCode = getRoleCodeFromCommonCode(UserRole.CLIENT.name());
        return UserRole.CLIENT.name().equalsIgnoreCase(userRole)
                || clientRoleCode.equalsIgnoreCase(userRole);
    }

    /**
     * date/date-range 등 CLIENT·미지원 조회 역할을 HTTP 500 대신 400으로 표면화한다.
     *
     * @param userId 요청 사용자 PK
     * @param userRole 요청 역할 문자열
     * @throws IllegalArgumentException 항상 (호출부가 분기 끝에서만 사용)
     */
    private void rejectUnsupportedScheduleQueryRole(Long userId, String userRole) {
        log.warn("❌ 지원하지 않는 스케줄 조회 역할: 사용자 {}, 역할 {}", userId, userRole);
        throw new IllegalArgumentException("지원하지 않는 조회 역할입니다.");
    }

     /**
     * 권한 기반 스케줄 조회 (상담사 이름 포함)
     */
    @Override
    public List<ScheduleResponse> findSchedulesWithNamesByUserRole(Long userId, String userRole) {
        log.info("🔐 권한 기반 스케줄 조회 (이름 포함): 사용자 {}, 역할 {}", userId, userRole);

        // 읽기 경로 write 루프 제외 — 자동완료는 배치/POST /auto-complete
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<Schedule> schedules;
        if (scheduleAdminSeesAllTenant(userId, userRole)) {
            log.info("👑 관리자 권한으로 모든 스케줄 조회");
            schedules = scheduleRepository.findByTenantId(tenantId);
        } else if (scheduleUsesConsultantOwnScope(userId, userRole)) {
            log.info("👨‍⚕️ 상담사 권한으로 자신의 스케줄만 조회: {}", userId);
            schedules = scheduleRepository.findByTenantIdAndConsultantId(tenantId, userId);
        } else if (matchesClientScheduleRole(userRole)) {
            log.info("👤 내담자 권한으로 자신의 스케줄만 조회: {}", userId);
            schedules = scheduleRepository.findByTenantIdAndClientId(tenantId, userId);
        } else {
            rejectUnsupportedScheduleQueryRole(userId, userRole);
            schedules = new ArrayList<>();
        }

        return toScheduleResponsesWithVacations(
                tenantId, schedules, getVacationSchedules(userId, userRole, null, null));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleResponse> findSchedulesWithNamesByUserRoleAndDateBetween(
            Long userId, String userRole, LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new IllegalArgumentException("startDate와 endDate는 모두 필요합니다.");
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<Schedule> schedules = findSchedulesByUserRoleAndDateBetween(userId, userRole, startDate, endDate);
        return toScheduleResponsesWithVacations(
                tenantId, schedules, getVacationSchedules(userId, userRole, startDate, endDate));
    }

    /**
     * 일정 엔티티를 목록 DTO 로 변환한 뒤 휴가 DTO 를 뒤에 붙인다 (전량·날짜 범위 경로 공용).
     */
    private List<ScheduleResponse> toScheduleResponsesWithVacations(
            String tenantId, List<Schedule> schedules, List<ScheduleResponse> vacationDtos) {
        Map<String, ConsultantClientMapping> mappingLookup =
                ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(tenantId, mappingRepository);
        List<ScheduleResponse> scheduleDtos = convertToScheduleDtosBatched(tenantId, schedules, mappingLookup);

        scheduleDtos.addAll(vacationDtos);

        log.info("📅 총 스케줄 데이터: 일반 {}개, 휴가 {}개, 합계 {}개",
                schedules.size(), vacationDtos.size(), scheduleDtos.size());

        return scheduleDtos;
    }

     /**
     * 권한 기반 페이지네이션 스케줄 조회 (상담사 이름 포함)
     */
    @Override
    @Transactional(readOnly = true)
    public Page<ScheduleResponse> findSchedulesWithNamesByUserRolePaged(Long userId, String userRole, Pageable pageable) {
        log.info("🔐 권한 기반 페이지네이션 스케줄 조회 (이름 포함): 사용자 {}, 역할 {}, 페이지 {}", userId, userRole, pageable.getPageNumber());

        String tenantId = TenantContextHolder.getRequiredTenantId();
        Page<Schedule> schedulePage;
        if (scheduleAdminSeesAllTenant(userId, userRole)) {
            log.info("👑 관리자 권한으로 모든 스케줄 페이지네이션 조회");
            schedulePage = scheduleRepository.findByTenantId(tenantId, pageable);
        } else if (scheduleUsesConsultantOwnScope(userId, userRole)) {
            log.info("👨‍⚕️ 상담사 권한으로 자신의 스케줄만 페이지네이션 조회: {}", userId);
            schedulePage = scheduleRepository.findByTenantIdAndConsultantId(tenantId, userId, pageable);
        } else if (matchesClientScheduleRole(userRole)) {
            log.info("👤 내담자 권한으로 자신의 스케줄만 페이지네이션 조회: {}", userId);
            // UX: 내담자 "내 상담 → 완료" 탭은 최근 상담이 위에 오도록 date·startTime DESC 로 결정적 페이징한다.
            // FE 가 status 별로 한 번 더 정렬하므로 예정 탭(가까운 일정 우선)도 동일 페이지 데이터로 안전하게 표현 가능.
            Pageable clientPageable = PageRequest.of(
                    pageable.getPageNumber(),
                    pageable.getPageSize(),
                    Sort.by(Sort.Order.desc("date"), Sort.Order.desc("startTime"), Sort.Order.desc("id"))
            );
            schedulePage = scheduleRepository.findByTenantIdAndClientId(tenantId, userId, clientPageable);
        } else {
            rejectUnsupportedScheduleQueryRole(userId, userRole);
            schedulePage = Page.empty(pageable);
        }

        Map<String, ConsultantClientMapping> mappingLookup =
                ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(tenantId, mappingRepository);
        List<ScheduleResponse> dtos = convertToScheduleDtosBatched(
                tenantId, schedulePage.getContent(), mappingLookup);
        return new PageImpl<>(dtos, schedulePage.getPageable(), schedulePage.getTotalElements());
    }

    /**
     * {@link #findSchedulesWithNamesByUserRole(Long, String)} 과 동일한 권한 스코프로 단건 접근 가능 여부.
     *
     * @param userId 요청 사용자 PK
     * @param userRole 요청 역할 문자열
     * @param schedule 이미 테넌트로 조회된 스케줄
     * @return 허용이면 true
     */
    @Override
    @Transactional(readOnly = true)
    public boolean canAccessScheduleDetail(Long userId, String userRole, Schedule schedule) {
        if (userId == null || userRole == null || schedule == null) {
            return false;
        }
        if (scheduleAdminSeesAllTenant(userId, userRole)) {
            return true;
        }
        if (scheduleUsesConsultantOwnScope(userId, userRole)) {
            return Objects.equals(schedule.getConsultantId(), userId);
        }
        if (matchesClientScheduleRole(userRole)) {
            return Objects.equals(schedule.getClientId(), userId);
        }
        return false;
    }

     /**
     * 휴가 데이터를 ScheduleDto로 변환.
     * startDate·endDate 가 모두 있으면 vacation_date 양끝 포함 범위만 DB 에서 조회하고, 하나라도 없으면 전량 조회.
     */
    private List<ScheduleResponse> getVacationSchedules(
            Long userId, String userRole, LocalDate startDate, LocalDate endDate) {
        boolean ranged = startDate != null && endDate != null;
        log.info("🏖️ 휴가 스케줄 조회: 사용자 {}, 역할 {}, 기간 {} ~ {}", userId, userRole, startDate, endDate);

        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<Vacation> vacations;
        if (scheduleAdminSeesAllTenant(userId, userRole)) {
            // 표준화 2025-12-06: 테넌트 필터링 필수
            vacations = ranged
                    ? vacationRepository.findByTenantIdAndDateRange(tenantId, startDate, endDate)
                    : vacationRepository.findByTenantIdAndIsDeletedFalseOrderByVacationDateAsc(tenantId);
        } else if (scheduleUsesConsultantOwnScope(userId, userRole)) {
            // 표준화 2025-12-06: 테넌트 필터링 필수
            vacations = ranged
                    ? vacationRepository.findByTenantIdAndConsultantIdAndDateRange(
                            tenantId, userId, startDate, endDate)
                    : vacationRepository.findByTenantIdAndConsultantIdAndIsDeletedFalseOrderByVacationDateAsc(
                            tenantId, userId);
        } else {
            return new ArrayList<>();
        }
        
        Set<Long> vacationConsultantIds = vacations.stream()
            .map(Vacation::getConsultantId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Long, User> consultantsById = scheduleListBatchLoader.loadUsersById(tenantId, vacationConsultantIds);
        Map<Vacation.VacationType, String> typeTitleByType = new java.util.EnumMap<>(Vacation.VacationType.class);
        return vacations.stream()
            .map(vacation -> convertVacationToScheduleDto(
                    vacation,
                    consultantsById.get(vacation.getConsultantId()),
                    typeTitleByType.computeIfAbsent(vacation.getVacationType(), this::getVacationTypeTitle)))
            .collect(java.util.stream.Collectors.toList());
    }
    
     /**
     * Vacation 엔티티를 ScheduleDto로 변환
     */
    private ScheduleResponse convertVacationToScheduleDto(
            Vacation vacation, User consultant, String vacationTypeTitle) {
        ScheduleResponse request = new ScheduleResponse();
        request.setId(vacation.getId() + 100000L); // 휴가 ID는 100000 이상으로 설정하여 구분
        request.setConsultantId(vacation.getConsultantId());
        request.setClientId(null); // 휴가는 내담자 없음
        request.setDate(vacation.getVacationDate());
        request.setStartTime(vacation.getStartTime() != null ? vacation.getStartTime() : LocalTime.of(0, 0));
        request.setEndTime(vacation.getEndTime() != null ? vacation.getEndTime() : LocalTime.of(23, 59));
        request.setStatus(ScheduleStatus.VACATION.name()); // 휴가 상태
        request.setScheduleType("VACATION");
        request.setConsultationType("VACATION");
        request.setVacationType(vacation.getVacationType().name()); // 휴가 유형 추가
        request.setDescription(vacation.getReason());
        request.setCreatedAt(vacation.getCreatedAt());
        request.setUpdatedAt(vacation.getUpdatedAt());
        
        if (consultant != null) {
            request.setConsultantName(consultant.getName());
        }
        
        request.setTitle((consultant != null ? consultant.getName() : "") + " - " + vacationTypeTitle);
        
        return request;
    }
    
     /**
     * 휴가 타입별 제목 반환 (데이터베이스 코드 사용)
     */
    private String getVacationTypeTitle(Vacation.VacationType type) {
        try {
            String codeName = commonCodeService.getCodeName("VACATION_TYPE", type.name());
            if (!codeName.equals(type.name())) {
                return codeName; // 데이터베이스에서 찾은 한글명 반환
            }
        } catch (Exception e) {
            log.warn("휴가 타입 코드 조회 실패: {} -> 기본값 사용", type.name());
        }
        
        switch (type) {
            case MORNING:
                return "🌅 오전 휴가 (09:00-13:00)";
            case MORNING_HALF_DAY:
                return "🌅 오전반차 (09:00-14:00)";
            case MORNING_HALF_1:
                return "🌅 오전 반반차 1 (09:00-11:00)";
            case MORNING_HALF_2:
                return "🌅 오전 반반차 2 (11:00-13:00)";
            case AFTERNOON:
                return "🌆 오후 휴가 (14:00-18:00)";
            case AFTERNOON_HALF_DAY:
                return "🌆 오후반차 (14:00-18:00)";
            case AFTERNOON_HALF_1:
                return "🌆 오후 반반차 1 (14:00-16:00)";
            case AFTERNOON_HALF_2:
                return "🌆 오후 반반차 2 (16:00-18:00)";
            case CUSTOM_TIME:
                return "⏰ 사용자 정의 휴가";
            case ALL_DAY:
            case FULL_DAY:
            default:
                return "🏖️ 하루 종일 휴가";
        }
    }

     /**
     * Schedule 엔티티를 ScheduleDto로 변환 (상담사 이름 포함)
     */
    private ScheduleResponse convertToScheduleDto(Schedule schedule) {
        String tenantId = schedule.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        Map<String, ConsultantClientMapping> mappingLookup =
                ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(tenantId, mappingRepository);
        return convertToScheduleDto(schedule, mappingLookup);
    }

    private ScheduleResponse convertToScheduleDto(
            Schedule schedule,
            Map<String, ConsultantClientMapping> mappingLookup) {
        return convertToScheduleDto(schedule, mappingLookup, null, null);
    }

    private ScheduleResponse convertToScheduleDto(
            Schedule schedule,
            Map<String, ConsultantClientMapping> mappingLookup,
            Map<Long, String> vehiclePlateByClientId,
            Map<Long, String> vehiclePlateByConsultantId) {
        log.info("🔍 스케줄 변환 시작: scheduleId={}, consultantId={}, clientId={}", 
                schedule.getId(), schedule.getConsultantId(), schedule.getClientId());

        User consultant = null;
        User client = null;
        try {
            consultant = findUserByTenantContext(schedule.getTenantId(), schedule.getConsultantId()).orElse(null);
            if (schedule.getClientId() != null) {
                client = findUserByTenantContext(schedule.getTenantId(), schedule.getClientId()).orElse(null);
            }
        } catch (Exception e) {
            log.warn("상담사/클라이언트 정보 조회 실패: {}", e.getMessage());
        }

        String tenantId = schedule.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        com.coresolution.consultation.entity.Client clientEntity = null;
        if (schedule.getClientId() != null && tenantId != null && !tenantId.isEmpty()) {
            clientEntity = scheduleListBatchLoader
                    .loadClientsById(tenantId, java.util.Set.of(schedule.getClientId()))
                    .get(schedule.getClientId());
        }
        ScheduleMappingResponseContext mappingContext = ScheduleMappingContextResolver.resolveForScheduleResponse(
                schedule, tenantId, mappingRepository, mappingLookup, clientEntity);

        // 누적 = 과거 회기수 + 해당 일정 시점까지의 client lifetime 일정 카운트.
        // 사용자 정의 (2026-06-05): "그 일정 시점의 누적 = 클릭 시점까지 그 내담자가 받은
        // 모든 일정의 카운트" (매핑 경계 무관). sessionSequence(매핑 내 회차) 는 다른 매핑은
        // 카운트 못하므로 SSOT 아님.
        Long lifetimeSequenceCount = null;
        if (schedule.getClientId() != null && schedule.getId() != null
                && schedule.getDate() != null
                && tenantId != null && !tenantId.isEmpty()) {
            try {
                lifetimeSequenceCount = scheduleRepository.countSequenceUpToSchedule(
                        tenantId,
                        schedule.getClientId(),
                        schedule.getDate(),
                        schedule.getId());
            } catch (Exception e) {
                log.warn("⚠️ lifetime sequence 조회 실패: clientId={}, scheduleId={}, error={}",
                        schedule.getClientId(), schedule.getId(), e.getMessage());
            }
        }
        return buildScheduleDto(schedule, consultant, client, mappingContext, lifetimeSequenceCount,
                new ScheduleDtoLookups(
                        vehiclePlateByClientId,
                        vehiclePlateByConsultantId,
                        this::convertScheduleTypeToKorean,
                        this::convertConsultationTypeToKorean));
    }

    /**
     * 목록 DTO 일괄 변환 — 사용자·매칭·누적 회기는 {@link ScheduleListBatchLoader} 고정 쿼리,
     * 유형 한글명은 요청 안에서 값별 1회만 조회. 필드 값은 {@link #convertToScheduleDto} 와 같다.
     */
    private List<ScheduleResponse> convertToScheduleDtosBatched(
            String tenantId,
            List<Schedule> schedules,
            Map<String, ConsultantClientMapping> mappingLookup) {
        if (schedules.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, User> usersById = scheduleListBatchLoader.loadUsersById(
                tenantId, ScheduleListBatchLoader.collectParticipantIds(schedules));
        Map<Long, ScheduleMappingResponseContext> mappingContextByScheduleId =
                scheduleListBatchLoader.buildMappingContextByScheduleId(tenantId, schedules, mappingLookup);
        Map<Long, Long> lifetimeSequenceCountByScheduleId =
                scheduleListBatchLoader.buildLifetimeSequenceCountByScheduleId(tenantId, schedules);
        ScheduleDtoLookups lookups = new ScheduleDtoLookups(
                buildVehiclePlateByClientId(tenantId, schedules),
                buildVehiclePlateByConsultantId(tenantId, schedules),
                memoizeCodeName(this::convertScheduleTypeToKorean),
                memoizeCodeName(this::convertConsultationTypeToKorean));
        ScheduleMappingResponseContext emptyMappingContext = ScheduleMappingResponseContext.empty();

        List<ScheduleResponse> out = new ArrayList<>(schedules.size());
        for (Schedule schedule : schedules) {
            out.add(buildScheduleDto(
                    schedule,
                    usersById.get(schedule.getConsultantId()),
                    schedule.getClientId() != null ? usersById.get(schedule.getClientId()) : null,
                    mappingContextByScheduleId.getOrDefault(schedule.getId(), emptyMappingContext),
                    lifetimeSequenceCountByScheduleId.get(schedule.getId()),
                    lookups));
        }
        return out;
    }

    private static UnaryOperator<String> memoizeCodeName(UnaryOperator<String> resolver) {
        Map<String, String> cache = new HashMap<>();
        return value -> value == null ? resolver.apply(null) : cache.computeIfAbsent(value, resolver);
    }

    /** 목록 DTO 조립 시 행과 무관한 조회 결과 묶음 */
    private record ScheduleDtoLookups(
            Map<Long, String> vehiclePlateByClientId,
            Map<Long, String> vehiclePlateByConsultantId,
            UnaryOperator<String> scheduleTypeName,
            UnaryOperator<String> consultationTypeName) {
    }

    private ScheduleResponse buildScheduleDto(
            Schedule schedule,
            User consultant,
            User client,
            ScheduleMappingResponseContext mappingContext,
            Long lifetimeSequenceCount,
            ScheduleDtoLookups lookups) {
        String consultantName = "알 수 없음";
        String consultantProfessionalProviderTypeCode = null;
        String consultantProfileImageUrl = null;
        String clientName = "알 수 없음";
        String clientProfileImageUrl = null;
        Long clientPastSessionCount = null;
        String vehiclePlate = null;
        String consultantVehiclePlate = null;
        String plateTenantId = schedule.getTenantId() != null && !schedule.getTenantId().isEmpty()
                ? schedule.getTenantId()
                : TenantContextHolder.getTenantId();

        try {
            if (consultant != null && consultant.getIsActive()) {
                consultantName = scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(consultant);
                consultantProfileImageUrl = nullableUserProfileImageUrl(consultant);
            } else if (consultant != null && !consultant.getIsActive()) {
                consultantName = scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(consultant) + " (비활성)";
                consultantProfileImageUrl = nullableUserProfileImageUrl(consultant);
            }
            if (consultant != null) {
                consultantProfessionalProviderTypeCode = resolveProfessionalProviderTypeCode(consultant);
            }
            if (schedule.getConsultantId() != null) {
                consultantVehiclePlate = resolveVehiclePlateForConsultant(
                        plateTenantId, schedule.getConsultantId(), lookups.vehiclePlateByConsultantId());
            }

            if (schedule.getClientId() != null) {
                if (client != null) {
                    clientProfileImageUrl = nullableUserProfileImageUrl(client);
                    clientPastSessionCount = client.getPastSessionCount();
                    if (client.getIsActive()) {
                        clientName = scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(client);
                    } else {
                        clientName = scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(client) + " (비활성)";
                    }
                }
                vehiclePlate = resolveVehiclePlateForClient(
                        plateTenantId, schedule.getClientId(), lookups.vehiclePlateByClientId());
            }
        } catch (Exception e) {
            log.warn("상담사/클라이언트 정보 조회 실패: {}", e.getMessage());
        }

        log.debug("✅ 최종 변환 결과");

        ScheduleResponse response = ScheduleResponse.builder()
            .id(schedule.getId())
            .consultantId(schedule.getConsultantId())
            .consultantName(consultantName)
            .consultantProfessionalProviderTypeCode(consultantProfessionalProviderTypeCode)
            .consultantProfileImageUrl(consultantProfileImageUrl)
            .clientId(schedule.getClientId())
            .clientName(clientName)
            .clientProfileImageUrl(clientProfileImageUrl)
            .vehiclePlate(vehiclePlate)
            .consultantVehiclePlate(consultantVehiclePlate)
            .date(schedule.getDate())
            .startTime(schedule.getStartTime())
            .endTime(schedule.getEndTime())
            .status(schedule.getStatus().name())
            .scheduleType(lookups.scheduleTypeName().apply(schedule.getScheduleType()))
            .consultationType(lookups.consultationTypeName().apply(schedule.getConsultationType()))
            .title(schedule.getTitle())
            .description(schedule.getDescription())
            .notes(schedule.getNotes())
            .createdAt(schedule.getCreatedAt())
            .updatedAt(schedule.getUpdatedAt())
            .mappingId(mappingContext.getMappingId())
            .engagementType(mappingContext.getEngagementType())
            .paymentTiming(mappingContext.getPaymentTiming())
            .totalSessions(mappingContext.getTotalSessions())
            .remainingSessions(mappingContext.getRemainingSessions())
            .sessionSequence(schedule.getSessionSequence())
            .packageName(mappingContext.getPackageName())
            .displayPackageName(mappingContext.getDisplayPackageName())
            .mergedPackageNames(mappingContext.getMergedPackageNames())
            .build();
        response.applyCombinedSessions(
                clientPastSessionCount,
                mappingContext.getTotalSessions(),
                mappingContext.getRemainingSessions(),
                schedule.getSessionSequence());
        response.applyClientLifetimeSession(clientPastSessionCount, lifetimeSequenceCount);
        return response;
    }

    /**
     * 스케줄 목록용 내담자 차량번호 배치 맵.
     *
     * @param tenantId 테넌트 ID
     * @param schedules 스케줄 목록
     * @return clientId → vehiclePlate
     */
    private Map<Long, String> buildVehiclePlateByClientId(String tenantId, List<Schedule> schedules) {
        if (tenantId == null || tenantId.isEmpty() || schedules == null || schedules.isEmpty()) {
            return Map.of();
        }
        List<Long> clientIds = schedules.stream()
                .map(Schedule::getClientId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        if (clientIds.isEmpty()) {
            return Map.of();
        }
        try {
            Map<Long, String> out = new HashMap<>();
            clientRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, clientIds)
                    .forEach(client -> out.put(client.getId(), client.getVehiclePlate()));
            return out;
        } catch (Exception e) {
            log.warn("⚠️ 내담자 차량번호 배치 조회 실패: tenantId={}, error={}", tenantId, e.getMessage());
            return Map.of();
        }
    }

    /**
     * 스케줄 목록용 상담사 차량번호 배치 맵.
     *
     * @param tenantId 테넌트 ID
     * @param schedules 스케줄 목록
     * @return consultantId → vehiclePlate
     * @since 2026-09-04
     */
    private Map<Long, String> buildVehiclePlateByConsultantId(String tenantId, List<Schedule> schedules) {
        if (tenantId == null || tenantId.isEmpty() || schedules == null || schedules.isEmpty()) {
            return Map.of();
        }
        List<Long> consultantIds = schedules.stream()
                .map(Schedule::getConsultantId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(java.util.stream.Collectors.toList());
        if (consultantIds.isEmpty()) {
            return Map.of();
        }
        try {
            Map<Long, String> out = new HashMap<>();
            consultantRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, consultantIds)
                    .forEach(consultant -> out.put(consultant.getId(), consultant.getVehiclePlate()));
            return out;
        } catch (Exception e) {
            log.warn("⚠️ 상담사 차량번호 배치 조회 실패: tenantId={}, error={}", tenantId, e.getMessage());
            return Map.of();
        }
    }

    /**
     * 배치 맵 우선, 없으면 clients 단건 조회로 차량번호 해석.
     *
     * @param tenantId 테넌트 ID
     * @param clientId 내담자 ID
     * @param vehiclePlateByClientId 사전 로드 맵(null 허용)
     * @return 차량번호 또는 null
     */
    private String resolveVehiclePlateForClient(
            String tenantId,
            Long clientId,
            Map<Long, String> vehiclePlateByClientId) {
        if (clientId == null) {
            return null;
        }
        if (vehiclePlateByClientId != null) {
            return vehiclePlateByClientId.get(clientId);
        }
        if (tenantId == null || tenantId.isEmpty()) {
            return null;
        }
        try {
            return clientRepository.findByTenantIdAndId(tenantId, clientId)
                    .map(com.coresolution.consultation.entity.Client::getVehiclePlate)
                    .orElse(null);
        } catch (Exception e) {
            log.warn("⚠️ 내담자 차량번호 단건 조회 실패: clientId={}, error={}", clientId, e.getMessage());
            return null;
        }
    }

    /**
     * 배치 맵 우선, 없으면 consultants 단건 조회로 차량번호 해석.
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param vehiclePlateByConsultantId 사전 로드 맵(null 허용)
     * @return 차량번호 또는 null
     * @since 2026-09-04
     */
    private String resolveVehiclePlateForConsultant(
            String tenantId,
            Long consultantId,
            Map<Long, String> vehiclePlateByConsultantId) {
        if (consultantId == null) {
            return null;
        }
        if (vehiclePlateByConsultantId != null) {
            return vehiclePlateByConsultantId.get(consultantId);
        }
        if (tenantId == null || tenantId.isEmpty()) {
            return null;
        }
        try {
            return consultantRepository.findByTenantIdAndId(tenantId, consultantId)
                    .map(com.coresolution.consultation.entity.Consultant::getVehiclePlate)
                    .orElse(null);
        } catch (Exception e) {
            log.warn("⚠️ 상담사 차량번호 단건 조회 실패: consultantId={}, error={}", consultantId, e.getMessage());
            return null;
        }
    }

    private static String nullableUserProfileImageUrl(User user) {
        if (user == null || user.getProfileImageUrl() == null) {
            return null;
        }
        String url = user.getProfileImageUrl().trim();
        return url.isEmpty() ? null : url;
    }

    /**
     * 사용자의 역할(UserRole)로부터 전문가 유형 코드를 유추합니다.
     * DB에 professionalProviderTypeCode가 설정되지 않은 레거시 데이터에 대한 fallback.
     *
     * @param user 대상 사용자
     * @return 유추된 전문가 유형 코드, 유추 불가 시 null
     */
    private String resolveProfessionalProviderTypeCode(User user) {
        if (user == null) {
            return null;
        }
        String code = user.getProfessionalProviderTypeCode();
        if (code != null && !code.trim().isEmpty()) {
            return code;
        }
        UserRole role = user.getRole();
        if (role == null) {
            return null;
        }
        switch (role) {
            case CONSULTANT:
                return ProfessionalProviderTypeConstants.DEFAULT_TYPE_CODE_VALUE;
            default:
                return null;
        }
    }

     /**
     * 상태값을 한글로 변환 (데이터베이스 기반)
     */
    private String convertStatusToKorean(String status) {
        if (status == null) return "알 수 없음";
        
        try {
            return commonCodeService.getCodeName("STATUS", status);
        } catch (Exception e) {
            log.warn("상태값 변환 실패: {} -> 기본값 사용", status);
            return status;
        }
    }

     /**
     * 스케줄 타입을 한글로 변환 (데이터베이스 기반)
     */
    private String convertScheduleTypeToKorean(String scheduleType) {
        if (scheduleType == null) return "알 수 없음";
        
        try {
            return commonCodeService.getCodeName("SCHEDULE_TYPE", scheduleType);
        } catch (Exception e) {
            log.warn("스케줄 타입 변환 실패: {} -> 기본값 사용", scheduleType);
            return scheduleType;
        }
    }

     /**
     * 상담 유형을 한글로 변환 (데이터베이스 기반)
     */
    private String convertConsultationTypeToKorean(String consultationType) {
        if (consultationType == null) return "알 수 없음";
        
        try {
            return commonCodeService.getCodeName("CONSULTATION_TYPE", consultationType);
        } catch (Exception e) {
            log.warn("상담 유형 변환 실패: {} -> 기본값 사용", consultationType);
            return consultationType;
        }
    }


     /**
     * 시간이 지난 확정된 스케줄을 자동으로 완료 처리
     */
    @Override
    @Transactional
    public void autoCompleteExpiredSchedules() {
        log.info("🔄 시간이 지난 스케줄 자동 완료 처리 시작");
        
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        LocalTime currentTime = now.toLocalTime();
        
        int completedCount = 0;
        
        try {
            List<Schedule> todayExpiredSchedules = scheduleRepository.findExpiredConfirmedSchedules(tenantId, today, currentTime);
            
            for (Schedule schedule : todayExpiredSchedules) {
                try {
                    Schedule latestSchedule = scheduleRepository.findByTenantIdAndId(tenantId, schedule.getId()).orElse(null);
                    if (latestSchedule != null && ScheduleStatus.CONFIRMED.equals(latestSchedule.getStatus())
                            && !isBeforeSessionStart(latestSchedule)) {
                        boolean hasRecord = hasConsultationRecordSsot(tenantId, latestSchedule);
                        if (hasRecord) {
                            // 패치 7.3: COMPLETED 전환 직전 멱등 회기 차감 (미결제 매핑이면 silent skip → 배치 잡 처리)
                            deductSessionAtCompletionIfNeeded(latestSchedule);
                            latestSchedule.setStatus(ScheduleStatus.COMPLETED);
                            latestSchedule.setUpdatedAt(LocalDateTime.now());
                            scheduleRepository.save(latestSchedule);
                            salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(latestSchedule);
                            dispatchSessionLifecycleAfterCompletion(latestSchedule);
                            completedCount++;
                            log.info("✅ 오늘 확정 스케줄 자동 완료: ID={}, 제목={}, 시간={}", 
                                latestSchedule.getId(), latestSchedule.getTitle(), latestSchedule.getStartTime());
                        } else {
                            try {
                                plSqlScheduleValidationService.createConsultationRecordReminder(
                                    latestSchedule.getId(), latestSchedule.getConsultantId(), latestSchedule.getClientId(),
                                    latestSchedule.getDate(), "상담일지 누락 안내");
                            } catch (Exception e) { log.warn("상담일지 리마인더 생성 실패: {}", e.getMessage()); }
                        }
                    }
                } catch (Exception e) {
                    log.error("❌ 오늘 스케줄 자동 완료 실패: ID={}, 오류={}", schedule.getId(), e.getMessage());
                }
            }
            
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            List<Schedule> pastBookedSchedules = scheduleRepository.findByDateBeforeAndStatus(tenantId, today, ScheduleStatus.BOOKED);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            List<Schedule> pastConfirmedSchedules = scheduleRepository.findByDateBeforeAndStatus(tenantId, today, ScheduleStatus.CONFIRMED);
            
            for (Schedule schedule : pastBookedSchedules) {
                try {
                    Schedule latestSchedule = scheduleRepository.findByTenantIdAndId(tenantId, schedule.getId()).orElse(null);
                    if (latestSchedule != null && ScheduleStatus.BOOKED.equals(latestSchedule.getStatus())
                            && !isBeforeSessionStart(latestSchedule)) {
                        boolean hasRecord = hasConsultationRecordSsot(tenantId, latestSchedule);
                        if (hasRecord) {
                            // 패치 7.3: COMPLETED 전환 직전 멱등 회기 차감 (미결제 매핑이면 silent skip → 배치 잡 처리)
                            deductSessionAtCompletionIfNeeded(latestSchedule);
                            latestSchedule.setStatus(ScheduleStatus.COMPLETED);
                            latestSchedule.setUpdatedAt(LocalDateTime.now());
                            scheduleRepository.save(latestSchedule);
                            salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(latestSchedule);
                            dispatchSessionLifecycleAfterCompletion(latestSchedule);
                            completedCount++;
                            log.info("✅ 지난 예약 스케줄 자동 완료: ID={}, 제목={}, 날짜={}, 시간={}", 
                                latestSchedule.getId(), latestSchedule.getTitle(), latestSchedule.getDate(), latestSchedule.getStartTime());
                        } else {
                            try {
                                plSqlScheduleValidationService.createConsultationRecordReminder(
                                    latestSchedule.getId(), latestSchedule.getConsultantId(), latestSchedule.getClientId(),
                                    latestSchedule.getDate(), "상담일지 누락 안내");
                            } catch (Exception e) { log.warn("상담일지 리마인더 생성 실패: {}", e.getMessage()); }
                        }
                    }
                } catch (Exception e) {
                    log.error("❌ 지난 예약 스케줄 자동 완료 실패: ID={}, 오류={}", schedule.getId(), e.getMessage());
                }
            }
            
            for (Schedule schedule : pastConfirmedSchedules) {
                try {
                    Schedule latestSchedule = scheduleRepository.findByTenantIdAndId(tenantId, schedule.getId()).orElse(null);
                    if (latestSchedule != null && ScheduleStatus.CONFIRMED.equals(latestSchedule.getStatus())
                            && !isBeforeSessionStart(latestSchedule)) {
                        boolean hasRecord = hasConsultationRecordSsot(tenantId, latestSchedule);
                        if (hasRecord) {
                            // 패치 7.3: COMPLETED 전환 직전 멱등 회기 차감 (미결제 매핑이면 silent skip → 배치 잡 처리)
                            deductSessionAtCompletionIfNeeded(latestSchedule);
                            latestSchedule.setStatus(ScheduleStatus.COMPLETED);
                            latestSchedule.setUpdatedAt(LocalDateTime.now());
                            scheduleRepository.save(latestSchedule);
                            salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(latestSchedule);
                            dispatchSessionLifecycleAfterCompletion(latestSchedule);
                            completedCount++;
                            log.info("✅ 지난 확정 스케줄 자동 완료: ID={}, 제목={}, 날짜={}, 시간={}", 
                                latestSchedule.getId(), latestSchedule.getTitle(), latestSchedule.getDate(), latestSchedule.getStartTime());
                        } else {
                            try {
                                plSqlScheduleValidationService.createConsultationRecordReminder(
                                    latestSchedule.getId(), latestSchedule.getConsultantId(), latestSchedule.getClientId(),
                                    latestSchedule.getDate(), "상담일지 누락 안내");
                            } catch (Exception e) { log.warn("상담일지 리마인더 생성 실패: {}", e.getMessage()); }
                        }
                    }
                } catch (Exception e) {
                    log.error("❌ 지난 확정 스케줄 자동 완료 실패: ID={}, 오류={}", schedule.getId(), e.getMessage());
                }
            }
            
            List<Schedule> pastInProgressSchedules = scheduleRepository.findByDateBeforeAndStatus(
                    tenantId, today, ScheduleStatus.IN_PROGRESS);
            for (Schedule schedule : pastInProgressSchedules) {
                try {
                    Schedule latestSchedule = scheduleRepository.findByTenantIdAndId(tenantId, schedule.getId()).orElse(null);
                    if (latestSchedule != null && ScheduleStatus.IN_PROGRESS.equals(latestSchedule.getStatus())
                            && !isBeforeSessionStart(latestSchedule)) {
                        boolean hasRecord = hasConsultationRecordSsot(tenantId, latestSchedule);
                        if (hasRecord) {
                            // 패치 7.3: COMPLETED 전환 직전 멱등 회기 차감 (미결제 매핑이면 silent skip → 배치 잡 처리)
                            deductSessionAtCompletionIfNeeded(latestSchedule);
                            latestSchedule.setStatus(ScheduleStatus.COMPLETED);
                            latestSchedule.setUpdatedAt(LocalDateTime.now());
                            scheduleRepository.save(latestSchedule);
                            salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(latestSchedule);
                            dispatchSessionLifecycleAfterCompletion(latestSchedule);
                            completedCount++;
                            log.info("✅ 지난 진행중 스케줄 자동 완료: ID={}, 제목={}, 날짜={}, 시간={}",
                                    latestSchedule.getId(), latestSchedule.getTitle(), latestSchedule.getDate(), latestSchedule.getStartTime());
                        } else {
                            try {
                                plSqlScheduleValidationService.createConsultationRecordReminder(
                                        latestSchedule.getId(), latestSchedule.getConsultantId(), latestSchedule.getClientId(),
                                        latestSchedule.getDate(), "상담일지 누락 안내");
                            } catch (Exception e) {
                                log.warn("상담일지 리마인더 생성 실패: {}", e.getMessage());
                            }
                        }
                    }
                } catch (Exception e) {
                    log.error("❌ 지난 진행중 스케줄 자동 완료 실패: ID={}, 오류={}", schedule.getId(), e.getMessage());
                }
            }
            
        } catch (Exception e) {
            log.error("❌ 자동 완료 처리 중 오류 발생: {}", e.getMessage(), e);
        }
        
        log.info("🔄 자동 완료 처리 완료: {}개 스케줄 처리됨", completedCount);
    }

     /**
     * 특정 스케줄이 시간이 지났는지 확인
     */
    @Override
    public boolean isScheduleExpired(Schedule schedule) {
        if (schedule == null || !ScheduleStatus.CONFIRMED.name().equals(schedule.getStatus())) {
            return false;
        }
        
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        LocalTime currentTime = now.toLocalTime();
        
        return today.equals(schedule.getDate()) && currentTime.isAfter(schedule.getEndTime());
    }

     /**
     * 스케줄 상태를 한글로 변환 (공개 메서드)
     */
    @Override
    public String getStatusInKorean(String status) {
        return convertStatusToKorean(status);
    }

    /**
     * 통합 스케줄 — 월별 상담사별 COMPLETED 일정 카운트 (활성 상담사 0건 포함).
     *
     * <p>SSOT 정합:</p>
     * <ul>
     *   <li>완료 상태: {@link ScheduleStatus#COMPLETED} enum 만 전달 (하드코딩 금지).</li>
     *   <li>활성 상담사 source: {@link ConsultantRepository#findActiveConsultantsByTenantId}
     *       (CONSULTANT 등 전문가 본체) + {@link UserRepository#findCounselingEnabledAdminsByTenantId}
     *       (상담 겸직 ADMIN). {@code AdminServiceImpl.mergeConsultantActorsForTenant} 와 동일
     *       구성으로 어드민 통합 스케줄 셀렉터와 정합.</li>
     *   <li>표시명: {@link ScheduleListUserFieldsResolver#resolveDisplayNameForScheduleList(User)}.
     *       User.name 직접 사용 금지(암호화 컬럼).</li>
     *   <li>N+1 가드: 카운트 결과의 consultantId 중 활성 목록에 없는 id 만 한 번
     *       {@link UserRepository#findByTenantIdAndIdInAndIsDeletedFalse} 로 batch fetch.</li>
     * </ul>
     */
    @Override
    @Transactional(readOnly = true)
    public MonthlyConsultantCountsResponse getMonthlyConsultantCompletedCounts(int year, int month) {
        if (year < 1900 || year > 9999) {
            throw new IllegalArgumentException("year 는 1900~9999 범위여야 합니다. year=" + year);
        }
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("month 는 1~12 범위여야 합니다. month=" + month);
        }

        String tenantId = TenantContextHolder.getRequiredTenantId();
        YearMonth ym = YearMonth.of(year, month);
        LocalDate startDate = ym.atDay(1);
        LocalDate endDate = ym.atEndOfMonth();

        log.info("📊 월별 상담사 COMPLETED 카운트 조회: tenantId={}, year={}, month={}, period={}~{}",
                tenantId, year, month, startDate, endDate);

        List<Object[]> raw = scheduleRepository.countCompletedSchedulesByConsultantInDateRange(
                tenantId, ScheduleStatus.COMPLETED, startDate, endDate);
        Map<Long, Long> countByConsultantId = new HashMap<>();
        for (Object[] row : raw) {
            if (row == null || row.length < 2 || row[0] == null) {
                continue;
            }
            Long consultantId = ((Number) row[0]).longValue();
            long count = row[1] == null ? 0L : ((Number) row[1]).longValue();
            countByConsultantId.put(consultantId, count);
        }

        List<User> activeConsultants = loadActiveConsultantActors(tenantId);
        Map<Long, User> userById = new LinkedHashMap<>();
        for (User user : activeConsultants) {
            if (user != null && user.getId() != null) {
                userById.put(user.getId(), user);
            }
        }

        Set<Long> missingUserIds = new HashSet<>();
        for (Long consultantId : countByConsultantId.keySet()) {
            if (consultantId != null && !userById.containsKey(consultantId)) {
                missingUserIds.add(consultantId);
            }
        }
        if (!missingUserIds.isEmpty()) {
            List<User> recovered = userRepository.findByTenantIdAndIdInAndIsDeletedFalse(
                    tenantId, missingUserIds);
            for (User user : recovered) {
                if (user != null && user.getId() != null) {
                    userById.putIfAbsent(user.getId(), user);
                }
            }
        }

        // 활성 상담사 우선 정렬 → 활성 목록에 없지만 COMPLETED 가 있는 (탈퇴 등) 상담사를 뒤에 추가
        Map<Long, Boolean> orderedIds = new LinkedHashMap<>();
        for (Long id : userById.keySet()) {
            orderedIds.put(id, Boolean.TRUE);
        }
        for (Long id : countByConsultantId.keySet()) {
            if (id != null) {
                orderedIds.putIfAbsent(id, Boolean.TRUE);
            }
        }

        List<ConsultantCount> items = new ArrayList<>(orderedIds.size());
        for (Long consultantId : orderedIds.keySet()) {
            User user = userById.get(consultantId);
            String displayName = user != null
                    ? scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(user)
                    : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN;
            long count = countByConsultantId.getOrDefault(consultantId, 0L);
            items.add(ConsultantCount.builder()
                    .consultantId(consultantId)
                    .consultantName(displayName)
                    .count(count)
                    .build());
        }

        log.info("✅ 월별 상담사 COMPLETED 카운트 응답: tenantId={}, year={}, month={}, items={}",
                tenantId, year, month, items.size());

        return MonthlyConsultantCountsResponse.builder()
                .year(year)
                .month(month)
                .counts(items)
                .build();
    }

    /**
     * 통합 스케줄 — 상담사별 누적 COMPLETED 카운트 (전체 기간, 활성 상담사 0건 포함).
     *
     * <p><b>R6 (2026-06-06)</b> — 어드민 대시보드 「상담사 별 통합데이터」 카드의
     * «누적 상담 건수» 섹션 SSOT.</p>
     *
     * <p>SSOT 정합:</p>
     * <ul>
     *   <li>완료 상태: {@link ScheduleStatus#COMPLETED} enum 만 전달 (하드코딩 금지).</li>
     *   <li>활성 상담사 source: {@link #loadActiveConsultantActors(String)} — 월별 카운트와
     *       동일 머지 규칙(Consultant + counseling-enabled ADMIN).</li>
     *   <li>표시명: {@link ScheduleListUserFieldsResolver#resolveDisplayNameForScheduleList(User)}.
     *       User.name 직접 사용 금지(암호화 컬럼).</li>
     *   <li>N+1 가드: 카운트 결과의 consultantId 중 활성 목록에 없는 id 만 한 번
     *       {@link UserRepository#findByTenantIdAndIdInAndIsDeletedFalse} 로 batch fetch.</li>
     *   <li>정렬: count DESC, consultantName ASC (대시보드 ranking 정합).</li>
     * </ul>
     */
    @Override
    @Transactional(readOnly = true)
    public CumulativeConsultantCountsResponse getCumulativeConsultantCompletedCounts(String tenantId) {
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalArgumentException("tenantId 는 필수입니다.");
        }

        log.info("📊 누적 상담사 COMPLETED 카운트 조회: tenantId={}", tenantId);

        List<Object[]> raw = scheduleRepository.countCompletedSchedulesByConsultantCumulative(
                tenantId, ScheduleStatus.COMPLETED);
        Map<Long, Long> countByConsultantId = new HashMap<>();
        for (Object[] row : raw) {
            if (row == null || row.length < 2 || row[0] == null) {
                continue;
            }
            Long consultantId = ((Number) row[0]).longValue();
            long count = row[1] == null ? 0L : ((Number) row[1]).longValue();
            countByConsultantId.put(consultantId, count);
        }

        List<User> activeConsultants = loadActiveConsultantActors(tenantId);
        Map<Long, User> userById = new LinkedHashMap<>();
        for (User user : activeConsultants) {
            if (user != null && user.getId() != null) {
                userById.put(user.getId(), user);
            }
        }

        Set<Long> missingUserIds = new HashSet<>();
        for (Long consultantId : countByConsultantId.keySet()) {
            if (consultantId != null && !userById.containsKey(consultantId)) {
                missingUserIds.add(consultantId);
            }
        }
        if (!missingUserIds.isEmpty()) {
            List<User> recovered = userRepository.findByTenantIdAndIdInAndIsDeletedFalse(
                    tenantId, missingUserIds);
            for (User user : recovered) {
                if (user != null && user.getId() != null) {
                    userById.putIfAbsent(user.getId(), user);
                }
            }
        }

        // 활성 상담사 + 카운트 있는 (탈퇴 포함) 상담사 ID 합집합.
        Set<Long> allIds = new LinkedHashSet<>(userById.keySet());
        for (Long id : countByConsultantId.keySet()) {
            if (id != null) {
                allIds.add(id);
            }
        }

        List<ConsultantCount> items = new ArrayList<>(allIds.size());
        for (Long consultantId : allIds) {
            User user = userById.get(consultantId);
            String displayName = user != null
                    ? scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(user)
                    : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN;
            long count = countByConsultantId.getOrDefault(consultantId, 0L);
            items.add(ConsultantCount.builder()
                    .consultantId(consultantId)
                    .consultantName(displayName)
                    .count(count)
                    .build());
        }

        // 정렬: count DESC, consultantName ASC. null-safe 비교 (표시명은 폴백 보장으로 항상 not-null).
        items.sort(
                Comparator
                        .comparingLong(ConsultantCount::getCount).reversed()
                        .thenComparing(ConsultantCount::getConsultantName,
                                Comparator.nullsLast(Comparator.naturalOrder())));

        log.info("✅ 누적 상담사 COMPLETED 카운트 응답: tenantId={}, items={}", tenantId, items.size());

        return CumulativeConsultantCountsResponse.builder()
                .counts(items)
                .build();
    }

    /**
     * 통합 스케줄 — 월별 상담사별 «상담일지 미작성(누락)» 일자 조회.
     *
     * <p>SSOT 정합:</p>
     * <ul>
     *   <li>대상 상태 집합: {@link #MISSING_LOG_TARGET_STATUSES} (R5, 2026-06-06).
     *       COMPLETED + CONFIRMED + BOOKED. {@code ScheduleAutoCompleteService}
     *       가 「지난 일정 + 일지 미작성」 케이스의 COMPLETED 승격을 보류하므로
     *       CONFIRMED/BOOKED 도 누락 대상에 포함된다 (하드코딩 금지, enum 직접 비교).</li>
     *   <li>오늘/미래 컷: Repository 쿼리에 {@code s.date < :today} 추가. 오늘 일정은
     *       아직 «수업 후 작성» 기회가 있으므로 누락으로 보지 않는다.</li>
     *   <li>일지 존재 SSOT: schedule id only ({@code r.consultationId = s.id}).
     *       일자 B 제거(모달 find→edit→UPDATE collapse 방지, create-gate 아님).
     *       {@link ConsultationRecordRepository#existsActiveForScheduleSsot} 와 동일.</li>
     *   <li>표시명: {@link ScheduleListUserFieldsResolver#resolveDisplayNameForScheduleList(User)}.
     *       User.name 직접 사용 금지(암호화 컬럼).</li>
     *   <li>N+1 가드: row 의 consultantId 만 batch fetch
     *       ({@link UserRepository#findByTenantIdAndIdInAndIsDeletedFalse}).</li>
     *   <li>같은 상담사·같은 일자 다건 일정이 모두 누락이면 {@link TreeSet} 으로 일자 중복 제거 + 오름차순 보장.
     *       스케줄 단위 필드는 {@code scheduleIdsByDate}/{@code missingEntries} 로 전건 전달.</li>
     *   <li>누락 0건 상담사는 응답에서 제외 (UI 노이즈 차단).</li>
     * </ul>
     */
    @Override
    @Transactional(readOnly = true)
    public MonthlyMissingConsultationLogsResponse getMonthlyMissingConsultationLogs(int year, int month) {
        if (year < 1900 || year > 9999) {
            throw new IllegalArgumentException("year 는 1900~9999 범위여야 합니다. year=" + year);
        }
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("month 는 1~12 범위여야 합니다. month=" + month);
        }

        String tenantId = TenantContextHolder.getRequiredTenantId();
        YearMonth ym = YearMonth.of(year, month);
        LocalDate startDate = ym.atDay(1);
        LocalDate endDate = ym.atEndOfMonth();
        // 기존 ScheduleServiceImpl 의 시계 처리 패턴(LocalDate.now() 직접 호출)과 동일.
        // Clock 주입 SSOT 가 본 클래스에 아직 도입되지 않았다 — ScheduleAutoCompleteService
        // (L73~74) 도 동일하게 LocalDateTime.now().toLocalDate() 를 사용한다.
        LocalDate today = LocalDate.now();

        log.info("📝 월별 상담사 상담일지 누락 일자 조회: tenantId={}, year={}, month={}, period={}~{}, today={}, statuses={}",
                tenantId, year, month, startDate, endDate, today, MISSING_LOG_TARGET_STATUSES);

        List<Object[]> rows = scheduleRepository.findMissingConsultationLogScheduleRowsInDateRange(
                tenantId, MISSING_LOG_TARGET_STATUSES, startDate, endDate, today);

        List<ConsultantMissingLogs> items = buildConsultantMissingLogItems(tenantId, rows);

        log.info("✅ 월별 상담사 상담일지 누락 일자 응답: tenantId={}, year={}, month={}, items={}",
                tenantId, year, month, items.size());

        return MonthlyMissingConsultationLogsResponse.builder()
                .year(year)
                .month(month)
                .items(items)
                .build();
    }

    /**
     * 어드민·상담사 대시보드 — 상담사별 «상담일지 누락(누적, 전체 기간)» 조회.
     *
     * <p>SSOT 정합:</p>
     * <ul>
     *   <li>대상 상태 집합: {@link #MISSING_LOG_TARGET_STATUSES} (COMPLETED + CONFIRMED
     *       + BOOKED). 월별 조회와 동일 기준.</li>
     *   <li>기간: 월(月) 범위 제한 없이 «지난 일정»({@code s.date < today}) 전체.
     *       대시보드 «상담일지 누락» 섹션은 달이 바뀌어도 이전 달 누락 건이 사라지면
     *       안 되므로 {@code YearMonth} 경계에 의존하지 않는다. (7/3 접속 시 6/30
     *       누락 건이 7월 범위 밖으로 빠져 미집계되던 버그 보정.)</li>
     *   <li>행 → 상담사별 그룹핑·표시명 복호화·정렬은
     *       {@link #buildConsultantMissingLogItems(String, List)} 공통 로직 재사용.</li>
     *   <li>{@code consultantId} non-null 이면 해당 상담사 행만 유지 (CONSULTANT 본인
     *       스코프). null 이면 테넌트 전체.</li>
     * </ul>
     */
    @Override
    @Transactional(readOnly = true)
    public CumulativeMissingConsultationLogsResponse getCumulativeMissingConsultationLogs(Long consultantId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        // 월별 조회(getMonthlyMissingConsultationLogs)와 동일한 시계 처리 패턴(LocalDate.now()).
        LocalDate today = LocalDate.now();

        log.info("📝 누적 상담사 상담일지 누락 일자 조회: tenantId={}, today={}, statuses={}, consultantId={}",
                tenantId, today, MISSING_LOG_TARGET_STATUSES, consultantId);

        List<Object[]> rows = scheduleRepository.findMissingConsultationLogScheduleRowsBeforeDate(
                tenantId, MISSING_LOG_TARGET_STATUSES, today);
        if (consultantId != null) {
            List<Object[]> scoped = new ArrayList<>();
            for (Object[] row : rows) {
                if (row == null || row.length < 1 || row[0] == null) {
                    continue;
                }
                if (consultantId.equals(((Number) row[0]).longValue())) {
                    scoped.add(row);
                }
            }
            rows = scoped;
        }

        List<ConsultantMissingLogs> items = buildConsultantMissingLogItems(tenantId, rows);

        log.info("✅ 누적 상담사 상담일지 누락 일자 응답: tenantId={}, consultantId={}, items={}",
                tenantId, consultantId, items.size());

        return CumulativeMissingConsultationLogsResponse.builder()
                .items(items)
                .build();
    }

    /**
     * 상담일지 누락 조회 행([consultantId, date, scheduleId, clientId])을 상담사별 응답 항목으로 변환한다.
     *
     * <p>{@link #getMonthlyMissingConsultationLogs(int, int)} 와
     * {@link #getCumulativeMissingConsultationLogs(Long)} 공통 로직: 상담사 → 일자 집합
     * ({@link TreeSet} 오름차순·중복 제거) 그룹핑, 스케줄 단위
     * {@code scheduleIdsByDate}/{@code missingEntries} 채움, distinct consultantId 표시명
     * batch 복호화(N+1 가드), 누락 0건 상담사 제외.</p>
     *
     * @param tenantId 테넌트 ID (표시명 batch 조회 격리)
     * @param rows     [0]=consultantId(Number), [1]=date(LocalDate),
     *                 [2]=scheduleId(Number), [3]=clientId(Number) 행 목록
     * @return 상담사별 누락 일자 항목 (입력이 비면 빈 리스트)
     */
    private List<ConsultantMissingLogs> buildConsultantMissingLogItems(String tenantId, List<Object[]> rows) {
        // 상담사 → 일자 집합 (TreeSet 으로 오름차순·중복 제거 보장).
        Map<Long, TreeSet<LocalDate>> datesByConsultantId = new LinkedHashMap<>();
        // 상담사 → (yyyy-MM-dd → 해당 일자 첫 미작성 스케줄). putIfAbsent 로 첫 건 유지.
        Map<Long, Map<String, MonthlyMissingConsultationLogsResponse.MissingScheduleRef>>
                scheduleIdsByConsultantId = new LinkedHashMap<>();
        // 상담사 → (scheduleId → entry). 동일 scheduleId 중복 row 방지.
        Map<Long, Map<Long, MonthlyMissingConsultationLogsResponse.MissingScheduleEntry>>
                entriesByConsultantId = new LinkedHashMap<>();
        Set<Long> clientIds = new HashSet<>();

        for (Object[] row : rows) {
            if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
                continue;
            }
            Long consultantId = ((Number) row[0]).longValue();
            LocalDate date = (LocalDate) row[1];
            Long scheduleId = row.length > 2 && row[2] != null
                    ? ((Number) row[2]).longValue() : null;
            Long clientId = row.length > 3 && row[3] != null
                    ? ((Number) row[3]).longValue() : null;

            datesByConsultantId
                    .computeIfAbsent(consultantId, k -> new TreeSet<>())
                    .add(date);

            if (scheduleId == null) {
                continue;
            }

            if (clientId != null) {
                clientIds.add(clientId);
            }

            String dateKey = date.toString();
            scheduleIdsByConsultantId
                    .computeIfAbsent(consultantId, k -> new LinkedHashMap<>())
                    .putIfAbsent(dateKey,
                            MonthlyMissingConsultationLogsResponse.MissingScheduleRef.builder()
                                    .scheduleId(scheduleId)
                                    .clientId(clientId)
                                    .build());

            entriesByConsultantId
                    .computeIfAbsent(consultantId, k -> new LinkedHashMap<>())
                    .putIfAbsent(scheduleId,
                            MonthlyMissingConsultationLogsResponse.MissingScheduleEntry.builder()
                                    .date(date)
                                    .scheduleId(scheduleId)
                                    .clientId(clientId)
                                    .build());
        }

        if (datesByConsultantId.isEmpty()) {
            return new ArrayList<>();
        }

        // 표시명 batch fetch — distinct consultantId / clientId 만 1회 조회 (N+1 가드).
        Set<Long> userIdsToFetch = new HashSet<>(datesByConsultantId.keySet());
        userIdsToFetch.addAll(clientIds);
        List<User> users = userRepository.findByTenantIdAndIdInAndIsDeletedFalse(
                tenantId, userIdsToFetch);
        Map<Long, User> userById = new HashMap<>();
        for (User user : users) {
            if (user != null && user.getId() != null) {
                userById.put(user.getId(), user);
            }
        }

        List<ConsultantMissingLogs> items = new ArrayList<>(datesByConsultantId.size());
        for (Map.Entry<Long, TreeSet<LocalDate>> entry : datesByConsultantId.entrySet()) {
            Long consultantId = entry.getKey();
            User user = userById.get(consultantId);
            String displayName = user != null
                    ? scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(user)
                    : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN;
            Map<String, MonthlyMissingConsultationLogsResponse.MissingScheduleRef> scheduleIdsByDate =
                    scheduleIdsByConsultantId.getOrDefault(consultantId, Map.of());
            Map<Long, MonthlyMissingConsultationLogsResponse.MissingScheduleEntry> entriesById =
                    entriesByConsultantId.getOrDefault(consultantId, Map.of());
            List<MonthlyMissingConsultationLogsResponse.MissingScheduleEntry> missingEntries =
                    new ArrayList<>(entriesById.values());
            for (MonthlyMissingConsultationLogsResponse.MissingScheduleEntry missingEntry : missingEntries) {
                if (missingEntry.getClientId() == null) {
                    continue;
                }
                User clientUser = userById.get(missingEntry.getClientId());
                if (clientUser != null) {
                    missingEntry.setClientName(
                            scheduleListUserFieldsResolver.resolveDisplayNameForScheduleList(clientUser));
                }
            }
            items.add(ConsultantMissingLogs.builder()
                    .consultantId(consultantId)
                    .consultantName(displayName)
                    .missingDates(new ArrayList<>(entry.getValue()))
                    .scheduleIdsByDate(new LinkedHashMap<>(scheduleIdsByDate))
                    .missingEntries(missingEntries)
                    .build());
        }
        return items;
    }

    /**
     * 어드민 통합 스케줄 셀렉터와 정합되는 활성 상담사 actor 목록 빌드.
     * {@link AdminServiceImpl#mergeConsultantActorsForTenant(String)} 의 활성 필터 버전.
     *
     * <p>{@link ConsultantRepository#findActiveConsultantsByTenantId} 는 이미
     * {@code isActive=true && isDeleted=false} 를 강제하고,
     * {@link UserRepository#findCounselingEnabledAdminsByTenantId} 는
     * {@code counselingEnabled && isActive && !isDeleted} 를 강제하므로 추가 필터 불필요.</p>
     */
    private List<User> loadActiveConsultantActors(String tenantId) {
        List<User> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (Consultant consultant : consultantRepository.findActiveConsultantsByTenantId(tenantId)) {
            if (consultant != null && consultant.getId() != null && seen.add(consultant.getId())) {
                out.add(consultant);
            }
        }
        for (User admin : userRepository.findCounselingEnabledAdminsByTenantId(tenantId)) {
            if (admin != null && admin.getId() != null && seen.add(admin.getId())) {
                out.add(admin);
            }
        }
        return out;
    }

     /**
     * 스케줄 타입을 한글로 변환 (공개 메서드)
     */
    @Override
    public String getScheduleTypeInKorean(String scheduleType) {
        return convertScheduleTypeToKorean(scheduleType);
    }

     /**
     * 상담 유형을 한글로 변환 (공개 메서드)
     */
    @Override
    public String getConsultationTypeInKorean(String consultationType) {
        return convertConsultationTypeToKorean(consultationType);
    }
    
     /**
     * 특정 날짜의 스케줄 조회 (드래그 앤 드롭용) - tenantId 필터링 적용
     */
    @Override
    public List<Schedule> getSchedulesByDate(LocalDate date, Long consultantId) {
        log.info("📅 특정 날짜 스케줄 조회: date={}, consultantId={}", date, consultantId);
        
        try {
            String tenantIdStr = accessControlService.getCurrentTenantId().toString();
            log.info("🔒 tenantId 필터링: {}", tenantIdStr);
            
            if (consultantId != null) {
                log.info("🔒 consultantId 필터링: {}", consultantId);
                return scheduleRepository.findByTenantIdAndDateAndConsultantIdAndIsDeletedFalse(tenantIdStr, date, consultantId);
            } else {
                return scheduleRepository.findByTenantIdAndDateAndIsDeletedFalse(tenantIdStr, date);
            }
        } catch (Exception e) {
            log.error("❌ 특정 날짜 스케줄 조회 실패: date={}, consultantId={}, error={}", 
                date, consultantId, e.getMessage(), e);
            return new ArrayList<>();
        }
    }
    
    
    @Override
    public List<Schedule> getBranchConsultantSchedules(Long branchId, Long consultantId, LocalDate startDate, LocalDate endDate) {
        log.info("🏢 지점별 상담사 스케줄 조회: branchId={}, consultantId={}, startDate={}, endDate={}", 
                branchId, consultantId, startDate, endDate);
        
        try {
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId == null) {
                throw new IllegalArgumentException("tenantId가 설정되지 않았습니다");
            }
            User consultant = userRepository.findByTenantIdAndId(tenantId, consultantId)
                .orElseThrow(() -> new IllegalArgumentException("상담사를 찾을 수 없습니다: " + consultantId));
            
            if (consultant.getBranchId() == null || !consultant.getBranchId().equals(branchId)) {
                throw new IllegalArgumentException("상담사가 해당 지점에 속하지 않습니다: consultantId=" + consultantId + ", branchId=" + branchId);
            }
            
            List<Schedule> schedules = scheduleRepository.findByConsultantIdAndDateBetween(consultantId, startDate, endDate);
            
            log.info("지점별 상담사 스케줄 조회 완료: branchId={}, consultantId={}, 스케줄 수={}", 
                    branchId, consultantId, schedules.size());
            
            return schedules;
            
        } catch (Exception e) {
            log.error("지점별 상담사 스케줄 조회 실패: branchId={}, consultantId={}, error={}", 
                    branchId, consultantId, e.getMessage(), e);
            throw new RuntimeException("지점별 상담사 스케줄 조회 중 오류가 발생했습니다: " + e.getMessage());
        }
    }
    
    @Override
    public Map<String, Object> getBranchConsultantScheduleStatus(Long branchId, LocalDate date) {
        log.info("📅 지점별 상담사 스케줄 현황 조회: branchId={}, date={}", branchId, date);
        
        try {
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId == null) {
                log.error("❌ tenantId가 설정되지 않았습니다");
                return new HashMap<>();
            }
            branchRepository.findByTenantIdAndId(tenantId, branchId)
                .orElseThrow(() -> new IllegalArgumentException("지점을 찾을 수 없습니다: " + branchId));

            List<User> consultants = userRepository.findByBranchAndRolesInAndIsDeletedFalseOrderByUserId(
                tenantId, branchId, UserRole.getProfessionalProviderRoles());
            
            Map<String, Object> status = new HashMap<>();
            status.put("branchId", branchId);
            status.put("date", date);
            status.put("totalConsultants", consultants.size());
            
            List<Map<String, Object>> consultantStatus = new ArrayList<>();
            for (User consultant : consultants) {
                List<Schedule> daySchedules = scheduleRepository.findByConsultantIdAndDate(consultant.getId(), date);
                
                Map<String, Object> consultantInfo = new HashMap<>();
                consultantInfo.put("consultantId", consultant.getId());
                consultantInfo.put("consultantName", consultant.getUserId());
                consultantInfo.put("scheduleCount", daySchedules.size());
                consultantInfo.put("schedules", daySchedules);
                
                consultantStatus.add(consultantInfo);
            }
            
            status.put("consultantStatus", consultantStatus);
            
            log.info("지점별 상담사 스케줄 현황 완료: branchId={}, 상담사 수={}", branchId, consultants.size());
            
            return status;
            
        } catch (Exception e) {
            log.error("지점별 상담사 스케줄 현황 조회 실패: branchId={}, error={}", branchId, e.getMessage(), e);
            throw new RuntimeException("지점별 상담사 스케줄 현황 조회 중 오류가 발생했습니다: " + e.getMessage());
        }
    }
    
    @Override
    public boolean isScheduleConflict(Long branchId, Long consultantId, LocalDateTime startTime, LocalDateTime endTime) {
        log.debug("🔍 지점별 스케줄 중복 확인: branchId={}, consultantId={}, startTime={}, endTime={}", 
                branchId, consultantId, startTime, endTime);
        
        try {
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId == null) {
                throw new IllegalArgumentException("tenantId가 설정되지 않았습니다");
            }
            User consultant = userRepository.findByTenantIdAndId(tenantId, consultantId)
                .orElseThrow(() -> new IllegalArgumentException("상담사를 찾을 수 없습니다: " + consultantId));
            
            if (consultant.getBranchId() == null || !consultant.getBranchId().equals(branchId)) {
                throw new IllegalArgumentException("상담사가 해당 지점에 속하지 않습니다: consultantId=" + consultantId + ", branchId=" + branchId);
            }
            
            LocalDate date = startTime.toLocalDate();
            // tenant-scoped day load (findByConsultantIdAndDate → tenantId + consultant + date)
            List<Schedule> existingSchedules = findByConsultantIdAndDate(consultantId, date);
            
            for (Schedule existingSchedule : existingSchedules) {
                if (!isScheduleOccupyingTimeSlot(existingSchedule)) {
                    continue;
                }
                if (isTimeOverlap(startTime, endTime, 
                    existingSchedule.getDate().atTime(existingSchedule.getStartTime()),
                    existingSchedule.getDate().atTime(existingSchedule.getEndTime()))) {
                    return true;
                }
            }
            
            return false;
            
        } catch (Exception e) {
            log.error("지점별 스케줄 중복 확인 실패: branchId={}, consultantId={}, error={}", 
                    branchId, consultantId, e.getMessage(), e);
            throw new RuntimeException("지점별 스케줄 중복 확인 중 오류가 발생했습니다: " + e.getMessage());
        }
    }
    
    @Override
    public List<Map<String, Object>> getAvailableTimeSlots(Long branchId, Long consultantId, LocalDate date) {
        log.info("⏰ 지점별 스케줄 가능 시간 조회: branchId={}, consultantId={}, date={}", branchId, consultantId, date);
        
        try {
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId == null) {
                throw new IllegalArgumentException("tenantId가 설정되지 않았습니다");
            }
            User consultant = userRepository.findByTenantIdAndId(tenantId, consultantId)
                .orElseThrow(() -> new IllegalArgumentException("상담사를 찾을 수 없습니다: " + consultantId));
            
            if (consultant.getBranchId() == null || !consultant.getBranchId().equals(branchId)) {
                throw new IllegalArgumentException("상담사가 해당 지점에 속하지 않습니다: consultantId=" + consultantId + ", branchId=" + branchId);
            }
            
            // tenant-scoped; CANCELLED/COMPLETED/AVAILABLE/VACATION 등은 occupiesTime SSOT로 제외
            List<Schedule> existingSchedules = findByConsultantIdAndDate(consultantId, date);
            
            List<Map<String, Object>> availableSlots = new ArrayList<>();
            LocalTime startHour = LocalTime.of(10, 0);
            LocalTime endHour = LocalTime.of(20, 0);
            
            for (LocalTime time = startHour; time.isBefore(endHour); time = time.plusHours(1)) {
                LocalTime slotEnd = time.plusHours(1);
                LocalDateTime slotStart = date.atTime(time);
                LocalDateTime slotEndDateTime = date.atTime(slotEnd);
                
                boolean isConflict = false;
                for (Schedule existingSchedule : existingSchedules) {
                    if (!isScheduleOccupyingTimeSlot(existingSchedule)) {
                        continue;
                    }
                    if (isTimeOverlap(slotStart, slotEndDateTime,
                        existingSchedule.getDate().atTime(existingSchedule.getStartTime()),
                        existingSchedule.getDate().atTime(existingSchedule.getEndTime()))) {
                        isConflict = true;
                        break;
                    }
                }
                
                if (!isConflict) {
                    Map<String, Object> slot = new HashMap<>();
                    slot.put("startTime", time.toString());
                    slot.put("endTime", slotEnd.toString());
                    slot.put("available", true);
                    availableSlots.add(slot);
                }
            }
            
            log.info("지점별 스케줄 가능 시간 조회 완료: branchId={}, consultantId={}, 가능한 시간대={}개", 
                    branchId, consultantId, availableSlots.size());
            
            return availableSlots;
            
        } catch (Exception e) {
            log.error("지점별 스케줄 가능 시간 조회 실패: branchId={}, consultantId={}, error={}", 
                    branchId, consultantId, e.getMessage(), e);
            throw new RuntimeException("지점별 스케줄 가능 시간 조회 중 오류가 발생했습니다: " + e.getMessage());
        }
    }
    
     /**
     * 시간대 중복 확인 헬퍼 메서드
     */
    private boolean isTimeOverlap(LocalDateTime start1, LocalDateTime end1, LocalDateTime start2, LocalDateTime end2) {
        return start1.isBefore(end2) && start2.isBefore(end1);
    }
    
    /**
     * 공통코드에서 역할 코드 조회
     */
    private String getRoleCodeFromCommonCode(String roleName) {
        try {
            String codeValue = commonCodeService.getCodeValue("ROLE", roleName);
            return codeValue != null ? codeValue : roleName;
        } catch (Exception e) {
            return roleName;
        }
    }
    
    /**
     * 공통코드에서 메시지 타입 코드 조회
     */
    private String getMessageTypeFromCommonCode(String messageTypeName) {
        return ConsultationMessageTypeCodes.resolve(
                commonCodeService, messageTypeName, messageTypeName);
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<ScheduleResponse> getUpcomingSchedules(Long consultantId, LocalDate startDate, LocalDate endDate, Integer limit) {
        log.info("📅 다가오는 상담 조회: consultantId={}, startDate={}, endDate={}, limit={}", 
                consultantId, startDate, endDate, limit);
        
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("❌ 테넌트 정보 없음 - 다가오는 상담 조회 거부");
            throw new IllegalStateException("테넌트 정보가 없습니다. 로그아웃 후 다시 로그인해 주세요.");
        }
        
        LocalDate actualStartDate = startDate != null ? startDate : LocalDate.now();
        LocalDate actualEndDate = endDate != null ? endDate : actualStartDate.plusDays(7);
        int actualLimit = limit != null && limit > 0 ? limit : 5;
        
        List<Schedule> schedules = scheduleRepository.findByTenantIdAndConsultantIdAndDateBetween(
                tenantId, consultantId, actualStartDate, actualEndDate);

        List<Schedule> limited = schedules.stream()
                .filter(schedule -> schedule.getStatus() == ScheduleStatus.BOOKED
                        || schedule.getStatus() == ScheduleStatus.CONFIRMED
                        || schedule.getStatus() == ScheduleStatus.IN_PROGRESS)
                .sorted((s1, s2) -> {
                    int dateCompare = s1.getDate().compareTo(s2.getDate());
                    if (dateCompare != 0) {
                        return dateCompare;
                    }
                    return s1.getStartTime().compareTo(s2.getStartTime());
                })
                .limit(actualLimit)
                .collect(Collectors.toList());
        Map<Long, String> vehiclePlateByClientId = buildVehiclePlateByClientId(tenantId, limited);
        Map<Long, String> vehiclePlateByConsultantId = buildVehiclePlateByConsultantId(tenantId, limited);

        List<ScheduleResponse> responses = limited.stream()
                .map(schedule -> {
                    String consultantName = "알 수 없음";
                    String consultantProfessionalProviderTypeCode = null;
                    String clientName = "알 수 없음";
                    
                    try {
                        if (schedule.getConsultantId() != null) {
                            User consultant = userRepository.findByTenantIdAndId(tenantId, schedule.getConsultantId()).orElse(null);
                            if (consultant != null) {
                                Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(consultant);
                                if (decryptedData != null && decryptedData.get("name") != null) {
                                    consultantName = decryptedData.get("name");
                                }
                                consultantProfessionalProviderTypeCode = resolveProfessionalProviderTypeCode(consultant);
                            }
                        }
                        
                        if (schedule.getClientId() != null) {
                            User client = userRepository.findByTenantIdAndId(tenantId, schedule.getClientId()).orElse(null);
                            if (client != null) {
                                Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(client);
                                if (decryptedData != null && decryptedData.get("name") != null) {
                                    clientName = decryptedData.get("name");
                                }
                            }
                        }
                    } catch (Exception e) {
                        log.warn("⚠️ 사용자 정보 조회 실패: scheduleId={}, error={}", 
                                schedule.getId(), e.getMessage());
                    }
                    
                    String koreanConsultationType = schedule.getConsultationType() != null 
                            ? commonCodeService.getCodeName("CONSULTATION_TYPE", schedule.getConsultationType())
                            : "알 수 없음";
                    
                    return ScheduleResponse.builder()
                            .id(schedule.getId())
                            .consultantId(schedule.getConsultantId())
                            .consultantName(consultantName)
                            .consultantProfessionalProviderTypeCode(consultantProfessionalProviderTypeCode)
                            .clientId(schedule.getClientId())
                            .clientName(clientName)
                            .vehiclePlate(schedule.getClientId() != null
                                    ? vehiclePlateByClientId.get(schedule.getClientId())
                                    : null)
                            .consultantVehiclePlate(schedule.getConsultantId() != null
                                    ? vehiclePlateByConsultantId.get(schedule.getConsultantId())
                                    : null)
                            .date(schedule.getDate())
                            .startTime(schedule.getStartTime())
                            .endTime(schedule.getEndTime())
                            .status(schedule.getStatus() != null ? schedule.getStatus().name() : "UNKNOWN")
                            .scheduleType(schedule.getScheduleType())
                            .consultationType(koreanConsultationType)
                            .title(schedule.getTitle())
                            .description(schedule.getDescription())
                            .notes(schedule.getNotes())
                            .consultationId(schedule.getConsultationId())
                            .createdAt(schedule.getCreatedAt())
                            .updatedAt(schedule.getUpdatedAt())
                            .build();
                })
                .collect(Collectors.toList());
        
        log.info("✅ 다가오는 상담 조회 완료: consultantId={}, count={}", consultantId, responses.size());
        return responses;
    }

    /**
     * 스케줄 단위 상담일지 존재 판정 (회기권 + 타기관, schedule id only SSOT).
     *
     * @param tenantId 테넌트 ID
     * @param schedule 대상 일정
     * @return 일지 존재 여부 (schedule/id 없으면 false)
     */
    private boolean hasConsultationRecordSsot(String tenantId, Schedule schedule) {
        if (tenantId == null || schedule == null || schedule.getId() == null) {
            return false;
        }
        return consultationLogExistenceSsot.existsActiveForSchedule(tenantId, schedule.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveConsultationLogSsot(String tenantId, Long scheduleId) {
        return consultationLogExistenceSsot.existsActiveForSchedule(tenantId, scheduleId);
    }

    @Override
    public boolean isBeforeSessionStart(Schedule schedule) {
        return ScheduleSessionStartGate.isBeforeStart(
                schedule, ScheduleSessionStartGate.now(sessionStartClock, sessionStartZoneId));
    }

    @Override
    public boolean isBeforeSessionStart(String tenantId, Long scheduleId) {
        if (tenantId == null || tenantId.isBlank() || scheduleId == null) {
            return false;
        }
        return scheduleRepository.findByTenantIdAndId(tenantId, scheduleId)
                .map(this::isBeforeSessionStart)
                .orElse(false);
    }

    @Override
    public void requireMoveTimesNotInPast(Long scheduleId, LocalDateTime originStart, LocalDateTime target) {
        ScheduleSlotGuard.Denial denial = ScheduleSlotGuard.resolveMoveDenial(
                originStart, target, ScheduleSessionStartGate.now(sessionStartClock, sessionStartZoneId));
        if (denial != null) {
            log.info("일정 이동 거부({}): scheduleId={}, origin={}, target={}",
                    denial.getErrorCode(), scheduleId, originStart, target);
            throw new com.coresolution.consultation.exception.SchedulePastTimeException(scheduleId, denial);
        }
    }

    @Override
    public void requireCreateStartNotInPast(LocalDate date, LocalTime startTime) {
        LocalDateTime start = ScheduleSlotGuard.toDateTime(date, startTime);
        ScheduleSlotGuard.Denial denial = ScheduleSlotGuard.resolveCreateDenial(
                start, ScheduleSessionStartGate.now(sessionStartClock, sessionStartZoneId));
        if (denial != null) {
            log.info("일정 생성 거부({}): start={}", denial.getErrorCode(), start);
            throw new com.coresolution.consultation.exception.SchedulePastTimeException(null, denial);
        }
    }

    @Override
    public void requireSessionStartedForCompletion(Schedule schedule) {
        if (isBeforeSessionStart(schedule)) {
            log.info("일정 시작 전 완료 요청 거부: scheduleId={}", schedule.getId());
            throw new ScheduleSessionNotStartedException(schedule.getId());
        }
    }

    /**
     * 즉시 예약 SMS D-N 판정용 오늘 날짜.
     * {@link ScheduleSessionStartGate#now} 와 동일하게 sessionStartClock·zone 을 사용한다.
     *
     * @return 설정 시간대 기준 오늘
     */
    private LocalDate sessionStartLocalDate() {
        ZoneId zone = ScheduleSessionStartGate.resolveZone(sessionStartZoneId);
        if (sessionStartClock != null) {
            return LocalDate.now(sessionStartClock.withZone(zone));
        }
        return LocalDate.now(zone);
    }

    /**
     * 테스트용 시작 전 판정 시계 주입.
     *
     * @param clock 기준 시계
     */
    void useSessionStartClock(Clock clock) {
        this.sessionStartClock = clock;
    }

    @Override
    @Transactional
    public void markCompletedAfterConsultationLogIfOpen(String tenantId, Long scheduleId) {
        if (tenantId == null || tenantId.isEmpty() || scheduleId == null) {
            return;
        }
        Optional<Schedule> scheduleOpt = scheduleRepository.findByTenantIdAndId(tenantId, scheduleId);
        if (scheduleOpt.isEmpty()) {
            return;
        }
        Schedule schedule = scheduleOpt.get();
        if (!ScheduleStatus.BOOKED.equals(schedule.getStatus())
                && !ScheduleStatus.CONFIRMED.equals(schedule.getStatus())) {
            return;
        }
        if (isBeforeSessionStart(schedule)) {
            log.info("일정 시작 전 — 상담일지 COMPLETED 승격 보류: tenantId={}, scheduleId={}", tenantId, scheduleId);
            return;
        }
        if (!consultationLogExistenceSsot.existsActiveForSchedule(tenantId, scheduleId)) {
            return;
        }
        deductSessionAtCompletionIfNeeded(schedule);
        schedule.setStatus(ScheduleStatus.COMPLETED);
        scheduleRepository.save(schedule);
        salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(schedule);
        dispatchSessionLifecycleAfterCompletion(schedule);
        log.info("상담일지 존재로 스케줄 COMPLETED 승격: tenantId={}, scheduleId={}", tenantId, scheduleId);
    }
}
