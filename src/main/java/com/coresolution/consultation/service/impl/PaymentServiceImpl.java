package com.coresolution.consultation.service.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.PaymentConstants;
import com.coresolution.consultation.constant.PaymentNotificationCopy;
import com.coresolution.consultation.constant.ShopClientOrderStatus;
import com.coresolution.consultation.constant.ShopLatePaymentConstants;
import com.coresolution.consultation.dto.PaymentRequest;
import com.coresolution.consultation.dto.PaymentResponse;
import com.coresolution.consultation.entity.Payment;
import com.coresolution.consultation.entity.ShopClientOrder;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.ShopDuplicatePaymentException;
import com.coresolution.consultation.exception.ShopOrderClosedForPaymentException;
import com.coresolution.consultation.exception.ShopPaymentNotApprovableException;
import com.coresolution.consultation.service.ShopLatePaymentOutcome;
import com.coresolution.consultation.service.ShopOrderPaymentState;
import com.coresolution.consultation.service.ShopLatePaymentRefundService;
import com.coresolution.consultation.repository.PaymentRepository;
import com.coresolution.consultation.repository.ShopClientOrderRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultationMessageService;
import com.coresolution.consultation.service.MobilePushDispatchService;
import com.coresolution.consultation.service.ConsultantTitleResolver;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.erp.financial.FinancialTransactionService;
import com.coresolution.consultation.service.ClientShopCheckoutService;
import com.coresolution.consultation.service.PaymentService;
import com.coresolution.consultation.service.ReserveFundService;
import com.coresolution.consultation.service.StatisticsService;
import com.coresolution.consultation.constant.ClientEventSource;
import com.coresolution.consultation.service.portone.PortOneShopPaidMatch;
import com.coresolution.consultation.service.portone.PortOneV2PaymentVerifyService;
import com.coresolution.consultation.service.portone.PortOneVerifyUnknownRetryTracker;
import com.coresolution.consultation.service.shop.ShopPaymentApprovalPolicy;
import com.coresolution.consultation.service.support.ClientEventWriteSupport;
import com.coresolution.consultation.util.ConsultationMessageTypeCodes;
import com.coresolution.consultation.util.OutsideTransactionScope;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.impl.BaseTenantEntityServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.extern.slf4j.Slf4j;
import java.util.Optional;

 /**
 * 결제 서비스 구현체
 /**
 * BaseTenantEntityServiceImpl을 상속하여 테넌트 필터링 및 접근 제어 지원
 /**
 * 
 /**
 * @author CoreSolution
 /**
 * @version 2.0.0
 /**
 * @since 2025-01-05
 */
@Slf4j
@Service
@Transactional
public class PaymentServiceImpl extends BaseTenantEntityServiceImpl<Payment, Long> 
        implements PaymentService {
    
    private final PaymentRepository paymentRepository;
    private final FinancialTransactionService financialTransactionService;
    private final ReserveFundService reserveFundService;
    private final AdminService adminService;
    private final StatisticsService statisticsService;
    private final ConsultationMessageService consultationMessageService;
    private final CommonCodeService commonCodeService;
    private final MobilePushDispatchService mobilePushDispatchService;
    private final ClientShopCheckoutService clientShopCheckoutService;
    private final ShopClientOrderRepository shopClientOrderRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final PortOneV2PaymentVerifyService portOneV2PaymentVerifyService;
    private final PortOneVerifyUnknownRetryTracker portOneVerifyUnknownRetryTracker;
    private final ShopLatePaymentRefundService shopLatePaymentRefundService;
    /** PortOne 조회를 트랜잭션 밖에서 끝낸 뒤 상태 변경만 담는 짧은 트랜잭션 */
    private final TransactionTemplate shortTx;

    /**
     * 내담자 타임라인({@code client_event}) 실시간 기록.
     * 생성자 DI 호환 유지용 필드 주입. 단위 테스트에서 빈이 없으면 skip.
     */
    @Autowired(required = false)
    private ClientEventWriteSupport clientEventWriteSupport;

    /**
     * 상담사 직함 라벨 — SMS slash 표시용. 생성자 DI 호환 유지용 필드 주입.
     */
    @Autowired(required = false)
    private ConsultantTitleResolver consultantTitleResolver;
    
    public PaymentServiceImpl(
            PaymentRepository paymentRepository,
            TenantAccessControlService accessControlService,
            FinancialTransactionService financialTransactionService,
            ReserveFundService reserveFundService,
            AdminService adminService,
            StatisticsService statisticsService,
            ConsultationMessageService consultationMessageService,
            CommonCodeService commonCodeService,
            MobilePushDispatchService mobilePushDispatchService,
            ShopClientOrderRepository shopClientOrderRepository,
            NotificationService notificationService,
            UserRepository userRepository,
            PortOneV2PaymentVerifyService portOneV2PaymentVerifyService,
            PortOneVerifyUnknownRetryTracker portOneVerifyUnknownRetryTracker,
            @Lazy ClientShopCheckoutService clientShopCheckoutService,
            @Lazy ShopLatePaymentRefundService shopLatePaymentRefundService,
            PlatformTransactionManager transactionManager) {
        super(paymentRepository, accessControlService);
        this.paymentRepository = paymentRepository;
        this.financialTransactionService = financialTransactionService;
        this.reserveFundService = reserveFundService;
        this.adminService = adminService;
        this.statisticsService = statisticsService;
        this.consultationMessageService = consultationMessageService;
        this.commonCodeService = commonCodeService;
        this.mobilePushDispatchService = mobilePushDispatchService;
        this.shopClientOrderRepository = shopClientOrderRepository;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
        this.portOneV2PaymentVerifyService = portOneV2PaymentVerifyService;
        this.portOneVerifyUnknownRetryTracker = portOneVerifyUnknownRetryTracker;
        this.clientShopCheckoutService = clientShopCheckoutService;
        this.shopLatePaymentRefundService = shopLatePaymentRefundService;
        this.shortTx = new TransactionTemplate(transactionManager);
    }
    
    
    @Override
    protected Optional<Payment> findEntityById(Long id) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return paymentRepository.findByTenantIdAndId(tenantId, id);
    }
    
    @Override
    protected List<Payment> findEntitiesByTenantAndBranch(String tenantId, Long branchId) {
        // 표준화 2025-12-06: deprecated 메서드 대체 - branchId는 더 이상 사용하지 않음
        return paymentRepository.findAllByTenantId(tenantId);
    }
    
    @Override
    public PaymentResponse createPayment(PaymentRequest request) {
        log.info("결제 생성 요청: {}", request);
        
        validatePaymentAmount(request.getAmount());
        
        if (paymentRepository.existsByOrderIdAndStatusAndIsDeletedFalse(
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                request.getOrderId(), Payment.PaymentStatus.APPROVED)) {
            throw new RuntimeException("이미 승인된 주문입니다.");
        }
        
        String tenantId = TenantContextHolder.getRequiredTenantId();
        
        Payment payment = Payment.builder()
                .paymentId(generatePaymentId())
                .orderId(request.getOrderId())
                .amount(request.getAmount())
                .requestedAmount(request.getAmount())
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                .status(Payment.PaymentStatus.PENDING)
                .method(Payment.PaymentMethod.valueOf(request.getMethod()))
                .provider(Payment.PaymentProvider.valueOf(request.getProvider()))
                .payerId(request.getPayerId())
                .recipientId(request.getRecipientId())
                .branchId(request.getBranchId())
                .description(request.getDescription())
                .expiresAt(LocalDateTime.now().plusMinutes(request.getTimeoutMinutes()))
                .build();
        
        payment = create(tenantId, payment);
        log.info("결제 생성 완료: ID={}, PaymentID={}", payment.getId(), payment.getPaymentId());
        
        String paymentUrl = createExternalPayment(payment);
        
        return buildPaymentResponse(payment, paymentUrl);
    }
    
    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPayment(String paymentId) {
        log.info("결제 조회: {}", paymentId);
        
        // 표준화 2025-12-06: deprecated 메서드 대체
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Payment payment = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                .orElseThrow(() -> new RuntimeException("결제를 찾을 수 없습니다."));
        
        return buildPaymentResponse(payment, null);
    }
    
    @Override
    @Transactional(readOnly = true)
    public Page<PaymentResponse> getPaymentsByPayerId(Long payerId, Pageable pageable) {
        log.info("결제자별 결제 목록 조회: {}", payerId);
        
        Page<Payment> payments = paymentRepository.findByPayerIdAndIsDeletedFalse(payerId, pageable);
        
        return payments.map(payment -> buildPaymentResponse(payment, null));
    }
    
    @Override
    @Transactional(readOnly = true)
    public Page<PaymentResponse> getPaymentsByBranchId(Long branchId, Pageable pageable) {
        log.info("지점별 결제 목록 조회: {}", branchId);
        
        Page<Payment> payments = paymentRepository.findByBranchIdAndIsDeletedFalse(branchId, pageable);
        
        return payments.map(payment -> buildPaymentResponse(payment, null));
    }
    
    @Override
    @Transactional(readOnly = true)
    public Page<PaymentResponse> getAllPayments(Pageable pageable) {
        log.info("전체 결제 목록 조회");
        
        String tenantId = TenantContextHolder.getTenantId();
        Page<Payment> payments = tenantId != null 
            ? paymentRepository.findAllByTenantId(tenantId, pageable)
            : paymentRepository.findAll(pageable);
        
        return payments.map(payment -> buildPaymentResponse(payment, null));
    }
    
    @Override
    public List<Payment> getAllPayments() {
        log.info("전체 결제 목록 조회 (페이지네이션 없음)");
        
        return paymentRepository.findAllActiveByCurrentTenant();
    }
    
    @Override
    public PaymentResponse updatePaymentStatus(String paymentId, Payment.PaymentStatus status) {
        log.info("결제 상태 업데이트: {} -> {}", paymentId, status);
        
        // 표준화 2025-12-06: deprecated 메서드 대체
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Payment payment = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                .orElseThrow(() -> new RuntimeException("결제를 찾을 수 없습니다."));
        
        if (payment.getTenantId() != null) {
            accessControlService.validateTenantAccess(payment.getTenantId());
        }
        
        validateStatusTransition(payment.getStatus(), status);
        rejectApprovalFromClosedStatus(payment, status);

        // fail-closed: IAMPORT shop 결제는 PortOne 취소 증거 없이 CANCELLED/REFUNDED 전환 금지
        if ((status == Payment.PaymentStatus.CANCELLED || status == Payment.PaymentStatus.REFUNDED)
                && isShopOrderPayment(payment)
                && portOneV2PaymentVerifyService.isIamportPayment(payment)) {
            requirePortOneCancelEvidence(tenantId, payment);
        }
        
        payment.setStatus(status);
        
        // 표준화 2025-12-06: tenantId는 이미 192번째 줄에서 선언됨
        if (tenantId != null && payment.getTenantId() != null) {
            payment = update(tenantId, payment);
        } else {
            payment = paymentRepository.save(payment);
        }

        recordClientPaymentStatusEvent(payment, status, null);
        
        switch (status) {
            case APPROVED:
                payment.setApprovedAt(LocalDateTime.now());

                // 쇼핑 주문 PG: ERP/매핑/지점통계/적립 사이드이펙트는 동일 TX를 rollback-only 로 오염시킬 수 있어 스킵.
                // 주문 동기화는 아래 syncShopOrderOnPaymentStatus 에서 fail-closed(재전파)로 처리.
                if (isShopOrderPayment(payment)) {
                    log.debug("쇼핑 주문 PG: ERP/매핑/통계/적립 워크플로 스킵 paymentId={}", paymentId);
                    break;
                }
                
                try {
                    String category = getPaymentCategory(payment);
                    String subcategory = getPaymentSubcategory(payment);
                    // ERP D5/D6: 승인 시 재무 거래 생성(실입금·수수료는 FinancialTransaction·분개에서 처리). PG/VAN 자동 수수료는 연동 예정.
                    financialTransactionService.createPaymentTransaction(payment.getId(), 
                        "결제 완료 - " + payment.getDescription(), category, subcategory);
                    log.info("💚 결제 승인으로 인한 수입 거래 자동 생성: PaymentID={}, 카테고리={}, 금액={}", 
                        paymentId, category, payment.getAmount());
                    
                    if (payment.getPayerId() != null && payment.getRecipientId() != null) {
                        try {
                            ConsultantClientMappingCreateRequest mappingRequest = ConsultantClientMappingCreateRequest.builder()
                                .consultantId(payment.getRecipientId())
                                .clientId(payment.getPayerId())
                                .startDate(java.time.LocalDate.now())
                                .status("ACTIVE")
                                .paymentStatus("COMPLETED")
                                .totalSessions(10) // 기본값, 추후 결제 정보에서 가져올 수 있음
                                .remainingSessions(10) // 기본값, 추후 결제 정보에서 가져올 수 있음
                                .packageName(payment.getDescription() != null ? payment.getDescription() : "결제 완료 패키지")
                                .packagePrice(payment.getAmount() != null ? payment.getAmount().longValue() : 0L)
                                .paymentAmount(payment.getAmount() != null ? payment.getAmount().longValue() : 0L)
                                .paymentMethod(payment.getMethod() != null ? payment.getMethod().name() : null)
                                .paymentReference(payment.getOrderId())
                                .paymentDate(payment.getApprovedAt())
                                .notes("결제 완료로 인한 자동 매핑 생성 - PaymentID: " + payment.getId())
                                .build();
                            
                            adminService.createMapping(mappingRequest);
                            log.info("🔗 결제 완료 후 자동 매핑 생성: 상담사={}, 내담자={}, PaymentID={}", 
                                payment.getRecipientId(), payment.getPayerId(), payment.getId());
                        } catch (Exception e) {
                            log.error("⚠️ 자동 매핑 생성 실패 (결제는 정상 처리됨): PaymentID={}, error={}", 
                                payment.getId(), e.getMessage(), e);
                        }
                    } else {
                        log.debug("자동 매핑 생성 건너뜀: payerId 또는 recipientId가 없음 - PaymentID={}", payment.getId());
                    }
                    
                    try {
                        if (payment.getBranchId() != null) {
                            statisticsService.updateDailyStatistics(LocalDateTime.now().toLocalDate(),
                                    payment.getBranchId().toString());
                            log.info("📊 결제 완료 후 통계 자동 업데이트: PaymentID={}", paymentId);
                        } else {
                            log.debug("통계 업데이트 건너뜀: branchId 없음 PaymentID={}", paymentId);
                        }
                    } catch (Exception e) {
                        log.error("통계 업데이트 실패: {}", e.getMessage(), e);
                    }
                    
                    if (!isShopOrderPayment(payment)) {
                        try {
                            // P0 보안·역할 분리(2026-06-03): 결제 금액이 상담사 인앱 메시지함에 노출되지 않도록
                            // sendSystemThreadMessage 로 결제자(client) 단독 수신 처리.
                            String paymentMessage = String.format(
                                PaymentNotificationCopy.INAPP_BODY_PAYMENT_COMPLETED_FMT,
                                payment.getAmount(),
                                LocalDateTime.now().format(
                                    java.time.format.DateTimeFormatter.ofPattern(
                                        PaymentNotificationCopy.DATE_TIME_PATTERN)),
                                payment.getDescription()
                            );

                            Long clientUserId = payment.getPayerId();
                            Long consultantUserId = payment.getRecipientId();
                            if (clientUserId != null && consultantUserId != null) {
                                consultationMessageService.sendSystemThreadMessage(
                                        consultantUserId,
                                        clientUserId,
                                        clientUserId,
                                        null,
                                        PaymentNotificationCopy.INAPP_TITLE_PAYMENT_COMPLETED,
                                        paymentMessage,
                                        getMessageTypeFromCommonCode("PAYMENT_COMPLETION"),
                                        false,
                                        false);
                            } else {
                                log.warn("결제 완료 인앱 알림 생략: payer/recipient 없음 paymentId={}", paymentId);
                            }

                            log.info("🔔 결제 완료 알림 자동 발송(시스템 발화·내담자 단독): PaymentID={}", paymentId);
                        } catch (Exception e) {
                            log.error("결제 완료 알림 발송 실패: {}", e.getMessage(), e);
                        }

                        try {
                            mobilePushDispatchService.dispatchPaymentCompleted(tenantId, payment);
                        } catch (Exception ex) {
                            log.warn("결제 완료 푸시 실패: {}", ex.getMessage());
                        }

                        try {
                            trySendPaymentCompletedExternalNotification(tenantId, payment);
                        } catch (Exception ex) {
                            log.warn("결제 완료 알림톡/SMS 실패: {}", ex.getMessage());
                        }
                    } else {
                        log.debug("쇼핑 주문 PG: generic payment_completed 알림 스킵 paymentId={}", paymentId);
                    }

                    try {
                        reserveFundService.autoReserveFromIncome(payment.getAmount(), 
                            "결제 수입 - " + payment.getDescription());
                        log.info("💚 수입에서 자동 적립금 생성 완료: PaymentID={}, 금액={}", 
                            paymentId, payment.getAmount());
                    } catch (Exception e) {
                        log.error("자동 적립금 생성 실패: {}", e.getMessage(), e);
                    }
                    
                    log.info("✅ 결제 완료 워크플로우 자동화 완료: PaymentID={}", paymentId);
                    
                } catch (Exception e) {
                    log.error("❌ 결제 완료 워크플로우 자동화 실패: PaymentID={}", paymentId, e);
                }
                break;
            case CANCELLED:
                payment.setCancelledAt(LocalDateTime.now());
                break;
            case REFUNDED:
                payment.setRefundedAt(LocalDateTime.now());
                break;
            case FAILED:
                payment.setFailedAt(LocalDateTime.now());
                if (!isShopOrderPayment(payment)) {
                    try {
                        mobilePushDispatchService.dispatchPaymentFailed(tenantId, payment);
                    } catch (Exception ex) {
                        log.warn("결제 실패 푸시 실패: {}", ex.getMessage());
                    }
                } else {
                    log.debug("쇼핑 주문 PG: generic payment_failed 푸시 스킵 paymentId={}", paymentId);
                }
                break;
            case PENDING:
            case PROCESSING:
            case EXPIRED:
                break;
        }
        
        payment = paymentRepository.save(payment);
        syncShopOrderOnPaymentStatus(payment, status);
        log.info("결제 상태 업데이트 완료: {}", paymentId);
        
        return buildPaymentResponse(payment, null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PaymentResponse approveShopOrderPayment(String paymentId) {
        log.info("쇼핑 주문 결제 승인(shop-safe): {}", paymentId);

        String tenantId = TenantContextHolder.getRequiredTenantId();
        Payment payment = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                .orElseThrow(() -> new RuntimeException("결제를 찾을 수 없습니다."));

        if (payment.getTenantId() != null) {
            accessControlService.validateTenantAccess(payment.getTenantId());
        }

        if (!isShopOrderPayment(payment)) {
            throw new IllegalArgumentException(PaymentConstants.ERROR_NOT_SHOP_ORDER_PAYMENT);
        }

        // 주문 행 잠금 — 사용자 취소·만료와 승인 직렬화. 닫힌 주문은 되살리지 않는다(늦은 결제는 가드가 PG 취소).
        Optional<ShopClientOrder> lockedOrder =
                shopClientOrderRepository.lockByTenantIdAndPublicId(tenantId, payment.getOrderId());
        // 주문 → 결제 순서: 주문을 잠근 뒤 결제 행을 잠그고 최신 커밋 값으로 다시 읽는다
        paymentRepository.refreshWithLock(payment);
        if (lockedOrder.isPresent() && !isApprovableOnLockedOrder(payment, lockedOrder.get())) {
            ShopClientOrderStatus lockedStatus = lockedOrder.get().getStatus();
            if (ShopPaymentApprovalPolicy.isOpenOrder(lockedStatus)) {
                // H9b: 열린 주문이지만 결제 건이 승인 불가 — 호출측이 PG 자동 취소(주문은 열린 채 유지)
                throw new ShopPaymentNotApprovableException(
                        payment.getPaymentId(), payment.getStatus(), payment.getOrderId(), lockedStatus);
            }
            throw new ShopOrderClosedForPaymentException(payment.getOrderId(), lockedStatus);
        }
        if (lockedOrder.isPresent() && isDuplicatePaymentOnPaidOrder(tenantId, payment, lockedOrder.get())) {
            // 이중 결제: 주문은 이미 다른 결제로 PAID — 이 결제는 승인하지 않고 호출측이 PG 자동 취소
            throw new ShopDuplicatePaymentException(payment.getOrderId(), lockedOrder.get().getStatus());
        }

        boolean newlyApproved = payment.getStatus() != Payment.PaymentStatus.APPROVED;
        if (newlyApproved) {
            validateStatusTransition(payment.getStatus(), Payment.PaymentStatus.APPROVED);
            payment.setStatus(Payment.PaymentStatus.APPROVED);
            payment.setApprovedAt(LocalDateTime.now());

            if (tenantId != null && payment.getTenantId() != null) {
                payment = update(tenantId, payment);
            } else {
                payment = paymentRepository.save(payment);
            }
            payment = paymentRepository.save(payment);
            recordClientPaymentStatusEvent(payment, Payment.PaymentStatus.APPROVED, ClientEventSource.PG_CALLBACK);
        }

        // ERP/매핑/지점통계/적립 사이드이펙트 없음 — 주문 SSOT 만 반영. 예외는 전파(rollback-only 은폐 금지).
        String orderPublicId = payment.getOrderId();
        clientShopCheckoutService.completeOrderOnPaymentApproved(tenantId, orderPublicId);

        log.info("쇼핑 주문 결제 승인 완료: paymentId={}, orderPublicId={}", paymentId, orderPublicId);
        return buildPaymentResponse(payment, null);
    }

    /**
     * 잠근 주문 기준 승인 가능 여부.
     * <p>H9: 주문이 열려 있고 결제 행만 EXPIRED 이면 금액·주문이 일치할 때 주문 열림을 기준으로 승인한다.
     * 주문이 CANCELLED/EXPIRED 면 승인하지 않는다(늦은 PAID 자동 환불 경로). 닫힌 주문은 되살리지 않는다.
     * H9b: EXPIRED + 금액 불일치 등 승인 불가 결제는 false (호출측이 PG 자동 취소).</p>
     */
    private boolean isApprovableOnLockedOrder(Payment payment, ShopClientOrder order) {
        if (ShopLatePaymentConstants.isClosedOrder(order.getStatus())) {
            return false;
        }
        if (ShopPaymentApprovalPolicy.isExpiredPaymentOnOpenOrder(payment, order)) {
            if (!ShopPaymentApprovalPolicy.amountMatchesOrder(payment, order)) {
                log.warn(String.format(PaymentConstants.ERROR_SHOP_PAYMENT_AMOUNT_MISMATCH_FMT,
                        payment.getPaymentId(), payment.getAmount(), order.getCashDueMinor()));
                return false;
            }
            log.info("쇼핑 결제 EXPIRED + 주문 열림 — 주문 기준 승인: paymentId={}, orderPublicId={}, orderStatus={}",
                    payment.getPaymentId(), order.getPublicId(), order.getStatus());
            return true;
        }
        return !ShopPaymentApprovalPolicy.NON_APPROVABLE_PAYMENT_STATUSES.contains(payment.getStatus());
    }

    /**
     * 잠근 PAID 주문에 이 결제가 아닌 다른 APPROVED 결제가 이미 있으면 이중 결제.
     * 이미 APPROVED 인 결제(같은 결제 재전송)는 이중 결제가 아니다.
     */
    private boolean isDuplicatePaymentOnPaidOrder(String tenantId, Payment payment, ShopClientOrder order) {
        if (order.getStatus() != ShopClientOrderStatus.PAID
                || payment.getStatus() == Payment.PaymentStatus.APPROVED) {
            return false;
        }
        // 주문 잠금 뒤 잠금 읽기 — 트랜잭션 시작 시점 스냅샷이 아닌 최신 커밋 값으로 판정
        List<Payment> linked = paymentRepository.lockByTenantIdAndOrderId(tenantId, payment.getOrderId());
        return linked != null && linked.stream().anyMatch(other ->
                other.getStatus() == Payment.PaymentStatus.APPROVED
                        && other.getPaymentId() != null
                        && !other.getPaymentId().equals(payment.getPaymentId()));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void recordWebhookPayload(
            String tenantId, String paymentId, String webhookData, String externalResponse) {
        paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId).ifPresent(payment -> {
            // 결제 행만 잠근다(주문 잠금 없음) — 주문 → 결제 순서와 충돌하지 않는다
            paymentRepository.refreshWithLock(payment);
            payment.setWebhookData(webhookData);
            payment.setExternalResponse(externalResponse);
            paymentRepository.save(payment);
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void recordPortOneCancelEvidence(String tenantId, String paymentId) {
        paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId).ifPresent(payment -> {
            paymentRepository.refreshWithLock(payment);
            if (payment.getCancelledAt() == null) {
                payment.setCancelledAt(LocalDateTime.now());
                paymentRepository.save(payment);
                log.info("PortOne 취소 증거(트랜잭션 밖 확인) → cancelledAt 기록: tenantId={}, paymentId={}",
                        tenantId, paymentId);
            }
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<ShopOrderPaymentState> findShopOrderPaymentState(
            String tenantId, String orderPublicId, String paymentId) {
        return shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId)
                .map(order -> new ShopOrderPaymentState(
                        order.getStatus(),
                        paymentId == null
                                ? null
                                : paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                                        .map(Payment::getStatus)
                                        .orElse(null)));
    }

    /** 취소·만료·환불된 결제를 APPROVED 로 되살리지 않는다 (관리자 상태 변경 API·레거시 웹훅 공통) */
    private static void rejectApprovalFromClosedStatus(Payment payment, Payment.PaymentStatus newStatus) {
        if (newStatus == Payment.PaymentStatus.APPROVED
                && ShopPaymentApprovalPolicy.NON_APPROVABLE_PAYMENT_STATUSES.contains(payment.getStatus())) {
            throw new IllegalStateException(String.format(
                    PaymentConstants.ERROR_APPROVE_FROM_CLOSED_STATUS_FMT, payment.getStatus()));
        }
    }

    private static final String FALLBACK_CONSULTANT_NAME = "상담사";
    private static final String FALLBACK_PACKAGE_NAME = "상담 패키지";

    /**
     * PG 결제 승인 후 내담자에게 알림톡→SMS 폴백(비차단).
     */
    private void trySendPaymentCompletedExternalNotification(String tenantId, Payment payment) {
        if (payment.getPayerId() == null) {
            return;
        }
        User payer = userRepository.findByTenantIdAndId(tenantId, payment.getPayerId()).orElse(null);
        if (payer == null) {
            log.warn("결제 완료 알림톡/SMS 생략: payer User 미조회 paymentId={}, payerId={}",
                    payment.getPaymentId(), payment.getPayerId());
            return;
        }
        long amount = payment.getAmount() != null ? payment.getAmount().longValue() : 0L;
        String packageName = payment.getDescription() != null && !payment.getDescription().isBlank()
                ? payment.getDescription()
                : FALLBACK_PACKAGE_NAME;
        User recipient = payment.getRecipientId() == null
                ? null
                : userRepository.findByTenantIdAndId(tenantId, payment.getRecipientId()).orElse(null);
        String consultantName = recipient != null && recipient.getName() != null && !recipient.getName().isBlank()
                ? recipient.getName()
                : FALLBACK_CONSULTANT_NAME;
        String consultantTitle = resolveConsultantTitleLabel(tenantId, recipient);
        notificationService.sendPaymentCompleted(payer, amount, packageName, consultantName, consultantTitle);
    }

    private String resolveConsultantTitleLabel(String tenantId, User consultant) {
        if (consultantTitleResolver == null || consultant == null) {
            return "";
        }
        try {
            String title = consultantTitleResolver.resolveTitleLabel(tenantId, consultant);
            return title != null ? title : "";
        } catch (Exception e) {
            log.warn("결제 완료 알림: 상담사 직함 해석 실패 recipientId={}", consultant.getId(), e);
            return "";
        }
    }

    private String resolveRecipientDisplayName(String tenantId, Long recipientId) {
        if (recipientId == null) {
            return FALLBACK_CONSULTANT_NAME;
        }
        return userRepository.findByTenantIdAndId(tenantId, recipientId)
                .map(u -> u.getName() != null && !u.getName().isBlank() ? u.getName() : FALLBACK_CONSULTANT_NAME)
                .orElse(FALLBACK_CONSULTANT_NAME);
    }

    /**
     * 결제 {@code order_id}가 쇼핑몰 주문 public ID인지 여부.
     */
    private boolean isShopOrderPayment(Payment payment) {
        if (payment == null) {
            return false;
        }
        String orderPublicId = payment.getOrderId();
        if (orderPublicId == null || orderPublicId.isBlank()) {
            return false;
        }
        String tenantId = payment.getTenantId() != null ? payment.getTenantId() : TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return false;
        }
        return shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId).isPresent();
    }

    /**
     * 쇼핑 주문({@code shop_client_orders.public_id} = 결제 {@code order_id})에 PG 상태를 반영한다.
     */
    private void syncShopOrderOnPaymentStatus(Payment payment, Payment.PaymentStatus status) {
        String orderPublicId = payment.getOrderId();
        if (orderPublicId == null || orderPublicId.isBlank()) {
            return;
        }
        String tenantId = payment.getTenantId() != null ? payment.getTenantId() : TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        try {
            switch (status) {
                case APPROVED:
                    clientShopCheckoutService.completeOrderOnPaymentApproved(tenantId, orderPublicId);
                    break;
                case FAILED:
                    clientShopCheckoutService.releaseOrderHoldOnPaymentFailure(tenantId, orderPublicId);
                    break;
                case CANCELLED:
                case REFUNDED:
                    // PAID+이행 후 취소·환불: 회기 원복·ERP EXPENSE·주문 REFUNDED (멱등)
                    clientShopCheckoutService.reconcileOrderOnPaymentCancelOrRefund(tenantId, orderPublicId);
                    break;
                default:
                    break;
            }
        } catch (RuntimeException e) {
            // 삼키면 동일 TX 가 rollback-only 로 남은 채 커밋 시도 → UnexpectedRollbackException(opaque 500).
            // 로그만 하고 재전파하여 호출자가 fail-closed 로 롤백·오류를 인지하게 한다.
            log.error(
                    "쇼핑 주문 PG 연동 실패: tenantId={}, orderPublicId={}, paymentStatus={}",
                    tenantId,
                    orderPublicId,
                    status,
                    e);
            throw e;
        }
    }
    
    @Override
    public PaymentResponse cancelPayment(String paymentId, String reason) {
        log.info("결제 취소: {}, 사유: {}", paymentId, reason);
        
        // 표준화 2025-12-06: deprecated 메서드 대체
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Payment payment = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                .orElseThrow(() -> new RuntimeException("결제를 찾을 수 없습니다."));
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        if (payment.getStatus() != Payment.PaymentStatus.PENDING && 
            payment.getStatus() != Payment.PaymentStatus.PROCESSING) {
            throw new RuntimeException("취소할 수 없는 결제 상태입니다.");
        }
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        payment.setStatus(Payment.PaymentStatus.CANCELLED);
        payment.setCancelledAt(LocalDateTime.now());
        payment.setFailureReason(reason);
        
        payment = paymentRepository.save(payment);
        log.info("결제 취소 완료: {}", paymentId);
        recordClientPaymentStatusEvent(payment, Payment.PaymentStatus.CANCELLED, null);
        cancelRelatedPaymentIncomeTransactions(payment);

        // 쇼핑 주문: PENDING_PAYMENT 고아 방지 — hold 해제·CREATED 복귀 (멱등·tenant fail-closed)
        if (isShopOrderPayment(payment)) {
            String orderPublicId = payment.getOrderId();
            try {
                clientShopCheckoutService.releaseOrderHoldOnPaymentFailure(tenantId, orderPublicId);
            } catch (RuntimeException e) {
                log.error(
                        "결제 취소 후 쇼핑 주문 hold 해제 실패: tenantId={}, orderPublicId={}, paymentId={}",
                        tenantId,
                        orderPublicId,
                        paymentId,
                        e);
                throw e;
            }
        }

        return buildPaymentResponse(payment, null);
    }
    
    @Override
    public PaymentResponse refundPayment(
            String paymentId, BigDecimal amount, String reason, boolean reverseShopFulfillment) {
        log.info(
                "결제 환불: {}, 금액: {}, 사유: {}, reverseShopFulfillment={}",
                paymentId,
                amount,
                reason,
                reverseShopFulfillment);
        
        // 표준화 2025-12-06: deprecated 메서드 대체
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Payment payment = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                .orElseThrow(() -> new RuntimeException("결제를 찾을 수 없습니다."));
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        if (payment.getStatus() != Payment.PaymentStatus.APPROVED) {
            throw new RuntimeException("환불할 수 없는 결제 상태입니다.");
        }

        boolean shopOrder = isShopOrderPayment(payment);

        // fail-closed: IAMPORT shop 결제는 PortOne 취소 증거 없이 REFUNDED 전환 금지
        if (shopOrder && portOneV2PaymentVerifyService.isIamportPayment(payment)) {
            requirePortOneCancelEvidence(tenantId, payment);
        }
        
        BigDecimal refundAmount = amount != null ? amount : payment.getAmount();
        if (refundAmount.compareTo(payment.getAmount()) > 0) {
            throw new RuntimeException("환불 금액이 결제 금액을 초과할 수 없습니다.");
        }

        // shop 주문(특히 IAMPORT): 부분 환불 시 Payment REFUNDED + reverse 스킵 불일치 금지 — fail-closed
        if (shopOrder && refundAmount.compareTo(payment.getAmount()) != 0) {
            log.error(
                    "fail-closed: 쇼핑 주문 부분 환불 거부 paymentId={}, refundAmount={}, paymentAmount={}",
                    paymentId,
                    refundAmount,
                    payment.getAmount());
            throw new IllegalArgumentException(
                    String.format(
                            com.coresolution.consultation.constant.ShopRefundConstants
                                    .MSG_SHOP_PARTIAL_REFUND_NOT_ALLOWED_FMT,
                            refundAmount,
                            payment.getAmount()));
        }
        
        payment.setStatus(Payment.PaymentStatus.REFUNDED);
        payment.setRefundedAt(LocalDateTime.now());
        payment.setFailureReason(reason);
        
        payment = paymentRepository.save(payment);
        log.info("결제 환불 완료: {}", paymentId);
        recordClientPaymentStatusEvent(payment, Payment.PaymentStatus.REFUNDED, null);

        // 전액 환불 시: Path A 는 결제 연동 INCOME CANCEL.
        // Path B 쇼핑 매핑 입금 INCOME 은 유지하고 EXPENSE 는 clinic reverse 경로에서 생성한다.
        // (shop 은 위에서 전액만 통과 — 여기선 항상 전액)
        if (refundAmount.compareTo(payment.getAmount()) == 0) {
            if (!shopOrder) {
                cancelRelatedPaymentIncomeTransactions(payment);
            } else {
                log.info(
                        "쇼핑 주문 전액 환불 — 매핑 입금 INCOME CANCEL 생략(Path B EXPENSE SSOT): paymentId={}, orderId={}",
                        paymentId,
                        payment.getOrderId());
                // Admin refundPaidOrder 는 reverseShopFulfillment=false 로 Payment 상태만 갱신 후
                // reversePaidOrderFulfillment 를 단독 호출한다 (이중 clinic reverse 방지).
                // Webhook/Reconcile/Controller 기본값 true → reverseShopOrderOnFullRefund.
                if (reverseShopFulfillment) {
                    reverseShopOrderOnFullRefund(payment);
                } else {
                    log.info(
                            "쇼핑 clinic reverse 생략(호출측 SSOT): paymentId={}, orderId={}",
                            paymentId,
                            payment.getOrderId());
                }
            }
        }
        
        return buildPaymentResponse(payment, null);
    }

    /**
     * IAMPORT shop 결제 fail-closed 가드: PortOne 상태가 CANCELLED/PARTIAL_CANCELLED 이거나
     * Payment 엔티티에 {@code cancelledAt}이 존재할 때만 통과.
     * PG 취소 증거 없이 Payment CANCELLED/REFUNDED 전환을 차단한다.
     */
    private void requirePortOneCancelEvidence(String tenantId, Payment payment) {
        if (payment.getCancelledAt() == null) {
            boolean hasCancelEvidence = portOneV2PaymentVerifyService
                    .isCancelledOrPartialCancelled(tenantId, payment.getPaymentId());
            if (!hasCancelEvidence) {
                log.error(
                        "fail-closed: IAMPORT shop 결제 PortOne 취소 증거 없음 "
                                + "tenantId={}, paymentId={}",
                        tenantId,
                        payment.getPaymentId());
                throw new IllegalStateException(
                        String.format(
                                com.coresolution.consultation.constant.ShopRefundConstants
                                        .MSG_PG_CANCEL_NO_EVIDENCE_FMT,
                                payment.getPaymentId()));
            }
            payment.setCancelledAt(LocalDateTime.now());
            paymentRepository.save(payment);
            log.info(
                    "fail-closed: PortOne 증거 확인 → cancelledAt 기록: tenantId={}, paymentId={}",
                    tenantId,
                    payment.getPaymentId());
        }
    }

    /**
     * 쇼핑 주문 전액 환불 시 이행 원복 SSOT.
     *
     * <p>어드민 전액 환불이 선호출한 뒤에도 멱등하다.
     * Path B 입금 INCOME 은 유지하고 EXPENSE 는 reverse 경로에서 생성한다.</p>
     *
     * @param payment 환불된 결제(order_id = shop public id)
     */
    private void reverseShopOrderOnFullRefund(Payment payment) {
        String orderPublicId = payment.getOrderId();
        if (orderPublicId == null || orderPublicId.isBlank()) {
            return;
        }
        String tenantId = payment.getTenantId() != null ? payment.getTenantId() : TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            return;
        }
        if (!shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId).isPresent()) {
            return;
        }
        clientShopCheckoutService.reconcileOrderOnPaymentCancelOrRefund(tenantId, orderPublicId);
    }

    /**
     * 결제에 연동된 posted INCOME 재무 거래를 CANCELLED로 전이한다(멱등).
     *
     * @param payment 결제 엔티티 (id 필수)
     */
    private void cancelRelatedPaymentIncomeTransactions(Payment payment) {
        if (payment == null || payment.getId() == null) {
            return;
        }
        try {
            int cancelled = financialTransactionService.cancelRelatedPostedIncomeTransactions(
                    payment.getId(), FinancialTransactionConstants.RELATED_ENTITY_PAYMENT);
            log.info("🛑 결제 연동 INCOME CANCELLED: paymentPk={}, count={}", payment.getId(), cancelled);
        } catch (Exception e) {
            log.error("❌ 결제 연동 INCOME 취소 실패: paymentPk={}, error={}",
                    payment.getId(), e.getMessage(), e);
        }
    }
    
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean verifyPayment(String paymentId, BigDecimal amount) {
        // NOT_SUPPORTED 동기화 범위에 EntityManager 가 묶이면 PortOne 조회 동안 커넥션을 쥐므로 범위 밖에서 처리
        return OutsideTransactionScope.call(() -> doVerifyPayment(paymentId, amount));
    }

    private boolean doVerifyPayment(String paymentId, BigDecimal amount) {
        log.info("결제 검증: {}, 금액: {}", paymentId, amount);
        
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Payment payment = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                .orElseThrow(() -> new RuntimeException("결제를 찾을 수 없습니다."));

        if (portOneV2PaymentVerifyService.isIamportPayment(payment)) {
            // PortOne 조회는 트랜잭션 밖 — 결과만 들고 짧은 트랜잭션에서 주문 잠금·재확인·상태 변경
            boolean shopOrder = isShopOrderPayment(payment);
            Optional<String> verifiedBody;
            if (shopOrder) {
                // 쇼핑: 클라이언트 amount 무시 — PortOne REST vs order.cashDueMinor SSOT
                ShopClientOrder shopOrderEntity = shopClientOrderRepository
                        .findByTenantIdAndPublicId(tenantId, payment.getOrderId())
                        .orElse(null);
                if (shopOrderEntity == null) {
                    log.warn("포트원 REST 검증 실패: 쇼핑 주문 없음 paymentId={}", paymentId);
                    return false;
                }
                PortOneShopPaidMatch match = portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(
                        tenantId, paymentId, shopOrderEntity);
                if (match.isUnknown()) {
                    portOneVerifyUnknownRetryTracker.recordUnknownAndDecide(tenantId, paymentId);
                    log.warn(
                            "포트원 REST 검증 UNKNOWN(쇼핑, 취소 없음): paymentId={}, orderPublicId={}, cashDue={}",
                            paymentId,
                            shopOrderEntity.getPublicId(),
                            shopOrderEntity.getCashDueMinor());
                    return false;
                }
                if (match.isMismatch()) {
                    log.warn(
                            "포트원 REST 검증 실패(쇼핑 금액·주문 불일치): paymentId={}, orderPublicId={}, cashDue={}",
                            paymentId,
                            shopOrderEntity.getPublicId(),
                            shopOrderEntity.getCashDueMinor());
                    match.getActualPaidAmount().ifPresent(
                            paid -> portOneVerifyUnknownRetryTracker.recordPortOnePaidAmount(payment, paid));
                    clientShopCheckoutService.cancelMismatchedApprovedPaymentForOrder(
                            tenantId,
                            shopOrderEntity.getPublicId(),
                            match.getActualPaidAmount().orElse(null));
                    return false;
                }
                match.getActualPaidAmount().ifPresent(
                        paid -> portOneVerifyUnknownRetryTracker.recordPortOnePaidAmount(payment, paid));
                verifiedBody = match.getBody();
            } else {
                // 비쇼핑: 서버 저장 금액만 신뢰 — 클라이언트 amount 는 경고만
                BigDecimal serverAmount = payment.getAmount();
                if (amount != null && serverAmount != null && amount.compareTo(serverAmount) != 0) {
                    log.warn(
                            "포트원 REST 검증: 클라이언트 금액 무시(서버 금액 사용) paymentId={}, clientAmount={}, serverAmount={}",
                            paymentId,
                            amount,
                            serverAmount);
                }
                verifiedBody = portOneV2PaymentVerifyService.verifyPaidAmountBody(
                        tenantId, paymentId, serverAmount);
                if (verifiedBody.isEmpty()) {
                    log.warn("포트원 REST 검증 실패: paymentId={}, serverAmount={}", paymentId, serverAmount);
                    return false;
                }
            }
            if (shopOrder && isLatePaymentHandled(tenantId, paymentId)) {
                return false;
            }
            String body = verifiedBody.get();
            try {
                return Boolean.TRUE.equals(shortTx.execute(
                        status -> applyVerifiedPortOnePayment(tenantId, paymentId, body, shopOrder)));
            } catch (ShopOrderClosedForPaymentException | OptimisticLockingFailureException raced) {
                // 검증 뒤 사용자 취소·만료가 먼저 커밋됨 → 늦은 PAID 자동 환불, 주문이 열려 있으면 원래 예외
                if (shopOrder && isLatePaymentHandled(tenantId, paymentId)) {
                    return false;
                }
                // H9b: 열린 주문인데 결제 건이 승인 불가 — 주문은 열린 채 이 결제만 PG 자동 취소
                if (shopOrder && raced instanceof ShopPaymentNotApprovableException
                        && isHandledOutcome(shopLatePaymentRefundService.refundUnapprovableOnOpenOrder(
                                tenantId, paymentId), paymentId)) {
                    return false;
                }
                throw raced;
            }
        }

        return payment.getStatus() == Payment.PaymentStatus.APPROVED
                && payment.getAmount().compareTo(amount) == 0;
    }

    /** 닫힌 주문 늦은 결제면 가드가 PG 자동 취소(별도 짧은 트랜잭션들)하고 true */
    private boolean isLatePaymentHandled(String tenantId, String paymentId) {
        return isHandledOutcome(shopLatePaymentRefundService.refundIfOrderClosed(tenantId, paymentId), paymentId);
    }

    private boolean isHandledOutcome(ShopLatePaymentOutcome lateOutcome, String paymentId) {
        if (lateOutcome == null || lateOutcome == ShopLatePaymentOutcome.NOT_APPLICABLE) {
            return false;
        }
        log.warn("결제 검증: 늦은·승인 불가 결제 자동 취소 outcome={}, paymentId={}", lateOutcome, paymentId);
        return true;
    }

    private boolean applyVerifiedPortOnePayment(
            String tenantId, String paymentId, String verifiedBody, boolean shopOrder) {
        if (shopOrder) {
            // APPROVED 멱등이어도 주문 SSOT 를 shop-safe 경로로 재동기화 (주문 잠금 → 결제, 닫힌 주문은 되살리지 않음)
            approveShopOrderPayment(paymentId);
        }
        Payment payment = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId)
                .orElseThrow(() -> new RuntimeException("결제를 찾을 수 없습니다."));
        payment.setExternalResponse(verifiedBody);
        paymentRepository.save(payment);
        if (!shopOrder && payment.getStatus() != Payment.PaymentStatus.APPROVED) {
            updatePaymentStatus(paymentId, Payment.PaymentStatus.APPROVED);
        }
        return true;
    }
    
    @Override
    public int processExpiredPayments() {
        log.info("만료된 결제 처리 시작");
        
        List<Payment> expiredPayments = paymentRepository.findExpiredPayments(LocalDateTime.now());
        
        for (Payment payment : expiredPayments) {
            payment.setStatus(Payment.PaymentStatus.EXPIRED);
            payment.setFailureReason("결제 만료");
            paymentRepository.save(payment);
        }
        
        log.info("만료된 결제 처리 완료: {}건", expiredPayments.size());
        return expiredPayments.size();
    }
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getPaymentStatistics(LocalDateTime startDate, LocalDateTime endDate) {
        log.info("결제 통계 조회: {} ~ {}", startDate, endDate);
        
        Map<String, Object> statistics = new HashMap<>();
        
        BigDecimal totalAmount = paymentRepository.getTotalAmountByDateRange(startDate, endDate);
        statistics.put("totalAmount", totalAmount != null ? totalAmount : BigDecimal.ZERO);
        
        List<Object[]> statusCounts = paymentRepository.getPaymentCountByStatus();
        Map<String, Long> statusStatistics = statusCounts.stream()
                .collect(Collectors.toMap(
                    row -> (String) row[0],
                    row -> (Long) row[1]
                ));
        statistics.put("statusCounts", statusStatistics);
        
        List<Object[]> methodCounts = paymentRepository.getPaymentCountByMethod();
        Map<String, Long> methodStatistics = methodCounts.stream()
                .collect(Collectors.toMap(
                    row -> (String) row[0],
                    row -> (Long) row[1]
                ));
        statistics.put("methodCounts", methodStatistics);
        
        List<Object[]> providerCounts = paymentRepository.getPaymentCountByProvider();
        Map<String, Long> providerStatistics = providerCounts.stream()
                .collect(Collectors.toMap(
                    row -> (String) row[0],
                    row -> (Long) row[1]
                ));
        statistics.put("providerCounts", providerStatistics);
        
        return statistics;
    }
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getBranchPaymentStatistics(Long branchId, LocalDateTime startDate, LocalDateTime endDate) {
        log.info("지점별 결제 통계 조회: {}, {} ~ {}", branchId, startDate, endDate);
        
        Map<String, Object> statistics = new HashMap<>();
        
        BigDecimal totalAmount = paymentRepository.getTotalAmountByBranchId(branchId);
        statistics.put("totalAmount", totalAmount != null ? totalAmount : BigDecimal.ZERO);
        
        List<Object[]> monthlyStats = paymentRepository.getBranchMonthlyPaymentStatistics(startDate, endDate);
        List<Map<String, Object>> monthlyStatistics = monthlyStats.stream()
                .map(row -> {
                    Map<String, Object> monthData = new HashMap<>();
                    monthData.put("branchId", row[0]);
                    monthData.put("year", row[1]);
                    monthData.put("month", row[2]);
                    monthData.put("count", row[3]);
                    monthData.put("amount", row[4]);
                    return monthData;
                })
                .collect(Collectors.toList());
        statistics.put("monthlyStatistics", monthlyStatistics);
        
        return statistics;
    }
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getPayerPaymentStatistics(Long payerId, LocalDateTime startDate, LocalDateTime endDate) {
        log.info("결제자별 결제 통계 조회: {}, {} ~ {}", payerId, startDate, endDate);
        
        Map<String, Object> statistics = new HashMap<>();
        
        BigDecimal totalAmount = paymentRepository.getTotalAmountByPayerId(payerId);
        statistics.put("totalAmount", totalAmount != null ? totalAmount : BigDecimal.ZERO);
        
        return statistics;
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMonthlyPaymentStatistics(int year) {
        log.info("월별 결제 통계 조회: {}", year);
        
        LocalDateTime startDate = LocalDateTime.of(year, 1, 1, 0, 0);
        LocalDateTime endDate = LocalDateTime.of(year, 12, 31, 23, 59);
        
        List<Object[]> monthlyStats = paymentRepository.getMonthlyPaymentStatistics(startDate, endDate);
        
        return monthlyStats.stream()
                .map(row -> {
                    Map<String, Object> monthData = new HashMap<>();
                    monthData.put("year", row[0]);
                    monthData.put("month", row[1]);
                    monthData.put("count", row[2]);
                    monthData.put("amount", row[3]);
                    return monthData;
                })
                .collect(Collectors.toList());
    }
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getPaymentMethodStatistics(LocalDateTime startDate, LocalDateTime endDate) {
        log.info("결제 방법별 통계 조회: {} ~ {}", startDate, endDate);
        
        List<Object[]> methodCounts = paymentRepository.getPaymentCountByMethod();
        
        Map<String, Long> methodStatistics = methodCounts.stream()
                .collect(Collectors.toMap(
                    row -> (String) row[0],
                    row -> (Long) row[1]
                ));
        
        Map<String, Object> statistics = new HashMap<>();
        statistics.put("methodCounts", methodStatistics);
        
        return statistics;
    }
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getPaymentProviderStatistics(LocalDateTime startDate, LocalDateTime endDate) {
        log.info("결제 대행사별 통계 조회: {} ~ {}", startDate, endDate);
        
        List<Object[]> providerCounts = paymentRepository.getPaymentCountByProvider();
        
        Map<String, Long> providerStatistics = providerCounts.stream()
                .collect(Collectors.toMap(
                    row -> (String) row[0],
                    row -> (Long) row[1]
                ));
        
        Map<String, Object> statistics = new HashMap<>();
        statistics.put("providerCounts", providerStatistics);
        
        return statistics;
    }
    
    
    private void validatePaymentAmount(BigDecimal amount) {
        if (amount.compareTo(BigDecimal.valueOf(PaymentConstants.MIN_PAYMENT_AMOUNT)) < 0) {
            throw new RuntimeException(PaymentConstants.ERROR_INVALID_AMOUNT);
        }
        if (amount.compareTo(BigDecimal.valueOf(PaymentConstants.MAX_PAYMENT_AMOUNT)) > 0) {
            throw new RuntimeException(PaymentConstants.ERROR_INVALID_AMOUNT);
        }
    }
    
    private void validateStatusTransition(Payment.PaymentStatus currentStatus, Payment.PaymentStatus newStatus) {
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        if (currentStatus == Payment.PaymentStatus.APPROVED && newStatus == Payment.PaymentStatus.PENDING) {
            throw new RuntimeException("승인된 결제는 대기 상태로 변경할 수 없습니다.");
        }
    }
    
    private String generatePaymentId() {
        return "PAY_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8);
    }
    
    private String createExternalPayment(Payment payment) {
        log.info("외부 결제 시스템 연동 시작: paymentId={}, amount={}, method={}", 
                payment.getPaymentId(), payment.getAmount(), payment.getMethod());
        
        try {
            if (payment.getAmount().compareTo(BigDecimal.valueOf(PaymentConstants.MIN_PAYMENT_AMOUNT)) < 0 || 
                payment.getAmount().compareTo(BigDecimal.valueOf(PaymentConstants.MAX_PAYMENT_AMOUNT)) > 0) {
                throw new IllegalArgumentException(PaymentConstants.ERROR_INVALID_PAYMENT_AMOUNT);
            }
            
            Map<String, Object> paymentRequest = new HashMap<>();
            paymentRequest.put("paymentId", payment.getPaymentId());
            paymentRequest.put("amount", payment.getAmount());
            paymentRequest.put("currency", "KRW");
            paymentRequest.put("method", payment.getMethod());
            paymentRequest.put("description", payment.getDescription());
            paymentRequest.put("customerId", payment.getPayerId());
            paymentRequest.put("returnUrl", PaymentConstants.EXTERNAL_PAYMENT_BASE_URL + "/return");
            paymentRequest.put("cancelUrl", PaymentConstants.EXTERNAL_PAYMENT_BASE_URL + "/cancel");
            
            String apiUrl = PaymentConstants.EXTERNAL_PAYMENT_BASE_URL + PaymentConstants.EXTERNAL_PAYMENT_CREATE_ENDPOINT;
            log.info("외부 결제 API 호출: {}", apiUrl);
            
            String paymentUrl = simulateExternalPaymentApi(paymentRequest);
            
            log.info(PaymentConstants.SUCCESS_PAYMENT_CREATED);
            return paymentUrl;
            
        } catch (Exception e) {
            log.error("외부 결제 시스템 연동 실패: {}", e.getMessage(), e);
            throw new RuntimeException(PaymentConstants.ERROR_EXTERNAL_PAYMENT_FAILED, e);
        }
    }
    
    private String simulateExternalPaymentApi(Map<String, Object> paymentRequest) {
        String paymentId = (String) paymentRequest.get("paymentId");
        return PaymentConstants.EXTERNAL_PAYMENT_BASE_URL + "/pay/" + paymentId;
    }
    
    /**
     * 결제 수입 category — 항상 상담료(SSOT).
     * 결제수단은 {@link #getPaymentSubcategory(Payment)} 에만 둔다.
     * (과거 카드결제/현금결제 등이 category 에 들어가 GROUP BY 가 쪼개지던 누수 방지)
     *
     * @param payment 결제 엔티티 (미사용, 시그니처 유지)
     * @return {@link FinancialTransactionConstants#CATEGORY_CONSULTATION_FEE}
     */
    private String getPaymentCategory(Payment payment) {
        return FinancialTransactionConstants.CATEGORY_CONSULTATION_FEE;
    }
    
     /**
     * 결제 방법에 따른 수입 세부 카테고리 분류
     */
    private String getPaymentSubcategory(Payment payment) {
        switch (payment.getMethod()) {
            case CARD:
                return "신용카드";
            case CASH:
                return "현금영수증";
            case BANK_TRANSFER:
                return "계좌이체";
            case VIRTUAL_ACCOUNT:
                return "가상계좌입금";
            default:
                return "기타";
        }
    }
    
    private PaymentResponse buildPaymentResponse(Payment payment, String paymentUrl) {
        return PaymentResponse.builder()
                .id(payment.getId())
                .paymentId(payment.getPaymentId())
                .orderId(payment.getOrderId())
                .amount(payment.getAmount())
                .status(payment.getStatus().toString())
                .method(payment.getMethod())
                .provider(payment.getProvider())
                .paymentSource(com.coresolution.consultation.util.PaymentSourceResolver.fromPaymentEntity(payment))
                .payerId(payment.getPayerId())
                .recipientId(payment.getRecipientId())
                .branchId(payment.getBranchId())
                .description(payment.getDescription())
                .failureReason(payment.getFailureReason())
                .approvedAt(payment.getApprovedAt())
                .cancelledAt(payment.getCancelledAt())
                .refundedAt(payment.getRefundedAt())
                .expiresAt(payment.getExpiresAt())
                .createdAt(payment.getCreatedAt())
                .updatedAt(payment.getUpdatedAt())
                .paymentUrl(paymentUrl)
                .build();
    }
    
    /**
     * 공통코드에서 메시지 타입 코드 조회
     */
    private String getMessageTypeFromCommonCode(String messageTypeName) {
        return ConsultationMessageTypeCodes.resolve(
                commonCodeService,
                messageTypeName,
                ConsultationMessageTypeCodes.CANONICAL_PAYMENT_COMPLETION);
    }

    /**
     * 결제 상태 확정 시 client_event 기록. APPROVED/CANCELLED/REFUNDED 만 대상.
     * 실패 시 예외 전파(삼키지 않음).
     *
     * @param payment 저장 후 결제
     * @param status 확정 상태
     * @param sourceOverride null 이면 API/SYSTEM 해석
     */
    private void recordClientPaymentStatusEvent(
            Payment payment, Payment.PaymentStatus status, ClientEventSource sourceOverride) {
        if (clientEventWriteSupport == null || payment == null || status == null) {
            return;
        }
        switch (status) {
            case APPROVED:
                clientEventWriteSupport.recordPaymentCompleted(payment, sourceOverride);
                break;
            case CANCELLED:
                clientEventWriteSupport.recordPaymentCancelled(
                        payment, sourceOverride, payment.getFailureReason());
                break;
            case REFUNDED:
                clientEventWriteSupport.recordPaymentRefunded(
                        payment, sourceOverride, payment.getFailureReason());
                break;
            default:
                break;
        }
    }
}
