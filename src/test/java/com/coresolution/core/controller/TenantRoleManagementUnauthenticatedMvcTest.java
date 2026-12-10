package com.coresolution.core.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 테넌트 역할 API — 미인증 401 (필터 체인 포함).
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("TenantRoleManagement — 미인증 401")
class TenantRoleManagementUnauthenticatedMvcTest {

    private static final String TENANT_HEADER = "tenant-role-anon";
    private static final String BASE_PATH = "/api/v1/tenant/roles";
    private static final String WRITE_BODY = "{\"nameKo\":\"스태프\"}";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("토큰 없이 GET/POST/PUT/DELETE 호출 시 401")
    void anonymous_allMethods_return401() throws Exception {
        assertThat(mockMvc.perform(get(BASE_PATH).header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).as("GET 401").isEqualTo(401);

        assertThat(mockMvc.perform(get(BASE_PATH + "/templates").header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).as("GET templates 401").isEqualTo(401);

        assertThat(mockMvc.perform(post(BASE_PATH)
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn().getResponse().getStatus()).as("POST 401").isEqualTo(401);

        assertThat(mockMvc.perform(put(BASE_PATH + "/role-x")
                        .header("X-Tenant-Id", TENANT_HEADER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WRITE_BODY))
                .andReturn().getResponse().getStatus()).as("PUT 401").isEqualTo(401);

        assertThat(mockMvc.perform(delete(BASE_PATH + "/role-x")
                        .header("X-Tenant-Id", TENANT_HEADER))
                .andReturn().getResponse().getStatus()).as("DELETE 401").isEqualTo(401);
    }
}
