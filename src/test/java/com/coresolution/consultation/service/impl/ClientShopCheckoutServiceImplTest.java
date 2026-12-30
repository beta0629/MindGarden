package com.coresolution.consultation.service.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.ClientRegistrationConstants;
import com.coresolution.consultation.constant.PointTenantPolicyKeys;
import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.constant.ShopCheckoutConstants;
import com.coresolution.consultation.constant.ShopClientOrderStatus;
import com.coresolution.consultation.constant.ShopOrderFulfillmentMessages;
import com.coresolution.consultation.constant.ShopOrderFulfillmentRetryConstants;
import com.coresolution.consultation.constant.ShopOrderFulfillmentStatus;
import com.coresolution.consultation.dto.PaymentRequest;
import com.coresolution.consultation.dto.shop.EffectivePointTenantPolicies;
import com.coresolution.consultation.dto.shop.ShopCartLineRequest;
import com.coresolution.consultation.dto.shop.ShopCatalogOffer;
import com.coresolution.consultation.dto.shop.ShopCheckoutRequest;
import com.coresolution.consultation.dto.shop.ShopCheckoutResponse;
import com.coresolution.consultation.dto.shop.ShopOrderResponse;
import com.coresolution.consultation.dto.shop.ShopPointBalanceResponse;
import com.coresolution.consultation.dto.shop.ShopPreparePaymentRequest;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.Payment;
import com.coresolution.consultation.entity.ShopOrderFulfillmentEvent;
import com.coresolution.consultation.entity.ShopCart;
import com.coresolution.consultation.entity.ShopCartLine;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.entity.ShopClientOrder;
import com.coresolution.consultation.entity.ShopClientOrderLine;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.ShopOrderClosedForPaymentException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.PaymentRepository;
import com.coresolution.consultation.repository.ShopCartLineRepository;
import com.coresolution.consultation.repository.ShopCartRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.repository.ShopClientOrderLineRepository;
import com.coresolution.consultation.repository.ShopClientOrderRepository;
import com.coresolution.consultation.repository.ShopOrderFulfillmentEventRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.ClientPointWalletService;
import com.coresolution.consultation.service.ClientProfilePhoneVerificationService;
import com.coresolution.consultation.service.ClientShopCatalogService;
import com.coresolution.consultation.service.ShopOrderableSkuService;
import com.coresolution.consultation.service.ClientShopConsultantMappingService;
import com.coresolution.consultation.service.PaymentService;
import com.coresolution.consultation.service.PointTenantPolicyService;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import com.coresolution.consultation.service.ShopCatalogSkuEventPriceResolver;
import com.coresolution.consultation.service.ShopNotificationHelper;
import com.coresolution.consultation.service.ShopOrderFulfillmentService;
import com.coresolution.consultation.service.portone.PortOneShopPaidMatch;
import com.coresolution.consultation.service.portone.PortOnePaymentPaidState;
import com.coresolution.consultation.service.portone.PortOneV2PaymentCancelService;
import com.coresolution.consultation.service.portone.PortOneV2PaymentVerifyService;
import com.coresolution.consultation.service.portone.PortOneVerifyUnknownRetryOutcome;
import com.coresolution.consultation.service.portone.PortOneVerifyUnknownRetryTracker;
import com.coresolution.consultation.service.shop.ShopConsultationFulfillmentHook;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.monitoring.SchedulerFailureNotifier;
import com.coresolution.core.service.TenantPgConfigurationService;
import com.coresolution.core.util.StatusCodeHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * {@link ClientShopCheckoutServiceImpl} PG·포인트·정책 연동 단위 검증.
 *
 * @author MindGarden
 * @since 2026-05-19
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ClientShopCheckoutServiceImpl")
class ClientShopCheckoutServiceImplTest {

    private static final String TENANT = "tenant-shop";
    private static final String ORDER_ID = "order-pub-1";
    private static final Long CLIENT_ID = 99L;

    @Mock
    private ShopCartRepository shopCartRepository;
    @Mock
    private ShopCartLineRepository shopCartLineRepository;
    @Mock
    private ShopCatalogSkuRepository shopCatalogSkuRepository;
    @Mock
    private ShopClientOrderRepository shopClientOrderRepository;
    @Mock
    private ShopClientOrderLineRepository shopClientOrderLineRepository;
    @Mock
    private ConsultantClientMappingRepository consultantClientMappingRepository;
    @Mock
    private AdminService adminService;
    @Mock
    private ClientPointWalletService clientPointWalletService;
    @Mock
    private PointTenantPolicyService pointTenantPolicyService;
    @Mock
    private PaymentService paymentService;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ClientProfilePhoneVerificationService clientProfilePhoneVerificationService;
    @Mock
    private ShopOrderFulfillmentService shopOrderFulfillmentService;
    @Mock
    private ShopOrderFulfillmentEventRepository shopOrderFulfillmentEventRepository;
    @Mock
    private ClientShopConsultantMappingService clientShopConsultantMappingService;

    @Mock
    private ShopNotificationHelper shopNotificationHelper;

    @Mock
    private TenantPgConfigurationService tenantPgConfigurationService;

    @Mock
    private ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;

    @Mock
    private ShopCatalogSkuEventPriceResolver shopCatalogSkuEventPriceResolver;

    @Mock
    private ClientShopCatalogService clientShopCatalogService;

    @Mock
    private ShopOrderableSkuService shopOrderableSkuService;

    @Mock
    private PortOneV2PaymentCancelService portOneV2PaymentCancelService;

    @Mock
    private PortOneV2PaymentVerifyService portOneV2PaymentVerifyService;

    @Mock
    private PortOneVerifyUnknownRetryTracker portOneVerifyUnknownRetryTracker;

    @Mock
    private ObjectProvider<SchedulerFailureNotifier> schedulerFailureNotifierProvider;

    @Mock
    private SchedulerFailureNotifier schedulerFailureNotifier;

    @Mock
    private PlatformTransactionManager transactionManager;

    @InjectMocks
    private ClientShopCheckoutServiceImpl service;

    /** checkout() 휴대폰 인증 게이트 — 기본 픽스처는 인증 완료 내담자(개별 테스트 스텁이 우선) */
    @BeforeEach
    void stubVerifiedClientForCheckout() {
        User verifiedClient = User.builder().name("홍길동").phone("enc-01012345678").build();
        verifiedClient.setId(CLIENT_ID);
        verifiedClient.setTenantId(TENANT);
        lenient().when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(verifiedClient));
        lenient().when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(verifiedClient))
                .thenReturn(true);
        lenient().when(portOneV2PaymentVerifyService.transientStatusMaxAttempts())
                .thenReturn(PortOneV2PaymentVerifyService.TRANSIENT_STATUS_MAX_ATTEMPTS);
        lenient().when(portOneVerifyUnknownRetryTracker.isExhausted(any())).thenReturn(false);
        lenient().when(portOneVerifyUnknownRetryTracker.shouldPollAfterExhausted(any())).thenReturn(true);
        lenient().when(portOneVerifyUnknownRetryTracker.recordUnknownAndDecide(anyString(), anyString()))
                .thenReturn(PortOneVerifyUnknownRetryOutcome.RETRYABLE);
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("getOrder — fulfillmentLines·REFUNDED 상태 포함")
    void getOrder_includesFulfillmentLinesAndRefundedStatus() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.REFUNDED);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()))
                .thenReturn(List.of());
        ShopOrderFulfillmentEvent event = ShopOrderFulfillmentEvent.builder()
                .orderPublicId(ORDER_ID)
                .skuCode("SKU-C")
                .category("CONSULTATION")
                .status("COMPLETED")
                .message("done")
                .build();
        when(shopOrderFulfillmentEventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(
                        TENANT, ORDER_ID))
                .thenReturn(List.of(event));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.REFUNDED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of());

        ShopOrderResponse response = service.getOrder(TENANT, CLIENT_ID, ORDER_ID);

        assertEquals(ShopClientOrderStatus.REFUNDED, response.getStatus());
        assertEquals(1, response.getFulfillmentLines().size());
        assertEquals("SKU-C", response.getFulfillmentLines().get(0).getSkuCode());
        assertEquals("CONSULTATION", response.getFulfillmentLines().get(0).getCategory());
        assertEquals("COMPLETED", response.getFulfillmentLines().get(0).getStatus());
        assertEquals(Boolean.FALSE, response.getFulfillmentLines().get(0).getRetryable());
        assertEquals(response.getFulfillmentLines(), response.getFulfillmentEvents());
        assertEquals(Boolean.FALSE, response.getClientFulfillRetryAttempted());
        assertEquals(null, response.getPaymentId());
    }

    @Test
    @DisplayName("getOrder — FAILED + retryable 메시지 → fulfillmentLines[0].retryable true")
    void getOrder_failedRetryable_setsRetryableTrueOnFulfillmentLines() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.PAID);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()))
                .thenReturn(List.of());
        ShopOrderFulfillmentEvent event = ShopOrderFulfillmentEvent.builder()
                .orderPublicId(ORDER_ID)
                .skuCode("SKU-FAIL")
                .category("CONSULTATION")
                .status("FAILED")
                .message("Consultation ERP sync failed (retryable)")
                .build();
        when(shopOrderFulfillmentEventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(
                        TENANT, ORDER_ID))
                .thenReturn(List.of(event));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.REFUNDED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of());

        ShopOrderResponse response = service.getOrder(TENANT, CLIENT_ID, ORDER_ID);

        assertEquals(1, response.getFulfillmentLines().size());
        assertEquals("FAILED", response.getFulfillmentLines().get(0).getStatus());
        assertEquals(Boolean.TRUE, response.getFulfillmentLines().get(0).getRetryable());
        assertEquals(response.getFulfillmentLines(), response.getFulfillmentEvents());
        assertEquals(Boolean.TRUE, response.getFulfillmentEvents().get(0).getRetryable());
    }

    @Test
    @DisplayName("getOrder — 결제 행이 있으면 paymentId·paymentStatus 포함")
    void getOrder_includesPaymentIdWhenPaymentExists() {
        ShopClientOrder order = pendingOrder(1_000L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        Payment payment = Payment.builder()
                .paymentId("PAY_1789716701414_178df348")
                .orderId(ORDER_ID)
                .amount(java.math.BigDecimal.valueOf(1_000L))
                .status(Payment.PaymentStatus.PENDING)
                .method(Payment.PaymentMethod.CARD)
                .provider(Payment.PaymentProvider.IAMPORT)
                .payerId(CLIENT_ID)
                .build();
        payment.setId(901L);
        payment.setTenantId(TENANT);

        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()))
                .thenReturn(List.of());
        when(shopOrderFulfillmentEventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(
                        TENANT, ORDER_ID))
                .thenReturn(List.of());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.REFUNDED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of(payment));

        ShopOrderResponse response = service.getOrder(TENANT, CLIENT_ID, ORDER_ID);

        assertEquals("PAY_1789716701414_178df348", response.getPaymentId());
        assertEquals("PENDING", response.getPaymentStatus());
        assertEquals(ShopClientOrderStatus.PENDING_PAYMENT, response.getStatus());
    }

    @Test
    @DisplayName("getOrder — 결제 없으면 paymentId·paymentStatus null")
    void getOrder_paymentAbsent_paymentIdNull() {
        ShopClientOrder order = pendingOrder(0L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()))
                .thenReturn(List.of());
        when(shopOrderFulfillmentEventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(
                        TENANT, ORDER_ID))
                .thenReturn(List.of());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        TENANT, ORDER_ID, Payment.PaymentStatus.REFUNDED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of());

        ShopOrderResponse response = service.getOrder(TENANT, CLIENT_ID, ORDER_ID);

        assertEquals(null, response.getPaymentId());
        assertEquals(null, response.getPaymentStatus());
    }

    @Test
    @DisplayName("PG 승인 시 cashDue 기준 POINT_EARN")
    void completeOrderOnPaymentApproved_creditsEarnOnCashDue() {
        ShopClientOrder order = pendingOrder(5_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubEarnPolicies(100, 0L);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        verify(clientPointWalletService).creditEarn(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(50L),
                eq(ShopCheckoutConstants.pointEarnKey(ORDER_ID)));
        verify(shopNotificationHelper).notifyOrderPaid(TENANT, order);
        verify(shopNotificationHelper).notifyPointEarned(TENANT, order, 50L);
    }

    @Test
    @DisplayName("적립 상한(earn_cap_per_order) 적용")
    void completeOrderOnPaymentApproved_earnCapApplied() {
        ShopClientOrder order = pendingOrder(0L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubEarnPolicies(1_000, 500L);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        verify(clientPointWalletService).creditEarn(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(500L),
                eq(ShopCheckoutConstants.pointEarnKey(ORDER_ID)));
    }

    @Test
    @DisplayName("PG 승인 시 PAID·POINT_COMMIT 멱등")
    void completeOrderOnPaymentApproved_commitsPointsAndSetsPaid() {
        ShopClientOrder order = pendingOrder(5_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubDefaultPolicies();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(clientPointWalletService).commitHold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(5_000L),
                eq(ShopCheckoutConstants.pointCommitKey(ORDER_ID)));
        verify(shopClientOrderRepository).save(order);
        verify(shopOrderFulfillmentService, times(1)).fulfillPaidOrder(TENANT, order);
        verify(shopNotificationHelper).notifyOrderPaid(TENANT, order);
        verify(shopNotificationHelper, never()).notifyPointEarned(any(), any(), anyLong());
    }

    @Test
    @DisplayName("활성 TX 동기화 시 fulfill 은 afterCommit 이후에만 실행 (APPROVED 가시성)")
    void completeOrderOnPaymentApproved_defersFulfillUntilAfterCommit() {
        ShopClientOrder order = pendingOrder(5_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubDefaultPolicies();
        TransactionSynchronizationManager.initSynchronization();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(shopOrderFulfillmentService, never()).fulfillPaidOrder(any(), any());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(shopOrderFulfillmentService, times(1)).fulfillPaidOrder(TENANT, order);
    }

    @Test
    @DisplayName("afterCommit fulfill — tenant null로 시작해도 tid 설정 후 fulfill·종료 시 previous 복구")
    void completeOrderOnPaymentApproved_afterCommit_setsTenantEvenIfCleared() {
        ShopClientOrder order = pendingOrder(5_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubDefaultPolicies();
        TransactionSynchronizationManager.initSynchronization();
        TenantContextHolder.clear();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        verify(shopOrderFulfillmentService, never()).fulfillPaidOrder(any(), any());

        // webhook finally clear 레이스 시뮬: afterCommit 직전 tenant null
        TenantContextHolder.clear();
        doAnswer(inv -> {
            assertEquals(TENANT, TenantContextHolder.peekTenantId());
            return null;
        }).when(shopOrderFulfillmentService).fulfillPaidOrder(eq(TENANT), any());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(shopOrderFulfillmentService, times(1)).fulfillPaidOrder(TENANT, order);
        assertNull(TenantContextHolder.peekTenantId());
    }

    @Test
    @DisplayName("이미 PAID면 commit 재호출 없음·fulfillPaidOrder 1회(수리 경로)")
    void completeOrderOnPaymentApproved_alreadyPaid_retriesFulfillmentOnly() {
        ShopClientOrder order = pendingOrder(3_000L);
        order.setStatus(ShopClientOrderStatus.PAID);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        verify(clientPointWalletService, never()).commitHold(
                eq(TENANT), eq(CLIENT_ID), eq(ORDER_ID), eq(3_000L), eq(ShopCheckoutConstants.pointCommitKey(ORDER_ID)));
        verify(shopClientOrderRepository, never()).save(order);
        verify(shopNotificationHelper, never()).notifyOrderPaid(any(), any());
        verify(shopOrderFulfillmentService, times(1)).fulfillPaidOrder(TENANT, order);
    }

    @Test
    @DisplayName("EXPIRED 주문은 PG 승인이 늦게 와도 PAID 로 되살리지 않는다(늦은 결제는 PG 자동 취소 대상)")
    void completeOrderOnPaymentApproved_expired_notRevived() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.EXPIRED);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        assertThrows(ShopOrderClosedForPaymentException.class,
                () -> service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.EXPIRED, order.getStatus());
        verify(clientPointWalletService, never()).commitHold(any(), any(), any(), anyLong(), any());
        verify(shopClientOrderRepository, never()).save(order);
        verify(shopNotificationHelper, never()).notifyOrderPaid(any(), any());
    }

    @Test
    @DisplayName("CANCELLED 주문도 PG 승인이 늦게 와도 PAID 로 되살리지 않는다")
    void completeOrderOnPaymentApproved_cancelled_notRevived() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.CANCELLED);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        assertThrows(ShopOrderClosedForPaymentException.class,
                () -> service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.CANCELLED, order.getStatus());
        verify(clientPointWalletService, never()).commitHold(any(), any(), any(), anyLong(), any());
        verify(shopClientOrderRepository, never()).save(order);
    }

    @Test
    @DisplayName("쇼핑 주문 없으면 false")
    void completeOrderOnPaymentApproved_noOrder_returnsFalse() {
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.empty());
        assertFalse(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
    }

    @Test
    @DisplayName("이미 PAID면 PG 실패 hold 해제 미호출")
    void releaseOrderHoldOnPaymentFailure_alreadyPaid_noRelease() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.PAID);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        assertTrue(service.releaseOrderHoldOnPaymentFailure(TENANT, ORDER_ID));

        verify(clientPointWalletService, never()).releaseHold(any(), any(), any(), anyLong(), any());
        verify(shopClientOrderRepository, never()).save(order);
        verify(shopOrderFulfillmentService, never()).reversePaidOrderFulfillment(any(), any());
    }

    @Test
    @DisplayName("PAID 주문 PG 취소·환불 — 회기 원복·포인트 restore/clawback 후 REFUNDED")
    void reconcileOrderOnPaymentCancelOrRefund_paid_reversesAndRefunds() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.PAID);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderRepository.save(order)).thenReturn(order);
        stubDefaultPolicies();

        assertTrue(service.reconcileOrderOnPaymentCancelOrRefund(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.REFUNDED, order.getStatus());
        verify(shopOrderFulfillmentService).reversePaidOrderFulfillment(TENANT, order);
        verify(clientPointWalletService).restoreRedeemOnRefund(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(2_000L),
                eq(ShopCheckoutConstants.pointCommitReversalKey(ORDER_ID)));
        verify(shopClientOrderRepository).save(order);
        verify(shopNotificationHelper).notifyOrderRefunded(TENANT, order);
    }

    @Test
    @DisplayName("이미 REFUNDED — reverse·포인트 멱등 수리만, 상태·알림 재전이 없음")
    void reconcileOrderOnPaymentCancelOrRefund_alreadyRefunded_idempotent() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.REFUNDED);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubDefaultPolicies();

        assertTrue(service.reconcileOrderOnPaymentCancelOrRefund(TENANT, ORDER_ID));

        verify(shopOrderFulfillmentService).reversePaidOrderFulfillment(TENANT, order);
        verify(clientPointWalletService).restoreRedeemOnRefund(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(2_000L),
                eq(ShopCheckoutConstants.pointCommitReversalKey(ORDER_ID)));
        verify(shopClientOrderRepository, never()).save(order);
        verify(shopNotificationHelper, never()).notifyOrderRefunded(any(), any());
    }

    @Test
    @DisplayName("afterCommit fulfill 예외 — FAILED(retryable) sentinel 영속 호출")
    void completeOrderOnPaymentApproved_afterCommit_fulfillThrows_persistsSentinel() {
        ShopClientOrder order = pendingOrder(5_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubDefaultPolicies();
        TransactionSynchronizationManager.initSynchronization();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        verify(shopOrderFulfillmentService, never()).fulfillPaidOrder(any(), any());

        doThrow(new IllegalStateException("fulfill boom"))
                .when(shopOrderFulfillmentService)
                .fulfillPaidOrder(eq(TENANT), any());

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(shopOrderFulfillmentService).fulfillPaidOrder(eq(TENANT), any());
        verify(shopOrderFulfillmentService).persistRetryableFailedSentinelIfNeeded(
                eq(TENANT), any(), any(IllegalStateException.class));
    }

    @Test
    @DisplayName("매핑 없는 PAID 주문 — afterCommit 이행이 REQUIRES_NEW 로 FAILED(retryable) 이벤트를 커밋")
    void completeOrderOnPaymentApproved_noMapping_afterCommitCommitsFailedEventInRequiresNew() {
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        ShopOrderFulfillmentEventRepository eventRepository = mock(ShopOrderFulfillmentEventRepository.class);
        ShopOrderFulfillmentServiceImpl realFulfillment = new ShopOrderFulfillmentServiceImpl(
                eventRepository,
                shopClientOrderLineRepository,
                shopClientOrderRepository,
                mock(ShopConsultationFulfillmentHook.class),
                shopNotificationHelper,
                mock(ConsultantClientMappingRepository.class),
                mock(StatusCodeHelper.class),
                mock(AdminService.class),
                paymentRepository,
                txManager);
        ReflectionTestUtils.setField(service, "shopOrderFulfillmentService", realFulfillment);
        ReflectionTestUtils.setField(service, "transactionManager", txManager);

        ShopClientOrder order = pendingOrder(0L);
        order.setId(888L);
        // 이미 PAID 인 주문의 이행 재시도는 결제 확정 게이트를 다시 타지 않는다.
        // 확정 전 매핑 없음 거절은 completeOrder 게이트 테스트가 본다.
        order.setStatus(ShopClientOrderStatus.PAID);
        ShopClientOrderLine orderLine = ShopClientOrderLine.builder()
                .clientOrder(order)
                .lineNo(1)
                .sku(consultationCartLine(10_000L).getSku())
                .skuCodeSnapshot("SKU-1")
                .quantity(1)
                .consultantClientMappingId(null)
                .build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(888L))
                .thenReturn(List.of(orderLine));
        when(eventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(TENANT, ORDER_ID))
                .thenReturn(List.of());
        List<ShopOrderFulfillmentEvent> savedInNewTransaction = new ArrayList<>();
        when(eventRepository.save(any(ShopOrderFulfillmentEvent.class))).thenAnswer(inv -> {
            if (txManager.insideNewTransaction) {
                savedInNewTransaction.add(inv.getArgument(0));
            }
            return inv.getArgument(0);
        });
        TransactionSynchronizationManager.initSynchronization();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(eventRepository, never()).save(any());

        // afterCommit 시점에도 부모 트랜잭션 리소스는 바인딩된 상태 (Spring 커밋 후 정리 전)
        txManager.outerBound = true;
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        assertEquals(1, savedInNewTransaction.size());
        ShopOrderFulfillmentEvent saved = savedInNewTransaction.get(0);
        assertEquals(ShopOrderFulfillmentStatus.FAILED, saved.getStatus());
        assertEquals(ShopOrderFulfillmentMessages.CONSULTATION_MAPPING_MISSING_FAILED, saved.getMessage());
        assertEquals(TENANT, saved.getTenantId());
        assertTrue(ShopOrderFulfillmentRetryConstants.isRetryableFailed(saved.getStatus(), saved.getMessage()));
        assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, txManager.lastBeginPropagation);
        assertEquals(1, txManager.suspends);
        assertEquals(1, txManager.begins);
        assertEquals(1, txManager.commits);
        assertEquals(0, txManager.rollbacks);
        assertTrue(txManager.outerBound);
    }

    @Test
    @DisplayName("PENDING_PAYMENT PG 취소 — hold 해제·CREATED (기존 release 경로)")
    void reconcileOrderOnPaymentCancelOrRefund_pending_releasesHold() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderRepository.save(order)).thenReturn(order);

        assertTrue(service.reconcileOrderOnPaymentCancelOrRefund(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.CREATED, order.getStatus());
        verify(shopOrderFulfillmentService, never()).reversePaidOrderFulfillment(any(), any());
        verify(clientPointWalletService).releaseHold(eq(TENANT), eq(CLIENT_ID), eq(ORDER_ID), eq(2_000L),
                eq(ShopCheckoutConstants.pointReleaseKey(ORDER_ID)));
    }

    @Test
    @DisplayName("CONSULTATION 라인 — 활성 매핑이 있으면 consultantClientMappingId 설정")
    void checkout_consultationLine_setsConsultantClientMappingId() {
        String idemKey = "idem-consult-mapping";
        long subtotal = 30_000L;
        ShopCartLine line = consultationCartLine(subtotal);
        ShopCart cart = line.getCart();
        long mappingId = 42L;

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(eligibleMapping(
                        mappingId, ConsultantClientMapping.MappingStatus.ACTIVE, null, "상품")));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals("PAYMENT", response.getNextStep());
        assertEquals(1, lineCaptor.getAllValues().size());
        assertEquals(mappingId, lineCaptor.getValue().getConsultantClientMappingId());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — 활성 매핑 없는 내담자 체크아웃은 주문 저장 전 거부")
    void checkout_consultationLine_noActiveMapping_rejectsBeforeOrderSave() {
        String idemKey = "idem-consult-no-mapping";
        ShopCartLine line = consultationCartLine(30_000L);
        stubCheckoutUpToMappings(idemKey, line);
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of());

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals("담당 상담사 연결 후 구매할 수 있어요", ex.getMessage());
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
        verify(shopClientOrderLineRepository, never()).save(any());
        verify(clientPointWalletService, never()).hold(any(), any(), any(), anyLong(), any());
        verify(clientShopCatalogService, never()).isVisibleForClientMappings(any(), any(), any());
    }

    @Test
    @DisplayName("월 정액 상품 — 주문 저장·PG 결제 생성 전에 거부")
    void monthlySubscriptionSku_rejectedBeforeOrderAndPayment() {
        String idemKey = "idem-monthly";
        ShopCartLine line = consultationCartLine(30_000L);
        line.getSku().setSourcePackageCode("PACKAGE_010");
        stubCheckoutUpToMappings(idemKey, line);
        when(shopCatalogPackageOfferResolver.resolveLinked(TENANT, line.getSku()))
                .thenReturn(ShopCatalogOffer.unlinked(line.getSku()));
        when(shopCatalogPackageOfferResolver.isMonthlySubscription(TENANT, "PACKAGE_010")).thenReturn(true);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.checkout(TENANT, CLIENT_ID, ShopCheckoutRequest.builder()
                        .idempotencyKey(idemKey).pointsToRedeemMinor(0L).build()));
        assertEquals(MonthlySubscriptionMessages.MSG_ONLINE_PURCHASE_NOT_ALLOWED, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());

        ShopClientOrder order = pendingOrder(0L);
        order.setId(778L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(778L))
                .thenReturn(List.of(ShopClientOrderLine.builder()
                        .clientOrder(order).lineNo(1).sku(line.getSku()).skuCodeSnapshot("SKU-1").quantity(1)
                        .consultantClientMappingId(51L).build()));

        ex = assertThrows(IllegalArgumentException.class,
                () -> service.preparePayment(TENANT, CLIENT_ID, ORDER_ID, new ShopPreparePaymentRequest()));
        assertEquals(MonthlySubscriptionMessages.MSG_ONLINE_PURCHASE_NOT_ALLOWED, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — 활성 매핑이 있어도 카탈로그 노출 규칙에 안 맞으면 거부")
    void checkout_consultationLine_notVisibleForMappings_rejects() {
        String idemKey = "idem-consult-not-visible";
        ShopCartLine line = consultationCartLine(30_000L);
        stubCheckoutUpToMappings(idemKey, line);
        List<ConsultantClientMapping> mappings = List.of(eligibleMapping(
                51L, ConsultantClientMapping.MappingStatus.ACTIVE, consultantUser(501L), "다른 패키지"));
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID)).thenReturn(mappings);
        when(clientShopCatalogService.isVisibleForClientMappings(TENANT, line.getSku(), mappings))
                .thenReturn(false);

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("상담사 묶인 상품 — 그 상담사 배정이 없으면 다른 상담사 배정이 있어도 거부")
    void checkout_boundConsultantSku_noMappingForConsultant_rejects() {
        String idemKey = "idem-consult-bound-missing";
        ShopCartLine line = consultationCartLine(30_000L);
        line.getSku().setConsultantId(601L);
        stubCheckoutUpToMappings(idemKey, line);
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(eligibleMapping(
                        61L, ConsultantClientMapping.MappingStatus.ACTIVE, consultantUser(602L), "상품")));
        stubConsultationVisible();

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("preparePayment — 상담 라인 매핑 없음(기존 주문)이면 PG 결제 생성 전 거부")
    void preparePayment_consultationLineWithoutMapping_rejectsBeforePayment() {
        ShopClientOrder order = pendingOrder(0L);
        order.setId(777L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        ShopClientOrderLine orderLine = ShopClientOrderLine.builder()
                .clientOrder(order)
                .lineNo(1)
                .sku(consultationCartLine(10_000L).getSku())
                .skuCodeSnapshot("SKU-1")
                .quantity(1)
                .consultantClientMappingId(null)
                .build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(777L))
                .thenReturn(List.of(orderLine));
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID)).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.preparePayment(TENANT, CLIENT_ID, ORDER_ID, new ShopPreparePaymentRequest()));
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
        verify(shopOrderableSkuService, never()).findOrderableForClient(any(), any(), any());
    }

    @Test
    @DisplayName("preparePayment — 카테고리가 빈 상담 라인은 매핑 없으면 PG 결제 생성 전 거부")
    void preparePayment_emptyCategoryLineWithoutMapping_rejectsBeforePayment() {
        ShopClientOrder order = pendingOrder(0L);
        order.setId(779L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        ShopCatalogSku sku = cartLine(10_000L).getSku();
        sku.setCatalogCategory("");
        ShopClientOrderLine orderLine = ShopClientOrderLine.builder()
                .clientOrder(order)
                .lineNo(1)
                .sku(sku)
                .skuCodeSnapshot("SKU-1")
                .quantity(1)
                .consultantClientMappingId(null)
                .build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(779L))
                .thenReturn(List.of(orderLine));
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID)).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.preparePayment(TENANT, CLIENT_ID, ORDER_ID, new ShopPreparePaymentRequest()));
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
        verify(shopOrderableSkuService, never()).findOrderableForClient(any(), any(), any());
    }

    @Test
    @DisplayName("preparePayment — 일반 몰 상담 라인은 매핑이 있으면 지정 상품 게이트 없이 결제를 만든다")
    void preparePayment_shopConsultationWithMapping_skipsOfferGates() {
        ShopClientOrder order = pendingOrder(0L);
        order.setId(780L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        order.setConsentPurchase(false);
        order.setConsentUsageRefund(false);
        order.setConsentThirdParty(false);
        ShopClientOrderLine orderLine = ShopClientOrderLine.builder()
                .clientOrder(order)
                .lineNo(1)
                .sku(consultationCartLine(10_000L).getSku())
                .skuCodeSnapshot("SKU-1")
                .quantity(1)
                .consultantClientMappingId(7L)
                .build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(780L))
                .thenReturn(List.of(orderLine));
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(eligibleMapping(
                        7L, ConsultantClientMapping.MappingStatus.ACTIVE, null, "상품")));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                eq(TENANT), eq(ORDER_ID), any()))
                .thenReturn(Optional.empty());
        stubVerifiedPayer();
        when(tenantPgConfigurationService.getActiveConfigurationByProvider(eq(TENANT), any()))
                .thenReturn(null);
        when(paymentService.createPayment(any())).thenReturn(
                com.coresolution.consultation.dto.PaymentResponse.builder()
                        .paymentId("pay-shop")
                        .amount(java.math.BigDecimal.valueOf(10_000L))
                        .status("PENDING")
                        .build());
        when(shopClientOrderRepository.save(any(ShopClientOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.preparePayment(TENANT, CLIENT_ID, ORDER_ID, new ShopPreparePaymentRequest());

        assertEquals("pay-shop", response.getPaymentId());
        verify(shopOrderableSkuService, never()).findOrderableForClient(any(), any(), any());
    }

    @Test
    @DisplayName("preparePayment — 지정 상품 상담 라인은 매핑이 없으면 PG 생성 전 거부")
    void preparePayment_clientOfferConsultationWithoutMapping_rejects() {
        ShopClientOrder order = offerOrder(true);
        ShopCatalogSku sku = stubOfferLine(order);
        sku.setCatalogCategory(ShopCatalogCategory.CONSULTATION);
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID)).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.preparePayment(TENANT, CLIENT_ID, ORDER_ID, new ShopPreparePaymentRequest()));

        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
    }

    @Test
    @DisplayName("카테고리 null SKU — 활성 매핑 없으면 상담 상품으로 보고 주문 저장 전 거부")
    void checkout_nullCategorySku_noActiveMapping_rejectsBeforeOrderSave() {
        String idemKey = "idem-null-category-no-mapping";
        ShopCartLine line = cartLine(30_000L);
        line.getSku().setCatalogCategory(null);
        stubCheckoutUpToMappings(idemKey, line);
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of());

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals("담당 상담사 연결 후 구매할 수 있어요", ex.getMessage());
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(clientShopConsultantMappingService).listActiveMappings(TENANT, CLIENT_ID);
        verify(shopClientOrderRepository, never()).save(any());
        verify(shopClientOrderLineRepository, never()).save(any());
        verify(clientPointWalletService, never()).hold(any(), any(), any(), anyLong(), any());
    }

    @Test
    @DisplayName("카테고리 null SKU — 활성 매핑 있으면 기존 상담 상품처럼 매핑 ID 설정 후 진행")
    void checkout_nullCategorySku_withActiveMapping_setsConsultantClientMappingId() {
        String idemKey = "idem-null-category-mapping";
        ShopCartLine line = cartLine(30_000L);
        line.getSku().setCatalogCategory(null);
        long mappingId = 43L;
        stubCheckoutUpToMappings(idemKey, line);
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(eligibleMapping(
                        mappingId, ConsultantClientMapping.MappingStatus.ACTIVE, null, "상품")));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals("PAYMENT", response.getNextStep());
        assertEquals(1, lineCaptor.getAllValues().size());
        assertEquals(mappingId, lineCaptor.getValue().getConsultantClientMappingId());
        verify(clientShopCatalogService).isVisibleForClientMappings(eq(TENANT), eq(line.getSku()), any());
    }

    @Test
    @DisplayName("preparePayment — 카테고리 null 상담 라인 매핑 없음이면 PG 결제 생성 전 거부")
    void preparePayment_nullCategoryLineWithoutMapping_rejectsBeforePayment() {
        ShopClientOrder order = pendingOrder(0L);
        order.setId(778L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        ShopCatalogSku sku = cartLine(10_000L).getSku();
        sku.setCatalogCategory(null);
        ShopClientOrderLine orderLine = ShopClientOrderLine.builder()
                .clientOrder(order)
                .lineNo(1)
                .sku(sku)
                .skuCodeSnapshot("SKU-1")
                .quantity(1)
                .consultantClientMappingId(null)
                .build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(778L))
                .thenReturn(List.of(orderLine));
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID)).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.preparePayment(TENANT, CLIENT_ID, ORDER_ID, new ShopPreparePaymentRequest()));
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — N>1 중 assigned 1건이면 요청 id 없이 자동 resolve")
    void checkout_consultationLine_uniqueAssignedAmongMany_autoResolves() {
        String idemKey = "idem-consult-unique-assigned";
        long subtotal = 30_000L;
        ShopCartLine line = consultationCartLine(subtotal);
        ShopCart cart = line.getCart();
        long assignedId = 42L;
        long exhaustedId = 99L;

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        User consultant = consultantUser(100L);
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(
                        eligibleMapping(assignedId, ConsultantClientMapping.MappingStatus.ACTIVE, consultant,
                                "상품"),
                        eligibleMapping(exhaustedId, ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED,
                                consultant, "상품")));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals("PAYMENT", response.getNextStep());
        assertEquals(assignedId, lineCaptor.getValue().getConsultantClientMappingId());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — N>1·assigned 0건·요청 id 없으면 selection required")
    void checkout_consultationLine_manyEligibleZeroAssigned_requiresSelection() {
        String idemKey = "idem-consult-zero-assigned";
        long subtotal = 30_000L;
        ShopCartLine line = consultationCartLine(subtotal);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(
                        eligibleMapping(11L, ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED),
                        eligibleMapping(12L, ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED)));

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_SELECTION_REQUIRED, ex.getMessage());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — N>1·assigned 2건·요청 id 없으면 selection required")
    void checkout_consultationLine_twoAssigned_requiresSelection() {
        String idemKey = "idem-consult-two-assigned";
        long subtotal = 30_000L;
        ShopCartLine line = consultationCartLine(subtotal);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(
                        eligibleMapping(21L, ConsultantClientMapping.MappingStatus.ACTIVE, consultantUser(201L)),
                        eligibleMapping(22L, ConsultantClientMapping.MappingStatus.PENDING_PAYMENT,
                                consultantUser(202L))));

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_SELECTION_REQUIRED, ex.getMessage());
    }

    @Test
    @DisplayName("상담사에 묶인 상품은 그 배정 id 만 붙이고 다른 선생님은 고르지 않는다")
    void checkout_boundConsultantSku_usesMatchingMappingWithoutSelection() {
        String idemKey = "idem-consult-bound";
        long subtotal = 30_000L;
        ShopCartLine line = consultationCartLine(subtotal);
        line.getSku().setConsultantId(201L);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(
                        eligibleMapping(21L, ConsultantClientMapping.MappingStatus.ACTIVE, consultantUser(201L), "상품"),
                        eligibleMapping(22L, ConsultantClientMapping.MappingStatus.ACTIVE, consultantUser(202L), "상품")));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(21L, lineCaptor.getValue().getConsultantClientMappingId());
    }

    @Test
    @DisplayName("상담사에 묶인 상품 — 요청이 월 정액이어도 같은 상담사 회기권을 고른다")
    void checkout_boundConsultantSku_requestedMonthly_prefersSessionPass() {
        String idemKey = "idem-consult-bound-monthly";
        ShopCartLine line = consultationCartLine(30_000L);
        line.getSku().setConsultantId(201L);
        User consultant = consultantUser(201L);
        ConsultantClientMapping pass = eligibleMapping(
                21L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant, "상품");
        ConsultantClientMapping monthly = eligibleMapping(
                22L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant, "월 정액");
        monthly.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);

        stubCheckoutUpToMappings(idemKey, line);
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(pass, monthly));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder()
                        .idempotencyKey(idemKey)
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(22L)
                        .build());

        assertEquals(21L, lineCaptor.getValue().getConsultantClientMappingId());
    }

    @Test
    @DisplayName("상담사에 묶인 상품 — 회기권이 없으면 체크아웃에서 spawn 회기권을 붙인다")
    void checkout_boundConsultantSku_requestedMonthlyOnly_spawnsSessionPass() {
        String idemKey = "idem-consult-bound-monthly-only";
        ShopCartLine line = consultationCartLine(30_000L);
        line.getSku().setConsultantId(201L);
        line.getSku().setSessionCount(10);
        User consultant = consultantUser(201L);
        User client = User.builder().name("내담자").build();
        client.setId(CLIENT_ID);
        ConsultantClientMapping monthly = eligibleMapping(
                22L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant, "월 정액");
        monthly.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        monthly.setClient(client);
        ConsultantClientMapping spawned = eligibleMapping(
                99L, ConsultantClientMapping.MappingStatus.PENDING_PAYMENT, consultant, "상품");
        spawned.setClient(client);

        stubCheckoutUpToMappings(idemKey, line);
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(monthly));
        when(consultantClientMappingRepository.findByTenantIdAndConsultantAndClient(
                eq(TENANT), eq(consultant), eq(client)))
                .thenReturn(List.of(monthly));
        when(adminService.createSessionPassMappingWithoutAutoTerminate(any()))
                .thenReturn(spawned);

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder()
                        .idempotencyKey(idemKey)
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(22L)
                        .build());

        assertEquals(99L, lineCaptor.getValue().getConsultantClientMappingId());
        verify(adminService).createSessionPassMappingWithoutAutoTerminate(any());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — 요청이 월 정액이어도 같은 상담사 회기권을 고른다")
    void checkout_consultationLine_requestedMonthly_prefersSessionPass() {
        String idemKey = "idem-consult-unbound-monthly";
        ShopCartLine line = consultationCartLine(30_000L);
        User consultant = consultantUser(301L);
        ConsultantClientMapping pass = eligibleMapping(
                31L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant, "상품");
        ConsultantClientMapping monthly = eligibleMapping(
                32L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant, "월 정액");
        monthly.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);

        stubCheckoutUpToMappings(idemKey, line);
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(pass, monthly));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder()
                        .idempotencyKey(idemKey)
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(32L)
                        .build());

        assertEquals(31L, lineCaptor.getValue().getConsultantClientMappingId());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — 동일 상담사 매핑 2건·요청 id 없으면 자동 resolve")
    void checkout_consultationLine_sameConsultantTwoMappings_autoResolves() {
        String idemKey = "idem-consult-same-consultant";
        long subtotal = 30_000L;
        ShopCartLine line = consultationCartLine(subtotal);
        line.getSku().setTitle("E2E-1125");
        ShopCart cart = line.getCart();
        User consultant = consultantUser(301L);

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        ConsultantClientMapping older = eligibleMapping(31L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant,
                "무료1회");
        older.setStartDate(LocalDateTime.of(2026, 1, 1, 9, 0));
        ConsultantClientMapping newer = eligibleMapping(32L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant,
                "E2E-1125");
        newer.setStartDate(LocalDateTime.of(2026, 2, 1, 9, 0));
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(older, newer));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(32L, lineCaptor.getValue().getConsultantClientMappingId());
    }

    @Test
    @DisplayName("CONSULTATION 라인 — 장바구니 상품명과 packageName 일치 매핑 자동 선택")
    void checkout_consultationLine_cartTitleMatchesPackage_bindsMatchingMapping() {
        String idemKey = "idem-consult-title-bind";
        long subtotal = 30_000L;
        ShopCartLine line = consultationCartLine(subtotal);
        line.getSku().setTitle("E2E-1125");
        ShopCart cart = line.getCart();
        User consultant = consultantUser(302L);

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        stubConsultationVisible();
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID))
                .thenReturn(List.of(
                        eligibleMapping(41L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant, "무료1회"),
                        eligibleMapping(42L, ConsultantClientMapping.MappingStatus.ACTIVE, consultant, "E2E-1125")));

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(42L, lineCaptor.getValue().getConsultantClientMappingId());
    }

    @Test
    @DisplayName("checkout Idempotency-Key가 pointHoldKey로 hold에 전달된다")
    void checkout_idempotencyKey_mapsToPointHoldKey() {
        String idemKey = "idem-hold-map";
        long subtotal = 50_000L;
        long points = 10_000L;
        ShopCartLine line = cartLine(subtotal);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(points).heldMinor(0L).build());

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(points)
                .build();

        ShopCheckoutResponse response = service.checkout(TENANT, CLIENT_ID, request);

        assertEquals("PAYMENT", response.getNextStep());
        String orderPublicId = orderCaptor.getValue().getPublicId();
        verify(clientPointWalletService).hold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(orderPublicId),
                eq(points),
                eq(ShopCheckoutConstants.pointHoldKey(idemKey)));
        verify(clientPointWalletService, never()).commitHold(any(), any(), any(), anyLong(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — CREATED→EXPIRED·hold 해제")
    void expireOrderHold_pendingOrder_expiresAndReleasesHold() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubNoPaymentsForOrder();

        assertTrue(service.expireOrderHold(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.EXPIRED, order.getStatus());
        verify(clientPointWalletService).releaseHold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(2_000L),
                eq(ShopCheckoutConstants.pointReleaseKey(ORDER_ID)));
        verify(shopClientOrderRepository).save(order);
        verify(shopNotificationHelper).notifyOrderHoldExpired(TENANT, order);
        verify(portOneV2PaymentVerifyService, never()).resolvePaidState(any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — 이미 EXPIRED면 멱등 false")
    void expireOrderHold_alreadyExpired_idempotentFalse() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.EXPIRED);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));
        verify(clientPointWalletService, never()).releaseHold(any(), any(), any(), anyLong(), any());
        verify(shopClientOrderRepository, never()).save(order);
    }

    @Test
    @DisplayName("hold TTL 만료 — PAID면 스킵")
    void expireOrderHold_paid_skips() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.PAID);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));
        verify(clientPointWalletService, never()).releaseHold(any(), any(), any(), anyLong(), any());
    }

    @Test
    @DisplayName("PG 실패 시 hold 해제·PENDING_PAYMENT→CREATED")
    void releaseOrderHoldOnPaymentFailure_releasesAndRevertsStatus() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        assertTrue(service.releaseOrderHoldOnPaymentFailure(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.CREATED, order.getStatus());
        verify(clientPointWalletService).releaseHold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(2_000L),
                eq(ShopCheckoutConstants.pointReleaseKey(ORDER_ID)));
        verify(shopClientOrderRepository).save(order);
        verify(shopNotificationHelper).notifyPaymentFailed(TENANT, order);
    }

    @Test
    @DisplayName("다른 tenantId로 취소 시 주문 없음 거부")
    void cancelOrder_crossTenant_throwsNotFound() {
        when(shopClientOrderRepository.lockByTenantIdAndPublicId("tenant-other", ORDER_ID))
                .thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.cancelOrder("tenant-other", CLIENT_ID, ORDER_ID));

        assertEquals("주문을 찾을 수 없습니다.", ex.getMessage());
        verify(clientPointWalletService, never()).releaseHold(any(), any(), any(), anyLong(), any());
    }

    @Test
    @DisplayName("취소 시 PENDING_PAYMENT도 hold 해제")
    void cancelOrder_pendingPayment_releasesHold() {
        ShopClientOrder order = pendingOrder(1_000L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        service.cancelOrder(TENANT, CLIENT_ID, ORDER_ID);

        ArgumentCaptor<ShopClientOrder> saved = ArgumentCaptor.forClass(ShopClientOrder.class);
        verify(shopClientOrderRepository).save(saved.capture());
        assertEquals(ShopClientOrderStatus.CANCELLED, saved.getValue().getStatus());
        verify(clientPointWalletService).releaseHold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(1_000L),
                eq(ShopCheckoutConstants.pointReleaseKey(ORDER_ID)));
    }

    @Test
    @DisplayName("포인트 전액 체크아웃 시 즉시 PAID·hold·commit")
    void checkout_pointsOnly_paidImmediately() {
        String idemKey = "idem-points-full";
        long subtotal = 10_000L;
        ShopCartLine line = cartLine(subtotal);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubEarnPolicies(100, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(subtotal).heldMinor(0L).build());

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(subtotal)
                .build();

        ShopCheckoutResponse response = service.checkout(TENANT, CLIENT_ID, request);

        assertEquals("DONE", response.getNextStep());
        assertEquals(ShopClientOrderStatus.PAID, response.getStatus());
        assertEquals(0L, response.getCashDueMinor());
        assertEquals(subtotal, response.getPointsRedeemMinor());

        String orderPublicId = orderCaptor.getValue().getPublicId();
        verify(clientPointWalletService).hold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(orderPublicId),
                eq(subtotal),
                eq(ShopCheckoutConstants.pointHoldKey(idemKey)));
        verify(clientPointWalletService).commitHold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(orderPublicId),
                eq(subtotal),
                eq(ShopCheckoutConstants.pointCommitKey(orderPublicId)));
        verify(clientPointWalletService).creditEarn(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(orderPublicId),
                eq(100L),
                eq(ShopCheckoutConstants.pointEarnKey(orderPublicId)));
        verify(shopCartLineRepository).hardDeleteByCartId(cart.getId());
        verify(paymentService, never()).createPayment(any());
        verify(paymentService, never()).getPayment(any());
        verify(paymentRepository, never())
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        anyString(), anyString(), any());
    }

    @Test
    @DisplayName("cashDue>0 체크아웃 시 장바구니를 비우지 않는다")
    void checkout_cashDue_doesNotClearCart() {
        String idemKey = "idem-cash-keep-cart";
        long subtotal = 50_000L;
        ShopCartLine line = cartLine(subtotal);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());

        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals("PAYMENT", response.getNextStep());
        assertEquals(ShopClientOrderStatus.CREATED, response.getStatus());
        verify(shopCartLineRepository, never()).hardDeleteByCartId(anyLong());
        verify(clientPointWalletService, never()).commitHold(any(), any(), any(), anyLong(), any());
    }

    @Test
    @DisplayName("PG 승인(PAID) 시 장바구니를 비운다")
    void completeOrderOnPaymentApproved_clearsCart() {
        ShopClientOrder order = pendingOrder(0L);
        ShopCart cart = ShopCart.builder().clientId(CLIENT_ID).build();
        cart.setId(7L);
        cart.setTenantId(TENANT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        stubDefaultPolicies();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(shopCartLineRepository).hardDeleteByCartId(7L);
    }

    @Test
    @DisplayName("바로 구매 — lines 로만 주문, 장바구니는 읽지도 비우지도 않음, checkoutSource=BUY_NOW")
    void checkout_buyNow_usesLinesWithoutTouchingCart() {
        String idemKey = "idem-buy-now";
        long unitPrice = 45_000L;
        ShopCatalogSku sku = cartLine(unitPrice).getSku();
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopOrderableSkuService.findOrderableForClient(TENANT, sku.getSkuCode(), CLIENT_ID))
                .thenReturn(Optional.of(sku));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder()
                        .idempotencyKey(idemKey)
                        .pointsToRedeemMinor(0L)
                        .lines(List.of(buyNowLine(sku.getSkuCode(), 2)))
                        .build());

        assertEquals("PAYMENT", response.getNextStep());
        assertEquals(unitPrice * 2, response.getSubtotalMinor());
        assertEquals(ShopCheckoutConstants.CHECKOUT_SOURCE_BUY_NOW, orderCaptor.getValue().getCheckoutSource());
        assertEquals(1, lineCaptor.getAllValues().size());
        assertEquals(2, lineCaptor.getValue().getQuantity());
        assertEquals(sku.getSkuCode(), lineCaptor.getValue().getSkuCodeSnapshot());
        verify(shopCartRepository, never()).findByTenantIdAndClientId(any(), any());
        verify(shopCartLineRepository, never()).findByCart_IdAndIsDeletedFalse(any());
        verify(shopCartLineRepository, never()).hardDeleteByCartId(anyLong());
    }

    @Test
    @DisplayName("장바구니 체크아웃 — checkoutSource=CART (기존 동작 유지)")
    void checkout_cart_marksCheckoutSourceCart() {
        String idemKey = "idem-cart-source";
        ShopCartLine line = cartLine(50_000L);
        stubCheckoutUpToMappings(idemKey, line);
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(ShopCheckoutConstants.CHECKOUT_SOURCE_CART, orderCaptor.getValue().getCheckoutSource());
        verify(shopOrderableSkuService, never()).findOrderableForClient(any(), any(), any());
    }

    @Test
    @DisplayName("체크아웃 — 활성 RATE 이벤트면 라인 단가·소계·cashDue 모두 이벤트가로 스냅샷")
    void checkout_activeRateEvent_snapshotsEventUnitPriceAndCashDue() {
        String idemKey = "idem-event-rate";
        ShopCartLine line = cartLine(60_000L);
        line.setQuantity(2);
        stubCheckoutUpToMappings(idemKey, line);
        when(shopCatalogSkuEventPriceResolver.loadActiveBySkuId(eq(TENANT), any()))
                .thenReturn(Map.of(10L, eventPrice(10L, ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_RATE, 25L)));
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(90_000L, response.getSubtotalMinor());
        assertEquals(90_000L, response.getCashDueMinor());
        assertEquals(90_000L, orderCaptor.getValue().getSubtotalMinor());
        assertEquals(90_000L, orderCaptor.getValue().getCashDueMinor());
        assertEquals(45_000L, lineCaptor.getValue().getUnitPriceMinor());
        assertEquals(90_000L, lineCaptor.getValue().getLineTotalMinor());
    }

    @Test
    @DisplayName("체크아웃 — 정상가 이상이 되는 AMOUNT 이벤트는 런타임 가드로 미적용(정상가)")
    void checkout_invalidAmountEvent_fallsBackToRegularPrice() {
        String idemKey = "idem-event-invalid";
        ShopCartLine line = cartLine(60_000L);
        stubCheckoutUpToMappings(idemKey, line);
        when(shopCatalogSkuEventPriceResolver.loadActiveBySkuId(eq(TENANT), any()))
                .thenReturn(Map.of(10L, eventPrice(10L, ShopCatalogSkuEventPriceConstants.DISCOUNT_TYPE_AMOUNT, 70_000L)));
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(60_000L, response.getSubtotalMinor());
        assertEquals(60_000L, lineCaptor.getValue().getUnitPriceMinor());
    }

    @Test
    @DisplayName("체크아웃 — 이벤트 전용 SKU 는 활성 이벤트가 없으면 주문 저장 전 거부")
    void checkout_eventOnlySkuWithoutActiveEvent_rejectsBeforeOrderSave() {
        String idemKey = "idem-event-only";
        ShopCartLine line = cartLine(60_000L);
        line.getSku().setEventOnly(true);
        ShopCart cart = line.getCart();
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId())).thenReturn(List.of(line));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build()));

        assertEquals(ShopCatalogSkuEventPriceConstants.EVENT_ONLY_NOT_ACTIVE_MESSAGE, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
        verify(shopClientOrderLineRepository, never()).save(any());
    }

    @Test
    @DisplayName("체크아웃 — ASSESSMENT 회기 0 SKU 는 sessionCountSnapshot=0 으로 저장 (1 로 올리지 않음)")
    void checkout_assessmentZeroSessions_snapshotZero() {
        String idemKey = "idem-assess-zero";
        ShopCartLine line = cartLine(30_000L);
        line.getSku().setSessionCount(0);
        stubCheckoutUpToMappings(idemKey, line);
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<ShopClientOrderLine> lineCaptor = ArgumentCaptor.forClass(ShopClientOrderLine.class);
        when(shopClientOrderLineRepository.save(lineCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(30_000L, response.getSubtotalMinor());
        assertEquals(0, lineCaptor.getValue().getSessionCountSnapshot());
    }

    @Test
    @DisplayName("체크아웃 — CONSULTATION 회기 0 SKU 는 주문 저장 전 거부 (가짜 1회기 판매 금지)")
    void checkout_consultationZeroSessions_rejectedBeforeOrderSave() {
        String idemKey = "idem-cons-zero";
        ShopCartLine line = consultationCartLine(30_000L);
        line.getSku().setSessionCount(0);
        ShopCart cart = line.getCart();
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId())).thenReturn(List.of(line));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build()));

        assertEquals(ShopCatalogSkuConstants.PACKAGE_NOT_SELLABLE_MESSAGE, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("getOrder — 라인 스냅샷 0 은 sessionCount 0 으로 응답")
    void getOrder_zeroSnapshot_notCoerced() {
        ShopClientOrder order = pendingOrder(0L);
        ShopClientOrderLine assessment = ShopClientOrderLine.builder()
                .lineNo(1).skuCodeSnapshot("ASSESS-1").titleSnapshot("검사").quantity(1)
                .unitPriceMinor(30_000L).lineTotalMinor(30_000L).sessionCountSnapshot(0).build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()))
                .thenReturn(List.of(assessment));
        when(shopOrderFulfillmentEventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(
                        TENANT, ORDER_ID))
                .thenReturn(List.of());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        eq(TENANT), eq(ORDER_ID), any()))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of());

        ShopOrderResponse response = service.getOrder(TENANT, CLIENT_ID, ORDER_ID);

        assertEquals(0, response.getLines().get(0).getSessionCount());
    }

    @Test
    @DisplayName("바로 구매 — 주문 불가(비공개·미지정 전용) SKU 는 주문 저장 전 거부")
    void checkout_buyNow_notOrderableSku_rejectBeforeOrderSave() {
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, "idem-bn-hidden"))
                .thenReturn(Optional.empty());
        when(shopOrderableSkuService.findOrderableForClient(TENANT, "HIDDEN-1", CLIENT_ID))
                .thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT, CLIENT_ID, buyNowRequest("idem-bn-hidden", List.of(buyNowLine("HIDDEN-1", 1)))));

        assertEquals(ShopCheckoutConstants.MSG_BUY_NOW_INVALID_SKU, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("바로 구매 — 수량 범위 밖·SKU 두 개·없는 SKU 는 주문 저장 전 거부")
    void checkout_buyNow_invalidLines_rejectBeforeOrderSave() {
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(eq(TENANT), eq(CLIENT_ID), anyString()))
                .thenReturn(Optional.empty());
        when(shopOrderableSkuService.findOrderableForClient(TENANT, "NOPE", CLIENT_ID)).thenReturn(Optional.empty());

        IllegalArgumentException zeroQty = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT, CLIENT_ID, buyNowRequest("idem-bn-0", List.of(buyNowLine("SKU-1", 0)))));
        assertEquals(ShopCheckoutConstants.MSG_BUY_NOW_INVALID_QUANTITY, zeroQty.getMessage());

        IllegalArgumentException overQty = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT,
                CLIENT_ID,
                buyNowRequest("idem-bn-max",
                        List.of(buyNowLine("SKU-1", ShopCheckoutConstants.MAX_LINE_QUANTITY + 1)))));
        assertEquals(ShopCheckoutConstants.MSG_BUY_NOW_INVALID_QUANTITY, overQty.getMessage());

        IllegalArgumentException twoSkus = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT,
                CLIENT_ID,
                buyNowRequest("idem-bn-2", List.of(buyNowLine("SKU-1", 1), buyNowLine("SKU-2", 1)))));
        assertEquals(ShopCheckoutConstants.MSG_BUY_NOW_SINGLE_SKU_REQUIRED, twoSkus.getMessage());

        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT, CLIENT_ID, buyNowRequest("idem-bn-x", List.of(buyNowLine("NOPE", 1)))));
        assertEquals(ShopCheckoutConstants.MSG_BUY_NOW_INVALID_SKU, unknown.getMessage());

        verify(shopClientOrderRepository, never()).save(any());
        verify(shopCartRepository, never()).findByTenantIdAndClientId(any(), any());
    }

    @Test
    @DisplayName("바로 구매 — 상담 상품인데 활성 매핑 없으면 정확한 안내 문구로 거부")
    void checkout_buyNow_consultationWithoutMapping_rejectsWithExactMessage() {
        String idemKey = "idem-bn-no-mapping";
        ShopCatalogSku sku = consultationCartLine(30_000L).getSku();
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopOrderableSkuService.findOrderableForClient(TENANT, sku.getSkuCode(), CLIENT_ID))
                .thenReturn(Optional.of(sku));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        when(clientShopConsultantMappingService.listActiveMappings(TENANT, CLIENT_ID)).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT, CLIENT_ID, buyNowRequest(idemKey, List.of(buyNowLine(sku.getSkuCode(), 1)))));

        assertEquals("담당 상담사 연결 후 구매할 수 있어요", ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("PG 승인(PAID) — 바로 구매 주문은 장바구니를 비우지 않는다")
    void completeOrderOnPaymentApproved_buyNowOrder_keepsCart() {
        ShopClientOrder order = pendingOrder(0L);
        order.setCheckoutSource(ShopCheckoutConstants.CHECKOUT_SOURCE_BUY_NOW);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        stubDefaultPolicies();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(shopCartRepository, never()).findByTenantIdAndClientId(any(), any());
        verify(shopCartLineRepository, never()).hardDeleteByCartId(anyLong());
    }

    @Test
    @DisplayName("getOrder — 라인 validityMonths 는 주문 당시 스냅샷")
    void getOrder_lineValidityMonthsFromSnapshot() {
        ShopClientOrder order = pendingOrder(0L);
        ShopClientOrderLine withValidity = ShopClientOrderLine.builder()
                .lineNo(1).skuCodeSnapshot("SKU-1").titleSnapshot("상품").quantity(1)
                .unitPriceMinor(10_000L).lineTotalMinor(10_000L).sessionCountSnapshot(10)
                .validityMonthsSnapshot(3).build();
        ShopClientOrderLine noValidity = ShopClientOrderLine.builder()
                .lineNo(2).skuCodeSnapshot("SKU-2").titleSnapshot("단회기").quantity(1)
                .unitPriceMinor(10_000L).lineTotalMinor(10_000L).sessionCountSnapshot(1).build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()))
                .thenReturn(List.of(withValidity, noValidity));
        when(shopOrderFulfillmentEventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(
                        TENANT, ORDER_ID))
                .thenReturn(List.of());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        eq(TENANT), eq(ORDER_ID), any()))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of());

        ShopOrderResponse response = service.getOrder(TENANT, CLIENT_ID, ORDER_ID);

        assertEquals(3, response.getLines().get(0).getValidityMonths());
        assertNull(response.getLines().get(1).getValidityMonths());
        assertEquals(ShopCheckoutConstants.CHECKOUT_SOURCE_CART, response.getCheckoutSource());
    }

    @Test
    @DisplayName("빈 장바구니 체크아웃은 fail-closed 메시지")
    void checkout_emptyCart_throwsExactMessage() {
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, "idem-empty"))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.empty());

        IllegalArgumentException missing = assertThrows(
                IllegalArgumentException.class,
                () -> service.checkout(
                        TENANT,
                        CLIENT_ID,
                        ShopCheckoutRequest.builder()
                                .idempotencyKey("idem-empty")
                                .pointsToRedeemMinor(0L)
                                .build()));
        assertEquals("장바구니가 비어 있습니다.", missing.getMessage());

        ShopCart emptyCart = ShopCart.builder().clientId(CLIENT_ID).build();
        emptyCart.setId(3L);
        emptyCart.setTenantId(TENANT);
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, "idem-empty-lines"))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(emptyCart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(emptyCart.getId())).thenReturn(List.of());

        IllegalArgumentException emptyLines = assertThrows(
                IllegalArgumentException.class,
                () -> service.checkout(
                        TENANT,
                        CLIENT_ID,
                        ShopCheckoutRequest.builder()
                                .idempotencyKey("idem-empty-lines")
                                .pointsToRedeemMinor(0L)
                                .build()));
        assertEquals("장바구니가 비어 있습니다.", emptyLines.getMessage());
        verify(shopCartLineRepository, never()).hardDeleteByCartId(anyLong());
    }

    @Test
    @DisplayName("다른 tenantId로 preparePayment 시 주문 없음 거부")
    void preparePayment_crossTenant_throwsNotFound() {
        when(shopClientOrderRepository.findByTenantIdAndPublicId("tenant-other", ORDER_ID))
                .thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.preparePayment(
                        "tenant-other",
                        CLIENT_ID,
                        ORDER_ID,
                        ShopPreparePaymentRequest.builder().build()));

        assertEquals("주문을 찾을 수 없습니다.", ex.getMessage());
        verify(paymentService, never()).createPayment(any());
        verify(paymentService, never()).getPayment(any());
    }

    @Test
    @DisplayName("checkout — 휴대폰 미인증(주문 시점 프로필 번호 ≠ 인증 장부)이면 주문 생성 전 거부")
    void checkout_unverifiedPhone_rejectsBeforeOrderSave() {
        String idemKey = "idem-unverified-cash";
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        User user = unverifiedCheckoutUser();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.checkout(
                        TENANT,
                        CLIENT_ID,
                        ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build()));
        assertEquals(ShopCheckoutConstants.MSG_PHONE_VERIFICATION_REQUIRED, ex.getMessage());
        verify(clientProfilePhoneVerificationService).isPhoneVerifiedForPayment(user);
        verify(shopClientOrderRepository, never()).save(any());
        verify(shopCartRepository, never()).findByTenantIdAndClientId(any(), any());
    }

    @Test
    @DisplayName("checkout — allowPointsOnly 포인트 전액(cashDue 0)도 미인증이면 PAID 전 거부")
    void checkout_pointsOnly_unverifiedPhone_rejectsBeforePaid() {
        String idemKey = "idem-unverified-points";
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        unverifiedCheckoutUser();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.checkout(
                        TENANT,
                        CLIENT_ID,
                        ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(10_000L).build()));
        assertEquals(ShopCheckoutConstants.MSG_PHONE_VERIFICATION_REQUIRED, ex.getMessage());
        verify(clientPointWalletService, never()).hold(any(), any(), any(), anyLong(), any());
        verify(clientPointWalletService, never()).commitHold(any(), any(), any(), anyLong(), any());
        verify(shopClientOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("checkout — 인증 완료 사용자는 포인트 전액 결제 통과(PAID)")
    void checkout_verifiedPhone_pointsOnlyPasses() {
        String idemKey = "idem-verified-points";
        long subtotal = 10_000L;
        ShopCartLine line = cartLine(subtotal);
        ShopCart cart = line.getCart();
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId())).thenReturn(List.of(line));
        stubDefaultPolicies();
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(subtotal).heldMinor(0L).build());
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(subtotal).build());

        assertEquals(ShopClientOrderStatus.PAID, response.getStatus());
        verify(clientProfilePhoneVerificationService).isPhoneVerifiedForPayment(any(User.class));
    }

    private User unverifiedCheckoutUser() {
        User user = User.builder().name("홍길동").phone("enc-01099998888").build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(false);
        return user;
    }

    @Test
    @DisplayName("preparePayment — 휴대폰 미인증 사용자는 fail-closed")
    void preparePayment_unverifiedPhone_throws() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        User user = User.builder()
                .email("buyer@test.com")
                .name("홍길동")
                .phone("enc-01012345678")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(false);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.preparePayment(
                        TENANT,
                        CLIENT_ID,
                        ORDER_ID,
                        ShopPreparePaymentRequest.builder().build()));
        assertEquals(ShopCheckoutConstants.MSG_PHONE_VERIFICATION_REQUIRED, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
        verify(paymentRepository, never())
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(any(), any(), any());
    }

    @Test
    @DisplayName("preparePayment — phone VERIFIED(PROFILE/OAuth) 이면 createPayment 호출")
    void preparePayment_verifiedPhone_proceeds() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                eq(TENANT), eq(ORDER_ID), any()))
                .thenReturn(Optional.empty());

        User user = User.builder()
                .email("buyer@test.com")
                .name("홍길동")
                .phone("enc-01012345678")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);
        when(tenantPgConfigurationService.getActiveConfigurationByProvider(eq(TENANT), any()))
                .thenReturn(null);
        when(paymentService.createPayment(any())).thenReturn(
                com.coresolution.consultation.dto.PaymentResponse.builder()
                        .paymentId("pay-1")
                        .amount(java.math.BigDecimal.valueOf(10_000L))
                        .status("PENDING")
                        .build());
        when(shopClientOrderRepository.save(any(ShopClientOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.preparePayment(
                TENANT,
                CLIENT_ID,
                ORDER_ID,
                ShopPreparePaymentRequest.builder().build());

        assertEquals("pay-1", response.getPaymentId());
        assertEquals("buyer@test.com", response.getCustomerEmail());
        assertEquals("홍길동", response.getCustomerName());
        ArgumentCaptor<PaymentRequest> captor = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentService).createPayment(captor.capture());
        assertEquals("buyer@test.com", captor.getValue().getCustomerEmail());
    }

    @Test
    @DisplayName("preparePayment — 이메일 null + 인증 휴대폰이면 합성 이메일로 createPayment")
    void preparePayment_nullEmail_verifiedPhone_usesSyntheticEmail() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                eq(TENANT), eq(ORDER_ID), any()))
                .thenReturn(Optional.empty());

        User user = User.builder()
                .email(null)
                .name(null)
                .phone("enc-01012345678")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);
        when(clientProfilePhoneVerificationService.findNormalizedPhoneDigits(user))
                .thenReturn(Optional.of("01012345678"));
        when(tenantPgConfigurationService.getActiveConfigurationByProvider(eq(TENANT), any()))
                .thenReturn(null);
        when(paymentService.createPayment(any())).thenReturn(
                com.coresolution.consultation.dto.PaymentResponse.builder()
                        .paymentId("pay-synth-1")
                        .amount(java.math.BigDecimal.valueOf(10_000L))
                        .status("PENDING")
                        .build());
        when(shopClientOrderRepository.save(any(ShopClientOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        String expectedEmail = ClientRegistrationConstants.buildSyntheticEmail(
                "01012345678",
                ClientRegistrationConstants.sanitizeTenantIdForSyntheticEmailDomain(TENANT),
                0);

        var response = service.preparePayment(
                TENANT,
                CLIENT_ID,
                ORDER_ID,
                ShopPreparePaymentRequest.builder().build());

        assertEquals(expectedEmail, response.getCustomerEmail());
        assertEquals(ShopCheckoutConstants.DEFAULT_PAYMENT_CUSTOMER_NAME, response.getCustomerName());
        ArgumentCaptor<PaymentRequest> captor = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentService).createPayment(captor.capture());
        assertEquals(expectedEmail, captor.getValue().getCustomerEmail());
        assertEquals(ShopCheckoutConstants.DEFAULT_PAYMENT_CUSTOMER_NAME, captor.getValue().getCustomerName());
        assertTrue(expectedEmail.contains(ClientRegistrationConstants.SYNTHETIC_EMAIL_DOMAIN_SUFFIX));
        assertFalse(expectedEmail.contains("mindgarden.com"));
    }

    @Test
    @DisplayName("preparePayment — 실이메일이 있으면 합성 이메일보다 우선")
    void preparePayment_realEmail_preferredOverSynthetic() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                eq(TENANT), eq(ORDER_ID), any()))
                .thenReturn(Optional.empty());

        User user = User.builder()
                .email("real@oauth.test")
                .name("실명")
                .phone("enc-01099998888")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);
        when(tenantPgConfigurationService.getActiveConfigurationByProvider(eq(TENANT), any()))
                .thenReturn(null);
        when(paymentService.createPayment(any())).thenReturn(
                com.coresolution.consultation.dto.PaymentResponse.builder()
                        .paymentId("pay-real-1")
                        .amount(java.math.BigDecimal.valueOf(10_000L))
                        .status("PENDING")
                        .build());
        when(shopClientOrderRepository.save(any(ShopClientOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.preparePayment(
                TENANT,
                CLIENT_ID,
                ORDER_ID,
                ShopPreparePaymentRequest.builder().build());

        assertEquals("real@oauth.test", response.getCustomerEmail());
        assertEquals("실명", response.getCustomerName());
        ArgumentCaptor<PaymentRequest> captor = ArgumentCaptor.forClass(PaymentRequest.class);
        verify(paymentService).createPayment(captor.capture());
        assertEquals("real@oauth.test", captor.getValue().getCustomerEmail());
        verify(clientProfilePhoneVerificationService, never()).findNormalizedPhoneDigits(any());
    }

    @Test
    @DisplayName("preparePayment — PENDING_PAYMENT 이면 기존 paymentId 재사용(createPayment 없음)")
    void preparePayment_pendingPayment_reusesExistingPaymentId() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        Payment existing = Payment.builder()
                .paymentId("pay-reuse-1")
                .orderId(ORDER_ID)
                .amount(java.math.BigDecimal.valueOf(10_000L))
                .status(Payment.PaymentStatus.PENDING)
                .method(Payment.PaymentMethod.CARD)
                .provider(Payment.PaymentProvider.IAMPORT)
                .payerId(CLIENT_ID)
                .build();
        existing.setId(501L);
        existing.setTenantId(TENANT);
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.PENDING))
                .thenReturn(Optional.of(existing));

        User user = User.builder()
                .email("buyer@test.com")
                .name("홍길동")
                .phone("enc-01012345678")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);
        when(paymentService.getPayment("pay-reuse-1")).thenReturn(
                com.coresolution.consultation.dto.PaymentResponse.builder()
                        .paymentId("pay-reuse-1")
                        .amount(java.math.BigDecimal.valueOf(10_000L))
                        .status("PENDING")
                        .provider(Payment.PaymentProvider.IAMPORT)
                        .build());
        when(tenantPgConfigurationService.getActiveConfigurationByProvider(eq(TENANT), any()))
                .thenReturn(null);

        var response = service.preparePayment(
                TENANT,
                CLIENT_ID,
                ORDER_ID,
                ShopPreparePaymentRequest.builder().build());

        assertEquals("pay-reuse-1", response.getPaymentId());
        verify(paymentService).getPayment("pay-reuse-1");
        verify(paymentService, never()).createPayment(any());
        verify(shopClientOrderRepository, never()).save(any(ShopClientOrder.class));
    }

    @Test
    @DisplayName("preparePayment — EXPIRED + 연결 Payment 있으면 동일 paymentId 반환(createPayment never)")
    void preparePayment_expired_withLinkedPayment_returnsSamePaymentId() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.EXPIRED);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        Payment linked = Payment.builder()
                .paymentId("pay-expired-1")
                .orderId(ORDER_ID)
                .amount(java.math.BigDecimal.valueOf(10_000L))
                .status(Payment.PaymentStatus.PENDING)
                .method(Payment.PaymentMethod.CARD)
                .provider(Payment.PaymentProvider.IAMPORT)
                .payerId(CLIENT_ID)
                .build();
        linked.setId(701L);
        linked.setTenantId(TENANT);
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of(linked));

        User user = User.builder()
                .email("buyer@test.com")
                .name("홍길동")
                .phone("enc-01012345678")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);
        when(paymentService.getPayment("pay-expired-1")).thenReturn(
                com.coresolution.consultation.dto.PaymentResponse.builder()
                        .paymentId("pay-expired-1")
                        .amount(java.math.BigDecimal.valueOf(10_000L))
                        .status("PENDING")
                        .provider(Payment.PaymentProvider.IAMPORT)
                        .build());
        when(tenantPgConfigurationService.getActiveConfigurationByProvider(eq(TENANT), any()))
                .thenReturn(null);

        var response = service.preparePayment(
                TENANT,
                CLIENT_ID,
                ORDER_ID,
                ShopPreparePaymentRequest.builder().build());

        assertEquals("pay-expired-1", response.getPaymentId());
        verify(paymentService).getPayment("pay-expired-1");
        verify(paymentService, never()).createPayment(any());
        verify(shopClientOrderRepository, never()).save(any(ShopClientOrder.class));
    }

    @Test
    @DisplayName("preparePayment — EXPIRED + 연결 Payment 없으면 fail-closed")
    void preparePayment_expired_withoutPayment_throws() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.EXPIRED);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of());

        User user = User.builder()
                .email("buyer@test.com")
                .name("홍길동")
                .phone("enc-01012345678")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.preparePayment(
                        TENANT,
                        CLIENT_ID,
                        ORDER_ID,
                        ShopPreparePaymentRequest.builder().build()));

        assertEquals(ShopCheckoutConstants.MSG_PREPARE_EXPIRED_WITHOUT_PAYMENT, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
        verify(paymentService, never()).getPayment(any());
    }

    @Test
    @DisplayName("preparePayment — PENDING_PAYMENT + FAILED Payment 이면 heal→CREATED 후 createPayment 재시도")
    void preparePayment_pendingWithFailedPayment_healsAndCreatesNewPayment() {
        ShopClientOrder order = pendingOrder(2_000L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));

        Payment failed = Payment.builder()
                .paymentId("pay-failed-1")
                .orderId(ORDER_ID)
                .amount(java.math.BigDecimal.valueOf(10_000L))
                .status(Payment.PaymentStatus.FAILED)
                .method(Payment.PaymentMethod.CARD)
                .provider(Payment.PaymentProvider.IAMPORT)
                .payerId(CLIENT_ID)
                .build();
        failed.setId(901L);
        failed.setTenantId(TENANT);

        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.PENDING))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of(failed));

        User user = User.builder()
                .email("buyer@test.com")
                .name("홍길동")
                .phone("enc-01012345678")
                .build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);
        when(tenantPgConfigurationService.getActiveConfigurationByProvider(eq(TENANT), any()))
                .thenReturn(null);
        when(paymentService.createPayment(any())).thenReturn(
                com.coresolution.consultation.dto.PaymentResponse.builder()
                        .paymentId("pay-retry-1")
                        .amount(java.math.BigDecimal.valueOf(10_000L))
                        .status("PENDING")
                        .build());
        when(shopClientOrderRepository.save(any(ShopClientOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.preparePayment(
                TENANT,
                CLIENT_ID,
                ORDER_ID,
                ShopPreparePaymentRequest.builder().build());

        assertEquals("pay-retry-1", response.getPaymentId());
        assertEquals(ShopClientOrderStatus.PENDING_PAYMENT, order.getStatus());
        verify(clientPointWalletService).releaseHold(
                eq(TENANT),
                eq(CLIENT_ID),
                eq(ORDER_ID),
                eq(2_000L),
                eq(ShopCheckoutConstants.pointReleaseKey(ORDER_ID)));
        verify(paymentService).createPayment(any());
        verify(paymentService, never()).getPayment(any());
        verify(shopNotificationHelper).notifyPaymentFailed(TENANT, order);
    }

    @Test
    @DisplayName("체크아웃 멱등 키 중복 시 hold 재호출 없음")
    void checkout_duplicateIdempotencyKey_noSecondHold() {
        ShopClientOrder existing = pendingOrder(5_000L);
        existing.setCashDueMinor(0L);
        existing.setStatus(ShopClientOrderStatus.PAID);

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, "idem-dup"))
                .thenReturn(Optional.of(existing));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey("idem-dup").pointsToRedeemMinor(5_000L).build());

        assertEquals(ShopClientOrderStatus.PAID, response.getStatus());
        verify(clientPointWalletService, never()).hold(any(), any(), any(), anyLong(), any());
        verify(shopCartRepository, never()).findByTenantIdAndClientId(any(), any());
    }

    @Test
    @DisplayName("allow_points_only=false면 포인트 전액 체크아웃 거부")
    void checkout_pointsOnlyDisallowed_throws() {
        String idemKey = "idem-no-points-only";
        ShopCartLine line = cartLine(10_000L);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(false, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(10_000L).heldMinor(0L).build());

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(10_000L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals("포인트만으로 결제할 수 없습니다. 카드 결제를 이용해 주세요.", ex.getMessage());
        verify(clientPointWalletService, never()).hold(any(), any(), any(), anyLong(), any());
    }

    @Test
    @DisplayName("min_order_for_redeem 미달 시 포인트 사용 거부")
    void checkout_belowMinOrderForRedeem_throws() {
        String idemKey = "idem-min-order";
        ShopCartLine line = cartLine(3_000L);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 5_000L, 0L);

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(1_000L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals("포인트 사용 가능 최소 주문 금액은 5000원입니다.", ex.getMessage());
    }

    @Test
    @DisplayName("카드 현금 청구액이 MIN_PAYMENT_AMOUNT 미만이면 거부(금액 명시)")
    void checkout_cashDueBelowMinPayment_throws() {
        String idemKey = "idem-min-cash";
        ShopCartLine line = cartLine(800L);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubDefaultPolicies();
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals(ShopCheckoutConstants.msgCashBelowMinPayment(), ex.getMessage());
        assertTrue(ex.getMessage().contains("1,000"));
    }

    @Test
    @DisplayName("allow_pg_mix=false면 혼합 결제 거부")
    void checkout_pgMixDisallowed_throws() {
        String idemKey = "idem-no-mix";
        ShopCartLine line = cartLine(10_000L);
        ShopCart cart = line.getCart();

        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, false, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(5_000L).heldMinor(0L).build());

        ShopCheckoutRequest request = ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(5_000L)
                .build();

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> service.checkout(TENANT, CLIENT_ID, request));
        assertEquals(
                "포인트와 카드 결제를 동시에 사용할 수 없습니다. 포인트 전액 또는 카드 전액으로 결제해 주세요.",
                ex.getMessage());
    }

    /**
     * JDBC 없이 전파 동작만 기록. {@code outerBound} 는 afterCommit 중 아직 바인딩된 부모 트랜잭션을 흉내낸다.
     * REQUIRED 는 부모에 합류(begin/commit 없음), REQUIRES_NEW 는 suspend → begin → commit → resume.
     */
    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private boolean outerBound;
        private boolean insideNewTransaction;
        private int suspends;
        private int begins;
        private int commits;
        private int rollbacks;
        private int lastBeginPropagation = -1;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return outerBound;
        }

        @Override
        protected Object doSuspend(Object transaction) {
            suspends++;
            outerBound = false;
            return Boolean.TRUE;
        }

        @Override
        protected void doResume(Object transaction, Object suspendedResources) {
            outerBound = true;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begins++;
            lastBeginPropagation = definition.getPropagationBehavior();
            insideNewTransaction = true;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
            insideNewTransaction = false;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
            insideNewTransaction = false;
        }
    }

    private void stubConsultationVisible() {
        when(clientShopCatalogService.isVisibleForClientMappings(eq(TENANT), any(), any())).thenReturn(true);
    }

    @Test
    @DisplayName("재결제 — 같은 장바구니 내용이면 새 멱등 키여도 PENDING_PAYMENT 주문 1건 재사용")
    void checkout_retrySameCart_reusesPendingOrder() {
        String idemKey = "idem-retry-2";
        ShopCartLine line = cartLine(50_000L);
        ShopCart cart = line.getCart();
        ShopClientOrder existing = reusableOrder(ShopClientOrderStatus.PENDING_PAYMENT, 50_000L,
                ShopCheckoutConstants.CHECKOUT_SOURCE_CART);
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId())).thenReturn(List.of(line));
        when(shopClientOrderRepository.findOpenOrdersByTenantAndClient(eq(TENANT), eq(CLIENT_ID), any()))
                .thenReturn(List.of(existing));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(existing.getId()))
                .thenReturn(List.of(orderLine("SKU-1", 1)));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertEquals(existing.getPublicId(), response.getOrderPublicId());
        assertEquals("PAYMENT", response.getNextStep());
        verify(shopClientOrderRepository, never()).save(any());
        verify(clientPointWalletService, never()).hold(any(), any(), any(), anyLong(), any());
    }

    @Test
    @DisplayName("재결제 — 바로 구매 같은 상품이면 기존 BUY_NOW 주문 재사용 (장바구니 주문과는 섞지 않음)")
    void checkout_retrySameBuyNow_reusesBuyNowOrderOnly() {
        String idemKey = "idem-retry-buy-now";
        ShopCatalogSku sku = cartLine(45_000L).getSku();
        ShopClientOrder cartOrder = reusableOrder(ShopClientOrderStatus.PENDING_PAYMENT, 90_000L,
                ShopCheckoutConstants.CHECKOUT_SOURCE_CART);
        ShopClientOrder buyNowOrder = reusableOrder(ShopClientOrderStatus.PENDING_PAYMENT, 90_000L,
                ShopCheckoutConstants.CHECKOUT_SOURCE_BUY_NOW);
        buyNowOrder.setId(6L);
        buyNowOrder.setPublicId("order-buy-now-open");
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopOrderableSkuService.findOrderableForClient(TENANT, sku.getSkuCode(), CLIENT_ID))
                .thenReturn(Optional.of(sku));
        when(shopClientOrderRepository.findOpenOrdersByTenantAndClient(eq(TENANT), eq(CLIENT_ID), any()))
                .thenReturn(List.of(cartOrder, buyNowOrder));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(6L))
                .thenReturn(List.of(orderLine(sku.getSkuCode(), 2)));

        ShopCheckoutResponse response = service.checkout(
                TENANT, CLIENT_ID, buyNowRequest(idemKey, List.of(buyNowLine(sku.getSkuCode(), 2))));

        assertEquals("order-buy-now-open", response.getOrderPublicId());
        verify(shopClientOrderRepository, never()).save(any());
        verify(shopCartRepository, never()).findByTenantIdAndClientId(any(), any());
    }

    @Test
    @DisplayName("재결제 — 수량이 바뀌었으면 기존 주문을 쓰지 않고 새 주문 생성")
    void checkout_changedQuantity_createsNewOrder() {
        String idemKey = "idem-retry-changed";
        ShopCartLine line = cartLine(50_000L);
        stubCheckoutUpToMappings(idemKey, line);
        ShopClientOrder existing = reusableOrder(ShopClientOrderStatus.PENDING_PAYMENT, 50_000L,
                ShopCheckoutConstants.CHECKOUT_SOURCE_CART);
        when(shopClientOrderRepository.findOpenOrdersByTenantAndClient(eq(TENANT), eq(CLIENT_ID), any()))
                .thenReturn(List.of(existing));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(existing.getId()))
                .thenReturn(List.of(orderLine("SKU-OTHER", 1)));
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        ShopCheckoutResponse response = service.checkout(
                TENANT,
                CLIENT_ID,
                ShopCheckoutRequest.builder().idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());

        assertTrue(!existing.getPublicId().equals(response.getOrderPublicId()));
        verify(shopClientOrderRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("동시 체크아웃 2회(두 탭) — 내담자 행 잠금으로 직렬화되어 미결제 주문은 1건만 생성, 두 번째는 재사용")
    void checkout_concurrentSameCart_createsSingleOrder() throws Exception {
        ShopCartLine line = cartLine(50_000L);
        ShopCart cart = line.getCart();
        List<ShopClientOrder> store = new CopyOnWriteArrayList<>();
        AtomicLong ids = new AtomicLong(900L);
        ReentrantLock clientRowLock = new ReentrantLock();
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(eq(TENANT), eq(CLIENT_ID), anyString()))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId())).thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        lenient().when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        // SELECT ... FOR UPDATE 대역: 트랜잭션(여기선 checkout 호출) 끝까지 보유
        doAnswer(inv -> {
            clientRowLock.lock();
            return null;
        }).when(shopClientOrderRepository).lockClientForCheckout(TENANT, CLIENT_ID);
        when(shopClientOrderRepository.findOpenOrdersByTenantAndClient(eq(TENANT), eq(CLIENT_ID), any()))
                .thenAnswer(inv -> {
                    // 조회~생성 사이 간격을 벌려 잠금이 없으면 두 탭 모두 빈 목록을 보게 한다
                    Thread.sleep(50L);
                    return List.copyOf(store);
                });
        lenient().when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(anyLong()))
                .thenReturn(List.of(orderLine("SKU-1", 1)));
        when(shopClientOrderRepository.save(any(ShopClientOrder.class))).thenAnswer(inv -> {
            ShopClientOrder saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(ids.incrementAndGet());
                store.add(saved);
            }
            return saved;
        });
        lenient().when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> store.stream()
                        .filter(o -> o.getPublicId().equals(inv.getArgument(1)))
                        .findFirst());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<ShopCheckoutResponse>> tabs = new ArrayList<>();
            for (String idemKey : List.of("idem-tab-a", "idem-tab-b")) {
                tabs.add(pool.submit(() -> {
                    start.await();
                    try {
                        return service.checkout(TENANT, CLIENT_ID, ShopCheckoutRequest.builder()
                                .idempotencyKey(idemKey).pointsToRedeemMinor(0L).build());
                    } finally {
                        if (clientRowLock.isHeldByCurrentThread()) {
                            clientRowLock.unlock();
                        }
                    }
                }));
            }
            start.countDown();
            ShopCheckoutResponse tabA = tabs.get(0).get(10, TimeUnit.SECONDS);
            ShopCheckoutResponse tabB = tabs.get(1).get(10, TimeUnit.SECONDS);

            assertEquals(1, store.size());
            assertEquals(tabA.getOrderPublicId(), tabB.getOrderPublicId());
        } finally {
            pool.shutdownNow();
        }
        verify(shopClientOrderRepository, times(2)).lockClientForCheckout(TENANT, CLIENT_ID);
        verify(shopClientOrderRepository, times(1)).save(any(ShopClientOrder.class));
    }

    @Test
    @DisplayName("hold TTL 만료 — 연결 결제 건 PENDING 도 EXPIRED, 이미 FAILED 는 그대로")
    void expireOrderHold_expiresPendingPayment() {
        ShopClientOrder order = pendingOrder(0L);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = Payment.builder().paymentId("pay-open").orderId(ORDER_ID)
                .status(Payment.PaymentStatus.PENDING).build();
        pending.setId(11L);
        Payment failed = Payment.builder().paymentId("pay-failed").orderId(ORDER_ID)
                .status(Payment.PaymentStatus.FAILED).build();
        failed.setId(10L);
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.REFUNDED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of(pending, failed));
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, "pay-open"))
                .thenReturn(PortOnePaymentPaidState.NOT_PAID);

        assertTrue(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.EXPIRED, order.getStatus());
        assertEquals(Payment.PaymentStatus.EXPIRED, pending.getStatus());
        assertEquals(Payment.PaymentStatus.FAILED, failed.getStatus());
        ArgumentCaptor<Payment> savedPayments = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository, times(1)).save(savedPayments.capture());
        assertEquals("pay-open", savedPayments.getValue().getPaymentId());
    }

    @Test
    @DisplayName("hold TTL 만료 — PortOne NOT_PAID 이면 EXPIRED")
    void expireOrderHold_portOneNotPaid_expires() {
        ShopClientOrder order = pendingOrder(1_000L);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.NOT_PAID);

        assertTrue(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.EXPIRED, order.getStatus());
        verify(shopNotificationHelper).notifyOrderHoldExpired(TENANT, order);
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, never()).refundPayment(any(), any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — PortOne PAID·공유 검증 일치면 주문 PAID 확정")
    void expireOrderHold_portOnePaid_fulfillsOrder() {
        ShopClientOrder order = pendingOrder(0L);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.PAID);
        when(portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(TENANT, pending.getPaymentId(), order))
                .thenReturn(PortOneShopPaidMatch.match(
                        "{\"status\":\"PAID\",\"id\":\"pay-hold\",\"amount\":{\"total\":10000,\"paid\":10000,\"currency\":\"KRW\"}}",
                        java.math.BigDecimal.valueOf(10_000L)));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenAnswer(inv -> paymentStatusOptional(pending, Payment.PaymentStatus.APPROVED));
        stubDefaultPolicies();

        assertTrue(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        assertEquals(Payment.PaymentStatus.APPROVED, pending.getStatus());
        assertTrue(pending.getApprovedAt() != null);
        verify(shopNotificationHelper, never()).notifyOrderHoldExpired(any(), any());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, never()).refundPayment(any(), any(), any());
        verify(paymentService, never()).approveShopOrderPayment(any());
        verify(portOneV2PaymentVerifyService).verifyPaidMatchesShopOrder(TENANT, pending.getPaymentId(), order);
    }

    @Test
    @DisplayName("hold TTL 만료 — PortOne PAID underpay(MISMATCH)면 actualPaid로 환불·미확정, 재호출 시 이중 환불 없음")
    void expireOrderHold_portOnePaid_mismatch_cancelsOnce_noDoubleRefund() {
        ShopClientOrder order = pendingOrder(0L);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        java.math.BigDecimal actualPaid = java.math.BigDecimal.valueOf(100L);
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.PAID);
        when(portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(TENANT, pending.getPaymentId(), order))
                .thenReturn(PortOneShopPaidMatch.mismatch(null, actualPaid));
        when(portOneV2PaymentVerifyService.isCancelledOrPartialCancelled(TENANT, pending.getPaymentId()))
                .thenReturn(false);
        when(portOneV2PaymentCancelService.cancelPayment(
                TENANT, pending.getPaymentId(), ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON))
                .thenReturn(true);

        assertTrue(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.CANCELLED, order.getStatus());
        assertEquals(Payment.PaymentStatus.REFUNDED, pending.getStatus());
        assertTrue(order.getStatus() != ShopClientOrderStatus.PAID);
        verify(portOneV2PaymentCancelService, times(1)).cancelPayment(
                TENANT, pending.getPaymentId(), ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);
        verify(paymentService, times(1)).refundPayment(
                pending.getPaymentId(),
                actualPaid,
                ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);
        assertEquals(0, actualPaid.compareTo(pending.getAmount()));
        assertEquals(0, java.math.BigDecimal.valueOf(order.getCashDueMinor()).compareTo(pending.getRequestedAmount()));
        assertEquals(0, actualPaid.compareTo(pending.getPortonePaidAmount()));
        verify(paymentService, never()).approveShopOrderPayment(any());

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));

        verify(portOneV2PaymentCancelService, times(1)).cancelPayment(any(), any(), any());
        verify(paymentService, times(1)).refundPayment(any(), any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — PortOne PAID·검증 UNKNOWN 이면 상태 유지·false(취소·이행 없음)")
    void expireOrderHold_portOnePaid_verifyUnknown_doesNotExpireOrCancel() {
        ShopClientOrder order = pendingOrder(0L);
        ShopClientOrderStatus before = order.getStatus();
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.PAID);
        when(portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(TENANT, pending.getPaymentId(), order))
                .thenReturn(PortOneShopPaidMatch.unknown());

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(before, order.getStatus());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, never()).refundPayment(any(), any(), any());
        verify(paymentService, never()).approveShopOrderPayment(any());
        verify(shopNotificationHelper, never()).notifyOrderHoldExpired(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "IN_PROGRESS"})
    @DisplayName("hold TTL 만료 — PortOne UNKNOWN/IN_PROGRESS 이면 상태 유지·false·재시도 카운트")
    void expireOrderHold_portOneTransient_doesNotExpire(String paidStateName) {
        ShopClientOrder order = pendingOrder(500L);
        ShopClientOrderStatus before = order.getStatus();
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.valueOf(paidStateName));

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(before, order.getStatus());
        verify(portOneVerifyUnknownRetryTracker, times(1))
                .recordUnknownAndDecide(TENANT, pending.getPaymentId());
        verify(clientPointWalletService, never()).releaseHold(any(), any(), any(), anyLong(), any());
        verify(shopClientOrderRepository, never()).save(order);
        verify(shopNotificationHelper, never()).notifyOrderHoldExpired(any(), any());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, never()).refundPayment(any(), any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — IN_PROGRESS 상한 도달 시 EXHAUSTED·알림은 Tracker에 위임·자동 취소 없음")
    void expireOrderHold_inProgress_exhausted_noAutoCancel() {
        ShopClientOrder order = pendingOrder(500L);
        ShopClientOrderStatus before = order.getStatus();
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.IN_PROGRESS);
        when(portOneVerifyUnknownRetryTracker.recordUnknownAndDecide(TENANT, pending.getPaymentId()))
                .thenReturn(PortOneVerifyUnknownRetryOutcome.EXHAUSTED);

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(before, order.getStatus());
        verify(portOneVerifyUnknownRetryTracker, times(1))
                .recordUnknownAndDecide(TENANT, pending.getPaymentId());
        verify(shopNotificationHelper, never()).notifyOrderHoldExpired(any(), any());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — 소진 후 폴링 간격 미도달이면 PortOne 미호출·상태 유지")
    void expireOrderHold_exhausted_intervalNotReached_skipsPortOne() {
        ShopClientOrder order = pendingOrder(500L);
        ShopClientOrderStatus before = order.getStatus();
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneVerifyUnknownRetryTracker.isExhausted(pending)).thenReturn(true);
        when(portOneVerifyUnknownRetryTracker.shouldPollAfterExhausted(pending)).thenReturn(false);

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(before, order.getStatus());
        verify(portOneV2PaymentVerifyService, never()).resolvePaidState(any(), any());
        verify(portOneVerifyUnknownRetryTracker, never()).markExhaustedPolled(any(), any());
        verify(portOneVerifyUnknownRetryTracker, never()).markExhaustedPolledOn(any());
        verify(portOneVerifyUnknownRetryTracker, never()).recordUnknownAndDecide(any(), any());
        verify(shopNotificationHelper, never()).notifyOrderHoldExpired(any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — 소진 후 장주기 폴링에서 PAID+MATCH 이면 정상 이행")
    void expireOrderHold_exhausted_longPoll_paidMatch_fulfills() {
        ShopClientOrder order = pendingOrder(0L);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneVerifyUnknownRetryTracker.isExhausted(pending)).thenReturn(true);
        when(portOneVerifyUnknownRetryTracker.shouldPollAfterExhausted(pending)).thenReturn(true);
        doAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setVerifyUnknownExhaustedLastPolledAt(LocalDateTime.now());
            return null;
        }).when(portOneVerifyUnknownRetryTracker).markExhaustedPolledOn(any(Payment.class));
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.PAID);
        when(portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(TENANT, pending.getPaymentId(), order))
                .thenReturn(PortOneShopPaidMatch.match(
                        "{\"status\":\"PAID\",\"id\":\"pay-hold\",\"amount\":{\"total\":10000,\"paid\":10000,\"currency\":\"KRW\"}}",
                        java.math.BigDecimal.valueOf(10_000L)));
        when(paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(TENANT, pending.getPaymentId()))
                .thenReturn(Optional.of(pending));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenAnswer(inv -> paymentStatusOptional(pending, Payment.PaymentStatus.APPROVED));
        stubDefaultPolicies();

        assertTrue(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(portOneVerifyUnknownRetryTracker, never()).markExhaustedPolled(any(), any());
        verify(portOneVerifyUnknownRetryTracker, times(2)).markExhaustedPolledOn(pending);
        verify(portOneVerifyUnknownRetryTracker, never()).recordUnknownAndDecide(any(), any());
        verify(shopNotificationHelper, never()).notifyOrderHoldExpired(any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — 소진 후 PAID+MATCH: REQUIRES_NEW version bump 재현 후에도 재조회로 이행·예외 없음")
    void expireOrderHold_exhausted_paidMatch_refetchSurvivesRequiresNewVersionBump() {
        ShopClientOrder order = pendingOrder(0L);
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment stale = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        stale.setVersion(1L);
        stale.setVerifyUnknownExhaustedAt(LocalDateTime.now().minusHours(2));
        AtomicLong dbVersion = new AtomicLong(1L);

        when(portOneVerifyUnknownRetryTracker.isExhausted(stale)).thenReturn(true);
        when(portOneVerifyUnknownRetryTracker.shouldPollAfterExhausted(stale)).thenReturn(true);
        // markExhaustedPolled(REQUIRES_NEW) 가 DB version 만 올린 상황을 1회 재현 — stale 엔티티 version 은 그대로.
        AtomicBoolean simulatedRequiresNewBump = new AtomicBoolean(false);
        doAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setVerifyUnknownExhaustedLastPolledAt(LocalDateTime.now());
            if (simulatedRequiresNewBump.compareAndSet(false, true)) {
                dbVersion.incrementAndGet();
            }
            return null;
        }).when(portOneVerifyUnknownRetryTracker).markExhaustedPolledOn(any(Payment.class));
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, stale.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.PAID);
        when(portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(TENANT, stale.getPaymentId(), order))
                .thenReturn(PortOneShopPaidMatch.match(
                        "{\"status\":\"PAID\",\"id\":\"pay-hold\",\"amount\":{\"total\":10000,\"paid\":10000,\"currency\":\"KRW\"}}",
                        java.math.BigDecimal.valueOf(10_000L)));
        when(paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(TENANT, stale.getPaymentId()))
                .thenAnswer(inv -> {
                    Payment fresh = Payment.builder()
                            .paymentId(stale.getPaymentId())
                            .orderId(stale.getOrderId())
                            .amount(stale.getAmount())
                            .status(stale.getStatus())
                            .build();
                    fresh.setId(stale.getId());
                    fresh.setTenantId(TENANT);
                    fresh.setVersion(dbVersion.get());
                    fresh.setVerifyUnknownExhaustedAt(stale.getVerifyUnknownExhaustedAt());
                    return Optional.of(fresh);
                });
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            long entityVersion = p.getVersion() == null ? 0L : p.getVersion();
            if (entityVersion != dbVersion.get()) {
                throw new ObjectOptimisticLockingFailureException(Payment.class, p.getId());
            }
            dbVersion.incrementAndGet();
            p.setVersion(dbVersion.get());
            if (p.getStatus() == Payment.PaymentStatus.APPROVED) {
                stale.setStatus(Payment.PaymentStatus.APPROVED);
                stale.setApprovedAt(p.getApprovedAt());
                stale.setVersion(p.getVersion());
                stale.setVerifyUnknownExhaustedLastPolledAt(p.getVerifyUnknownExhaustedLastPolledAt());
                stale.setPortonePaidAmount(p.getPortonePaidAmount());
            }
            return p;
        });
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenAnswer(inv -> paymentStatusOptional(stale, Payment.PaymentStatus.APPROVED));
        stubDefaultPolicies();

        assertDoesNotThrow(() -> assertTrue(service.expireOrderHold(TENANT, ORDER_ID)));

        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        assertEquals(Payment.PaymentStatus.APPROVED, stale.getStatus());
        assertNotNull(stale.getVerifyUnknownExhaustedLastPolledAt());
        verify(portOneVerifyUnknownRetryTracker, never()).markExhaustedPolled(any(), any());
        verify(portOneVerifyUnknownRetryTracker, atLeastOnce()).markExhaustedPolledOn(any(Payment.class));
    }

    @Test
    @DisplayName("hold TTL 만료 — 소진 후 폴링 NOT_PAID 여도 자동 EXPIRED 없음")
    void expireOrderHold_exhausted_longPoll_notPaid_doesNotExpire() {
        ShopClientOrder order = pendingOrder(500L);
        ShopClientOrderStatus before = order.getStatus();
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneVerifyUnknownRetryTracker.isExhausted(pending)).thenReturn(true);
        when(portOneVerifyUnknownRetryTracker.shouldPollAfterExhausted(pending)).thenReturn(true);
        doAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setVerifyUnknownExhaustedLastPolledAt(LocalDateTime.now());
            return null;
        }).when(portOneVerifyUnknownRetryTracker).markExhaustedPolledOn(any(Payment.class));
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.NOT_PAID);

        assertFalse(service.expireOrderHold(TENANT, ORDER_ID));

        assertEquals(before, order.getStatus());
        verify(portOneVerifyUnknownRetryTracker, never()).markExhaustedPolled(any(), any());
        verify(portOneVerifyUnknownRetryTracker).markExhaustedPolledOn(pending);
        verify(paymentRepository).save(pending);
        verify(shopClientOrderRepository, never()).save(order);
        verify(shopNotificationHelper, never()).notifyOrderHoldExpired(any(), any());
    }

    @Test
    @DisplayName("hold TTL 만료 — 동시 중복 PAID 이행 시 주문 잠금으로 한 번만 확정")
    void expireOrderHold_concurrentPaid_appliedOnce() throws Exception {
        ShopClientOrder order = pendingOrder(0L);
        ReentrantLock orderLock = new ReentrantLock();
        when(shopClientOrderRepository.lockByTenantIdAndPublicId(TENANT, ORDER_ID)).thenAnswer(inv -> {
            orderLock.lock();
            try {
                return Optional.of(order);
            } finally {
                orderLock.unlock();
            }
        });
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID))
                .thenReturn(Optional.of(order));
        Payment pending = stubLatestOpenPayment(order.getCashDueMinor(), Payment.PaymentStatus.PENDING);
        when(portOneV2PaymentVerifyService.resolvePaidState(TENANT, pending.getPaymentId()))
                .thenReturn(PortOnePaymentPaidState.PAID);
        when(portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(TENANT, pending.getPaymentId(), order))
                .thenReturn(PortOneShopPaidMatch.match(
                        "{\"status\":\"PAID\",\"id\":\"pay-hold\",\"amount\":{\"total\":10000,\"paid\":10000,\"currency\":\"KRW\"}}",
                        java.math.BigDecimal.valueOf(10_000L)));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenAnswer(inv -> {
                    if (order.getStatus() == ShopClientOrderStatus.PAID
                            || pending.getStatus() == Payment.PaymentStatus.APPROVED) {
                        return Optional.of(pending);
                    }
                    return Optional.empty();
                });
        when(shopClientOrderRepository.save(any(ShopClientOrder.class))).thenAnswer(inv -> {
            ShopClientOrder saved = inv.getArgument(0);
            if (saved.getStatus() == ShopClientOrderStatus.PAID
                    && order.getStatus() == ShopClientOrderStatus.PAID
                    && saved != order) {
                return order;
            }
            return saved;
        });
        stubDefaultPolicies();

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return service.expireOrderHold(TENANT, ORDER_ID);
            });
            Future<Boolean> second = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return service.expireOrderHold(TENANT, ORDER_ID);
            });
            start.countDown();
            boolean a = first.get(10, TimeUnit.SECONDS);
            boolean b = second.get(10, TimeUnit.SECONDS);
            assertTrue(a || b);
            assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
            assertEquals(Payment.PaymentStatus.APPROVED, pending.getStatus());
        } finally {
            pool.shutdownNow();
        }
    }

    private static ShopClientOrder reusableOrder(ShopClientOrderStatus status, long subtotal, String source) {
        ShopClientOrder order = ShopClientOrder.builder()
                .publicId("order-open-1")
                .clientId(CLIENT_ID)
                .status(status)
                .subtotalMinor(subtotal)
                .pointsRedeemMinor(0L)
                .cashDueMinor(subtotal)
                .checkoutIdempotencyKey("idem-retry-1")
                .checkoutSource(source)
                .build();
        order.setId(5L);
        order.setTenantId(TENANT);
        return order;
    }

    private static ShopClientOrderLine orderLine(String skuCode, int quantity) {
        return ShopClientOrderLine.builder().skuCodeSnapshot(skuCode).quantity(quantity).build();
    }

    private void stubCheckoutUpToMappings(String idemKey, ShopCartLine line) {
        ShopCart cart = line.getCart();
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopCartRepository.findByTenantIdAndClientId(TENANT, CLIENT_ID)).thenReturn(Optional.of(cart));
        when(shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId()))
                .thenReturn(List.of(line));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
    }

    private void stubDefaultPolicies() {
        when(pointTenantPolicyService.getEffectivePoliciesTyped(TENANT))
                .thenReturn(EffectivePointTenantPolicies.fromPoliciesMap(PointTenantPolicyKeys.defaultPolicies()));
    }

    private void stubEarnPolicies(int earnRatePercentBps, long earnCapMinor) {
        Map<String, Object> policies = new LinkedHashMap<>(PointTenantPolicyKeys.defaultPolicies());
        policies.put(PointTenantPolicyKeys.EARN_RATE, Map.of("percentBps", earnRatePercentBps));
        policies.put(PointTenantPolicyKeys.EARN_CAP_PER_ORDER, Map.of("amountMinor", earnCapMinor));
        when(pointTenantPolicyService.getEffectivePoliciesTyped(TENANT))
                .thenReturn(EffectivePointTenantPolicies.fromPoliciesMap(policies));
    }

    private void stubPolicies(
            boolean allowPointsOnly, boolean allowPgMix, long minOrderMinor, long maxRedeemMinor) {
        Map<String, Object> policies = new LinkedHashMap<>(PointTenantPolicyKeys.defaultPolicies());
        policies.put(PointTenantPolicyKeys.ALLOW_POINTS_ONLY, allowPointsOnly);
        policies.put(PointTenantPolicyKeys.ALLOW_PG_MIX, allowPgMix);
        policies.put(PointTenantPolicyKeys.MIN_ORDER_FOR_REDEEM, Map.of("amountMinor", minOrderMinor));
        policies.put(PointTenantPolicyKeys.MAX_REDEEM_PER_ORDER, Map.of("amountMinor", maxRedeemMinor));
        when(pointTenantPolicyService.getEffectivePoliciesTyped(TENANT))
                .thenReturn(EffectivePointTenantPolicies.fromPoliciesMap(policies));
    }

    private static User consultantUser(long id) {
        User user = User.builder()
                .userId("consultant-" + id)
                .email("c" + id + "@example.com")
                .password("p")
                .name("enc")
                .role(UserRole.CONSULTANT)
                .isActive(true)
                .isPasswordChanged(true)
                .build();
        user.setId(id);
        return user;
    }

    private static ConsultantClientMapping eligibleMapping(
            long id, ConsultantClientMapping.MappingStatus status) {
        return eligibleMapping(id, status, null);
    }

    private static ConsultantClientMapping eligibleMapping(
            long id, ConsultantClientMapping.MappingStatus status, User consultant) {
        return eligibleMapping(id, status, consultant, null);
    }

    private static ConsultantClientMapping eligibleMapping(
            long id,
            ConsultantClientMapping.MappingStatus status,
            User consultant,
            String packageName) {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .consultant(consultant)
                .status(status)
                .packageName(packageName)
                .build();
        mapping.setId(id);
        return mapping;
    }

    private static ShopCartLine consultationCartLine(long unitPriceMinor) {
        ShopCartLine line = cartLine(unitPriceMinor);
        line.getSku().setCatalogCategory(ShopCatalogCategory.CONSULTATION);
        return line;
    }

    private static ShopCartLine cartLine(long unitPriceMinor) {
        ShopCart cart = ShopCart.builder().clientId(CLIENT_ID).build();
        cart.setId(1L);
        cart.setTenantId(TENANT);

        ShopCatalogSku sku = ShopCatalogSku.builder()
                .skuCode("SKU-1")
                .title("상품")
                .unitPriceMinor(unitPriceMinor)
                .sessionCount(10)
                .catalogCategory(ShopCatalogCategory.ASSESSMENT)
                .build();
        sku.setId(10L);
        sku.setTenantId(TENANT);

        ShopCartLine line = ShopCartLine.builder().cart(cart).sku(sku).quantity(1).build();
        line.setId(100L);
        return line;
    }

    private static ShopCatalogSkuEventPrice eventPrice(Long skuId, String discountType, Long discountValue) {
        ShopCatalogSkuEventPrice row = ShopCatalogSkuEventPrice.builder()
                .skuId(skuId)
                .eventPriceMinor(1L)
                .discountType(discountType)
                .discountValue(discountValue)
                .startDate(LocalDate.of(2026, 12, 1))
                .endDate(LocalDate.of(2026, 12, 31))
                .build();
        row.setTenantId(TENANT);
        return row;
    }

    private static ShopCartLineRequest buyNowLine(String skuCode, int quantity) {
        return ShopCartLineRequest.builder().skuCode(skuCode).quantity(quantity).build();
    }

    private static ShopCheckoutRequest buyNowRequest(String idemKey, List<ShopCartLineRequest> lines) {
        return ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .lines(lines)
                .build();
    }

    @Test
    @DisplayName("지정 상품 체크아웃 — 필수 약관 3종이 없으면 주문 저장 전 거부")
    void checkout_clientOffer_missingConsents_rejectsBeforeSave() {
        String idemKey = "idem-offer-no-consent";
        ShopCatalogSku sku = offerSku(45_000L);
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopOrderableSkuService.findOrderableForClient(TENANT, sku.getSkuCode(), CLIENT_ID))
                .thenReturn(Optional.of(sku));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.checkout(
                TENANT, CLIENT_ID, buyNowRequest(idemKey, List.of(buyNowLine(sku.getSkuCode(), 1)))));

        assertEquals(ShopCheckoutConstants.MSG_REQUIRED_CONSENTS, ex.getMessage());
        verify(shopClientOrderRepository, never()).save(any());
    }

    @Test
    @DisplayName("지정 상품 체크아웃 — 약관 3종이 있으면 주문에 동의를 남긴다")
    void checkout_clientOffer_withConsents_stampsOrder() {
        String idemKey = "idem-offer-consent";
        ShopCatalogSku sku = offerSku(45_000L);
        when(shopClientOrderRepository.findByTenantClientAndCheckoutKey(TENANT, CLIENT_ID, idemKey))
                .thenReturn(Optional.empty());
        when(shopOrderableSkuService.findOrderableForClient(TENANT, sku.getSkuCode(), CLIENT_ID))
                .thenReturn(Optional.of(sku));
        stubPolicies(true, true, 0L, 0L);
        when(clientPointWalletService.getBalance(TENANT, CLIENT_ID))
                .thenReturn(ShopPointBalanceResponse.builder().availableMinor(0L).heldMinor(0L).build());
        ArgumentCaptor<ShopClientOrder> orderCaptor = ArgumentCaptor.forClass(ShopClientOrder.class);
        when(shopClientOrderRepository.save(orderCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderLineRepository.save(any(ShopClientOrderLine.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shopClientOrderRepository.findByTenantIdAndPublicId(eq(TENANT), anyString()))
                .thenAnswer(inv -> Optional.of(orderCaptor.getValue()));

        service.checkout(TENANT, CLIENT_ID, consentedBuyNow(idemKey, sku.getSkuCode()));

        ShopClientOrder saved = orderCaptor.getValue();
        assertTrue(saved.isConsentPurchase());
        assertTrue(saved.isConsentUsageRefund());
        assertTrue(saved.isConsentThirdParty());
    }

    @Test
    @DisplayName("preparePayment — 지정 상품 동의 없으면 PG 생성 전 거부")
    void preparePayment_clientOffer_missingConsents_rejects() {
        ShopClientOrder order = offerOrder(false);
        stubOfferLine(order);
        stubVerifiedPayer();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.preparePayment(
                TENANT, CLIENT_ID, ORDER_ID, ShopPreparePaymentRequest.builder().build()));

        assertEquals(ShopCheckoutConstants.MSG_REQUIRED_CONSENTS, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
    }

    @ParameterizedTest(name = "preparePayment — {0} 이면 PG 생성 전 거부")
    @ValueSource(strings = {"다른 내담자의 지정", "취소된 지정", "이미 결제된 지정"})
    void preparePayment_clientOffer_notPayable_rejects(String mismatch) {
        ShopClientOrder order = offerOrder(true);
        ShopCatalogSku sku = stubOfferLine(order);
        stubVerifiedPayer();
        when(shopOrderableSkuService.findOrderableForClient(TENANT, sku.getSkuCode(), CLIENT_ID))
                .thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.preparePayment(
                TENANT, CLIENT_ID, ORDER_ID, ShopPreparePaymentRequest.builder().build()));

        assertEquals(ShopCheckoutConstants.MSG_ASSIGNED_OFFER_NOT_PAYABLE, ex.getMessage(), mismatch);
        verify(paymentService, never()).createPayment(any());
    }

    @Test
    @DisplayName("preparePayment — 휴대폰 미인증은 지정 상품이어도 거부")
    void preparePayment_clientOffer_unverifiedPhone_rejects() {
        ShopClientOrder order = offerOrder(true);
        stubOfferLine(order);
        User user = User.builder().name("홍길동").phone("enc-01012345678").build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(false);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.preparePayment(
                TENANT, CLIENT_ID, ORDER_ID, ShopPreparePaymentRequest.builder().build()));

        assertEquals(ShopCheckoutConstants.MSG_PHONE_VERIFICATION_REQUIRED, ex.getMessage());
        verify(paymentService, never()).createPayment(any());
    }

    @Test
    @DisplayName("gates not run after approval")
    void completeOrder_clientOffer_missingConsent_stillPaidWhenAmountMatches() {
        ShopClientOrder order = offerOrder(false);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        order.setCashDueMinor(10_000L);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        stubApprovedPayment(10_000L, ORDER_ID);
        stubDefaultPolicies();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(clientShopConsultantMappingService, never()).listActiveMappings(any(), any());
        verify(shopOrderableSkuService, never()).findOrderableForClient(any(), any(), any());
        verify(clientProfilePhoneVerificationService, never()).isPhoneVerifiedForPayment(any());
        verify(userRepository, never()).findByTenantIdAndId(any(), any());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, never()).refundPayment(any(), any(), any());
    }

    @Test
    @DisplayName("결제 확정 — 일반 몰 주문은 매핑이 없어도 PAID 이고 취소 API 를 부르지 않는다")
    void completeOrder_shopOrder_withoutMapping_setsPaid() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        stubApprovedPayment(order.getCashDueMinor(), ORDER_ID);
        stubDefaultPolicies();

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.PAID, order.getStatus());
        verify(clientShopConsultantMappingService, never()).listActiveMappings(any(), any());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, never()).refundPayment(any(), any(), any());
    }

    @Test
    @DisplayName("full cancel on amount mismatch")
    void completeOrder_amountMismatch_cancelsPaymentAndOrder() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        Payment payment = stubApprovedPayment(1L, ORDER_ID);
        when(portOneV2PaymentCancelService.cancelPayment(
                TENANT, payment.getPaymentId(), ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON))
                .thenReturn(true);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.CANCELLED, order.getStatus());
        verify(portOneV2PaymentCancelService).cancelPayment(
                TENANT, payment.getPaymentId(), ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);
        verify(paymentService).refundPayment(
                payment.getPaymentId(),
                payment.getAmount(),
                ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);
        verify(shopOrderFulfillmentService, never()).fulfillPaidOrder(any(), any());
    }

    @Test
    @DisplayName("결제 확정 — 결제 건의 주문이 다르면 PG 전액 취소 후 주문을 취소한다")
    void completeOrder_orderMismatch_cancelsPaymentAndOrder() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        Payment payment = stubApprovedPayment(order.getCashDueMinor(), "other-order");
        when(portOneV2PaymentCancelService.cancelPayment(any(), any(), any())).thenReturn(true);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.CANCELLED, order.getStatus());
        verify(paymentService).refundPayment(eq(payment.getPaymentId()), eq(payment.getAmount()), any());
        verify(shopOrderFulfillmentService, never()).fulfillPaidOrder(any(), any());
    }

    @Test
    @DisplayName("CANCEL_FAILED when cancel fails")
    void completeOrder_amountMismatch_cancelFails_setsCancelFailed() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        Payment payment = stubApprovedPayment(1L, ORDER_ID);
        when(portOneV2PaymentVerifyService.transientStatusMaxAttempts()).thenReturn(1);
        when(portOneV2PaymentVerifyService.isCancelledOrPartialCancelled(TENANT, payment.getPaymentId()))
                .thenReturn(false);
        when(portOneV2PaymentCancelService.cancelPayment(any(), any(), any())).thenReturn(false);
        when(schedulerFailureNotifierProvider.getIfAvailable()).thenReturn(schedulerFailureNotifier);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.CANCEL_FAILED, order.getStatus());
        verify(paymentService, never()).refundPayment(any(), any(), any());
        verify(shopOrderFulfillmentService, never()).fulfillPaidOrder(any(), any());
        verify(shopNotificationHelper).notifyCancelFailedNeedsManualCheck(TENANT, CLIENT_ID, ORDER_ID);
        ArgumentCaptor<IllegalStateException> alert = ArgumentCaptor.forClass(IllegalStateException.class);
        verify(schedulerFailureNotifier).notifyFailure(
                eq(ShopCheckoutConstants.ADMIN_ALERT_SOURCE_PAYMENT_MISMATCH),
                eq(ShopCheckoutConstants.ADMIN_ALERT_STEP_CANCEL_FAILED),
                eq(TENANT),
                alert.capture());
        String alertText = alert.getValue().getMessage();
        assertTrue(alertText.contains("clientId=" + CLIENT_ID));
        assertTrue(alertText.contains("orderPublicId=" + ORDER_ID));
        assertFalse(alertText.contains(payment.getPaymentId()));
        assertFalse(alertText.toLowerCase().contains("card"));
    }

    @Test
    @DisplayName("retry is idempotent (already cancelled, no double refund)")
    void completeOrder_retryAlreadyCancelled_refundsOnce() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.CANCEL_FAILED);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        Payment payment = stubApprovedPayment(1L, ORDER_ID);
        when(portOneV2PaymentVerifyService.isCancelledOrPartialCancelled(TENANT, payment.getPaymentId()))
                .thenReturn(true);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.CANCELLED, order.getStatus());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, times(1)).refundPayment(
                payment.getPaymentId(),
                payment.getAmount(),
                ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);

        order.setStatus(ShopClientOrderStatus.CANCEL_FAILED);
        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));

        assertEquals(ShopClientOrderStatus.CANCELLED, order.getStatus());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(any(), any(), any());
        verify(paymentService, times(1)).refundPayment(
                payment.getPaymentId(),
                payment.getAmount(),
                ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);
    }

    @Test
    @DisplayName("retry limit")
    void completeOrder_cancelRetry_stopsAtConfiguredLimit() {
        ShopClientOrder order = pendingOrder(0L);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        Payment payment = stubApprovedPayment(1L, ORDER_ID);
        when(portOneV2PaymentVerifyService.transientStatusMaxAttempts()).thenReturn(2);
        when(portOneV2PaymentVerifyService.isCancelledOrPartialCancelled(TENANT, payment.getPaymentId()))
                .thenReturn(false);
        when(portOneV2PaymentCancelService.cancelPayment(any(), any(), any())).thenReturn(false);
        when(schedulerFailureNotifierProvider.getIfAvailable()).thenReturn(schedulerFailureNotifier);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.CANCEL_FAILED, order.getStatus());
        verify(portOneV2PaymentCancelService, times(1)).cancelPayment(any(), any(), any());
        verify(shopNotificationHelper, times(1))
                .notifyCancelFailedNeedsManualCheck(TENANT, CLIENT_ID, ORDER_ID);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.CANCEL_FAILED, order.getStatus());
        verify(portOneV2PaymentCancelService, times(2)).cancelPayment(any(), any(), any());
        verify(shopNotificationHelper, times(1))
                .notifyCancelFailedNeedsManualCheck(TENANT, CLIENT_ID, ORDER_ID);

        assertTrue(service.completeOrderOnPaymentApproved(TENANT, ORDER_ID));
        assertEquals(ShopClientOrderStatus.CANCEL_FAILED, order.getStatus());
        verify(portOneV2PaymentCancelService, times(2)).cancelPayment(any(), any(), any());
        verify(paymentService, never()).refundPayment(any(), any(), any());
        verify(schedulerFailureNotifier, times(1)).notifyFailure(any(), any(), any(), any());
    }

    private Payment stubApprovedPayment(long amountMinor, String paymentOrderId) {
        Payment payment = Payment.builder()
                .paymentId("pay-approved")
                .orderId(paymentOrderId)
                .amount(java.math.BigDecimal.valueOf(amountMinor))
                .status(Payment.PaymentStatus.APPROVED)
                .build();
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.of(payment));
        return payment;
    }

    private void stubNoPaymentsForOrder() {
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.REFUNDED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of());
    }

    private Payment stubLatestOpenPayment(long amountMinor, Payment.PaymentStatus status) {
        Payment payment = Payment.builder()
                .paymentId("pay-hold")
                .orderId(ORDER_ID)
                .amount(java.math.BigDecimal.valueOf(amountMinor))
                .status(status)
                .build();
        payment.setId(42L);
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.APPROVED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                TENANT, ORDER_ID, Payment.PaymentStatus.REFUNDED))
                .thenReturn(Optional.empty());
        when(paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(TENANT, ORDER_ID))
                .thenReturn(List.of(payment));
        return payment;
    }

    private static Optional<Payment> paymentStatusOptional(Payment payment, Payment.PaymentStatus status) {
        return payment.getStatus() == status ? Optional.of(payment) : Optional.empty();
    }

    private static ShopCatalogSku offerSku(long unitPriceMinor) {
        ShopCatalogSku sku = cartLine(unitPriceMinor).getSku();
        sku.setSkuCode("OFFER_AB12CD34EF56");
        sku.setCatalogVisible(false);
        return sku;
    }

    private static ShopClientOrder offerOrder(boolean consented) {
        ShopClientOrder order = pendingOrder(0L);
        order.setId(5151L);
        order.setStatus(ShopClientOrderStatus.CREATED);
        order.setConsentPurchase(consented);
        order.setConsentUsageRefund(consented);
        order.setConsentThirdParty(consented);
        return order;
    }

    private ShopCatalogSku stubOfferLine(ShopClientOrder order) {
        ShopCatalogSku sku = offerSku(10_000L);
        ShopClientOrderLine line = ShopClientOrderLine.builder()
                .clientOrder(order)
                .lineNo(1)
                .sku(sku)
                .skuCodeSnapshot(sku.getSkuCode())
                .quantity(1)
                .build();
        when(shopClientOrderRepository.findByTenantIdAndPublicId(TENANT, ORDER_ID)).thenReturn(Optional.of(order));
        when(shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()))
                .thenReturn(List.of(line));
        return sku;
    }

    private void stubVerifiedPayer() {
        User user = User.builder().email("buyer@test.com").name("홍길동").phone("enc-01012345678").build();
        user.setId(CLIENT_ID);
        user.setTenantId(TENANT);
        when(userRepository.findByTenantIdAndId(TENANT, CLIENT_ID)).thenReturn(Optional.of(user));
        when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)).thenReturn(true);
    }

    private static ShopCheckoutRequest consentedBuyNow(String idemKey, String skuCode) {
        return ShopCheckoutRequest.builder()
                .idempotencyKey(idemKey)
                .pointsToRedeemMinor(0L)
                .lines(List.of(buyNowLine(skuCode, 1)))
                .consentPurchase(true)
                .consentUsageRefund(true)
                .consentThirdParty(true)
                .build();
    }

    private static ShopClientOrder pendingOrder(long pointsMinor) {
        ShopClientOrder order = ShopClientOrder.builder()
                .publicId(ORDER_ID)
                .clientId(CLIENT_ID)
                .status(ShopClientOrderStatus.PENDING_PAYMENT)
                .subtotalMinor(10_000L)
                .pointsRedeemMinor(pointsMinor)
                .cashDueMinor(10_000L - pointsMinor)
                .checkoutIdempotencyKey("idem-1")
                .build();
        order.setTenantId(TENANT);
        return order;
    }
}
