package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.ClientScheduleNoteRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultantAvailabilityService;
import com.coresolution.consultation.service.ConsultantDashboardService;
import com.coresolution.consultation.service.ConsultationRecordDraftService;
import com.coresolution.consultation.service.ConsultationRecordService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.InstitutionLinkConsultationLogWriteRouter;
import com.coresolution.consultation.service.RoleCommonCodeAuthorizationService;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.consultation.service.ScheduleService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * PUT·DELETE /schedules/consultant/{cid}/{sid} 핸들러 제거 회귀.
 * 컨트롤러 메서드 없음 + MockMvc 비성공(매핑 없음), 서비스 update/delete·회기 변경 없음.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleController — consultant PUT/DELETE 미매핑")
class ScheduleControllerConsultantMutateAuthzTest {

    private static final String TENANT_ID = "tenant-consultant-mutate-authz";
    private static final Long CONSULTANT_ID = 30L;
    private static final Long SCHEDULE_ID = 4001L;
    private static final String NESTED_URL =
            "/api/v1/schedules/consultant/" + CONSULTANT_ID + "/" + SCHEDULE_ID;

    @Mock private ScheduleService scheduleService;
    @Mock private AdminService adminService;
    @Mock private ConsultationRecordService consultationRecordService;
    @Mock private InstitutionLinkConsultationLogWriteRouter institutionLinkConsultationLogWriteRouter;
    @Mock private ConsultationRecordDraftService consultationRecordDraftService;
    @Mock private CommonCodeService commonCodeService;
    @Mock private RoleCommonCodeAuthorizationService roleCommonCodeAuthorizationService;
    @Mock private ConsultantAvailabilityService consultantAvailabilityService;
    @Mock private DynamicPermissionService dynamicPermissionService;
    @Mock private UserRepository userRepository;
    @Mock private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;
    @Mock private ObjectMapper objectMapper;
    @Mock private ConsultantDashboardService consultantDashboardService;
    @Mock private ClientScheduleNoteRepository clientScheduleNoteRepository;
    @Mock private ConsultantClientMappingRepository consultantClientMappingRepository;
    @Mock private AuditLogService auditLogService;

    @InjectMocks
    private ScheduleController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("updateConsultantSchedule·deleteConsultantSchedule 메서드가 컨트롤러에 없음")
    void nestedMutateMethodsRemoved() {
        assertThatThrownBy(() -> ScheduleController.class.getMethod(
                "updateConsultantSchedule", Long.class, Long.class, Map.class, HttpSession.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThatThrownBy(() -> ScheduleController.class.getMethod(
                "deleteConsultantSchedule", Long.class, Long.class, HttpSession.class))
                .isInstanceOf(NoSuchMethodException.class);
    }

    @Test
    @DisplayName("PUT nested consultant 경로 → 핸들러 없음·비성공, update·회기 변화 없음")
    void putNestedConsultantSchedule_unmapped() throws Exception {
        MvcResult result = mockMvc.perform(put(NESTED_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\"}")
                        .session(sessionOf(1L, UserRole.ADMIN)))
                .andReturn();

        assertUnmappedOrClientError(result);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
        verify(scheduleService, never()).findById(anyLong());
        verify(scheduleService, never()).deleteSchedule(anyLong());
        verify(consultantClientMappingRepository, never()).save(any());
        verify(consultantClientMappingRepository, never()).findById(anyLong());
    }

    @Test
    @DisplayName("DELETE nested consultant 경로 → 핸들러 없음·비성공, delete·회기 변화 없음")
    void deleteNestedConsultantSchedule_unmapped() throws Exception {
        MvcResult result = mockMvc.perform(delete(NESTED_URL)
                        .session(sessionOf(1L, UserRole.ADMIN)))
                .andReturn();

        assertUnmappedOrClientError(result);
        verify(scheduleService, never()).deleteSchedule(anyLong());
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
        verify(scheduleService, never()).findById(anyLong());
        verify(consultantClientMappingRepository, never()).save(any());
        verify(consultantClientMappingRepository, never()).findById(anyLong());
    }

    @Test
    @DisplayName("CONSULTANT 세션으로도 PUT nested → 미매핑, 서비스 미호출")
    void consultantPutNested_unmapped() throws Exception {
        MvcResult result = mockMvc.perform(put(NESTED_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}")
                        .session(sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)))
                .andReturn();

        assertUnmappedOrClientError(result);
        verify(scheduleService, never()).updateSchedule(anyLong(), any());
        verify(scheduleService, never()).deleteSchedule(anyLong());
    }

    /**
     * standalone MockMvc 에서 미매핑은 404/405 또는 {@link NoResourceFoundException} 기반 응답이 된다.
     * 성공(2xx)만 아니면 핸들러가 없음을 회귀로 본다.
     */
    private static void assertUnmappedOrClientError(MvcResult result) {
        int status = result.getResponse().getStatus();
        assertThat(status)
                .as("nested mutate must not succeed; status=%s resolved=%s",
                        status, result.getResolvedException())
                .isGreaterThanOrEqualTo(400);
        if (status == 404 || status == 405) {
            return;
        }
        Exception resolved = result.getResolvedException();
        assertThat(resolved)
                .as("non-404/405 should still be a missing-handler style exception")
                .isInstanceOfAny(
                        NoResourceFoundException.class,
                        org.springframework.web.HttpRequestMethodNotSupportedException.class,
                        org.springframework.web.servlet.NoHandlerFoundException.class);
    }

    private MockHttpSession sessionOf(Long userId, UserRole role) {
        User user = new User();
        user.setId(userId);
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        session.setAttribute(SessionConstants.TENANT_ID, TENANT_ID);
        return session;
    }
}
