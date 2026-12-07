package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import com.coresolution.consultation.config.BatchNotificationProperties;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.NotificationBatchSendLog;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.NotificationBatchSendLogRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserPrivacyConsentRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.BatchNotificationDispatchService.DispatchOutcome;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.SmsTemplateService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.util.SmsTemplateRenderer;
import com.coresolution.core.context.TenantContext;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.repository.TenantRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CLIENT_WELCOME_FIRST / INITIAL_GUIDE 사전 가드 단위 테스트 (mock, 실제 SMS 없음).
 *
 * <p>「잘못 보내지 않음」: 첫 매핑이 아니면 환영 없음, 일정 일자·시각이 없으면 템플릿과 무관하게
 * 환영 없음, 이미 시작한 일정에는 첫 상담 안내 없음. 「값이 실데이터와 일치」: 본문에 들어가는
 * 일자·시각·이름이 일정·매핑 데이터와 같다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("환영/첫 상담 안내 — 첫 매핑·일정 일시·과거 일정 가드")
class BatchNotificationDispatchWelcomeAndGuideTest {

    private static final String TENANT_ID = "tenant-welcome-a";
    private static final Long MAPPING_ID = 2001L;
    private static final Long LATER_MAPPING_ID = 2005L;
    private static final Long SCHEDULE_ID = 1001L;
    private static final Long CLIENT_ID = 3001L;
    private static final Long CONSULTANT_ID = 4001L;
    private static final Long LOG_ID = 5001L;
    private static final String PHONE = "01012345678";
    private static final String CLIENT_NAME = "홍길동";
    private static final String CONSULTANT_NAME = "김상담";
    private static final String LANDLINE = "032-111-2222";
    private static final String WELCOME_DEFAULT_BODY =
        "{{clientName}}님 환영합니다. {{consultantName}} 상담사와 시작합니다. 문의: {{contactPhone}}";
    private static final String WELCOME_WITH_SCHEDULE_BODY =
        "{{clientName}}님 환영합니다. 첫 상담 {{scheduleDate}} {{scheduleTime}} ({{consultantName}} 상담사)";

    @Mock private ScheduleRepository scheduleRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserPrivacyConsentRepository userPrivacyConsentRepository;
    @Mock private NotificationBatchSendLogRepository sendLogRepository;
    @Mock private NotificationBatchSendLogger sendLogger;
    @Mock private NotificationDispatchHelper dispatchHelper;
    @Mock private AlimtalkTemplateMappingResolver templateMappingResolver;
    @Mock private PersonalDataEncryptionUtil encryptionUtil;
    @Mock private TenantRepository tenantRepository;
    @Mock private SmsTemplateService smsTemplateService;
    @Mock private CommonCodeService commonCodeService;

    private BatchNotificationDispatchServiceImpl service;

    @BeforeEach
    void setUp() {
        BatchNotificationProperties properties = new BatchNotificationProperties();
        properties.setSmsStaticFallbackEnabled(false);
        properties.setAlimtalkEnabled(false);
        service = new BatchNotificationDispatchServiceImpl(
            scheduleRepository, mappingRepository, userRepository,
            userPrivacyConsentRepository, sendLogRepository, sendLogger,
            dispatchHelper, templateMappingResolver, encryptionUtil, properties,
            tenantRepository, smsTemplateService, commonCodeService);

        when(smsTemplateService.isAutoDispatchEnabledFor(anyString(), anyString())).thenReturn(true);
        when(smsTemplateService.isGlobalAutoDispatchEnabled()).thenReturn(true);
        when(encryptionUtil.decrypt(anyString())).thenAnswer(inv -> inv.getArgument(0));
        Tenant tenant = new Tenant();
        tenant.setBusinessLandline(LANDLINE);
        when(tenantRepository.findByTenantIdAndIsDeletedFalse(TENANT_ID)).thenReturn(Optional.of(tenant));
        // SMS_TEMPLATE 렌더 — 실제 렌더러로 named 변수 치환(값이 입력 데이터와 같은지 검증).
        when(smsTemplateService.renderForType(anyString(), anyString(), anyMap(), any()))
            .thenAnswer(inv -> Optional.ofNullable(templateBody(inv.getArgument(0)))
                .map(body -> SmsTemplateRenderer.renderNamed(body, inv.<Map<String, String>>getArgument(2))));
        givenWelcomeTemplate(WELCOME_DEFAULT_BODY);

        when(sendLogRepository.existsByIdempotencyKey(
            anyString(), anyString(), anyString(), anyLong(), anyLong())).thenReturn(false);
        when(sendLogRepository.existsByIdempotencyKeyAnyTemplateAndSentAtRange(
            anyString(), any(), anyString(), anyLong(), anyLong(), any(), any())).thenReturn(false);
        NotificationBatchSendLog logEntry = buildLog();
        when(sendLogger.logAttempt(anyString(), anyString(), anyString(),
            anyLong(), anyLong(), anyString())).thenReturn(logEntry);
        when(dispatchHelper.dispatchSms(eq(PHONE), anyString()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, null, null));

        TenantContext.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    // ------------------------------------------------------------------ CLIENT_WELCOME_FIRST

    @Test
    @DisplayName("환영: 내담자의 테넌트 내 첫 매핑 + 일정 있음 → 발송, 본문 이름·문의번호가 실데이터와 일치")
    void welcome_firstMapping_sendsWithMatchingValues() {
        givenFirstMapping();
        when(scheduleRepository
            .findFirstByTenantIdAndMappingIdAndIsDeletedFalseOrderByDateAscStartTimeAsc(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.of(buildSchedule(LocalDate.of(2026, 12, 20), LocalTime.of(14, 30))));

        DispatchOutcome outcome = service.dispatchClientWelcomeFirst(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(dispatchHelper).dispatchSms(eq(PHONE), body.capture());
        assertThat(body.getValue()).isEqualTo(
            CLIENT_NAME + "님 환영합니다. " + CONSULTANT_NAME + " 상담사와 시작합니다. 문의: " + LANDLINE);
    }

    @Test
    @DisplayName("환영: 두 번째 이후 매핑(추가·재등록) → 발송 0, NOT_FIRST_MAPPING, 조회는 tenant+client 범위")
    void welcome_notFirstMapping_skips() {
        givenMapping(LATER_MAPPING_ID);
        when(mappingRepository.findFirstMappingIdByTenantIdAndClientId(TENANT_ID, CLIENT_ID))
            .thenReturn(MAPPING_ID);

        DispatchOutcome outcome = service.dispatchClientWelcomeFirst(LATER_MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_VALIDATION);
        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_NOT_FIRST_MAPPING);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
        verify(sendLogger, never()).logAttempt(anyString(), anyString(), anyString(),
            anyLong(), anyLong(), anyString());
        verify(mappingRepository).findFirstMappingIdByTenantIdAndClientId(TENANT_ID, CLIENT_ID);
    }

    @Test
    @DisplayName("환영: 첫 매핑 ID 를 알 수 없으면(null) 안전하게 skip")
    void welcome_firstMappingUnknown_skips() {
        givenMapping(MAPPING_ID);
        when(mappingRepository.findFirstMappingIdByTenantIdAndClientId(TENANT_ID, CLIENT_ID))
            .thenReturn(null);

        DispatchOutcome outcome = service.dispatchClientWelcomeFirst(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_NOT_FIRST_MAPPING);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
    }

    @Test
    @DisplayName("환영: 본문이 일자·시각을 쓰는데 첫 일정이 없으면 발송 0 (SCHEDULE_DATETIME_MISSING)")
    void welcome_templateNeedsScheduleButMissing_skips() {
        givenFirstMapping();
        givenWelcomeTemplate(WELCOME_WITH_SCHEDULE_BODY);
        when(scheduleRepository
            .findFirstByTenantIdAndMappingIdAndIsDeletedFalseOrderByDateAscStartTimeAsc(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.empty());

        DispatchOutcome outcome = service.dispatchClientWelcomeFirst(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_VALIDATION);
        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_DATETIME_MISSING);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
    }

    @Test
    @DisplayName("환영: 본문이 일자·시각을 쓰는데 시각이 비어 있으면 발송 0")
    void welcome_templateNeedsScheduleButTimeMissing_skips() {
        givenFirstMapping();
        givenWelcomeTemplate(WELCOME_WITH_SCHEDULE_BODY);
        Schedule noTime = buildSchedule(LocalDate.of(2026, 12, 20), null);
        when(scheduleRepository
            .findFirstByTenantIdAndMappingIdAndIsDeletedFalseOrderByDateAscStartTimeAsc(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.of(noTime));

        DispatchOutcome outcome = service.dispatchClientWelcomeFirst(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_DATETIME_MISSING);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
    }

    @Test
    @DisplayName("환영: 본문이 일자·시각을 쓰고 첫 일정이 있으면 발송 — 본문 일시가 일정 데이터와 일치")
    void welcome_templateNeedsSchedule_sendsWithScheduleValues() {
        givenFirstMapping();
        givenWelcomeTemplate(WELCOME_WITH_SCHEDULE_BODY);
        Schedule first = buildSchedule(LocalDate.of(2026, 12, 20), LocalTime.of(14, 30));
        when(scheduleRepository
            .findFirstByTenantIdAndMappingIdAndIsDeletedFalseOrderByDateAscStartTimeAsc(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.of(first));

        DispatchOutcome outcome = service.dispatchClientWelcomeFirst(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(dispatchHelper).dispatchSms(eq(PHONE), body.capture());
        assertThat(body.getValue()).isEqualTo(
            CLIENT_NAME + "님 환영합니다. 첫 상담 2026-12-20 14:30 (" + CONSULTANT_NAME + " 상담사)");
    }

    @Test
    @DisplayName("환영: 일정 일자·시각이 없으면 기본 본문이어도 발송 0 (SCHEDULE_DATETIME_MISSING)")
    void welcome_withoutSchedule_skipsRegardlessOfTemplate() {
        givenFirstMapping();
        givenWelcomeTemplate(WELCOME_DEFAULT_BODY);
        when(scheduleRepository
            .findFirstByTenantIdAndMappingIdAndIsDeletedFalseOrderByDateAscStartTimeAsc(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.empty());

        DispatchOutcome outcome = service.dispatchClientWelcomeFirst(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_VALIDATION);
        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_DATETIME_MISSING);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
    }

    @Test
    @DisplayName("환영: skip 로그에 PII(이름·전화) 없음 — tenantId·targetId·사유만")
    void welcome_skipLogHasNoPii() {
        givenMapping(LATER_MAPPING_ID);
        when(mappingRepository.findFirstMappingIdByTenantIdAndClientId(TENANT_ID, CLIENT_ID))
            .thenReturn(MAPPING_ID);
        ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger)
            org.slf4j.LoggerFactory.getLogger(BatchNotificationDispatchServiceImpl.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender =
            new ch.qos.logback.core.read.ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.dispatchClientWelcomeFirst(LATER_MAPPING_ID);
        } finally {
            logger.detachAppender(appender);
        }

        String all = appender.list.stream()
            .map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
            .reduce("", (a, b) -> a + "\n" + b);
        assertThat(all)
            .contains("CLIENT_WELCOME_FIRST skip: tenantId=" + TENANT_ID)
            .contains("targetId=" + LATER_MAPPING_ID)
            .contains("reason=NOT_FIRST_MAPPING")
            .doesNotContain(PHONE).doesNotContain(CLIENT_NAME).doesNotContain(CONSULTANT_NAME);
    }

    // ------------------------------------------------------------------ INITIAL_GUIDE

    @Test
    @DisplayName("첫 상담 안내: 일정 시작이 이미 지났으면(입금 확정이 늦은 경우) 발송 0, SCHEDULE_SLOT_PAST")
    void initialGuide_pastSchedule_skips() {
        Schedule past = buildSchedule(LocalDate.now().minusDays(1), LocalTime.of(10, 0));
        givenInitialGuideSchedule(past);

        DispatchOutcome outcome = service.dispatchInitialGuide(SCHEDULE_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_VALIDATION);
        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_SLOT_PAST);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
        verify(scheduleRepository, never()).countByClientId(anyString(), anyLong());
    }

    @Test
    @DisplayName("첫 상담 안내: 일자 또는 시각이 없으면 발송 0, SCHEDULE_DATETIME_MISSING")
    void initialGuide_missingDateTime_skips() {
        givenInitialGuideSchedule(buildSchedule(null, LocalTime.of(10, 0)));

        DispatchOutcome outcome = service.dispatchInitialGuide(SCHEDULE_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_SCHEDULE_DATETIME_MISSING);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
    }

    @Test
    @DisplayName("첫 상담 안내: 미래 일정이면 발송 — 본문 일시가 일정 데이터와 일치")
    void initialGuide_futureSchedule_sendsWithScheduleValues() {
        LocalDate date = LocalDate.now().plusDays(3);
        givenInitialGuideSchedule(buildSchedule(date, LocalTime.of(14, 30)));
        when(smsTemplateService.renderForType(eq("INITIAL_GUIDE_OFFLINE"), anyString(), anyMap(), any()))
            .thenAnswer(inv -> Optional.of(SmsTemplateRenderer.renderNamed(
                "첫 상담: {{scheduleDate}} {{scheduleTime}} ({{consultantName}} 상담사)",
                inv.<Map<String, String>>getArgument(2))));

        DispatchOutcome outcome = service.dispatchInitialGuide(SCHEDULE_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(dispatchHelper).dispatchSms(eq(PHONE), body.capture());
        assertThat(body.getValue())
            .isEqualTo("첫 상담: " + date + " 14:30 (" + CONSULTANT_NAME + " 상담사)");
    }

    // ------------------------------------------------------------------ 정적 fallback

    @Test
    @DisplayName("static fallback: SESSION_RENEW_PROMPT 는 가짜 수신거부 번호(080-XXX-XXXX)를 만들지 않고 null(발송 안 함)")
    void staticFallback_renewPrompt_hasNoFakeOptOutNumber() {
        String body = ReflectionTestUtils.invokeMethod(service, "staticFallbackSmsBody",
            BatchNotificationTemplateCodes.SESSION_RENEW_PROMPT, new HashMap<String, String>());

        assertThat(body).isNull();
    }

    @Test
    @DisplayName("static fallback: 어떤 템플릿도 XXX 자리표시 번호를 포함하지 않는다")
    void staticFallback_noTemplateContainsPlaceholderNumber() {
        Map<String, String> vars = new HashMap<>();
        vars.put(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS, "1");
        for (String code : new String[] {
            BatchNotificationTemplateCodes.RESERVATION_REMINDER_D2,
            BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_SINGLE,
            BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_LATE,
            BatchNotificationTemplateCodes.SESSION_ENDING_SOON,
            BatchNotificationTemplateCodes.SESSION_RENEW_PROMPT,
            BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST,
            BatchNotificationTemplateCodes.INITIAL_GUIDE_OFFLINE,
            BatchNotificationTemplateCodes.INITIAL_GUIDE_ONLINE}) {
            String body = ReflectionTestUtils.invokeMethod(service, "staticFallbackSmsBody", code, vars);
            if (body != null) {
                assertThat(body).as(code).doesNotContain("XXX").doesNotContain("080-");
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    private String templateBody(String templateKey) {
        if (BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST.equals(templateKey)) {
            return welcomeBody;
        }
        return null;
    }

    private String welcomeBody = WELCOME_DEFAULT_BODY;

    private void givenWelcomeTemplate(String body) {
        welcomeBody = body;
        when(smsTemplateService.findTemplateContent(
            BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST, TENANT_ID)).thenReturn(Optional.of(body));
    }

    private void givenFirstMapping() {
        givenMapping(MAPPING_ID);
        when(mappingRepository.findFirstMappingIdByTenantIdAndClientId(TENANT_ID, CLIENT_ID))
            .thenReturn(MAPPING_ID);
    }

    private void givenMapping(Long mappingId) {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
            .consultant(buildUser(CONSULTANT_ID, CONSULTANT_NAME, "01099998888"))
            .client(buildUser(CLIENT_ID, CLIENT_NAME, PHONE))
            .totalSessions(10)
            .remainingSessions(10)
            .usedSessions(0)
            .status(MappingStatus.ACTIVE)
            .startDate(LocalDateTime.now().minusDays(1))
            .build();
        mapping.setId(mappingId);
        mapping.setTenantId(TENANT_ID);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, mappingId)).thenReturn(Optional.of(mapping));
    }

    private void givenInitialGuideSchedule(Schedule schedule) {
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.countByClientId(TENANT_ID, CLIENT_ID)).thenReturn(1L);
        when(userRepository.findByTenantIdAndIdIgnoringDeleted(TENANT_ID, CLIENT_ID))
            .thenReturn(Optional.of(buildUser(CLIENT_ID, CLIENT_NAME, PHONE)));
        when(userRepository.findByTenantIdAndIdIgnoringDeleted(TENANT_ID, CONSULTANT_ID))
            .thenReturn(Optional.of(buildUser(CONSULTANT_ID, CONSULTANT_NAME, "01099998888")));
    }

    private Schedule buildSchedule(LocalDate date, LocalTime start) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setMappingId(MAPPING_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setDate(date);
        schedule.setStartTime(start);
        schedule.setEndTime(start != null ? start.plusHours(1) : null);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setIsDeleted(false);
        return schedule;
    }

    private User buildUser(Long id, String name, String phone) {
        User user = new User();
        user.setId(id);
        user.setUserId("user-" + id);
        user.setTenantId(TENANT_ID);
        user.setName(name);
        user.setPhone(phone);
        return user;
    }

    private NotificationBatchSendLog buildLog() {
        NotificationBatchSendLog log = NotificationBatchSendLog.builder()
            .templateCode("TEST")
            .targetType("USER")
            .targetId(CLIENT_ID)
            .recipientUserId(CLIENT_ID)
            .recipientPhoneMasked("010****5678")
            .channelUsed("PENDING")
            .fallbackToSms(false)
            .success(false)
            .sentAt(LocalDateTime.now())
            .build();
        log.setId(LOG_ID);
        log.setTenantId(TENANT_ID);
        return log;
    }
}
