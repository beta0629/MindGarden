package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ConsultantClientMappingResponse;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.util.AdminListPaging;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.util.PaginationUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;

/**
 * PR-L item10 — sessions-exhausted 페이징·username 제거·DTO 변환.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-L sessions-exhausted paging + no username")
class SessionsExhaustedPagingTest {

    private static final String TENANT_ID = "tenant-pr-l-exhausted";

    @Mock private AdminService adminService;
    @Mock private ClientPathAccessGuard clientPathAccessGuard;

    @InjectMocks private AdminController controller;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    @DisplayName("page/size 생략 시 기본 페이징 · keys mappings/count/page/size · username 없음")
    void defaultPaging_andNoUsernameKey() throws Exception {
        when(adminService.getSessionsExhaustedMappings()).thenReturn(sampleMappings(25));

        ResponseEntity<ApiResponse<Map<String, Object>>> response =
                controller.getSessionsExhaustedMappings(sessionOf(UserRole.ADMIN), null, null);
        Map<String, Object> data = response.getBody().getData();

        assertThat(data).containsKeys("mappings", "count", "page", "size");
        assertThat(data.get("count")).isEqualTo(25);
        assertThat(data.get("page")).isEqualTo(0);
        assertThat(data.get("size")).isEqualTo(PaginationUtils.DEFAULT_PAGE_SIZE);
        @SuppressWarnings("unchecked")
        List<ConsultantClientMappingResponse> page =
                (List<ConsultantClientMappingResponse>) data.get("mappings");
        assertThat(page).hasSize(PaginationUtils.DEFAULT_PAGE_SIZE);

        JsonNode json = objectMapper.valueToTree(data);
        assertThat(json.has("username")).isFalse();
        for (JsonNode item : json.get("mappings")) {
            assertThat(item.has("username")).isFalse();
            assertThat(item.path("packagePrice").asLong()).isPositive();
        }
    }

    @Test
    @DisplayName("명시 page/size · size 상한 200 · 페이지 밖은 빈 목록·count 유지")
    void explicitPaging_andCap() {
        when(adminService.getSessionsExhaustedMappings()).thenReturn(sampleMappings(25));

        Map<String, Object> second = controller
                .getSessionsExhaustedMappings(sessionOf(UserRole.STAFF), 1, 20)
                .getBody()
                .getData();
        assertThat(((List<?>) second.get("mappings"))).hasSize(5);
        assertThat(second.get("count")).isEqualTo(25);
        assertThat(second.get("page")).isEqualTo(1);
        assertThat(second.get("size")).isEqualTo(20);

        Map<String, Object> capped = controller
                .getSessionsExhaustedMappings(sessionOf(UserRole.ADMIN), 0, 100_000)
                .getBody()
                .getData();
        assertThat(capped.get("size")).isEqualTo(AdminListPaging.MAX_PAGE_SIZE);

        Map<String, Object> beyond = controller
                .getSessionsExhaustedMappings(sessionOf(UserRole.ADMIN), 9, 20)
                .getBody()
                .getData();
        assertThat(((List<?>) beyond.get("mappings"))).isEmpty();
        assertThat(beyond.get("count")).isEqualTo(25);
    }

    @Test
    @DisplayName("응답 항목은 ConsultantClientMappingResponse — raw entity/username 미포함")
    void returnsDtoNotRawEntity() {
        when(adminService.getSessionsExhaustedMappings()).thenReturn(sampleMappings(1));

        Map<String, Object> data = controller
                .getSessionsExhaustedMappings(sessionOf(UserRole.ADMIN), 0, 10)
                .getBody()
                .getData();
        Object first = ((List<?>) data.get("mappings")).get(0);
        assertThat(first).isInstanceOf(ConsultantClientMappingResponse.class);
        assertThat(first).isNotInstanceOf(ConsultantClientMapping.class);
    }

    private static List<ConsultantClientMapping> sampleMappings(int count) {
        List<ConsultantClientMapping> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ConsultantClientMapping mapping = new ConsultantClientMapping();
            mapping.setId(1000L + i);
            mapping.setPackagePrice(10_000L + i);
            mapping.setPaymentAmount(10_000L + i);
            mapping.setPaymentReference("ref-" + i);
            mapping.setStatus(ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED);
            User client = new User();
            client.setId(2000L + i);
            client.setUsername("secret-user-" + i);
            mapping.setClient(client);
            list.add(mapping);
        }
        return list;
    }

    private MockHttpSession sessionOf(UserRole role) {
        User user = new User();
        user.setId(role.isAdmin() ? 1L : 20L);
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }
}
