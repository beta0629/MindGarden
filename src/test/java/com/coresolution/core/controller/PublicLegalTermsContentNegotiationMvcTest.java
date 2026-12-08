package com.coresolution.core.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.service.PublicConsultationPackageService;
import com.coresolution.consultation.service.PublicCounselingServiceGuideService;
import com.coresolution.core.repository.TenantRepository;
import com.coresolution.core.service.PlatformLegalCopyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * {@code GET /legal/terms} (produces text/html) 콘텐츠 협상 — JSON 만 수락하는 요청은 500 이 아닌 406.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("PublicLegalHtmlController — /legal/terms Accept 협상")
class PublicLegalTermsContentNegotiationMvcTest {

    private static final String TERMS_PATH = "/legal/terms";

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        PublicLegalHtmlController controller = new PublicLegalHtmlController(
                new PlatformLegalCopyService(),
                mock(PublicConsultationPackageService.class),
                mock(PublicCounselingServiceGuideService.class),
                mock(TenantRepository.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("Accept: application/json → 406 (500 아님)")
    void acceptJson_returns406() throws Exception {
        MvcResult result = mockMvc.perform(get(TERMS_PATH).accept(MediaType.APPLICATION_JSON))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(406);
    }

    @Test
    @DisplayName("Accept: text/html → 200 text/html")
    void acceptHtml_returns200() throws Exception {
        MvcResult result = mockMvc.perform(get(TERMS_PATH).accept(MediaType.TEXT_HTML))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_HTML_VALUE);
    }

    @Test
    @DisplayName("Accept 미지정(*/*) → 200")
    void acceptAny_returns200() throws Exception {
        MvcResult result = mockMvc.perform(get(TERMS_PATH)).andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
    }
}
