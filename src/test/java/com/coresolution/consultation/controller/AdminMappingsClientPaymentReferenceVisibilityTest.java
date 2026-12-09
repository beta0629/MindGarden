package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.ClientMappingListPayloadService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.util.PaymentReferenceVisibility;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.dto.ApiResponse;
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
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * PR-N — {@code GET /mappings/client} 결제 참조 가시성 4역할.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-N mappings/client paymentReference 가시성")
class AdminMappingsClientPaymentReferenceVisibilityTest {

    private static final String TENANT_ID = "tenant-pr-n-map-ref";
    private static final String PAY_REF = "pay_ref_MAPPINGS_CLIENT";
    private static final Long CLIENT_ID = 501L;
    private static final Long CONSULTANT_ID = 601L;
    private static final Long AMOUNT = 250_000L;

    @Mock private AdminService adminService;
    @Mock private ClientMappingListPayloadService clientMappingListPayloadService;
    @Mock private ClientPathAccessGuard clientPathAccessGuard;

    @InjectMocks private AdminController adminController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ADMIN — paymentReference 유지, 금액 raw")
    void admin_seesPaymentReference() {
        stubAccessAndPayload(UserRole.ADMIN, CLIENT_ID);

        Map<String, Object> row = firstMapping(adminController.getMappingsByClient(
                CLIENT_ID, sessionOf(1L, UserRole.ADMIN)));
        assertThat(row.get("paymentReference")).isEqualTo(PAY_REF);
        assertThat(row.get("paymentAmount")).isEqualTo(AMOUNT);
        verify(clientMappingListPayloadService).buildPayloads(any(), eq(UserRole.ADMIN));
    }

    @Test
    @DisplayName("STAFF — paymentReference null, 금액 raw")
    void staff_hidesPaymentReference_keepsAmount() {
        stubAccessAndPayload(UserRole.STAFF, CLIENT_ID);

        Map<String, Object> row = firstMapping(adminController.getMappingsByClient(
                CLIENT_ID, sessionOf(2L, UserRole.STAFF)));
        assertThat(row.get("paymentReference")).isNull();
        assertThat(row.get("paymentAmount")).isEqualTo(AMOUNT);
        verify(clientMappingListPayloadService).buildPayloads(any(), eq(UserRole.STAFF));
    }

    @Test
    @DisplayName("CONSULTANT(매칭 허용) — PaymentReferenceVisibility 규칙상 ref 노출, 금액 raw")
    void consultant_seesPaymentReferenceWhenAllowed() {
        stubAccessAndPayload(UserRole.CONSULTANT, CLIENT_ID);

        Map<String, Object> row = firstMapping(adminController.getMappingsByClient(
                CLIENT_ID, sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)));
        assertThat(row.get("paymentReference")).isEqualTo(PAY_REF);
        assertThat(row.get("paymentAmount")).isEqualTo(AMOUNT);
        verify(clientMappingListPayloadService).buildPayloads(any(), eq(UserRole.CONSULTANT));
    }

    @Test
    @DisplayName("CLIENT 타 내담자 — 소유권 거부, buildPayloads 미호출")
    void clientOther_deniedBeforePayload() {
        User client = userOf(CLIENT_ID, UserRole.CLIENT);
        when(clientPathAccessGuard.requireClientAccess(any(), eq(999L)))
                .thenThrow(new AccessDeniedException(ClientPathAccessGuard.DENIAL_OWN_CLIENT_ONLY));

        assertThatThrownBy(() -> adminController.getMappingsByClient(999L, sessionOf(CLIENT_ID, UserRole.CLIENT)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_OWN_CLIENT_ONLY);

        verify(adminService, never()).getMappingsByClient(any());
        verify(clientMappingListPayloadService, never()).buildPayloads(any(), any());
        assertThat(client.getId()).isEqualTo(CLIENT_ID);
    }

    @Test
    @DisplayName("CLIENT 본인 — 접근 허용 시 PaymentReferenceVisibility 적용(금액 raw)")
    void clientSelf_visibilityApplied() {
        stubAccessAndPayload(UserRole.CLIENT, CLIENT_ID);

        Map<String, Object> row = firstMapping(adminController.getMappingsByClient(
                CLIENT_ID, sessionOf(CLIENT_ID, UserRole.CLIENT)));
        assertThat(row.get("paymentReference")).isEqualTo(PAY_REF);
        assertThat(row.get("paymentAmount")).isEqualTo(AMOUNT);
        verify(clientMappingListPayloadService).buildPayloads(any(), eq(UserRole.CLIENT));
    }

    private void stubAccessAndPayload(UserRole role, Long clientId) {
        User caller = userOf(role.isConsultant() ? CONSULTANT_ID : clientId, role);
        if (role.isAdmin() || role.isStaff()) {
            caller = userOf(1L + role.ordinal(), role);
        }
        when(clientPathAccessGuard.requireClientAccess(any(), eq(clientId))).thenReturn(caller);

        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(70L);
        mapping.setPaymentAmount(AMOUNT);
        mapping.setPaymentReference(PAY_REF);
        when(adminService.getMappingsByClient(clientId)).thenReturn(List.of(mapping));

        when(clientMappingListPayloadService.buildPayloads(any(), any())).thenAnswer(invocation -> {
            UserRole viewerRole = invocation.getArgument(1);
            Map<String, Object> row = new HashMap<>();
            row.put("id", 70L);
            row.put("paymentAmount", AMOUNT);
            row.put(
                    "paymentReference",
                    PaymentReferenceVisibility.visibleFor(viewerRole, PAY_REF));
            return List.of(row);
        });
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstMapping(
            ResponseEntity<ApiResponse<Map<String, Object>>> response) {
        assertThat(response.getBody()).isNotNull();
        List<Map<String, Object>> mappings =
                (List<Map<String, Object>>) response.getBody().getData().get("mappings");
        assertThat(mappings).hasSize(1);
        return mappings.get(0);
    }

    private static MockHttpSession sessionOf(Long id, UserRole role) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, userOf(id, role));
        return session;
    }

    private static User userOf(Long id, UserRole role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        return user;
    }
}
