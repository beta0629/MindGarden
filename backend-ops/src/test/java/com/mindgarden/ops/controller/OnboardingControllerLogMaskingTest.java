package com.mindgarden.ops.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mindgarden.ops.controller.dto.OnboardingDecisionRequest;
import com.mindgarden.ops.controller.dto.OnboardingDecisionResponse;
import com.mindgarden.ops.domain.onboarding.OnboardingRequest;
import com.mindgarden.ops.domain.onboarding.OnboardingStatus;
import com.mindgarden.ops.service.onboarding.OnboardingService;
import com.mindgarden.ops.util.EmailLogMasking;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/**
 * F1 P3 — 온보딩 결정 저장 완료 로그에 관리자 계정 이메일 원문이 남지 않는다.
 */
@DisplayName("backend-ops OnboardingController — 결정 저장 로그 이메일 마스킹")
class OnboardingControllerLogMaskingTest {

    private static final String EMAIL = "new.admin@example.com";

    private OnboardingService service;
    private OnboardingController controller;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void setUp() {
        service = mock(OnboardingService.class);
        controller = new OnboardingController(service);
        logger = (Logger) LoggerFactory.getLogger(OnboardingController.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    private String logs() {
        StringBuilder sb = new StringBuilder();
        appender.list.forEach(e -> sb.append(e.getFormattedMessage()).append('\n'));
        return sb.toString();
    }

    @Test
    @DisplayName("결정 저장 완료 로그의 adminAccount 는 마스킹된다")
    void decide_masksAdminEmail() {
        UUID id = UUID.randomUUID();
        OnboardingRequest request = new OnboardingRequest();
        request.setStatus(OnboardingStatus.APPROVED);
        when(service.decideWithAdminInfo(any(), any(), any(), any(), any())).thenReturn(
            new OnboardingDecisionResponse(request,
                new OnboardingDecisionResponse.AdminAccountInfo(EMAIL, "tenant-a", "센터")));

        var response = controller.decide(id, "tenant-a",
            new OnboardingDecisionRequest(OnboardingStatus.APPROVED, "ops-actor", null));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(logs()).contains("결정 저장 완료");
        assertThat(logs()).doesNotContain(EMAIL);
        assertThat(logs()).contains(EmailLogMasking.maskForLog(EMAIL));
    }

    @Test
    @DisplayName("관리자 계정이 없으면 '없음' 을 남긴다")
    void decide_noAdminAccount() {
        OnboardingRequest request = new OnboardingRequest();
        request.setStatus(OnboardingStatus.REJECTED);
        when(service.decideWithAdminInfo(any(), any(), any(), any(), any()))
            .thenReturn(new OnboardingDecisionResponse(request, null));

        controller.decide(UUID.randomUUID(), "tenant-a",
            new OnboardingDecisionRequest(OnboardingStatus.REJECTED, "ops-actor", null));

        assertThat(logs()).contains("adminAccount=없음");
    }

    @Test
    @DisplayName("마스킹 규칙은 코어 EmailLogMasking 과 같다")
    void maskingRule() {
        assertThat(EmailLogMasking.maskForLog("jctdoys@gmail.com")).isEqualTo("j***@g***.com");
        assertThat(EmailLogMasking.maskForLog(EMAIL)).isEqualTo("n***@e***.com");
    }
}
