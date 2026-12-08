package com.coresolution.consultation.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import com.coresolution.consultation.config.BatchNotificationProperties;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.constant.NotificationBatchThresholdCodes;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.SmsDispatchFlagKeys;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.NotificationBatchSendLog;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.ScheduleChangeNotificationPending;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.NotificationBatchSendLogRepository;
import com.coresolution.consultation.repository.ScheduleChangeNotificationPendingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserPrivacyConsentRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultantTitleResolver;
import com.coresolution.consultation.service.ScheduleMappingContextResolver;
import com.coresolution.consultation.service.SmsTemplateService;
import com.coresolution.consultation.util.ConsultantTitleFormatter;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.util.PhoneLogMasking;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import lombok.extern.slf4j.Slf4j;

/**
 * 알림 배치/이벤트 발송 트랙 A·B 디스패치 서비스 구현.
 *
 * <p>발송 로직은 기존 {@link NotificationDispatchHelper#dispatchAlimtalk} /
 * {@link NotificationDispatchHelper#dispatchSms} 를 그대로 호출한다. 본 서비스는
 * 오케스트레이션·변수 추출·SMS 폴백·멱등 로그만 담당하며, 운영 호출부
 * ({@code NotificationServiceImpl}, {@code KakaoAlimTalkServiceImpl}, {@code SmsAuthService}) 는
 * 변경하지 않는다.
 *
 * <p>발송 흐름:
 * <pre>
 * 1. 멱등 가드 (notification_batch_send_log UNIQUE 사전 조회 — D-2/D-1 리마인드는 (스케줄 + 시작 일시) 슬롯 단위)
 * 2. 대상 엔티티 + 수신자 로드 (User.name/phone 복호화)
 * 3. AlimtalkTemplateMappingResolver 로 codeValue → solapi templateId lookup
 * 4. 매핑이 있으면 알림톡 발송, 실패 시 SMS 폴백
 *    매핑이 없으면 알림톡 skip → SMS 폴백만 시도 (시드 추가 전까지 SMS-only 동작)
 * 5. 결과 INSERT/UPDATE (UNIQUE 충돌 = 멱등 skip)
 * </pre>
 *
 * @author MindGarden
 * @since 2026-05-23
 */
@Slf4j
@Service
public class BatchNotificationDispatchServiceImpl implements BatchNotificationDispatchService {

    private static final DateTimeFormatter DATE_FORMATTER =
        DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.KOREA);
    private static final DateTimeFormatter TIME_FORMATTER =
        DateTimeFormatter.ofPattern("HH:mm", Locale.KOREA);
    private static final DateTimeFormatter LAST_SESSION_DATE_FORMATTER =
        DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREA);

    private static final ObjectMapper THRESHOLD_JSON = new ObjectMapper();

    private final ScheduleRepository scheduleRepository;
    private final ConsultantClientMappingRepository mappingRepository;
    private final UserRepository userRepository;
    private final UserPrivacyConsentRepository userPrivacyConsentRepository;
    private final NotificationBatchSendLogRepository sendLogRepository;
    private final NotificationBatchSendLogger sendLogger;
    private final NotificationDispatchHelper dispatchHelper;
    private final AlimtalkTemplateMappingResolver templateMappingResolver;
    private final PersonalDataEncryptionUtil encryptionUtil;
    private final BatchNotificationProperties properties;
    private final TenantRepository tenantRepository;
    private final SmsTemplateService smsTemplateService;
    private final CommonCodeService commonCodeService;
    private final ConsultantTitleResolver consultantTitleResolver;
    private final Clock reservationSmsClock;
    private final ScheduleChangeNotificationPendingRepository scheduleChangeHistoryRepository;

    /**
     * 운영용 생성자 (예약 SMS 당일 가드용 KST 시계 + 일정 변경 이력).
     *
     * @param scheduleRepository              스케줄
     * @param mappingRepository               매핑
     * @param userRepository                  사용자
     * @param userPrivacyConsentRepository    동의
     * @param sendLogRepository               발송 로그
     * @param sendLogger                      발송 로거
     * @param dispatchHelper                  채널 발송
     * @param templateMappingResolver         알림톡 매핑
     * @param encryptionUtil                  복호화
     * @param properties                      배치 설정
     * @param tenantRepository                테넌트 (merchant legal businessLandline SSOT)
     * @param smsTemplateService              SMS 템플릿
     * @param commonCodeService               공통코드 (회기 라이프사이클 임계값)
     * @param consultantTitleResolver         상담사 직함(전문가 유형) 라벨 해석
     * @param scheduleChangeHistoryRepository 일정 변경 이력 (슬롯 미기록 발송 로그의 발송 당시 슬롯 추정)
     */
    @Autowired
    public BatchNotificationDispatchServiceImpl(
            ScheduleRepository scheduleRepository,
            ConsultantClientMappingRepository mappingRepository,
            UserRepository userRepository,
            UserPrivacyConsentRepository userPrivacyConsentRepository,
            NotificationBatchSendLogRepository sendLogRepository,
            NotificationBatchSendLogger sendLogger,
            NotificationDispatchHelper dispatchHelper,
            AlimtalkTemplateMappingResolver templateMappingResolver,
            PersonalDataEncryptionUtil encryptionUtil,
            BatchNotificationProperties properties,
            TenantRepository tenantRepository,
            SmsTemplateService smsTemplateService,
            CommonCodeService commonCodeService,
            ConsultantTitleResolver consultantTitleResolver,
            ScheduleChangeNotificationPendingRepository scheduleChangeHistoryRepository) {
        this(
                scheduleRepository,
                mappingRepository,
                userRepository,
                userPrivacyConsentRepository,
                sendLogRepository,
                sendLogger,
                dispatchHelper,
                templateMappingResolver,
                encryptionUtil,
                properties,
                tenantRepository,
                smsTemplateService,
                commonCodeService,
                consultantTitleResolver,
                Clock.system(ReservationSmsBusinessHours.ZONE_SEOUL),
                scheduleChangeHistoryRepository);
    }

    /**
     * 일정 변경 이력 없이 생성 (슬롯 미기록 발송 로그는 일정 수정 시각으로만 판정).
     *
     * @param scheduleRepository           스케줄
     * @param mappingRepository            매핑
     * @param userRepository               사용자
     * @param userPrivacyConsentRepository 동의
     * @param sendLogRepository            발송 로그
     * @param sendLogger                   발송 로거
     * @param dispatchHelper               채널 발송
     * @param templateMappingResolver      알림톡 매핑
     * @param encryptionUtil               복호화
     * @param properties                   배치 설정
     * @param tenantRepository             테넌트 (merchant legal businessLandline SSOT)
     * @param smsTemplateService           SMS 템플릿
     * @param commonCodeService            공통코드 (회기 라이프사이클 임계값)
     */
    public BatchNotificationDispatchServiceImpl(
            ScheduleRepository scheduleRepository,
            ConsultantClientMappingRepository mappingRepository,
            UserRepository userRepository,
            UserPrivacyConsentRepository userPrivacyConsentRepository,
            NotificationBatchSendLogRepository sendLogRepository,
            NotificationBatchSendLogger sendLogger,
            NotificationDispatchHelper dispatchHelper,
            AlimtalkTemplateMappingResolver templateMappingResolver,
            PersonalDataEncryptionUtil encryptionUtil,
            BatchNotificationProperties properties,
            TenantRepository tenantRepository,
            SmsTemplateService smsTemplateService,
            CommonCodeService commonCodeService) {
        this(
                scheduleRepository,
                mappingRepository,
                userRepository,
                userPrivacyConsentRepository,
                sendLogRepository,
                sendLogger,
                dispatchHelper,
                templateMappingResolver,
                encryptionUtil,
                properties,
                tenantRepository,
                smsTemplateService,
                commonCodeService,
                /* consultantTitleResolver */ null,
                Clock.system(ReservationSmsBusinessHours.ZONE_SEOUL),
                /* scheduleChangeHistoryRepository */ null);
    }

    /**
     * 테스트용 시계 주입 생성자.
     *
     * @param reservationSmsClock 당일 윈도우 판정용 시계
     */
    BatchNotificationDispatchServiceImpl(
            ScheduleRepository scheduleRepository,
            ConsultantClientMappingRepository mappingRepository,
            UserRepository userRepository,
            UserPrivacyConsentRepository userPrivacyConsentRepository,
            NotificationBatchSendLogRepository sendLogRepository,
            NotificationBatchSendLogger sendLogger,
            NotificationDispatchHelper dispatchHelper,
            AlimtalkTemplateMappingResolver templateMappingResolver,
            PersonalDataEncryptionUtil encryptionUtil,
            BatchNotificationProperties properties,
            TenantRepository tenantRepository,
            SmsTemplateService smsTemplateService,
            CommonCodeService commonCodeService,
            Clock reservationSmsClock) {
        this(
                scheduleRepository,
                mappingRepository,
                userRepository,
                userPrivacyConsentRepository,
                sendLogRepository,
                sendLogger,
                dispatchHelper,
                templateMappingResolver,
                encryptionUtil,
                properties,
                tenantRepository,
                smsTemplateService,
                commonCodeService,
                /* consultantTitleResolver */ null,
                reservationSmsClock,
                /* scheduleChangeHistoryRepository */ null);
    }

    /**
     * 테스트용 시계 + 일정 변경 이력 주입 생성자.
     *
     * @param reservationSmsClock             당일 윈도우 판정용 시계
     * @param scheduleChangeHistoryRepository 일정 변경 이력 ({@code null} 이면 이력 추정 생략)
     */
    BatchNotificationDispatchServiceImpl(
            ScheduleRepository scheduleRepository,
            ConsultantClientMappingRepository mappingRepository,
            UserRepository userRepository,
            UserPrivacyConsentRepository userPrivacyConsentRepository,
            NotificationBatchSendLogRepository sendLogRepository,
            NotificationBatchSendLogger sendLogger,
            NotificationDispatchHelper dispatchHelper,
            AlimtalkTemplateMappingResolver templateMappingResolver,
            PersonalDataEncryptionUtil encryptionUtil,
            BatchNotificationProperties properties,
            TenantRepository tenantRepository,
            SmsTemplateService smsTemplateService,
            CommonCodeService commonCodeService,
            Clock reservationSmsClock,
            ScheduleChangeNotificationPendingRepository scheduleChangeHistoryRepository) {
        this(
                scheduleRepository,
                mappingRepository,
                userRepository,
                userPrivacyConsentRepository,
                sendLogRepository,
                sendLogger,
                dispatchHelper,
                templateMappingResolver,
                encryptionUtil,
                properties,
                tenantRepository,
                smsTemplateService,
                commonCodeService,
                /* consultantTitleResolver */ null,
                reservationSmsClock,
                scheduleChangeHistoryRepository);
    }

    /**
     * 전체 의존성 주입 생성자.
     *
     * @param consultantTitleResolver         상담사 직함 해석 ({@code null} 이면 직함 생략)
     * @param reservationSmsClock             당일 윈도우 판정용 시계
     * @param scheduleChangeHistoryRepository 일정 변경 이력 ({@code null} 이면 이력 추정 생략)
     */
    BatchNotificationDispatchServiceImpl(
            ScheduleRepository scheduleRepository,
            ConsultantClientMappingRepository mappingRepository,
            UserRepository userRepository,
            UserPrivacyConsentRepository userPrivacyConsentRepository,
            NotificationBatchSendLogRepository sendLogRepository,
            NotificationBatchSendLogger sendLogger,
            NotificationDispatchHelper dispatchHelper,
            AlimtalkTemplateMappingResolver templateMappingResolver,
            PersonalDataEncryptionUtil encryptionUtil,
            BatchNotificationProperties properties,
            TenantRepository tenantRepository,
            SmsTemplateService smsTemplateService,
            CommonCodeService commonCodeService,
            ConsultantTitleResolver consultantTitleResolver,
            Clock reservationSmsClock,
            ScheduleChangeNotificationPendingRepository scheduleChangeHistoryRepository) {
        this.scheduleRepository = scheduleRepository;
        this.mappingRepository = mappingRepository;
        this.userRepository = userRepository;
        this.userPrivacyConsentRepository = userPrivacyConsentRepository;
        this.sendLogRepository = sendLogRepository;
        this.sendLogger = sendLogger;
        this.dispatchHelper = dispatchHelper;
        this.templateMappingResolver = templateMappingResolver;
        this.encryptionUtil = encryptionUtil;
        this.properties = properties;
        this.tenantRepository = tenantRepository;
        this.smsTemplateService = smsTemplateService;
        this.commonCodeService = commonCodeService;
        this.consultantTitleResolver = consultantTitleResolver;
        this.reservationSmsClock = reservationSmsClock;
        this.scheduleChangeHistoryRepository = scheduleChangeHistoryRepository;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DispatchOutcome dispatchReservationReminderD2(Long scheduleId) {
        return dispatchScheduleBased(scheduleId,
            BatchNotificationTemplateCodes.RESERVATION_REMINDER_D2, true);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DispatchOutcome dispatchReservationImmediateSingle(Long scheduleId) {
        return dispatchScheduleBased(scheduleId,
            BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_SINGLE, false);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DispatchOutcome dispatchReservationImmediateLate(Long scheduleId) {
        return dispatchScheduleBased(scheduleId,
            BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_LATE, false);
    }

    /**
     * 회기 종료 예고 발송 (COMPLETED afterCommit 에서 호출).
     *
     * <p>발송 직전 DB 에서 완료 일정 수를 재조회해 실측 잔여
     * ({@code totalSessions - COMPLETED}) 가 공통코드 임계값과 일치할 때만 발송한다.
     * {@code mapping.remainingSessions} 는 예약 시점 차감값이므로 판단·문구에 사용하지 않는다.
     *
     * @param mappingId 매핑 ID
     * @return 발송 결과 (조건 불일치 시 SKIPPED_VALIDATION)
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DispatchOutcome dispatchSessionEndingSoon(Long mappingId) {
        final String templateCode = BatchNotificationTemplateCodes.SESSION_ENDING_SOON;
        String tenantId = resolveTenantId();
        if (tenantId == null) {
            return skipSessionLifecycle(templateCode, null, mappingId, null, null,
                BatchNotificationTemplateCodes.ERROR_CODE_TENANT_CONTEXT_MISSING);
        }

        ConsultantClientMapping mapping = mappingRepository
            .findByTenantIdAndId(tenantId, mappingId).orElse(null);
        if (mapping == null || mapping.getConsultant() == null || mapping.getClient() == null) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, null, null,
                BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND);
        }

        Integer total = mapping.getTotalSessions();
        long completed = countCompletedSchedules(tenantId, mappingId);
        Optional<Integer> endingSoonRemaining = readThreshold(
            NotificationBatchThresholdCodes.ENDING_SOON_REMAINING);
        Optional<Integer> endingSoonMinTotal = readThreshold(
            NotificationBatchThresholdCodes.ENDING_SOON_MIN_TOTAL);
        if (endingSoonRemaining.isEmpty() || endingSoonMinTotal.isEmpty()) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, total, completed,
                BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_CODE_MISSING);
        }
        if (total == null || total < endingSoonMinTotal.get()) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, total, completed,
                BatchNotificationTemplateCodes.ERROR_CODE_TOTAL_BELOW_MIN);
        }
        int actualRemaining = resolveActualRemaining(total, completed);
        if (actualRemaining != endingSoonRemaining.get()) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, total, completed,
                BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        }

        User client = mapping.getClient();
        User consultant = mapping.getConsultant();
        String decryptedPhone = decryptSafely(client.getPhone());
        if (decryptedPhone == null || decryptedPhone.isBlank()) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_RECIPIENT_PHONE_MISSING,
                "client phone missing: clientId=" + client.getId());
        }

        Map<String, String> params = baseClientConsultantParams(client, consultant);
        params.put(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS,
            String.valueOf(actualRemaining));

        return dispatchInternal(tenantId,
            templateCode,
            BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING,
            mappingId, client.getId(), decryptedPhone, params,
            buildSmsBodySessionEndingSoon(params));
    }

    /**
     * 회기 갱신 유도 발송 (COMPLETED afterCommit 에서 호출).
     *
     * <p>ENDING_SOON 과 동일하게 발송 직전 실측 잔여로 임계값을 판정한 뒤,
     * 기존 cutoff·마케팅 동의 가드를 적용한다.
     *
     * @param mappingId 매핑 ID
     * @return 발송 결과 (조건 불일치 시 SKIPPED_VALIDATION)
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DispatchOutcome dispatchSessionRenewPrompt(Long mappingId) {
        final String templateCode = BatchNotificationTemplateCodes.SESSION_RENEW_PROMPT;
        String tenantId = resolveTenantId();
        if (tenantId == null) {
            return skipSessionLifecycle(templateCode, null, mappingId, null, null,
                BatchNotificationTemplateCodes.ERROR_CODE_TENANT_CONTEXT_MISSING);
        }

        ConsultantClientMapping mapping = mappingRepository
            .findByTenantIdAndId(tenantId, mappingId).orElse(null);
        if (mapping == null || mapping.getConsultant() == null || mapping.getClient() == null) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, null, null,
                BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND);
        }

        Integer total = mapping.getTotalSessions();
        long completed = countCompletedSchedules(tenantId, mappingId);
        Optional<Integer> renewRemaining = readThreshold(
            NotificationBatchThresholdCodes.RENEW_PROMPT_REMAINING);
        if (renewRemaining.isEmpty()) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, total, completed,
                BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_CODE_MISSING);
        }
        if (total == null || total <= BatchNotificationTemplateCodes.SINGLE_SESSION_PACKAGE_TOTAL) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, total, completed,
                BatchNotificationTemplateCodes.ERROR_CODE_TOTAL_BELOW_MIN);
        }
        int actualRemaining = resolveActualRemaining(total, completed);
        if (actualRemaining != renewRemaining.get()) {
            return skipSessionLifecycle(templateCode, tenantId, mappingId, total, completed,
                BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        }

        // 첫 실행 cutoff 가드 — 마지막 회기 종료(endDate) 이전이면 skip.
        LocalDateTime cutoffStart = properties.getSessionRenewDeployCutoff().atStartOfDay();
        if (mapping.getEndDate() == null || mapping.getEndDate().isBefore(cutoffStart)) {
            log.info("SESSION_RENEW_PROMPT skip (cutoff): mappingId={}, endDate={}, cutoff={}",
                mappingId, mapping.getEndDate(), cutoffStart);
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_DEPLOY_CUTOFF_BEFORE,
                "mapping.endDate before deploy cutoff: " + mapping.getEndDate());
        }

        User client = mapping.getClient();
        User consultant = mapping.getConsultant();

        // 마케팅 동의 가드 — UserPrivacyConsent.marketingConsent 최신값 lookup.
        if (!hasMarketingConsent(tenantId, client.getId())) {
            log.info("SESSION_RENEW_PROMPT skip (marketing consent false): mappingId={}, clientId={}",
                mappingId, client.getId());
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_MARKETING_CONSENT_REQUIRED,
                "client marketing consent missing");
        }

        String decryptedPhone = decryptSafely(client.getPhone());
        if (decryptedPhone == null || decryptedPhone.isBlank()) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_RECIPIENT_PHONE_MISSING,
                "client phone missing: clientId=" + client.getId());
        }

        Map<String, String> params = baseClientConsultantParams(client, consultant);
        params.put(BatchNotificationTemplateCodes.VAR_LAST_SESSION_DATE,
            LAST_SESSION_DATE_FORMATTER.format(mapping.getEndDate().toLocalDate()));

        return dispatchInternal(tenantId,
            templateCode,
            BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING,
            mappingId, client.getId(), decryptedPhone, params,
            buildSmsBodySessionRenew(params));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DispatchOutcome dispatchClientWelcomeFirst(Long mappingId) {
        String tenantId = resolveTenantId();
        if (tenantId == null) {
            return validationFailure("TENANT_CONTEXT_MISSING", "tenant context missing");
        }

        ConsultantClientMapping mapping = mappingRepository
            .findByTenantIdAndId(tenantId, mappingId).orElse(null);
        if (mapping == null || mapping.getConsultant() == null || mapping.getClient() == null) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND,
                "mapping not found: id=" + mappingId);
        }

        User client = mapping.getClient();
        User consultant = mapping.getConsultant();

        // 환영 안내는 해당 내담자의 테넌트 내 첫 매핑에서만 발송한다(추가·재등록 매핑 제외).
        Long firstMappingId = mappingRepository
            .findFirstMappingIdByTenantIdAndClientId(tenantId, client.getId());
        if (firstMappingId == null || !firstMappingId.equals(mappingId)) {
            return skipWithReason(BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST, tenantId, mappingId,
                BatchNotificationTemplateCodes.ERROR_CODE_NOT_FIRST_MAPPING);
        }

        String decryptedPhone = decryptSafely(client.getPhone());
        if (decryptedPhone == null || decryptedPhone.isBlank()) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_RECIPIENT_PHONE_MISSING,
                "client phone missing: clientId=" + client.getId());
        }

        Map<String, String> params = baseClientConsultantParams(client, consultant);
        String landline = tenantRepository.findByTenantIdAndIsDeletedFalse(tenantId)
            .map(Tenant::getBusinessLandline)
            .orElse("");
        params.put(BatchNotificationTemplateCodes.VAR_CONTACT_PHONE,
            orFallback(landline, BatchNotificationTemplateCodes.FALLBACK_CONTACT_PHONE));

        // 첫 일정 일자·시각이 없으면 템플릿 본문과 무관하게 환영 발송을 하지 않는다.
        scheduleRepository
            .findFirstByTenantIdAndMappingIdAndIsDeletedFalseOrderByDateAscStartTimeAsc(tenantId, mappingId)
            .ifPresent(firstSchedule -> {
                if (firstSchedule.getDate() != null) {
                    params.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_DATE,
                        DATE_FORMATTER.format(firstSchedule.getDate()));
                }
                if (firstSchedule.getStartTime() != null) {
                    params.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_TIME,
                        TIME_FORMATTER.format(firstSchedule.getStartTime()));
                }
            });

        String scheduleDate = params.get(BatchNotificationTemplateCodes.VAR_SCHEDULE_DATE);
        String scheduleTime = params.get(BatchNotificationTemplateCodes.VAR_SCHEDULE_TIME);
        if (scheduleDate == null || scheduleDate.isBlank()
                || scheduleTime == null || scheduleTime.isBlank()) {
            return skipWithReason(BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST, tenantId, mappingId,
                BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_DATETIME_MISSING);
        }

        return dispatchInternal(tenantId,
            BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST,
            /* idempotencyTemplateCodes */ null,
            BatchNotificationTemplateCodes.TARGET_TYPE_USER,
            client.getId(), client.getId(), decryptedPhone, params,
            buildSmsBodyClientWelcome(params));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DispatchOutcome dispatchInitialGuide(Long scheduleId) {
        String tenantId = resolveTenantId();
        if (tenantId == null) {
            return validationFailure("TENANT_CONTEXT_MISSING", "tenant context missing");
        }

        Schedule schedule = scheduleRepository
            .findByTenantIdAndId(tenantId, scheduleId).orElse(null);
        if (schedule == null || schedule.getClientId() == null || schedule.getConsultantId() == null) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND,
                "schedule not found or missing client/consultant: id=" + scheduleId);
        }

        if (schedule.getDate() == null || schedule.getStartTime() == null) {
            return skipWithReason(BatchNotificationTemplateCodes.INITIAL_GUIDE_OFFLINE, tenantId, scheduleId,
                BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_DATETIME_MISSING);
        }
        // 입금 확정 등으로 뒤늦게 BOOKED 가 된 과거 일정에는 첫 상담 안내를 보내지 않는다.
        if (isScheduleSlotStarted(schedule)) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_SLOT_PAST,
                "schedule slot already started: id=" + scheduleId
                    + ", date=" + schedule.getDate() + ", startTime=" + schedule.getStartTime());
        }

        // 첫 상담 여부 — 해당 client 의 누적 스케줄 카운트(현재 본인 포함) 가 정확히 1 인 경우만 발송.
        // 멱등성과 별도로 우선 가드한다(두 번째 이상 예약은 멱등 키와 무관하게 SKIPPED_VALIDATION).
        long totalSchedules = scheduleRepository.countByClientId(tenantId, schedule.getClientId());
        if (totalSchedules != 1L) {
            log.info("INITIAL_GUIDE skip (not first schedule): scheduleId={}, clientId={}, total={}",
                scheduleId, schedule.getClientId(), totalSchedules);
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_NOT_FIRST_SCHEDULE,
                "client total schedule count = " + totalSchedules);
        }

        User client = userRepository
            .findByTenantIdAndIdIgnoringDeleted(tenantId, schedule.getClientId())
            .orElse(null);
        User consultant = userRepository
            .findByTenantIdAndIdIgnoringDeleted(tenantId, schedule.getConsultantId())
            .orElse(null);
        if (client == null || consultant == null) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND,
                "client or consultant not found for schedule id=" + scheduleId);
        }

        String decryptedPhone = decryptSafely(client.getPhone());
        if (decryptedPhone == null || decryptedPhone.isBlank()) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_RECIPIENT_PHONE_MISSING,
                "client phone missing: clientId=" + client.getId());
        }

        boolean isOnline = isOnlineConsultation(schedule);
        String templateCode = isOnline
            ? BatchNotificationTemplateCodes.INITIAL_GUIDE_ONLINE
            : BatchNotificationTemplateCodes.INITIAL_GUIDE_OFFLINE;

        Map<String, String> params = baseClientConsultantParams(client, consultant);
        params.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_DATE,
            DATE_FORMATTER.format(schedule.getDate()));
        params.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_TIME,
            TIME_FORMATTER.format(schedule.getStartTime()));
        if (isOnline) {
            String onlineLink = orFallback(schedule.getConsultationLocation(), "");
            if (onlineLink.isBlank()) {
                log.warn("INITIAL_GUIDE_ONLINE — onlineLink 누락 (consultation_location empty): scheduleId={}",
                    scheduleId);
            }
            params.put(BatchNotificationTemplateCodes.VAR_ONLINE_LINK, onlineLink);
        } else {
            params.put(BatchNotificationTemplateCodes.VAR_BRANCH_ADDRESS,
                resolveBranchAddress(consultant, schedule));
        }

        String smsBody = isOnline
            ? buildSmsBodyInitialGuideOnline(params)
            : buildSmsBodyInitialGuideOffline(params);

        return dispatchInternal(tenantId, templateCode,
            BatchNotificationTemplateCodes.INITIAL_GUIDE_CODES,
            BatchNotificationTemplateCodes.TARGET_TYPE_USER,
            client.getId(), client.getId(), decryptedPhone, params, smsBody);
    }

    /**
     * Schedule 기반 3종 템플릿 (D-2 / IMMEDIATE_SINGLE / IMMEDIATE_LATE) 공통 발송 흐름.
     *
     * <p>종목 {@code dispatch_enabled} 가 OFF 이면 스케줄 조회·멱등 로그·채널 호출 없이
     * {@link DispatchOutcome.Status#SKIPPED_VALIDATION} 을 반환한다.
     * 플래그가 ON 인데 시드 본문이 비어 있으면 기존대로 {@code FAILED} + {@code TEMPLATE_NOT_MAPPED} 를 남긴다.
     *
     * @param scheduleId           {@code schedules.id}
     * @param templateCode         5종 중 1
     * @param includeRemainingSessions {@code true} — D-2 만 잔여 회기 변수 포함
     * @return 발송 결과
     */
    private DispatchOutcome dispatchScheduleBased(Long scheduleId, String templateCode,
            boolean includeRemainingSessions) {
        String tenantId = resolveTenantId();
        if (tenantId == null) {
            return validationFailure("TENANT_CONTEXT_MISSING", "tenant context missing");
        }
        if (!smsTemplateService.isAutoDispatchEnabledFor(templateCode, tenantId)) {
            String reason = smsTemplateService.isGlobalAutoDispatchEnabled()
                ? "template_off"
                : "global_off";
            log.info("[SMS_GATE] templateKey={} tenant={} skip reason={}",
                templateCode, tenantId, reason);
            return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_VALIDATION,
                null, false, SmsDispatchFlagKeys.EXTRA_KEY_DISPATCH_ENABLED, reason, null);
        }

        Schedule schedule = scheduleRepository
            .findByTenantIdAndId(tenantId, scheduleId).orElse(null);
        if (schedule == null || schedule.getClientId() == null || schedule.getConsultantId() == null) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND,
                "schedule not found or missing client/consultant: id=" + scheduleId);
        }
        // 예약 SMS allowlist — BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT 만 통과.
        // COMPLETED·CANCELLED·IN_PROGRESS 등 비허용 상태는 레이스·직접 호출에서도 차단.
        ScheduleStatus scheduleStatus = schedule.getStatus();
        if (scheduleStatus == null || !scheduleStatus.isReservationReminderSmsEligible()) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND,
                "schedule status not eligible for reservation SMS: id=" + scheduleId
                    + ", status=" + scheduleStatus);
        }
        // D-2/D-1 리마인드는 시작 일시가 이미 지난 일정(과거로 이동 포함)에 발송하지 않는다.
        boolean slotScopedReminder = BatchNotificationTemplateCodes.isSlotScopedReminder(templateCode);
        if (slotScopedReminder && isScheduleSlotStarted(schedule)) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_SLOT_PAST,
                "schedule slot already started: id=" + scheduleId
                    + ", date=" + schedule.getDate() + ", startTime=" + schedule.getStartTime());
        }

        User client = userRepository
            .findByTenantIdAndIdIgnoringDeleted(tenantId, schedule.getClientId())
            .orElse(null);
        User consultant = userRepository
            .findByTenantIdAndIdIgnoringDeleted(tenantId, schedule.getConsultantId())
            .orElse(null);
        if (client == null || consultant == null) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND,
                "client or consultant not found for schedule id=" + scheduleId);
        }

        String decryptedPhone = decryptSafely(client.getPhone());
        if (decryptedPhone == null || decryptedPhone.isBlank()) {
            return validationFailure(BatchNotificationTemplateCodes.ERROR_CODE_RECIPIENT_PHONE_MISSING,
                "client phone missing: clientId=" + client.getId());
        }

        Map<String, String> params = baseClientConsultantParams(client, consultant);
        params.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_DATE,
            DATE_FORMATTER.format(schedule.getDate()));
        params.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_TIME,
            TIME_FORMATTER.format(schedule.getStartTime()));
        if (includeRemainingSessions) {
            int remaining = resolveRemainingSessionsForSchedule(tenantId, schedule);
            params.put(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS,
                String.valueOf(Math.max(0, remaining)));
        }

        String smsBody = buildSmsBodyForReservation(templateCode, params);

        // 당일(Asia/Seoul) 교차 템플릿 1통 가드 — SINGLE/LATE/D2 중 이미 발송된 건이 있으면 skip.
        // 템플릿별 lifetime UNIQUE 와 별개로, 지연 즉시문자 + D-n 09:00 배치 충돌을 막는다.
        // 슬롯 리마인드(D-2/D-1)는 일정 일시가 바뀐 뒤의 발송만 센다 — 바뀌기 전 슬롯 안내는 무시.
        LocalDateTime dayStart = ReservationSmsBusinessHours.startOfToday(reservationSmsClock);
        LocalDateTime dayEnd = ReservationSmsBusinessHours.startOfTomorrow(reservationSmsClock);
        LocalDateTime guardFrom = slotScopedReminder
            ? sameDayGuardStartForCurrentSlot(dayStart, schedule.getSlotChangedAt())
            : dayStart;
        if (sendLogRepository.existsByIdempotencyKeyAnyTemplateAndSentAtRange(
                tenantId,
                BatchNotificationTemplateCodes.RESERVATION_SCHEDULE_SMS_CODES,
                BatchNotificationTemplateCodes.TARGET_TYPE_SCHEDULE,
                scheduleId,
                client.getId(),
                guardFrom,
                dayEnd)) {
            log.info(
                    "예약 SMS 당일 1통 skip: tenantId={}, templateCode={}, scheduleId={}, recipientUserId={}, dayStart={}",
                    tenantId, templateCode, scheduleId, client.getId(), dayStart);
            return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_DUPLICATE,
                    null, false, null, null, null);
        }

        if (slotScopedReminder) {
            return dispatchInternal(tenantId, templateCode, /* idempotencyTemplateCodes */ null,
                BatchNotificationTemplateCodes.TARGET_TYPE_SCHEDULE,
                scheduleId, client.getId(), resolveReminderSlot(schedule),
                decryptedPhone, params, smsBody);
        }
        return dispatchInternal(tenantId, templateCode,
            BatchNotificationTemplateCodes.TARGET_TYPE_SCHEDULE,
            scheduleId, client.getId(), decryptedPhone, params, smsBody);
    }

    /**
     * 당일 1통 가드 시작 시각 — 오늘 일시가 바뀌었으면 그 시각부터(이전 슬롯 안내는 새 슬롯을 막지 않음).
     *
     * @param dayStart      오늘 00:00 (Asia/Seoul)
     * @param slotChangedAt 일정 일시 마지막 변경 시각 ({@code null} 이면 추적 전)
     * @return 가드 조회 시작 시각 (inclusive)
     */
    static LocalDateTime sameDayGuardStartForCurrentSlot(LocalDateTime dayStart, LocalDateTime slotChangedAt) {
        if (slotChangedAt == null || !slotChangedAt.isAfter(dayStart)) {
            return dayStart;
        }
        return slotChangedAt;
    }

    /**
     * 일정 시작 일시가 현재(Asia/Seoul) 이전·동일인지.
     *
     * @param schedule 일정
     * @return 이미 시작(또는 과거)이면 {@code true}. 일자가 없으면 판정하지 않고 {@code false}
     */
    private boolean isScheduleSlotStarted(Schedule schedule) {
        if (schedule.getDate() == null) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(reservationSmsClock);
        if (schedule.getStartTime() == null) {
            return schedule.getDate().isBefore(now.toLocalDate());
        }
        return !LocalDateTime.of(schedule.getDate(), schedule.getStartTime()).isAfter(now);
    }

    /**
     * 예약 리마인드 슬롯 멱등 키 + 슬롯 미기록(기존) 행 매칭 구간.
     *
     * <p>D-2/D-1 리마인드(배치·등록 즉시 공통)는 상담일 기준 {@code D-N ~ D-0} 일자에만 발송되므로,
     * 슬롯 미기록 행은 그 구간 안에 발송된 경우에만 현재 슬롯 발송분으로 간주한다.
     *
     * @param schedule 일정 (date 필수)
     * @return 슬롯 정보
     */
    private ReminderSlot resolveReminderSlot(Schedule schedule) {
        LocalDate slotDate = schedule.getDate();
        return new ReminderSlot(
            BatchNotificationTemplateCodes.buildReminderSlotKey(slotDate, schedule.getStartTime()),
            slotDate.minusDays(properties.getReservationReminderDaysAhead()).atStartOfDay(),
            slotDate.plusDays(1).atStartOfDay(),
            schedule.getUpdatedAt(),
            schedule.getSlotChangedAt());
    }

    /**
     * 예약 리마인드 슬롯 멱등 정보.
     *
     * @param key               {@code target_slot_key}
     * @param legacySentAtFrom  슬롯 미기록 행 매칭 구간 시작 inclusive
     * @param legacySentAtTo    슬롯 미기록 행 매칭 구간 끝 exclusive
     * @param scheduleUpdatedAt 일정 최종 수정 시각 (슬롯 미기록 행 판정 최종 폴백)
     * @param slotChangedAt     일정 일시 마지막 변경 시각 상한 ({@code null} 이면 추적 전)
     */
    private record ReminderSlot(String key, LocalDateTime legacySentAtFrom, LocalDateTime legacySentAtTo,
            LocalDateTime scheduleUpdatedAt, LocalDateTime slotChangedAt) {
    }

    /**
     * 슬롯 멱등 판정 결과.
     *
     * @param blockingLogId 중복으로 차단한 로그 PK ({@code null} 이면 발송 진행)
     * @param attemptKey    이번 시도에 기록할 {@code target_slot_key}
     */
    private record SlotAttemptDecision(Long blockingLogId, String attemptKey) {

        boolean blocked() {
            return attemptKey == null;
        }
    }

    /**
     * 예약 리마인드 슬롯 멱등 판정 — 성공·진행 중 행만 차단, 실패 행은 슬롯당 최대 시도 횟수까지 재시도.
     *
     * <ul>
     *   <li>현재 슬롯 키 행·재시도 행({@code {key}#n})·현재 슬롯으로 판정된 슬롯 미기록 행을 모은다.</li>
     *   <li>성공({@code success=true}) 또는 결과 미반영({@code channel_used=PENDING}) 행이 있으면 차단.</li>
     *   <li>실패 행 수가 {@code reservationReminderMaxAttemptsPerSlot} 이상이면 차단(무한 재시도 방지).</li>
     *   <li>그 외 최초 시도는 {@code key}, 재시도는 {@code key#n} 으로 새 행을 기록(기존 행 무수정).</li>
     * </ul>
     */
    private SlotAttemptDecision decideReminderSlotAttempt(String tenantId, String templateCode,
            String targetType, Long targetId, Long recipientUserId, ReminderSlot reminderSlot) {
        List<NotificationBatchSendLog> slotLogs = sendLogRepository.findSlotScopedReminderLogs(
            tenantId, templateCode, targetType, targetId, recipientUserId,
            reminderSlot.key(),
            BatchNotificationTemplateCodes.TARGET_SLOT_KEY_NONE,
            reminderSlot.legacySentAtFrom(),
            reminderSlot.legacySentAtTo());
        List<NotificationBatchSendLog> retryLogs = sendLogRepository.findSlotScopedReminderRetryLogs(
            tenantId, templateCode, targetType, targetId, recipientUserId,
            reminderSlot.key() + BatchNotificationTemplateCodes.TARGET_SLOT_KEY_RETRY_SEPARATOR);

        List<NotificationBatchSendLog> attempts = new ArrayList<>();
        boolean firstAttemptRecorded = false;
        for (NotificationBatchSendLog slotLog : nullSafe(slotLogs)) {
            if (BatchNotificationTemplateCodes.TARGET_SLOT_KEY_NONE.equals(slotLog.getTargetSlotKey())) {
                if (isLegacyLogForCurrentSlot(tenantId, targetId, slotLog, reminderSlot)) {
                    attempts.add(slotLog);
                }
                continue;
            }
            firstAttemptRecorded = true;
            attempts.add(slotLog);
        }
        List<NotificationBatchSendLog> retries = nullSafe(retryLogs);
        attempts.addAll(retries);

        int failedAttempts = 0;
        Long latestFailedLogId = null;
        for (NotificationBatchSendLog attempt : attempts) {
            if (Boolean.TRUE.equals(attempt.getSuccess())
                    || BatchNotificationTemplateCodes.CHANNEL_PENDING.equals(attempt.getChannelUsed())) {
                return new SlotAttemptDecision(attempt.getId(), null);
            }
            failedAttempts++;
            if (latestFailedLogId == null) {
                latestFailedLogId = attempt.getId();
            }
        }
        if (failedAttempts >= properties.getReservationReminderMaxAttemptsPerSlot()) {
            log.info("슬롯 재시도 한도 도달 skip: tenantId={}, templateCode={}, targetId={}, recipientUserId={}, "
                    + "targetSlotKey={}, failedAttempts={}",
                tenantId, templateCode, targetId, recipientUserId, reminderSlot.key(), failedAttempts);
            return new SlotAttemptDecision(latestFailedLogId, null);
        }
        String attemptKey = firstAttemptRecorded
            ? BatchNotificationTemplateCodes.buildReminderSlotRetryKey(reminderSlot.key(), retries.size() + 2)
            : reminderSlot.key();
        return new SlotAttemptDecision(null, attemptKey);
    }

    /**
     * 슬롯 미기록(V20260930_001 이전) 행이 현재 슬롯 발송분인지 판정한다. 기존 행은 읽기만 한다.
     *
     * <p>일시(일자·시작 시각)가 실제로 바뀐 경우에만 새 슬롯으로 본다. 메모·상태 등 일시 외 수정은 변경이 아니다.
     *
     * <ol>
     *   <li>발송 이후 첫 일정 변경 이력이 있으면 그 변경 전 일시가 발송 당시 슬롯 → 현재 슬롯과 비교
     *       (다른 시각으로 옮겼다가 원래 시각으로 되돌리면 같은 슬롯 → 재발송 없음).</li>
     *   <li>이력이 없고 일정 {@code slot_changed_at}(일시 변경 시각 상한)이 있으면, 그 값이 발송 시각 이후일 때만
     *       일시가 바뀐 것으로 본다. 일시 외 수정은 이 값을 늦추지 않으므로 {@code updated_at} 보다 우선한다.</li>
     *   <li>둘 다 없으면(추적 전 행) 기존 판정 유지 — 발송 이후 수정되지 않았으면 발송 당시 슬롯 = 현재 슬롯,
     *       수정됐으면 발송 당시 슬롯을 알 수 없으므로 차단하지 않는다.</li>
     * </ol>
     */
    private boolean isLegacyLogForCurrentSlot(String tenantId, Long scheduleId,
            NotificationBatchSendLog legacyLog, ReminderSlot reminderSlot) {
        LocalDateTime sentAt = legacyLog.getSentAt();
        if (sentAt == null) {
            return true;
        }
        if (scheduleChangeHistoryRepository != null) {
            Optional<ScheduleChangeNotificationPending> firstChangeAfterSend = scheduleChangeHistoryRepository
                .findFirstByTenantIdAndScheduleIdAndCreatedAtAfterAndIsDeletedFalseOrderByCreatedAtAsc(
                    tenantId, scheduleId, sentAt);
            if (firstChangeAfterSend.isPresent()) {
                ScheduleChangeNotificationPending change = firstChangeAfterSend.get();
                String slotAtSend = BatchNotificationTemplateCodes.buildReminderSlotKey(
                    change.getPreviousDate(), change.getPreviousStartTime());
                return reminderSlot.key().equals(slotAtSend);
            }
        }
        LocalDateTime slotChangedAt = reminderSlot.slotChangedAt();
        if (slotChangedAt != null) {
            return !slotChangedAt.isAfter(sentAt);
        }
        LocalDateTime scheduleUpdatedAt = reminderSlot.scheduleUpdatedAt();
        return scheduleUpdatedAt == null || !scheduleUpdatedAt.isAfter(sentAt);
    }

    private static <T> List<T> nullSafe(List<T> values) {
        return values != null ? values : List.of();
    }

    /**
     * 단일 템플릿 코드 멱등 가드를 사용하는 기존 시그니처 — 호환성 보존용 위임.
     */
    private DispatchOutcome dispatchInternal(String tenantId, String templateCode,
            String targetType, Long targetId, Long recipientUserId,
            String decryptedPhone, Map<String, String> alimtalkParams, String smsFallbackBody) {
        return dispatchInternal(tenantId, templateCode, /* idempotencyTemplateCodes */ null,
            targetType, targetId, recipientUserId, decryptedPhone, alimtalkParams, smsFallbackBody);
    }

    /**
     * 멱등 가드 + 알림톡 발송 + SMS 폴백 + 결과 기록 공통 흐름.
     *
     * @param tenantId                테넌트 ID
     * @param templateCode            실제 발송할 템플릿 codeValue (로그 INSERT 시 사용)
     * @param idempotencyTemplateCodes 멱등 검사에 사용할 템플릿 코드 묶음 — {@code null} 이면
     *                                 {@code templateCode} 단일 키 검사. 비어있지 않으면 묶음 중
     *                                 하나라도 동일 (target_type, target_id, recipient_user_id) 로
     *                                 발송된 적이 있으면 skip 한다 (INITIAL_GUIDE_OFFLINE/ONLINE 공유).
     * @param targetType              대상 타입 ({@code SCHEDULE}/{@code MAPPING}/{@code USER})
     * @param targetId                대상 엔티티 PK
     * @param recipientUserId         수신자 users.id
     * @param decryptedPhone          복호화된 수신자 전화번호 (메모리 한정)
     * @param alimtalkParams          알림톡 변수 매핑
     * @param smsFallbackBody         SMS 폴백 본문 (이미 변수 치환 완료)
     * @return 발송 결과
     */
    private DispatchOutcome dispatchInternal(String tenantId, String templateCode,
            Collection<String> idempotencyTemplateCodes,
            String targetType, Long targetId, Long recipientUserId,
            String decryptedPhone, Map<String, String> alimtalkParams, String smsFallbackBody) {
        return dispatchInternal(tenantId, templateCode, idempotencyTemplateCodes,
            targetType, targetId, recipientUserId, /* reminderSlot */ null,
            decryptedPhone, alimtalkParams, smsFallbackBody);
    }

    /**
     * 멱등 가드 + 알림톡 발송 + SMS 폴백 + 결과 기록 공통 흐름 (예약 리마인드 슬롯 멱등 포함).
     *
     * @param reminderSlot {@code null} 이 아니면 (스케줄 + 시작 일시) 슬롯 멱등 검사·기록.
     *                     {@code null} 이면 기존 평생 1회 키 검사
     * @see #dispatchInternal(String, String, Collection, String, Long, Long, String, Map, String)
     */
    private DispatchOutcome dispatchInternal(String tenantId, String templateCode,
            Collection<String> idempotencyTemplateCodes,
            String targetType, Long targetId, Long recipientUserId, ReminderSlot reminderSlot,
            String decryptedPhone, Map<String, String> alimtalkParams, String smsFallbackBody) {

        // 드라이런 모드 — 발송하지 않고 카운트만 로그.
        if (properties.isDryRun()) {
            log.info("[DRY-RUN] 발송 시뮬레이션: tenantId={}, templateCode={}, targetType={}, targetId={}, recipientUserId={}, maskedPhone={}",
                tenantId, templateCode, targetType, targetId, recipientUserId,
                PhoneLogMasking.maskForLog(decryptedPhone));
            return new DispatchOutcome(DispatchOutcome.Status.DRY_RUN,
                null, false, null, null, null);
        }

        // 예약 리마인드 — (스케줄 + 시작 일시) 슬롯 멱등. 일시가 바뀌면 새 슬롯으로 다시 발송된다.
        String attemptSlotKey = null;
        if (reminderSlot != null) {
            SlotAttemptDecision decision = decideReminderSlotAttempt(
                tenantId, templateCode, targetType, targetId, recipientUserId, reminderSlot);
            if (decision.blocked()) {
                log.info("멱등성 검사 skip(슬롯): tenantId={}, templateCode={}, targetType={}, targetId={}, recipientUserId={}, targetSlotKey={}",
                    tenantId, templateCode, targetType, targetId, recipientUserId, reminderSlot.key());
                return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_DUPLICATE,
                    null, false, null, null, decision.blockingLogId());
            }
            attemptSlotKey = decision.attemptKey();
        }

        // 사전 멱등 가드 — 단일 키 또는 코드 묶음 OR 검사 (슬롯 멱등 대상은 위에서 처리).
        boolean alreadySent = false;
        if (reminderSlot == null) {
            alreadySent = (idempotencyTemplateCodes != null && !idempotencyTemplateCodes.isEmpty())
                ? sendLogRepository.existsByIdempotencyKeyAnyTemplate(
                    tenantId, idempotencyTemplateCodes, targetType, targetId, recipientUserId)
                : sendLogRepository.existsByIdempotencyKey(
                    tenantId, templateCode, targetType, targetId, recipientUserId);
        }
        if (alreadySent) {
            log.info("멱등성 검사 skip: tenantId={}, templateCode={} ({}), targetType={}, targetId={}, recipientUserId={}",
                tenantId, templateCode,
                idempotencyTemplateCodes != null ? idempotencyTemplateCodes : "single",
                targetType, targetId, recipientUserId);
            Long existingLogId = sendLogRepository
                .findByIdempotencyKey(tenantId, templateCode, targetType, targetId, recipientUserId)
                .map(NotificationBatchSendLog::getId)
                .orElse(null);
            return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_DUPLICATE,
                null, false, null, null, existingLogId);
        }

        String maskedPhone = PhoneLogMasking.maskForLog(decryptedPhone);
        NotificationBatchSendLog logEntry = reminderSlot != null
            ? sendLogger.logAttempt(tenantId, templateCode,
                targetType, targetId, recipientUserId, attemptSlotKey, maskedPhone)
            : sendLogger.logAttempt(tenantId, templateCode,
                targetType, targetId, recipientUserId, maskedPhone);
        if (logEntry == null) {
            // INSERT UNIQUE 충돌 — 동시성 케이스에서 다른 스레드가 먼저 INSERT 한 경우.
            log.info("동시성 멱등 skip: tenantId={}, templateCode={}", tenantId, templateCode);
            return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_DUPLICATE,
                null, false, null, null, null);
        }

        // 2026-06-04 — 알림톡 채널 영구 OFF 게이트(notification.batch.alimtalk-enabled).
        // 매핑 lookup 자체를 skip 해 알림톡 시도를 차단하고, F1 정보성 분기에서 SMS-only 로만 발송한다.
        // 운영 yml(kakao.alimtalk.enabled) 와 별개로 작동하는 코드 가드 — 환경변수 누락 시에도 알림톡 미발송 보장.
        String solapiTemplateId = null;
        if (properties.isAlimtalkEnabled()) {
            // ALIMTALK_BIZ_TEMPLATE_CODE 매핑 lookup — 시드 추가 전까지는 null 일 수 있다.
            solapiTemplateId = templateMappingResolver
                .resolveSolapiTemplateId(tenantId, templateCode);
        } else {
            log.debug("알림톡 채널 OFF — 매핑 lookup skip, SMS-only 로 진행: tenantId={}, templateCode={}",
                tenantId, templateCode);
        }

        boolean alimtalkAttempted = false;
        boolean alimtalkSuccess = false;
        NotificationDispatchHelper.DispatchResult alimtalkResult = null;

        if (solapiTemplateId != null) {
            alimtalkAttempted = true;
            alimtalkResult = dispatchHelper.dispatchAlimtalk(decryptedPhone, solapiTemplateId,
                alimtalkParams);
            alimtalkSuccess = alimtalkResult.success();
        } else if (properties.isAlimtalkEnabled()) {
            log.warn("알림톡 매핑 없음: tenantId={}, codeValue={}", tenantId, templateCode);
        }

        if (alimtalkSuccess) {
            sendLogger.updateResult(logEntry.getId(), true,
                BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
                false, null, null,
                alimtalkResult.solapiGroupId(), alimtalkResult.solapiMessageId());
            return new DispatchOutcome(DispatchOutcome.Status.ALIMTALK_SENT,
                BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
                false, null, null, logEntry.getId());
        }

        // F2 — 마케팅성 템플릿(SESSION_RENEW_PROMPT)은 알림톡 실패 시에도 SMS 폴백 미수행.
        // 마케팅 SMS 는 수신거부 안내 운영 부담이 커 본 트랙에서는 알림톡 전용으로 운영하며,
        // 알림톡 실패는 별도 FAILED 로 기록한다 (멱등 로그 정책 §11 — channel_used=ALIMTALK 보존).
        if (BatchNotificationTemplateCodes.isMarketingTemplate(templateCode)) {
            String alimtalkErrMsg = alimtalkAttempted && alimtalkResult != null
                ? alimtalkResult.errorMessage()
                : "alimtalk mapping not found";
            String marketingNote = NotificationDispatchHelper.truncate(
                "마케팅 템플릿 — 알림톡 실패 + SMS 폴백 정책상 미발송 | alimtalk=" + alimtalkErrMsg);
            sendLogger.updateResult(logEntry.getId(), false,
                BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
                false,
                BatchNotificationTemplateCodes.ERROR_CODE_MARKETING_NO_FALLBACK,
                marketingNote,
                alimtalkResult != null ? alimtalkResult.solapiGroupId() : null,
                alimtalkResult != null ? alimtalkResult.solapiMessageId() : null);
            log.info("마케팅 템플릿 알림톡 실패 — F2 정책 SMS 폴백 skip: tenantId={}, templateCode={}",
                tenantId, templateCode);
            return new DispatchOutcome(DispatchOutcome.Status.FAILED,
                BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
                false,
                BatchNotificationTemplateCodes.ERROR_CODE_MARKETING_NO_FALLBACK,
                marketingNote, logEntry.getId());
        }

        // V20260602_001 (P0 SMS 긴급 차단) — SMS_TEMPLATE 시드 비활성 또는 본문 빈값으로
        // renderSmsBody 가 null/blank 를 반환한 경우 SMS 발송 자체를 skip 한다. 알림톡 미발송 +
        // SMS 미발송으로 마무리되며 멱등 로그는 TEMPLATE_NOT_MAPPED 로 기록.
        if (smsFallbackBody == null || smsFallbackBody.isBlank()) {
            String alimtalkErrMsg = alimtalkAttempted && alimtalkResult != null
                ? alimtalkResult.errorMessage()
                : "alimtalk mapping not found";
            String skipNote = NotificationDispatchHelper.truncate(
                "SMS_TEMPLATE 시드 비활성/미발견 → "
                    + BatchNotificationTemplateCodes.SMS_FALLBACK_SKIP_NOTE_MARKER
                    + " | alimtalk=" + alimtalkErrMsg);
            sendLogger.updateResult(logEntry.getId(), false,
                BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
                false,
                BatchNotificationTemplateCodes.ERROR_CODE_TEMPLATE_NOT_MAPPED,
                skipNote,
                alimtalkResult != null ? alimtalkResult.solapiGroupId() : null,
                alimtalkResult != null ? alimtalkResult.solapiMessageId() : null);
            log.info("SMS 폴백 skip — 시드 비활성/미발견: tenantId={}, templateCode={}",
                tenantId, templateCode);
            return new DispatchOutcome(DispatchOutcome.Status.FAILED,
                BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
                false,
                BatchNotificationTemplateCodes.ERROR_CODE_TEMPLATE_NOT_MAPPED,
                skipNote, logEntry.getId());
        }

        // F1+F3 — 정보성 템플릿: 모든 알림톡 실패(전송 실패/매핑 누락 포함) → 즉시 SMS 폴백.
        // fallbackToSms=true 는 "SMS 가 폴백 경로로 사용됨" 을 의미하며, 알림톡 시도 여부와 무관하게
        // 본 분기에 진입하면 항상 true. 알림톡을 시도조차 못한 경우의 구분은 채널 사용 이력
        // (alimtalkAttempted)·error_code(ERROR_CODE_TEMPLATE_NOT_MAPPED) 로 별도 기록한다.
        NotificationDispatchHelper.DispatchResult smsResult =
            dispatchHelper.dispatchSms(decryptedPhone, smsFallbackBody);
        boolean fallbackToSms = true;

        if (smsResult.success()) {
            DispatchOutcome.Status status = alimtalkAttempted
                ? DispatchOutcome.Status.SMS_FALLBACK_SENT
                : DispatchOutcome.Status.SMS_ONLY_SENT;
            String fallbackNote = alimtalkAttempted && alimtalkResult != null
                ? "alimtalk failed, sms fallback ok: " + alimtalkResult.errorMessage()
                : "alimtalk mapping absent, sms only ok";
            // 발송 성공 행에는 error_code 를 남기지 않는다(성공·실패 판정 모순 방지).
            // 알림톡 미매핑·실패 사유는 error_message 메모로만 보존한다.
            sendLogger.updateResult(logEntry.getId(), true,
                BatchNotificationTemplateCodes.CHANNEL_SMS,
                fallbackToSms,
                null,
                NotificationDispatchHelper.truncate(fallbackNote),
                alimtalkResult != null ? alimtalkResult.solapiGroupId() : null,
                alimtalkResult != null ? alimtalkResult.solapiMessageId() : null);
            return new DispatchOutcome(status,
                BatchNotificationTemplateCodes.CHANNEL_SMS,
                fallbackToSms, null, null, logEntry.getId());
        }

        // 알림톡(시도 시) + SMS 모두 실패 → channel_used 는 마지막 시도 채널(SMS)을 보존하지 않고,
        // 멱등 로그 정책 §11 에 따라 "최종 성공 채널 없음 = ALIMTALK 보존" 으로 기록한다.
        String errorCode = resolveFailureErrorCode(alimtalkAttempted, smsResult);
        String errorMessage = buildAggregateErrorMessage(alimtalkResult, smsResult, alimtalkAttempted);
        sendLogger.updateResult(logEntry.getId(), false,
            BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
            fallbackToSms, errorCode, errorMessage,
            alimtalkResult != null ? alimtalkResult.solapiGroupId() : null,
            alimtalkResult != null ? alimtalkResult.solapiMessageId() : null);
        log.warn("발송 실패: tenantId={}, templateCode={}, targetType={}, targetId={}, errorCode={}, errorMessage={}",
            tenantId, templateCode, targetType, targetId, errorCode, errorMessage);
        return new DispatchOutcome(DispatchOutcome.Status.FAILED,
            BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
            fallbackToSms, errorCode, errorMessage, logEntry.getId());
    }

    /**
     * 알림톡(미시도·실패) + SMS 실패 행의 error_code 를 한 곳에서 정한다.
     *
     * <p>마지막으로 실제 시도한 채널인 SMS 의 결과 코드(예: {@code SMS_TEST_MODE_NOT_SENT},
     * {@code SEND_FAILED})가 우선이다. 알림톡 미시도({@code TEMPLATE_NOT_MAPPED})·실패({@code SEND_FAILED})
     * 는 SMS 결과에 코드가 없을 때만 쓴다 — 미시도 메모가 SMS 실패 사유를 덮지 않게 한다.
     *
     * @param alimtalkAttempted 알림톡 시도 여부
     * @param smsResult         SMS 발송 결과 (실패)
     * @return 로그·결과에 기록할 error_code
     */
    static String resolveFailureErrorCode(boolean alimtalkAttempted,
            NotificationDispatchHelper.DispatchResult smsResult) {
        if (smsResult != null && smsResult.errorCode() != null && !smsResult.errorCode().isBlank()) {
            return smsResult.errorCode();
        }
        return alimtalkAttempted
            ? BatchNotificationTemplateCodes.ERROR_CODE_SEND_FAILED
            : BatchNotificationTemplateCodes.ERROR_CODE_TEMPLATE_NOT_MAPPED;
    }

    /**
     * Schedule 의 잔여 회기 계산 — D-2 발송에서만 사용(예약 잔여 안내).
     * {@code schedule.mappingId} 가 있으면 해당 매핑(tenant 범위), 없을 때만
     * ACTIVE/SESSIONS_EXHAUSTED/PENDING_PAYMENT(SAME_DAY SMS) 최신 매핑 폴백.
     *
     * @param tenantId 테넌트 ID
     * @param schedule 일정
     * @return 잔여 회기 (찾지 못하면 0)
     */
    private int resolveRemainingSessionsForSchedule(String tenantId, Schedule schedule) {
        if (schedule.getMappingId() != null) {
            Integer remaining = mappingRepository
                .findByTenantIdAndId(tenantId, schedule.getMappingId())
                .map(ConsultantClientMapping::getRemainingSessions)
                .orElse(null);
            return remaining == null ? 0 : remaining;
        }
        List<ConsultantClientMapping> candidates = mappingRepository
            .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                tenantId, schedule.getConsultantId(), schedule.getClientId());
        boolean preferPendingPayment =
            schedule.getStatus() == ScheduleStatus.TENTATIVE_PENDING_PAYMENT;
        Optional<ConsultantClientMapping> opt =
            ScheduleMappingContextResolver.selectLatestMappingForReservationSms(
                candidates, preferPendingPayment);
        if (opt.isPresent()) {
            Integer remaining = opt.get().getRemainingSessions();
            return remaining == null ? 0 : remaining;
        }
        // 폴백 — TERMINATED 포함 최근 매핑.
        List<ConsultantClientMapping> all = mappingRepository
            .findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                tenantId, schedule.getConsultantId(), schedule.getClientId());
        if (!all.isEmpty()) {
            Integer remaining = all.get(0).getRemainingSessions();
            return remaining == null ? 0 : remaining;
        }
        return 0;
    }

    /**
     * 마케팅 동의 최신값 lookup — {@link UserPrivacyConsentRepository}.
     *
     * @param tenantId 테넌트 ID
     * @param userId   사용자 PK
     * @return {@code true/false}, 동의 기록 없으면 {@code false}
     */
    private boolean hasMarketingConsent(String tenantId, Long userId) {
        try {
            return userPrivacyConsentRepository
                .findLatestMarketingConsentByTenantIdAndUserId(tenantId, userId)
                .map(Boolean::booleanValue)
                .orElse(false);
        } catch (Exception e) {
            log.warn("마케팅 동의 조회 실패 (default=false): tenantId={}, userId={}, error={}",
                tenantId, userId, e.getMessage());
            return false;
        }
    }

    /**
     * 변수 추출 공통 — clientName/consultantName/consultantTitle/consultantSlashDisplay.
     * null/blank 시 fallback 적용. 직함은 테넌트 공통코드에서 해석하며 없으면 빈 문자열.
     *
     * @param client     내담자
     * @param consultant 상담사
     * @return 가변 Map (호출자가 추가 변수 put)
     */
    private Map<String, String> baseClientConsultantParams(User client, User consultant) {
        Map<String, String> params = new HashMap<>();
        params.put(BatchNotificationTemplateCodes.VAR_CLIENT_NAME,
            orFallback(decryptSafely(client.getName()),
                BatchNotificationTemplateCodes.FALLBACK_CLIENT_NAME));
        String consultantName = orFallback(decryptSafely(consultant.getName()),
            BatchNotificationTemplateCodes.FALLBACK_CONSULTANT_NAME);
        params.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME, consultantName);
        String consultantTitle = resolveConsultantTitle(consultant);
        params.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE, consultantTitle);
        params.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY,
            ConsultantTitleFormatter.formatSlashDisplay(consultantName, consultantTitle));
        return params;
    }

    /**
     * 상담사 직함 라벨 — 테넌트 컨텍스트 + User. 해석기 미주입·실패 시 빈 문자열.
     *
     * @param consultant 상담사
     * @return 직함 라벨 (never null)
     */
    private String resolveConsultantTitle(User consultant) {
        if (consultantTitleResolver == null || consultant == null) {
            return "";
        }
        try {
            String title = consultantTitleResolver.resolveTitleLabel(
                TenantContextHolder.getTenantId(), consultant);
            return title != null ? title : "";
        } catch (Exception e) {
            log.warn("상담사 직함 해석 실패: consultantId={}, error={}",
                consultant.getId(), e.getMessage());
            return "";
        }
    }

    /**
     * SMS 폴백 본문 — 예약 안내 3종 (D-2/IMMEDIATE_SINGLE/IMMEDIATE_LATE).
     *
     * @param templateCode 템플릿 코드
     * @param params       변수 매핑
     * @return SMS 본문
     */
    private String buildSmsBodyForReservation(String templateCode, Map<String, String> params) {
        Map<String, String> vars = ensureFallbackConsultantName(params);
        return renderSmsBody(templateCode, vars);
    }

    /**
     * SMS 폴백 본문 — 잔여 1회기 진입 안내.
     *
     * @param params 변수 매핑
     * @return SMS 본문
     */
    private String buildSmsBodySessionEndingSoon(Map<String, String> params) {
        Map<String, String> vars = ensureFallbackConsultantName(params);
        return renderSmsBody(BatchNotificationTemplateCodes.SESSION_ENDING_SOON, vars);
    }

    /**
     * SMS 폴백 본문 — 마지막 회기 종료 직후 유도(마케팅성, 수신거부 안내 포함).
     *
     * @param params 변수 매핑
     * @return SMS 본문
     */
    private String buildSmsBodySessionRenew(Map<String, String> params) {
        return renderSmsBody(BatchNotificationTemplateCodes.SESSION_RENEW_PROMPT,
            params != null ? params : new HashMap<>());
    }

    /**
     * SMS 폴백 본문 — 신규 매칭 환영 안내.
     *
     * @param params 변수 매핑 (clientName, consultantName, contactPhone)
     * @return SMS 본문
     */
    private String buildSmsBodyClientWelcome(Map<String, String> params) {
        Map<String, String> vars = ensureFallbackConsultantName(params);
        vars.computeIfAbsent(BatchNotificationTemplateCodes.VAR_CLIENT_NAME,
            k -> BatchNotificationTemplateCodes.FALLBACK_CLIENT_NAME);
        vars.computeIfAbsent(BatchNotificationTemplateCodes.VAR_CONTACT_PHONE,
            k -> BatchNotificationTemplateCodes.FALLBACK_CONTACT_PHONE);
        return renderSmsBody(BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST, vars);
    }

    /**
     * SMS 폴백 본문 — 첫 상담 안내(오프라인).
     *
     * @param params 변수 매핑 (scheduleDate, scheduleTime, consultantName)
     * @return SMS 본문
     */
    private String buildSmsBodyInitialGuideOffline(Map<String, String> params) {
        return renderSmsBody(BatchNotificationTemplateCodes.INITIAL_GUIDE_OFFLINE,
            ensureFallbackConsultantName(params));
    }

    /**
     * SMS 폴백 본문 — 첫 상담 안내(온라인).
     *
     * @param params 변수 매핑 (scheduleDate, scheduleTime, consultantName)
     * @return SMS 본문
     */
    private String buildSmsBodyInitialGuideOnline(Map<String, String> params) {
        return renderSmsBody(BatchNotificationTemplateCodes.INITIAL_GUIDE_ONLINE,
            ensureFallbackConsultantName(params));
    }

    /**
     * SMS_TEMPLATE 공통코드(테넌트 override → 글로벌 fallback) 본문을 변수 치환하여 반환한다.
     *
     * <p>{@code SMS_TEMPLATE} 시드(V20260529_004) 가 SSOT 이며, row 미존재/비활성 또는 빈 본문
     * 일 때의 동작은 {@link BatchNotificationProperties#isSmsStaticFallbackEnabled()} 로 분기한다.
     * <ul>
     *   <li>{@code true} — 운영 시드 누락 시 발송 0건 사고를 막기 위한 코드 안전망 사용
     *       ({@link #staticFallbackSmsBody}).</li>
     *   <li>{@code false} (기본, 2026-05-26 P0 SMS 긴급 차단 정책, V20260602_001) — {@code null}
     *       을 반환하여 호출자({@link #dispatchInternal}) 가 SMS 발송을 skip 하도록 신호.
     *       알림톡 미발송 + SMS 미발송으로 마무리되며 멱등 로그는 {@code TEMPLATE_NOT_MAPPED} 로
     *       기록된다.</li>
     * </ul>
     *
     * @param templateCode {@link BatchNotificationTemplateCodes} 8종 중 1
     * @param variables    named 변수 매핑(불변 가능)
     * @return SMS 본문 또는 {@code null} (SMS skip 신호 — {@code smsStaticFallbackEnabled=false})
     */
    private String renderSmsBody(String templateCode, Map<String, String> variables) {
        String tenantId = TenantContextHolder.getTenantId();

        // 2단계 게이트(글로벌 + 종목별, V20260603_002 + SmsDispatchFlagKeys) — 사용자 결정(2026-05-27,
        // 옵션 C). 양쪽 모두 ON 일 때만 발송. 어드민 수동 발송·인증 OTP 는 본 경로 비경유 → 우회.
        // 정적 fallback(properties.smsStaticFallbackEnabled) 도 게이트 OFF 면 무시한다 — 게이트는 시드
        // 누락 폴백보다 우선하는 운영 안전 SSOT.
        if (!smsTemplateService.isAutoDispatchEnabledFor(templateCode, tenantId)) {
            String reason = smsTemplateService.isGlobalAutoDispatchEnabled()
                ? "template_off"
                : "global_off";
            log.info("[SMS_GATE] templateKey={} tenant={} skip reason={}",
                templateCode, tenantId, reason);
            return null;
        }

        try {
            Optional<String> rendered = smsTemplateService.renderForType(
                templateCode, tenantId, variables, null);
            if (rendered.isPresent()) {
                return rendered.get();
            }
        } catch (Exception e) {
            log.warn("SMS_TEMPLATE 렌더링 실패: code={}, err={}",
                templateCode, e.getMessage());
        }
        if (properties.isSmsStaticFallbackEnabled()) {
            log.warn("SMS_TEMPLATE 시드 미발견/비활성 — 코드 안전망(static fallback) 사용: code={}",
                templateCode);
            return staticFallbackSmsBody(templateCode, variables);
        }
        log.info("SMS_TEMPLATE 시드 미발견/비활성 + 코드 안전망 비활성 → SMS skip: code={}",
            templateCode);
        return null;
    }

    /**
     * 시드 미적용 환경 안전망 — DB 화 이전 본문과 동일한 문구를 반환한다.
     * 운영에서는 시드 적용 후 사용되지 않는다.
     *
     * @param templateCode 템플릿 코드
     * @param vars         변수 매핑
     * @return SMS 본문
     */
    private String staticFallbackSmsBody(String templateCode, Map<String, String> vars) {
        Map<String, String> safe = vars != null ? vars : new HashMap<>();
        String consultant = safe.getOrDefault(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME,
            BatchNotificationTemplateCodes.FALLBACK_CONSULTANT_NAME);
        String slashDisplay = resolveSlashDisplayForFallback(safe, consultant);
        String scheduleDate = safe.getOrDefault(BatchNotificationTemplateCodes.VAR_SCHEDULE_DATE, "");
        String scheduleTime = safe.getOrDefault(BatchNotificationTemplateCodes.VAR_SCHEDULE_TIME, "");
        if (BatchNotificationTemplateCodes.RESERVATION_REMINDER_D2.equals(templateCode)) {
            return String.format("%s %s 상담 예약 안내입니다. (%s) 변경/취소 시 미리 연락 부탁드립니다.",
                scheduleDate, scheduleTime, slashDisplay);
        }
        if (BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_SINGLE.equals(templateCode)) {
            return String.format("상담 예약 확정: %s %s (%s). 편안하게 오시기 바랍니다.",
                scheduleDate, scheduleTime, slashDisplay);
        }
        if (BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_LATE.equals(templateCode)) {
            return String.format("상담 예약 확정: %s %s (%s). 예약일이 임박하니 일정 확인 부탁드립니다.",
                scheduleDate, scheduleTime, slashDisplay);
        }
        if (BatchNotificationTemplateCodes.SESSION_ENDING_SOON.equals(templateCode)) {
            // 운영 오버라이드 유지 — 직함 슬래시 표기 전환 대상에서 명시 제외.
            String remaining = safe.getOrDefault(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS, "");
            return String.format("패키지 마지막 %s회기가 남았습니다. (%s 상담사) 좋은 마무리 되시길 바랍니다.",
                remaining, consultant);
        }
        if (BatchNotificationTemplateCodes.SESSION_RENEW_PROMPT.equals(templateCode)) {
            // 마케팅 문자는 실제 수신거부 번호가 필요하다. 코드에 임의 번호를 두지 않으므로
            // 시드 본문이 없으면 발송하지 않는다.
            log.warn("SESSION_RENEW_PROMPT static fallback 없음 — 수신거부 번호는 SMS_TEMPLATE 시드로만 제공: code={}",
                templateCode);
            return null;
        }
        if (BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST.equals(templateCode)) {
            // 조사(와/과)는 slashDisplay(이름/직함) 뒤에 붙이지 않는다 — 님+과 고정.
            String client = safe.getOrDefault(BatchNotificationTemplateCodes.VAR_CLIENT_NAME,
                BatchNotificationTemplateCodes.FALLBACK_CLIENT_NAME);
            String contact = safe.getOrDefault(BatchNotificationTemplateCodes.VAR_CONTACT_PHONE,
                BatchNotificationTemplateCodes.FALLBACK_CONTACT_PHONE);
            return String.format("%s님, 마인드가든에 오신 것을 환영합니다. %s님과 함께 시작합니다. 문의: %s",
                client, consultant, contact);
        }
        if (BatchNotificationTemplateCodes.INITIAL_GUIDE_OFFLINE.equals(templateCode)) {
            return String.format("첫 상담: %s %s (%s). 15분 전 도착 권장, 변경 시 24h 전 연락 부탁드립니다.",
                scheduleDate, scheduleTime, slashDisplay);
        }
        if (BatchNotificationTemplateCodes.INITIAL_GUIDE_ONLINE.equals(templateCode)) {
            return String.format("첫 상담: %s %s (%s). 10분 전 접속 권장, 화상 링크는 알림톡을 참고해 주세요.",
                scheduleDate, scheduleTime, slashDisplay);
        }
        return "";
    }

    /**
     * static fallback 용 slash 표시 — 변수에 있으면 사용, 없으면 이름만으로 조합.
     *
     * @param safe       변수 맵
     * @param consultant 이름 fallback
     * @return slash 표시 문자열
     */
    private String resolveSlashDisplayForFallback(Map<String, String> safe, String consultant) {
        String existing = safe.get(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY);
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        String title = safe.getOrDefault(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE, "");
        return ConsultantTitleFormatter.formatSlashDisplay(consultant, title);
    }

    private Map<String, String> ensureFallbackConsultantName(Map<String, String> params) {
        Map<String, String> vars = new HashMap<>(params != null ? params : new HashMap<>());
        vars.computeIfAbsent(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME,
            k -> BatchNotificationTemplateCodes.FALLBACK_CONSULTANT_NAME);
        vars.computeIfAbsent(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE, k -> "");
        vars.computeIfAbsent(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY,
            k -> ConsultantTitleFormatter.formatSlashDisplay(
                vars.get(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME),
                vars.get(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE)));
        return vars;
    }

    /**
     * {@link Schedule#getConsultationMethod()} 가 {@code ONLINE} 이면 온라인 상담으로 판정.
     * 컬럼 값이 {@code null}/{@code FACE_TO_FACE}/{@code PHONE}/기타 모두 오프라인으로 fallback 한다.
     *
     * @param schedule 스케줄
     * @return 온라인이면 {@code true}
     */
    private boolean isOnlineConsultation(Schedule schedule) {
        return "ONLINE".equalsIgnoreCase(schedule.getConsultationMethod());
    }

    /**
     * INITIAL_GUIDE_OFFLINE 발송 시 지점 주소 변수 해결.
     * 우선순위: {@code Schedule.consultationLocation} → {@code Consultant.address}
     * → {@code properties.fallbackBranchAddress} → 기본 fallback 문구.
     *
     * @param consultant 상담사 (address 컬럼 사용)
     * @param schedule   스케줄 (consultation_location 사용)
     * @return 변수에 주입할 주소
     */
    private String resolveBranchAddress(User consultant, Schedule schedule) {
        String fromSchedule = schedule.getConsultationLocation();
        if (fromSchedule != null && !fromSchedule.isBlank()) {
            return fromSchedule;
        }
        String fromConsultant = decryptSafely(consultant.getAddress());
        if (fromConsultant != null && !fromConsultant.isBlank()) {
            return fromConsultant;
        }
        return orFallback(properties.getFallbackBranchAddress(),
            BatchNotificationTemplateCodes.FALLBACK_BRANCH_ADDRESS);
    }

    /**
     * 알림톡 시도 결과 + SMS 결과 통합 에러 메시지.
     *
     * @param alimtalkResult    알림톡 결과(null = 시도 안 함)
     * @param smsResult         SMS 폴백 결과
     * @param alimtalkAttempted 알림톡 시도 여부
     * @return 결합 에러 메시지
     */
    private String buildAggregateErrorMessage(
            NotificationDispatchHelper.DispatchResult alimtalkResult,
            NotificationDispatchHelper.DispatchResult smsResult, boolean alimtalkAttempted) {
        StringBuilder sb = new StringBuilder();
        if (alimtalkAttempted && alimtalkResult != null) {
            sb.append("alimtalk: ").append(alimtalkResult.errorMessage());
        } else {
            sb.append("alimtalk: mapping not found (skipped)");
        }
        sb.append(" | sms: ").append(smsResult.errorMessage());
        return NotificationDispatchHelper.truncate(sb.toString());
    }

    /**
     * SESSION_RENEW_PROMPT 발송 시점 외부 호출자 (ScheduleServiceImpl) 가 본 cutoff 헬퍼를
     * 직접 확인할 수 있도록 노출. 본 메서드는 멱등 가드와는 별개 — 호출자의 사전 분기 비용 절감용.
     *
     * <p>본 서비스 내부 dispatch 흐름에도 동일한 cutoff 검사가 적용되어 있어 중복 호출돼도
     * 결과는 일관된다.
     *
     * @param mappingEndDate {@code consultant_client_mappings.end_date}
     * @return cutoff 이후이면 {@code true}
     */
    public boolean isAfterSessionRenewCutoff(LocalDateTime mappingEndDate) {
        if (mappingEndDate == null) {
            return false;
        }
        LocalDateTime cutoff = properties.getSessionRenewDeployCutoff().atStartOfDay();
        return !mappingEndDate.isBefore(cutoff);
    }

    /**
     * 마케팅 동의 외부 노출 — 호출자(ScheduleServiceImpl) 가 사전 분기에 사용.
     *
     * @param tenantId 테넌트 ID
     * @param userId   사용자 PK
     * @return 동의 시 {@code true}
     */
    public boolean hasMarketingConsentExternal(String tenantId, Long userId) {
        return hasMarketingConsent(tenantId, userId);
    }

    /**
     * 매핑에 연결된 COMPLETED 일정 수를 DB 에서 재조회한다 (tenant + mappingId, 삭제·취소 제외).
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     * @return COMPLETED 일정 수
     */
    private long countCompletedSchedules(String tenantId, Long mappingId) {
        return scheduleRepository.countByTenantIdAndMappingIdAndStatus(
            tenantId, mappingId, ScheduleStatus.COMPLETED);
    }

    /**
     * 실측 잔여 회기 = 총 회기 − COMPLETED 수 (음수 방지).
     *
     * @param total     총 회기
     * @param completed COMPLETED 일정 수
     * @return 실측 잔여 회기
     */
    private static int resolveActualRemaining(int total, long completed) {
        return (int) Math.max(0L, total - completed);
    }

    /**
     * {@code NOTIFICATION_BATCH_THRESHOLD} 공통코드 임계값 조회 (테넌트 → 코어).
     * {@code extra_data.value} 우선, 없으면 {@code code_label} 정수 파싱. 기본값 없음.
     *
     * <p>{@code getCommonCodeByGroupAndValue} 는 행 없을 때 throw 하여 REQUIRES_NEW TX 를
     * rollback-only 로 만들 수 있으므로, throw 없는 Optional 조회만 사용한다.
     *
     * @param codeValue 공통코드 값 ({@link NotificationBatchThresholdCodes})
     * @return 0 이상 정수 임계값, 코드 없음/비활성/파싱 실패 시 empty
     */
    private Optional<Integer> readThreshold(String codeValue) {
        Optional<CommonCode> codeOpt = findThresholdCode(codeValue);
        if (codeOpt.isEmpty()) {
            log.warn("알림 임계값 공통코드 없음: group={}, code={}",
                NotificationBatchThresholdCodes.CODE_GROUP, codeValue);
            return Optional.empty();
        }
        CommonCode code = codeOpt.get();
        if (Boolean.FALSE.equals(code.getIsActive())) {
            log.warn("알림 임계값 공통코드 비활성: group={}, code={}",
                NotificationBatchThresholdCodes.CODE_GROUP, codeValue);
            return Optional.empty();
        }
        Optional<Integer> fromExtra = parseThresholdFromExtraData(code.getExtraData());
        if (fromExtra.isPresent()) {
            return fromExtra;
        }
        return parseNonNegativeInt(code.getCodeLabel());
    }

    /**
     * 임계값 공통코드 Optional 조회 — 테넌트 행 우선, 없으면 코어. throw 없음.
     *
     * @param codeValue 공통코드 값
     * @return 조회된 공통코드, 없으면 empty
     */
    private Optional<CommonCode> findThresholdCode(String codeValue) {
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null && !tenantId.isBlank()) {
            Optional<CommonCode> tenantCode = commonCodeService.getTenantCodeByGroupAndValue(
                tenantId, NotificationBatchThresholdCodes.CODE_GROUP, codeValue);
            if (tenantCode.isPresent()) {
                return tenantCode;
            }
        }
        return commonCodeService.getCoreCodeByGroupAndValue(
            NotificationBatchThresholdCodes.CODE_GROUP, codeValue);
    }

    private Optional<Integer> parseThresholdFromExtraData(String extraData) {
        if (extraData == null || extraData.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode node = THRESHOLD_JSON.readTree(extraData)
                .get(NotificationBatchThresholdCodes.EXTRA_DATA_VALUE_KEY);
            if (node == null || !node.canConvertToInt()) {
                return Optional.empty();
            }
            int value = node.intValue();
            return value >= 0 ? Optional.of(value) : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static Optional<Integer> parseNonNegativeInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            int value = Integer.parseInt(raw.trim());
            return value >= 0 ? Optional.of(value) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /**
     * 회기 라이프사이클 실측 가드 skip — 멱등 로그 없이 응답. 로그에는 PII 를 남기지 않는다.
     *
     * @param templateCode 템플릿 코드
     * @param tenantId     테넌트 ID
     * @param mappingId    매핑 ID
     * @param total        총 회기
     * @param completed    COMPLETED 일정 수
     * @param reason       사유 코드
     * @return SKIPPED_VALIDATION 결과
     */
    private DispatchOutcome skipSessionLifecycle(String templateCode, String tenantId, Long mappingId,
            Integer total, Long completed, String reason) {
        log.info("{} skip: tenantId={}, mappingId={}, total={}, completed={}, reason={}",
            templateCode, tenantId, mappingId, total, completed, reason);
        return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_VALIDATION,
            null, false, reason, reason, null);
    }

    /**
     * 사전 가드 skip — 멱등 로그 없이 응답. 로그에는 tenantId·대상 ID·사유 코드만 남긴다(PII 없음).
     *
     * @param templateCode 템플릿 코드
     * @param tenantId     테넌트 ID
     * @param targetId     대상(매핑/일정) ID
     * @param reason       사유 코드
     * @return SKIPPED_VALIDATION 결과
     */
    private DispatchOutcome skipWithReason(String templateCode, String tenantId, Long targetId,
            String reason) {
        log.info("{} skip: tenantId={}, targetId={}, reason={}", templateCode, tenantId, targetId, reason);
        return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_VALIDATION,
            null, false, reason, reason, null);
    }

    /**
     * 사전 검증 실패 — 멱등 로그 없이 즉시 응답.
     *
     * @param errorCode    실패 코드
     * @param errorMessage 실패 메시지
     * @return 결과
     */
    private DispatchOutcome validationFailure(String errorCode, String errorMessage) {
        log.info("사전 검증 실패 skip: errorCode={}, errorMessage={}", errorCode, errorMessage);
        return new DispatchOutcome(DispatchOutcome.Status.SKIPPED_VALIDATION,
            null, false, errorCode, errorMessage, null);
    }

    private String decryptSafely(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        try {
            return encryptionUtil.decrypt(value);
        } catch (Exception e) {
            log.debug("개인정보 복호화 실패 (원본 반환 회피): {}", e.getMessage());
            return value;
        }
    }

    private static String orFallback(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value;
    }

    /**
     * 현재 테넌트 컨텍스트 조회. 컨텍스트 없으면 {@code null} — 호출자는 검증 실패로 처리.
     *
     * @return 테넌트 ID 또는 {@code null}
     */
    private String resolveTenantId() {
        String tenantId = TenantContextHolder.getTenantId();
        return (tenantId == null || tenantId.isBlank()) ? null : tenantId;
    }

}
