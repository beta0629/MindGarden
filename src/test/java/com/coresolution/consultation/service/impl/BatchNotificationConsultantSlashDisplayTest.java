package com.coresolution.consultation.service.impl;

import java.util.HashMap;
import java.util.Map;
import com.coresolution.consultation.config.BatchNotificationProperties;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.NotificationBatchSendLogRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserPrivacyConsentRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultantTitleResolver;
import com.coresolution.consultation.service.SmsTemplateService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContext;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.repository.TenantRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 배치 SMS — 상담사 직함 slash 표시 회귀 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("배치 알림 — consultantSlashDisplay")
class BatchNotificationConsultantSlashDisplayTest {

    private static final String TENANT_ID = "tenant-slash-001";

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
    @Mock private ConsultantTitleResolver consultantTitleResolver;

    private BatchNotificationDispatchServiceImpl service;

    @BeforeEach
    void setUp() {
        BatchNotificationProperties properties = new BatchNotificationProperties();
        properties.setSmsStaticFallbackEnabled(true);
        properties.setAlimtalkEnabled(false);
        service = new BatchNotificationDispatchServiceImpl(
            scheduleRepository, mappingRepository, userRepository,
            userPrivacyConsentRepository, sendLogRepository, sendLogger,
            dispatchHelper, templateMappingResolver, encryptionUtil, properties,
            tenantRepository, smsTemplateService, commonCodeService,
            consultantTitleResolver,
            java.time.Clock.systemUTC(),
            null);
        when(encryptionUtil.decrypt(any())).thenAnswer(inv -> inv.getArgument(0));
        TenantContext.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("직함 있으면 base params 에 이름/직함, 상담사 접미사 없음")
    void baseParams_withTitle_putsSlashDisplay() {
        User client = user(1L, "홍길동");
        User consultant = user(2L, "김상담");
        when(consultantTitleResolver.resolveTitleLabel(eq(TENANT_ID), eq(consultant)))
            .thenReturn("원장");

        @SuppressWarnings("unchecked")
        Map<String, String> params = ReflectionTestUtils.invokeMethod(
            service, "baseClientConsultantParams", client, consultant);

        assertThat(params.get(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME)).isEqualTo("김상담");
        assertThat(params.get(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE)).isEqualTo("원장");
        assertThat(params.get(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY))
            .isEqualTo("김상담/원장");
    }

    @Test
    @DisplayName("직함 없으면 이름만 — trailing slash 없음")
    void baseParams_withoutTitle_nameOnly() {
        User client = user(1L, "홍길동");
        User consultant = user(2L, "김상담");
        when(consultantTitleResolver.resolveTitleLabel(eq(TENANT_ID), eq(consultant)))
            .thenReturn("");

        @SuppressWarnings("unchecked")
        Map<String, String> params = ReflectionTestUtils.invokeMethod(
            service, "baseClientConsultantParams", client, consultant);

        assertThat(params.get(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY))
            .isEqualTo("김상담")
            .doesNotContain("/")
            .doesNotContain("상담사");
    }

    @Test
    @DisplayName("static fallback: 직함 있으면 slash, 상담사 접미사 없음 (SESSION_ENDING_SOON 포함)")
    void staticFallback_withTitle_usesSlashDisplay() {
        Map<String, String> vars = new HashMap<>();
        vars.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME, "김상담");
        vars.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE, "원장");
        vars.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY, "김상담/원장");
        vars.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_DATE, "2026-12-20");
        vars.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_TIME, "14:30");
        vars.put(BatchNotificationTemplateCodes.VAR_CLIENT_NAME, "홍길동");
        vars.put(BatchNotificationTemplateCodes.VAR_CONTACT_PHONE, "032-111-2222");
        vars.put(BatchNotificationTemplateCodes.VAR_REMAINING_SESSIONS, "1");

        String d2 = ReflectionTestUtils.invokeMethod(service, "staticFallbackSmsBody",
            BatchNotificationTemplateCodes.RESERVATION_REMINDER_D2, vars);
        assertThat(d2).contains("(김상담/원장)").doesNotContain("김상담 상담사");

        String welcome = ReflectionTestUtils.invokeMethod(service, "staticFallbackSmsBody",
            BatchNotificationTemplateCodes.CLIENT_WELCOME_FIRST, vars);
        assertThat(welcome)
            .contains("김상담님과")
            .doesNotContain("김상담/원장와")
            .doesNotContain("원장와")
            .doesNotContain("원장과")
            .doesNotContain("김상담 상담사")
            .isEqualTo("홍길동님, 마인드가든에 오신 것을 환영합니다. 김상담님과 함께 시작합니다. 문의: 032-111-2222");

        String ending = ReflectionTestUtils.invokeMethod(service, "staticFallbackSmsBody",
            BatchNotificationTemplateCodes.SESSION_ENDING_SOON, vars);
        assertThat(ending)
            .contains("(김상담/원장)")
            .doesNotContain("상담사")
            .isEqualTo("패키지 마지막 1회기가 남았습니다. (김상담/원장) 좋은 마무리 되시길 바랍니다.");
    }

    @Test
    @DisplayName("static fallback: 직함 없으면 이름만 — 빈 괄호/trailing slash 없음")
    void staticFallback_withoutTitle_nameOnlyNoTrailingSlash() {
        Map<String, String> vars = new HashMap<>();
        vars.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME, "김상담");
        vars.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE, "");
        vars.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY, "김상담");
        vars.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_DATE, "2026-12-20");
        vars.put(BatchNotificationTemplateCodes.VAR_SCHEDULE_TIME, "14:30");

        String body = ReflectionTestUtils.invokeMethod(service, "staticFallbackSmsBody",
            BatchNotificationTemplateCodes.RESERVATION_IMMEDIATE_SINGLE, vars);

        assertThat(body).contains("(김상담)").doesNotContain("김상담/").doesNotContain("()/").doesNotContain("[]");
    }

    private static User user(Long id, String name) {
        User user = new User();
        user.setId(id);
        user.setName(name);
        return user;
    }
}
