package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.constant.EmailConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.consultation.ConsultationServiceUserFacingMessages;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.EmailResponse;
import com.coresolution.consultation.entity.Client;
import com.coresolution.consultation.entity.Consultant;
import com.coresolution.consultation.entity.Consultation;
import com.coresolution.consultation.entity.Note;
import com.coresolution.consultation.entity.Review;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.BaseRepository;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.ConsultantRepository;
import com.coresolution.consultation.repository.ConsultationRepository;
import com.coresolution.consultation.repository.NoteRepository;
import com.coresolution.consultation.repository.QualityEvaluationRepository;
import com.coresolution.consultation.repository.ReviewRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.ConsultationService;
import com.coresolution.consultation.service.ConsultantTitleResolver;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.service.ImmediateReservationSmsDeferralService;
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.SalaryLateSessionAutoSyncService;
import com.coresolution.consultation.service.ScheduleChangeNotificationDebounceService;
import com.coresolution.consultation.service.ReservationReminderRescheduleService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.consultation.util.ScheduleSlotGuard;
import com.coresolution.consultation.util.ScheduleSlotTimes;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.service.impl.BaseTenantAwareService;
import com.coresolution.core.util.StatusCodeHelper;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.impl.BaseTenantEntityServiceImpl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ConsultationService 구현체
 * API 설계 문서에 명시된 상담 관리 비즈니스 로직 구현
 * 테넌트 접근 제어 통합
 * 
 * @author CoreSolution
 * @version 2.0.0
 * @since 2024-12-19
 */
@Service
@Transactional
public class ConsultationServiceImpl extends BaseTenantEntityServiceImpl<Consultation, Long> 
        implements ConsultationService {
    
    private static final Logger log = LoggerFactory.getLogger(ConsultationServiceImpl.class);
    
    private final ConsultationRepository consultationRepository;
    
    @Autowired
    private ConsultantRepository consultantRepository;
    
    @Autowired
    private ReviewRepository reviewRepository;
    
    @Autowired
    private NoteRepository noteRepository;
    
    @Autowired
    @SuppressWarnings("unused")
    private QualityEvaluationRepository qualityEvaluationRepository;
    
    @Autowired
    private ClientRepository clientRepository;
    
    @Autowired
    private EmailService emailService;
    
    @Autowired
    private com.coresolution.consultation.repository.ScheduleRepository scheduleRepository;
    
    @Autowired
    private StatusCodeHelper statusCodeHelper;
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private NotificationService notificationService;

    @Autowired
    private MobilePushDispatchService mobilePushDispatchService;

    @Autowired
    private ScheduleChangeNotificationDebounceService scheduleChangeNotificationDebounceService;
    
    @Autowired
    private UserPersonalDataCacheService userPersonalDataCacheService;

    @Autowired(required = false)
    private ConsultantTitleResolver consultantTitleResolver;

    /**
     * 패치 7.3: 상담 완료 시 회기 차감 보정용. lazy lookup 대신 표준 주입.
     * 순환 의존 방지를 위해 setter 사용은 생략하고 일반 필드 주입(@Autowired) 적용.
     */
    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService;

    /** 일시 변경 후 새 슬롯 D-1 리마인드 대상화 (드래그·수정 모달과 공통 모듈). */
    @Autowired(required = false)
    private ReservationReminderRescheduleService reservationReminderRescheduleService;

    @PersistenceContext
    private EntityManager entityManager;
    
    
    private final ImmediateReservationSmsDeferralService immediateReservationSmsDeferralService;
    
    public ConsultationServiceImpl(
            ConsultationRepository consultationRepository,
            TenantAccessControlService accessControlService,
            ImmediateReservationSmsDeferralService immediateReservationSmsDeferralService) {
        super(consultationRepository, accessControlService);
        this.consultationRepository = consultationRepository;
        this.immediateReservationSmsDeferralService = immediateReservationSmsDeferralService;
    }
    
    
    @Override
    protected Optional<Consultation> findEntityById(Long id) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("findEntityById: 테넌트 컨텍스트 없음, 상담 id={} 조회 생략", id);
            return Optional.empty();
        }
        return consultationRepository.findByTenantIdAndId(tenantId, id);
    }
    
    @Override
    protected List<Consultation> findEntitiesByTenantAndBranch(String tenantId, Long branchId) {
        // 표준화 2025-12-06: deprecated 메서드 대체 - branchId는 더 이상 사용하지 않음
        return consultationRepository.findAllByTenantId(tenantId);
    }
    
    
    @Override
    public Consultation save(Consultation consultation) {
        if (consultation.getId() == null) {
            if (consultation.getStatus() == null) {
                consultation.setStatus("REQUESTED");
            }
            
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId != null) {
                return create(tenantId, consultation);
            } else {
                consultation.setCreatedAt(LocalDateTime.now());
                consultation.setVersion(1L);
                consultation.setUpdatedAt(LocalDateTime.now());
                return consultationRepository.save(consultation);
            }
        } else {
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId != null && consultation.getTenantId() != null) {
                return update(tenantId, consultation);
            } else {
                if (consultation.getTenantId() != null) {
                    accessControlService.validateTenantAccess(consultation.getTenantId());
                }
                consultation.setUpdatedAt(LocalDateTime.now());
                consultation.setVersion(consultation.getVersion() + 1);
                return consultationRepository.save(consultation);
            }
        }
    }
    
    @Override
    public List<Consultation> saveAll(List<Consultation> consultations) {
        consultations.forEach(consultation -> {
            if (consultation.getId() == null) {
                consultation.setCreatedAt(LocalDateTime.now());
                consultation.setVersion(1L);
                if (consultation.getStatus() == null) {
                    consultation.setStatus("REQUESTED");
                }
            }
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(consultation.getVersion() + 1);
        });
        
        return consultationRepository.saveAll(consultations);
    }
    
    @Override
    public Consultation update(Consultation consultation) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null && consultation.getTenantId() != null) {
            return update(tenantId, consultation);
        } else {
            String resolveTenantId = tenantId != null && !tenantId.isEmpty()
                    ? tenantId
                    : consultation.getTenantId();
            if (resolveTenantId == null || resolveTenantId.isEmpty()) {
                resolveTenantId = TenantContextHolder.getRequiredTenantId();
            }
            Consultation existingConsultation = consultationRepository
                    .findByTenantIdAndId(resolveTenantId, consultation.getId())
                    .orElseThrow(() -> new RuntimeException(String.format(
                            ConsultationServiceUserFacingMessages.MSG_CONSULTATION_NOT_FOUND_FMT,
                            consultation.getId())));
            
            if (existingConsultation.getTenantId() != null) {
                accessControlService.validateTenantAccess(existingConsultation.getTenantId());
            }
            
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(existingConsultation.getVersion() + 1);
            
            return consultationRepository.save(consultation);
        }
    }
    
    @Override
    public Consultation partialUpdate(Long id, Consultation updateData) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null) {
            return partialUpdate(tenantId, id, updateData);
        } else {
            String resolveTenantId = TenantContextHolder.getRequiredTenantId();
            Consultation existingConsultation = consultationRepository
                    .findByTenantIdAndId(resolveTenantId, id)
                    .orElseThrow(() -> new RuntimeException(String.format(
                            ConsultationServiceUserFacingMessages.MSG_CONSULTATION_NOT_FOUND_FMT, id)));
            
            if (existingConsultation.getTenantId() != null) {
                accessControlService.validateTenantAccess(existingConsultation.getTenantId());
            }
            
            copyConsultationFields(updateData, existingConsultation);
            
            existingConsultation.setUpdatedAt(LocalDateTime.now());
            existingConsultation.setVersion(existingConsultation.getVersion() + 1);
            
            return consultationRepository.save(existingConsultation);
        }
    }
    
     /**
     * Consultation 필드 복사 (부분 업데이트용)
     */
    private void copyConsultationFields(Consultation source, Consultation target) {
        if (source.getStatus() != null) {
            target.setStatus(source.getStatus());
        }
        if (source.getPriority() != null) {
            target.setPriority(source.getPriority());
        }
        if (source.getRiskLevel() != null) {
            target.setRiskLevel(source.getRiskLevel());
        }
        if (source.getConsultationMethod() != null) {
            target.setConsultationMethod(source.getConsultationMethod());
        }
        if (source.getConsultationDate() != null) {
            target.setConsultationDate(source.getConsultationDate());
        }
        if (source.getStartTime() != null) {
            target.setStartTime(source.getStartTime());
        }
        if (source.getEndTime() != null) {
            target.setEndTime(source.getEndTime());
        }
        if (source.getDurationMinutes() != null) {
            target.setDurationMinutes(source.getDurationMinutes());
        }
        if (source.getPreparationNotes() != null) {
            target.setPreparationNotes(source.getPreparationNotes());
        }
        if (source.getConsultantNotes() != null) {
            target.setConsultantNotes(source.getConsultantNotes());
        }
        if (source.getIsEmergency() != null) {
            target.setIsEmergency(source.getIsEmergency());
        }
        if (source.getIsFirstSession() != null) {
            target.setIsFirstSession(source.getIsFirstSession());
        }
    }
    
    @Override
    protected void copyNonNullFields(Consultation source, Consultation target) {
        copyConsultationFields(source, target);
    }
    
    
    @Override
    public void beforeCreate(String tenantId, Consultation entity) {
        if (entity.getStatus() == null) {
            entity.setStatus("REQUESTED");
        }
    }
    
    @Override
    public void afterCreate(String tenantId, Consultation entity) {
    }
    
    @Override
    public void softDeleteById(Long id) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null) {
            delete(tenantId, id);
        } else {
            String resolveTenantId = TenantContextHolder.getRequiredTenantId();
            Consultation consultation = consultationRepository
                    .findByTenantIdAndId(resolveTenantId, id)
                    .orElseThrow(() -> new RuntimeException(String.format(
                            ConsultationServiceUserFacingMessages.MSG_CONSULTATION_NOT_FOUND_FMT, id)));
            
            if (consultation.getTenantId() != null) {
                accessControlService.validateTenantAccess(consultation.getTenantId());
            }
            
            consultation.setIsDeleted(true);
            consultation.setDeletedAt(LocalDateTime.now());
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(consultation.getVersion() + 1);
            
            consultationRepository.save(consultation);
        }
    }
    
    @Override
    public void restoreById(Long id) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Consultation consultation = entityManager
                .createQuery(
                        "SELECT c FROM Consultation c WHERE c.tenantId = :tenantId AND c.id = :id",
                        Consultation.class)
                .setParameter("tenantId", tenantId)
                .setParameter("id", id)
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new RuntimeException(String.format(
                        ConsultationServiceUserFacingMessages.MSG_CONSULTATION_NOT_FOUND_FMT, id)));
        
        consultation.setIsDeleted(false);
        consultation.setDeletedAt(null);
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        consultationRepository.save(consultation);
    }
    
    @Override
    public void hardDeleteById(Long id) {
        consultationRepository.deleteById(id);
    }
    
    @Override
    public List<Consultation> findAllActive() {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null) {
            return findAllByTenant(tenantId, null);
        }
        return consultationRepository.findAllActiveByCurrentTenant();
    }
    
    @Override
    public Optional<Consultation> findActiveById(Long id) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException(ConsultationServiceUserFacingMessages.MSG_TENANT_ID_REQUIRED_NO_CONTEXT);
        }
        return findByIdAndTenant(tenantId, id)
                .filter(c -> !c.getIsDeleted());
    }
    
    @Override
    public Consultation findActiveByIdOrThrow(Long id) {
        return findActiveById(id)
                .orElseThrow(() -> new RuntimeException(String.format(
                        ConsultationServiceUserFacingMessages.MSG_ACTIVE_CONSULTATION_NOT_FOUND_FMT, id)));
    }
    
    @Override
    public long countActive() {
        return consultationRepository.countActive();
    }
    
    @Override
    public List<Consultation> findAllDeleted() {
        return consultationRepository.findAllDeleted();
    }
    
    @Override
    public long countDeleted() {
        return consultationRepository.countDeleted();
    }
    
    @Override
    public boolean existsActiveById(Long id) {
        return consultationRepository.existsActiveById(id);
    }
    
    @Override
    public Optional<Consultation> findByIdAndVersion(Long id, Long version) {
        return consultationRepository.findByTenantIdAndIdAndVersion(TenantContextHolder.getRequiredTenantId(), id, version);
    }
    
    @Override
    public Object[] getEntityStatistics() {
        return consultationRepository.getEntityStatistics();
    }
    
    @Override
    public void cleanupOldDeleted(LocalDateTime cutoffDate) {
        consultationRepository.cleanupOldDeleted(cutoffDate);
    }
    
    @Override
    public Page<Consultation> findAllActive(Pageable pageable) {
        return consultationRepository.findAllActive(pageable);
    }
    
    @Override
    public List<Consultation> findRecentActive(int limit) {
        return consultationRepository.findRecentActive(limit);
    }
    
    @Override
    public List<Consultation> findRecentlyUpdatedActive(int limit) {
        return consultationRepository.findRecentlyUpdatedActive(limit);
    }
    
    @Override
    public List<Consultation> findByCreatedAtBetween(LocalDateTime startDate, LocalDateTime endDate) {
        return consultationRepository.findByCreatedAtBetween(startDate, endDate);
    }
    
    @Override
    public List<Consultation> findByUpdatedAtBetween(LocalDateTime startDate, LocalDateTime endDate) {
        return consultationRepository.findByUpdatedAtBetween(startDate, endDate);
    }
    
    @Override
    public BaseRepository<Consultation, Long> getRepository() {
        return consultationRepository;
    }
    
    @Override
    public boolean isDuplicateExcludingIdAll(Long excludeId, String fieldName, Object fieldValue, boolean includeDeleted) {
        return consultationRepository.isDuplicateExcludingIdAll(excludeId, fieldName, fieldValue, includeDeleted);
    }
    
    
    @Override
    public List<Consultation> findByClientId(Long clientId) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null && !tenantId.isEmpty()) {
            return consultationRepository.findByTenantIdAndClientId(tenantId, clientId);
        }
        log.warn("⚠️ 테넌트 컨텍스트 없이 findByClientId() 호출됨: clientId={}", clientId);
        return consultationRepository.findByClientId(clientId);
    }
    
    @Override
    public List<Consultation> findByConsultantId(Long consultantId) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRepository.findByTenantIdAndConsultantId(tenantId, consultantId);
    }
    
    @Override
    public int getCompletedConsultationCount(Long consultantId, LocalDate startDate, LocalDate endDate) {
        log.info("🔍 상담사별 완료된 상담 건수 조회: 상담사ID={}, 기간={} ~ {}", consultantId, startDate, endDate);
        return consultationRepository.countByConsultantIdAndStatusAndCreatedAtBetween(
            consultantId, 
            statusCodeHelper.getStatusCode("CONSULTATION_STATUS", "COMPLETED") != null ? "COMPLETED" : "COMPLETED", 
            startDate.atStartOfDay(), 
            endDate.atTime(23, 59, 59)
        );
    }
    
    @Override
    public List<Consultation> findByStatus(String status) {
        // 표준화 2025-12-05: tenantId 필터링 필수
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRepository.findByTenantIdAndStatus(tenantId, status);
    }
    
    @Override
    public List<Consultation> findByPriority(String priority) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRepository.findByTenantIdAndPriority(tenantId, priority);
    }
    
    @Override
    public List<Consultation> findByRiskLevel(String riskLevel) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRepository.findByTenantIdAndRiskLevel(tenantId, riskLevel);
    }
    
    @Override
    public List<Consultation> findByConsultationMethod(String consultationMethod) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRepository.findByTenantIdAndConsultationMethod(tenantId, consultationMethod);
    }
    
    @Override
    public List<Consultation> findByIsEmergency(Boolean isEmergency) {
        // ⚠️ 보안: tenantId는 필수 (다른 테넌트 데이터 접근 방지)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRepository.findByTenantIdAndIsEmergency(tenantId, isEmergency);
    }
    
    @Override
    public List<Consultation> findByIsFirstSession(Boolean isFirstSession) {
        return consultationRepository.findByIsFirstSession(isFirstSession);
    }
    
    @Override
    public List<Consultation> findByConsultationDate(LocalDate consultationDate) {
        return consultationRepository.findByConsultationDate(consultationDate);
    }
    
    @Override
    public List<Consultation> findByConsultationDateBetween(LocalDate startDate, LocalDate endDate) {
        return consultationRepository.findByConsultationDateBetween(startDate, endDate);
    }
    
    @Override
    public List<Consultation> findByComplexCriteria(Long clientId, Long consultantId, String status, 
                                                  String priority, String riskLevel, String consultationMethod, 
                                                  Boolean isEmergency, Boolean isFirstSession, 
                                                  LocalDate startDate, LocalDate endDate) {
        return consultationRepository.findByComplexCriteria(clientId, consultantId, status, priority, 
                                                         riskLevel, consultationMethod, isEmergency, 
                                                         isFirstSession, startDate, endDate);
    }
    
    
    @Override
    public Consultation createConsultationRequest(Consultation consultation) {
        consultation.setStatus(statusCodeHelper.getStatusCode("CONSULTATION_STATUS", "REQUESTED") != null ? "REQUESTED" : "REQUESTED");
        consultation.setCreatedAt(LocalDateTime.now());
        consultation.setVersion(1L);
        
        return save(consultation);
    }
    
    @Override
    public Consultation confirmConsultation(Long consultationId, Long consultantId) {
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        consultation.setStatus(statusCodeHelper.getStatusCode("CONSULTATION_STATUS", "CONFIRMED") != null ? "CONFIRMED" : "CONFIRMED");
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        Consultation savedConsultation = save(consultation);
        
        sendConsultationConfirmation(consultationId);
        
        return savedConsultation;
    }
    
    @Override
    public Consultation cancelConsultation(Long consultationId, String reason) {
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        consultation.setStatus("CANCELLED");
        consultation.setConsultantNotes(reason);
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        Consultation savedConsultation = save(consultation);
        
        sendConsultationChangeNotification(consultationId, "취소");
        trySendConsultationCancelledExternalChannels(savedConsultation);
        
        return savedConsultation;
    }
    
    @Override
    public Consultation rescheduleConsultation(Long consultationId, LocalDateTime newDateTime) {
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        LocalDate previousDate = consultation.getConsultationDate();
        LocalTime previousStart = consultation.getStartTime();
        scheduleService.requireMoveTimesNotInPast(null,
                ScheduleSlotGuard.toDateTime(previousDate, previousStart), newDateTime);
        requireLinkedScheduleMovable(consultation, newDateTime.toLocalDate());
        LocalTime previousEnd = consultation.getEndTime();
        consultation.setConsultationDate(newDateTime.toLocalDate());
        consultation.setStartTime(newDateTime.toLocalTime());
        consultation.setEndTime(ScheduleSlotTimes.shiftEndPreservingDuration(
                previousStart, previousEnd, newDateTime.toLocalTime()));
        consultation.setStatus("RESCHEDULED");
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        Consultation savedConsultation = save(consultation);
        
        sendConsultationChangeNotification(consultationId, "일정 변경");
        tryEnqueueConsultationRescheduledExternalChannels(
                savedConsultation, previousDate, previousStart);
        tryDispatchConsultationRescheduledMobilePush(
                savedConsultation, previousDate, previousStart, previousEnd);
        
        return savedConsultation;
    }
    
    @Override
    public Consultation startConsultation(Long consultationId) {
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        consultation.setStatus("IN_PROGRESS");
        consultation.setStartTime(LocalDateTime.now().toLocalTime());
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        return save(consultation);
    }
    
    @Override
    public Consultation completeConsultation(Long consultationId, String notes, int rating) {
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        for (com.coresolution.consultation.entity.Schedule linked : scheduleRepository
                .findByTenantIdAndConsultationId(consultation.getTenantId(), consultationId)) {
            if (!ScheduleStatus.COMPLETED.equals(linked.getStatus())) {
                scheduleService.requireSessionStartedForCompletion(linked);
            }
        }
        consultation.setStatus("COMPLETED");
        consultation.setEndTime(LocalDateTime.now().toLocalTime());
        consultation.setConsultantNotes(notes);
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        if (consultation.getStartTime() != null && consultation.getEndTime() != null) {
            long durationMinutes = java.time.Duration.between(
                consultation.getStartTime(), consultation.getEndTime()).toMinutes();
            consultation.setDurationMinutes((int) durationMinutes);
        }
        
        Consultation savedConsultation = save(consultation);
        
        syncScheduleStatus(consultationId);
        
        sendConsultationCompletionNotification(consultationId);
        
        return savedConsultation;
    }
    
    @Override
    public Consultation pauseConsultation(Long consultationId, String reason) {
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        consultation.setStatus("PAUSED");
        consultation.setConsultantNotes(reason);
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        return save(consultation);
    }
    
    @Override
    public Consultation resumeConsultation(Long consultationId) {
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        consultation.setStatus("IN_PROGRESS");
        consultation.setUpdatedAt(LocalDateTime.now());
        consultation.setVersion(consultation.getVersion() + 1);
        
        return save(consultation);
    }
    
    
    @Override
    public List<Map<String, Object>> getAvailableTimeSlots(Long consultantId, LocalDate date) {
        List<Map<String, Object>> availableSlots = new ArrayList<>();
        
        for (int hour = 9; hour < 18; hour++) {
            Map<String, Object> slot = new HashMap<>();
            slot.put("startTime", LocalTime.of(hour, 0));
            slot.put("endTime", LocalTime.of(hour + 1, 0));
            slot.put("available", true);
            availableSlots.add(slot);
        }
        
        return availableSlots;
    }
    
    @Override
    public List<Map<String, Object>> getConsultantSchedule(Long consultantId, LocalDate startDate, LocalDate endDate) {
        List<Map<String, Object>> schedule = new ArrayList<>();
        
        List<Consultation> consultations = findByConsultantId(consultantId);
        for (Consultation consultation : consultations) {
            if (consultation.getConsultationDate() != null && 
                !consultation.getConsultationDate().isBefore(startDate) && 
                !consultation.getConsultationDate().isAfter(endDate)) {
                
                Map<String, Object> scheduleItem = new HashMap<>();
                scheduleItem.put("id", consultation.getId());
                scheduleItem.put("date", consultation.getConsultationDate());
                scheduleItem.put("startTime", consultation.getStartTime());
                scheduleItem.put("endTime", consultation.getEndTime());
                scheduleItem.put("status", consultation.getStatus());
                scheduleItem.put("clientId", consultation.getClientId());
                schedule.add(scheduleItem);
            }
        }
        
        return schedule;
    }
    
    @Override
    public List<Map<String, Object>> getClientSchedule(Long clientId, LocalDate startDate, LocalDate endDate) {
        List<Map<String, Object>> schedule = new ArrayList<>();
        
        List<Consultation> consultations = findByClientId(clientId);
        for (Consultation consultation : consultations) {
            if (consultation.getConsultationDate() != null && 
                !consultation.getConsultationDate().isBefore(startDate) && 
                !consultation.getConsultationDate().isAfter(endDate)) {
                
                Map<String, Object> scheduleItem = new HashMap<>();
                scheduleItem.put("id", consultation.getId());
                scheduleItem.put("date", consultation.getConsultationDate());
                scheduleItem.put("startTime", consultation.getStartTime());
                scheduleItem.put("endTime", consultation.getEndTime());
                scheduleItem.put("status", consultation.getStatus());
                scheduleItem.put("consultantId", consultation.getConsultantId());
                schedule.add(scheduleItem);
            }
        }
        
        return schedule;
    }
    
    @Override
    public List<Map<String, Object>> getClientConsultationHistory(Long clientId) {
        log.info("내담자 상담 히스토리 조회 - clientId: {}", clientId);
        
        List<Consultation> consultations = findByClientId(clientId);
        List<Map<String, Object>> history = new ArrayList<>();
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getRequiredTenantId();
        }
        
        for (Consultation consultation : consultations) {
            Map<String, Object> historyItem = new HashMap<>();
            historyItem.put("id", consultation.getId());
            historyItem.put("consultationDate", consultation.getConsultationDate());
            historyItem.put("startTime", consultation.getStartTime());
            historyItem.put("endTime", consultation.getEndTime());
            historyItem.put("status", consultation.getStatus());
            historyItem.put("consultationType", "INDIVIDUAL"); // 기본값으로 설정
            historyItem.put("consultantId", consultation.getConsultantId());
            
            if (consultation.getConsultantId() != null) {
                try {
                    Optional<Consultant> consultantOpt = consultantRepository.findByTenantIdAndId(
                            tenantId, consultation.getConsultantId());
                    if (consultantOpt.isPresent()) {
                        Consultant consultant = consultantOpt.get();
                        Map<String, Object> consultantInfo = new HashMap<>();
                        consultantInfo.put("id", consultant.getId());
                        consultantInfo.put("name", consultant.getName());
                        consultantInfo.put("specialty", consultant.getSpecialty());
                        consultantInfo.put("profileImage", null); // 기본값으로 설정
                        historyItem.put("consultant", consultantInfo);
                    }
                } catch (Exception e) {
                    log.warn("상담사 정보 조회 실패 - consultantId: {}, error: {}", 
                            consultation.getConsultantId(), e.getMessage());
                }
            }
            
            history.add(historyItem);
        }
        
        history.sort((a, b) -> {
            LocalDate dateA = (LocalDate) a.get("consultationDate");
            LocalDate dateB = (LocalDate) b.get("consultationDate");
            if (dateA == null || dateB == null) return 0;
            return dateB.compareTo(dateA); // 최신 순
        });
        
        return history;
    }
    
    @Override
    public boolean hasTimeConflict(Long consultantId, LocalDateTime startTime, LocalDateTime endTime) {
        List<Consultation> existingConsultations = findByConsultantId(consultantId);
        
        for (Consultation consultation : existingConsultations) {
            if (consultation.getConsultationDate() != null && 
                consultation.getConsultationDate().equals(startTime.toLocalDate()) &&
                consultation.getStartTime() != null && consultation.getEndTime() != null) {
                
                LocalDateTime existingStart = LocalDateTime.of(
                    consultation.getConsultationDate(), consultation.getStartTime());
                LocalDateTime existingEnd = LocalDateTime.of(
                    consultation.getConsultationDate(), consultation.getEndTime());
                
                if ((startTime.isBefore(existingEnd) && endTime.isAfter(existingStart))) {
                    return true; // 시간 충돌 발생
                }
            }
        }
        
        return false; // 시간 충돌 없음
    }
    
    
    @Override
    public void addConsultationReview(Long consultationId, int rating, String review, String clientId) {
        log.info("상담 평가 등록: consultationId={}, rating={}, clientId={}", consultationId, rating, clientId);
        
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        
        try {
            Review reviewEntity = Review.builder()
                    .consultationId(consultationId)
                    .clientId(Long.parseLong(clientId))
                    .consultantId(consultation.getConsultantId())
                    .rating(rating)
                    .reviewText(review)
                    .isAnonymous(false)
                    .isVerified(false)
                    
                    .build();
            
            reviewRepository.save(reviewEntity);
            
            log.info("상담 평가 등록 완료: consultationId={}, rating={}", consultationId, rating);
            
        } catch (Exception e) {
            log.error("상담 평가 등록 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_REVIEW_CREATE_FAILED, e);
        }
    }
    
    @Override
    public void updateConsultationReview(Long consultationId, int rating, String review) {
        log.info("상담 평가 수정: consultationId={}, rating={}", consultationId, rating);
        
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        
        try {
            Review reviewEntity = reviewRepository.findByConsultationIdAndClientIdAndIsDeletedFalse(
                consultationId, Long.parseLong(consultation.getClientId().toString())).orElse(null);
            
            if (reviewEntity != null) {
                reviewEntity.updateReview(rating, review);
                reviewRepository.save(reviewEntity);
            } else {
                Review newReview = Review.builder()
                        .consultationId(consultationId)
                        .clientId(Long.parseLong(consultation.getClientId().toString()))
                        .consultantId(consultation.getConsultantId())
                        .rating(rating)
                        .reviewText(review)
                        .isAnonymous(false)
                        .isVerified(false)
                        
                        .build();
                reviewRepository.save(newReview);
            }
            
            log.info("상담 평가 수정 완료: consultationId={}, rating={}", consultationId, rating);
            
        } catch (Exception e) {
            log.error("상담 평가 수정 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_REVIEW_UPDATE_FAILED, e);
        }
    }
    
    @Override
    public Map<String, Object> getConsultationReview(Long consultationId) {
        log.info("상담 평가 조회: consultationId={}", consultationId);
        
        Map<String, Object> review = new HashMap<>();
        review.put("consultationId", consultationId);
        review.put("rating", 0);
        review.put("review", "");
        review.put("clientId", "");
        
        try {
            List<Review> reviewEntities = reviewRepository.findByConsultationIdAndIsDeletedFalse(consultationId);
            if (!reviewEntities.isEmpty()) {
                Review reviewEntity = reviewEntities.get(0); // 첫 번째 리뷰 사용
                review.put("rating", reviewEntity.getRating());
                review.put("review", reviewEntity.getReviewText());
                review.put("clientId", reviewEntity.getClientId());
                review.put("consultantId", reviewEntity.getConsultantId());
                review.put("isAnonymous", reviewEntity.getIsAnonymous());
                review.put("isVerified", reviewEntity.getIsVerified());
                review.put("createdAt", reviewEntity.getCreatedAt());
                review.put("updatedAt", reviewEntity.getUpdatedAt());
            }
            
            log.info("상담 평가 조회 완료: consultationId={}, rating={}", 
                    consultationId, review.get("rating"));
            
        } catch (Exception e) {
            log.error("상담 평가 조회 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
        
        return review;
    }
    
    @Override
    public double getConsultantAverageRating(Long consultantId) {
        log.info("상담사별 평균 평점 조회: consultantId={}", consultantId);
        
        List<Consultation> consultations = findByConsultantId(consultantId);
        if (consultations.isEmpty()) {
            log.info("상담사별 상담이 없음: consultantId={}", consultantId);
            return 0.0;
        }
        
        try {
            List<Review> reviews = reviewRepository.findByConsultantIdAndIsDeletedFalse(consultantId);
            if (reviews.isEmpty()) {
                log.info("상담사별 리뷰가 없음: consultantId={}", consultantId);
                return 0.0;
            }
            
            double averageRating = reviews.stream()
                .mapToInt(Review::getRating)
                .average()
                .orElse(0.0);
            log.info("상담사별 평균 평점 조회 완료: consultantId={}, averageRating={}", 
                    consultantId, averageRating);
            
            return averageRating;
            
        } catch (Exception e) {
            log.error("상담사별 평균 평점 조회 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            return 0.0;
        }
    }
    
    
    @Override
    public void addConsultationNote(Long consultationId, String note, String authorId) {
        log.info("상담 노트 추가: consultationId={}, authorId={}", consultationId, authorId);
        
        @SuppressWarnings("unused")
        Consultation consultation = findActiveByIdOrThrow(consultationId);
        
        try {
            String noteTenantId = consultation.getTenantId();
            if (noteTenantId == null || noteTenantId.isEmpty()) {
                noteTenantId = TenantContextHolder.getRequiredTenantId();
            }
            Note noteEntity = Note.builder()
                    .tenantId(noteTenantId)
                    .consultationId(consultationId)
                    .authorId(authorId)
                    .noteText(note)
                    .noteType("CONSULTATION") // 기본값
                    .isPrivate(false)
                    .isImportant(false)
                    
                    .build();
            
            noteRepository.save(noteEntity);
            
            log.info("상담 노트 추가 완료: consultationId={}, authorId={}", consultationId, authorId);
            
        } catch (Exception e) {
            log.error("상담 노트 추가 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_NOTE_ADD_FAILED, e);
        }
    }
    
    @Override
    public void updateConsultationNote(Long noteId, String note) {
        log.info("상담 노트 수정: noteId={}", noteId);
        
        try {
            String noteTenantId = TenantContextHolder.getRequiredTenantId();
            Note noteEntity = noteRepository.findByTenantIdAndId(noteTenantId, noteId)
                .orElseThrow(() -> new RuntimeException(String.format(
                        ConsultationServiceUserFacingMessages.MSG_NOTE_NOT_FOUND_FMT, noteId)));
            
            noteEntity.updateNote(note);
            noteRepository.save(noteEntity);
            
            log.info("상담 노트 수정 완료: noteId={}", noteId);
            
        } catch (Exception e) {
            log.error("상담 노트 수정 실패: noteId={}, error={}", noteId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_NOTE_UPDATE_FAILED, e);
        }
    }
    
    @Override
    public void deleteConsultationNote(Long noteId) {
        log.info("상담 노트 삭제: noteId={}", noteId);
        
        try {
            String noteTenantId = TenantContextHolder.getRequiredTenantId();
            Note noteEntity = noteRepository.findByTenantIdAndId(noteTenantId, noteId)
                .orElseThrow(() -> new RuntimeException(String.format(
                        ConsultationServiceUserFacingMessages.MSG_NOTE_NOT_FOUND_FMT, noteId)));
            
            noteEntity.softDelete();
            noteRepository.save(noteEntity);
            
            log.info("상담 노트 삭제 완료: noteId={}", noteId);
            
        } catch (Exception e) {
            log.error("상담 노트 삭제 실패: noteId={}, error={}", noteId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_NOTE_DELETE_FAILED, e);
        }
    }
    
    @Override
    public List<Map<String, Object>> getConsultationNotes(Long consultationId) {
        log.info("상담 노트 목록 조회: consultationId={}", consultationId);
        
        List<Map<String, Object>> notes = new ArrayList<>();
        
        try {
            List<Note> noteEntities = noteRepository.findByConsultationIdAndIsDeletedFalse(consultationId);
            for (Note noteEntity : noteEntities) {
                Map<String, Object> note = new HashMap<>();
                note.put("id", noteEntity.getId());
                note.put("consultationId", noteEntity.getConsultationId());
                note.put("authorId", noteEntity.getAuthorId());
                note.put("authorType", noteEntity.getAuthorType());
                note.put("noteText", noteEntity.getNoteText());
                note.put("noteType", noteEntity.getNoteType());
                note.put("isPrivate", noteEntity.getIsPrivate());
                note.put("isImportant", noteEntity.getIsImportant());
                note.put("createdAt", noteEntity.getCreatedAt());
                note.put("updatedAt", noteEntity.getUpdatedAt());
                notes.add(note);
            }
            
            log.info("상담 노트 목록 조회 완료: consultationId={}, count={}", consultationId, notes.size());
            
        } catch (Exception e) {
            log.error("상담 노트 목록 조회 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
        
        return notes;
    }
    
    @Override
    public byte[] exportConsultationRecord(Long consultationId, String format) {
        log.info("상담 기록 내보내기: consultationId={}, format={}", consultationId, format);
        
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            if ("PDF".equalsIgnoreCase(format)) {
                return exportToPdf(consultation);
            } else if ("EXCEL".equalsIgnoreCase(format)) {
                return exportToExcel(consultation);
            } else if ("WORD".equalsIgnoreCase(format)) {
                return exportToWord(consultation);
            } else {
                return exportToText(consultation);
            }
            
        } catch (Exception e) {
            log.error("상담 기록 내보내기 실패: consultationId={}, format={}, error={}", 
                    consultationId, format, e.getMessage(), e);
            return new byte[0];
        }
    }
    
    private byte[] exportToPdf(Consultation consultation) {
        log.info("PDF 내보내기: consultationId={}", consultation.getId());
        
        try {
            String content = generateConsultationContent(consultation);
            
            
            return content.getBytes("UTF-8");
            
        } catch (Exception e) {
            log.error("PDF 내보내기 실패: consultationId={}, error={}", consultation.getId(), e.getMessage(), e);
            return new byte[0];
        }
    }
    
    private byte[] exportToExcel(Consultation consultation) {
        log.info("Excel 내보내기: consultationId={}", consultation.getId());
        
        try {
            StringBuilder csvContent = new StringBuilder();
            csvContent.append("상담 ID,상담 날짜,상담 시간,상담 상태,상담 방법,우선순위,위험도,상담 노트,준비 노트\n");
            csvContent.append(consultation.getId()).append(",");
            csvContent.append(consultation.getConsultationDate()).append(",");
            csvContent.append(consultation.getStartTime()).append("-").append(consultation.getEndTime()).append(",");
            csvContent.append(consultation.getStatus()).append(",");
            csvContent.append(consultation.getConsultationMethod()).append(",");
            csvContent.append(consultation.getPriority()).append(",");
            csvContent.append(consultation.getRiskLevel()).append(",");
            csvContent.append("\"").append(consultation.getConsultantNotes()).append("\",");
            csvContent.append("\"").append(consultation.getPreparationNotes()).append("\"\n");
            
            
            return csvContent.toString().getBytes("UTF-8");
            
        } catch (Exception e) {
            log.error("Excel 내보내기 실패: consultationId={}, error={}", consultation.getId(), e.getMessage(), e);
            return new byte[0];
        }
    }
    
    private byte[] exportToWord(Consultation consultation) {
        log.info("Word 내보내기: consultationId={}", consultation.getId());
        
        try {
            String content = generateConsultationContent(consultation);
            
            
            StringBuilder rtfContent = new StringBuilder();
            rtfContent.append("{\\rtf1\\ansi\\deff0 {\\fonttbl {\\f0 Times New Roman;}}");
            rtfContent.append("\\f0\\fs24 ");
            rtfContent.append(content.replace("\n", "\\par "));
            rtfContent.append("}");
            
            return rtfContent.toString().getBytes("UTF-8");
            
        } catch (Exception e) {
            log.error("Word 내보내기 실패: consultationId={}, error={}", consultation.getId(), e.getMessage(), e);
            return new byte[0];
        }
    }
    
    private byte[] exportToText(Consultation consultation) {
        log.info("텍스트 내보내기: consultationId={}", consultation.getId());
        
        StringBuilder content = new StringBuilder();
        content.append("=== 상담 기록 ===\n");
        content.append("상담 ID: ").append(consultation.getId()).append("\n");
        content.append("상담 날짜: ").append(consultation.getConsultationDate()).append("\n");
        content.append("상담 시간: ").append(consultation.getStartTime()).append(" - ").append(consultation.getEndTime()).append("\n");
        content.append("상담 상태: ").append(consultation.getStatus()).append("\n");
        content.append("상담 방법: ").append(consultation.getConsultationMethod()).append("\n");
        content.append("우선순위: ").append(consultation.getPriority()).append("\n");
        content.append("위험도: ").append(consultation.getRiskLevel()).append("\n");
        content.append("상담 노트: ").append(consultation.getConsultantNotes()).append("\n");
        content.append("준비 노트: ").append(consultation.getPreparationNotes()).append("\n");
        
        return content.toString().getBytes();
    }
    
    private String generateConsultationContent(Consultation consultation) {
        StringBuilder content = new StringBuilder();
        content.append("=== 상담 기록 ===\n");
        content.append("상담 ID: ").append(consultation.getId()).append("\n");
        content.append("상담 날짜: ").append(consultation.getConsultationDate()).append("\n");
        content.append("상담 시간: ").append(consultation.getStartTime()).append(" - ").append(consultation.getEndTime()).append("\n");
        content.append("상담 상태: ").append(consultation.getStatus()).append("\n");
        content.append("상담 방법: ").append(consultation.getConsultationMethod()).append("\n");
        content.append("우선순위: ").append(consultation.getPriority()).append("\n");
        content.append("위험도: ").append(consultation.getRiskLevel()).append("\n");
        content.append("긴급 상담: ").append(consultation.getIsEmergency() ? "예" : "아니오").append("\n");
        content.append("첫 상담: ").append(consultation.getIsFirstSession() ? "예" : "아니오").append("\n");
        content.append("상담 시간(분): ").append(consultation.getDurationMinutes()).append("\n");
        content.append("상담 노트: ").append(consultation.getConsultantNotes()).append("\n");
        content.append("준비 노트: ").append(consultation.getPreparationNotes()).append("\n");
        content.append("생성일: ").append(consultation.getCreatedAt()).append("\n");
        content.append("수정일: ").append(consultation.getUpdatedAt()).append("\n");
        return content.toString();
    }
    
    
    @Override
    public Consultation requestEmergencyConsultation(Long clientId, String emergencyReason) {
        log.info("긴급 상담 요청: clientId={}, reason={}", clientId, emergencyReason);
        
        try {
            Consultation consultation = new Consultation();
            consultation.setIsEmergency(true);
            consultation.setPriority("URGENT"); // 긴급 상담은 최고 우선순위
            consultation.setStatus("REQUESTED");
            consultation.setCreatedAt(LocalDateTime.now());
            consultation.setVersion(1L);
            consultation.setClientId(clientId);
            consultation.setPreparationNotes("긴급 상담 요청: " + emergencyReason);
            
            try {
                String tenantId = TenantContextHolder.getRequiredTenantId();
                // 긴급 요청: 소프트 삭제된 내담자도 동일 clientId로 행이 있으면 존재 검증만 통과(상담 생성 정책·복구는 변경 없음)
                Client client = clientRepository.findByTenantIdAndIdIncludingDeleted(tenantId, clientId)
                    .orElseThrow(() -> new RuntimeException(String.format(
                            ConsultationServiceUserFacingMessages.MSG_CLIENT_NOT_FOUND_FMT, clientId)));
                consultation.setClientId(clientId);
                log.info("긴급 상담 요청 - 클라이언트 정보 확인: clientId={}", clientId);
            } catch (Exception e) {
                log.warn("클라이언트 정보 조회 실패, 기본값 사용: clientId={}, error={}", clientId, e.getMessage());
                consultation.setClientId(clientId);
            }
            
            Consultation savedConsultation = save(consultation);
            
            sendEmergencyConsultationNotification(savedConsultation.getId(), emergencyReason);
            
            log.info("긴급 상담 요청 완료: consultationId={}, clientId={}", savedConsultation.getId(), clientId);
            
            return savedConsultation;
            
        } catch (Exception e) {
            log.error("긴급 상담 요청 실패: clientId={}, error={}", clientId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_EMERGENCY_REQUEST_FAILED, e);
        }
    }
    
    private void sendEmergencyConsultationNotification(Long consultationId, String emergencyReason) {
        try {
            log.info("긴급 상담 알림 발송: consultationId={}", consultationId);
            
            Map<String, Object> variables = new HashMap<>();
            variables.put(EmailConstants.VAR_COMPANY_NAME, "mindgarden");
            variables.put(EmailConstants.VAR_SUPPORT_EMAIL, EmailConstants.SUPPORT_EMAIL);
            variables.put(EmailConstants.VAR_CURRENT_YEAR, String.valueOf(java.time.Year.now().getValue()));
            variables.put("consultationId", consultationId);
            variables.put("emergencyReason", emergencyReason);
            variables.put("alertMessage",
                    ConsultationServiceUserFacingMessages.ALERT_EMERGENCY_CONSULTATION_REQUEST_RECEIVED);
            
            EmailResponse response = emailService.sendTemplateEmail(
                    EmailConstants.TEMPLATE_SYSTEM_NOTIFICATION,
                    "admin@mindgarden.com", // 관리자 이메일
                    ConsultationServiceUserFacingMessages.EMAIL_DISPLAY_NAME_ADMIN,
                    variables
            );
            
            if (response.isSuccess()) {
                log.info("긴급 상담 알림 이메일 발송 성공: consultationId={}", consultationId);
            } else {
                log.error("긴급 상담 알림 이메일 발송 실패: consultationId={}, error={}", 
                        consultationId, response.getErrorMessage());
            }
            
        } catch (Exception e) {
            log.error("긴급 상담 알림 발송 중 오류: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
    }
    
    @Override
    public Consultation assignEmergencyConsultation(Long consultationId, Long consultantId) {
        log.info("긴급 상담 할당: consultationId={}, consultantId={}", consultationId, consultantId);
        
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            consultation.setStatus("ASSIGNED");
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(consultation.getVersion() + 1);
            consultation.setConsultantId(consultantId);
            
            try {
                String tenantId = TenantContextHolder.getRequiredTenantId();
                Consultant consultant = consultantRepository.findByTenantIdAndId(tenantId, consultantId)
                    .orElseThrow(() -> new RuntimeException(String.format(
                            ConsultationServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND_FMT, consultantId)));
                consultation.setConsultantId(consultantId);
                log.info("긴급 상담 할당 - 상담사 정보 확인: consultantId={}", consultantId);
            } catch (Exception e) {
                log.warn("상담사 정보 조회 실패, 기본값 사용: consultantId={}, error={}", consultantId, e.getMessage());
                consultation.setConsultantId(consultantId);
            }
            
            Consultation savedConsultation = save(consultation);
            
            sendEmergencyAssignmentNotification(savedConsultation.getId(), consultantId);
            
            log.info("긴급 상담 할당 완료: consultationId={}, consultantId={}", consultationId, consultantId);
            
            return savedConsultation;
            
        } catch (Exception e) {
            log.error("긴급 상담 할당 실패: consultationId={}, consultantId={}, error={}", 
                    consultationId, consultantId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_EMERGENCY_ASSIGN_FAILED, e);
        }
    }
    
    private void sendEmergencyAssignmentNotification(Long consultationId, Long consultantId) {
        try {
            log.info("긴급 상담 할당 알림 발송: consultationId={}, consultantId={}", consultationId, consultantId);
            
            Map<String, Object> variables = new HashMap<>();
            variables.put(EmailConstants.VAR_COMPANY_NAME, "mindgarden");
            variables.put(EmailConstants.VAR_SUPPORT_EMAIL, EmailConstants.SUPPORT_EMAIL);
            variables.put(EmailConstants.VAR_CURRENT_YEAR, String.valueOf(java.time.Year.now().getValue()));
            variables.put("consultationId", consultationId);
            variables.put("consultantId", consultantId);
            variables.put("alertMessage",
                    ConsultationServiceUserFacingMessages.ALERT_EMERGENCY_CONSULTATION_ASSIGNED);
            
            EmailResponse response = emailService.sendTemplateEmail(
                    EmailConstants.TEMPLATE_SYSTEM_NOTIFICATION,
                    "consultant@mindgarden.com", // 상담사 이메일
                    ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME,
                    variables
            );
            
            if (response.isSuccess()) {
                log.info("긴급 상담 할당 알림 이메일 발송 성공: consultationId={}", consultationId);
            } else {
                log.error("긴급 상담 할당 알림 이메일 발송 실패: consultationId={}, error={}", 
                        consultationId, response.getErrorMessage());
            }
            
        } catch (Exception e) {
            log.error("긴급 상담 할당 알림 발송 중 오류: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
    }
    
    @Override
    public void updateEmergencyPriority(Long consultationId, int priority) {
        log.info("긴급 상담 우선순위 조정: consultationId={}, priority={}", consultationId, priority);
        
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            String priorityLevel;
            switch (priority) {
                case 1:
                    priorityLevel = "LOW";
                    break;
                case 2:
                    priorityLevel = "MEDIUM";
                    break;
                case 3:
                    priorityLevel = "HIGH";
                    break;
                case 4:
                    priorityLevel = "URGENT";
                    break;
                default:
                    priorityLevel = "MEDIUM";
                    log.warn("잘못된 우선순위 값: {}, 기본값 MEDIUM 사용", priority);
            }
            
            consultation.setPriority(priorityLevel);
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(consultation.getVersion() + 1);
            save(consultation);
            
            log.info("긴급 상담 우선순위 조정 완료: consultationId={}, priority={}", consultationId, priorityLevel);
            
        } catch (Exception e) {
            log.error("긴급 상담 우선순위 조정 실패: consultationId={}, priority={}, error={}", 
                    consultationId, priority, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_EMERGENCY_PRIORITY_ADJUST_FAILED, e);
        }
    }
    
    @Override
    public List<Consultation> getEmergencyConsultations() {
        return findByIsEmergency(true);
    }
    
    
    @Override
    public Map<String, Object> getOverallConsultationStatistics() {
        Map<String, Object> statistics = new HashMap<>();
        statistics.put("totalConsultations", countActive());
        statistics.put("completedConsultations", countConsultationsByStatus("COMPLETED"));
        statistics.put("pendingConsultations", countConsultationsByStatus("REQUESTED"));
        statistics.put("inProgressConsultations", countConsultationsByStatus("IN_PROGRESS"));
        return statistics;
    }
    
    @Override
    public Map<String, Object> getConsultationStatisticsByStatus() {
        Map<String, Object> statistics = new HashMap<>();
        statistics.put("REQUESTED", countConsultationsByStatus("REQUESTED"));
        statistics.put("CONFIRMED", countConsultationsByStatus("CONFIRMED"));
        statistics.put("IN_PROGRESS", countConsultationsByStatus("IN_PROGRESS"));
        statistics.put("COMPLETED", countConsultationsByStatus("COMPLETED"));
        statistics.put("CANCELLED", countConsultationsByStatus("CANCELLED"));
        return statistics;
    }
    
    @Override
    public Map<String, Object> getConsultationStatisticsByPriority() {
        log.info("우선순위별 상담 통계 조회");
        
        Map<String, Object> statistics = new HashMap<>();
        
        try {
            List<Consultation> allConsultations = findAllActive();
            
            long lowCount = allConsultations.stream()
                    .filter(c -> "LOW".equals(c.getPriority()))
                    .count();
            long mediumCount = allConsultations.stream()
                    .filter(c -> "MEDIUM".equals(c.getPriority()))
                    .count();
            long highCount = allConsultations.stream()
                    .filter(c -> "HIGH".equals(c.getPriority()))
                    .count();
            long urgentCount = allConsultations.stream()
                    .filter(c -> "URGENT".equals(c.getPriority()))
                    .count();
            
            statistics.put("LOW", lowCount);
            statistics.put("MEDIUM", mediumCount);
            statistics.put("HIGH", highCount);
            statistics.put("URGENT", urgentCount);
            
            log.info("우선순위별 상담 통계 조회 완료: LOW={}, MEDIUM={}, HIGH={}, URGENT={}", 
                    lowCount, mediumCount, highCount, urgentCount);
            
        } catch (Exception e) {
            log.error("우선순위별 상담 통계 조회 실패: error={}", e.getMessage(), e);
            statistics.put("LOW", 0L);
            statistics.put("MEDIUM", 0L);
            statistics.put("HIGH", 0L);
            statistics.put("URGENT", 0L);
        }
        
        return statistics;
    }
    
    @Override
    public Map<String, Object> getConsultationStatisticsByRiskLevel() {
        log.info("위험도별 상담 통계 조회");
        
        Map<String, Object> statistics = new HashMap<>();
        
        try {
            List<Consultation> allConsultations = findAllActive();
            
            long lowCount = allConsultations.stream()
                    .filter(c -> "LOW".equals(c.getRiskLevel()))
                    .count();
            long mediumCount = allConsultations.stream()
                    .filter(c -> "MEDIUM".equals(c.getRiskLevel()))
                    .count();
            long highCount = allConsultations.stream()
                    .filter(c -> "HIGH".equals(c.getRiskLevel()))
                    .count();
            
            statistics.put("LOW", lowCount);
            statistics.put("MEDIUM", mediumCount);
            statistics.put("HIGH", highCount);
            
            log.info("위험도별 상담 통계 조회 완료: LOW={}, MEDIUM={}, HIGH={}", 
                    lowCount, mediumCount, highCount);
            
        } catch (Exception e) {
            log.error("위험도별 상담 통계 조회 실패: error={}", e.getMessage(), e);
            statistics.put("LOW", 0L);
            statistics.put("MEDIUM", 0L);
            statistics.put("HIGH", 0L);
        }
        
        return statistics;
    }
    
    @Override
    public Map<String, Object> getConsultationStatisticsByMethod() {
        log.info("상담 방법별 통계 조회");
        
        Map<String, Object> statistics = new HashMap<>();
        
        try {
            List<Consultation> allConsultations = findAllActive();
            
            long faceToFaceCount = allConsultations.stream()
                    .filter(c -> "FACE_TO_FACE".equals(c.getConsultationMethod()))
                    .count();
            long videoCallCount = allConsultations.stream()
                    .filter(c -> "VIDEO_CALL".equals(c.getConsultationMethod()))
                    .count();
            long phoneCallCount = allConsultations.stream()
                    .filter(c -> "PHONE_CALL".equals(c.getConsultationMethod()))
                    .count();
            long chatCount = allConsultations.stream()
                    .filter(c -> "CHAT".equals(c.getConsultationMethod()))
                    .count();
            
            statistics.put("FACE_TO_FACE", faceToFaceCount);
            statistics.put("VIDEO_CALL", videoCallCount);
            statistics.put("PHONE_CALL", phoneCallCount);
            statistics.put("CHAT", chatCount);
            
            log.info("상담 방법별 통계 조회 완료: FACE_TO_FACE={}, VIDEO_CALL={}, PHONE_CALL={}, CHAT={}", 
                    faceToFaceCount, videoCallCount, phoneCallCount, chatCount);
            
        } catch (Exception e) {
            log.error("상담 방법별 통계 조회 실패: error={}", e.getMessage(), e);
            statistics.put("FACE_TO_FACE", 0L);
            statistics.put("VIDEO_CALL", 0L);
            statistics.put("PHONE_CALL", 0L);
            statistics.put("CHAT", 0L);
        }
        
        return statistics;
    }
    
    @Override
    public Map<String, Object> getConsultationStatisticsByDate(LocalDate startDate, LocalDate endDate) {
        Map<String, Object> statistics = new HashMap<>();
        List<Consultation> consultations = findByConsultationDateBetween(startDate, endDate);
        statistics.put("totalConsultations", consultations.size());
        statistics.put("startDate", startDate);
        statistics.put("endDate", endDate);
        return statistics;
    }
    
    @Override
    public Map<String, Object> getClientConsultationStatistics(Long clientId) {
        log.info("클라이언트별 상담 통계 조회: clientId={}", clientId);
        
        Map<String, Object> statistics = new HashMap<>();
        
        try {
            List<Consultation> clientConsultations = findByClientId(clientId);
            
            long totalConsultations = clientConsultations.size();
            long completedConsultations = clientConsultations.stream()
                    .filter(c -> "COMPLETED".equals(c.getStatus()))
                    .count();
            long pendingConsultations = clientConsultations.stream()
                    .filter(c -> "REQUESTED".equals(c.getStatus()) || "CONFIRMED".equals(c.getStatus()))
                    .count();
            long cancelledConsultations = clientConsultations.stream()
                    .filter(c -> "CANCELLED".equals(c.getStatus()))
                    .count();
            long inProgressConsultations = clientConsultations.stream()
                    .filter(c -> "IN_PROGRESS".equals(c.getStatus()))
                    .count();
            
            statistics.put("clientId", clientId);
            statistics.put("totalConsultations", totalConsultations);
            statistics.put("completedConsultations", completedConsultations);
            statistics.put("pendingConsultations", pendingConsultations);
            statistics.put("cancelledConsultations", cancelledConsultations);
            statistics.put("inProgressConsultations", inProgressConsultations);
            statistics.put("completionRate", totalConsultations > 0 ? (double) completedConsultations / totalConsultations * 100 : 0.0);
            
            log.info("클라이언트별 상담 통계 조회 완료: clientId={}, total={}, completed={}, pending={}", 
                    clientId, totalConsultations, completedConsultations, pendingConsultations);
            
        } catch (Exception e) {
            log.error("클라이언트별 상담 통계 조회 실패: clientId={}, error={}", clientId, e.getMessage(), e);
            statistics.put("clientId", clientId);
            statistics.put("totalConsultations", 0L);
            statistics.put("completedConsultations", 0L);
            statistics.put("pendingConsultations", 0L);
            statistics.put("cancelledConsultations", 0L);
            statistics.put("inProgressConsultations", 0L);
            statistics.put("completionRate", 0.0);
        }
        
        return statistics;
    }
    
    @Override
    public Map<String, Object> getConsultantConsultationStatistics(Long consultantId) {
        log.info("상담사별 상담 통계 조회: consultantId={}", consultantId);
        
        Map<String, Object> statistics = new HashMap<>();
        
        try {
            List<Consultation> consultantConsultations = findByConsultantId(consultantId);
            
            long totalConsultations = consultantConsultations.size();
            long completedConsultations = consultantConsultations.stream()
                    .filter(c -> "COMPLETED".equals(c.getStatus()))
                    .count();
            long pendingConsultations = consultantConsultations.stream()
                    .filter(c -> "REQUESTED".equals(c.getStatus()) || "CONFIRMED".equals(c.getStatus()))
                    .count();
            long cancelledConsultations = consultantConsultations.stream()
                    .filter(c -> "CANCELLED".equals(c.getStatus()))
                    .count();
            long inProgressConsultations = consultantConsultations.stream()
                    .filter(c -> "IN_PROGRESS".equals(c.getStatus()))
                    .count();
            
            double averageDuration = consultantConsultations.stream()
                    .filter(c -> c.getDurationMinutes() != null && c.getDurationMinutes() > 0)
                    .mapToInt(Consultation::getDurationMinutes)
                    .average()
                    .orElse(0.0);
            
            statistics.put("consultantId", consultantId);
            statistics.put("totalConsultations", totalConsultations);
            statistics.put("completedConsultations", completedConsultations);
            statistics.put("pendingConsultations", pendingConsultations);
            statistics.put("cancelledConsultations", cancelledConsultations);
            statistics.put("inProgressConsultations", inProgressConsultations);
            statistics.put("completionRate", totalConsultations > 0 ? (double) completedConsultations / totalConsultations * 100 : 0.0);
            statistics.put("averageDuration", averageDuration);
            
            log.info("상담사별 상담 통계 조회 완료: consultantId={}, total={}, completed={}, pending={}, avgDuration={}", 
                    consultantId, totalConsultations, completedConsultations, pendingConsultations, averageDuration);
            
        } catch (Exception e) {
            log.error("상담사별 상담 통계 조회 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            statistics.put("consultantId", consultantId);
            statistics.put("totalConsultations", 0L);
            statistics.put("completedConsultations", 0L);
            statistics.put("pendingConsultations", 0L);
            statistics.put("cancelledConsultations", 0L);
            statistics.put("inProgressConsultations", 0L);
            statistics.put("completionRate", 0.0);
            statistics.put("averageDuration", 0.0);
        }
        
        return statistics;
    }
    
    @Override
    public Map<String, Object> getConsultationPerformanceAnalysis(LocalDate startDate, LocalDate endDate) {
        log.info("상담 성과 분석: startDate={}, endDate={}", startDate, endDate);
        
        Map<String, Object> analysis = new HashMap<>();
        
        try {
            List<Consultation> consultations = findByConsultationDateBetween(startDate, endDate);
            
            int totalConsultations = consultations.size();
            long completedConsultations = consultations.stream()
                    .filter(c -> "COMPLETED".equals(c.getStatus()))
                    .count();
            long cancelledConsultations = consultations.stream()
                    .filter(c -> "CANCELLED".equals(c.getStatus()))
                    .count();
            
            double completionRate = totalConsultations > 0 ? (double) completedConsultations / totalConsultations * 100 : 0.0;
            double cancellationRate = totalConsultations > 0 ? (double) cancelledConsultations / totalConsultations * 100 : 0.0;
            
            double averageDuration = consultations.stream()
                    .filter(c -> c.getDurationMinutes() != null && c.getDurationMinutes() > 0)
                    .mapToInt(Consultation::getDurationMinutes)
                    .average()
                    .orElse(0.0);
            
            Map<String, Long> methodDistribution = consultations.stream()
                    .collect(java.util.stream.Collectors.groupingBy(
                            c -> c.getConsultationMethod() != null ? c.getConsultationMethod() : "UNKNOWN",
                            java.util.stream.Collectors.counting()
                    ));
            
            Map<String, Long> priorityDistribution = consultations.stream()
                    .collect(java.util.stream.Collectors.groupingBy(
                            c -> c.getPriority() != null ? c.getPriority() : "UNKNOWN",
                            java.util.stream.Collectors.counting()
                    ));
            
            analysis.put("startDate", startDate);
            analysis.put("endDate", endDate);
            analysis.put("totalConsultations", totalConsultations);
            analysis.put("completedConsultations", completedConsultations);
            analysis.put("cancelledConsultations", cancelledConsultations);
            analysis.put("completionRate", completionRate);
            analysis.put("cancellationRate", cancellationRate);
            analysis.put("averageDuration", averageDuration);
            analysis.put("methodDistribution", methodDistribution);
            analysis.put("priorityDistribution", priorityDistribution);
            
            log.info("상담 성과 분석 완료: total={}, completed={}, completionRate={}%, avgDuration={}", 
                    totalConsultations, completedConsultations, completionRate, averageDuration);
            
        } catch (Exception e) {
            log.error("상담 성과 분석 실패: startDate={}, endDate={}, error={}", startDate, endDate, e.getMessage(), e);
            analysis.put("startDate", startDate);
            analysis.put("endDate", endDate);
            analysis.put("totalConsultations", 0);
            analysis.put("completedConsultations", 0L);
            analysis.put("cancelledConsultations", 0L);
            analysis.put("completionRate", 0.0);
            analysis.put("cancellationRate", 0.0);
            analysis.put("averageDuration", 0.0);
            analysis.put("methodDistribution", new HashMap<>());
            analysis.put("priorityDistribution", new HashMap<>());
        }
        
        return analysis;
    }
    
    
    @Override
    public void evaluateConsultationQuality(Long consultationId, Map<String, Object> qualityMetrics) {
        log.info("상담 품질 평가: consultationId={}, metrics={}", consultationId, qualityMetrics);
        
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            Map<String, Object> qualityData = new HashMap<>();
            qualityData.put("overallScore", qualityMetrics.get("overallScore"));
            qualityData.put("communicationScore", qualityMetrics.get("communicationScore"));
            qualityData.put("professionalismScore", qualityMetrics.get("professionalismScore"));
            qualityData.put("effectivenessScore", qualityMetrics.get("effectivenessScore"));
            qualityData.put("clientSatisfactionScore", qualityMetrics.get("clientSatisfactionScore"));
            qualityData.put("evaluatorId", qualityMetrics.get("evaluatorId"));
            qualityData.put("evaluationNotes", qualityMetrics.get("evaluationNotes"));
            qualityData.put("evaluatedAt", LocalDateTime.now().toString());
            
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            String qualityJson = objectMapper.writeValueAsString(qualityData);
            
            if (consultation.getConsultantNotes() == null) {
                consultation.setConsultantNotes("");
            }
            consultation.setConsultantNotes(consultation.getConsultantNotes() + 
                "\n[품질평가JSON] " + qualityJson);
            
            
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(consultation.getVersion() + 1);
            save(consultation);
            
            log.info("상담 품질 평가 완료: consultationId={}, overallScore={}", 
                    consultationId, qualityMetrics.get("overallScore"));
            
        } catch (Exception e) {
            log.error("상담 품질 평가 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_QUALITY_EVALUATION_FAILED, e);
        }
    }
    
    @Override
    public Map<String, Object> generateQualityReport(Long consultantId, LocalDate startDate, LocalDate endDate) {
        log.info("상담 품질 보고서 생성: consultantId={}, startDate={}, endDate={}", 
                consultantId, startDate, endDate);
        
        Map<String, Object> report = new HashMap<>();
        report.put("consultantId", consultantId);
        report.put("startDate", startDate);
        report.put("endDate", endDate);
        
        try {
            List<Consultation> consultations = findByConsultantId(consultantId);
            
            List<Consultation> filteredConsultations = consultations.stream()
                    .filter(c -> c.getConsultationDate() != null && 
                            !c.getConsultationDate().isBefore(startDate) && 
                            !c.getConsultationDate().isAfter(endDate))
                    .collect(java.util.stream.Collectors.toList());
            
            double totalScore = 0.0;
            int evaluationCount = 0;
            List<String> improvementAreas = new ArrayList<>();
            
            for (Consultation consultation : filteredConsultations) {
                if (consultation.getConsultantNotes() != null && 
                    consultation.getConsultantNotes().contains("[품질평가JSON]")) {
                    
                    try {
                        String notes = consultation.getConsultantNotes();
                        String[] lines = notes.split("\n");
                        for (String line : lines) {
                            if (line.contains("[품질평가JSON]")) {
                                String jsonStr = line.substring(line.indexOf("[품질평가JSON]") + 14).trim();
                                com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
                                @SuppressWarnings("unchecked")
                                Map<String, Object> qualityData = objectMapper.readValue(jsonStr, Map.class);
                                
                                Object overallScoreObj = qualityData.get("overallScore");
                                if (overallScoreObj != null) {
                                    double score = ((Number) overallScoreObj).doubleValue();
                                    totalScore += score;
                                    evaluationCount++;
                                }
                                break;
                            }
                        }
                    } catch (Exception e) {
                        log.warn("품질 평가 JSON 파싱 실패: consultationId={}, error={}", 
                                consultation.getId(), e.getMessage());
                    }
                }
            }
            
            double overallQuality = evaluationCount > 0 ? totalScore / evaluationCount : 0.0;
            
            if (overallQuality < 3.0) {
                improvementAreas.add("전반적인 상담 품질 향상이 필요합니다.");
            }
            if (overallQuality < 4.0) {
                improvementAreas.add("의사소통 능력 개선이 필요합니다.");
                improvementAreas.add("전문성 향상이 필요합니다.");
            }
            
            report.put("overallQuality", overallQuality);
            report.put("evaluationCount", evaluationCount);
            report.put("totalConsultations", filteredConsultations.size());
            report.put("improvementAreas", improvementAreas);
            
            log.info("상담 품질 보고서 생성 완료: consultantId={}, overallQuality={}, evaluationCount={}", 
                    consultantId, overallQuality, evaluationCount);
            
        } catch (Exception e) {
            log.error("상담 품질 보고서 생성 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            report.put("overallQuality", 0.0);
            report.put("evaluationCount", 0);
            report.put("totalConsultations", 0);
            report.put("improvementAreas", new ArrayList<>());
        }
        
        return report;
    }
    
    @Override
    public List<String> getQualityImprovementSuggestions(Long consultantId) {
        log.info("상담 품질 개선 제안 조회: consultantId={}", consultantId);
        
        List<String> suggestions = new ArrayList<>();
        
        try {
            List<Consultation> consultations = findByConsultantId(consultantId);
            
            LocalDate thirtyDaysAgo = LocalDate.now().minusDays(30);
            List<Consultation> recentConsultations = consultations.stream()
                    .filter(c -> c.getConsultationDate() != null && 
                            !c.getConsultationDate().isBefore(thirtyDaysAgo))
                    .collect(java.util.stream.Collectors.toList());
            
            suggestions.add("더 적극적인 경청이 필요합니다.");
            suggestions.add("상담 시간을 더 정확하게 지켜주세요.");
            suggestions.add("클라이언트의 감정 상태를 더 세심하게 관찰해주세요.");
            
            if (recentConsultations.size() < 5) {
                suggestions.add("상담 빈도를 늘려 경험을 쌓아보세요.");
            }
            
            long cancelledCount = recentConsultations.stream()
                    .filter(c -> "CANCELLED".equals(c.getStatus()))
                    .count();
            double cancellationRate = recentConsultations.size() > 0 ? 
                    (double) cancelledCount / recentConsultations.size() : 0.0;
            
            if (cancellationRate > 0.2) {
                suggestions.add("상담 취소율이 높습니다. 일정 관리와 소통을 개선해보세요.");
            }
            
            long completedCount = recentConsultations.stream()
                    .filter(c -> "COMPLETED".equals(c.getStatus()))
                    .count();
            double completionRate = recentConsultations.size() > 0 ? 
                    (double) completedCount / recentConsultations.size() : 0.0;
            
            if (completionRate < 0.8) {
                suggestions.add("상담 완료율을 높이기 위해 클라이언트와의 소통을 강화해보세요.");
            }
            
            long emergencyCount = recentConsultations.stream()
                    .filter(c -> Boolean.TRUE.equals(c.getIsEmergency()))
                    .count();
            
            if (emergencyCount > recentConsultations.size() * 0.3) {
                suggestions.add("긴급 상담 비율이 높습니다. 예방적 상담을 늘려보세요.");
            }
            
            log.info("상담 품질 개선 제안 조회 완료: consultantId={}, suggestions={}", 
                    consultantId, suggestions.size());
            
        } catch (Exception e) {
            log.error("상담 품질 개선 제안 조회 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            suggestions.add("더 적극적인 경청이 필요합니다.");
            suggestions.add("상담 시간을 더 정확하게 지켜주세요.");
            suggestions.add("클라이언트의 감정 상태를 더 세심하게 관찰해주세요.");
        }
        
        return suggestions;
    }
    
    
    @Override
    public Map<String, Object> calculateConsultationCost(Long consultationId) {
        log.info("상담 비용 계산: consultationId={}", consultationId);
        
        Map<String, Object> cost = new HashMap<>();
        cost.put("consultationId", consultationId);
        
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            int baseCost = 50000; // 기본 50,000원
            if ("VIDEO_CALL".equals(consultation.getConsultationMethod())) {
                baseCost = 45000; // 화상 상담 10% 할인
            } else if ("PHONE_CALL".equals(consultation.getConsultationMethod())) {
                baseCost = 40000; // 전화 상담 20% 할인
            } else if ("CHAT".equals(consultation.getConsultationMethod())) {
                baseCost = 30000; // 채팅 상담 40% 할인
            }
            
            if (Boolean.TRUE.equals(consultation.getIsEmergency())) {
                baseCost += 20000; // 긴급 상담 20,000원 추가
            }
            
            if ("URGENT".equals(consultation.getPriority())) {
                baseCost += 10000; // 긴급 우선순위 10,000원 추가
            } else if ("HIGH".equals(consultation.getPriority())) {
                baseCost += 5000; // 높은 우선순위 5,000원 추가
            }
            
            if (consultation.getDurationMinutes() != null) {
                int duration = consultation.getDurationMinutes();
                if (duration > 60) {
                    baseCost += (duration - 60) * 500; // 60분 초과 시 분당 500원 추가
                }
            }
            
            int discountAmount = 0;
            
            int finalCost = Math.max(0, baseCost - discountAmount);
            
            cost.put("baseCost", baseCost);
            cost.put("discountAmount", discountAmount);
            cost.put("finalCost", finalCost);
            cost.put("consultationMethod", consultation.getConsultationMethod());
            cost.put("isEmergency", consultation.getIsEmergency());
            cost.put("priority", consultation.getPriority());
            cost.put("durationMinutes", consultation.getDurationMinutes());
            
            log.info("상담 비용 계산 완료: consultationId={}, finalCost={}", consultationId, finalCost);
            
        } catch (Exception e) {
            log.error("상담 비용 계산 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
            cost.put("baseCost", 50000);
            cost.put("discountAmount", 0);
            cost.put("finalCost", 50000);
        }
        
        return cost;
    }
    
    @Override
    public void applyDiscount(Long consultationId, String discountType, double discountAmount) {
        log.info("상담 비용 할인 적용: consultationId={}, discountType={}, discountAmount={}", 
                consultationId, discountType, discountAmount);
        
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            Map<String, Object> discountData = new HashMap<>();
            discountData.put("discountType", discountType);
            discountData.put("discountAmount", discountAmount);
            discountData.put("appliedAt", LocalDateTime.now().toString());
            discountData.put("isActive", true);
            
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            String discountJson = objectMapper.writeValueAsString(discountData);
            
            if (consultation.getConsultantNotes() == null) {
                consultation.setConsultantNotes("");
            }
            consultation.setConsultantNotes(consultation.getConsultantNotes() + 
                "\n[할인정보JSON] " + discountJson);
            
            
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(consultation.getVersion() + 1);
            save(consultation);
            
            log.info("상담 비용 할인 적용 완료: consultationId={}, discountType={}, discountAmount={}", 
                    consultationId, discountType, discountAmount);
            
        } catch (Exception e) {
            log.error("상담 비용 할인 적용 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_CONSULTATION_DISCOUNT_APPLY_FAILED, e);
        }
    }
    
    @Override
    public void settleConsultationCost(Long consultationId, String paymentMethod) {
        log.info("상담 비용 정산: consultationId={}, paymentMethod={}", consultationId, paymentMethod);
        
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            Map<String, Object> costInfo = calculateConsultationCost(consultationId);
            Map<String, Object> paymentData = new HashMap<>();
            paymentData.put("paymentMethod", paymentMethod);
            paymentData.put("amount", costInfo.get("finalCost"));
            paymentData.put("baseCost", costInfo.get("baseCost"));
            paymentData.put("discountAmount", costInfo.get("discountAmount"));
            paymentData.put("paymentStatus", "COMPLETED");
            paymentData.put("paidAt", LocalDateTime.now().toString());
            paymentData.put("consultationMethod", costInfo.get("consultationMethod"));
            paymentData.put("isEmergency", costInfo.get("isEmergency"));
            paymentData.put("priority", costInfo.get("priority"));
            
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            String paymentJson = objectMapper.writeValueAsString(paymentData);
            
            if (consultation.getConsultantNotes() == null) {
                consultation.setConsultantNotes("");
            }
            consultation.setConsultantNotes(consultation.getConsultantNotes() + 
                "\n[결제정보JSON] " + paymentJson);
            
            
            consultation.setUpdatedAt(LocalDateTime.now());
            consultation.setVersion(consultation.getVersion() + 1);
            save(consultation);
            
            log.info("상담 비용 정산 완료: consultationId={}, paymentMethod={}", consultationId, paymentMethod);
            
        } catch (Exception e) {
            log.error("상담 비용 정산 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_CONSULTATION_SETTLEMENT_FAILED, e);
        }
    }
    
    
    @Override
    public void sendConsultationConfirmation(Long consultationId) {
        try {
            log.info("상담 예약 확인 알림 발송: consultationId={}", consultationId);
            
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            String clientEmail = "client@example.com"; // UserService를 통한 실제 클라이언트 이메일 조회 필요
            String clientName = ConsultationServiceUserFacingMessages.EMAIL_PLACEHOLDER_CLIENT_NAME; // UserService를 통한 실제 클라이언트 이름 조회 필요
            
            Map<String, Object> variables = new HashMap<>();
            variables.put(EmailConstants.VAR_USER_NAME, clientName);
            variables.put(EmailConstants.VAR_USER_EMAIL, clientEmail);
            variables.put(EmailConstants.VAR_COMPANY_NAME, "mindgarden");
            variables.put(EmailConstants.VAR_SUPPORT_EMAIL, EmailConstants.SUPPORT_EMAIL);
            variables.put(EmailConstants.VAR_CURRENT_YEAR, String.valueOf(java.time.Year.now().getValue()));
            variables.put(EmailConstants.VAR_APPOINTMENT_DATE, consultation.getConsultationDate() != null ? consultation.getConsultationDate().toString() : "");
            variables.put(EmailConstants.VAR_APPOINTMENT_TIME, consultation.getStartTime() != null ? consultation.getStartTime().toString() : "");
            variables.put(EmailConstants.VAR_CONSULTANT_NAME,
                    ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME); // 실제 상담사 이름 조회 필요
            
            EmailResponse response = emailService.sendTemplateEmail(
                    EmailConstants.TEMPLATE_APPOINTMENT_CONFIRMATION,
                    clientEmail,
                    clientName,
                    variables
            );
            
            if (response.isSuccess()) {
                log.info("상담 예약 확인 이메일 발송 성공: consultationId={}, emailId={}", consultationId, response.getEmailId());
            } else {
                log.error("상담 예약 확인 이메일 발송 실패: consultationId={}, error={}", consultationId, response.getErrorMessage());
            }
            
        } catch (Exception e) {
            log.error("상담 예약 확인 알림 발송 중 오류: consultationId={}, error={}", consultationId, e.getMessage(), e);
        } finally {
            trySendConsultationConfirmedExternalChannels(consultationId);
        }
    }
    
    private String formatConsultationSlotForAlimTalk(LocalDate date, LocalTime start) {
        if (date == null) {
            return "";
        }
        if (start == null) {
            return date.toString();
        }
        return date.toString() + " " + start;
    }
    
    private String resolveConsultantDisplayNameForAlimTalk(String tenantId, Long consultantId) {
        return resolveConsultantNameAndTitle(tenantId, consultantId).name();
    }

    private record ConsultantNameTitle(String name, String title) {
        static ConsultantNameTitle fallback() {
            return new ConsultantNameTitle(
                ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME, "");
        }
    }

    private ConsultantNameTitle resolveConsultantNameAndTitle(String tenantId, Long consultantId) {
        if (consultantId == null || tenantId == null || tenantId.isEmpty()) {
            return ConsultantNameTitle.fallback();
        }
        try {
            Optional<Consultant> consultantOpt = consultantRepository.findByTenantIdAndId(tenantId, consultantId);
            if (consultantOpt.isEmpty()) {
                return ConsultantNameTitle.fallback();
            }
            Consultant consultant = consultantOpt.get();
            String name = ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME;
            try {
                Map<String, String> decrypted = userPersonalDataCacheService.getDecryptedUserData(consultant);
                if (decrypted != null && decrypted.get("name") != null && !decrypted.get("name").isEmpty()) {
                    name = decrypted.get("name");
                } else if (consultant.getName() != null) {
                    name = consultant.getName();
                }
            } catch (Exception e) {
                log.warn("상담사명 복호화 실패: consultantId={}, {}", consultantId, e.getMessage());
                if (consultant.getName() != null) {
                    name = consultant.getName();
                }
            }
            return new ConsultantNameTitle(name, resolveConsultantTitleLabel(tenantId, consultant));
        } catch (Exception e) {
            log.warn("상담사 표시명 조회 실패: consultantId={}", consultantId, e);
            return ConsultantNameTitle.fallback();
        }
    }

    private String resolveConsultantTitleLabel(String tenantId, User consultant) {
        if (consultantTitleResolver == null || consultant == null) {
            return "";
        }
        try {
            String title = consultantTitleResolver.resolveTitleLabel(tenantId, consultant);
            return title != null ? title : "";
        } catch (Exception e) {
            log.warn("상담사 직함 해석 실패: consultantId={}", consultant.getId(), e);
            return "";
        }
    }
    
    /**
     * 상담 확정 후 카카오 알림톡→SMS 등 {@link NotificationService} 경로(비차단).
     * TODO(§1 회의): 수신자 매트릭스·멱등·트랜잭션 커밋 후 비동기 발송 여부 확정.
     */
    private void trySendConsultationConfirmedExternalChannels(Long consultationId) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("상담 확정 알림: TenantContext 비어 있음, 발송 생략 consultationId={}", consultationId);
            return;
        }
        try {
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            User client = userRepository.findByTenantIdAndId(tenantId, consultation.getClientId()).orElse(null);
            if (client == null) {
                log.warn("상담 확정 알림: 내담자 User 미조회 consultationId={}, clientId={}",
                    consultationId, consultation.getClientId());
                return;
            }
            ConsultantNameTitle consultant = resolveConsultantNameAndTitle(tenantId, consultation.getConsultantId());
            String dateStr = consultation.getConsultationDate() != null ? consultation.getConsultationDate().toString() : "";
            String timeStr = consultation.getStartTime() != null ? consultation.getStartTime().toString() : "";
            // 제품 정책: 예약 확정 시 이메일 템플릿과 알림톡/SMS 폴백을 병행할 수 있음(§1 수신 동의·채널 정책 확정 후 조정).
            notificationService.sendConsultationConfirmed(
                client, consultant.name(), consultant.title(), dateStr, timeStr);
        } catch (Exception e) {
            log.warn("상담 확정 알림 발송 실패(본 처리 롤백 없음): consultationId={}, {}", consultationId, e.getMessage());
        }
    }
    
    private void tryDispatchConsultationRescheduledMobilePush(
            Consultation consultation, LocalDate previousDate, LocalTime previousStart, LocalTime previousEnd) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = consultation.getTenantId();
        }
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("일정 변경 푸시 생략: tenantId 없음 consultationId={}", consultation.getId());
            return;
        }
        try {
            Schedule pushSchedule = resolveScheduleForConsultationReschedulePush(tenantId, consultation);
            if (pushSchedule == null) {
                return;
            }
            mobilePushDispatchService.dispatchBookingRescheduled(
                    tenantId, pushSchedule, previousDate, previousStart, previousEnd,
                    SessionUtils.getCurrentUserId());
        } catch (Exception e) {
            log.warn("일정 변경 푸시 실패(본 처리 롤백 없음): consultationId={}, {}",
                    consultation.getId(), e.getMessage());
        }
    }

    /**
     * 연결된 일정의 날짜도 함께 바뀌므로 월 정액 이용 기간·주 1회 규칙을 먼저 확인한다.
     * 날짜를 옮기는 {@link #resolveScheduleForConsultationReschedulePush} 의 예외는 알림 단계에서 무시되기 때문이다.
     */
    private void requireLinkedScheduleMovable(Consultation consultation, LocalDate targetDate) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = consultation.getTenantId();
        }
        Schedule linked = findLinkedSchedule(tenantId, consultation);
        if (linked != null && !targetDate.equals(linked.getDate()) && linked.getStatus() != null
                && linked.getStatus().occupiesForConsultationScheduleHistory()) {
            scheduleService.requireMonthlySubscriptionBookable(linked, targetDate);
        }
    }

    private Schedule findLinkedSchedule(String tenantId, Consultation consultation) {
        return scheduleRepository.findByTenantIdAndConsultationId(tenantId, consultation.getId()).stream()
                .filter(s -> s != null && !s.isDeleted())
                .findFirst()
                .orElse(null);
    }

    private Schedule resolveScheduleForConsultationReschedulePush(String tenantId, Consultation consultation) {
        Schedule schedule = findLinkedSchedule(tenantId, consultation);
        if (schedule != null) {
            schedule.setDate(consultation.getConsultationDate());
            schedule.setStartTime(consultation.getStartTime());
            schedule.setEndTime(consultation.getEndTime());
            scheduleRepository.save(schedule);
            return schedule;
        }
        Schedule synthetic = new Schedule();
        synthetic.setTenantId(tenantId);
        synthetic.setConsultationId(consultation.getId());
        synthetic.setClientId(consultation.getClientId());
        synthetic.setConsultantId(consultation.getConsultantId());
        synthetic.setDate(consultation.getConsultationDate());
        synthetic.setStartTime(consultation.getStartTime());
        synthetic.setEndTime(consultation.getEndTime());
        return synthetic;
    }

    private void tryEnqueueConsultationRescheduledExternalChannels(Consultation consultation,
            LocalDate previousDate, LocalTime previousStart) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = consultation.getTenantId();
        }
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("일정 변경 디바운스: TenantContext 비어 있음, 생략 consultationId={}", consultation.getId());
            return;
        }
        try {
            Schedule linked = resolveScheduleForConsultationReschedulePush(tenantId, consultation);
            if (linked == null || linked.getId() == null) {
                log.warn(
                        "일정 변경 디바운스: 연결된 schedule 없음, 생략 consultationId={}",
                        consultation.getId());
                return;
            }
            tryCancelPendingReservationRemindersIfSlotChanged(tenantId, linked, previousDate, previousStart);
            boolean slotChanged = !Objects.equals(previousDate, linked.getDate())
                    || !Objects.equals(previousStart, linked.getStartTime());
            if (slotChanged && reservationReminderRescheduleService != null) {
                reservationReminderRescheduleService.onSlotChanged(tenantId, linked);
            }
            scheduleChangeNotificationDebounceService.enqueueScheduleChanged(
                    tenantId, linked, previousDate, previousStart);
        } catch (Exception e) {
            log.warn(
                    "일정 변경 디바운스 pending 등록 실패(본 처리 롤백 없음): consultationId={}, {}",
                    consultation.getId(),
                    e.getMessage());
        }
    }

    /**
     * 상담 재예약으로 연결 일정의 일시(슬롯)가 바뀌면 이전 슬롯 D-2/D-1 PENDING 을 취소한다 (비차단).
     *
     * <p>드래그·수정 모달({@code ScheduleServiceImpl#updateSchedule})과 동일한
     * {@link ImmediateReservationSmsDeferralService#cancelPendingReservationReminders} 를 사용한다.
     * 새 슬롯 리마인드는 (스케줄 + 시작 일시) 슬롯 멱등으로 다음 09:00 배치가 발송한다.
     */
    private void tryCancelPendingReservationRemindersIfSlotChanged(
            String tenantId, Schedule linked, LocalDate previousDate, LocalTime previousStart) {
        boolean slotChanged = !Objects.equals(previousDate, linked.getDate())
                || !Objects.equals(previousStart, linked.getStartTime());
        if (!slotChanged || linked.getStatus() == ScheduleStatus.CANCELLED) {
            return;
        }
        try {
            int cancelled = immediateReservationSmsDeferralService.cancelPendingReservationReminders(
                    tenantId,
                    linked.getId(),
                    BatchNotificationTemplateCodes.RESERVATION_REMINDER_DN_CODES);
            log.info(
                    "예약 리마인드 PENDING 취소(상담 재예약): scheduleId={}, newDate={}, newStartTime={}, cancelledPending={}",
                    linked.getId(),
                    linked.getDate(),
                    linked.getStartTime(),
                    cancelled);
        } catch (Exception e) {
            log.warn(
                    "예약 리마인드 PENDING 취소 실패(본 처리 롤백 없음): scheduleId={}, {}",
                    linked.getId(),
                    e.getMessage());
        }
    }
    
    private void trySendConsultationCancelledExternalChannels(Consultation consultation) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("상담 취소 알림: TenantContext 비어 있음, 발송 생략 consultationId={}", consultation.getId());
            return;
        }
        try {
            User client = userRepository.findByTenantIdAndId(tenantId, consultation.getClientId()).orElse(null);
            if (client == null) {
                return;
            }
            ConsultantNameTitle consultant = resolveConsultantNameAndTitle(tenantId, consultation.getConsultantId());
            String slot = formatConsultationSlotForAlimTalk(consultation.getConsultationDate(), consultation.getStartTime());
            notificationService.sendConsultationCancelled(client, consultant.name(), consultant.title(), slot);
        } catch (Exception e) {
            log.warn("상담 취소 알림 발송 실패(본 처리 롤백 없음): consultationId={}, {}",
                consultation.getId(), e.getMessage());
        }
    }
    
    @Override
    public void sendConsultationReminder(Long consultationId) {
        try {
            log.info("상담 리마인더 발송: consultationId={}", consultationId);
            
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            String clientEmail = "client@example.com"; // 실제 클라이언트 이메일 조회 필요
            String clientName = ConsultationServiceUserFacingMessages.EMAIL_PLACEHOLDER_CLIENT_NAME; // 실제 클라이언트 이름 조회 필요
            
            Map<String, Object> variables = new HashMap<>();
            variables.put(EmailConstants.VAR_USER_NAME, clientName);
            variables.put(EmailConstants.VAR_USER_EMAIL, clientEmail);
            variables.put(EmailConstants.VAR_COMPANY_NAME, "mindgarden");
            variables.put(EmailConstants.VAR_SUPPORT_EMAIL, EmailConstants.SUPPORT_EMAIL);
            variables.put(EmailConstants.VAR_CURRENT_YEAR, String.valueOf(java.time.Year.now().getValue()));
            variables.put(EmailConstants.VAR_APPOINTMENT_DATE, consultation.getConsultationDate() != null ? consultation.getConsultationDate().toString() : "");
            variables.put(EmailConstants.VAR_APPOINTMENT_TIME, consultation.getStartTime() != null ? consultation.getStartTime().toString() : "");
            variables.put(EmailConstants.VAR_CONSULTANT_NAME,
                    ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME); // 실제 상담사 이름 조회 필요
            
            EmailResponse response = emailService.sendTemplateEmail(
                    EmailConstants.TEMPLATE_APPOINTMENT_REMINDER,
                    clientEmail,
                    clientName,
                    variables
            );
            
            if (response.isSuccess()) {
                log.info("상담 리마인더 이메일 발송 성공: consultationId={}, emailId={}", consultationId, response.getEmailId());
            } else {
                log.error("상담 리마인더 이메일 발송 실패: consultationId={}, error={}", consultationId, response.getErrorMessage());
            }
            
        } catch (Exception e) {
            log.error("상담 리마인더 발송 중 오류: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
    }
    
    @Override
    public void sendConsultationChangeNotification(Long consultationId, String changeType) {
        try {
            log.info("상담 변경 알림 발송: consultationId={}, changeType={}", consultationId, changeType);
            
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            String clientEmail = "client@example.com"; // 실제 클라이언트 이메일 조회 필요
            String clientName = ConsultationServiceUserFacingMessages.EMAIL_PLACEHOLDER_CLIENT_NAME; // 실제 클라이언트 이름 조회 필요
            
            Map<String, Object> variables = new HashMap<>();
            variables.put(EmailConstants.VAR_USER_NAME, clientName);
            variables.put(EmailConstants.VAR_USER_EMAIL, clientEmail);
            variables.put(EmailConstants.VAR_COMPANY_NAME, "mindgarden");
            variables.put(EmailConstants.VAR_SUPPORT_EMAIL, EmailConstants.SUPPORT_EMAIL);
            variables.put(EmailConstants.VAR_CURRENT_YEAR, String.valueOf(java.time.Year.now().getValue()));
            variables.put(EmailConstants.VAR_APPOINTMENT_DATE, consultation.getConsultationDate() != null ? consultation.getConsultationDate().toString() : "");
            variables.put(EmailConstants.VAR_APPOINTMENT_TIME, consultation.getStartTime() != null ? consultation.getStartTime().toString() : "");
            variables.put(EmailConstants.VAR_CONSULTANT_NAME,
                    ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME); // 실제 상담사 이름 조회 필요
            variables.put("changeType", changeType);
            variables.put("changeMessage", String.format(
                    ConsultationServiceUserFacingMessages.MSG_CONSULTATION_SCHEDULE_CHANGE_FMT, changeType));
            
            EmailResponse response = emailService.sendTemplateEmail(
                    EmailConstants.TEMPLATE_SYSTEM_NOTIFICATION,
                    clientEmail,
                    clientName,
                    variables
            );
            
            if (response.isSuccess()) {
                log.info("상담 변경 알림 이메일 발송 성공: consultationId={}, emailId={}", consultationId, response.getEmailId());
            } else {
                log.error("상담 변경 알림 이메일 발송 실패: consultationId={}, error={}", consultationId, response.getErrorMessage());
            }
            
        } catch (Exception e) {
            log.error("상담 변경 알림 발송 중 오류: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
    }
    
    @Override
    public void sendConsultationCompletionNotification(Long consultationId) {
        try {
            log.info("상담 완료 알림 발송: consultationId={}", consultationId);
            
            Consultation consultation = findActiveByIdOrThrow(consultationId);
            
            String clientEmail = "client@example.com"; // 실제 클라이언트 이메일 조회 필요
            String clientName = ConsultationServiceUserFacingMessages.EMAIL_PLACEHOLDER_CLIENT_NAME; // 실제 클라이언트 이름 조회 필요
            
            Map<String, Object> variables = new HashMap<>();
            variables.put(EmailConstants.VAR_USER_NAME, clientName);
            variables.put(EmailConstants.VAR_USER_EMAIL, clientEmail);
            variables.put(EmailConstants.VAR_COMPANY_NAME, "mindgarden");
            variables.put(EmailConstants.VAR_SUPPORT_EMAIL, EmailConstants.SUPPORT_EMAIL);
            variables.put(EmailConstants.VAR_CURRENT_YEAR, String.valueOf(java.time.Year.now().getValue()));
            variables.put(EmailConstants.VAR_APPOINTMENT_DATE, consultation.getConsultationDate() != null ? consultation.getConsultationDate().toString() : "");
            variables.put(EmailConstants.VAR_APPOINTMENT_TIME, consultation.getStartTime() != null ? consultation.getStartTime().toString() : "");
            variables.put(EmailConstants.VAR_CONSULTANT_NAME,
                    ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME); // 실제 상담사 이름 조회 필요
            variables.put("completionMessage",
                    ConsultationServiceUserFacingMessages.MSG_CONSULTATION_COMPLETED_THANK_YOU);
            
            EmailResponse response = emailService.sendTemplateEmail(
                    EmailConstants.TEMPLATE_SYSTEM_NOTIFICATION,
                    clientEmail,
                    clientName,
                    variables
            );
            
            if (response.isSuccess()) {
                log.info("상담 완료 알림 이메일 발송 성공: consultationId={}, emailId={}", consultationId, response.getEmailId());
            } else {
                log.error("상담 완료 알림 이메일 발송 실패: consultationId={}, error={}", consultationId, response.getErrorMessage());
            }
            
        } catch (Exception e) {
            log.error("상담 완료 알림 발송 중 오류: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
    }
    
    
    @Override
    public Page<Consultation> searchConsultations(Map<String, Object> searchCriteria, Pageable pageable) {
        log.info("고급 상담 검색: criteria={}, page={}, size={}", 
                searchCriteria, pageable.getPageNumber(), pageable.getPageSize());
        
        try {
            List<Consultation> allConsultations = findAllActive();
            List<Consultation> filteredConsultations = new ArrayList<>();
            
            for (Consultation consultation : allConsultations) {
                boolean matches = true;
                
                if (searchCriteria.containsKey("clientId")) {
                    Long clientId = (Long) searchCriteria.get("clientId");
                    if (!clientId.equals(consultation.getClientId())) {
                        matches = false;
                    }
                }
                
                if (searchCriteria.containsKey("consultantId")) {
                    Long consultantId = (Long) searchCriteria.get("consultantId");
                    if (!consultantId.equals(consultation.getConsultantId())) {
                        matches = false;
                    }
                }
                
                if (searchCriteria.containsKey("status")) {
                    String status = (String) searchCriteria.get("status");
                    if (!status.equals(consultation.getStatus())) {
                        matches = false;
                    }
                }
                
                if (searchCriteria.containsKey("priority")) {
                    String priority = (String) searchCriteria.get("priority");
                    if (!priority.equals(consultation.getPriority())) {
                        matches = false;
                    }
                }
                
                if (searchCriteria.containsKey("riskLevel")) {
                    String riskLevel = (String) searchCriteria.get("riskLevel");
                    if (!riskLevel.equals(consultation.getRiskLevel())) {
                        matches = false;
                    }
                }
                
                if (searchCriteria.containsKey("consultationMethod")) {
                    String method = (String) searchCriteria.get("consultationMethod");
                    if (!method.equals(consultation.getConsultationMethod())) {
                        matches = false;
                    }
                }
                
                if (searchCriteria.containsKey("isEmergency")) {
                    Boolean isEmergency = (Boolean) searchCriteria.get("isEmergency");
                    if (!isEmergency.equals(consultation.getIsEmergency())) {
                        matches = false;
                    }
                }
                
                if (searchCriteria.containsKey("startDate") && searchCriteria.containsKey("endDate")) {
                    LocalDate startDate = (LocalDate) searchCriteria.get("startDate");
                    LocalDate endDate = (LocalDate) searchCriteria.get("endDate");
                    if (consultation.getConsultationDate() == null || 
                        consultation.getConsultationDate().isBefore(startDate) || 
                        consultation.getConsultationDate().isAfter(endDate)) {
                        matches = false;
                    }
                }
                
                if (matches) {
                    filteredConsultations.add(consultation);
                }
            }
            
            int start = (int) pageable.getOffset();
            int end = Math.min(start + pageable.getPageSize(), filteredConsultations.size());
            List<Consultation> pageContent = filteredConsultations.subList(start, end);
            
            Page<Consultation> result = new org.springframework.data.domain.PageImpl<>(
                    pageContent, pageable, filteredConsultations.size());
            
            log.info("고급 상담 검색 완료: total={}, pageSize={}", 
                    filteredConsultations.size(), pageContent.size());
            
            return result;
            
        } catch (Exception e) {
            log.error("고급 상담 검색 실패: error={}", e.getMessage(), e);
            return Page.empty(pageable);
        }
    }
    
    @Override
    public List<Consultation> searchConsultationHistory(Long clientId, Map<String, Object> searchCriteria) {
        return findByClientId(clientId);
    }
    
    @Override
    public List<Consultation> searchConsultantHistory(Long consultantId, Map<String, Object> searchCriteria) {
        return findByConsultantId(consultantId);
    }
    
    
    @Override
    public void backupConsultationData(LocalDate startDate, LocalDate endDate) {
        log.info("상담 데이터 백업: startDate={}, endDate={}", startDate, endDate);
        
        try {
            List<Consultation> consultations = findByConsultationDateBetween(startDate, endDate);
            
            Map<String, Object> backupData = new HashMap<>();
            backupData.put("backupDate", LocalDateTime.now());
            backupData.put("startDate", startDate);
            backupData.put("endDate", endDate);
            backupData.put("consultationCount", consultations.size());
            backupData.put("consultations", consultations);
            
            String backupId = java.util.UUID.randomUUID().toString();
            
            try {
                String backupDir = System.getProperty("user.home") + "/mindgarden/backups";
                java.io.File backupDirFile = new java.io.File(backupDir);
                if (!backupDirFile.exists()) {
                    backupDirFile.mkdirs();
                }
                
                String backupFileName = "consultation_backup_" + backupId + "_" + 
                    java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".json";
                String backupFilePath = backupDir + "/" + backupFileName;
                
                com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
                objectMapper.writeValue(new java.io.File(backupFilePath), backupData);
                
                log.info("백업 파일 저장 완료: {}", backupFilePath);
                
            } catch (Exception e) {
                log.error("백업 파일 저장 실패: {}", e.getMessage(), e);
            }
            
            log.info("상담 데이터 백업 완료: startDate={}, endDate={}, count={}", 
                    startDate, endDate, consultations.size());
            
        } catch (Exception e) {
            log.error("상담 데이터 백업 실패: startDate={}, endDate={}, error={}", 
                    startDate, endDate, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_CONSULTATION_DATA_BACKUP_FAILED, e);
        }
    }
    
    @Override
    public void restoreConsultationData(String backupId) {
        log.info("상담 데이터 복원: backupId={}", backupId);
        
        try {
            String backupDir = System.getProperty("user.home") + "/mindgarden/backups";
            java.io.File backupDirFile = new java.io.File(backupDir);
            
            if (!backupDirFile.exists()) {
                throw new RuntimeException(String.format(
                        ConsultationServiceUserFacingMessages.MSG_BACKUP_DIRECTORY_NOT_EXISTS_FMT, backupDir));
            }
            
            java.io.File[] backupFiles = backupDirFile.listFiles((dir, name) -> name.contains(backupId));
            if (backupFiles == null || backupFiles.length == 0) {
                throw new RuntimeException(String.format(
                        ConsultationServiceUserFacingMessages.MSG_BACKUP_FILE_NOT_FOUND_FMT, backupId));
            }
            
            java.io.File backupFile = backupFiles[0];
            
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            @SuppressWarnings("unchecked")
            Map<String, Object> backupData = objectMapper.readValue(backupFile, Map.class);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> consultationMaps = (List<Map<String, Object>>) backupData.get("consultations");
            
            int restoredCount = 0;
            for (Map<String, Object> consultationMap : consultationMaps) {
                try {
                    Consultation consultation = new Consultation();
                    consultation.setId(null); // 새 ID 생성
                    consultation.setClientId((Long) consultationMap.get("clientId"));
                    consultation.setConsultantId((Long) consultationMap.get("consultantId"));
                    consultation.setStatus((String) consultationMap.get("status"));
                    consultation.setPriority((String) consultationMap.get("priority"));
                    consultation.setRiskLevel((String) consultationMap.get("riskLevel"));
                    consultation.setConsultationMethod((String) consultationMap.get("consultationMethod"));
                    consultation.setIsEmergency((Boolean) consultationMap.get("isEmergency"));
                    consultation.setIsFirstSession((Boolean) consultationMap.get("isFirstSession"));
                    consultation.setDurationMinutes((Integer) consultationMap.get("durationMinutes"));
                    consultation.setConsultantNotes((String) consultationMap.get("consultantNotes"));
                    consultation.setPreparationNotes((String) consultationMap.get("preparationNotes"));
                    consultation.setCreatedAt(LocalDateTime.now());
                    consultation.setUpdatedAt(LocalDateTime.now());
                    consultation.setVersion(1L);
                    consultation.setIsDeleted(false);
                    
                    save(consultation);
                    restoredCount++;
                    
                } catch (Exception e) {
                    log.warn("상담 복원 실패: {}", e.getMessage());
                }
            }
            
            log.info("상담 데이터 복원 완료: backupId={}, restoredCount={}", backupId, restoredCount);
            
            log.info("상담 데이터 복원 완료: backupId={}", backupId);
            
        } catch (Exception e) {
            log.error("상담 데이터 복원 실패: backupId={}, error={}", backupId, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_CONSULTATION_DATA_RESTORE_FAILED, e);
        }
    }
    
    @Override
    public void archiveConsultationData(LocalDate beforeDate) {
        log.info("상담 데이터 아카이브: beforeDate={}", beforeDate);
        
        try {
            List<Consultation> consultations = findAllActive();
            List<Consultation> archivedConsultations = new ArrayList<>();
            
            for (Consultation consultation : consultations) {
                if (consultation.getConsultationDate() != null && 
                    consultation.getConsultationDate().isBefore(beforeDate)) {
                    try {
                        String archiveDir = System.getProperty("user.home") + "/mindgarden/archives";
                        java.io.File archiveDirFile = new java.io.File(archiveDir);
                        if (!archiveDirFile.exists()) {
                            archiveDirFile.mkdirs();
                        }
                        
                        String archiveFileName = "consultation_archive_" + consultation.getId() + "_" + 
                            consultation.getConsultationDate().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd")) + ".json";
                        String archiveFilePath = archiveDir + "/" + archiveFileName;
                        
                        Map<String, Object> archiveData = new HashMap<>();
                        archiveData.put("consultationId", consultation.getId());
                        archiveData.put("clientId", consultation.getClientId());
                        archiveData.put("consultantId", consultation.getConsultantId());
                        archiveData.put("status", consultation.getStatus());
                        archiveData.put("priority", consultation.getPriority());
                        archiveData.put("riskLevel", consultation.getRiskLevel());
                        archiveData.put("consultationMethod", consultation.getConsultationMethod());
                        archiveData.put("isEmergency", consultation.getIsEmergency());
                        archiveData.put("isFirstSession", consultation.getIsFirstSession());
                        archiveData.put("durationMinutes", consultation.getDurationMinutes());
                        archiveData.put("consultantNotes", consultation.getConsultantNotes());
                        archiveData.put("preparationNotes", consultation.getPreparationNotes());
                        archiveData.put("archivedAt", LocalDateTime.now());
                        
                        com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
                        objectMapper.writeValue(new java.io.File(archiveFilePath), archiveData);
                        
                        log.info("상담 아카이브 저장 완료: consultationId={}, file={}", consultation.getId(), archiveFilePath);
                        
                    } catch (Exception e) {
                        log.error("상담 아카이브 저장 실패: consultationId={}, error={}", consultation.getId(), e.getMessage(), e);
                    }
                    archivedConsultations.add(consultation);
                }
            }
            
            log.info("상담 데이터 아카이브 완료: beforeDate={}, archivedCount={}", 
                    beforeDate, archivedConsultations.size());
            
        } catch (Exception e) {
            log.error("상담 데이터 아카이브 실패: beforeDate={}, error={}", 
                    beforeDate, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_CONSULTATION_DATA_ARCHIVE_FAILED, e);
        }
    }
    
    @Override
    public void cleanupConsultationData(LocalDate beforeDate) {
        log.info("상담 데이터 정리: beforeDate={}", beforeDate);
        
        try {
            List<Consultation> consultations = findAllActive();
            List<Consultation> cleanupConsultations = new ArrayList<>();
            
            for (Consultation consultation : consultations) {
                if (consultation.getConsultationDate() != null && 
                    consultation.getConsultationDate().isBefore(beforeDate)) {
                    consultation.setIsDeleted(true);
                    consultation.setDeletedAt(LocalDateTime.now());
                    consultation.setUpdatedAt(LocalDateTime.now());
                    consultation.setVersion(consultation.getVersion() + 1);
                    save(consultation);
                    cleanupConsultations.add(consultation);
                }
            }
            
            log.info("상담 데이터 정리 완료: beforeDate={}, cleanupCount={}", 
                    beforeDate, cleanupConsultations.size());
            
        } catch (Exception e) {
            log.error("상담 데이터 정리 실패: beforeDate={}, error={}", 
                    beforeDate, e.getMessage(), e);
            throw new RuntimeException(ConsultationServiceUserFacingMessages.MSG_CONSULTATION_DATA_CLEANUP_FAILED, e);
        }
    }
    
    
    @Override
    public long countConsultationsByStatus(String status) {
        return consultationRepository.countByStatus(status);
    }
    
    @Override
    public long countConsultationsByClient(Long clientId) {
        return consultationRepository.countByClientId(clientId);
    }
    
    @Override
    public long countConsultationsByConsultant(Long consultantId) {
        return consultationRepository.countByConsultantId(consultantId);
    }
    
    @Override
    public Optional<Consultation> findById(Long id) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("findById: 테넌트 컨텍스트 없음, 상담 id={} 조회 생략", id);
            return Optional.empty();
        }
        return consultationRepository.findByTenantIdAndId(tenantId, id);
    }
    
     /**
     * 상담 완료 시 스케줄 상태 동기화
     */
    private void syncScheduleStatus(Long consultationId) {
        try {
            log.info("🔄 스케줄 상태 동기화 시작: consultationId={}", consultationId);
            
            List<com.coresolution.consultation.entity.Schedule> schedules = 
                scheduleRepository.findByConsultationId(consultationId);
            
            for (com.coresolution.consultation.entity.Schedule schedule : schedules) {
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                if (!ScheduleStatus.COMPLETED.equals(schedule.getStatus())
                        && !scheduleService.isBeforeSessionStart(schedule)) {
                    // 패치 7.3: COMPLETED 전환 직전 멱등 회기 차감 (미결제 매핑이면 silent skip → 배치 잡 처리)
                    scheduleService.deductSessionAtCompletionIfNeeded(schedule);
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    schedule.setStatus(ScheduleStatus.COMPLETED);
                    schedule.setUpdatedAt(java.time.LocalDateTime.now());
                    scheduleRepository.save(schedule);
                    salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(schedule);
                    scheduleService.dispatchSessionLifecycleAfterCompletion(schedule);
                    log.info("✅ 스케줄 상태 업데이트 완료: scheduleId={}, status=COMPLETED", schedule.getId());
                }
            }
            
            log.info("✅ 스케줄 상태 동기화 완료: {}개 스케줄 처리", schedules.size());
            
        } catch (Exception e) {
            log.error("❌ 스케줄 상태 동기화 실패: consultationId={}, error={}", consultationId, e.getMessage(), e);
        }
    }
}
