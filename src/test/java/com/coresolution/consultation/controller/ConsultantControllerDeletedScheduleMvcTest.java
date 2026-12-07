package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.ConsultantService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 삭제된 ConsultantController schedule POST/PUT/DELETE 경로 미매핑 회귀 (HTTP 404/405).
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@DisplayName("ConsultantController — 삭제된 schedule 경로 미매핑")
class ConsultantControllerDeletedScheduleMvcTest {

    private static final String TENANT_ID = "tenant-consultant-deleted-schedule";
    private static final long CONSULTANT_ID = 30L;
    private static final String BASE = "/api/v1/consultants/" + CONSULTANT_ID + "/schedule";

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ConsultantController controller = new ConsultantController(
                mock(ConsultantService.class),
                new ClientPathAccessGuard(
                        mock(ConsultantClientMappingRepository.class), mock(UserRepository.class)));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST/PUT/DELETE /consultants/{id}/schedule — GET만 존재 → 405")
    void deletedConsultantScheduleBasePath_methodNotAllowed() throws Exception {
        MockHttpSession session = sessionWithAdmin();
        for (MockHttpServletRequestBuilder req : List.of(
                post(BASE).contentType(MediaType.APPLICATION_JSON).content("{}").session(session),
                put(BASE).contentType(MediaType.APPLICATION_JSON).content("{}").session(session),
                delete(BASE).session(session))) {
            MvcResult result = mockMvc.perform(req).andReturn();
            assertThat(result.getResponse().getStatus())
                    .as("resolved=%s", result.getResolvedException())
                    .isEqualTo(405);
        }
    }

    @Test
    @DisplayName("POST/PUT/DELETE /consultants/{id}/schedule/{sid} — NoHandlerFound → GEH 404")
    void deletedConsultantScheduleNested_notFound() throws Exception {
        MockHttpSession session = sessionWithAdmin();
        for (MockHttpServletRequestBuilder req : List.of(
                post(BASE + "/1").contentType(MediaType.APPLICATION_JSON).content("{}").session(session),
                put(BASE + "/1").contentType(MediaType.APPLICATION_JSON).content("{}").session(session),
                delete(BASE + "/1").session(session))) {
            MvcResult result = mockMvc.perform(req).andReturn();
            assertThat(result.getResponse().getStatus())
                    .as("삭제 nested schedule URL은 404(또는 405), 500 금지")
                    .isIn(404, 405);
            if (result.getResponse().getStatus() == 404) {
                assertThat(result.getResolvedException())
                        .isInstanceOfAny(
                                NoResourceFoundException.class,
                                org.springframework.web.servlet.NoHandlerFoundException.class);
            }
        }
    }

    private static MockHttpSession sessionWithAdmin() {
        User caller = new User();
        caller.setId(1L);
        caller.setRole(UserRole.ADMIN);
        caller.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, caller);
        session.setAttribute(SessionConstants.TENANT_ID, TENANT_ID);
        return session;
    }
}
