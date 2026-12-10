package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.coresolution.consultation.service.portone.PortOnePaymentWebhookService;
import com.coresolution.consultation.service.portone.PortOneV2WebhookConstants;

/**
 * 공개면 축소 회귀 — PortOne 웹훅·ops/plans HTTP 메서드 제한.
 *
 * @author CoreSolution
 * @since 2026-12-08
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("공개 permitAll 축소 — 웹훅·ops/plans")
class PublicPermitAllNarrowingMvcTest {

    private static final String DUMMY_TENANT = "public-permitall-narrowing";
    private static final String PORTONE_V2 = PortOneV2WebhookConstants.WEBHOOK_REQUEST_PATH;
    private static final String OTHER_WEBHOOK = "/api/v1/payments/webhooks/other";
    private static final String PLANS_ACTIVE = "/api/v1/ops/plans/active";
    private static final String PLANS_BY_ID = "/api/v1/ops/plans/plan-probe-1";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PortOnePaymentWebhookService portOnePaymentWebhookService;

    @Test
    @DisplayName("POST PortOne V2 웹훅 미인증 → 401/403 아님 (컨트롤러 도달)")
    void portOneV2WebhookPost_withoutAuth_reachesController() throws Exception {
        when(portOnePaymentWebhookService.handleWebhook(any(), any(), any(), any()))
                .thenReturn(ResponseEntity.ok(Map.of("status", "ok")));

        mockMvc.perform(post(PORTONE_V2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk());

        verify(portOnePaymentWebhookService).handleWebhook(any(), any(), any(), any());
    }

    @Test
    @DisplayName("GET PortOne V2 웹훅 미인증 → 401 또는 403")
    void portOneV2WebhookGet_withoutAuth_rejected() throws Exception {
        int status = mockMvc.perform(get(PORTONE_V2)
                        .header("X-Tenant-Id", DUMMY_TENANT))
                .andReturn().getResponse().getStatus();

        assertThat(status).isIn(401, 403);
    }

    @Test
    @DisplayName("POST 기타 webhooks 하위 경로 미인증 → 401 또는 403")
    void otherWebhookPost_withoutAuth_rejected() throws Exception {
        int status = mockMvc.perform(post(OTHER_WEBHOOK)
                        .header("X-Tenant-Id", DUMMY_TENANT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andReturn().getResponse().getStatus();

        assertThat(status).isIn(401, 403);
    }

    @Test
    @DisplayName("GET /api/v1/ops/plans/active 미인증 → 401/403 아님")
    void opsPlansActiveGet_withoutAuth_remainsPublic() throws Exception {
        int status = mockMvc.perform(get(PLANS_ACTIVE)).andReturn().getResponse().getStatus();

        assertThat(status).isNotIn(401, 403);
    }

    @Test
    @DisplayName("POST/PUT/DELETE /api/v1/ops/plans/* 미인증 → 401 또는 403")
    void opsPlansMutations_withoutAuth_rejected() throws Exception {
        Integer[] statuses = {
            mockMvc.perform(post("/api/v1/ops/plans")
                            .header("X-Tenant-Id", DUMMY_TENANT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andReturn().getResponse().getStatus(),
            mockMvc.perform(put(PLANS_BY_ID)
                            .header("X-Tenant-Id", DUMMY_TENANT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andReturn().getResponse().getStatus(),
            mockMvc.perform(delete(PLANS_BY_ID)
                            .header("X-Tenant-Id", DUMMY_TENANT))
                    .andReturn().getResponse().getStatus()
        };

        assertThat(statuses).allSatisfy(code -> assertThat(code).isIn(401, 403));
    }
}
