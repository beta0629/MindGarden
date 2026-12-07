package com.coresolution.consultation.service.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.NotificationChannelPreferenceCode;
import com.coresolution.consultation.constant.NotificationPhysicalChannel;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.AlertRepository;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.service.KakaoAlimTalkService;
import com.coresolution.consultation.service.NotificationService.NotificationPriority;
import com.coresolution.consultation.service.SmsAuthService;
import com.coresolution.consultation.service.SmsTemplateService;
import com.coresolution.consultation.service.TenantKakaoAlimtalkSettingsService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContextHolder;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 알림톡 실패 시 {@link SmsAuthService#sendNotificationMessage} SMS 폴백 경로 검증.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("NotificationServiceImpl SMS 폴백")
class NotificationServiceImplSmsFallbackTest {

    private static final String TENANT_ID = UUID.randomUUID().toString();

    @Mock
    private KakaoAlimTalkService kakaoAlimTalkService;
    @Mock
    private CommonCodeRepository commonCodeRepository;
    @Mock
    private CommonCodeService commonCodeService;
    @Mock
    private SmsAuthService smsAuthService;
    @Mock
    private SmsTemplateService smsTemplateService;
    @Mock
    private EmailService emailService;
    @Mock
    private AlertRepository alertRepository;
    @Mock
    private PersonalDataEncryptionUtil encryptionUtil;
    @Mock
    private TenantKakaoAlimtalkSettingsService tenantKakaoAlimtalkSettingsService;
    @Mock
    private NotificationChannelPreferenceResolutionService channelPreferenceResolutionService;
    @Mock
    private NotificationBatchSendLogger sendLogger;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    @BeforeEach
    void setTenant() {
        TenantContextHolder.setTenantId(TENANT_ID);
        when(channelPreferenceResolutionService.resolveDeliveryOrder(
                any(NotificationChannelPreferenceCode.class),
                any(NotificationPriority.class),
                anyBoolean(),
                anyBoolean(),
                nullable(String.class)))
            .thenReturn(List.of(NotificationPhysicalChannel.KAKAO, NotificationPhysicalChannel.SMS));
        when(kakaoAlimTalkService.sendAlimTalk(anyString(), anyString(), anyString(), any())).thenReturn(false);
        when(smsAuthService.sendNotificationMessage(anyString(), anyString())).thenReturn(true);
        // SmsTemplateService 가 SSOT — DB 시드 미존재 시 빈 Optional → buildSmsMessage null → SMS skip.
        when(smsTemplateService.renderForType(anyString(), nullable(String.class), any(), any()))
            .thenReturn(java.util.Optional.empty());
        // 2단계 게이트(글로벌 + 종목별, V20260603_002 + SmsDispatchFlagKeys) — 본 테스트군은 게이트 ON
        // 시나리오만 검증하므로 default ON 으로 stub. 게이트 OFF 회귀는 별도 테스트에서 override.
        when(smsTemplateService.isAutoDispatchEnabledFor(anyString(), nullable(String.class)))
            .thenReturn(true);
        when(smsTemplateService.isGlobalAutoDispatchEnabled()).thenReturn(true);
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("Task 8 — SMS_TEMPLATE row 부재 시 SMS 발송 skip (의미 없는 fallback 차단)")
    void sendPaymentCompleted_whenSmsTemplateMissing_skipsSms() {
        User user = userWithPhone();
        // setTenant 에서 SmsTemplateService.renderForType 가 Optional.empty 를 반환 — row 미시드 시나리오.

        notificationService.sendPaymentCompleted(user, 500_000L, "10회 패키지", "김상담");

        // 알림톡은 실패(setTenant에서 false 반환), SMS 는 buildSmsMessage=null → 발송 skip.
        verify(smsAuthService, never()).sendNotificationMessage(anyString(), anyString());
    }

    @Test
    @DisplayName("SMS_GATE — 글로벌 OFF 면 시드가 있어도 SMS 자동 발송 skip ([SMS_GATE] 로그 흔적)")
    void sendPaymentCompleted_whenGateGlobalOff_skipsSmsEvenIfTemplateExists() {
        User user = userWithPhone();
        // 시드가 있어도 게이트가 차단하면 SMS 자동 발송은 발생하지 않아야 한다.
        when(smsTemplateService.renderForType(eq("PAYMENT_COMPLETED"), eq(TENANT_ID), any(), any()))
            .thenReturn(java.util.Optional.of("결제 완료"));
        when(smsTemplateService.isAutoDispatchEnabledFor(eq("PAYMENT_COMPLETED"), eq(TENANT_ID)))
            .thenReturn(false);
        when(smsTemplateService.isGlobalAutoDispatchEnabled()).thenReturn(false);

        notificationService.sendPaymentCompleted(user, 500_000L, "10회 패키지", "김상담");

        verify(smsAuthService, never()).sendNotificationMessage(anyString(), anyString());
    }

    @Test
    @DisplayName("Task 8 회귀 — SMS_TEMPLATE row 존재 시 SMS 정상 발송 (named 변수 + positional 호환)")
    void sendPaymentCompleted_whenSmsTemplateExists_sendsSms() {
        User user = userWithPhone();
        when(smsTemplateService.renderForType(eq("PAYMENT_COMPLETED"), eq(TENANT_ID), any(), any()))
            .thenReturn(java.util.Optional.of("결제가 완료되었습니다. 금액 500,000원, 패키지 10회 패키지, 상담사 김상담"));

        notificationService.sendPaymentCompleted(user, 500_000L, "10회 패키지", "김상담");

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsAuthService).sendNotificationMessage(eq("01000000000"), bodyCaptor.capture());
        Assertions.assertThat(bodyCaptor.getValue())
            .doesNotContain("[마인드가든]")
            .contains("결제가 완료되었습니다");
    }

    @Test
    @DisplayName("clientName 일괄 주입 — 본문에 {{clientName}} 자리표시자가 있으면 수신자 이름이 채워진다 (CONSULTATION_CONFIRMED)")
    void sendConsultationConfirmed_injectsRecipientName() {
        User user = userWithPhone();
        ArgumentCaptor<java.util.Map<String, String>> varCaptor =
            ArgumentCaptor.forClass(java.util.Map.class);
        when(smsTemplateService.renderForType(
                eq("CONSULTATION_CONFIRMED"), eq(TENANT_ID), varCaptor.capture(), any()))
            .thenReturn(java.util.Optional.of("렌더 결과"));

        notificationService.sendConsultationConfirmed(user, "김상담", "2026-06-15", "14:00");

        java.util.Map<String, String> variables = varCaptor.getValue();
        Assertions.assertThat(variables)
            .containsEntry("clientName", "client")
            .containsEntry("consultantName", "김상담")
            .containsEntry("consultationDate", "2026-06-15")
            .containsEntry("consultationTime", "14:00");
    }

    @Test
    @DisplayName("발송 로그 — SMS 성공 시 알림 유형·수신자 단위 1행(마스킹 번호, 본문·변수 미전달), 알림톡 실패 후 폴백 표시")
    void sendPaymentCompleted_recordsSendLogWithoutBodyOrPlainPhone() {
        User user = userWithPhone();
        when(smsTemplateService.renderForType(eq("PAYMENT_COMPLETED"), eq(TENANT_ID), any(), any()))
            .thenReturn(java.util.Optional.of("결제가 완료되었습니다. 금액 500,000원"));

        notificationService.sendPaymentCompleted(user, 500_000L, "10회 패키지", "김상담");

        ArgumentCaptor<String> phoneCaptor = ArgumentCaptor.forClass(String.class);
        verify(sendLogger).recordEvent(eq(TENANT_ID), eq("PAYMENT_COMPLETED"), eq("NOTIFICATION"),
            eq(42L), eq(42L), phoneCaptor.capture(), eq("ALIMTALK"), eq(false), eq(false),
            eq("ALIMTALK_FAILED"));
        verify(sendLogger).recordEvent(eq(TENANT_ID), eq("PAYMENT_COMPLETED"), eq("NOTIFICATION"),
            eq(42L), eq(42L), phoneCaptor.capture(), eq("SMS"), eq(true), eq(true),
            org.mockito.ArgumentMatchers.isNull());
        Assertions.assertThat(phoneCaptor.getAllValues())
            .allSatisfy(masked -> Assertions.assertThat(masked)
                .isEqualTo("010****0000").doesNotContain("01000000000"));
    }

    @Test
    @DisplayName("발송 로그 — SMS_TEMPLATE 미시드로 SMS skip 시 SMS_SKIPPED 실패 행, 실제 발송 없음")
    void sendPaymentCompleted_whenSmsSkipped_recordsSkippedLog() {
        User user = userWithPhone();

        notificationService.sendPaymentCompleted(user, 500_000L, "10회 패키지", "김상담");

        verify(smsAuthService, never()).sendNotificationMessage(anyString(), anyString());
        verify(sendLogger).recordEvent(eq(TENANT_ID), eq("PAYMENT_COMPLETED"), eq("NOTIFICATION"),
            eq(42L), eq(42L), anyString(), eq("SMS"), eq(true), eq(false), eq("SMS_SKIPPED"));
    }

    @Test
    @DisplayName("발송 로그 — 알림톡 성공 시 ALIMTALK 성공 1행만 기록")
    void sendConsultationConfirmed_whenAlimtalkSucceeds_recordsSingleSuccessLog() {
        User user = userWithPhone();
        when(kakaoAlimTalkService.sendAlimTalk(anyString(), anyString(), anyString(), any())).thenReturn(true);

        notificationService.sendConsultationConfirmed(user, "김상담", "2026-06-15", "14:00");

        verify(sendLogger).recordEvent(eq(TENANT_ID), eq("CONSULTATION_CONFIRMED"), eq("NOTIFICATION"),
            eq(42L), eq(42L), anyString(), eq("ALIMTALK"), eq(false), eq(true),
            org.mockito.ArgumentMatchers.isNull());
        verify(sendLogger, org.mockito.Mockito.times(1)).recordEvent(anyString(), anyString(), anyString(),
            org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong(), anyString(),
            anyString(), anyBoolean(), anyBoolean(), nullable(String.class));
    }

    @Test
    @DisplayName("입금 확인 대기 알림 삭제 — NotificationType 에 DEPOSIT_PENDING_REMINDER 가 없다")
    void depositPendingReminderType_isRemoved() {
        Assertions.assertThat(java.util.Arrays.stream(
                com.coresolution.consultation.service.NotificationService.NotificationType.values())
            .map(Enum::name)).doesNotContain("DEPOSIT_PENDING_REMINDER");
    }

    private User userWithPhone() {
        User user = new User();
        user.setId(42L);
        user.setName("client");
        user.setSocialProvider("kakao");
        user.setPhone("cipher-phone");
        when(encryptionUtil.decrypt("cipher-phone")).thenReturn("01000000000");
        return user;
    }
}
