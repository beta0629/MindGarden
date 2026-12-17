package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.AlertRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;

/**
 * F1 P3 — 알림 목록 조회 실패 로그에 principal 이름(이메일) 원문이 남지 않는다.
 */
@DisplayName("AlertController — 실패 로그 이메일 마스킹")
class AlertControllerLogMaskingTest {

    static final String EMAIL = "alert.user@example.com";
    private static final String TENANT_ID = "tenant-alert-log";

    private AlertRepository alertRepository;
    private UserRepository userRepository;
    private AlertController controller;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void setUp() {
        alertRepository = mock(AlertRepository.class);
        userRepository = mock(UserRepository.class);
        controller = new AlertController(alertRepository, userRepository);
        logger = (Logger) LoggerFactory.getLogger(AlertController.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        TenantContextHolder.clear();
    }

    static String joined(List<ILoggingEvent> events) {
        StringBuilder sb = new StringBuilder();
        for (ILoggingEvent e : events) {
            sb.append(e.getFormattedMessage()).append('\n');
            for (IThrowableProxy t = e.getThrowableProxy(); t != null; t = t.getCause()) {
                sb.append(t.getClassName()).append(": ").append(t.getMessage()).append('\n');
            }
        }
        return sb.toString();
    }

    @Test
    @DisplayName("조회 실패 로그의 userId 자리는 마스킹된 이메일이다")
    void failureLog_masksEmail() {
        User user = new User();
        user.setId(9L);
        user.setTenantId(TENANT_ID);
        when(userRepository.findByTenantIdAndUserId(TENANT_ID, EMAIL)).thenReturn(Optional.of(user));
        when(alertRepository.findByTenantIdAndUserId(eq(TENANT_ID), eq(9L), any()))
            .thenThrow(new RuntimeException("db down"));
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(EMAIL);

        var response = controller.getAlerts(auth, 0, 10);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        String logs = joined(appender.list);
        assertThat(logs).contains("알림 목록 조회 실패");
        assertThat(logs).doesNotContain(EMAIL);
        assertThat(logs).contains(EmailLogMasking.maskForLog(EMAIL));
    }
}
