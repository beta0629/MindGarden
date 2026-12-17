package com.coresolution.core.controller.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.core.constants.SecurityRoleConstants;
import com.coresolution.core.dto.CustomErdGenerationRequest;
import com.coresolution.core.dto.ErdDiagramResponse;
import com.coresolution.core.service.ErdGenerationService;
import com.coresolution.core.service.ErdHistoryService;
import com.coresolution.core.service.ErdValidationReportService;
import com.coresolution.core.service.ErdValidationService;
import com.coresolution.core.service.SchemaService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * F1 P3 — ERD 수동 생성 요청 INFO 로그 4곳에 운영자 이메일 원문이 남지 않는다.
 */
@DisplayName("ErdOpsController — ERD 생성 요청 로그 이메일 마스킹")
class ErdOpsControllerLogMaskingTest {

    private static final String EMAIL = "ops.admin@example.com";

    private ErdGenerationService generationService;
    private ErdOpsController controller;
    private Authentication ops;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void setUp() {
        generationService = mock(ErdGenerationService.class);
        controller = new ErdOpsController(generationService, mock(ErdHistoryService.class),
            mock(ErdValidationService.class), mock(ErdValidationReportService.class), mock(SchemaService.class));
        ops = new UsernamePasswordAuthenticationToken(EMAIL, "n/a",
            List.of(new SimpleGrantedAuthority(SecurityRoleConstants.ROLE_OPS)));
        SecurityContextHolder.getContext().setAuthentication(ops);
        logger = (Logger) LoggerFactory.getLogger(ErdOpsController.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        when(generationService.generateFullSystemErd(any(), any())).thenReturn(new ErdDiagramResponse());
        when(generationService.generateTenantErd(any(), any(), any())).thenReturn(new ErdDiagramResponse());
        when(generationService.generateModuleErd(any(), any(), any())).thenReturn(new ErdDiagramResponse());
        when(generationService.generateCustomErd(any(), any(), any(), any(), any())).thenReturn(new ErdDiagramResponse());
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        SecurityContextHolder.clearContext();
    }

    private void assertMasked(String marker) {
        StringBuilder sb = new StringBuilder();
        appender.list.forEach(e -> sb.append(e.getFormattedMessage()).append('\n'));
        String logs = sb.toString();
        assertThat(logs).contains(marker);
        assertThat(logs).doesNotContain(EMAIL);
        assertThat(logs).contains(EmailLogMasking.maskForLog(EMAIL));
    }

    @Test
    @DisplayName("전체 시스템 ERD 생성 로그")
    void fullSystem() {
        controller.generateFullSystemErd("public", ops);
        assertMasked("전체 시스템 ERD 수동 생성 요청");
    }

    @Test
    @DisplayName("테넌트 ERD 생성 로그")
    void tenant() {
        controller.generateTenantErd("tenant-a", "public", ops);
        assertMasked("테넌트 ERD 수동 생성 요청");
    }

    @Test
    @DisplayName("모듈 ERD 생성 로그")
    void module() {
        controller.generateModuleErd("consultation", "public", ops);
        assertMasked("모듈 ERD 수동 생성 요청");
    }

    @Test
    @DisplayName("커스텀 ERD 생성 로그")
    void custom() {
        CustomErdGenerationRequest request = new CustomErdGenerationRequest();
        request.setTableNames(List.of("users"));
        request.setName("custom");
        controller.generateCustomErd(request, ops);
        assertMasked("커스텀 ERD 수동 생성 요청");
    }
}
