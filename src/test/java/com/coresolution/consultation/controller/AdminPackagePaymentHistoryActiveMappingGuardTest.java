package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.dto.ClientPackagePaymentHistoryResponse;
import com.coresolution.consultation.dto.PackagePaymentHistoryItemResponse;
import com.coresolution.consultation.dto.PackagePaymentHistorySummaryResponse;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.ClientPackagePaymentHistoryService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.dto.ApiResponse;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PR-N — package-payment-history CONSULTANT ACTIVE 매핑 가드.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-N package-payment-history ACTIVE 매핑 가드")
class AdminPackagePaymentHistoryActiveMappingGuardTest {

    private static final String TENANT_ID = "tenant-pr-n-pkg-hist";
    private static final Long CLIENT_ID = 410L;
    private static final Long MISSING_CLIENT_ID = 999_999L;
    private static final Long CONSULTANT_ID = 710L;
    private static final Long OTHER_CONSULTANT_ID = 711L;

    @Mock private ClientPackagePaymentHistoryService clientPackagePaymentHistoryService;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private UserRepository userRepository;

    @Spy
    private ClientPathAccessGuard clientPathAccessGuard =
            new ClientPathAccessGuard(mock(ConsultantClientMappingRepository.class), mock(UserRepository.class));

    @InjectMocks private AdminController adminController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        ReflectionTestUtils.setField(clientPathAccessGuard, "consultantClientMappingRepository", mappingRepository);
        ReflectionTestUtils.setField(clientPathAccessGuard, "userRepository", userRepository);
        ReflectionTestUtils.setField(adminController, "clientPathAccessGuard", clientPathAccessGuard);
        ReflectionTestUtils.setField(
                adminController, "clientPackagePaymentHistoryService", clientPackagePaymentHistoryService);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("CONSULTANT ACTIVE 매핑 — 200, 서비스 호출")
    void consultantActiveMapping_ok() {
        when(mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        TENANT_ID, CONSULTANT_ID, CLIENT_ID))
                .thenReturn(List.of(activeMapping(CONSULTANT_ID, CLIENT_ID)));
        when(clientPackagePaymentHistoryService.getPackagePaymentHistory(eq(CLIENT_ID), eq(CONSULTANT_ID)))
                .thenReturn(emptyHistory());

        ResponseEntity<ApiResponse<ClientPackagePaymentHistoryResponse>> response =
                adminController.getClientPackagePaymentHistory(
                        CLIENT_ID, sessionOf(CONSULTANT_ID, UserRole.CONSULTANT));

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isTrue();
        verify(clientPackagePaymentHistoryService).getPackagePaymentHistory(CLIENT_ID, CONSULTANT_ID);
    }

    @Test
    @DisplayName("CONSULTANT 미배정 — 403 DENIAL_UNMAPPED_CLIENT, 서비스 미호출")
    void consultantUnassigned_forbiddenBeforeService() {
        when(mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        TENANT_ID, OTHER_CONSULTANT_ID, CLIENT_ID))
                .thenReturn(Collections.emptyList());
        when(userRepository.findByTenantIdAndId(TENANT_ID, CLIENT_ID))
                .thenReturn(Optional.of(userOf(CLIENT_ID, UserRole.CLIENT)));

        AccessDeniedException unassigned = assertDenied(
                () -> adminController.getClientPackagePaymentHistory(
                        CLIENT_ID, sessionOf(OTHER_CONSULTANT_ID, UserRole.CONSULTANT)));
        assertThat(unassigned.getMessage()).isEqualTo(ClientPathAccessGuard.DENIAL_UNMAPPED_CLIENT);
        verify(clientPackagePaymentHistoryService, never()).getPackagePaymentHistory(anyLong(), any());
    }

    @Test
    @DisplayName("CONSULTANT 없는 clientId — 미배정과 동일 403/메시지, 서비스 미호출")
    void consultantMissingClient_sameDenialAsUnassigned() {
        when(mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        TENANT_ID, CONSULTANT_ID, MISSING_CLIENT_ID))
                .thenReturn(Collections.emptyList());
        when(mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        TENANT_ID, OTHER_CONSULTANT_ID, CLIENT_ID))
                .thenReturn(Collections.emptyList());
        when(userRepository.findByTenantIdAndId(TENANT_ID, MISSING_CLIENT_ID))
                .thenReturn(Optional.empty());
        when(userRepository.findByTenantIdAndId(TENANT_ID, CLIENT_ID))
                .thenReturn(Optional.of(userOf(CLIENT_ID, UserRole.CLIENT)));

        AccessDeniedException missing = assertDenied(
                () -> adminController.getClientPackagePaymentHistory(
                        MISSING_CLIENT_ID, sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)));
        AccessDeniedException unassigned = assertDenied(
                () -> adminController.getClientPackagePaymentHistory(
                        CLIENT_ID, sessionOf(OTHER_CONSULTANT_ID, UserRole.CONSULTANT)));

        assertThat(missing.getMessage()).isEqualTo(unassigned.getMessage());
        assertThat(missing.getMessage()).isEqualTo(ClientPathAccessGuard.DENIAL_UNMAPPED_CLIENT);
        verify(clientPackagePaymentHistoryService, never()).getPackagePaymentHistory(anyLong(), any());
    }

    @Test
    @DisplayName("CONSULTANT TERMINATED 만 있고 ACTIVE 없음 — 403, 서비스 미호출")
    void consultantTerminatedOnly_forbidden() {
        ConsultantClientMapping terminated = activeMapping(CONSULTANT_ID, CLIENT_ID);
        terminated.setStatus(ConsultantClientMapping.MappingStatus.TERMINATED);
        when(mappingRepository.findAllByTenantIdAndConsultantIdAndClientIdOrderByCreatedAtDesc(
                        TENANT_ID, CONSULTANT_ID, CLIENT_ID))
                .thenReturn(List.of(terminated));

        assertDenied(() -> adminController.getClientPackagePaymentHistory(
                CLIENT_ID, sessionOf(CONSULTANT_ID, UserRole.CONSULTANT)));
        verify(clientPackagePaymentHistoryService, never()).getPackagePaymentHistory(anyLong(), any());
    }

    @Test
    @DisplayName("ADMIN·STAFF — 테넌트 내담자면 200")
    void adminAndStaff_ok() {
        when(userRepository.findByTenantIdAndId(TENANT_ID, CLIENT_ID))
                .thenReturn(Optional.of(userOf(CLIENT_ID, UserRole.CLIENT)));
        when(clientPackagePaymentHistoryService.getPackagePaymentHistory(eq(CLIENT_ID), any()))
                .thenReturn(historyWithSummaryLeak());

        ResponseEntity<ApiResponse<ClientPackagePaymentHistoryResponse>> adminResponse =
                adminController.getClientPackagePaymentHistory(CLIENT_ID, sessionOf(1L, UserRole.ADMIN));
        ResponseEntity<ApiResponse<ClientPackagePaymentHistoryResponse>> staffResponse =
                adminController.getClientPackagePaymentHistory(CLIENT_ID, sessionOf(2L, UserRole.STAFF));

        assertThat(adminResponse.getBody().isSuccess()).isTrue();
        assertThat(staffResponse.getBody().isSuccess()).isTrue();
        assertThat(staffResponse.getBody().getData().getItems().get(0).getPaymentReference()).isNull();
        verify(clientPackagePaymentHistoryService, org.mockito.Mockito.times(2))
                .getPackagePaymentHistory(eq(CLIENT_ID), any());
    }

    @Test
    @DisplayName("ADMIN·STAFF — 없는 clientId → 404 MSG_CLIENT_NOT_FOUND")
    void adminAndStaff_missingClient_notFound() {
        when(userRepository.findByTenantIdAndId(TENANT_ID, MISSING_CLIENT_ID))
                .thenReturn(Optional.empty());
        when(userRepository.findById(MISSING_CLIENT_ID)).thenReturn(Optional.empty());

        for (UserRole manager : new UserRole[] {UserRole.ADMIN, UserRole.STAFF}) {
            assertThatThrownBy(() -> adminController.getClientPackagePaymentHistory(
                            MISSING_CLIENT_ID, sessionOf(manager.isAdmin() ? 1L : 2L, manager)))
                    .isInstanceOf(EntityNotFoundException.class)
                    .hasMessage(AdminServiceUserFacingMessages.MSG_CLIENT_NOT_FOUND);
        }
        verify(clientPackagePaymentHistoryService, never()).getPackagePaymentHistory(anyLong(), any());
    }

    @Test
    @DisplayName("ADMIN·STAFF — 다른 테넌트 내담자 → 403 DENIAL_OTHER_TENANT")
    void adminAndStaff_otherTenant_forbidden() {
        Long otherTenantClientId = 888L;
        User otherTenantClient = userOf(otherTenantClientId, UserRole.CLIENT);
        otherTenantClient.setTenantId("tenant-other-pkg-hist");
        when(userRepository.findByTenantIdAndId(TENANT_ID, otherTenantClientId))
                .thenReturn(Optional.empty());
        when(userRepository.findById(otherTenantClientId)).thenReturn(Optional.of(otherTenantClient));

        for (UserRole manager : new UserRole[] {UserRole.ADMIN, UserRole.STAFF}) {
            AccessDeniedException denied = assertDenied(() -> adminController.getClientPackagePaymentHistory(
                    otherTenantClientId, sessionOf(manager.isAdmin() ? 1L : 2L, manager)));
            assertThat(denied.getMessage()).isEqualTo(ClientPathAccessGuard.DENIAL_OTHER_TENANT);
        }
        verify(clientPackagePaymentHistoryService, never()).getPackagePaymentHistory(anyLong(), any());
    }

    @Test
    @DisplayName("CLIENT — package-payment-history 403 (영문 Access Denied 아님)")
    void client_forbiddenWithoutEnglishAccessDenied() {
        AccessDeniedException denied = assertDenied(() -> adminController.getClientPackagePaymentHistory(
                CLIENT_ID, sessionOf(CLIENT_ID, UserRole.CLIENT)));
        assertThat(denied.getMessage()).isNotEqualToIgnoringCase("Access Denied");
        assertThat(denied.getMessage()).doesNotContain("Access Denied");
        verify(clientPackagePaymentHistoryService, never()).getPackagePaymentHistory(anyLong(), any());
    }

    private static AccessDeniedException assertDenied(Runnable call) {
        try {
            call.run();
            throw new AssertionError("expected AccessDeniedException");
        } catch (AccessDeniedException ex) {
            return ex;
        }
    }

    private static ClientPackagePaymentHistoryResponse emptyHistory() {
        return ClientPackagePaymentHistoryResponse.builder()
                .summary(PackagePaymentHistorySummaryResponse.builder().clientId(CLIENT_ID).build())
                .items(Collections.emptyList())
                .build();
    }

    private static ClientPackagePaymentHistoryResponse historyWithSummaryLeak() {
        PackagePaymentHistoryItemResponse item = PackagePaymentHistoryItemResponse.builder()
                .amount(new BigDecimal("100000"))
                .paymentReference("ref_hide")
                .build();
        return ClientPackagePaymentHistoryResponse.builder()
                .summary(PackagePaymentHistorySummaryResponse.builder()
                        .clientId(CLIENT_ID)
                        .clientName("Client")
                        .build())
                .items(List.of(item))
                .build();
    }

    private static ConsultantClientMapping activeMapping(Long consultantId, Long clientId) {
        User consultant = userOf(consultantId, UserRole.CONSULTANT);
        User client = userOf(clientId, UserRole.CLIENT);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(88L);
        mapping.setTenantId(TENANT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStatus(ConsultantClientMapping.MappingStatus.ACTIVE);
        return mapping;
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
