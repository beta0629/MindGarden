package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.PaymentResponse;
import com.coresolution.consultation.entity.Payment;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.PaymentService;
import com.coresolution.core.dto.ApiResponse;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;

/**
 * {@link PaymentController} 의 결제 단건/목록 조회 가드 회귀 검증.
 *
 * <p>소유권은 역할이 아니라 재무 권한({@code FINANCIAL_VIEW}/{@code FINANCIAL_MANAGE}) 기반으로
 * 우회한다. STAFF 등 재무 권한 없는 호출자는 타인 결제에 403.
 *
 * @author MindGarden
 * @since 2026-06-03
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaymentController — 권한 기반 소유자 검증 가드")
class PaymentControllerOwnershipGuardTest {

    private static final String PAYMENT_PUBLIC_ID = "PAY-OWNERSHIP-0001";
    private static final Long OWNER_USER_ID = 9001L;
    private static final Long OTHER_USER_ID = 9002L;
    private static final Long ADMIN_USER_ID = 9100L;
    private static final Long STAFF_USER_ID = 9200L;
    private static final Long CONSULTANT_USER_ID = 9300L;

    @Mock
    private PaymentService paymentService;

    @Mock
    private DynamicPermissionService dynamicPermissionService;

    @InjectMocks
    private PaymentController controller;

    private MockHttpSession sessionWithUser(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }

    private User buildUser(Long userId, UserRole role) {
        User user = User.builder()
                .userId("uid-" + userId)
                .email("user-" + userId + "@example.com")
                .role(role)
                .build();
        user.setId(userId);
        user.setTenantId("tenant-payment-guard");
        return user;
    }

    private PaymentResponse buildPaymentResponse(Long payerId) {
        return PaymentResponse.builder()
                .id(7001L)
                .paymentId(PAYMENT_PUBLIC_ID)
                .orderId("ORD-OWNERSHIP-0001")
                .status(Payment.PaymentStatus.APPROVED.name())
                .payerId(payerId)
                .recipientId(CONSULTANT_USER_ID)
                .build();
    }

    @Nested
    @DisplayName("getPayment 단건 조회")
    class GetPayment {

        @Test
        @DisplayName("CLIENT 본인 결제는 200 OK + payerId 일치 응답")
        void getPayment_clientOwnsPayment_returns200() {
            MockHttpSession session = sessionWithUser(buildUser(OWNER_USER_ID, UserRole.CLIENT));
            when(paymentService.getPayment(PAYMENT_PUBLIC_ID))
                    .thenReturn(buildPaymentResponse(OWNER_USER_ID));

            ResponseEntity<ApiResponse<PaymentResponse>> response =
                    controller.getPayment(PAYMENT_PUBLIC_ID, session);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().isSuccess()).isTrue();
            assertThat(response.getBody().getData().getPayerId()).isEqualTo(OWNER_USER_ID);
        }

        @Test
        @DisplayName("CLIENT 타인 결제 호출은 AccessDeniedException 발생")
        void getPayment_clientCallsOthers_throwsAccessDenied() {
            MockHttpSession session = sessionWithUser(buildUser(OTHER_USER_ID, UserRole.CLIENT));
            when(paymentService.getPayment(PAYMENT_PUBLIC_ID))
                    .thenReturn(buildPaymentResponse(OWNER_USER_ID));

            assertThatThrownBy(() -> controller.getPayment(PAYMENT_PUBLIC_ID, session))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("본인 결제 정보");
        }

        @Test
        @DisplayName("ADMIN(재무 권한) 호출은 payerId 무관하게 200 OK")
        void getPayment_adminCaller_returns200() {
            User admin = buildUser(ADMIN_USER_ID, UserRole.ADMIN);
            MockHttpSession session = sessionWithUser(admin);
            when(dynamicPermissionService.hasPermission(admin, ErpRestrictedPermissions.FINANCIAL_VIEW))
                    .thenReturn(true);
            when(paymentService.getPayment(PAYMENT_PUBLIC_ID))
                    .thenReturn(buildPaymentResponse(OWNER_USER_ID));

            ResponseEntity<ApiResponse<PaymentResponse>> response =
                    controller.getPayment(PAYMENT_PUBLIC_ID, session);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().getData().getPayerId()).isEqualTo(OWNER_USER_ID);
        }

        @Test
        @DisplayName("STAFF 재무 권한 없이 타인 결제 → AccessDeniedException")
        void getPayment_staffWithoutFinance_throwsAccessDenied() {
            User staff = buildUser(STAFF_USER_ID, UserRole.STAFF);
            MockHttpSession session = sessionWithUser(staff);
            when(dynamicPermissionService.hasPermission(staff, ErpRestrictedPermissions.FINANCIAL_VIEW))
                    .thenReturn(false);
            when(dynamicPermissionService.hasPermission(staff, ErpRestrictedPermissions.FINANCIAL_MANAGE))
                    .thenReturn(false);
            when(paymentService.getPayment(PAYMENT_PUBLIC_ID))
                    .thenReturn(buildPaymentResponse(OWNER_USER_ID));

            assertThatThrownBy(() -> controller.getPayment(PAYMENT_PUBLIC_ID, session))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("본인 결제 정보");
        }

        @Test
        @DisplayName("STAFF FINANCIAL_VIEW 보유 시 타인 결제도 200 OK")
        void getPayment_staffWithFinancialView_returns200() {
            User staff = buildUser(STAFF_USER_ID, UserRole.STAFF);
            MockHttpSession session = sessionWithUser(staff);
            when(dynamicPermissionService.hasPermission(staff, ErpRestrictedPermissions.FINANCIAL_VIEW))
                    .thenReturn(true);
            when(paymentService.getPayment(PAYMENT_PUBLIC_ID))
                    .thenReturn(buildPaymentResponse(OWNER_USER_ID));

            ResponseEntity<ApiResponse<PaymentResponse>> response =
                    controller.getPayment(PAYMENT_PUBLIC_ID, session);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().getData()).isNotNull();
        }
    }

    @Nested
    @DisplayName("getPaymentsByPayerId 결제자별 목록 조회")
    class GetPaymentsByPayer {

        private final Pageable pageable = PageRequest.of(0, 20);

        @Test
        @DisplayName("CLIENT 본인 ID 로 호출 시 200 OK + 서비스 위임")
        void listByPayer_clientCallsSelf_delegatesToService() {
            MockHttpSession session = sessionWithUser(buildUser(OWNER_USER_ID, UserRole.CLIENT));
            Page<PaymentResponse> page = new PageImpl<>(java.util.List.of(buildPaymentResponse(OWNER_USER_ID)));
            when(paymentService.getPaymentsByPayerId(OWNER_USER_ID, pageable)).thenReturn(page);

            ResponseEntity<ApiResponse<Map<String, Object>>> response =
                    controller.getPaymentsByPayerId(OWNER_USER_ID, pageable, session);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().getData()).containsEntry("totalElements", 1L);
            verify(paymentService).getPaymentsByPayerId(OWNER_USER_ID, pageable);
        }

        @Test
        @DisplayName("CLIENT 타인 payerId 호출은 AccessDeniedException — 서비스 미호출")
        void listByPayer_clientCallsOthers_throwsAccessDenied() {
            MockHttpSession session = sessionWithUser(buildUser(OWNER_USER_ID, UserRole.CLIENT));

            assertThatThrownBy(() -> controller.getPaymentsByPayerId(OTHER_USER_ID, pageable, session))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("본인 결제 정보");
            verify(paymentService, never()).getPaymentsByPayerId(any(), any());
        }

        @Test
        @DisplayName("ADMIN(재무 권한) 호출은 임의의 payerId 로 정상 위임")
        void listByPayer_adminCaller_delegatesToService() {
            User admin = buildUser(ADMIN_USER_ID, UserRole.ADMIN);
            MockHttpSession session = sessionWithUser(admin);
            when(dynamicPermissionService.hasPermission(admin, ErpRestrictedPermissions.FINANCIAL_VIEW))
                    .thenReturn(true);
            when(paymentService.getPaymentsByPayerId(OWNER_USER_ID, pageable))
                    .thenReturn(new PageImpl<>(java.util.List.of(buildPaymentResponse(OWNER_USER_ID))));

            ResponseEntity<ApiResponse<Map<String, Object>>> response =
                    controller.getPaymentsByPayerId(OWNER_USER_ID, pageable, session);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            verify(paymentService).getPaymentsByPayerId(OWNER_USER_ID, pageable);
        }

        @Test
        @DisplayName("STAFF 재무 권한 없이 타인 payerId → AccessDeniedException — 서비스 미호출")
        void listByPayer_staffWithoutFinance_throwsAccessDenied() {
            User staff = buildUser(STAFF_USER_ID, UserRole.STAFF);
            MockHttpSession session = sessionWithUser(staff);
            when(dynamicPermissionService.hasPermission(staff, ErpRestrictedPermissions.FINANCIAL_VIEW))
                    .thenReturn(false);
            when(dynamicPermissionService.hasPermission(staff, ErpRestrictedPermissions.FINANCIAL_MANAGE))
                    .thenReturn(false);

            assertThatThrownBy(() -> controller.getPaymentsByPayerId(OWNER_USER_ID, pageable, session))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("본인 결제 정보");
            verify(paymentService, never()).getPaymentsByPayerId(any(), any());
        }
    }
}
