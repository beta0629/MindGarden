package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopClientOrderStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.shop.ShopCartLineRequest;
import com.coresolution.consultation.dto.shop.ShopCheckoutRequest;
import com.coresolution.consultation.dto.shop.ShopConsultantMappingOption;
import com.coresolution.consultation.entity.auth.PhoneOtpAttempt;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Payment;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopClientOrder;
import com.coresolution.consultation.entity.ShopClientOrderLine;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionType;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.PaymentRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.repository.ShopClientOrderLineRepository;
import com.coresolution.consultation.repository.ShopClientOrderRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.auth.PhoneOtpAttemptRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.MonthlySubscriptionDeferredStartService;
import com.coresolution.consultation.service.ClientShopCheckoutService;
import com.coresolution.consultation.service.ClientShopConsultantMappingService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.portone.PortOneV2PaymentCancelService;
import com.coresolution.consultation.service.portone.PortOneV2PaymentVerifyService;
import com.coresolution.consultation.util.PhoneHashUtils;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.consultation.service.ShopNotificationHelper;
import com.coresolution.consultation.service.ShopOrderFulfillmentService;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.consultation.util.ShopConsultantMappingBindUtil;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

/**
 * 월 정액만 있는 내담자의 온라인 회기권 구매 — 이행·수입·환불이 새 회기권 매핑만 가리키는지 H2로 확인한다.
 *
 * @author CoreSolution
 * @since 2026-12-30
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@ActiveProfiles("test")
@DisplayName("월 정액 연결 온라인 회기권 구매 통합")
class MonthlySubscriptionShopSessionPassPurchaseIntegrationTest {

    private static final long MONTHLY_PAID = 400_000L;
    private static final long PASS_PRICE = 150_000L;
    private static final int PASS_SESSIONS = 10;
    private static final String PASS_CODE = "PACKAGE_020";
    private static final String MONTHLY_CODE = "PACKAGE_010";
    private static final String CLIENT_PHONE = "01012345678";

    @Autowired private ShopOrderFulfillmentService fulfillmentService;
    @Autowired private ClientShopConsultantMappingService mappingOptionService;
    @Autowired private ClientShopCheckoutService checkoutService;
    @Autowired private AdminService adminService;
    @Autowired private PhoneOtpAttemptRepository phoneOtpAttemptRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CommonCodeRepository commonCodeRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private MonthlySubscriptionDeferredStartService deferredStartService;
    @Autowired private ShopCatalogSkuRepository skuRepository;
    @Autowired private ShopClientOrderRepository orderRepository;
    @Autowired private ShopClientOrderLineRepository lineRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private FinancialTransactionRepository financialTransactionRepository;
    @MockBean private SalaryTaxRateLookupService salaryTaxRateLookupService;
    @MockBean private NotificationService notificationService;
    @MockBean private RefundAutoCancelNotificationService refundAutoCancelNotificationService;
    @MockBean private ShopNotificationHelper shopNotificationHelper;
    @MockBean private PortOneV2PaymentVerifyService portOneV2PaymentVerifyService;
    @MockBean private PortOneV2PaymentCancelService portOneV2PaymentCancelService;

    private String tenantId;
    private User consultant;
    private User client;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        when(salaryTaxRateLookupService.getVatRate(anyString())).thenReturn(new BigDecimal("0.10"));
        tenantId = "monthly-shop-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT);
        client = saveUser(UserRole.CLIENT);
        client.setPhone(CLIENT_PHONE);
        client = userRepository.saveAndFlush(client);
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        savePackage(MONTHLY_CODE, "월 정액 상담",
                "{\"sessions\":4,\"price\":400000,\"usageType\":\"MONTHLY_SUBSCRIPTION\","
                        + "\"refundSingleSessionCode\":\"PACKAGE_001\"}");
        savePackage("PACKAGE_001", "단회기", "{\"sessions\":1,\"price\":90000}");
        savePackage(PASS_CODE, "10회기", "{\"sessions\":10,\"price\":150000}");
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("월 정액 연결 회기권 구매는 새 매핑만 이행·기표하고 월 정액은 그대로다")
    void purchaseCreatesSessionPassAndLeavesMonthlyUntouched() {
        ConsultantClientMapping monthly = saveMonthly();
        ShopClientOrder order = seedPaidOrder(monthly.getId());

        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));

        ShopClientOrderLine line = lineOf(order);
        ConsultantClientMapping spawned = mappingRepository.findByTenantIdAndId(
                tenantId, line.getConsultantClientMappingId()).orElseThrow();
        ConsultantClientMapping monthlyAfter = reload(monthly);

        assertThat(spawned.getId()).isNotEqualTo(monthly.getId());
        assertThat(spawned.isMonthlySubscription()).isFalse();
        assertThat(spawned.getRemainingSessions()).isEqualTo(PASS_SESSIONS);
        assertThat(line.getConsultantClientMappingId()).isEqualTo(spawned.getId());
        assertMonthlyUnchanged(monthlyAfter);
        List<FinancialTransaction> tenantIncomes = tenantIncomes();
        assertThat(tenantIncomes).hasSize(1);
        List<FinancialTransaction> incomes = incomesOf(order);
        assertThat(incomes).hasSize(1);
        assertThat(incomes.get(0).getRelatedEntityId()).isEqualTo(order.getId());
        assertThat(incomes.get(0).getAmount().longValue()).isEqualTo(PASS_PRICE);
        assertThat(tenantIncomes).noneMatch(tx -> monthly.getId().equals(tx.getRelatedEntityId())
                && (FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING
                                .equals(tx.getRelatedEntityType())
                        || FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_ADDITIONAL
                                .equals(tx.getRelatedEntityType())));
    }

    @Test
    @DisplayName("월 정액과 ACTIVE 회기권이 있으면 주문 라인을 월 정액 id로 심어도 기존 회기권에만 가산한다")
    void fulfillmentWithExistingPassBindsLineAndAddsSessionsOnlyThere() {
        ConsultantClientMapping pass = saveSessionPass(MappingStatus.ACTIVE, 8);
        ConsultantClientMapping monthly = saveMonthly();
        ShopClientOrder order = seedPaidOrder(monthly.getId());

        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));

        ShopClientOrderLine line = lineOf(order);
        ConsultantClientMapping passAfter = reload(pass);
        assertThat(line.getConsultantClientMappingId()).isEqualTo(pass.getId());
        assertThat(passAfter.getRemainingSessions()).isEqualTo(18);
        assertThat(passAfter.getTotalSessions()).isEqualTo(18);
        assertMonthlyUnchanged(reload(monthly));
        assertThat(mappingRepository.findByTenantId(tenantId)).hasSize(2);

        fulfillmentService.reversePaidOrderFulfillment(tenantId, reloadOrder(order));

        ConsultantClientMapping passRefunded = reload(pass);
        assertThat(passRefunded.getRemainingSessions()).isEqualTo(8);
        assertMonthlyUnchanged(reload(monthly));
        assertThat(reload(monthly).getRemainingSessions()).isEqualTo(4);
    }

    @Test
    @DisplayName("같은 이행을 다시 해도 매핑 수와 수입 건수는 늘지 않는다")
    void retryFulfillmentIsIdempotent() {
        ConsultantClientMapping monthly = saveMonthly();
        ShopClientOrder order = seedPaidOrder(monthly.getId());
        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));
        int mappingCount = mappingRepository.findByTenantId(tenantId).size();
        int incomeCount = incomesOf(order).size();

        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));

        assertThat(mappingRepository.findByTenantId(tenantId)).hasSize(mappingCount);
        assertThat(incomesOf(order)).hasSize(incomeCount);
        assertMonthlyUnchanged(reload(monthly));
    }

    @Test
    @DisplayName("그 주문 환불은 새 회기권만 회수하고 월 정액은 그대로다")
    void refundReversesOnlySpawnedSessionPass() {
        ConsultantClientMapping monthly = saveMonthly();
        ShopClientOrder order = seedPaidOrder(monthly.getId());
        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));
        Long spawnedId = lineOf(order).getConsultantClientMappingId();

        fulfillmentService.reversePaidOrderFulfillment(tenantId, reloadOrder(order));

        ConsultantClientMapping spawned = mappingRepository.findByTenantIdAndId(tenantId, spawnedId).orElseThrow();
        assertThat(spawned.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(spawned.getRemainingSessions()).isZero();
        assertMonthlyUnchanged(reload(monthly));
        assertThat(reload(monthly).getPaymentStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    @DisplayName("온라인 회기권 환불로 잔여가 0이 되면 대기 월 정액이 다음 날 시작한다")
    void shopRefundConfirmsDeferredMonthlyStart() {
        ConsultantClientMapping monthly = saveMonthly();
        ShopClientOrder order = seedPaidOrder(monthly.getId());
        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));
        monthly.setUsagePeriodStart(null);
        monthly.setUsagePeriodEnd(null);
        monthly.setConsultationWeekday(2);
        mappingRepository.saveAndFlush(monthly);
        deferredStartService.useClock(Clock.fixed(
                LocalDate.of(2099, 3, 10).atTime(23, 59).atZone(ReservationSmsBusinessHours.ZONE_SEOUL).toInstant(),
                ReservationSmsBusinessHours.ZONE_SEOUL));
        try {
            fulfillmentService.reversePaidOrderFulfillment(tenantId, reloadOrder(order));
        } finally {
            deferredStartService.useClock(Clock.system(ReservationSmsBusinessHours.ZONE_SEOUL));
        }

        ConsultantClientMapping confirmed = reload(monthly);
        assertThat(confirmed.getUsagePeriodStart()).isEqualTo(LocalDate.of(2099, 3, 11));
        assertThat(confirmed.getUsagePeriodEnd()).isEqualTo(LocalDate.of(2099, 4, 10));
        assertThat(confirmed.getConsultationWeekday()).isEqualTo(2);
        assertThat(confirmed.getPaymentStatus()).isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    @DisplayName("월 정액 id가 더 커도 회기권 SKU 체크아웃 후보는 기존 회기권을 고른다")
    void checkoutPrefersExistingSessionPassOverNewerMonthly() {
        ConsultantClientMapping pass = saveSessionPass(MappingStatus.ACTIVE, 8);
        ConsultantClientMapping monthly = saveMonthly();
        assertThat(monthly.getId()).isGreaterThan(pass.getId());

        List<ConsultantClientMapping> eligible = mappingOptionService.listActiveMappings(tenantId, client.getId());
        ConsultantClientMapping best = ShopConsultantMappingBindUtil.resolveBestMappingForConsultant(
                eligible, List.of());
        List<ShopConsultantMappingOption> options =
                mappingOptionService.listActiveMappingOptions(tenantId, client.getId());

        assertThat(best.getId()).isEqualTo(pass.getId());
        assertThat(options).anyMatch(row -> pass.getId().equals(row.getMappingId())
                && ConsultationPackageUsageType.SESSION_PASS.name().equals(row.getUsageType()));
        assertThat(options).anyMatch(row -> monthly.getId().equals(row.getMappingId())
                && ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION.name().equals(row.getUsageType()));
    }

    @Test
    @DisplayName("spawn 전에 있던 SUSPENDED·INACTIVE·DEPOSIT_PENDING 회기권은 상태와 회기가 그대로다")
    void spawnDoesNotTerminateOtherSessionPasses() {
        ConsultantClientMapping monthly = saveMonthly();
        ConsultantClientMapping suspended = saveSessionPass(MappingStatus.SUSPENDED, 3);
        ConsultantClientMapping inactive = saveSessionPass(MappingStatus.INACTIVE, 2);
        ConsultantClientMapping depositPending = saveSessionPass(MappingStatus.DEPOSIT_PENDING, 4);
        ShopClientOrder order = seedPaidOrder(monthly.getId());

        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));

        assertThat(reload(suspended).getStatus()).isEqualTo(MappingStatus.SUSPENDED);
        assertThat(reload(suspended).getRemainingSessions()).isEqualTo(3);
        assertThat(reload(inactive).getStatus()).isEqualTo(MappingStatus.INACTIVE);
        assertThat(reload(inactive).getRemainingSessions()).isEqualTo(2);
        assertThat(reload(depositPending).getStatus()).isEqualTo(MappingStatus.DEPOSIT_PENDING);
        assertThat(reload(depositPending).getRemainingSessions()).isEqualTo(4);
        assertMonthlyUnchanged(reload(monthly));
    }

    @Test
    @DisplayName("월 정액만 있는 내담자의 회기권 buy-now checkout 은 매핑을 만들지 않고 상담사만 보관한다")
    void checkoutBuyNowWithMonthlyOnlyBindsSpawnedSessionPass() {
        ConsultantClientMapping monthly = saveMonthly();
        seedVerifiedPhoneWithoutSendingOtp();
        ShopCatalogSku sku = seedCheckoutSku();

        checkoutService.checkout(
                tenantId,
                client.getId(),
                ShopCheckoutRequest.builder()
                        .idempotencyKey("idem-monthly-buy-now")
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(monthly.getId())
                        .lines(List.of(ShopCartLineRequest.builder()
                                .skuCode(sku.getSkuCode())
                                .quantity(1)
                                .build()))
                        .build());

        ShopClientOrder order = orderRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()))
                .findFirst()
                .orElseThrow();
        ShopClientOrderLine line = lineOf(order);
        assertThat(line.getConsultantClientMappingId()).isNull();
        assertThat(line.getConsultantUserId()).isEqualTo(consultant.getId());
        long mappingCount = mappingRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()) && !Boolean.TRUE.equals(row.getIsDeleted()))
                .count();
        assertThat(mappingCount).isEqualTo(1);
        assertMonthlyUnchanged(reload(monthly));
    }

    @Test
    @DisplayName("체크아웃 이탈 시 매핑은 월 정액 1건만 남고 입금 확인 수입은 1회다")
    void checkoutAbandonThenMonthlyDepositConfirmPostsIncomeOnce() {
        ConsultantClientMapping monthly = savePendingMonthly();
        seedVerifiedPhoneWithoutSendingOtp();
        ShopCatalogSku sku = seedCheckoutSku();

        checkoutService.checkout(
                tenantId,
                client.getId(),
                ShopCheckoutRequest.builder()
                        .idempotencyKey("idem-abandon-checkout")
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(monthly.getId())
                        .lines(List.of(ShopCartLineRequest.builder()
                                .skuCode(sku.getSkuCode())
                                .quantity(1)
                                .build()))
                        .build());

        ShopClientOrderLine line = lineOf(orderRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()))
                .findFirst()
                .orElseThrow());
        assertThat(line.getConsultantClientMappingId()).isNull();
        assertThat(line.getConsultantUserId()).isEqualTo(consultant.getId());
        long mappingCount = mappingRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()) && !Boolean.TRUE.equals(row.getIsDeleted()))
                .count();
        assertThat(mappingCount).isEqualTo(1);

        monthly.setPaymentStatus(PaymentStatus.CONFIRMED);
        mappingRepository.saveAndFlush(monthly);
        adminService.confirmDeposit(monthly.getId(), "IT-DEPOSIT");
        adminService.approveMapping(monthly.getId(), "it-admin");

        ConsultantClientMapping monthlyAfter = reload(monthly);
        assertThat(monthlyAfter.getPaymentStatus()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(monthlyAfter.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        List<FinancialTransaction> mappingIncomes = financialTransactionRepository.findAll().stream()
                .filter(tx -> tenantId.equals(tx.getTenantId()))
                .filter(tx -> tx.getTransactionType() == TransactionType.INCOME)
                .filter(tx -> monthly.getId().equals(tx.getRelatedEntityId()))
                .toList();
        assertThat(mappingIncomes).hasSize(1);
        assertThat(mappingIncomes.get(0).getAmount().longValue()).isEqualTo(MONTHLY_PAID);
    }

    @Test
    @DisplayName("이행 실패 주문 환불은 매핑 회수 없이 주문만 처리하고 월 정액은 그대로다")
    void failedFulfillmentRefundDoesNotTouchMonthly() {
        ConsultantClientMapping monthly = saveMonthly();
        seedVerifiedPhoneWithoutSendingOtp();
        ShopCatalogSku sku = seedCheckoutSku();
        checkoutService.checkout(
                tenantId,
                client.getId(),
                ShopCheckoutRequest.builder()
                        .idempotencyKey("idem-fail-fulfill-refund")
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(monthly.getId())
                        .lines(List.of(ShopCartLineRequest.builder()
                                .skuCode(sku.getSkuCode())
                                .quantity(1)
                                .build()))
                        .build());
        ShopClientOrder order = orderRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()))
                .findFirst()
                .orElseThrow();
        assertThat(lineOf(order).getConsultantClientMappingId()).isNull();
        order.setStatus(ShopClientOrderStatus.PAID);
        orderRepository.saveAndFlush(order);

        try {
            fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));
        } catch (RuntimeException ignored) {
            // 승인 Payment 없음 — 이행 실패
        }

        fulfillmentService.reversePaidOrderFulfillment(tenantId, reloadOrder(order));

        long mappingCount = mappingRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()) && !Boolean.TRUE.equals(row.getIsDeleted()))
                .count();
        assertThat(mappingCount).isEqualTo(1);
        assertMonthlyUnchanged(reload(monthly));
    }

    @Test
    @DisplayName("체크아웃→PAID→이행(수량2)→수입 1회→환불 — 회기 20·월 정액 불변")
    void checkoutPaidFulfillQuantityTwoThenRefund() {
        ConsultantClientMapping monthly = saveMonthly();
        seedVerifiedPhoneWithoutSendingOtp();
        ShopCatalogSku sku = seedCheckoutSku();
        long lineTotal = PASS_PRICE * 2;

        checkoutService.checkout(
                tenantId,
                client.getId(),
                ShopCheckoutRequest.builder()
                        .idempotencyKey("idem-qty2-fulfill")
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(monthly.getId())
                        .lines(List.of(ShopCartLineRequest.builder()
                                .skuCode(sku.getSkuCode())
                                .quantity(2)
                                .build()))
                        .build());
        ShopClientOrder order = orderRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()))
                .findFirst()
                .orElseThrow();
        assertThat(lineOf(order).getConsultantClientMappingId()).isNull();
        assertThat(lineOf(order).getConsultantUserId()).isEqualTo(consultant.getId());

        order.setStatus(ShopClientOrderStatus.PAID);
        order.setSubtotalMinor(lineTotal);
        order.setCashDueMinor(lineTotal);
        orderRepository.saveAndFlush(order);
        ShopClientOrderLine line = lineOf(order);
        line.setQuantity(2);
        line.setLineTotalMinor(lineTotal);
        lineRepository.saveAndFlush(line);

        Payment payment = Payment.builder()
                .paymentId("pay-qty2-" + order.getPublicId())
                .orderId(order.getPublicId())
                .amount(BigDecimal.valueOf(lineTotal))
                .status(Payment.PaymentStatus.APPROVED)
                .method(Payment.PaymentMethod.CARD)
                .provider(Payment.PaymentProvider.IAMPORT)
                .payerId(client.getId())
                .build();
        payment.setTenantId(tenantId);
        payment.setApprovedAt(LocalDateTime.now().minusMinutes(1));
        paymentRepository.saveAndFlush(payment);

        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(order));

        ShopClientOrderLine after = lineOf(reloadOrder(order));
        assertThat(after.getConsultantClientMappingId()).isNotNull();
        ConsultantClientMapping pass = mappingRepository
                .findByTenantIdAndId(tenantId, after.getConsultantClientMappingId())
                .orElseThrow();
        assertThat(pass.isMonthlySubscription()).isFalse();
        assertThat(pass.getRemainingSessions()).isEqualTo(PASS_SESSIONS * 2);
        assertThat(incomesOf(order)).hasSize(1);
        assertMonthlyUnchanged(reload(monthly));

        fulfillmentService.reversePaidOrderFulfillment(tenantId, reloadOrder(order));
        assertMonthlyUnchanged(reload(monthly));
    }

    @Test
    @DisplayName("10회권 체크아웃 이탈 후 1회권 구매 시 1회만 부여된다")
    void abandonTenSessionCheckoutThenBuyOneSessionOnly() {
        ConsultantClientMapping monthly = saveMonthly();
        seedVerifiedPhoneWithoutSendingOtp();
        ShopCatalogSku tenSku = seedCheckoutSku();
        checkoutService.checkout(
                tenantId,
                client.getId(),
                ShopCheckoutRequest.builder()
                        .idempotencyKey("idem-abandon-ten")
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(monthly.getId())
                        .lines(List.of(ShopCartLineRequest.builder()
                                .skuCode(tenSku.getSkuCode())
                                .quantity(1)
                                .build()))
                        .build());
        assertThat(mappingRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()) && !Boolean.TRUE.equals(row.getIsDeleted()))
                .count()).isEqualTo(1);

        savePackage("PACKAGE_ONE_SESSION", "1회기",
                "{\"sessions\":1,\"price\":50000,\"usageType\":\"SESSION_PASS\"}");
        ShopCatalogSku oneSku = ShopCatalogSku.builder()
                .skuCode("sku-one-" + UUID.randomUUID().toString().substring(0, 8))
                .title("1회기")
                .unitPriceMinor(PASS_PRICE / 10)
                .catalogCategory(ShopCatalogCategory.CONSULTATION)
                .sessionCount(1)
                .sourcePackageCode("PACKAGE_ONE_SESSION")
                .consultantId(consultant.getId())
                .catalogVisible(true)
                .active(true)
                .build();
        oneSku.setTenantId(tenantId);
        oneSku.setIsDeleted(false);
        oneSku = skuRepository.saveAndFlush(oneSku);

        checkoutService.checkout(
                tenantId,
                client.getId(),
                ShopCheckoutRequest.builder()
                        .idempotencyKey("idem-buy-one")
                        .pointsToRedeemMinor(0L)
                        .consultantClientMappingId(monthly.getId())
                        .lines(List.of(ShopCartLineRequest.builder()
                                .skuCode(oneSku.getSkuCode())
                                .quantity(1)
                                .build()))
                        .build());
        ShopClientOrder oneOrder = orderRepository.findAll().stream()
                .filter(row -> tenantId.equals(row.getTenantId()))
                .filter(row -> "idem-buy-one".equals(row.getCheckoutIdempotencyKey()))
                .findFirst()
                .orElseThrow();
        oneOrder.setStatus(ShopClientOrderStatus.PAID);
        oneOrder.setCashDueMinor(PASS_PRICE / 10);
        orderRepository.saveAndFlush(oneOrder);
        Payment payment = Payment.builder()
                .paymentId("pay-one-" + oneOrder.getPublicId())
                .orderId(oneOrder.getPublicId())
                .amount(BigDecimal.valueOf(PASS_PRICE / 10))
                .status(Payment.PaymentStatus.APPROVED)
                .method(Payment.PaymentMethod.CARD)
                .provider(Payment.PaymentProvider.IAMPORT)
                .payerId(client.getId())
                .build();
        payment.setTenantId(tenantId);
        payment.setApprovedAt(LocalDateTime.now().minusMinutes(1));
        paymentRepository.saveAndFlush(payment);

        fulfillmentService.fulfillPaidOrder(tenantId, reloadOrder(oneOrder));

        ShopClientOrderLine after = lineOf(reloadOrder(oneOrder));
        ConsultantClientMapping pass = mappingRepository
                .findByTenantIdAndId(tenantId, after.getConsultantClientMappingId())
                .orElseThrow();
        assertThat(pass.getRemainingSessions()).isEqualTo(1);
        assertThat(pass.getTotalSessions()).isEqualTo(1);
        assertMonthlyUnchanged(reload(monthly));
    }

    @Test
    @DisplayName("spawn 경로는 ACTIVE 회기권이 있어도 합산 메모 없이 별도 배정한다")
    void spawnPathDoesNotMergeIntoExistingActiveSessionPass() {
        ConsultantClientMapping monthly = saveMonthly();
        ConsultantClientMapping pass = saveSessionPass(MappingStatus.ACTIVE, 8);
        ConsultantClientMappingCreateRequest request = ConsultantClientMappingCreateRequest.builder()
                .consultantId(consultant.getId())
                .clientId(client.getId())
                .status(MappingStatus.PENDING_PAYMENT.name())
                .paymentStatus(PaymentStatus.PENDING.name())
                .totalSessions(PASS_SESSIONS)
                .remainingSessions(0)
                .packageName("10회기")
                .packageCode(PASS_CODE)
                .packagePrice(PASS_PRICE)
                .paymentAmount(PASS_PRICE)
                .notes("월 정액 상담사 연결 후 온라인 회기권 구매 — monthlyMappingId=" + monthly.getId())
                .build();

        ConsultantClientMapping spawned = adminService.createSessionPassMappingWithoutAutoTerminate(request);

        assertThat(spawned.getId()).isNotEqualTo(pass.getId());
        assertThat(spawned.getNotes() == null
                || !spawned.getNotes().contains(AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_MARKER))
                .isTrue();
        assertThat(reload(pass).getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(reload(pass).getRemainingSessions()).isEqualTo(8);
        assertMonthlyUnchanged(reload(monthly));
    }

    private void assertMonthlyUnchanged(ConsultantClientMapping monthly) {
        assertThat(monthly.getPackageName()).isEqualTo("월 정액 상담");
        assertThat(monthly.getPackagePrice()).isEqualTo(MONTHLY_PAID);
        assertThat(monthly.getPaymentAmount()).isEqualTo(MONTHLY_PAID);
        assertThat(monthly.getPaymentMethod()).isEqualTo("CARD");
        assertThat(monthly.getTotalSessions()).isEqualTo(4);
        assertThat(monthly.getRemainingSessions()).isEqualTo(4);
        assertThat(monthly.getUsedSessions()).isZero();
        assertThat(monthly.getStatus()).isEqualTo(MappingStatus.ACTIVE);
    }

    private List<FinancialTransaction> tenantIncomes() {
        return financialTransactionRepository.findAll().stream()
                .filter(tx -> tenantId.equals(tx.getTenantId()))
                .filter(tx -> tx.getTransactionType() == TransactionType.INCOME)
                .toList();
    }

    private List<FinancialTransaction> incomesOf(ShopClientOrder order) {
        Long orderId = order.getId();
        return financialTransactionRepository.findAll().stream()
                .filter(tx -> tenantId.equals(tx.getTenantId()))
                .filter(tx -> tx.getTransactionType() == TransactionType.INCOME)
                .filter(tx -> orderId.equals(tx.getRelatedEntityId())
                        && FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION
                                .equals(tx.getRelatedEntityType()))
                .toList();
    }

    private void seedVerifiedPhoneWithoutSendingOtp() {
        LocalDateTime now = LocalDateTime.now();
        PhoneOtpAttempt row = PhoneOtpAttempt.builder()
                .tenantId(tenantId)
                .provider(PhoneOtpAttempt.PROVIDER_PROFILE)
                .providerUserId(String.valueOf(client.getId()))
                .phoneHash(PhoneHashUtils.sha256Hex(CLIENT_PHONE))
                .codeHash("fixture-not-an-otp")
                .attempts(1)
                .dailyCount(1)
                .status(PhoneOtpAttempt.STATUS_VERIFIED)
                .createdAt(now)
                .expiresAt(now.plusMinutes(10))
                .verifiedAt(now)
                .build();
        phoneOtpAttemptRepository.saveAndFlush(row);
    }

    private ShopCatalogSku seedCheckoutSku() {
        ShopCatalogSku sku = ShopCatalogSku.builder()
                .skuCode("sku-buy-now-" + UUID.randomUUID().toString().substring(0, 8))
                .title("10회기")
                .unitPriceMinor(PASS_PRICE)
                .catalogCategory(ShopCatalogCategory.CONSULTATION)
                .sessionCount(PASS_SESSIONS)
                .sourcePackageCode(PASS_CODE)
                .consultantId(consultant.getId())
                .catalogVisible(true)
                .active(true)
                .build();
        sku.setTenantId(tenantId);
        sku.setIsDeleted(false);
        return skuRepository.saveAndFlush(sku);
    }

    private ShopClientOrder seedPaidOrder(Long monthlyMappingId) {
        String publicId = UUID.randomUUID().toString();
        ShopCatalogSku sku = ShopCatalogSku.builder()
                .skuCode("sku-" + publicId.substring(0, 8))
                .title("10회기")
                .unitPriceMinor(PASS_PRICE)
                .catalogCategory(ShopCatalogCategory.CONSULTATION)
                .sessionCount(PASS_SESSIONS)
                .sourcePackageCode(PASS_CODE)
                .build();
        sku.setTenantId(tenantId);
        skuRepository.saveAndFlush(sku);

        ShopClientOrder order = ShopClientOrder.builder()
                .publicId(publicId)
                .clientId(client.getId())
                .status(ShopClientOrderStatus.PAID)
                .subtotalMinor(PASS_PRICE)
                .cashDueMinor(PASS_PRICE)
                .checkoutIdempotencyKey("idem-" + publicId)
                .build();
        order.setTenantId(tenantId);
        orderRepository.saveAndFlush(order);

        ShopClientOrderLine line = ShopClientOrderLine.builder()
                .clientOrder(order)
                .lineNo(1)
                .sku(sku)
                .skuCodeSnapshot(sku.getSkuCode())
                .titleSnapshot(sku.getTitle())
                .unitPriceMinor(PASS_PRICE)
                .sessionCountSnapshot(PASS_SESSIONS)
                .quantity(1)
                .lineTotalMinor(PASS_PRICE)
                .consultantClientMappingId(monthlyMappingId)
                .build();
        line.setTenantId(tenantId);
        lineRepository.saveAndFlush(line);

        Payment payment = Payment.builder()
                .paymentId("pay-" + publicId)
                .orderId(publicId)
                .amount(BigDecimal.valueOf(PASS_PRICE))
                .status(Payment.PaymentStatus.APPROVED)
                .method(Payment.PaymentMethod.CARD)
                .provider(Payment.PaymentProvider.IAMPORT)
                .payerId(client.getId())
                .build();
        payment.setTenantId(tenantId);
        payment.setApprovedAt(LocalDateTime.now().minusMinutes(1));
        paymentRepository.saveAndFlush(payment);
        return order;
    }

    private ShopClientOrder reloadOrder(ShopClientOrder order) {
        return orderRepository.findByTenantIdAndPublicId(tenantId, order.getPublicId()).orElseThrow();
    }

    private ShopClientOrderLine lineOf(ShopClientOrder order) {
        return lineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId()).get(0);
    }

    private ConsultantClientMapping saveMonthly() {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentTiming(PaymentTimingConstants.ADVANCE);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(today.minusDays(5));
        mapping.setUsagePeriodEnd(today.plusDays(20));
        mapping.setTotalSessions(4);
        mapping.setUsedSessions(0);
        mapping.setRemainingSessions(4);
        mapping.setPackageName("월 정액 상담");
        mapping.setPackagePrice(MONTHLY_PAID);
        mapping.setPaymentAmount(MONTHLY_PAID);
        mapping.setDepositConfirmed(true);
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private ConsultantClientMapping savePendingMonthly() {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(MappingStatus.PENDING_PAYMENT);
        mapping.setPaymentStatus(PaymentStatus.PENDING);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentTiming(PaymentTimingConstants.ADVANCE);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(today.minusDays(5));
        mapping.setUsagePeriodEnd(today.plusDays(20));
        mapping.setTotalSessions(4);
        mapping.setUsedSessions(0);
        mapping.setRemainingSessions(0);
        mapping.setPackageName("월 정액 상담");
        mapping.setPackagePrice(MONTHLY_PAID);
        mapping.setPaymentAmount(MONTHLY_PAID);
        mapping.setDepositConfirmed(false);
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private ConsultantClientMapping saveSessionPass(MappingStatus status, int remaining) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(status);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentTiming(PaymentTimingConstants.ADVANCE);
        mapping.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        mapping.setTotalSessions(remaining);
        mapping.setUsedSessions(0);
        mapping.setRemainingSessions(remaining);
        mapping.setPackageName("기존 회기권");
        mapping.setPackagePrice(PASS_PRICE);
        mapping.setPaymentAmount(PASS_PRICE);
        mapping.setIsDeleted(false);
        return mappingRepository.saveAndFlush(mapping);
    }

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private void savePackage(String code, String name, String extraData) {
        CommonCode row = CommonCode.builder()
                .codeGroup(ConsultationPackageCodeConstants.CODE_GROUP)
                .codeValue(code)
                .codeLabel(name)
                .koreanName(name)
                .isActive(true)
                .sortOrder(1)
                .extraData(extraData)
                .build();
        row.setTenantId(tenantId);
        row.setIsDeleted(false);
        row.setCreatedAt(LocalDateTime.now());
        commonCodeRepository.saveAndFlush(row);
    }

    private User saveUser(UserRole role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setTenantId(tenantId);
        user.setUserId("monthly-shop-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("monthly-shop-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(role.name());
        user.setRole(role);
        user.setIsDeleted(false);
        return userRepository.saveAndFlush(user);
    }
}
