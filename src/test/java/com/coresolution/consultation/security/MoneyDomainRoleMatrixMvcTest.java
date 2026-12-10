package com.coresolution.consultation.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.stream.Stream;
import com.coresolution.consultation.constant.PaymentSelfPermissions;
import com.coresolution.consultation.constant.SalarySelfPermissions;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.security.MoneyDomainAuthzMvcTestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Money domain 역할×엔드포인트 MockMvc 매트릭스.
 *
 * <p>미인증 401 · CLIENT/STAFF/CONSULTANT(관리 머니) 403 · CLIENT 본인결제 2xx ·
 * CONSULTANT 본인급여 2xx · ADMIN 비(401/403) · 공개 웹훅 미인증 2xx.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringBootTest(classes = MoneyDomainAuthzMvcTestApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@DisplayName("Money domain — 역할×엔드포인트 권한 매트릭스")
class MoneyDomainRoleMatrixMvcTest {

    private static final String TENANT = "tenant-money-matrix";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DynamicPermissionService dynamicPermissionService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT);
        SecurityContextHolder.clearContext();
        lenient().when(dynamicPermissionService.hasPermission(any(User.class),
                        eq(SalarySelfPermissions.SALARY_VIEW_OWN)))
                .thenAnswer(inv -> {
                    User u = inv.getArgument(0);
                    return u != null && u.getRole() == UserRole.CONSULTANT;
                });
        lenient().when(dynamicPermissionService.hasPermission(any(User.class),
                        eq(PaymentSelfPermissions.PAYMENT_VIEW_OWN)))
                .thenAnswer(inv -> {
                    User u = inv.getArgument(0);
                    return u != null && (u.getRole() == UserRole.CLIENT
                            || u.getRole() == UserRole.ADMIN);
                });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    static Stream<Arguments> adminMoneyEndpoints() {
        return Stream.of(
                Arguments.of(Named.of("Settlement GET", get("/api/v1/erp/settlement/rules"))),
                Arguments.of(Named.of("Settlement POST", post("/api/v1/erp/settlement/rules"))),
                Arguments.of(Named.of("Ledger GET", get("/api/v1/erp/accounting/ledgers"))),
                Arguments.of(Named.of("Ledger POST", post("/api/v1/erp/accounting/ledgers"))),
                Arguments.of(Named.of("Accounting GET", get("/api/v1/erp/accounting/entries"))),
                Arguments.of(Named.of("Accounting POST", post("/api/v1/erp/accounting/entries"))),
                Arguments.of(Named.of("FinancialStatement GET",
                        get("/api/v1/erp/accounting/statements/income"))),
                Arguments.of(Named.of("AccountTypes GET",
                        get("/api/v1/erp/accounting/account-types"))),
                Arguments.of(Named.of("Backfill POST",
                        post("/api/v1/erp/accounting/backfill-journal-entries"))),
                Arguments.of(Named.of("Erp GET", get("/api/v1/erp/items"))),
                Arguments.of(Named.of("Erp POST", post("/api/v1/erp/items"))),
                Arguments.of(Named.of("Tax GET", get("/api/v1/erp/finance/tax-monthly-series"))),
                Arguments.of(Named.of("Account GET", get("/api/v1/accounts/active"))),
                Arguments.of(Named.of("Account POST", post("/api/v1/accounts"))),
                Arguments.of(Named.of("DiscountAccounting GET",
                        get("/api/v1/admin/discount-accounting/1"))),
                Arguments.of(Named.of("DiscountAccounting POST",
                        post("/api/v1/admin/discount-accounting"))),
                Arguments.of(Named.of("PlSqlAccounting GET",
                        get("/api/v1/admin/plsql-accounting/status"))),
                Arguments.of(Named.of("PlSqlAccounting POST",
                        post("/api/v1/admin/plsql-accounting/validate-amount"))),
                Arguments.of(Named.of("HQ consolidated", get("/api/v1/hq/erp/consolidated"))),
                Arguments.of(Named.of("HQ reports", get("/api/v1/hq/erp/reports"))),
                Arguments.of(Named.of("SalaryManagement GET",
                        get("/api/v1/admin/salary/calculation-period"))),
                Arguments.of(Named.of("SalaryManagement POST",
                        post("/api/v1/admin/salary/calculate"))),
                Arguments.of(Named.of("SalaryBatch GET", get("/api/v1/admin/salary-batch/status"))),
                Arguments.of(Named.of("SalaryBatch POST", post("/api/v1/admin/salary-batch/execute"))),
                Arguments.of(Named.of("SalaryConfig GET", get("/api/v1/admin/salary-config/settings"))),
                Arguments.of(Named.of("SalaryConfig POST", post("/api/v1/admin/salary-config/settings"))),
                Arguments.of(Named.of("Payment GET all", get("/api/v1/payments"))),
                Arguments.of(Named.of("Payment POST", post("/api/v1/payments"))),
                Arguments.of(Named.of("Payment refund", post("/api/v1/payments/x/refund"))),
                Arguments.of(Named.of("PaymentTest GET", get("/api/v1/test/payment/health"))),
                Arguments.of(Named.of("PaymentTest POST", post("/api/v1/test/payment/create"))),
                Arguments.of(Named.of("Admin refund-history", get("/api/v1/admin/refund-history"))),
                Arguments.of(Named.of("Admin partial-refund",
                        post("/api/v1/admin/mappings/1/partial-refund"))),
                Arguments.of(Named.of("Admin financial-tx",
                        get("/api/v1/admin/financial-transactions"))),
                Arguments.of(Named.of("Discount GET", get("/api/v1/admin/discounts/available"))),
                Arguments.of(Named.of("Discount POST", post("/api/v1/admin/discounts/apply"))),
                Arguments.of(Named.of("PlSqlDiscount GET",
                        get("/api/v1/admin/plsql-discount-accounting/status"))),
                Arguments.of(Named.of("PlSqlDiscount POST",
                        post("/api/v1/admin/plsql-discount-accounting/apply"))),
                Arguments.of(Named.of("AcademySettlement GET", get("/api/v1/academy/settlements"))),
                Arguments.of(Named.of("AcademySettlement POST",
                        post("/api/v1/academy/settlements/calculate")))
        );
    }

    @ParameterizedTest(name = "미인증 → 401 · {0}")
    @MethodSource("adminMoneyEndpoints")
    void unauthenticated_returns401(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
    }

    @ParameterizedTest(name = "CLIENT → 403 · {0}")
    @MethodSource("adminMoneyEndpoints")
    void client_returns403(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CLIENT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "STAFF → 403 · {0}")
    @MethodSource("adminMoneyEndpoints")
    void staff_returns403(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.STAFF);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "CONSULTANT → 403 · {0}")
    @MethodSource("adminMoneyEndpoints")
    void consultant_returns403_onAdminMoney(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CONSULTANT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "ADMIN → not 401/403 · {0}")
    @MethodSource("adminMoneyEndpoints")
    void admin_notForbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.ADMIN);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "CONSULTANT 본인급여 → not 401/403")
    @MethodSource("consultantSelfSalary")
    void consultant_ownSalary_allowed(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CONSULTANT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "STAFF 본인급여 경로 → 403")
    @MethodSource("consultantSelfSalary")
    void staff_ownSalaryPath_forbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.STAFF);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    static Stream<Arguments> consultantSelfSalary() {
        return Stream.of(Arguments.of(get("/api/v1/consultants/me/salary-calculations")));
    }

    @ParameterizedTest(name = "CLIENT 본인결제 → not 401/403 · {0}")
    @MethodSource("clientOwnPayment")
    void client_ownPayment_allowed(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.CLIENT);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "STAFF 본인결제 경로 → 403 · {0}")
    @MethodSource("clientOwnPayment")
    void staff_ownPaymentPath_forbidden(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.STAFF);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(403);
    }

    @ParameterizedTest(name = "ADMIN 본인결제 경로 → not 401/403 · {0}")
    @MethodSource("clientOwnPayment")
    void admin_ownPaymentPath_allowed(MockHttpServletRequestBuilder request) throws Exception {
        authenticate(UserRole.ADMIN);
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    static Stream<Arguments> clientOwnPayment() {
        return Stream.of(
                Arguments.of(Named.of("Payment GET own", get("/api/v1/payments/pay-own-1"))),
                Arguments.of(Named.of("Payment GET payer", get("/api/v1/payments/payer/500"))),
                Arguments.of(Named.of("Payment verify", post("/api/v1/payments/pay-own-1/verify")))
        );
    }

    @ParameterizedTest(name = "공개 웹훅 미인증 → not 401/403")
    @MethodSource("publicWebhook")
    void publicWebhook_unauthenticated_allowed(MockHttpServletRequestBuilder request)
            throws Exception {
        MvcResult result = mockMvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    static Stream<Arguments> publicWebhook() {
        return Stream.of(Arguments.of(post("/api/v1/payments/webhooks/portone/v2")));
    }

    private static void authenticate(UserRole role) {
        User user = new User();
        user.setId(role == UserRole.ADMIN ? 1L : 500L + role.ordinal());
        user.setUserId("money-" + role.name().toLowerCase());
        user.setEmail(role.name().toLowerCase() + "@example.com");
        user.setName(role.name());
        user.setPassword("encoded-password-1234");
        user.setRole(role);
        user.setTenantId(TENANT);
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                user.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
        token.setDetails(user);
        SecurityContextHolder.getContext().setAuthentication(token);
    }
}
