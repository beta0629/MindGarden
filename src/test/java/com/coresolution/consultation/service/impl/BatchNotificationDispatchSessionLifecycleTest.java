package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.coresolution.consultation.config.BatchNotificationProperties;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.constant.NotificationBatchThresholdCodes;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.CommonCode;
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
import com.coresolution.core.context.TenantContext;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.repository.TenantRepository;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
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
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SESSION_ENDING_SOON / SESSION_RENEW_PROMPT 실측 가드 단위 테스트 (mock, 실제 SMS 없음).
 *
 * <p>실제 남은 회기 = {@code totalSessions - COMPLETED 일정 수}. {@code mapping.remainingSessions}
 * (예약 시점 차감값) 는 판단·문구에 쓰지 않는다. 임계값은 {@code NOTIFICATION_BATCH_THRESHOLD} 공통코드.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("회기 라이프사이클 알림 — 발송 직전 실측(COMPLETED 수) 가드")
class BatchNotificationDispatchSessionLifecycleTest {

    private static final String TENANT_ID = "tenant-lifecycle-a";
    private static final String TENANT_ID_B = "tenant-lifecycle-b";
    private static final Long MAPPING_ID = 2001L;
    private static final Long OTHER_MAPPING_ID = 2002L;
    private static final Long SCHEDULE_ID = 1001L;
    private static final Long CLIENT_ID = 3001L;
    private static final Long CONSULTANT_ID = 4001L;
    private static final Long LOG_ID = 5001L;
    private static final String PHONE = "01012345678";
    private static final String CLIENT_NAME = "홍길동";
    private static final String CONSULTANT_NAME = "김상담";
    private static final String ALIMTALK_TEMPLATE_ID = "KA01TP000000000000ABCDEFG";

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

    private BatchNotificationProperties properties;
    private BatchNotificationDispatchServiceImpl service;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        properties = new BatchNotificationProperties();
        properties.setSessionRenewDeployCutoff(LocalDate.of(2024, 1, 1));
        properties.setSmsStaticFallbackEnabled(true);
        properties.setAlimtalkEnabled(false);
        service = new BatchNotificationDispatchServiceImpl(
            scheduleRepository, mappingRepository, userRepository,
            userPrivacyConsentRepository, sendLogRepository, sendLogger,
            dispatchHelper, templateMappingResolver, encryptionUtil, properties,
            tenantRepository, smsTemplateService, commonCodeService);

        when(smsTemplateService.isAutoDispatchEnabledFor(anyString(), anyString())).thenReturn(true);
        when(smsTemplateService.isGlobalAutoDispatchEnabled()).thenReturn(true);
        when(encryptionUtil.decrypt(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(tenantRepository.findByTenantIdAndIsDeletedFalse(anyString())).thenReturn(Optional.empty());
        when(userPrivacyConsentRepository
            .findLatestMarketingConsentByTenantIdAndUserId(TENANT_ID, CLIENT_ID))
            .thenReturn(Optional.of(true));

        givenThreshold(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING, 1);
        givenThreshold(NotificationBatchThresholdCodes.ENDING_SOON_MIN_TOTAL, 3);
        givenThreshold(NotificationBatchThresholdCodes.RENEW_PROMPT_REMAINING, 0);

        givenIdempotencyNotExists();
        givenLoggerInsertSucceeds();
        givenSmsDispatchSuccess();

        TenantContext.setTenantId(TENANT_ID);

        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(BatchNotificationDispatchServiceImpl.class)).addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(BatchNotificationDispatchServiceImpl.class))
            .detachAppender(logAppender);
        TenantContextHolder.clear();
    }

    // ------------------------------------------------------------------ ENDING_SOON 필수 시나리오

    @Test
    @DisplayName("필수: total=4, completed=1, BOOKED=2 — mapping.remaining=1 이어도 발송 0, THRESHOLD_NOT_MET")
    void endingSoon_bookedDeductionOnly_doesNotSend() {
        // 예약 시점 차감으로 mapping.remainingSessions == 1 이지만 실제 완료는 1건뿐.
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 1L);
        // BOOKED 2건이 있어도 판단에는 쓰지 않는다(상태별 count 는 COMPLETED 로만 호출).
        when(scheduleRepository.countByTenantIdAndMappingIdAndStatus(
            TENANT_ID, MAPPING_ID, ScheduleStatus.BOOKED)).thenReturn(2L);

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_VALIDATION);
        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        assertNoSendAttempted();
        verify(scheduleRepository, never()).countByTenantIdAndMappingIdAndStatus(
            anyString(), anyLong(), eq(ScheduleStatus.BOOKED));
    }

    @Test
    @DisplayName("필수: 가예약(TENTATIVE)만 있고 완료 0 — mapping.remaining=1 이어도 발송 0")
    void endingSoon_tentativeOnly_doesNotSend() {
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 0L);
        when(scheduleRepository.countByTenantIdAndMappingIdAndStatus(
            TENANT_ID, MAPPING_ID, ScheduleStatus.TENTATIVE_PENDING_PAYMENT)).thenReturn(3L);

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        assertNoSendAttempted();
    }

    @Test
    @DisplayName("완료로 실측 잔여가 임계값(1)과 같으면 ENDING_SOON 1회 발송 — mapping.remaining 이 달라도 무관")
    void endingSoon_actualRemainingEqualsThreshold_sendsOnce() {
        givenMapping(MAPPING_ID, 4, 0);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);
        verify(dispatchHelper, times(1)).dispatchSms(eq(PHONE), anyString());
        verify(scheduleRepository).countByTenantIdAndMappingIdAndStatus(
            TENANT_ID, MAPPING_ID, ScheduleStatus.COMPLETED);
    }

    @Test
    @DisplayName("실측 재조회는 count(COMPLETED) 만 사용 — mapping.remainingSessions 를 읽지 않아도 동일 결과")
    void endingSoon_decisionIgnoresMappingRemainingField() {
        ConsultantClientMapping mapping = givenMapping(MAPPING_ID, 4, 3);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(mapping.getRemainingSessions()).isEqualTo(3);
        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);
    }

    @Test
    @DisplayName("문구·변수의 remainingSessions == total - completed (SMS static fallback)")
    void endingSoon_smsBodyUsesActualRemaining() {
        properties.setAlimtalkEnabled(false);
        givenMapping(MAPPING_ID, 5, 0);
        givenCompletedCount(MAPPING_ID, 3L);
        givenThreshold(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING, 2);

        service.dispatchSessionEndingSoon(MAPPING_ID);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(dispatchHelper).dispatchSms(eq(PHONE), body.capture());
        assertThat(body.getValue()).contains("마지막 2회기").doesNotContain("마지막 1회기");
    }

    @Test
    @DisplayName("알림톡 변수 remainingSessions == total - completed")
    void endingSoon_alimtalkVariableUsesActualRemaining() {
        properties.setAlimtalkEnabled(true);
        when(templateMappingResolver.resolveSolapiTemplateId(eq(TENANT_ID), anyString()))
            .thenReturn(ALIMTALK_TEMPLATE_ID);
        when(dispatchHelper.dispatchAlimtalk(eq(PHONE), anyString(), anyMap()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, "G", "M"));
        givenMapping(MAPPING_ID, 4, 2);
        givenCompletedCount(MAPPING_ID, 3L);

        service.dispatchSessionEndingSoon(MAPPING_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> params = ArgumentCaptor.forClass(Map.class);
        verify(dispatchHelper).dispatchAlimtalk(eq(PHONE), anyString(), params.capture());
        assertThat(params.getValue())
            .containsEntry(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS, "1");
    }

    @Test
    @DisplayName("공통코드 임계값 변경 시 트리거 변경 — 임계 1 에서는 skip, 2 로 바꾸면 발송")
    void endingSoon_thresholdChangeChangesTrigger() {
        givenMapping(MAPPING_ID, 5, 0);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome withOne = service.dispatchSessionEndingSoon(MAPPING_ID);
        assertThat(withOne.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());

        givenThreshold(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING, 2);
        DispatchOutcome withTwo = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(withTwo.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);
        verify(dispatchHelper, times(1)).dispatchSms(eq(PHONE), anyString());
    }

    @Test
    @DisplayName("최소 total 미만(total=2, remaining 실측=1) → TOTAL_BELOW_MIN skip")
    void endingSoon_totalBelowMin_skips() {
        givenMapping(MAPPING_ID, 2, 1);
        givenCompletedCount(MAPPING_ID, 1L);

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_TOTAL_BELOW_MIN);
        assertNoSendAttempted();
    }

    @Test
    @DisplayName("임계값 공통코드 없음 → 기본값 없이 skip (THRESHOLD_CODE_MISSING), throw 미전파")
    void endingSoon_thresholdCodeMissing_skips() {
        when(commonCodeService.getTenantCodeByGroupAndValue(
            eq(TENANT_ID),
            eq(NotificationBatchThresholdCodes.CODE_GROUP),
            eq(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING)))
            .thenReturn(Optional.empty());
        when(commonCodeService.getCoreCodeByGroupAndValue(
            eq(NotificationBatchThresholdCodes.CODE_GROUP),
            eq(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING)))
            .thenReturn(Optional.empty());
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_CODE_MISSING);
        assertNoSendAttempted();
        verify(commonCodeService, never()).getCommonCodeByGroupAndValue(anyString(), anyString());
        assertThat(logAppender.list.stream()
            .filter(e -> e.getLevel() == ch.qos.logback.classic.Level.WARN)
            .map(ILoggingEvent::getFormattedMessage)
            .anyMatch(m -> m.contains("알림 임계값 공통코드 없음")
                && m.contains(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING))).isTrue();
    }

    @Test
    @DisplayName("임계값은 extra_data.value 가 없으면 code_label 정수로 읽는다")
    void endingSoon_thresholdFallsBackToCodeLabel() {
        CommonCode labelOnly = CommonCode.builder()
            .codeGroup(NotificationBatchThresholdCodes.CODE_GROUP)
            .codeValue(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING)
            .codeLabel("2").koreanName("x").build();
        when(commonCodeService.getTenantCodeByGroupAndValue(
            eq(TENANT_ID),
            eq(NotificationBatchThresholdCodes.CODE_GROUP),
            eq(NotificationBatchThresholdCodes.ENDING_SOON_REMAINING)))
            .thenReturn(Optional.of(labelOnly));
        givenMapping(MAPPING_ID, 5, 0);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);
    }

    @Test
    @DisplayName("멱등: 중복 complete(동일 매핑 재호출)·취소 후 재예약 후 재완료 → 발송 1회")
    void endingSoon_duplicateCompletionsSendOnce() {
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome first = service.dispatchSessionEndingSoon(MAPPING_ID);
        assertThat(first.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);

        // 이후 동일 (template, MAPPING, mappingId, client) 멱등 로그 존재.
        when(sendLogRepository.existsByIdempotencyKey(
            eq(TENANT_ID), eq(BatchNotificationTemplateCodes.SESSION_ENDING_SOON),
            eq(BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING), eq(MAPPING_ID), eq(CLIENT_ID)))
            .thenReturn(true);
        when(sendLogRepository.findByIdempotencyKey(
            eq(TENANT_ID), eq(BatchNotificationTemplateCodes.SESSION_ENDING_SOON),
            eq(BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING), eq(MAPPING_ID), eq(CLIENT_ID)))
            .thenReturn(Optional.of(buildLog()));

        DispatchOutcome second = service.dispatchSessionEndingSoon(MAPPING_ID);
        DispatchOutcome third = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(second.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_DUPLICATE);
        assertThat(third.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_DUPLICATE);
        verify(dispatchHelper, times(1)).dispatchSms(eq(PHONE), anyString());
    }

    @Test
    @DisplayName("skip 로그는 tenantId·mappingId·total·completed·reason 만 — 전화·이름 PII 없음")
    void skipLog_containsNoPii() {
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 1L);

        service.dispatchSessionEndingSoon(MAPPING_ID);

        List<String> messages = logAppender.list.stream()
            .map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(messages).anySatisfy(message -> assertThat(message)
            .contains("SESSION_ENDING_SOON skip: tenantId=" + TENANT_ID)
            .contains("mappingId=" + MAPPING_ID)
            .contains("total=4")
            .contains("completed=1")
            .contains("reason=" + BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET));
        assertThat(String.join("\n", messages))
            .doesNotContain(PHONE).doesNotContain(CLIENT_NAME).doesNotContain(CONSULTANT_NAME);
    }

    @Test
    @DisplayName("tenant 컨텍스트 없음 → TENANT_CONTEXT_MISSING, 조회·발송 없음")
    void endingSoon_noTenantContext_skips() {
        TenantContextHolder.clear();

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_TENANT_CONTEXT_MISSING);
        verify(mappingRepository, never()).findByTenantIdAndId(anyString(), anyLong());
        verify(scheduleRepository, never()).countByTenantIdAndMappingIdAndStatus(
            anyString(), anyLong(), any());
    }

    @Test
    @DisplayName("다른 테넌트 매핑 미조회 — 현재 tenant 범위로만 조회, 없으면 TARGET_NOT_FOUND")
    void endingSoon_otherTenantMappingNotRead() {
        ConsultantClientMapping foreign = mapping(MAPPING_ID, 4, 1, TENANT_ID_B);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID_B, MAPPING_ID))
            .thenReturn(Optional.of(foreign));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.empty());

        DispatchOutcome outcome = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_TARGET_NOT_FOUND);
        verify(mappingRepository, never()).findByTenantIdAndId(eq(TENANT_ID_B), anyLong());
        verify(scheduleRepository, never()).countByTenantIdAndMappingIdAndStatus(
            eq(TENANT_ID_B), anyLong(), any());
        assertNoSendAttempted();
    }

    // ------------------------------------------------------------------ 취소·재예약·일정 변경·노쇼

    @Test
    @DisplayName("마지막 직전 회차 예약 후 취소: mapping.remaining=1 이어도 완료 수 불변 → ENDING_SOON 발송 0")
    void endingSoon_lastSessionBookedThenCancelled_sendsNothing() {
        // total=4, 완료 2, 3회차 예약(차감 → remaining=1) 후 취소: 완료 수는 그대로 2.
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 2L);

        DispatchOutcome ending = service.dispatchSessionEndingSoon(MAPPING_ID);
        DispatchOutcome renew = service.dispatchSessionRenewPrompt(MAPPING_ID);

        assertThat(ending.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        assertThat(renew.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        assertNoSendAttempted();
    }

    @Test
    @DisplayName("마지막 회차 예약 후 취소: mapping.remaining=0 이어도 완료 3 → RENEW_PROMPT 발송 0")
    void renewPrompt_lastSessionBookedThenCancelled_sendsNothing() {
        properties.setAlimtalkEnabled(true);
        givenMapping(MAPPING_ID, 4, 0);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome renew = service.dispatchSessionRenewPrompt(MAPPING_ID);

        assertThat(renew.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        verify(dispatchHelper, never()).dispatchAlimtalk(anyString(), anyString(), anyMap());
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
    }

    @Test
    @DisplayName("취소 → 재예약 → 완료: 취소 시점 평가는 skip, 재예약 일정이 완료되면 1회만 발송, 이후 중복 호출은 멱등 skip")
    void endingSoon_cancelThenRebookThenComplete_sendsOnce() {
        givenMapping(MAPPING_ID, 4, 1);
        // 3회차를 예약했다가 취소 — 완료 2 → 발송 조건 불일치.
        givenCompletedCount(MAPPING_ID, 2L);
        DispatchOutcome afterCancel = service.dispatchSessionEndingSoon(MAPPING_ID);
        assertThat(afterCancel.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());

        // 재예약한 3회차가 완료 — 완료 3, 실측 잔여 1 → 발송.
        givenCompletedCount(MAPPING_ID, 3L);
        DispatchOutcome afterComplete = service.dispatchSessionEndingSoon(MAPPING_ID);
        assertThat(afterComplete.status()).isEqualTo(DispatchOutcome.Status.SMS_ONLY_SENT);

        // 이후 같은 완료 훅이 다시 불려도(중복 완료·재저장) 멱등 로그로 skip.
        when(sendLogRepository.existsByIdempotencyKey(
            eq(TENANT_ID), eq(BatchNotificationTemplateCodes.SESSION_ENDING_SOON),
            eq(BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING), eq(MAPPING_ID), eq(CLIENT_ID)))
            .thenReturn(true);
        when(sendLogRepository.findByIdempotencyKey(
            eq(TENANT_ID), eq(BatchNotificationTemplateCodes.SESSION_ENDING_SOON),
            eq(BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING), eq(MAPPING_ID), eq(CLIENT_ID)))
            .thenReturn(Optional.of(buildLog()));
        DispatchOutcome duplicate = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(duplicate.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_DUPLICATE);
        verify(dispatchHelper, times(1)).dispatchSms(eq(PHONE), anyString());
    }

    @Test
    @DisplayName("일정 일시만 변경 후 재평가: 멱등 키에 일정 슬롯이 없어 같은 매핑에 중복 발송 0")
    void endingSoon_slotChangeOnly_doesNotDuplicate() {
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 3L);
        service.dispatchSessionEndingSoon(MAPPING_ID);
        when(sendLogRepository.existsByIdempotencyKey(
            eq(TENANT_ID), eq(BatchNotificationTemplateCodes.SESSION_ENDING_SOON),
            eq(BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING), eq(MAPPING_ID), eq(CLIENT_ID)))
            .thenReturn(true);
        when(sendLogRepository.findByIdempotencyKey(
            eq(TENANT_ID), eq(BatchNotificationTemplateCodes.SESSION_ENDING_SOON),
            eq(BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING), eq(MAPPING_ID), eq(CLIENT_ID)))
            .thenReturn(Optional.of(buildLog()));

        DispatchOutcome afterSlotChange = service.dispatchSessionEndingSoon(MAPPING_ID);

        assertThat(afterSlotChange.status()).isEqualTo(DispatchOutcome.Status.SKIPPED_DUPLICATE);
        verify(dispatchHelper, times(1)).dispatchSms(eq(PHONE), anyString());
        verify(sendLogger, times(1)).logAttempt(eq(TENANT_ID),
            eq(BatchNotificationTemplateCodes.SESSION_ENDING_SOON),
            eq(BatchNotificationTemplateCodes.TARGET_TYPE_MAPPING), eq(MAPPING_ID), eq(CLIENT_ID),
            anyString());
    }

    @Test
    @DisplayName("노쇼는 COMPLETED 가 아니다: 집계는 COMPLETED 상태만 조회하고 NO_SHOW 상태는 존재하지 않으며 정책 상수는 false")
    void noShow_isNotCountedAsCompleted() {
        givenMapping(MAPPING_ID, 4, 1);
        givenCompletedCount(MAPPING_ID, 2L);

        service.dispatchSessionEndingSoon(MAPPING_ID);

        verify(scheduleRepository).countByTenantIdAndMappingIdAndStatus(
            TENANT_ID, MAPPING_ID, ScheduleStatus.COMPLETED);
        verify(scheduleRepository, never()).countByTenantIdAndMappingIdAndStatus(
            anyString(), anyLong(), eq(ScheduleStatus.CANCELLED));
        assertThat(java.util.Arrays.stream(ScheduleStatus.values()).map(Enum::name))
            .doesNotContain("NO_SHOW");
        assertThat(NotificationBatchThresholdCodes.NO_SHOW_COUNTS_AS_COMPLETED).isFalse();
        assertNoSendAttempted();
    }

    // ------------------------------------------------------------------ RENEW_PROMPT

    @Test
    @DisplayName("RENEW_PROMPT: 실측 잔여 0(total=4, completed=4) → 발송 (알림톡 미사용 시 SMS 폴백 금지 정책은 기존 유지)")
    void renewPrompt_actualRemainingZero_attemptsDispatch() {
        properties.setAlimtalkEnabled(true);
        when(templateMappingResolver.resolveSolapiTemplateId(eq(TENANT_ID), anyString()))
            .thenReturn(ALIMTALK_TEMPLATE_ID);
        when(dispatchHelper.dispatchAlimtalk(eq(PHONE), anyString(), anyMap()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, "G", "M"));
        givenMapping(MAPPING_ID, 4, 2);
        givenCompletedCount(MAPPING_ID, 4L);

        DispatchOutcome outcome = service.dispatchSessionRenewPrompt(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.ALIMTALK_SENT);
        verify(dispatchHelper, times(1)).dispatchAlimtalk(eq(PHONE), anyString(), anyMap());
    }

    @Test
    @DisplayName("RENEW_PROMPT: 마지막 회차가 예약만 됐고 완료 전(mapping.remaining=0, completed=3) → 발송 0")
    void renewPrompt_lastSessionOnlyBooked_doesNotSend() {
        properties.setAlimtalkEnabled(true);
        givenMapping(MAPPING_ID, 4, 0);
        givenCompletedCount(MAPPING_ID, 3L);

        DispatchOutcome outcome = service.dispatchSessionRenewPrompt(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_NOT_MET);
        verify(dispatchHelper, never()).dispatchAlimtalk(anyString(), anyString(), anyMap());
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
        verify(userPrivacyConsentRepository, never())
            .findLatestMarketingConsentByTenantIdAndUserId(anyString(), anyLong());
    }

    @Test
    @DisplayName("RENEW_PROMPT: 임계값 공통코드 없음 → THRESHOLD_CODE_MISSING skip, throw 미전파")
    void renewPrompt_thresholdCodeMissing_skips() {
        when(commonCodeService.getTenantCodeByGroupAndValue(
            eq(TENANT_ID),
            eq(NotificationBatchThresholdCodes.CODE_GROUP),
            eq(NotificationBatchThresholdCodes.RENEW_PROMPT_REMAINING)))
            .thenReturn(Optional.empty());
        when(commonCodeService.getCoreCodeByGroupAndValue(
            eq(NotificationBatchThresholdCodes.CODE_GROUP),
            eq(NotificationBatchThresholdCodes.RENEW_PROMPT_REMAINING)))
            .thenReturn(Optional.empty());
        givenMapping(MAPPING_ID, 4, 0);
        givenCompletedCount(MAPPING_ID, 4L);

        DispatchOutcome outcome = service.dispatchSessionRenewPrompt(MAPPING_ID);

        assertThat(outcome.errorCode())
            .isEqualTo(BatchNotificationTemplateCodes.ERROR_CODE_THRESHOLD_CODE_MISSING);
        verify(commonCodeService, never()).getCommonCodeByGroupAndValue(anyString(), anyString());
        assertNoSendAttempted();
    }

    @Test
    @DisplayName("RENEW_PROMPT: 임계값 변경(1) 시 실측 잔여 1 에서 트리거")
    void renewPrompt_thresholdChangeChangesTrigger() {
        properties.setAlimtalkEnabled(true);
        when(templateMappingResolver.resolveSolapiTemplateId(eq(TENANT_ID), anyString()))
            .thenReturn(ALIMTALK_TEMPLATE_ID);
        when(dispatchHelper.dispatchAlimtalk(eq(PHONE), anyString(), anyMap()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, "G", "M"));
        givenMapping(MAPPING_ID, 4, 0);
        givenCompletedCount(MAPPING_ID, 3L);
        givenThreshold(NotificationBatchThresholdCodes.RENEW_PROMPT_REMAINING, 1);

        DispatchOutcome outcome = service.dispatchSessionRenewPrompt(MAPPING_ID);

        assertThat(outcome.status()).isEqualTo(DispatchOutcome.Status.ALIMTALK_SENT);
    }

    // ------------------------------------------------------------------ D-2 (예약 잔여 안내)

    @Test
    @DisplayName("D-2: schedule.mappingId 의 매핑 remainingSessions 사용 (consultant+client 최신 매핑 아님)")
    void d2_usesScheduleMappingId() {
        properties.setAlimtalkEnabled(true);
        when(templateMappingResolver.resolveSolapiTemplateId(eq(TENANT_ID), anyString()))
            .thenReturn(ALIMTALK_TEMPLATE_ID);
        when(dispatchHelper.dispatchAlimtalk(eq(PHONE), anyString(), anyMap()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, "G", "M"));
        Schedule schedule = buildSchedule(MAPPING_ID);
        givenScheduleAndUsers(schedule);
        givenMapping(MAPPING_ID, 10, 5);
        // 같은 상담사·내담자의 더 최신 매핑(잘못 고르면 9 가 나옴).
        ConsultantClientMapping latest = mapping(OTHER_MAPPING_ID, 10, 9, TENANT_ID);
        when(mappingRepository
            .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID)).thenReturn(List.of(latest));

        service.dispatchReservationReminderD2(SCHEDULE_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> params = ArgumentCaptor.forClass(Map.class);
        verify(dispatchHelper).dispatchAlimtalk(eq(PHONE), anyString(), params.capture());
        assertThat(params.getValue())
            .containsEntry(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS, "5");
        verify(mappingRepository, never())
            .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("D-2: mappingId 가 다른 테넌트 매핑이면 tenant 범위 조회 실패 → 0, 타 테넌트 미조회")
    void d2_mappingFromOtherTenantNotRead() {
        properties.setAlimtalkEnabled(true);
        when(templateMappingResolver.resolveSolapiTemplateId(eq(TENANT_ID), anyString()))
            .thenReturn(ALIMTALK_TEMPLATE_ID);
        when(dispatchHelper.dispatchAlimtalk(eq(PHONE), anyString(), anyMap()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, "G", "M"));
        givenScheduleAndUsers(buildSchedule(MAPPING_ID));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID_B, MAPPING_ID))
            .thenReturn(Optional.of(mapping(MAPPING_ID, 10, 7, TENANT_ID_B)));
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, MAPPING_ID))
            .thenReturn(Optional.empty());

        service.dispatchReservationReminderD2(SCHEDULE_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> params = ArgumentCaptor.forClass(Map.class);
        verify(dispatchHelper).dispatchAlimtalk(eq(PHONE), anyString(), params.capture());
        assertThat(params.getValue())
            .containsEntry(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS, "0");
        verify(mappingRepository, never()).findByTenantIdAndId(eq(TENANT_ID_B), anyLong());
    }

    @Test
    @DisplayName("D-2: mappingId 없는 일정만 기존 최신 매핑 폴백")
    void d2_withoutMappingIdFallsBackToLatestMapping() {
        properties.setAlimtalkEnabled(true);
        when(templateMappingResolver.resolveSolapiTemplateId(eq(TENANT_ID), anyString()))
            .thenReturn(ALIMTALK_TEMPLATE_ID);
        when(dispatchHelper.dispatchAlimtalk(eq(PHONE), anyString(), anyMap()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, "G", "M"));
        givenScheduleAndUsers(buildSchedule(null));
        ConsultantClientMapping latest = mapping(OTHER_MAPPING_ID, 10, 9, TENANT_ID);
        when(mappingRepository
            .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                TENANT_ID, CONSULTANT_ID, CLIENT_ID)).thenReturn(List.of(latest));

        service.dispatchReservationReminderD2(SCHEDULE_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> params = ArgumentCaptor.forClass(Map.class);
        verify(dispatchHelper).dispatchAlimtalk(eq(PHONE), anyString(), params.capture());
        assertThat(params.getValue())
            .containsEntry(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS, "9");
    }

    // ------------------------------------------------------------------ helpers

    private void assertNoSendAttempted() {
        verify(dispatchHelper, never()).dispatchSms(anyString(), anyString());
        verify(dispatchHelper, never()).dispatchAlimtalk(anyString(), anyString(), anyMap());
        verify(sendLogger, never()).logAttempt(anyString(), anyString(), anyString(),
            anyLong(), anyLong(), anyString());
    }

    private ConsultantClientMapping givenMapping(Long mappingId, int total, int remaining) {
        ConsultantClientMapping mapping = mapping(mappingId, total, remaining, TENANT_ID);
        when(mappingRepository.findByTenantIdAndId(TENANT_ID, mappingId))
            .thenReturn(Optional.of(mapping));
        return mapping;
    }

    private ConsultantClientMapping mapping(Long mappingId, int total, int remaining, String tenantId) {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
            .consultant(buildUser(CONSULTANT_ID, CONSULTANT_NAME, "01099998888"))
            .client(buildUser(CLIENT_ID, CLIENT_NAME, PHONE))
            .totalSessions(total)
            .remainingSessions(remaining)
            .usedSessions(total - remaining)
            .status(MappingStatus.ACTIVE)
            .startDate(LocalDateTime.now().minusDays(30))
            .endDate(LocalDateTime.of(2026, 12, 1, 18, 0))
            .build();
        mapping.setId(mappingId);
        mapping.setTenantId(tenantId);
        return mapping;
    }

    private void givenCompletedCount(Long mappingId, long completed) {
        when(scheduleRepository.countByTenantIdAndMappingIdAndStatus(
            TENANT_ID, mappingId, ScheduleStatus.COMPLETED)).thenReturn(completed);
    }

    private void givenThreshold(String codeValue, int value) {
        CommonCode code = CommonCode.builder()
            .codeGroup(NotificationBatchThresholdCodes.CODE_GROUP)
            .codeValue(codeValue)
            .codeLabel(String.valueOf(value))
            .koreanName(codeValue)
            .extraData("{\"value\":" + value + "}")
            .build();
        when(commonCodeService.getTenantCodeByGroupAndValue(
            eq(TENANT_ID), eq(NotificationBatchThresholdCodes.CODE_GROUP), eq(codeValue)))
            .thenReturn(Optional.of(code));
        when(commonCodeService.getCoreCodeByGroupAndValue(
            eq(NotificationBatchThresholdCodes.CODE_GROUP), eq(codeValue)))
            .thenReturn(Optional.of(code));
    }

    private void givenScheduleAndUsers(Schedule schedule) {
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID))
            .thenReturn(Optional.of(schedule));
        when(userRepository.findByTenantIdAndIdIgnoringDeleted(TENANT_ID, CLIENT_ID))
            .thenReturn(Optional.of(buildUser(CLIENT_ID, CLIENT_NAME, PHONE)));
        when(userRepository.findByTenantIdAndIdIgnoringDeleted(TENANT_ID, CONSULTANT_ID))
            .thenReturn(Optional.of(buildUser(CONSULTANT_ID, CONSULTANT_NAME, "01099998888")));
    }

    private Schedule buildSchedule(Long mappingId) {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setTenantId(TENANT_ID);
        schedule.setMappingId(mappingId);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setDate(LocalDate.now().plusDays(3));
        schedule.setStartTime(LocalTime.of(14, 30));
        schedule.setEndTime(LocalTime.of(15, 30));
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

    private void givenIdempotencyNotExists() {
        when(sendLogRepository.existsByIdempotencyKey(
            anyString(), anyString(), anyString(), anyLong(), anyLong())).thenReturn(false);
        when(sendLogRepository.existsByIdempotencyKeyAnyTemplateAndSentAtRange(
            anyString(), any(), anyString(), anyLong(), anyLong(), any(), any())).thenReturn(false);
    }

    private void givenLoggerInsertSucceeds() {
        NotificationBatchSendLog logEntry = buildLog();
        when(sendLogger.logAttempt(anyString(), anyString(), anyString(),
            anyLong(), anyLong(), anyString())).thenReturn(logEntry);
        when(sendLogger.logAttempt(anyString(), anyString(), anyString(),
            anyLong(), anyLong(), anyString(), anyString())).thenReturn(logEntry);
    }

    private void givenSmsDispatchSuccess() {
        when(dispatchHelper.dispatchSms(eq(PHONE), anyString()))
            .thenReturn(new NotificationDispatchHelper.DispatchResult(true, null, null, null, null));
    }

    private NotificationBatchSendLog buildLog() {
        NotificationBatchSendLog log = NotificationBatchSendLog.builder()
            .templateCode("TEST")
            .targetType("MAPPING")
            .targetId(MAPPING_ID)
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
