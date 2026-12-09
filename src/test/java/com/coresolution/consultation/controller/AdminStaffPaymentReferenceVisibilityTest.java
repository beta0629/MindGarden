package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ClientPackagePaymentHistoryResponse;
import com.coresolution.consultation.dto.ConsultantClientMappingResponse;
import com.coresolution.consultation.dto.PackagePaymentHistoryItemResponse;
import com.coresolution.consultation.dto.SessionExtensionRequestResponse;
import com.coresolution.consultation.dto.shop.admin.ShopOrderAdminDetailResponse;
import com.coresolution.consultation.dto.shop.admin.ShopOrderReconcilePaymentRequest;
import com.coresolution.consultation.dto.shop.admin.ShopOrderReconcilePaymentResponse;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.SessionExtensionRequest;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.AdminShopOrderLedgerService;
import com.coresolution.consultation.service.AdminShopOrderService;
import com.coresolution.consultation.service.AmountManagementService;
import com.coresolution.consultation.service.ClientPackagePaymentHistoryService;
import com.coresolution.consultation.service.SessionExtensionService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.service.TenantComponentActivationService;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * PR-L / PR-M — STAFF 는 결제 참조번호만 숨기고 금액·매핑 정보는 유지.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-L/M STAFF paymentReference / paymentId 가시성")
class AdminStaffPaymentReferenceVisibilityTest {

    private static final String TENANT_ID = "tenant-pr-l-payref";
    private static final String PAY_REF = "pay_ref_HIDE_ME";
    private static final String PAYMENT_ID = "payment_pg_HIDE_ME";
    private static final Long MAPPING_ID = 701L;

    @Mock private AdminService adminService;
    @Mock private AmountManagementService amountManagementService;
    @Mock private ClientPackagePaymentHistoryService clientPackagePaymentHistoryService;
    @Mock private ClientPathAccessGuard clientPathAccessGuard;
    @Mock private ResourceOwnerAccessGuard resourceOwnerAccessGuard;
    @Mock private SessionExtensionService sessionExtensionService;
    @Mock private com.coresolution.consultation.service.UserService userService;
    @Mock private AdminShopOrderService adminShopOrderService;
    @Mock private AdminShopOrderLedgerService adminShopOrderLedgerService;
    @Mock private com.coresolution.consultation.service.AdminShopOrderRefundService adminShopOrderRefundService;
    @Mock private com.coresolution.consultation.service.AdminShopOrderReconcileService adminShopOrderReconcileService;
    @Mock private TenantComponentActivationService tenantComponentActivationService;

    @InjectMocks private AdminController adminController;
    @InjectMocks private AmountManagementController amountManagementController;
    @InjectMocks private SessionExtensionController sessionExtensionController;
    @InjectMocks private AdminShopOrderController adminShopOrderController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        when(tenantComponentActivationService.isComponentActive(eq(TENANT_ID), anyString())).thenReturn(true);
        // package-payment-history 는 ACTIVE 매핑 가드 후 진행 — mock 가드는 세션 사용자를 그대로 통과
        lenient().when(clientPathAccessGuard.requireActiveMappedClientAccess(any(), anyLong()))
                .thenAnswer(invocation -> {
                    User fromSession = SessionUtils.getCurrentUser(invocation.getArgument(0));
                    if (fromSession != null) {
                        return fromSession;
                    }
                    User staffShell = new User();
                    staffShell.setId(99L);
                    staffShell.setRole(UserRole.STAFF);
                    staffShell.setTenantId(TENANT_ID);
                    return staffShell;
                });
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("mappings/{id} — STAFF: amounts present, paymentReference null; ADMIN: ref present")
    void mappingById_staffHidesReference_adminKeeps() {
        ConsultantClientMappingResponse detail = ConsultantClientMappingResponse.builder()
                .id(MAPPING_ID)
                .packagePrice(500_000L)
                .paymentAmount(500_000L)
                .paymentReference(PAY_REF)
                .build();
        when(adminService.getMappingDetail(MAPPING_ID)).thenReturn(detail);

        ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> staffResponse =
                adminController.getMappingById(MAPPING_ID, sessionOf(UserRole.STAFF));
        ConsultantClientMappingResponse staffBody = staffResponse.getBody().getData();
        assertThat(staffBody.getPackagePrice()).isEqualTo(500_000L);
        assertThat(staffBody.getPaymentAmount()).isEqualTo(500_000L);
        assertThat(staffBody.getPaymentReference()).isNull();

        detail.setPaymentReference(PAY_REF);
        ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> adminResponse =
                adminController.getMappingById(MAPPING_ID, sessionOf(UserRole.ADMIN));
        assertThat(adminResponse.getBody().getData().getPaymentReference()).isEqualTo(PAY_REF);
    }

    @Test
    @DisplayName("pending-payment — STAFF hides paymentReference, keeps amounts")
    void pendingPayment_staffHidesReference() {
        ConsultantClientMappingResponse dto = ConsultantClientMappingResponse.builder()
                .id(MAPPING_ID)
                .packagePrice(120_000L)
                .paymentAmount(120_000L)
                .paymentReference(PAY_REF)
                .status("PENDING_PAYMENT")
                .build();
        when(adminService.getPendingPaymentMappings()).thenReturn(List.of(dto));

        Map<String, Object> data = adminController
                .getPendingPaymentMappings(sessionOf(UserRole.STAFF), null, null)
                .getBody()
                .getData();
        @SuppressWarnings("unchecked")
        List<ConsultantClientMappingResponse> mappings =
                (List<ConsultantClientMappingResponse>) data.get("mappings");
        assertThat(mappings).hasSize(1);
        assertThat(mappings.get(0).getPackagePrice()).isEqualTo(120_000L);
        assertThat(mappings.get(0).getPaymentAmount()).isEqualTo(120_000L);
        assertThat(mappings.get(0).getPaymentReference()).isNull();
    }

    @Test
    @DisplayName("sessions-exhausted — STAFF hides paymentReference, keeps amounts; ADMIN keeps ref")
    void sessionsExhausted_staffHidesReference() {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(MAPPING_ID);
        mapping.setPackagePrice(300_000L);
        mapping.setPaymentAmount(300_000L);
        mapping.setPaymentReference(PAY_REF);
        mapping.setStatus(ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED);
        when(adminService.getSessionsExhaustedMappings()).thenReturn(List.of(mapping));

        Map<String, Object> staffData = adminController
                .getSessionsExhaustedMappings(sessionOf(UserRole.STAFF), null, null)
                .getBody()
                .getData();
        @SuppressWarnings("unchecked")
        List<ConsultantClientMappingResponse> staffMappings =
                (List<ConsultantClientMappingResponse>) staffData.get("mappings");
        assertThat(staffMappings.get(0).getPackagePrice()).isEqualTo(300_000L);
        assertThat(staffMappings.get(0).getPaymentAmount()).isEqualTo(300_000L);
        assertThat(staffMappings.get(0).getPaymentReference()).isNull();

        Map<String, Object> adminData = adminController
                .getSessionsExhaustedMappings(sessionOf(UserRole.ADMIN), null, null)
                .getBody()
                .getData();
        @SuppressWarnings("unchecked")
        List<ConsultantClientMappingResponse> adminMappings =
                (List<ConsultantClientMappingResponse>) adminData.get("mappings");
        assertThat(adminMappings.get(0).getPaymentReference()).isEqualTo(PAY_REF);
    }

    @Test
    @DisplayName("session-extension detail — STAFF hides paymentReference, keeps packagePrice")
    void sessionExtension_staffHidesReference() {
        SessionExtensionRequest entity = SessionExtensionRequest.builder()
                .id(11L)
                .tenantId(TENANT_ID)
                .additionalSessions(3)
                .packageName("추가 3회")
                .packagePrice(new BigDecimal("150000"))
                .paymentReference(PAY_REF)
                .status(SessionExtensionRequest.ExtensionStatus.PENDING)
                .build();
        when(sessionExtensionService.getRequestById(11L)).thenReturn(entity);

        SessionExtensionRequestResponse staff =
                sessionExtensionController.getRequestById(11L, sessionOf(UserRole.STAFF))
                        .getBody()
                        .getData();
        assertThat(staff.getPackagePrice()).isEqualByComparingTo("150000");
        assertThat(staff.getPaymentReference()).isNull();

        SessionExtensionRequestResponse admin =
                sessionExtensionController.getRequestById(11L, sessionOf(UserRole.ADMIN))
                        .getBody()
                        .getData();
        assertThat(admin.getPaymentReference()).isEqualTo(PAY_REF);
    }

    @Test
    @DisplayName("session-extension detail — JWT ROLE_STAFF without User fail-closes paymentReference")
    void sessionExtension_jwtStaffAuthorityWithoutUser_hidesPaymentReference() {
        SessionExtensionRequest entity = SessionExtensionRequest.builder()
                .id(11L)
                .tenantId(TENANT_ID)
                .additionalSessions(3)
                .packageName("추가 3회")
                .packagePrice(new BigDecimal("150000"))
                .paymentReference(PAY_REF)
                .status(SessionExtensionRequest.ExtensionStatus.PENDING)
                .build();
        when(sessionExtensionService.getRequestById(11L)).thenReturn(entity);

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "jwt-staff-subject",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_STAFF")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        SessionExtensionRequestResponse body =
                sessionExtensionController.getRequestById(11L, new MockHttpSession())
                        .getBody()
                        .getData();
        assertThat(body.getPackagePrice()).isEqualByComparingTo("150000");
        assertThat(body.getPaymentReference()).isNull();
    }

    @Test
    @DisplayName("package-payment-history — JWT ROLE_STAFF without User fail-closes paymentReference")
    void packagePaymentHistory_jwtStaffAuthorityWithoutUser_hidesPaymentReference() {
        PackagePaymentHistoryItemResponse item = PackagePaymentHistoryItemResponse.builder()
                .amount(new BigDecimal("200000"))
                .paymentReference(PAY_REF)
                .build();
        ClientPackagePaymentHistoryResponse history = ClientPackagePaymentHistoryResponse.builder()
                .items(List.of(item))
                .build();
        when(clientPackagePaymentHistoryService.getPackagePaymentHistory(eq(55L), any()))
                .thenReturn(history);

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "jwt-staff-subject",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_STAFF")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        ClientPackagePaymentHistoryResponse body =
                adminController.getClientPackagePaymentHistory(55L, new MockHttpSession())
                        .getBody()
                        .getData();
        assertThat(body.getItems().get(0).getAmount()).isEqualByComparingTo("200000");
        assertThat(body.getItems().get(0).getPaymentReference()).isNull();
    }

    @Test
    @DisplayName("shop order detail — STAFF session hides paymentId, keeps pgAmount; ADMIN keeps paymentId")
    void shopOrderDetail_staffHidesPaymentId() {
        ShopOrderAdminDetailResponse detail = ShopOrderAdminDetailResponse.builder()
                .orderPublicId("ord_1")
                .paymentId(PAYMENT_ID)
                .pgAmount(88_000L)
                .cashDueMinor(88_000L)
                .build();
        when(adminShopOrderService.getOrderDetail(TENANT_ID, "ord_1")).thenReturn(detail);
        when(adminShopOrderLedgerService.enrichDetail(eq(TENANT_ID), any())).thenAnswer(inv -> inv.getArgument(1));

        ShopOrderAdminDetailResponse staff =
                adminShopOrderController.get("ord_1", sessionOf(UserRole.STAFF)).getBody().getData();
        assertThat(staff.getPgAmount()).isEqualTo(88_000L);
        assertThat(staff.getPaymentId()).isNull();

        detail.setPaymentId(PAYMENT_ID);
        ShopOrderAdminDetailResponse admin =
                adminShopOrderController.get("ord_1", sessionOf(UserRole.ADMIN)).getBody().getData();
        assertThat(admin.getPaymentId()).isEqualTo(PAYMENT_ID);
    }

    @Test
    @DisplayName("shop order detail — JWT ROLE_STAFF without User in context fail-closes paymentId (no getRole(null) leak)")
    void shopOrderDetail_jwtStaffAuthorityWithoutUser_hidesPaymentId() {
        ShopOrderAdminDetailResponse detail = ShopOrderAdminDetailResponse.builder()
                .orderPublicId("ord_1")
                .paymentId(PAYMENT_ID)
                .pgAmount(88_000L)
                .cashDueMinor(88_000L)
                .build();
        when(adminShopOrderService.getOrderDetail(TENANT_ID, "ord_1")).thenReturn(detail);
        when(adminShopOrderLedgerService.enrichDetail(eq(TENANT_ID), any())).thenAnswer(inv -> inv.getArgument(1));

        // JWT principal 문자열 + ROLE_STAFF authority 만 — DB User / session User 없음
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "jwt-staff-subject",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_STAFF")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        ShopOrderAdminDetailResponse body =
                adminShopOrderController.get("ord_1", new MockHttpSession()).getBody().getData();
        assertThat(body.getPgAmount()).isEqualTo(88_000L);
        assertThat(body.getPaymentId()).isNull();
    }

    @Test
    @DisplayName("shop reconcile-payment — STAFF session hides paymentId")
    void shopReconcilePayment_staffHidesPaymentId() {
        ShopOrderReconcilePaymentResponse result = ShopOrderReconcilePaymentResponse.builder()
                .orderPublicId("ord_1")
                .paymentId(PAYMENT_ID)
                .recovered(true)
                .build();
        when(adminShopOrderReconcileService.reconcilePayment(
                        eq(TENANT_ID), eq("ord_1"), eq(PAYMENT_ID), eq(null)))
                .thenReturn(result);

        ShopOrderReconcilePaymentRequest request =
                new ShopOrderReconcilePaymentRequest(PAYMENT_ID, null);

        ShopOrderReconcilePaymentResponse staff =
                adminShopOrderController
                        .reconcilePayment("ord_1", request, sessionOf(UserRole.STAFF))
                        .getBody()
                        .getData();
        assertThat(staff.getPaymentId()).isNull();

        result.setPaymentId(PAYMENT_ID);
        ShopOrderReconcilePaymentResponse admin =
                adminShopOrderController
                        .reconcilePayment("ord_1", request, sessionOf(UserRole.ADMIN))
                        .getBody()
                        .getData();
        assertThat(admin.getPaymentId()).isEqualTo(PAYMENT_ID);
    }

    @Test
    @DisplayName("amount-info — ADMIN ref present; STAFF ref null + amounts; CONSULTANT/CLIENT 403")
    void amountInfo_fourRole_paymentReferenceVisibility() {
        Map<String, Object> relatedTx = new HashMap<>();
        relatedTx.put("id", 1L);
        relatedTx.put("amount", 50_000L);
        relatedTx.put("paymentReference", PAY_REF);
        relatedTx.put("paymentId", PAYMENT_ID);

        Map<String, Object> amountInfo = new HashMap<>();
        amountInfo.put("mappingId", MAPPING_ID);
        amountInfo.put("packagePrice", 500_000L);
        amountInfo.put("paymentAmount", 500_000L);
        amountInfo.put("accurateAmount", 500_000L);
        amountInfo.put("paymentReference", PAY_REF);
        amountInfo.put("relatedTransactions", List.of(relatedTx));
        when(amountManagementService.getIntegratedAmountInfo(MAPPING_ID)).thenReturn(amountInfo);

        Map<String, Object> staffBody = amountManagementController
                .getIntegratedAmountInfo(MAPPING_ID, sessionOf(UserRole.STAFF))
                .getBody()
                .getData();
        assertThat(staffBody.get("packagePrice")).isEqualTo(500_000L);
        assertThat(staffBody.get("paymentAmount")).isEqualTo(500_000L);
        assertThat(staffBody.get("accurateAmount")).isEqualTo(500_000L);
        assertThat(staffBody.get("paymentReference")).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> staffTx = ((List<Map<String, Object>>) staffBody.get("relatedTransactions")).get(0);
        assertThat(staffTx.get("amount")).isEqualTo(50_000L);
        assertThat(staffTx.get("paymentReference")).isNull();
        assertThat(staffTx.get("paymentId")).isNull();

        amountInfo.put("paymentReference", PAY_REF);
        relatedTx.put("paymentReference", PAY_REF);
        relatedTx.put("paymentId", PAYMENT_ID);
        Map<String, Object> adminBody = amountManagementController
                .getIntegratedAmountInfo(MAPPING_ID, sessionOf(UserRole.ADMIN))
                .getBody()
                .getData();
        assertThat(adminBody.get("paymentReference")).isEqualTo(PAY_REF);
        @SuppressWarnings("unchecked")
        Map<String, Object> adminTx = ((List<Map<String, Object>>) adminBody.get("relatedTransactions")).get(0);
        assertThat(adminTx.get("paymentReference")).isEqualTo(PAY_REF);
        assertThat(adminTx.get("paymentId")).isEqualTo(PAYMENT_ID);

        for (UserRole denied : new UserRole[] {UserRole.CONSULTANT, UserRole.CLIENT}) {
            doThrow(new AccessDeniedException("denied"))
                    .when(resourceOwnerAccessGuard)
                    .requireMappingManagerAccess(org.mockito.ArgumentMatchers.any(), eq(MAPPING_ID));
            assertThatThrownBy(() -> amountManagementController.getIntegratedAmountInfo(
                            MAPPING_ID, sessionOf(denied)))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    @Test
    @DisplayName("package-payment-history — STAFF hides paymentReference, keeps amount")
    void packagePaymentHistory_staffHidesReference() {
        PackagePaymentHistoryItemResponse item = PackagePaymentHistoryItemResponse.builder()
                .amount(new BigDecimal("200000"))
                .paymentReference(PAY_REF)
                .build();
        ClientPackagePaymentHistoryResponse history = ClientPackagePaymentHistoryResponse.builder()
                .items(List.of(item))
                .build();
        when(clientPackagePaymentHistoryService.getPackagePaymentHistory(eq(55L), any()))
                .thenReturn(history);

        ClientPackagePaymentHistoryResponse staff =
                adminController.getClientPackagePaymentHistory(55L, sessionOf(UserRole.STAFF))
                        .getBody()
                        .getData();
        assertThat(staff.getItems().get(0).getAmount()).isEqualByComparingTo("200000");
        assertThat(staff.getItems().get(0).getPaymentReference()).isNull();

        item.setPaymentReference(PAY_REF);
        ClientPackagePaymentHistoryResponse admin =
                adminController.getClientPackagePaymentHistory(55L, sessionOf(UserRole.ADMIN))
                        .getBody()
                        .getData();
        assertThat(admin.getItems().get(0).getPaymentReference()).isEqualTo(PAY_REF);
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
