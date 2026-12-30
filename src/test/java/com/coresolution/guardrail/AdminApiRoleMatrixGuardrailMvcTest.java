package com.coresolution.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.function.BiFunction;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultationRecordAccessLogRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.MappingTerminationService;
import com.coresolution.consultation.service.MonthlySubscriptionPreviewService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundPreviewService;
import com.coresolution.consultation.service.SalaryManagementService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.guardrail.AdminApiRoleMatrixGuardrailMvcTestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 가드레일 1 대표 엔드포인트 — 돈(환불·재무 거래)·상담일지 감사 로그·급여 API 가 내담자·상담사·다른 테넌트
 * 관리자 세션에 403 을 돌려주는지 MockMvc 로 고정한다.
 *
 * <p>Method security({@code CatalogPermissionEvaluator}) + 본문 가드(ClientPathAccessGuard·
 * ResourceOwnerAccessGuard)를 함께 적용한다. MoneyDomainRoleMatrixMvcTest 와 동일한
 * SecurityContext(User details) 패턴을 쓴다.</p>
 *
 * @author CoreSolution
 * @since 2026-10-04
 */
@SpringBootTest(classes = AdminApiRoleMatrixGuardrailMvcTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("[가드레일1] 대표 관리자 API(돈·상담일지·급여) — 내담자/상담사/타 테넌트 관리자 403")
class AdminApiRoleMatrixGuardrailMvcTest {

    private static final String TENANT_A = AdminApiRoleMatrixGuardrailMvcTestApplication.TENANT_A;
    private static final String TENANT_B = "tenant-guardrail-b";
    private static final long ADMIN_A = 1L;
    private static final long CLIENT_A = 2L;
    private static final long CONSULTANT_A = 30L;
    private static final long ADMIN_B = 900L;
    private static final long CALCULATION_A = 7001L;
    private static final long STAFF_A = 40L;
    private static final long MAPPING_A = AdminApiRoleMatrixGuardrailMvcTestApplication.MAPPING_A;

    private static final String REFUND_HISTORY = "/api/v1/admin/refund-history";
    private static final String REFUND_STATISTICS = "/api/v1/admin/refund-statistics";
    private static final String FINANCIAL_TRANSACTIONS = "/api/v1/admin/financial-transactions";
    private static final String CONSULTATION_LOG_AUDIT = "/api/v1/admin/consultation-record-access-logs";
    private static final String SALARY_CALCULATIONS =
            "/api/v1/admin/salary/calculations?startDate=2026-09-01&endDate=2026-09-30";
    private static final String SALARY_TAX = "/api/v1/admin/salary/tax/" + CALCULATION_A;
    private static final String MAPPING_TERMINATE = "/api/v1/admin/mappings/" + MAPPING_A + "/terminate";
    private static final String MAPPING_STATUS_CLOSE = "/api/v1/admin/mappings/" + MAPPING_A + "/status-close";
    private static final String MONTHLY_PREVIEW = "/api/v1/admin/mappings/monthly-subscription/preview";
    private static final String MONTHLY_REFUND_PREVIEW =
            "/api/v1/admin/mappings/monthly-subscription/" + MAPPING_A + "/refund-preview";
    private static final String MAPPING_PAYMENT_CANCEL = "/api/v1/admin/mapping/payment/cancel";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminService adminService;

    @Autowired
    private MappingTerminationService mappingTerminationService;

    @Autowired
    private ConsultationRecordAccessLogRepository accessLogRepository;

    @Autowired
    private SalaryManagementService salaryManagementService;

    @Autowired
    private MonthlySubscriptionPreviewService monthlySubscriptionPreviewService;

    @Autowired
    private MonthlySubscriptionRefundPreviewService monthlySubscriptionRefundPreviewService;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
        reset(adminService, mappingTerminationService, accessLogRepository, salaryManagementService,
                monthlySubscriptionPreviewService, monthlySubscriptionRefundPreviewService);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("같은 테넌트 내담자·상담사 — 돈·상담일지·급여 대표 엔드포인트 전부 403, 서비스 미호출")
    void clientAndConsultant_forbidden() throws Exception {
        for (User caller : List.of(user(CLIENT_A, UserRole.CLIENT, TENANT_A),
                user(CONSULTANT_A, UserRole.CONSULTANT, TENANT_A))) {
            for (String uri : allEndpoints()) {
                mockMvc.perform(req(uri, caller, null))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.data").doesNotExist());
            }
        }
        verifyNoInteractions(adminService, accessLogRepository, salaryManagementService);
    }

    @Test
    @DisplayName("다른 테넌트 관리자 — A 테넌트 컨텍스트 요청 403, A 테넌트 급여 계산 id 403, 서비스 미호출")
    void otherTenantAdmin_forbidden() throws Exception {
        User adminB = user(ADMIN_B, UserRole.ADMIN, TENANT_B);
        for (String uri : List.of(REFUND_HISTORY, REFUND_STATISTICS, FINANCIAL_TRANSACTIONS,
                CONSULTATION_LOG_AUDIT)) {
            mockMvc.perform(req(uri, adminB, TENANT_A))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
        mockMvc.perform(req(SALARY_TAX, adminB, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotExist());
        verifyNoInteractions(adminService, accessLogRepository, salaryManagementService);
    }

    @Test
    @DisplayName("대조군: 같은 테넌트 관리자는 목록 엔드포인트에서 가드를 통과한다 (401/403 아님)")
    void ownTenantAdmin_passesGuard() throws Exception {
        User adminA = user(ADMIN_A, UserRole.ADMIN, TENANT_A);
        for (String uri : List.of(REFUND_HISTORY, REFUND_STATISTICS, CONSULTATION_LOG_AUDIT,
                SALARY_CALCULATIONS)) {
            MvcResult result = mockMvc.perform(req(uri, adminA, null)).andReturn();
            assertThat(result.getResponse().getStatus()).as(uri).isNotIn(401, 403);
        }
    }

    @Test
    @DisplayName("미인증 — 대표 엔드포인트 전부 401")
    void anonymous_unauthorized() throws Exception {
        for (String uri : allEndpoints()) {
            mockMvc.perform(req(uri, null, null)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(adminService, accessLogRepository, salaryManagementService);
    }

    @Test
    @DisplayName("매칭 강제 종료(전액 환불) — 사무원·상담사·내담자·다른 테넌트 관리자 403·서비스 미호출, 미인증 401, 같은 테넌트 관리자만 통과")
    void terminateMapping_sameTenantAdminOnly() throws Exception {
        assertMappingTerminationAdminOnly(AdminApiRoleMatrixGuardrailMvcTest::terminate);
        mockMvc.perform(terminate(user(ADMIN_A, UserRole.ADMIN, TENANT_A), null)).andExpect(status().isOk());
        verify(mappingTerminationService).terminate(MAPPING_A, "guardrail");
    }

    @Test
    @DisplayName("일괄 결제 취소(매칭 종료 우회 경로) — 강제 종료와 같은 관리자 전용 가드")
    void bulkPaymentCancel_sameTenantAdminOnly() throws Exception {
        assertMappingTerminationAdminOnly(AdminApiRoleMatrixGuardrailMvcTest::bulkCancel);
        MvcResult result = mockMvc.perform(bulkCancel(user(ADMIN_A, UserRole.ADMIN, TENANT_A), null))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    @Test
    @DisplayName("매칭 상태-only 종료 — 사무원·상담사·내담자·다른 테넌트 관리자 403·서비스 미호출, 미인증 401, 같은 테넌트 관리자만 통과")
    void statusCloseMapping_sameTenantAdminOnly() throws Exception {
        assertMappingTerminationAdminOnly(AdminApiRoleMatrixGuardrailMvcTest::statusClose);
        verify(adminService, never()).closeMappingStatusOnly(anyLong(), any(), any());
        when(adminService.closeMappingStatusOnly(eq(MAPPING_A), any(), any()))
                .thenReturn(com.coresolution.consultation.dto.MappingStatusCloseResponse.builder()
                        .mappingId(MAPPING_A)
                        .status("TERMINATED")
                        .alreadyClosed(false)
                        .cancelledScheduleCount(0)
                        .remainingSessions(1)
                        .usedSessions(0)
                        .paymentStatus("APPROVED")
                        .build());
        mockMvc.perform(statusClose(user(ADMIN_A, UserRole.ADMIN, TENANT_A), null)).andExpect(status().isOk());
        verify(adminService).closeMappingStatusOnly(eq(MAPPING_A), eq("guardrail"), any());
        verify(mappingTerminationService, never()).terminate(anyLong(), any());
    }

    @Test
    @DisplayName("월 정액 미리보기 — 상담사·내담자 403, 미인증 401(서비스 미호출), 관리자·사무원만 통과")
    void monthlySubscriptionPreview_managersOnly() throws Exception {
        for (User caller : List.of(user(CONSULTANT_A, UserRole.CONSULTANT, TENANT_A),
                user(CLIENT_A, UserRole.CLIENT, TENANT_A))) {
            mockMvc.perform(monthlyPreview(caller)).andExpect(status().isForbidden());
        }
        mockMvc.perform(monthlyPreview(null)).andExpect(status().isUnauthorized());
        verifyNoInteractions(monthlySubscriptionPreviewService);

        mockMvc.perform(monthlyPreview(user(ADMIN_A, UserRole.ADMIN, TENANT_A))).andExpect(status().isOk());
        mockMvc.perform(monthlyPreview(user(STAFF_A, UserRole.STAFF, TENANT_A))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("월 정액 환불 미리보기 — 환불과 같은 관리자만 통과, 사무원·상담사·내담자·타 테넌트 403, 미인증 401")
    void monthlySubscriptionRefundPreview_adminOnly() throws Exception {
        for (User caller : List.of(user(STAFF_A, UserRole.STAFF, TENANT_A),
                user(CONSULTANT_A, UserRole.CONSULTANT, TENANT_A),
                user(CLIENT_A, UserRole.CLIENT, TENANT_A),
                user(ADMIN_B, UserRole.ADMIN, TENANT_B))) {
            mockMvc.perform(req(MONTHLY_REFUND_PREVIEW, caller, null)).andExpect(status().isForbidden());
        }
        mockMvc.perform(req(MONTHLY_REFUND_PREVIEW, null, null)).andExpect(status().isUnauthorized());
        verifyNoInteractions(monthlySubscriptionRefundPreviewService);

        mockMvc.perform(req(MONTHLY_REFUND_PREVIEW, user(ADMIN_A, UserRole.ADMIN, TENANT_A), null))
                .andExpect(status().isOk());
    }

    private void assertMappingTerminationAdminOnly(
            BiFunction<User, String, MockHttpServletRequestBuilder> request) throws Exception {
        for (User caller : List.of(user(STAFF_A, UserRole.STAFF, TENANT_A),
                user(CONSULTANT_A, UserRole.CONSULTANT, TENANT_A),
                user(CLIENT_A, UserRole.CLIENT, TENANT_A))) {
            mockMvc.perform(request.apply(caller, null))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
        User adminB = user(ADMIN_B, UserRole.ADMIN, TENANT_B);
        for (String contextTenant : new String[] {TENANT_A, null}) {
            mockMvc.perform(request.apply(adminB, contextTenant))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
        mockMvc.perform(request.apply(null, null)).andExpect(status().isUnauthorized());
        verify(adminService, never()).terminateMapping(anyLong(), any());
        verify(mappingTerminationService, never()).terminate(anyLong(), any());
    }

    private static MockHttpServletRequestBuilder monthlyPreview(User caller) {
        return withCaller(post(MONTHLY_PREVIEW).contentType(MediaType.APPLICATION_JSON)
                .content("{\"packageCode\":\"PACKAGE_010\",\"usagePeriodStart\":\"2027-01-31\"}"), caller, null);
    }

    private static MockHttpServletRequestBuilder terminate(User caller, String contextTenantId) {
        return withCaller(post(MAPPING_TERMINATE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"guardrail\"}"), caller, contextTenantId);
    }

    private static MockHttpServletRequestBuilder statusClose(User caller, String contextTenantId) {
        return withCaller(post(MAPPING_STATUS_CLOSE).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"guardrail\"}"), caller, contextTenantId);
    }

    private static MockHttpServletRequestBuilder bulkCancel(User caller, String contextTenantId) {
        return withCaller(post(MAPPING_PAYMENT_CANCEL).contentType(MediaType.APPLICATION_JSON)
                .content("{\"mappingIds\":[" + MAPPING_A + "]}"), caller, contextTenantId);
    }

    private static List<String> allEndpoints() {
        return List.of(REFUND_HISTORY, REFUND_STATISTICS, FINANCIAL_TRANSACTIONS, CONSULTATION_LOG_AUDIT,
                SALARY_CALCULATIONS, SALARY_TAX);
    }

    /** contextTenantId 가 있으면 필터가 세션과 다른 테넌트 컨텍스트를 잡은 상황(헤더 위조 등)을 흉내 낸다. */
    private static MockHttpServletRequestBuilder req(String uri, User caller, String contextTenantId) {
        return withCaller(get(uri), caller, contextTenantId);
    }

    private static MockHttpServletRequestBuilder withCaller(MockHttpServletRequestBuilder builder,
            User caller, String contextTenantId) {
        if (caller == null) {
            return builder.with(r -> {
                SecurityContextHolder.clearContext();
                TenantContextHolder.clear();
                return r;
            });
        }
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, caller);
        session.setAttribute(SessionConstants.TENANT_ID, caller.getTenantId());
        String tenant = contextTenantId != null ? contextTenantId : caller.getTenantId();
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                caller.getEmail() != null ? caller.getEmail() : ("u-" + caller.getId()),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + caller.getRole().name())));
        token.setDetails(caller);
        return builder.session(session).with(r -> {
            TenantContextHolder.setTenantId(tenant);
            SecurityContextHolder.getContext().setAuthentication(token);
            return r;
        });
    }

    private static User user(long id, UserRole role, String tenantId) {
        User u = new User();
        u.setId(id);
        u.setUserId("u-" + id);
        u.setEmail(role.name().toLowerCase() + id + "@example.com");
        u.setName(role.name());
        u.setPassword("encoded-password-1234");
        u.setRole(role);
        u.setTenantId(tenantId);
        return u;
    }
}
