package com.coresolution.consultation.service.impl;

import java.util.Map;
import java.util.Optional;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.AlertRepository;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.service.KakaoAlimTalkService;
import com.coresolution.consultation.service.SmsAuthService;
import com.coresolution.consultation.service.SmsTemplateService;
import com.coresolution.consultation.service.TenantKakaoAlimtalkSettingsService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.util.SmsTemplateRenderer;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * NotificationService SMS 변수 — consultantSlashDisplay 회귀.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("NotificationServiceImpl — consultantSlashDisplay SMS 변수")
class NotificationServiceConsultantSlashDisplayTest {

    private static final String TENANT_ID = "tenant-notif-slash";
    private static final String PHONE = "01099998888";

    @Mock private KakaoAlimTalkService kakaoAlimTalkService;
    @Mock private CommonCodeRepository commonCodeRepository;
    @Mock private CommonCodeService commonCodeService;
    @Mock private SmsAuthService smsAuthService;
    @Mock private SmsTemplateService smsTemplateService;
    @Mock private EmailService emailService;
    @Mock private AlertRepository alertRepository;
    @Mock private PersonalDataEncryptionUtil encryptionUtil;
    @Mock private TenantKakaoAlimtalkSettingsService tenantKakaoAlimtalkSettingsService;
    @Mock private NotificationChannelPreferenceResolutionService channelPreferenceResolutionService;
    @Mock private NotificationBatchSendLogger sendLogger;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        when(encryptionUtil.decrypt(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(smsTemplateService.isAutoDispatchEnabledFor(anyString(), anyString())).thenReturn(true);
        when(smsTemplateService.isGlobalAutoDispatchEnabled()).thenReturn(true);
        when(kakaoAlimTalkService.sendAlimTalk(anyString(), anyString(), anyString(), anyMap()))
            .thenReturn(false);
        when(smsAuthService.sendNotificationMessage(eq(PHONE), anyString())).thenReturn(true);
        when(channelPreferenceResolutionService.resolveDeliveryOrder(
                any(), any(), anyBoolean(), anyBoolean(), nullable(String.class)))
            .thenReturn(java.util.List.of(
                com.coresolution.consultation.constant.NotificationPhysicalChannel.SMS));
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("직함 있으면 SMS 본문에 이름/직함, 상담사 접미사 없음")
    void confirmed_withTitle_smsUsesSlashDisplay() {
        when(smsTemplateService.renderForType(eq("CONSULTATION_CONFIRMED"), eq(TENANT_ID), anyMap(), any()))
            .thenAnswer(inv -> Optional.of(SmsTemplateRenderer.renderNamed(
                "[마인드가든] {{consultationDate}} {{consultationTime}} {{consultantSlashDisplay}} 상담이 확정되었습니다.",
                inv.getArgument(2))));

        User client = client();
        notificationService.sendConsultationConfirmed(client, "김상담", "원장", "2026-12-20", "14:00");

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(smsAuthService).sendNotificationMessage(eq(PHONE), body.capture());
        assertThat(body.getValue()).contains("김상담/원장").doesNotContain("김상담 상담사");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> vars = ArgumentCaptor.forClass(Map.class);
        verify(smsTemplateService).renderForType(
            eq("CONSULTATION_CONFIRMED"), eq(TENANT_ID), vars.capture(), any());
        assertThat(vars.getValue().get(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME))
            .isEqualTo("김상담");
        assertThat(vars.getValue().get(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY))
            .isEqualTo("김상담/원장");
    }

    @Test
    @DisplayName("직함 없으면 이름만 — trailing slash 없음")
    void confirmed_withoutTitle_nameOnly() {
        when(smsTemplateService.renderForType(eq("CONSULTATION_CONFIRMED"), eq(TENANT_ID), anyMap(), any()))
            .thenAnswer(inv -> Optional.of(SmsTemplateRenderer.renderNamed(
                "[마인드가든] {{consultationDate}} {{consultationTime}} {{consultantSlashDisplay}} 상담이 확정되었습니다.",
                inv.getArgument(2))));

        notificationService.sendConsultationConfirmed(client(), "김상담", "2026-12-20", "14:00");

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(smsAuthService).sendNotificationMessage(eq(PHONE), body.capture());
        assertThat(body.getValue()).contains("김상담 상담이").doesNotContain("김상담/").doesNotContain("상담사");
    }

    private static User client() {
        User user = new User();
        user.setId(10L);
        user.setName("홍길동");
        user.setPhone(PHONE);
        user.setEmail("client@example.com");
        return user;
    }
}
