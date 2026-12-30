package com.coresolution.consultation.service.shop.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentConstants;
import com.coresolution.consultation.constant.PaymentMethodSsotConstants;
import com.coresolution.consultation.constant.ShopCheckoutConstants;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.shop.ShopConsultationFulfillmentContext;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Payment;
import com.coresolution.consultation.entity.ShopClientOrderLine;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.PaymentRepository;
import com.coresolution.consultation.repository.ShopClientOrderLineRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link ErpShopConsultationFulfillmentHook} 단위 검증.
 *
 * @author MindGarden
 * @since 2026-05-19
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ErpShopConsultationFulfillmentHook")
class ErpShopConsultationFulfillmentHookTest {

    private static final String TENANT = "tenant-erp-hook";
    private static final String ORDER_PUBLIC_ID = "order-erp-1";
    private static final Long MAPPING_ID = 55L;
    private static final long LINE_TOTAL = 150_000L;
    private static final int SESSIONS_TO_GRANT = 10;

    @Mock
    private AdminService adminService;

    @Mock
    private ConsultantClientMappingRepository consultantClientMappingRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private ShopCatalogPackageOfferResolver packageOfferResolver;

    @Mock
    private ShopClientOrderLineRepository shopClientOrderLineRepository;

    @InjectMocks
    private ErpShopConsultationFulfillmentHook hook;

    @Test
    @DisplayName("Path A ACTIVE — confirmPayment + sessionCount 가산")
    void onConsultationPackagePaid_active_callsConfirmPaymentAndGrantsSessions() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopConsultationFulfillmentContext context = baseContext().build();

        hook.onConsultationPackagePaid(context);

        verify(adminService).confirmPayment(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ShopCheckoutConstants.consultationPaymentReference(ORDER_PUBLIC_ID)),
                eq(LINE_TOTAL));
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
        ArgumentCaptor<ConsultantClientMapping> captor =
                ArgumentCaptor.forClass(ConsultantClientMapping.class);
        verify(consultantClientMappingRepository).save(captor.capture());
        Assertions.assertEquals(15, captor.getValue().getTotalSessions());
        Assertions.assertEquals(12, captor.getValue().getRemainingSessions());
    }

    @Test
    @DisplayName("월 정액 매핑 — 회기를 합치지 않고 spawn 전용 경로로 새 회기권을 만든다")
    void onConsultationPackagePaid_monthlyMapping_spawnsSessionPassWithoutMerge() {
        User consultant = new User();
        consultant.setId(21L);
        User client = new User();
        client.setId(22L);
        ConsultantClientMapping monthly = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .usageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION)
                .consultant(consultant)
                .client(client)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .depositConfirmed(true)
                .packageName("월 정액")
                .packagePrice(400_000L)
                .paymentAmount(400_000L)
                .build();
        monthly.setId(MAPPING_ID);
        ConsultantClientMapping spawned = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(SESSIONS_TO_GRANT)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(LINE_TOTAL)
                .paymentAmount(LINE_TOTAL)
                .depositConfirmed(false)
                .build();
        spawned.setId(77L);
        ShopClientOrderLine line = ShopClientOrderLine.builder()
                .skuCodeSnapshot("SKU-PKG")
                .consultantClientMappingId(MAPPING_ID)
                .build();

        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(monthly));
        when(consultantClientMappingRepository.findByTenantIdAndConsultantAndClient(TENANT, consultant, client))
                .thenReturn(List.of(monthly));
        when(adminService.createSessionPassMappingWithoutAutoTerminate(any(ConsultantClientMappingCreateRequest.class)))
                .thenReturn(spawned);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, 77L))
                .thenReturn(Optional.of(spawned));
        when(shopClientOrderLineRepository.findByTenantIdAndClientOrderPublicIdInAndIsDeletedFalseOrderByIdDesc(
                        eq(TENANT), eq(List.of(ORDER_PUBLIC_ID))))
                .thenReturn(List.of(line));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(eq(77L), any(), any(), any(), isNull()))
                .thenAnswer(inv -> {
                    spawned.setStatus(MappingStatus.ACTIVE);
                    spawned.setRemainingSessions(SESSIONS_TO_GRANT);
                    spawned.setDepositConfirmed(true);
                    return spawned;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(5, monthly.getTotalSessions());
        Assertions.assertEquals(2, monthly.getRemainingSessions());
        Assertions.assertEquals(400_000L, monthly.getPackagePrice());
        Assertions.assertEquals(77L, line.getConsultantClientMappingId());
        verify(adminService).createSessionPassMappingWithoutAutoTerminate(any());
        verify(adminService, never()).createMapping(any());
        verify(adminService).confirmAndActivate(eq(77L), any(), any(), any(), isNull());
        verify(adminService, never()).confirmPayment(eq(MAPPING_ID), any(), any(), any());
    }

    @Test
    @DisplayName("월 정액 매핑 — 같은 상담사에 회기권이 있으면 spawn 없이 그 배정에 가산")
    void onConsultationPackagePaid_monthlyMapping_existingPass_grantsOnPassWithoutSpawn() {
        User consultant = new User();
        consultant.setId(21L);
        User client = new User();
        client.setId(22L);
        ConsultantClientMapping monthly = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .usageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION)
                .consultant(consultant)
                .client(client)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .depositConfirmed(true)
                .packageName("월 정액")
                .packagePrice(400_000L)
                .paymentAmount(400_000L)
                .build();
        monthly.setId(MAPPING_ID);
        ConsultantClientMapping pass = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .consultant(consultant)
                .client(client)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .depositConfirmed(true)
                .packageName("기존 회기권")
                .packagePrice(150_000L)
                .paymentAmount(150_000L)
                .build();
        pass.setId(88L);
        ShopClientOrderLine line = ShopClientOrderLine.builder()
                .skuCodeSnapshot("SKU-PKG")
                .consultantClientMappingId(MAPPING_ID)
                .build();

        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(monthly));
        when(consultantClientMappingRepository.findByTenantIdAndConsultantAndClient(TENANT, consultant, client))
                .thenReturn(List.of(monthly, pass));
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, 88L))
                .thenReturn(Optional.of(pass));
        when(shopClientOrderLineRepository.findByTenantIdAndClientOrderPublicIdInAndIsDeletedFalseOrderByIdDesc(
                        eq(TENANT), eq(List.of(ORDER_PUBLIC_ID))))
                .thenReturn(List.of(line));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        hook.onConsultationPackagePaid(baseContext().titleSnapshot("10회기").build());

        Assertions.assertEquals(5, monthly.getTotalSessions());
        Assertions.assertEquals(2, monthly.getRemainingSessions());
        Assertions.assertEquals(15, pass.getTotalSessions());
        Assertions.assertEquals(12, pass.getRemainingSessions());
        Assertions.assertEquals(88L, line.getConsultantClientMappingId());
        verify(adminService, never()).createSessionPassMappingWithoutAutoTerminate(any());
        verify(adminService, never()).createMapping(any());
        verify(adminService).confirmPayment(
                eq(88L),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ShopCheckoutConstants.consultationPaymentReference(ORDER_PUBLIC_ID)),
                eq(LINE_TOTAL));
        verify(adminService, never()).confirmPayment(eq(MAPPING_ID), any(), any(), any());
    }

    @Test
    @DisplayName("월 정액 매핑 — 상담사·내담자가 없으면 거절하고 회기를 더하지 않는다")
    void onConsultationPackagePaid_monthlyMapping_missingPair_rejected() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .usageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .depositConfirmed(true)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));

        IllegalStateException ex = Assertions.assertThrows(IllegalStateException.class,
                () -> hook.onConsultationPackagePaid(baseContext().build()));

        Assertions.assertEquals(ShopCheckoutConstants.MSG_SESSION_GRANT_MAPPING_NOT_ACTIVE, ex.getMessage());
        Assertions.assertEquals(5, mapping.getTotalSessions());
        Assertions.assertEquals(2, mapping.getRemainingSessions());
        verify(adminService, never()).createMapping(any());
        verify(adminService, never()).createSessionPassMappingWithoutAutoTerminate(any());
    }

    @Test
    @DisplayName("월 정액 SKU — 회기권 매핑에도 합산하지 않고 거절한다")
    void onConsultationPackagePaid_monthlySku_rejected() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(packageOfferResolver.isMonthlySubscription(TENANT, "PACKAGE_010")).thenReturn(true);

        IllegalStateException ex = Assertions.assertThrows(IllegalStateException.class,
                () -> hook.onConsultationPackagePaid(
                        baseContext().sourcePackageCode("PACKAGE_010").build()));

        Assertions.assertEquals(MonthlySubscriptionMessages.MSG_ONLINE_PURCHASE_NOT_ALLOWED, ex.getMessage());
        Assertions.assertEquals(5, mapping.getTotalSessions());
        Assertions.assertEquals(2, mapping.getRemainingSessions());
        verify(consultantClientMappingRepository, never()).save(any());
        verifyNoInteractions(adminService);
    }

    @Test
    @DisplayName("Path A confirmPayment 후 PAYMENT_CONFIRMED+rem>0 이면 ACTIVE 복구")
    void onConsultationPackagePaid_pathA_restoresActiveAfterConfirmPayment() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(10)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentReference(ORDER_PUBLIC_ID)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(adminService.confirmPayment(any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.PAYMENT_CONFIRMED);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
        Assertions.assertEquals(20, mapping.getTotalSessions());
        Assertions.assertEquals(SESSIONS_TO_GRANT, mapping.getRemainingSessions());
        verify(adminService).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
    }

    @Test
    @DisplayName("Path B 재시도 — PAYMENT_CONFIRMED+rem>0+입금OK 이면 ACTIVE 승격(addSessions 없음)")
    void onConsultationPackagePaid_paymentConfirmedWithSessions_promotesActiveWithoutAdd() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PAYMENT_CONFIRMED)
                .totalSessions(10)
                .remainingSessions(10)
                .usedSessions(0)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentReference(ORDER_PUBLIC_ID + " (입금: " + ORDER_PUBLIC_ID + ")")
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
        Assertions.assertEquals(10, mapping.getTotalSessions());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).approveMapping(any(), any());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
    }

    @Test
    @DisplayName("Path B PENDING_PAYMENT — confirmAndActivate, addSessions 없음")
    void onConsultationPackagePaid_pendingPayment_activatesWithoutAddSessions() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(LINE_TOTAL)
                .paymentAmount(LINE_TOTAL)
                .depositConfirmed(false)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(
                        eq(MAPPING_ID),
                        eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                        eq(ORDER_PUBLIC_ID),
                        eq(LINE_TOTAL),
                        isNull()))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    mapping.setRemainingSessions(10);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        verify(adminService).confirmAndActivate(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ORDER_PUBLIC_ID),
                eq(LINE_TOTAL),
                isNull());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        Assertions.assertEquals(10, mapping.getTotalSessions());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
    }

    @Test
    @DisplayName("Path B PENDING_PAYMENT — 회기 활성화만 하고 같은 호출에서 INCOME ensure 하지 않음")
    void onConsultationPackagePaid_pendingPayment_doesNotEnsureIncomeInActivateTx() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(LINE_TOTAL)
                .paymentAmount(LINE_TOTAL)
                .depositConfirmed(false)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    mapping.setRemainingSessions(10);
                    mapping.setDepositConfirmed(true);
                    return mapping;
                });

        Assertions.assertDoesNotThrow(() -> hook.onConsultationPackagePaid(baseContext().build()));
        verify(adminService).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
    }

    @Test
    @DisplayName("Path B 재시도 — ACTIVE·입금확인·remaining>0 이면 addSessions 없이 회기 유지 + CASH→CREDIT_CARD")
    void onConsultationPackagePaid_activeDepositConfirmed_skipsAddSessions() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .totalSessions(10)
                .remainingSessions(10)
                .usedSessions(0)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentMethod(PaymentMethodSsotConstants.CODE_CASH)
                .paymentReference(ORDER_PUBLIC_ID + " (입금: " + ORDER_PUBLIC_ID + ")")
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(10, mapping.getTotalSessions());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        Assertions.assertEquals(
                ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD, mapping.getPaymentMethod());
        verify(consultantClientMappingRepository).save(mapping);
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).confirmDeposit(any(), any());
        verify(adminService, never()).approveMapping(any(), any());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
    }

    @Test
    @DisplayName("Path B 재시도 — DEPOSIT_PENDING·입금확인·remaining>0 이면 approveMapping 만 + CREDIT_CARD")
    void onConsultationPackagePaid_depositPending_approvesWithoutAddSessions() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.DEPOSIT_PENDING)
                .totalSessions(10)
                .remainingSessions(10)
                .usedSessions(0)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentMethod(PaymentMethodSsotConstants.CODE_CASH)
                .paymentReference(ORDER_PUBLIC_ID + " (입금: " + ORDER_PUBLIC_ID + ")")
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(adminService.approveMapping(
                        eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR)))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(10, mapping.getTotalSessions());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
        Assertions.assertEquals(
                ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD, mapping.getPaymentMethod());
        verify(adminService).approveMapping(
                eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR));
        verify(consultantClientMappingRepository).save(mapping);
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).confirmDeposit(any(), any());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
    }

    @Test
    @DisplayName("Path B 재시도 — DEPOSIT_CONFIRMED·입금확인·remaining>0 이면 heal→DEPOSIT_PENDING 후 approve")
    void onConsultationPackagePaid_depositConfirmed_healsThenApproves() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.DEPOSIT_CONFIRMED)
                .totalSessions(10)
                .remainingSessions(10)
                .usedSessions(0)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentMethod(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD)
                .paymentReference(ORDER_PUBLIC_ID)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(adminService.approveMapping(
                        eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR)))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(10, mapping.getTotalSessions());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
        Assertions.assertEquals(
                ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD, mapping.getPaymentMethod());
        verify(consultantClientMappingRepository).save(mapping);
        verify(adminService).approveMapping(
                eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR));
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).confirmDeposit(any(), any());
    }

    @Test
    @DisplayName("Path B 재시도 — PENDING_PAYMENT+APPROVED+remaining>0+deposit 이면 heal→approve (activate 스킵)")
    void onConsultationPackagePaid_pendingPaymentApprovedWithSessions_healsThenApproves() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(10)
                .remainingSessions(10)
                .usedSessions(0)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentMethod(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD)
                .paymentReference(ORDER_PUBLIC_ID)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(adminService.approveMapping(
                        eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR)))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(10, mapping.getTotalSessions());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
        Assertions.assertEquals(
                ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD, mapping.getPaymentMethod());
        verify(consultantClientMappingRepository).save(mapping);
        verify(adminService).approveMapping(
                eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR));
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmDeposit(any(), any());
    }

    @Test
    @DisplayName("Path B 재개 — PENDING_PAYMENT+CONFIRMED 이면 confirmDeposit+approve (addSessions 없음)")
    void onConsultationPackagePaid_pendingPaymentConfirmed_resumesDepositApprove() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(LINE_TOTAL)
                .paymentAmount(LINE_TOTAL)
                .depositConfirmed(false)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.CONFIRMED)
                .paymentReference(ORDER_PUBLIC_ID)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmDeposit(eq(MAPPING_ID), eq(ORDER_PUBLIC_ID)))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.DEPOSIT_PENDING);
                    mapping.setRemainingSessions(10);
                    mapping.setDepositConfirmed(true);
                    mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
                    return mapping;
                });
        when(adminService.approveMapping(
                        eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR)))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        verify(adminService).confirmDeposit(eq(MAPPING_ID), eq(ORDER_PUBLIC_ID));
        verify(adminService).approveMapping(
                eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR));
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
        Assertions.assertEquals(
                ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD, mapping.getPaymentMethod());
    }

    @Test
    @DisplayName("Path B PAYMENT_CONFIRMED+REFUNDED — confirmPayment heal 후 confirmDeposit+approve")
    void onConsultationPackagePaid_paymentConfirmedRefunded_healsThenDepositApprove() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PAYMENT_CONFIRMED)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(LINE_TOTAL)
                .paymentAmount(LINE_TOTAL)
                .depositConfirmed(false)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        String paymentReference = ShopCheckoutConstants.consultationPaymentReference(ORDER_PUBLIC_ID);
        when(adminService.confirmPayment(
                        eq(MAPPING_ID),
                        eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                        eq(paymentReference),
                        eq(LINE_TOTAL)))
                .thenAnswer(inv -> {
                    mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.CONFIRMED);
                    mapping.setPaymentReference(paymentReference);
                    return mapping;
                });
        when(adminService.confirmDeposit(eq(MAPPING_ID), eq(paymentReference)))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.DEPOSIT_PENDING);
                    mapping.setRemainingSessions(10);
                    mapping.setDepositConfirmed(true);
                    mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
                    return mapping;
                });
        when(adminService.approveMapping(
                        eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR)))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    return mapping;
                });

        Assertions.assertDoesNotThrow(() -> hook.onConsultationPackagePaid(baseContext().build()));

        InOrder order = inOrder(adminService);
        order.verify(adminService).confirmPayment(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(paymentReference),
                eq(LINE_TOTAL));
        order.verify(adminService).confirmDeposit(eq(MAPPING_ID), eq(paymentReference));
        order.verify(adminService).approveMapping(
                eq(MAPPING_ID), eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_ACTIVATE_ACTOR));
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
        Assertions.assertEquals(10, mapping.getRemainingSessions());
    }

    @Test
    @DisplayName("Path B PENDING_PAYMENT+REFUNDED — APPROVED Payment 있으면 confirmAndActivate")
    void onConsultationPackagePaid_pendingPaymentRefunded_stillConfirmAndActivate() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(LINE_TOTAL)
                .paymentAmount(LINE_TOTAL)
                .depositConfirmed(false)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    mapping.setStatus(MappingStatus.ACTIVE);
                    mapping.setRemainingSessions(10);
                    mapping.setDepositConfirmed(true);
                    mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        verify(adminService).confirmAndActivate(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ORDER_PUBLIC_ID),
                eq(LINE_TOTAL),
                isNull());
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmDeposit(any(), any());
        Assertions.assertEquals(MappingStatus.ACTIVE, mapping.getStatus());
    }

    @Test
    @DisplayName("Path B APPROVED Payment 없으면 fail-closed IllegalStateException")
    void onConsultationPackagePaid_noApprovedPayment_throwsFailClosed() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PAYMENT_CONFIRMED)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(LINE_TOTAL)
                .paymentAmount(LINE_TOTAL)
                .depositConfirmed(false)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        eq(TENANT), eq(ORDER_PUBLIC_ID), eq(Payment.PaymentStatus.APPROVED)))
                .thenReturn(Optional.empty());

        IllegalStateException ex = Assertions.assertThrows(
                IllegalStateException.class, () -> hook.onConsultationPackagePaid(baseContext().build()));
        Assertions.assertTrue(ex.getMessage().contains("PAID Path B requires APPROVED payment"));
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmDeposit(any(), any());
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).approveMapping(any(), any());
    }

    @Test
    @DisplayName("Path A 재구매 — 다른 주문 reference·remaining>0 이면 addSessions")
    void onConsultationPackagePaid_activeDifferentOrder_stillGrantsSessions() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentReference("other-order-public-id")
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        hook.onConsultationPackagePaid(baseContext().build());

        verify(adminService).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
        Assertions.assertEquals(15, mapping.getTotalSessions());
        Assertions.assertEquals(12, mapping.getRemainingSessions());
    }

    @Test
    @DisplayName("Path A — ACTIVE·입금확인·remaining 0 이면 추가 회기 가산")
    void onConsultationPackagePaid_activeRemainingZero_grantsAdditionalSessions() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(10)
                .depositConfirmed(true)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED)
                .paymentReference(ORDER_PUBLIC_ID)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        hook.onConsultationPackagePaid(baseContext().build());

        verify(adminService).confirmPayment(any(), any(), any(), any());
        Assertions.assertEquals(20, mapping.getTotalSessions());
        Assertions.assertEquals(SESSIONS_TO_GRANT, mapping.getRemainingSessions());
    }

    @Test
    @DisplayName("Path B PENDING_PAYMENT totalSessions=0 — sessionsToGrant로 보정 후 activate")
    void onConsultationPackagePaid_pendingPayment_zeroTotal_setsFromContext() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(0)
                .remainingSessions(0)
                .usedSessions(0)
                .depositConfirmed(false)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    // confirmDeposit SSOT: remaining = total - used
                    int total = mapping.getTotalSessions() != null ? mapping.getTotalSessions() : 0;
                    int used = mapping.getUsedSessions() != null ? mapping.getUsedSessions() : 0;
                    mapping.setRemainingSessions(Math.max(0, total - used));
                    mapping.setStatus(MappingStatus.ACTIVE);
                    mapping.setDepositConfirmed(true);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(SESSIONS_TO_GRANT, mapping.getTotalSessions());
        Assertions.assertEquals(SESSIONS_TO_GRANT, mapping.getRemainingSessions());
        Assertions.assertEquals(LINE_TOTAL, mapping.getPackagePrice());
        Assertions.assertEquals(LINE_TOTAL, mapping.getPaymentAmount());
        verify(adminService).confirmAndActivate(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ORDER_PUBLIC_ID),
                eq(LINE_TOTAL),
                isNull());
        verify(adminService, never()).ensureConsultationDepositIncome(any());
    }

    @Test
    @DisplayName("Path B 환불 heal 재구매 — PENDING_PAYMENT+REFUNDED+used>0+rem=0 → remaining += sessionsToGrant")
    void onConsultationPackagePaid_pendingPayment_afterRefundHeal_grantsSessionsToGrant() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(10)
                .packagePrice(0L)
                .paymentAmount(0L)
                .depositConfirmed(false)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    int total = mapping.getTotalSessions() != null ? mapping.getTotalSessions() : 0;
                    int used = mapping.getUsedSessions() != null ? mapping.getUsedSessions() : 0;
                    mapping.setRemainingSessions(Math.max(0, total - used));
                    mapping.setStatus(MappingStatus.ACTIVE);
                    mapping.setDepositConfirmed(true);
                    mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(20, mapping.getTotalSessions());
        Assertions.assertEquals(SESSIONS_TO_GRANT, mapping.getRemainingSessions());
        Assertions.assertEquals(10, mapping.getUsedSessions());
        Assertions.assertEquals(LINE_TOTAL, mapping.getPackagePrice());
        Assertions.assertEquals(LINE_TOTAL, mapping.getPaymentAmount());
        verify(adminService).confirmAndActivate(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ORDER_PUBLIC_ID),
                eq(LINE_TOTAL),
                isNull());
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
    }

    @Test
    @DisplayName("Path B PENDING_PAYMENT — stale 무료1회 packagePrice라도 lineTotal로 강제 동기화")
    void onConsultationPackagePaid_pendingPayment_staleFreePackage_forcesOrderLineSsot() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(0)
                .remainingSessions(0)
                .usedSessions(0)
                .packageName("무료1회")
                .packagePrice(0L)
                .paymentAmount(0L)
                .depositConfirmed(false)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(any(), any(), any(), any(), any()))
                .thenReturn(mapping);

        final long paidLineTotal = 10_000L;
        ShopConsultationFulfillmentContext context = ShopConsultationFulfillmentContext.builder()
                .tenantId(TENANT)
                .orderPublicId(ORDER_PUBLIC_ID)
                .clientUserId(10L)
                .skuCode("SKU-PAID")
                .titleSnapshot("상담 패키지 10회")
                .lineTotalMinor(paidLineTotal)
                .mappingId(MAPPING_ID)
                .sessionsToGrant(1)
                .build();

        hook.onConsultationPackagePaid(context);

        Assertions.assertEquals("상담 패키지 10회", mapping.getPackageName());
        Assertions.assertEquals(paidLineTotal, mapping.getPackagePrice());
        Assertions.assertEquals(paidLineTotal, mapping.getPaymentAmount());
        Assertions.assertEquals(1, mapping.getTotalSessions());
        verify(adminService).confirmAndActivate(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ORDER_PUBLIC_ID),
                eq(paidLineTotal),
                isNull());
    }

    @Test
    @DisplayName("Path A — stale packagePrice(1000) 를 lineTotal(LINE_TOTAL) 로 sync 후 confirmPayment")
    void onConsultationPackagePaid_pathA_syncsStalePackagePriceFromLineTotal() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.ACTIVE)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .packagePrice(1_000L)
                .paymentAmount(1_000L)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        hook.onConsultationPackagePaid(baseContext().build());

        Assertions.assertEquals(LINE_TOTAL, mapping.getPackagePrice());
        Assertions.assertEquals(LINE_TOTAL, mapping.getPaymentAmount());
        verify(adminService).confirmPayment(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ShopCheckoutConstants.consultationPaymentReference(ORDER_PUBLIC_ID)),
                eq(LINE_TOTAL));
    }

    @Test
    @DisplayName("Path B — stale packagePrice>0 도 lineTotal 로 sync (REFUNDED 아니어도)")
    void onConsultationPackagePaid_pathB_syncsStalePackagePriceEvenWhenNotRefunded() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.PENDING_PAYMENT)
                .totalSessions(10)
                .remainingSessions(0)
                .usedSessions(0)
                .packagePrice(1_000L)
                .paymentAmount(10_000L)
                .depositConfirmed(false)
                .paymentStatus(ConsultantClientMapping.PaymentStatus.PENDING)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));
        when(consultantClientMappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        stubApprovedShopPaymentPresent();
        when(adminService.confirmAndActivate(any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    mapping.setRemainingSessions(10);
                    mapping.setStatus(MappingStatus.ACTIVE);
                    mapping.setDepositConfirmed(true);
                    mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
                    return mapping;
                });

        hook.onConsultationPackagePaid(baseContext().lineTotalMinor(10_000L).build());

        Assertions.assertEquals(10_000L, mapping.getPackagePrice());
        Assertions.assertEquals(10_000L, mapping.getPaymentAmount());
        verify(adminService).confirmAndActivate(
                eq(MAPPING_ID),
                eq(ShopCheckoutConstants.CONSULTATION_FULFILLMENT_PAYMENT_METHOD),
                eq(ORDER_PUBLIC_ID),
                eq(10_000L),
                isNull());
    }

    @Test
    @DisplayName("TERMINATED — IllegalStateException, ERP 미호출")
    void onConsultationPackagePaid_terminated_throwsWithoutErp() {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .status(MappingStatus.TERMINATED)
                .totalSessions(5)
                .remainingSessions(2)
                .usedSessions(3)
                .build();
        mapping.setId(MAPPING_ID);
        when(consultantClientMappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID))
                .thenReturn(Optional.of(mapping));

        Assertions.assertThrows(IllegalStateException.class, () -> hook.onConsultationPackagePaid(baseContext().build()));
        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(consultantClientMappingRepository, never()).save(any());
    }

    @Test
    @DisplayName("mappingId·consultantUserId 없으면 이행 실패(매핑 미생성)")
    void onConsultationPackagePaid_noMappingId_skipsConfirmPayment() {
        ShopConsultationFulfillmentContext context = ShopConsultationFulfillmentContext.builder()
                .tenantId(TENANT)
                .orderPublicId(ORDER_PUBLIC_ID)
                .clientUserId(10L)
                .skuCode("SKU-PKG")
                .lineTotalMinor(LINE_TOTAL)
                .sessionsToGrant(SESSIONS_TO_GRANT)
                .build();

        Assertions.assertThrows(IllegalStateException.class, () -> hook.onConsultationPackagePaid(context));

        verify(adminService, never()).confirmPayment(any(), any(), any(), any());
        verify(adminService, never()).confirmAndActivate(any(), any(), any(), any(), any());
        verify(adminService, never()).createSessionPassMappingWithoutAutoTerminate(any());
        verify(consultantClientMappingRepository, never()).save(any());
    }

    private void stubApprovedShopPaymentPresent() {
        Payment approved = Payment.builder()
                .paymentId("PAY-approved-1")
                .orderId(ORDER_PUBLIC_ID)
                .status(Payment.PaymentStatus.APPROVED)
                .build();
        when(paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        eq(TENANT), eq(ORDER_PUBLIC_ID), eq(Payment.PaymentStatus.APPROVED)))
                .thenReturn(Optional.of(approved));
    }

    private static ShopConsultationFulfillmentContext.ShopConsultationFulfillmentContextBuilder baseContext() {
        return ShopConsultationFulfillmentContext.builder()
                .tenantId(TENANT)
                .orderPublicId(ORDER_PUBLIC_ID)
                .clientUserId(10L)
                .skuCode("SKU-PKG")
                .lineTotalMinor(LINE_TOTAL)
                .mappingId(MAPPING_ID)
                .sessionsToGrant(SESSIONS_TO_GRANT);
    }
}
