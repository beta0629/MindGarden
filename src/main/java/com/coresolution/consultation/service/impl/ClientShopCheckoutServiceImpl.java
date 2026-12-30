package com.coresolution.consultation.service.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.coresolution.consultation.constant.ClientRegistrationConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentConstants;
import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopCatalogSkuEventPriceConstants;
import com.coresolution.consultation.constant.ShopCheckoutConstants;
import com.coresolution.consultation.constant.ShopClientOrderStatus;
import com.coresolution.consultation.constant.ShopLatePaymentConstants;
import com.coresolution.consultation.constant.ShopOrderFulfillmentRetryConstants;
import com.coresolution.consultation.constant.ShopSessionCountConstants;
import com.coresolution.consultation.constant.ShopUserPaymentCancelConstants;
import com.coresolution.consultation.exception.ShopOrderClosedForPaymentException;
import com.coresolution.consultation.dto.shop.EffectivePointTenantPolicies;
import com.coresolution.consultation.dto.PaymentRequest;
import com.coresolution.consultation.dto.PaymentResponse;
import com.coresolution.consultation.dto.shop.ShopCartLineRequest;
import com.coresolution.consultation.dto.shop.ShopCatalogOffer;
import com.coresolution.consultation.dto.shop.ShopCheckoutRequest;
import com.coresolution.consultation.dto.shop.ShopCheckoutResponse;
import com.coresolution.consultation.dto.shop.ShopOrderFulfillmentLineResponse;
import com.coresolution.consultation.dto.shop.ShopOrderLineResponse;
import com.coresolution.consultation.dto.shop.ShopOrderResponse;
import com.coresolution.consultation.dto.shop.ShopOrderSummaryResponse;
import com.coresolution.consultation.dto.shop.ShopPreparePaymentRequest;
import com.coresolution.consultation.dto.shop.ShopPreparePaymentResponse;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Payment;
import com.coresolution.consultation.entity.ShopCart;
import com.coresolution.consultation.entity.ShopCartLine;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuEventPrice;
import com.coresolution.consultation.entity.ShopClientOrder;
import com.coresolution.consultation.entity.ShopClientOrderLine;
import com.coresolution.consultation.entity.ShopOrderFulfillmentEvent;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.util.ShopCatalogSkuEventPricing;
import com.coresolution.consultation.util.ShopClientOfferSkuPolicy;
import com.coresolution.consultation.util.ShopConsultantMappingBindUtil;
import com.coresolution.consultation.util.ShopOrderLineDisplaySsot;
import com.coresolution.consultation.repository.PaymentRepository;
import com.coresolution.consultation.repository.ShopCartLineRepository;
import com.coresolution.consultation.repository.ShopCartRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.repository.ShopClientOrderLineRepository;
import com.coresolution.consultation.repository.ShopClientOrderRepository;
import com.coresolution.consultation.repository.ShopOrderFulfillmentEventRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.ClientPointWalletService;
import com.coresolution.consultation.service.ClientProfilePhoneVerificationService;
import com.coresolution.consultation.service.ClientShopCatalogService;
import com.coresolution.consultation.service.ClientShopCheckoutService;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import com.coresolution.consultation.service.ShopCatalogSkuEventPriceResolver;
import com.coresolution.consultation.service.ClientShopConsultantMappingService;
import com.coresolution.consultation.service.PaymentService;
import com.coresolution.consultation.service.PointTenantPolicyService;
import com.coresolution.consultation.service.ShopNotificationHelper;
import com.coresolution.consultation.service.ShopOrderFulfillmentService;
import com.coresolution.consultation.service.ShopOrderableSkuService;
import com.coresolution.consultation.service.portone.PortOneChannelKeyResolver;
import com.coresolution.consultation.service.portone.PortOnePaymentPaidState;
import com.coresolution.consultation.service.portone.PortOneShopPaidMatch;
import com.coresolution.consultation.service.portone.PortOneV2PaymentCancelService;
import com.coresolution.consultation.service.portone.PortOneV2PaymentVerifyService;
import com.coresolution.consultation.service.portone.PortOneVerifyUnknownRetryTracker;
import com.coresolution.consultation.service.shop.ShopPaymentApprovalPolicy;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.enums.PgProvider;
import com.coresolution.core.dto.TenantPgConfigurationDetailResponse;
import com.coresolution.core.monitoring.SchedulerFailureNotifier;
import com.coresolution.core.service.TenantPgConfigurationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 체크아웃·주문·PG intent 구현.
 *
 * @author MindGarden
 * @since 2026-05-14
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientShopCheckoutServiceImpl implements ClientShopCheckoutService {

    private final ShopCartRepository shopCartRepository;
    private final ShopCartLineRepository shopCartLineRepository;
    private final ShopCatalogSkuRepository shopCatalogSkuRepository;
    private final ShopClientOrderRepository shopClientOrderRepository;
    private final ShopClientOrderLineRepository shopClientOrderLineRepository;
    private final ConsultantClientMappingRepository consultantClientMappingRepository;
    private final AdminService adminService;
    private final ClientPointWalletService clientPointWalletService;
    private final PointTenantPolicyService pointTenantPolicyService;
    private final PaymentService paymentService;
    private final PaymentRepository paymentRepository;
    private final UserRepository userRepository;
    private final ClientProfilePhoneVerificationService clientProfilePhoneVerificationService;
    private final ShopOrderFulfillmentService shopOrderFulfillmentService;
    private final ShopOrderFulfillmentEventRepository shopOrderFulfillmentEventRepository;
    private final ClientShopConsultantMappingService clientShopConsultantMappingService;
    private final ShopNotificationHelper shopNotificationHelper;
    private final TenantPgConfigurationService tenantPgConfigurationService;
    private final ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;
    private final ShopCatalogSkuEventPriceResolver shopCatalogSkuEventPriceResolver;
    private final ClientShopCatalogService clientShopCatalogService;
    private final ShopOrderableSkuService shopOrderableSkuService;
    private final PortOneV2PaymentCancelService portOneV2PaymentCancelService;
    private final PortOneV2PaymentVerifyService portOneV2PaymentVerifyService;
    private final PortOneVerifyUnknownRetryTracker portOneVerifyUnknownRetryTracker;
    private final ObjectProvider<SchedulerFailureNotifier> schedulerFailureNotifierProvider;
    /** afterCommit 이행을 부모 트랜잭션과 분리된 REQUIRES_NEW 로 실행 */
    private final PlatformTransactionManager transactionManager;

    @Override
    @Transactional
    public ShopCheckoutResponse checkout(String tenantId, Long clientUserId, ShopCheckoutRequest request) {
        // 동일 내담자 체크아웃 직렬화 — 동시 2회 체크아웃이 미결제 주문을 2건 만들지 않게 한다
        shopClientOrderRepository.lockClientForCheckout(tenantId, clientUserId);
        Optional<ShopClientOrder> existed = shopClientOrderRepository.findByTenantClientAndCheckoutKey(
                tenantId, clientUserId, request.getIdempotencyKey());
        if (existed.isPresent()) {
            return toCheckoutResponse(existed.get());
        }
        // 주문 생성·포인트 전액 즉시 PAID 경로 전에 preparePayment 와 같은 규칙으로 차단 (우회 불가)
        requireVerifiedKoreanMobileForPayment(userRepository.findByTenantIdAndId(tenantId, clientUserId)
                .orElseThrow(() -> new IllegalStateException("사용자를 찾을 수 없습니다.")));

        boolean buyNow = request.getLines() != null && !request.getLines().isEmpty();
        List<CheckoutLine> cartLines = buyNow
                ? resolveBuyNowLines(tenantId, clientUserId, request.getLines())
                : loadCartCheckoutLines(tenantId, clientUserId);

        // 판매 단가는 주문 생성 시점에 확정(라인 스냅샷) — 이후 이벤트 변경은 과거 주문에 영향 없음
        Map<Long, ShopCatalogSkuEventPrice> activeEvents = loadActiveEvents(tenantId, cartLines);
        List<PricedCartLine> pricedLines = new ArrayList<>();
        long subtotal = 0L;
        for (CheckoutLine cl : cartLines) {
            ShopCatalogOffer offer = resolveOffer(tenantId, cl.sku());
            if (!offer.sellable()) {
                throw new IllegalArgumentException(ShopCatalogSkuConstants.PACKAGE_NOT_SELLABLE_MESSAGE);
            }
            ShopCatalogSkuEventPricing.AppliedEventPrice applied = ShopCatalogSkuEventPricing.resolveApplied(
                    activeEvent(activeEvents, cl.sku()), offer.unitPriceMinor());
            if (!ShopCatalogSkuEventPricing.isPurchasable(cl.sku(), applied)) {
                throw new IllegalArgumentException(ShopCatalogSkuEventPriceConstants.EVENT_ONLY_NOT_ACTIVE_MESSAGE);
            }
            long unitPrice = ShopCatalogSkuEventPricing.unitPriceMinor(applied, offer.unitPriceMinor());
            pricedLines.add(new PricedCartLine(cl, offer, unitPrice));
            subtotal += unitPrice * cl.quantity();
        }
        if (subtotal <= 0L) {
            throw new IllegalArgumentException("주문 금액이 유효하지 않습니다.");
        }

        boolean offerCheckout = containsClientOfferSku(pricedLines);
        if (offerCheckout && !hasRequiredConsents(request)) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_REQUIRED_CONSENTS);
        }

        Optional<ShopClientOrder> reusable = findReusableOpenOrder(
                tenantId, clientUserId, buyNow, cartLines, subtotal, request);
        if (reusable.isPresent()) {
            if (offerCheckout) {
                stampRequiredConsents(reusable.get());
                shopClientOrderRepository.save(reusable.get());
            }
            log.info(
                    "체크아웃 재결제 — 같은 내용의 미결제 주문 재사용: tenantId={}, orderPublicId={}",
                    tenantId,
                    reusable.get().getPublicId());
            return toCheckoutResponse(reusable.get());
        }

        EffectivePointTenantPolicies policies = pointTenantPolicyService.getEffectivePoliciesTyped(tenantId);
        long requestedPoints = Math.max(0L, request.getPointsToRedeemMinor());
        validateRedeemRequest(subtotal, requestedPoints, policies);

        var balance = clientPointWalletService.getBalance(tenantId, clientUserId);
        long maxPoints = Math.min(subtotal, balance.getAvailableMinor());
        if (policies.maxRedeemPerOrderMinor() > 0L) {
            maxPoints = Math.min(maxPoints, policies.maxRedeemPerOrderMinor());
        }
        long points = Math.min(requestedPoints, maxPoints);
        if (requestedPoints > 0L && requestedPoints > points) {
            throw new IllegalArgumentException("사용 가능한 포인트가 부족합니다.");
        }

        long cashDue = subtotal - points;
        if (cashDue == 0L && points > 0L && !policies.allowPointsOnly()) {
            throw new IllegalArgumentException("포인트만으로 결제할 수 없습니다. 카드 결제를 이용해 주세요.");
        }
        if (points > 0L && cashDue > 0L && !policies.allowPgMix()) {
            throw new IllegalArgumentException(
                    "포인트와 카드 결제를 동시에 사용할 수 없습니다. 포인트 전액 또는 카드 전액으로 결제해 주세요.");
        }
        if (cashDue > 0L && cashDue < ShopCheckoutConstants.MIN_CASH_FOR_PAYMENT_GATEWAY) {
            throw new IllegalArgumentException(ShopCheckoutConstants.msgCashBelowMinPayment());
        }

        boolean hasConsultation = cartLines.stream()
                .map(CheckoutLine::sku)
                .anyMatch(ClientShopCheckoutServiceImpl::isConsultationSku);
        List<ConsultantClientMapping> activeMappings = hasConsultation
                ? clientShopConsultantMappingService.listActiveMappings(tenantId, clientUserId)
                : List.of();
        for (CheckoutLine cl : cartLines) {
            if (isConsultationSku(cl.sku())) {
                requireNotMonthlySubscription(tenantId, cl.sku());
                requireConsultationVisibleForClient(tenantId, cl.sku(), activeMappings);
            }
        }
        boolean hasUnboundConsultation = cartLines.stream()
                .map(CheckoutLine::sku)
                .anyMatch(ClientShopCheckoutServiceImpl::isUnboundConsultationSku);
        Long consultationMappingId = hasUnboundConsultation
                ? resolveConsultationMappingIdForCheckout(tenantId, request, cartLines, activeMappings)
                : null;

        List<Long> lineMappingIds = new ArrayList<>();
        for (PricedCartLine priced : pricedLines) {
            ShopCatalogSku sku = priced.line().sku();
            Long lineMappingId = null;
            if (isBoundConsultationSku(sku)) {
                lineMappingId = resolveBoundConsultantMappingId(
                        activeMappings,
                        sku.getConsultantId(),
                        request.getConsultantClientMappingId(),
                        priced.offer().title());
            } else if (isConsultationSku(sku)) {
                lineMappingId = consultationMappingId;
            }
            if (isConsultationSku(sku) && lineMappingId == null) {
                throw new IllegalArgumentException(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE);
            }
            lineMappingIds.add(lineMappingId);
        }

        String publicId = UUID.randomUUID().toString();
        ShopClientOrder order = ShopClientOrder.builder()
                .publicId(publicId)
                .clientId(clientUserId)
                .status(ShopClientOrderStatus.CREATED)
                .subtotalMinor(subtotal)
                .pointsRedeemMinor(points)
                .cashDueMinor(cashDue)
                .checkoutIdempotencyKey(request.getIdempotencyKey())
                .checkoutSource(buyNow
                        ? ShopCheckoutConstants.CHECKOUT_SOURCE_BUY_NOW
                        : ShopCheckoutConstants.CHECKOUT_SOURCE_CART)
                .consentPurchase(offerCheckout)
                .consentUsageRefund(offerCheckout)
                .consentThirdParty(offerCheckout)
                .build();
        order.setTenantId(tenantId);
        order = shopClientOrderRepository.save(order);

        int lineNo = 1;
        for (int i = 0; i < pricedLines.size(); i++) {
            PricedCartLine priced = pricedLines.get(i);
            CheckoutLine cl = priced.line();
            ShopCatalogSku sku = cl.sku();
            ShopCatalogOffer offer = priced.offer();
            long lineTotal = priced.unitPriceMinor() * cl.quantity();
            Long lineMappingId = lineMappingIds.get(i);
            if (isConsultationSku(sku) && lineMappingId != null) {
                // 회기권 라인은 체크아웃 시점부터 월 정액 id 를 가리키지 않는다.
                lineMappingId = ensureSessionPassMappingIdForConsultationLine(
                        tenantId,
                        publicId,
                        lineMappingId,
                        activeMappings,
                        offer,
                        sku,
                        lineTotal);
            }
            ShopClientOrderLine ol = ShopClientOrderLine.builder()
                    .clientOrder(order)
                    .lineNo(lineNo++)
                    .sku(sku)
                    .skuCodeSnapshot(sku.getSkuCode())
                    .titleSnapshot(offer.title())
                    .unitPriceMinor(priced.unitPriceMinor())
                    .sessionCountSnapshot(offer.sessionCount())
                    .validityMonthsSnapshot(sku.getValidityMonths())
                    .quantity(cl.quantity())
                    .lineTotalMinor(lineTotal)
                    .consultantClientMappingId(lineMappingId)
                    .build();
            ol.setTenantId(tenantId);
            shopClientOrderLineRepository.save(ol);
        }

        if (points > 0L) {
            clientPointWalletService.hold(
                    tenantId,
                    clientUserId,
                    publicId,
                    points,
                    ShopCheckoutConstants.pointHoldKey(request.getIdempotencyKey()));
        }

        if (cashDue == 0L) {
            markOrderPaidAndCommitPoints(tenantId, order);
        }

        // 장바구니 비우기는 PAID 이행 경로(markOrderPaidAndCommitPoints)에서만 수행.
        // PG 대기(CREATED/PENDING_PAYMENT) 주문은 결제 실패·뒤로가기 시 카트가 유지되어야 한다.
        // 바로 구매(BUY_NOW) 주문은 장바구니를 읽지도 비우지도 않는다.
        ShopClientOrder refreshed = shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, publicId).orElse(order);
        return toCheckoutResponse(refreshed);
    }

    /**
     * 같은 장바구니 내용(또는 같은 바로 구매 상품)으로 이미 만든 미결제 주문을 찾는다.
     * <p>재결제 버튼마다 새 주문이 쌓이지 않게 한다. {@code PENDING_PAYMENT} 는 그대로 재사용하고,
     * {@code CREATED} 는 포인트 hold 가 없을 때만(실패 후 hold 해제된 주문 재사용 금지) 재사용한다.
     * 사용자 취소로 {@code CANCELLED} 된 주문은 대상이 아니므로 그 뒤에는 새 주문을 만든다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param clientUserId 내담자 ID
     * @param buyNow 바로 구매 여부
     * @param lines 이번 체크아웃 라인
     * @param subtotal 이번 상품 금액
     * @param request 체크아웃 요청 (포인트·배정)
     * @return 재사용할 주문 (없으면 empty)
     */
    private Optional<ShopClientOrder> findReusableOpenOrder(
            String tenantId,
            Long clientUserId,
            boolean buyNow,
            List<CheckoutLine> lines,
            long subtotal,
            ShopCheckoutRequest request) {
        String source = buyNow
                ? ShopCheckoutConstants.CHECKOUT_SOURCE_BUY_NOW
                : ShopCheckoutConstants.CHECKOUT_SOURCE_CART;
        long requestedPoints = Math.max(0L, request.getPointsToRedeemMinor());
        List<ShopClientOrder> candidates = shopClientOrderRepository.findOpenOrdersByTenantAndClient(
                tenantId,
                clientUserId,
                List.of(ShopClientOrderStatus.CREATED, ShopClientOrderStatus.PENDING_PAYMENT));
        for (ShopClientOrder candidate : candidates) {
            if (!source.equals(candidate.getCheckoutSource())
                    || candidate.getSubtotalMinor() == null
                    || candidate.getSubtotalMinor() != subtotal
                    || candidate.getPointsRedeemMinor() == null
                    || candidate.getPointsRedeemMinor() != requestedPoints) {
                continue;
            }
            if (candidate.getStatus() == ShopClientOrderStatus.CREATED && candidate.getPointsRedeemMinor() > 0L) {
                continue;
            }
            List<ShopClientOrderLine> candidateLines =
                    shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(
                            candidate.getId());
            if (sameCheckoutLines(lines, candidateLines, request.getConsultantClientMappingId())) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /**
     * SKU·수량이 같고, 요청에 배정 id 가 있으면 상담사 미지정 상담 라인의 배정도 같은지.
     *
     * @param lines 이번 체크아웃 라인
     * @param candidateLines 기존 주문 라인
     * @param requestedMappingId 요청 배정 id (null 허용)
     * @return 같은 내용이면 true
     */
    private static boolean sameCheckoutLines(
            List<CheckoutLine> lines, List<ShopClientOrderLine> candidateLines, Long requestedMappingId) {
        if (candidateLines == null || candidateLines.size() != lines.size()) {
            return false;
        }
        Map<String, Integer> wanted = new HashMap<>();
        for (CheckoutLine line : lines) {
            wanted.merge(line.sku().getSkuCode(), line.quantity(), Integer::sum);
        }
        for (ShopClientOrderLine existing : candidateLines) {
            Integer qty = wanted.remove(existing.getSkuCodeSnapshot());
            if (qty == null || existing.getQuantity() == null || qty.intValue() != existing.getQuantity()) {
                return false;
            }
            if (requestedMappingId != null
                    && isUnboundConsultationSku(existing.getSku())
                    && !requestedMappingId.equals(existing.getConsultantClientMappingId())) {
                return false;
            }
        }
        return wanted.isEmpty();
    }

    /**
     * 장바구니 라인을 체크아웃 라인으로 읽는다.
     *
     * @param tenantId 테넌트 ID
     * @param clientUserId 내담자 ID
     * @return 체크아웃 라인
     * @throws IllegalArgumentException 장바구니가 비었을 때
     */
    private List<CheckoutLine> loadCartCheckoutLines(String tenantId, Long clientUserId) {
        ShopCart cart = shopCartRepository.findByTenantIdAndClientId(tenantId, clientUserId)
                .orElseThrow(() -> new IllegalArgumentException("장바구니가 비어 있습니다."));
        List<ShopCartLine> lines = shopCartLineRepository.findByCart_IdAndIsDeletedFalse(cart.getId());
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("장바구니가 비어 있습니다.");
        }
        return lines.stream()
                .map(cl -> new CheckoutLine(cl.getSku(), cl.getQuantity()))
                .toList();
    }

    /**
     * 바로 구매 라인을 체크아웃 라인으로 만든다. 장바구니는 읽지 않는다.
     * 검증은 장바구니 저장({@code ClientShopCartServiceImpl#replaceCart})과 같다.
     *
     * @param tenantId 테넌트 ID
     * @param clientUserId 주문하는 내담자 users.id
     * @param requested 요청 라인 (한 SKU)
     * @return 체크아웃 라인 1개
     * @throws IllegalArgumentException SKU 가 없거나 둘 이상·수량 범위 밖·판매 중 아님
     */
    private List<CheckoutLine> resolveBuyNowLines(
            String tenantId, Long clientUserId, List<ShopCartLineRequest> requested) {
        String skuCode = null;
        int quantity = 0;
        for (ShopCartLineRequest line : requested) {
            String code = line == null || line.getSkuCode() == null ? "" : line.getSkuCode().trim();
            if (code.isEmpty()) {
                throw new IllegalArgumentException(ShopCheckoutConstants.MSG_BUY_NOW_INVALID_SKU);
            }
            if (skuCode != null && !skuCode.equals(code)) {
                throw new IllegalArgumentException(ShopCheckoutConstants.MSG_BUY_NOW_SINGLE_SKU_REQUIRED);
            }
            skuCode = code;
            quantity += line.getQuantity();
        }
        if (skuCode == null) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_BUY_NOW_SINGLE_SKU_REQUIRED);
        }
        if (quantity < 1 || quantity > ShopCheckoutConstants.MAX_LINE_QUANTITY) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_BUY_NOW_INVALID_QUANTITY);
        }
        ShopCatalogSku sku = shopOrderableSkuService.findOrderableForClient(tenantId, skuCode, clientUserId)
                .orElseThrow(() -> new IllegalArgumentException(ShopCheckoutConstants.MSG_BUY_NOW_INVALID_SKU));
        return List.of(new CheckoutLine(sku, quantity));
    }

    /**
     * 상품에 묶인 상담사와 같은 활성 배정의 mapping id.
     * 다른 상담사 배정이 같이 있어도 그 상담사를 고르지 않는다.
     * 요청 id 가 월 정액이고 같은 상담사에 회기권이 있으면 회기권을 고른다.
     *
     * @param eligible 내담자 활성 배정
     * @param consultantId 상품의 상담사 users.id
     * @param requestedMappingId 결제 요청의 배정 id. 같은 상담사일 때만 사용
     * @param offerTitle 상품 제목
     * @return 배정 id. 없으면 null
     */
    private static Long resolveBoundConsultantMappingId(
            List<ConsultantClientMapping> eligible,
            Long consultantId,
            Long requestedMappingId,
            String offerTitle) {
        if (eligible == null || consultantId == null) {
            return null;
        }
        List<ConsultantClientMapping> forConsultant = eligible.stream()
                .filter(mapping -> mapping.getConsultant() != null
                        && consultantId.equals(mapping.getConsultant().getId()))
                .toList();
        if (requestedMappingId != null) {
            for (ConsultantClientMapping mapping : forConsultant) {
                if (requestedMappingId.equals(mapping.getId())) {
                    return preferSessionPassWhenRequestedMonthly(
                            mapping, forConsultant, offerTitle == null ? List.of() : List.of(offerTitle), true);
                }
            }
        }
        if (forConsultant.isEmpty()) {
            return null;
        }
        List<String> titles = StringUtils.hasText(offerTitle) ? List.of(offerTitle) : List.of();
        ConsultantClientMapping best = ShopConsultantMappingBindUtil.resolveBestMappingForConsultant(
                forConsultant, titles);
        if (best == null) {
            best = ShopConsultantMappingBindUtil.resolveBestMappingForConsultant(forConsultant, List.of());
        }
        return best != null ? best.getId() : null;
    }

    /**
     * 요청 배정이 월 정액이고 같은 상담사에 회기권이 있으면 회기권을 고른다.
     * 회기권이 없으면 월 정액 id 를 상담사 연결용으로 유지한다.
     *
     * @param requested 요청된 eligible 배정
     * @param forConsultant 같은 상담사 배정
     * @param titles 상품 제목
     * @param retryWithoutTitles 제목 불일치 시 제목 없이 다시 고를지
     * @return 라인에 붙일 배정 id
     */
    private static Long preferSessionPassWhenRequestedMonthly(
            ConsultantClientMapping requested,
            List<ConsultantClientMapping> forConsultant,
            List<String> titles,
            boolean retryWithoutTitles) {
        if (requested == null) {
            return null;
        }
        if (!requested.isMonthlySubscription()) {
            return requested.getId();
        }
        boolean hasSessionPass = forConsultant.stream()
                .anyMatch(mapping -> mapping != null && !mapping.isMonthlySubscription());
        if (!hasSessionPass) {
            return requested.getId();
        }
        List<String> cartTitles = titles == null ? List.of() : titles;
        ConsultantClientMapping best = ShopConsultantMappingBindUtil.resolveBestMappingForConsultant(
                forConsultant, cartTitles);
        if (best == null && retryWithoutTitles) {
            best = ShopConsultantMappingBindUtil.resolveBestMappingForConsultant(forConsultant, List.of());
        }
        return best != null ? best.getId() : null;
    }

    /**
     * 회기권 주문 라인이 월 정액 id 를 가리키지 않게, 필요하면 PENDING 회기권을 spawn 한다.
     * 이행·환불·입금확인이 월 정액 금액·회기·수입에 손대지 않도록 체크아웃에서 한 번만 고친다.
     *
     * @param tenantId 테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @param mappingId 해석된 배정 id
     * @param activeMappings 체크아웃 eligible 배정
     * @param offer 카탈로그 오퍼
     * @param sku 상담 SKU
     * @param lineTotalMinor 라인 합계
     * @return 라인에 붙일 회기권(또는 기존 비월정액) 배정 id
     */
    private Long ensureSessionPassMappingIdForConsultationLine(
            String tenantId,
            String orderPublicId,
            Long mappingId,
            List<ConsultantClientMapping> activeMappings,
            ShopCatalogOffer offer,
            ShopCatalogSku sku,
            long lineTotalMinor) {
        ConsultantClientMapping link = null;
        if (activeMappings != null) {
            for (ConsultantClientMapping mapping : activeMappings) {
                if (mapping != null && mappingId.equals(mapping.getId())) {
                    link = mapping;
                    break;
                }
            }
        }
        if (link == null) {
            link = consultantClientMappingRepository.findByTenantIdAndId(tenantId, mappingId).orElse(null);
        }
        if (link == null || !link.isMonthlySubscription()) {
            return mappingId;
        }
        if (link.getConsultant() == null || link.getClient() == null) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE);
        }
        int sessions = offer != null && offer.sessionCount() > 0
                ? offer.sessionCount()
                : (sku.getSessionCount() != null ? sku.getSessionCount() : 0);
        if (sessions < ShopSessionCountConstants.MIN_CONSULTATION_SESSION_COUNT) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        }
        String packageName = offer != null && StringUtils.hasText(offer.title())
                ? offer.title().trim()
                : (StringUtils.hasText(sku.getTitle()) ? sku.getTitle().trim() : link.getPackageName());
        String packageCode = StringUtils.hasText(sku.getSourcePackageCode())
                ? sku.getSourcePackageCode().trim()
                : null;
        long packagePrice = Math.max(0L, lineTotalMinor);
        ConsultantClientMapping reused = findCheckoutSpawnedSessionPass(
                tenantId, link, orderPublicId);
        if (reused != null) {
            return reused.getId();
        }
        ConsultantClientMappingCreateRequest request = ConsultantClientMappingCreateRequest.builder()
                .consultantId(link.getConsultant().getId())
                .clientId(link.getClient().getId())
                .status(MappingStatus.PENDING_PAYMENT.name())
                .paymentStatus(PaymentStatus.PENDING.name())
                .totalSessions(sessions)
                .remainingSessions(0)
                .packageName(packageName)
                .packageCode(packageCode)
                .packagePrice(packagePrice)
                .paymentAmount(packagePrice)
                .notes(ShopCheckoutConstants.NOTES_SPAWN_SESSION_PASS_FROM_MONTHLY
                        + " — monthlyMappingId="
                        + link.getId()
                        + ", "
                        + ShopCheckoutConstants.NOTES_SPAWN_ORDER_PUBLIC_ID_PREFIX
                        + orderPublicId)
                .build();
        ConsultantClientMapping created = adminService.createSessionPassMappingWithoutAutoTerminate(request);
        log.info(
                "Checkout spawned session-pass from monthly link: tenantId={}, monthlyMappingId={}, newMappingId={}, orderPublicId={}",
                tenantId,
                link.getId(),
                created.getId(),
                orderPublicId);
        return created.getId();
    }

    private ConsultantClientMapping findCheckoutSpawnedSessionPass(
            String tenantId, ConsultantClientMapping monthlyLink, String orderPublicId) {
        if (!StringUtils.hasText(orderPublicId)
                || monthlyLink.getConsultant() == null
                || monthlyLink.getClient() == null) {
            return null;
        }
        String marker = ShopCheckoutConstants.NOTES_SPAWN_ORDER_PUBLIC_ID_PREFIX + orderPublicId.trim();
        List<ConsultantClientMapping> pair = consultantClientMappingRepository
                .findByTenantIdAndConsultantAndClient(
                        tenantId, monthlyLink.getConsultant(), monthlyLink.getClient());
        if (pair == null || pair.isEmpty()) {
            return null;
        }
        for (ConsultantClientMapping candidate : pair) {
            if (candidate == null || candidate.isMonthlySubscription() || candidate.getNotes() == null) {
                continue;
            }
            if (candidate.getNotes().contains(marker)
                    && candidate.getNotes().contains(ShopCheckoutConstants.NOTES_SPAWN_SESSION_PASS_FROM_MONTHLY)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * 카테고리가 비어 있는 SKU도 상담 상품으로 본다(카탈로그 노출 규칙과 동일, 매핑 가드 우회 방지).
     */
    private static boolean isConsultationSku(ShopCatalogSku sku) {
        if (sku == null) {
            return false;
        }
        String category = sku.getCatalogCategory();
        return !StringUtils.hasText(category) || ShopCatalogCategory.CONSULTATION.equals(category);
    }

    private static boolean isBoundConsultationSku(ShopCatalogSku sku) {
        return isConsultationSku(sku) && sku.getConsultantId() != null;
    }

    private static boolean isUnboundConsultationSku(ShopCatalogSku sku) {
        return isConsultationSku(sku) && sku.getConsultantId() == null;
    }

    /**
     * 카탈로그 노출 규칙({@code ShopCatalogClientVisibility})과 같은 조건으로 상담 상품 구매 가능 여부를 재검사한다.
     *
     * @param tenantId 테넌트 ID
     * @param sku 상담 SKU
     * @param activeMappings 같은 테넌트 내담자 활성 매핑
     * @throws IllegalArgumentException 쓸 수 있는 활성 상담사 매핑이 없을 때
     */
    private void requireConsultationVisibleForClient(
            String tenantId, ShopCatalogSku sku, List<ConsultantClientMapping> activeMappings) {
        if (activeMappings == null || activeMappings.isEmpty()
                || !clientShopCatalogService.isVisibleForClientMappings(tenantId, sku, activeMappings)) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE);
        }
    }

    /**
     * 월 정액 상품은 결제 후 이행 단계에서 거절되므로 주문·결제 전에 막는다.
     *
     * @param tenantId 테넌트 ID
     * @param sku 상담 SKU
     * @throws IllegalArgumentException 월 정액 패키지에 연결된 SKU 일 때
     */
    private void requireNotMonthlySubscription(String tenantId, ShopCatalogSku sku) {
        if (sku != null && shopCatalogPackageOfferResolver.isMonthlySubscription(
                tenantId, sku.getSourcePackageCode())) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_ONLINE_PURCHASE_NOT_ALLOWED);
        }
    }

    /**
     * 결제 준비 전 상담 라인 매핑 재확인.
     * 일반 몰과 지정 상품 모두 {@link #isConsultationSku} 로 본다.
     * 명시적 상담 카테고리와 비어 있는 카테고리가 여기에 들어간다.
     * 지정 상품 전용 동의·유효성 검사는 {@link #requireAssignedOfferPaymentGate} 에 둔다.
     *
     * @param tenantId 테넌트 ID
     * @param clientUserId 내담자 ID
     * @param order 결제할 주문
     * @throws IllegalArgumentException 상담 라인에 쓸 활성 매핑이 없거나 월 정액 상품일 때
     */
    private void requireConsultationMappingsForPayment(String tenantId, Long clientUserId, ShopClientOrder order) {
        List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                .findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId());
        if (lines == null || lines.isEmpty()) {
            return;
        }
        List<ShopClientOrderLine> consultationLines = lines.stream()
                .filter(line -> isConsultationSku(line.getSku()))
                .toList();
        if (consultationLines.isEmpty()) {
            return;
        }
        consultationLines.forEach(line -> requireNotMonthlySubscription(tenantId, line.getSku()));
        List<Long> activeIds = clientShopConsultantMappingService.listActiveMappings(tenantId, clientUserId)
                .stream()
                .map(ConsultantClientMapping::getId)
                .toList();
        for (ShopClientOrderLine line : consultationLines) {
            Long mappingId = line.getConsultantClientMappingId();
            if (mappingId == null || !activeIds.contains(mappingId)) {
                throw new IllegalArgumentException(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_REQUIRED_FOR_PURCHASE);
            }
        }
    }

    /**
     * 체크아웃 시 CONSULTATION 라인에 붙일 매핑 ID.
     *
     * <p>요청 오버라이드 우선. 요청 id 가 월 정액이고 같은 상담사에 회기권이 있으면 회기권을 고른다.
     * 회기권이 없으면 월 정액 id 를 상담사 연결용으로 유지한다.
     * 없으면 distinct 상담사 1명이면 장바구니 상품명으로 최적 매핑 자동.
     * distinct 상담사 2명 이상이면 선택 필수.
     * 상품에 상담사 id 가 있으면 {@link #resolveBoundConsultantMappingId} 가 그 배정만 쓴다.</p>
     */
    private Long resolveConsultationMappingIdForCheckout(
            String tenantId,
            ShopCheckoutRequest request,
            List<CheckoutLine> cartLines,
            List<ConsultantClientMapping> eligible) {
        List<Long> activeIds = eligible.stream().map(ConsultantClientMapping::getId).toList();
        if (request.getConsultantClientMappingId() != null) {
            Long requested = request.getConsultantClientMappingId();
            if (!activeIds.contains(requested)) {
                throw new IllegalArgumentException(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_INVALID);
            }
            ConsultantClientMapping requestedMapping = eligible.stream()
                    .filter(mapping -> requested.equals(mapping.getId()))
                    .findFirst()
                    .orElse(null);
            if (requestedMapping == null || !requestedMapping.isMonthlySubscription()) {
                return requested;
            }
            String key = ShopConsultantMappingBindUtil.consultantDistinctKey(requestedMapping);
            List<ConsultantClientMapping> forConsultant = eligible.stream()
                    .filter(mapping -> ShopConsultantMappingBindUtil.consultantDistinctKey(mapping).equals(key))
                    .toList();
            List<String> cartTitles = resolveCartConsultationTitles(tenantId, cartLines);
            return preferSessionPassWhenRequestedMonthly(
                    requestedMapping, forConsultant, cartTitles, false);
        }
        if (activeIds.isEmpty()) {
            return null;
        }
        List<String> cartTitles = resolveCartConsultationTitles(tenantId, cartLines);
        long distinctConsultants = ShopConsultantMappingBindUtil.countDistinctConsultantKeys(eligible);
        if (distinctConsultants == 1L) {
            String key = ShopConsultantMappingBindUtil.consultantDistinctKey(eligible.get(0));
            List<ConsultantClientMapping> forConsultant = eligible.stream()
                    .filter(m -> ShopConsultantMappingBindUtil.consultantDistinctKey(m).equals(key))
                    .toList();
            ConsultantClientMapping best = ShopConsultantMappingBindUtil.resolveBestMappingForConsultant(
                    forConsultant, cartTitles);
            // score==0(제목 불일치) → null — ACTIVE 임의 선택 금지(fail-closed)
            return best != null ? best.getId() : null;
        }
        if (distinctConsultants >= 2L) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_SELECTION_REQUIRED);
        }
        if (distinctConsultants >= 2L) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_CONSULTANT_MAPPING_SELECTION_REQUIRED);
        }
        return null;
    }

    /**
     * 장바구니 상담 SKU 제목 목록.
     *
     * @param tenantId 테넌트 ID
     * @param cartLines 체크아웃 라인
     * @return trim 된 제목
     */
    private List<String> resolveCartConsultationTitles(String tenantId, List<CheckoutLine> cartLines) {
        return cartLines.stream()
                .map(CheckoutLine::sku)
                .filter(ClientShopCheckoutServiceImpl::isConsultationSku)
                .map(sku -> resolveOffer(tenantId, sku).title())
                .filter(StringUtils::hasText)
                .map(String::trim)
                .toList();
    }

    private static void validateRedeemRequest(
            long subtotalMinor, long requestedPointsMinor, EffectivePointTenantPolicies policies) {
        if (requestedPointsMinor <= 0L) {
            return;
        }
        if (policies.minOrderForRedeemMinor() > 0L && subtotalMinor < policies.minOrderForRedeemMinor()) {
            throw new IllegalArgumentException(
                    "포인트 사용 가능 최소 주문 금액은 "
                            + policies.minOrderForRedeemMinor()
                            + "원입니다.");
        }
        if (policies.maxRedeemPerOrderMinor() > 0L && requestedPointsMinor > policies.maxRedeemPerOrderMinor()) {
            throw new IllegalArgumentException(
                    "주문당 최대 사용 포인트는 "
                            + policies.maxRedeemPerOrderMinor()
                            + "원입니다.");
        }
    }

    private void clearCartLines(String tenantId, Long clientUserId) {
        shopCartRepository.findByTenantIdAndClientId(tenantId, clientUserId)
                .ifPresent(c -> shopCartLineRepository.hardDeleteByCartId(c.getId()));
    }

    private ShopCheckoutResponse toCheckoutResponse(ShopClientOrder o) {
        String next;
        if (o.getStatus() == ShopClientOrderStatus.PAID) {
            next = "DONE";
        } else if (o.getCashDueMinor() > 0L) {
            next = "PAYMENT";
        } else {
            next = "DONE";
        }
        return ShopCheckoutResponse.builder()
                .orderPublicId(o.getPublicId())
                .status(o.getStatus())
                .subtotalMinor(o.getSubtotalMinor())
                .pointsRedeemMinor(o.getPointsRedeemMinor())
                .cashDueMinor(o.getCashDueMinor())
                .nextStep(next)
                .build();
    }

    @Override
    @Transactional
    public ShopPreparePaymentResponse preparePayment(
            String tenantId,
            Long clientUserId,
            String orderPublicId,
            ShopPreparePaymentRequest request) {

        ShopClientOrder order = shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId)
                .orElseThrow(() -> new IllegalArgumentException("주문을 찾을 수 없습니다."));
        if (!order.getClientId().equals(clientUserId)) {
            throw new IllegalArgumentException("주문에 접근할 수 없습니다.");
        }

        ShopClientOrderStatus status = order.getStatus();
        if (status != ShopClientOrderStatus.CREATED
                && status != ShopClientOrderStatus.PENDING_PAYMENT
                && status != ShopClientOrderStatus.EXPIRED) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_PREPARE_INVALID_ORDER_STATUS);
        }
        if (order.getCashDueMinor() == 0L) {
            throw new IllegalArgumentException("현금 결제 금액이 없는 주문입니다.");
        }
        if (order.getCashDueMinor() < ShopCheckoutConstants.MIN_CASH_FOR_PAYMENT_GATEWAY) {
            throw new IllegalArgumentException(ShopCheckoutConstants.msgCashBelowMinPayment());
        }
        requireConsultationMappingsForPayment(tenantId, clientUserId, order);

        User user = userRepository.findByTenantIdAndId(tenantId, clientUserId)
                .orElseThrow(() -> new IllegalStateException("사용자를 찾을 수 없습니다."));
        requireVerifiedKoreanMobileForPayment(user);
        requireAssignedOfferPaymentGate(tenantId, clientUserId, order);

        String customerEmail = resolvePaymentCustomerEmail(tenantId, user);
        String customerName = resolvePaymentCustomerName(user);

        if (status == ShopClientOrderStatus.PENDING_PAYMENT) {
            Optional<Payment> reusable = findReusablePreparePayment(tenantId, orderPublicId);
            if (reusable.isPresent()) {
                PaymentResponse pr = paymentService.getPayment(reusable.get().getPaymentId());
                return toPrepareResponse(tenantId, orderPublicId, pr, customerEmail, customerName);
            }
            // FAILED/CANCELLED/비재사용만 있거나 Payment 없음 → hold 해제·CREATED 복귀 후 createPayment 재시도
            // (MSG_PREPARE_PENDING_WITHOUT_PAYMENT 데드엔드 제거)
            log.info(
                    "preparePayment heal: PENDING_PAYMENT without reusable payment → CREATED/retry "
                            + "tenantId={}, orderPublicId={}",
                    tenantId,
                    orderPublicId);
            releaseOrderHoldOnPaymentFailure(tenantId, orderPublicId);
            order.setStatus(ShopClientOrderStatus.CREATED);
            // fall through to createPayment
        }

        if (status == ShopClientOrderStatus.EXPIRED) {
            // PortOne에 이미 발급된 paymentId 와 불일치 위험 — 새 createPayment 금지
            Payment linked = findLatestLinkedPayment(tenantId, orderPublicId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            ShopCheckoutConstants.MSG_PREPARE_EXPIRED_WITHOUT_PAYMENT));
            PaymentResponse pr = paymentService.getPayment(linked.getPaymentId());
            return toPrepareResponse(tenantId, orderPublicId, pr, customerEmail, customerName);
        }

        // CREATED(또는 PENDING heal 후): PENDING 재사용 또는 신규 createPayment → PENDING_PAYMENT
        Optional<Payment> pending = paymentRepository.findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                tenantId, orderPublicId, Payment.PaymentStatus.PENDING);
        if (pending.isPresent()) {
            PaymentResponse pr = paymentService.getPayment(pending.get().getPaymentId());
            return toPrepareResponse(tenantId, orderPublicId, pr, customerEmail, customerName);
        }

        String method = normalizePaymentMethod(request);
        String provider = normalizePaymentProvider(tenantId, request);
        String orderName = buildOrderName(order);

        @SuppressWarnings("deprecation")
        PaymentRequest paymentRequest = PaymentRequest.builder()
                .orderId(orderPublicId)
                .amount(BigDecimal.valueOf(order.getCashDueMinor()))
                .method(method)
                .provider(provider)
                .payerId(clientUserId)
                .recipientId(null)
                .branchId(null)
                .orderName(orderName)
                .customerEmail(customerEmail)
                .customerName(customerName)
                .description("Shop order " + orderPublicId)
                .build();

        PaymentResponse pr = paymentService.createPayment(paymentRequest);
        order.setStatus(ShopClientOrderStatus.PENDING_PAYMENT);
        shopClientOrderRepository.save(order);
        return toPrepareResponse(tenantId, orderPublicId, pr, customerEmail, customerName);
    }

    /**
     * PENDING_PAYMENT prepare 재사용 — PENDING 우선, 없으면 주문 연결 최신 updatable IAMPORT.
     *
     * @param tenantId      테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @return 재사용 Payment (없으면 empty)
     */
    private Optional<Payment> findReusablePreparePayment(String tenantId, String orderPublicId) {
        Optional<Payment> pending = paymentRepository
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        tenantId, orderPublicId, Payment.PaymentStatus.PENDING);
        if (pending.isPresent()) {
            return pending;
        }
        return findLatestUpdatableIamportPayment(tenantId, orderPublicId);
    }

    /**
     * 주문에 연결된 최신 updatable IAMPORT Payment (PENDING / PROCESSING / EXPIRED).
     *
     * @param tenantId      테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @return Payment (없으면 empty)
     */
    private Optional<Payment> findLatestUpdatableIamportPayment(String tenantId, String orderPublicId) {
        return paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(tenantId, orderPublicId)
                .stream()
                .filter(p -> p.getProvider() == Payment.PaymentProvider.IAMPORT)
                .filter(p -> isUpdatablePreparePaymentStatus(p.getStatus()))
                .max(Comparator.comparing(Payment::getId, Comparator.nullsLast(Long::compareTo)));
    }

    /**
     * prepare 재사용 가능한 Payment 상태인지 여부.
     *
     * @param status 결제 상태
     * @return updatable 이면 true
     */
    private static boolean isUpdatablePreparePaymentStatus(Payment.PaymentStatus status) {
        return status == Payment.PaymentStatus.PENDING
                || status == Payment.PaymentStatus.PROCESSING
                || status == Payment.PaymentStatus.EXPIRED;
    }

    /**
     * 주문에 연결된 최신 Payment (상태 무관, soft-delete 제외).
     *
     * @param tenantId      테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @return Payment (없으면 empty)
     */
    private Optional<Payment> findLatestLinkedPayment(String tenantId, String orderPublicId) {
        return paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(tenantId, orderPublicId)
                .stream()
                .max(Comparator.comparing(Payment::getId, Comparator.nullsLast(Long::compareTo)));
    }

    private static String buildOrderName(ShopClientOrder order) {
        String raw = "주문-" + order.getPublicId();
        return raw.length() <= 100 ? raw : raw.substring(0, 100);
    }

    /**
     * PG customer.email — 실이메일이 있으면 그대로, 없으면 전화+테넌트 합성 SSOT.
     * 사용자에게 이메일 입력을 요구하지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param user     결제 게이트 통과한 사용자
     * @return 비어 있지 않은 이메일
     */
    private String resolvePaymentCustomerEmail(String tenantId, User user) {
        if (StringUtils.hasText(user.getEmail())) {
            return user.getEmail().trim();
        }
        String digits = clientProfilePhoneVerificationService.findNormalizedPhoneDigits(user)
                .orElseThrow(() -> new IllegalArgumentException(ShopCheckoutConstants.MSG_PHONE_VERIFICATION_REQUIRED));
        String sanitized = ClientRegistrationConstants.sanitizeTenantIdForSyntheticEmailDomain(tenantId);
        return ClientRegistrationConstants.buildSyntheticEmail(digits, sanitized, 0);
    }

    /**
     * PG customerName — 이름 없으면 soft fallback.
     *
     * @param user 사용자
     * @return 표시명
     */
    private static String resolvePaymentCustomerName(User user) {
        if (StringUtils.hasText(user.getName())) {
            return user.getName().trim();
        }
        return ShopCheckoutConstants.DEFAULT_PAYMENT_CUSTOMER_NAME;
    }

    /**
     * PG prepare 전 휴대폰 OTP 소유 확인 + 유효한 한국 휴대폰 번호 fail-closed.
     * 번호 문자열만 있고 PROFILE {@code phone_otp_attempts.verified_at} 없으면 거부.
     * SNS/OAuth VERIFIED 행 ≠ 결제 verified.
     *
     * @param user 테넌트 스코프 조회된 사용자
     * @throws IllegalArgumentException 미인증·번호 없음·형식 오류
     */
    /**
     * 결제 준비에서만, 지정 상품 라인이 있으면 휴대폰 인증, 필수 약관 3종, 그리고 그 SKU 가
     * 아직 이 내담자의 활성 지정(다른 내담자·취소·비활성·이미 결제 아님)인지 다시 확인한다.
     * 일반 {@code /client/shop} 주문은 여기서 반환한다. 결제 확정에서는 호출하지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param clientUserId 결제 내담자 users.id
     * @param order 결제 준비 대상 주문
     * @throws IllegalArgumentException 동의 누락 또는 지정 상품이 더 이상 유효하지 않을 때
     */
    private void requireAssignedOfferPaymentGate(String tenantId, Long clientUserId, ShopClientOrder order) {
        List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                .findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId());
        if (lines == null || lines.isEmpty()) {
            return;
        }
        List<String> offerSkuCodes = new ArrayList<>();
        for (ShopClientOrderLine line : lines) {
            if (line == null || !ShopClientOfferSkuPolicy.isClientOfferSku(line.getSku())) {
                continue;
            }
            offerSkuCodes.add(line.getSku().getSkuCode());
        }
        if (offerSkuCodes.isEmpty()) {
            return;
        }
        User payer = userRepository.findByTenantIdAndId(tenantId, clientUserId)
                .orElseThrow(() -> new IllegalStateException("사용자를 찾을 수 없습니다."));
        requireVerifiedKoreanMobileForPayment(payer);
        if (!orderHasRequiredConsents(order)) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_REQUIRED_CONSENTS);
        }
        for (String skuCode : offerSkuCodes) {
            if (shopOrderableSkuService.findOrderableForClient(tenantId, skuCode, clientUserId).isEmpty()) {
                throw new IllegalArgumentException(ShopCheckoutConstants.MSG_ASSIGNED_OFFER_NOT_PAYABLE);
            }
        }
    }

    private static boolean containsClientOfferSku(List<PricedCartLine> pricedLines) {
        if (pricedLines == null) {
            return false;
        }
        for (PricedCartLine priced : pricedLines) {
            if (priced != null && priced.line() != null
                    && ShopClientOfferSkuPolicy.isClientOfferSku(priced.line().sku())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasRequiredConsents(ShopCheckoutRequest request) {
        return request != null
                && request.isConsentPurchase()
                && request.isConsentUsageRefund()
                && request.isConsentThirdParty();
    }

    private static boolean orderHasRequiredConsents(ShopClientOrder order) {
        return order != null
                && order.isConsentPurchase()
                && order.isConsentUsageRefund()
                && order.isConsentThirdParty();
    }

    private static void stampRequiredConsents(ShopClientOrder order) {
        order.setConsentPurchase(true);
        order.setConsentUsageRefund(true);
        order.setConsentThirdParty(true);
    }

    private void requireVerifiedKoreanMobileForPayment(User user) {
        if (!clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user)) {
            throw new IllegalArgumentException(ShopCheckoutConstants.MSG_PHONE_VERIFICATION_REQUIRED);
        }
    }

    private static String normalizePaymentMethod(ShopPreparePaymentRequest request) {
        String m = request.getPaymentMethod();
        if (m == null || m.isBlank()) {
            return PaymentConstants.METHOD_CARD;
        }
        try {
            Payment.PaymentMethod.valueOf(m);
            return m;
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("유효하지 않은 결제 방법입니다.");
        }
    }

    /**
     * 결제 대행사 정규화. 요청이 비어 있고 ACTIVE IAMPORT 가 있으면 IAMPORT, 아니면 TOSS 기본.
     *
     * @param tenantId 테넌트
     * @param request  준비 요청
     * @return provider 코드
     */
    private String normalizePaymentProvider(String tenantId, ShopPreparePaymentRequest request) {
        String p = request.getPaymentProvider();
        if (p != null && !p.isBlank()) {
            try {
                Payment.PaymentProvider.valueOf(p);
                return p;
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("유효하지 않은 결제 대행사입니다.");
            }
        }
        TenantPgConfigurationDetailResponse iamport =
                tenantPgConfigurationService.getActiveConfigurationByProvider(tenantId, PgProvider.IAMPORT);
        if (iamport != null) {
            return PaymentConstants.PROVIDER_IAMPORT;
        }
        return PaymentConstants.PROVIDER_TOSS;
    }

    private ShopPreparePaymentResponse toPrepareResponse(
            String tenantId,
            String orderPublicId,
            PaymentResponse pr,
            String customerEmail,
            String customerName) {
        String providerCode = pr.getProvider() != null ? pr.getProvider().name() : null;
        ShopPreparePaymentResponse.ShopPreparePaymentResponseBuilder builder = ShopPreparePaymentResponse.builder()
                .orderPublicId(orderPublicId)
                .paymentId(pr.getPaymentId())
                .cashAmount(pr.getAmount())
                .paymentUrl(pr.getPaymentUrl())
                .paymentStatus(pr.getStatus())
                .paymentProvider(providerCode)
                .pgReady(Boolean.FALSE)
                .customerEmail(customerEmail)
                .customerName(customerName);

        if (PaymentConstants.PROVIDER_IAMPORT.equalsIgnoreCase(providerCode)) {
            attachPortOneClientFields(tenantId, builder);
        }

        return builder.build();
    }

    private void attachPortOneClientFields(
            String tenantId, ShopPreparePaymentResponse.ShopPreparePaymentResponseBuilder builder) {
        try {
            TenantPgConfigurationDetailResponse active =
                    tenantPgConfigurationService.getActiveConfigurationByProvider(tenantId, PgProvider.IAMPORT);
            if (active == null) {
                return;
            }
            Boolean testMode = Boolean.TRUE.equals(active.getTestMode());
            String channelKey = PortOneChannelKeyResolver.resolveChannelKey(active.getSettingsJson(), testMode);
            String storeId = active.getStoreId();
            boolean ready = storeId != null && !storeId.isBlank()
                    && channelKey != null && !channelKey.isBlank();
            builder.storeId(storeId)
                    .channelKey(channelKey)
                    .testMode(testMode)
                    .paymentProvider(PaymentConstants.PROVIDER_IAMPORT)
                    .pgReady(ready);
        } catch (Exception e) {
            log.warn("포트원 prepare 응답 필드 부착 실패 tenantId={}: {}", tenantId, e.getMessage());
        }
    }

    @Override
    @Transactional
    public void cancelOrder(String tenantId, Long clientUserId, String orderPublicId) {
        ShopClientOrder order = shopClientOrderRepository.lockByTenantIdAndPublicId(tenantId, orderPublicId)
                .orElseThrow(() -> new IllegalArgumentException("주문을 찾을 수 없습니다."));
        if (!order.getClientId().equals(clientUserId)) {
            throw new IllegalArgumentException("주문에 접근할 수 없습니다.");
        }
        if (order.getStatus() != ShopClientOrderStatus.CREATED
                && order.getStatus() != ShopClientOrderStatus.PENDING_PAYMENT) {
            throw new IllegalArgumentException("취소할 수 없는 주문 상태입니다.");
        }
        releasePointsHoldIfAny(tenantId, clientUserId, orderPublicId, order.getPointsRedeemMinor());
        order.setStatus(ShopClientOrderStatus.CANCELLED);
        shopClientOrderRepository.save(order);
    }

    @Override
    @Transactional
    public boolean completeOrderOnPaymentApproved(String tenantId, String orderPublicId) {
        Optional<ShopClientOrder> orderOpt =
                shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId);
        if (orderOpt.isEmpty()) {
            return false;
        }
        ShopClientOrder order = orderOpt.get();
        if (order.getStatus() == ShopClientOrderStatus.PAID) {
            // PAID 멱등: 포인트/카트/알림은 재실행하지 않되, FAILED 이행은 fulfillPaidOrder 가 재시도한다.
            log.debug(
                    "쇼핑 주문 이미 PAID — fulfillment 재시도(멱등): tenantId={}, orderPublicId={}",
                    tenantId,
                    orderPublicId);
            fulfillPaidOrderAfterPaymentCommit(tenantId, order);
            return true;
        }
        if (order.getStatus() == ShopClientOrderStatus.CANCEL_FAILED) {
            retryMismatchedPaymentCancel(tenantId, order);
            return true;
        }
        if (ShopLatePaymentConstants.isClosedOrder(order.getStatus())) {
            // 취소·만료 주문은 되살리지 않는다 — 늦은 결제는 ShopLatePaymentRefundService 가 PG 자동 취소
            throw new ShopOrderClosedForPaymentException(orderPublicId, order.getStatus());
        }
        if (order.getStatus() != ShopClientOrderStatus.CREATED
                && order.getStatus() != ShopClientOrderStatus.PENDING_PAYMENT) {
            log.warn(
                    "PG 승인 후 PAID 전이 불가 상태: tenantId={}, orderPublicId={}, status={}",
                    tenantId,
                    orderPublicId,
                    order.getStatus());
            return true;
        }
        if (!approvedPaymentMatchesOrder(tenantId, order)) {
            return true;
        }
        markOrderPaidAndCommitPoints(tenantId, order);
        log.info("쇼핑 주문 PAID 반영: tenantId={}, orderPublicId={}", tenantId, orderPublicId);
        return true;
    }

    /**
     * 승인된 결제 건이 있으면 금액과 주문 번호만 맞는지 본다.
     * 승인 건이 없으면(포인트 전액 등) 기존 확정으로 넘어간다.
     * 불일치면 PortOne 전액 취소와 단일 환불로 금액을 되돌리고 주문을 취소한다.
     *
     * @param tenantId 테넌트 ID
     * @param order 확정 대상 주문
     * @return 금액·주문이 맞아 PAID 로 가도 되면 true
     */
    private boolean approvedPaymentMatchesOrder(String tenantId, ShopClientOrder order) {
        Optional<Payment> approved = paymentRepository
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        tenantId, order.getPublicId(), Payment.PaymentStatus.APPROVED);
        if (approved.isEmpty()) {
            return true;
        }
        Payment payment = approved.get();
        boolean orderMatch = order.getPublicId() != null && order.getPublicId().equals(payment.getOrderId());
        if (orderMatch && ShopPaymentApprovalPolicy.amountMatchesOrder(payment, order)) {
            return true;
        }
        cancelMismatchedApprovedPayment(tenantId, order, payment);
        return false;
    }

    /**
     * {@code CANCEL_FAILED} 재진입. 이미 취소된 결제는 성공으로 보고 환불은 한 번만 한다.
     * 한도를 넘기면 취소 API 를 다시 부르지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param order 수동 확인 상태의 주문
     */
    private void retryMismatchedPaymentCancel(String tenantId, ShopClientOrder order) {
        Payment payment = resolveLatestPayment(tenantId, order.getPublicId()).orElse(null);
        if (payment == null) {
            return;
        }
        cancelMismatchedApprovedPayment(tenantId, order, payment);
    }

    /**
     * 승인 금액·주문 불일치 안전망.
     * PortOne 상태를 먼저 보고, 이미 취소됐으면 취소 API 를 다시 부르지 않는다.
     * 환불은 결제 건이 아직 환불 전이 아닐 때 한 번만 호출한다.
     * 취소 API 가 실패하면 주문을 {@code CANCEL_FAILED} 로 두고 관리자에게 한 번 알린다.
     * 재시도는 한도까지만 하고, 한도를 넘기면 취소 API 를 다시 부르지 않는다.
     * 로그·알림에는 내담자 ID 와 주문 번호만 남긴다.
     *
     * @param tenantId 테넌트 ID
     * @param order 취소할 주문
     * @param payment 금액 또는 주문이 어긋난 결제
     */
    private void cancelMismatchedApprovedPayment(String tenantId, ShopClientOrder order, Payment payment) {
        cancelMismatchedApprovedPayment(tenantId, order, payment, null);
    }

    private void cancelMismatchedApprovedPayment(
            String tenantId, ShopClientOrder order, Payment payment, BigDecimal actualPaidAmount) {
        Long clientId = order.getClientId();
        String orderPublicId = order.getPublicId();
        if (payment.getStatus() == Payment.PaymentStatus.REFUNDED
                || portOneAlreadyCancelled(tenantId, payment)) {
            finishMismatchCancel(tenantId, order, payment, actualPaidAmount);
            return;
        }
        int maxAttempts = portOneV2PaymentVerifyService.transientStatusMaxAttempts();
        int attempts = mismatchCancelAttempts(payment);
        if (attempts >= maxAttempts) {
            markCancelFailed(tenantId, order, clientId, orderPublicId);
            return;
        }
        boolean cancelled = portOneV2PaymentCancelService.cancelPayment(
                tenantId, payment.getPaymentId(), ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);
        if (!cancelled) {
            int next = attempts + 1;
            payment.setFailureReason(ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_ATTEMPT_PREFIX + next);
            paymentRepository.save(payment);
            log.error(
                    "결제 확정 불일치 자동 취소 실패 clientId={} orderPublicId={}",
                    clientId,
                    orderPublicId);
            markCancelFailed(tenantId, order, clientId, orderPublicId);
            return;
        }
        finishMismatchCancel(tenantId, order, payment, actualPaidAmount);
    }

    private boolean portOneAlreadyCancelled(String tenantId, Payment payment) {
        if (payment.getPaymentId() == null) {
            return false;
        }
        return portOneV2PaymentVerifyService.isCancelledOrPartialCancelled(tenantId, payment.getPaymentId());
    }

    private void finishMismatchCancel(
            String tenantId, ShopClientOrder order, Payment payment, BigDecimal actualPaidAmount) {
        if (payment.getStatus() != Payment.PaymentStatus.REFUNDED) {
            // 원 청구액 보존 — amount 동기화 전에 requested_amount 가 비어 있으면 채운다
            if (payment.getRequestedAmount() == null && payment.getAmount() != null) {
                payment.setRequestedAmount(payment.getAmount());
            }
            if (actualPaidAmount != null) {
                payment.setPortonePaidAmount(actualPaidAmount);
            }
            BigDecimal refundAmount = resolveMismatchRefundAmount(payment, actualPaidAmount);
            // 쇼핑 부분환불 가드(refundAmount == payment.amount) 통과용 — requested_amount 는 유지
            if (refundAmount != null
                    && payment.getAmount() != null
                    && refundAmount.compareTo(payment.getAmount()) != 0) {
                payment.setAmount(refundAmount);
            }
            paymentRepository.save(payment);
            paymentService.refundPayment(
                    payment.getPaymentId(),
                    refundAmount,
                    ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_REASON);
            payment.setStatus(Payment.PaymentStatus.REFUNDED);
        }
        releasePointsHoldIfAny(tenantId, order.getClientId(), order.getPublicId(), order.getPointsRedeemMinor());
        order.setStatus(ShopClientOrderStatus.CANCELLED);
        shopClientOrderRepository.save(order);
        log.warn(
                "결제 확정 금액·주문 불일치로 전액 취소 clientId={} orderPublicId={}",
                order.getClientId(),
                order.getPublicId());
    }

    /**
     * 불일치 환불액: PortOne {@code amount.paid} 인자 → {@code portone_paid_amount} → 로컬 amount.
     */
    private static BigDecimal resolveMismatchRefundAmount(Payment payment, BigDecimal actualPaidAmount) {
        if (actualPaidAmount != null) {
            return actualPaidAmount;
        }
        if (payment.getPortonePaidAmount() != null) {
            return payment.getPortonePaidAmount();
        }
        return payment.getAmount();
    }

    private void markCancelFailed(String tenantId, ShopClientOrder order, Long clientId, String orderPublicId) {
        if (order.getStatus() != ShopClientOrderStatus.CANCEL_FAILED) {
            order.setStatus(ShopClientOrderStatus.CANCEL_FAILED);
            shopClientOrderRepository.save(order);
            shopNotificationHelper.notifyCancelFailedNeedsManualCheck(tenantId, clientId, orderPublicId);
            SchedulerFailureNotifier notifier = schedulerFailureNotifierProvider.getIfAvailable();
            if (notifier != null) {
                notifier.notifyFailure(
                        ShopCheckoutConstants.ADMIN_ALERT_SOURCE_PAYMENT_MISMATCH,
                        ShopCheckoutConstants.ADMIN_ALERT_STEP_CANCEL_FAILED,
                        tenantId,
                        new IllegalStateException("clientId=" + clientId + " orderPublicId=" + orderPublicId));
            }
        }
        log.error("결제 취소 수동 확인 clientId={} orderPublicId={}", clientId, orderPublicId);
    }

    private static int mismatchCancelAttempts(Payment payment) {
        String reason = payment.getFailureReason();
        String prefix = ShopCheckoutConstants.PAYMENT_MISMATCH_CANCEL_ATTEMPT_PREFIX;
        if (reason == null || !reason.startsWith(prefix)) {
            return 0;
        }
        try {
            return Integer.parseInt(reason.substring(prefix.length()));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    @Override
    @Transactional
    public boolean releaseOrderHoldOnPaymentFailure(String tenantId, String orderPublicId) {
        Optional<ShopClientOrder> orderOpt =
                shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId);
        if (orderOpt.isEmpty()) {
            return false;
        }
        ShopClientOrder order = orderOpt.get();
        if (order.getStatus() == ShopClientOrderStatus.PAID
                || order.getStatus() == ShopClientOrderStatus.CANCELLED
                || order.getStatus() == ShopClientOrderStatus.CANCEL_FAILED
                || order.getStatus() == ShopClientOrderStatus.EXPIRED
                || order.getStatus() == ShopClientOrderStatus.REFUNDED) {
            return true;
        }
        releasePointsHoldIfAny(tenantId, order.getClientId(), orderPublicId, order.getPointsRedeemMinor());
        if (order.getStatus() == ShopClientOrderStatus.PENDING_PAYMENT) {
            order.setStatus(ShopClientOrderStatus.CREATED);
            shopClientOrderRepository.save(order);
            log.info(
                    "PG 실패·취소 후 주문 CREATED 복귀: tenantId={}, orderPublicId={}",
                    tenantId,
                    orderPublicId);
            try {
                shopNotificationHelper.notifyPaymentFailed(tenantId, order);
            } catch (Exception ex) {
                log.warn("쇼핑 결제 실패 알림 실패: orderPublicId={}", orderPublicId, ex);
            }
        }
        return true;
    }

    @Override
    @Transactional
    public boolean reconcileOrderOnPaymentCancelOrRefund(String tenantId, String orderPublicId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId는 필수입니다.");
        }
        if (orderPublicId == null || orderPublicId.isBlank()) {
            throw new IllegalArgumentException("orderPublicId는 필수입니다.");
        }
        Optional<ShopClientOrder> orderOpt =
                shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId);
        if (orderOpt.isEmpty()) {
            return false;
        }
        ShopClientOrder order = orderOpt.get();
        if (order.getStatus() == ShopClientOrderStatus.PAID
                || order.getStatus() == ShopClientOrderStatus.REFUNDED) {
            shopOrderFulfillmentService.reversePaidOrderFulfillment(tenantId, order);
            // admin refundPaidOrder 와 동일 키 — 지갑 원장 멱등(중복 restore/clawback 안전)
            restorePointsOnCancelOrRefund(tenantId, order);
            if (order.getStatus() != ShopClientOrderStatus.REFUNDED) {
                order.setStatus(ShopClientOrderStatus.REFUNDED);
                shopClientOrderRepository.save(order);
                log.info(
                        "PG 취소·환불 후 주문 REFUNDED·회기 원복: tenantId={}, orderPublicId={}",
                        tenantId,
                        orderPublicId);
                try {
                    shopNotificationHelper.notifyOrderRefunded(tenantId, order);
                } catch (Exception ex) {
                    log.warn("쇼핑 주문 환불 알림 실패: orderPublicId={}", orderPublicId, ex);
                }
            }
            return true;
        }
        return releaseOrderHoldOnPaymentFailure(tenantId, orderPublicId);
    }

    /**
     * 전액 취소·환불 후 포인트 원장 복원/clawback (admin {@code refundPaidOrder} 와 동일 키).
     * 멱등: {@link ClientPointWalletService#restoreRedeemOnRefund} /
     * {@link ClientPointWalletService#clawbackEarn} 이 idempotencyKey 로 중복을 흡수한다.
     *
     * @param tenantId 테넌트 ID
     * @param order    환불 대상 주문
     */
    private void restorePointsOnCancelOrRefund(String tenantId, ShopClientOrder order) {
        String orderPublicId = order.getPublicId();
        long pointsRedeem = order.getPointsRedeemMinor();
        if (pointsRedeem > 0L) {
            clientPointWalletService.restoreRedeemOnRefund(
                    tenantId,
                    order.getClientId(),
                    orderPublicId,
                    pointsRedeem,
                    ShopCheckoutConstants.pointCommitReversalKey(orderPublicId));
        }
        EffectivePointTenantPolicies policies = pointTenantPolicyService.getEffectivePoliciesTyped(tenantId);
        long earnTarget = policies.computeEarnAmountMinor(order.getSubtotalMinor(), order.getCashDueMinor());
        if (earnTarget > 0L) {
            clientPointWalletService.clawbackEarn(
                    tenantId,
                    order.getClientId(),
                    orderPublicId,
                    earnTarget,
                    ShopCheckoutConstants.pointClawbackKey(orderPublicId));
        }
    }

    @Override
    @Transactional
    public boolean expireOrderHold(String tenantId, String orderPublicId) {
        Optional<ShopClientOrder> orderOpt =
                shopClientOrderRepository.lockByTenantIdAndPublicId(tenantId, orderPublicId);
        if (orderOpt.isEmpty()) {
            return false;
        }
        ShopClientOrder order = orderOpt.get();
        if (order.getStatus() == ShopClientOrderStatus.PAID
                || order.getStatus() == ShopClientOrderStatus.CANCELLED
                || order.getStatus() == ShopClientOrderStatus.CANCEL_FAILED
                || order.getStatus() == ShopClientOrderStatus.EXPIRED
                || order.getStatus() == ShopClientOrderStatus.REFUNDED) {
            return false;
        }
        if (order.getStatus() != ShopClientOrderStatus.CREATED
                && order.getStatus() != ShopClientOrderStatus.PENDING_PAYMENT) {
            log.warn(
                    "hold TTL 만료 스킵(비대상 상태): tenantId={}, orderPublicId={}, status={}",
                    tenantId,
                    orderPublicId,
                    order.getStatus());
            return false;
        }
        // PortOne 조회: UNKNOWN/IN_PROGRESS 는 보류(+재시도 상한), PAID 는 확정/불일치 취소,
        // NOT_PAID·없음은 EXPIRED. 소진 후에는 장주기 폴링만 하고 자동 EXPIRED 금지.
        Optional<Payment> latestPayment = resolveLatestPayment(tenantId, orderPublicId);
        if (latestPayment.isPresent() && StringUtils.hasText(latestPayment.get().getPaymentId())) {
            Payment payment = latestPayment.get();
            boolean exhausted = portOneVerifyUnknownRetryTracker.isExhausted(payment);
            if (exhausted && !portOneVerifyUnknownRetryTracker.shouldPollAfterExhausted(payment)) {
                log.info(
                        "hold TTL 만료 보류(PortOne 재시도 소진·폴링 간격 미도달): tenantId={}, orderPublicId={}, paymentId={}",
                        tenantId,
                        orderPublicId,
                        payment.getPaymentId());
                return false;
            }
            PortOnePaymentPaidState paidState =
                    portOneV2PaymentVerifyService.resolvePaidState(tenantId, payment.getPaymentId());
            if (exhausted) {
                // 메인 TX managed 엔티티에만 기록 — REQUIRES_NEW markExhaustedPolled 는 @Version 을
                // 올려 이후 approveOpenPaymentLocally(stale) 낙관적 락을 유발하므로 쓰지 않는다.
                portOneVerifyUnknownRetryTracker.markExhaustedPolledOn(payment);
            }
            if (paidState == PortOnePaymentPaidState.UNKNOWN
                    || paidState == PortOnePaymentPaidState.IN_PROGRESS) {
                if (!exhausted) {
                    portOneVerifyUnknownRetryTracker.recordUnknownAndDecide(
                            tenantId, payment.getPaymentId());
                } else {
                    paymentRepository.save(payment);
                }
                log.info(
                        "hold TTL 만료 보류(PortOne {}): tenantId={}, orderPublicId={}, paymentId={}, exhausted={}",
                        paidState,
                        tenantId,
                        orderPublicId,
                        payment.getPaymentId(),
                        exhausted);
                return false;
            }
            if (paidState == PortOnePaymentPaidState.PAID) {
                PortOneShopPaidMatch match = portOneV2PaymentVerifyService.verifyPaidMatchesShopOrder(
                        tenantId, payment.getPaymentId(), order);
                if (match.isUnknown()) {
                    if (!exhausted) {
                        portOneVerifyUnknownRetryTracker.recordUnknownAndDecide(
                                tenantId, payment.getPaymentId());
                    } else {
                        paymentRepository.save(payment);
                    }
                    log.info(
                            "hold TTL 만료 보류(PortOne 검증 UNKNOWN): tenantId={}, orderPublicId={}, paymentId={}",
                            tenantId,
                            orderPublicId,
                            payment.getPaymentId());
                    return false;
                }
                if (match.isMismatch()) {
                    if (exhausted) {
                        paymentRepository.save(payment);
                    }
                    log.warn(
                            "hold TTL 만료 — PortOne PAID 금액·주문 불일치 취소: tenantId={}, orderPublicId={}, paymentId={}",
                            tenantId,
                            orderPublicId,
                            payment.getPaymentId());
                    return cancelMismatchedApprovedPaymentForOrder(
                            tenantId, orderPublicId, match.getActualPaidAmount().orElse(null));
                }
                // 승인 전 재조회 방어 — 별도 TX 가 version 을 올렸어도 최신 행으로 승인한다.
                Payment toApprove = paymentRepository
                        .findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, payment.getPaymentId())
                        .orElse(payment);
                if (exhausted) {
                    portOneVerifyUnknownRetryTracker.markExhaustedPolledOn(toApprove);
                }
                // 메인 TX 에 병합 — REQUIRES_NEW 감사 저장으로 @Version 을 올리지 않음
                match.getActualPaidAmount().ifPresent(toApprove::setPortonePaidAmount);
                approveOpenPaymentLocally(toApprove);
                log.info(
                        "hold TTL 만료 대신 PortOne PAID 확정: tenantId={}, orderPublicId={}, paymentId={}",
                        tenantId,
                        orderPublicId,
                        payment.getPaymentId());
                return completeOrderOnPaymentApproved(tenantId, orderPublicId);
            }
            if (exhausted) {
                paymentRepository.save(payment);
                log.info(
                        "hold TTL 만료 보류(PortOne 재시도 소진·미결제 유지): tenantId={}, orderPublicId={}, paymentId={}, paidState={}",
                        tenantId,
                        orderPublicId,
                        payment.getPaymentId(),
                        paidState);
                return false;
            }
        }
        releasePointsHoldIfAny(tenantId, order.getClientId(), orderPublicId, order.getPointsRedeemMinor());
        order.setStatus(ShopClientOrderStatus.EXPIRED);
        shopClientOrderRepository.save(order);
        expireOpenPaymentsForOrder(tenantId, orderPublicId);
        log.info("쇼핑 주문 hold TTL 만료: tenantId={}, orderPublicId={}", tenantId, orderPublicId);
        try {
            shopNotificationHelper.notifyOrderHoldExpired(tenantId, order);
        } catch (Exception ex) {
            log.warn("쇼핑 주문 만료 알림 실패: orderPublicId={}", orderPublicId, ex);
        }
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public boolean cancelMismatchedApprovedPaymentForOrder(String tenantId, String orderPublicId) {
        return cancelMismatchedApprovedPaymentForOrder(tenantId, orderPublicId, null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public boolean cancelMismatchedApprovedPaymentForOrder(
            String tenantId, String orderPublicId, BigDecimal actualPaidAmount) {
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(orderPublicId)) {
            return false;
        }
        Optional<ShopClientOrder> orderOpt =
                shopClientOrderRepository.lockByTenantIdAndPublicId(tenantId, orderPublicId);
        if (orderOpt.isEmpty()) {
            orderOpt = shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId);
        }
        if (orderOpt.isEmpty()) {
            return false;
        }
        ShopClientOrder order = orderOpt.get();
        if (order.getStatus() == ShopClientOrderStatus.CANCELLED
                || order.getStatus() == ShopClientOrderStatus.REFUNDED
                || order.getStatus() == ShopClientOrderStatus.CANCEL_FAILED) {
            return true;
        }
        Payment payment = resolveLatestPayment(tenantId, order.getPublicId()).orElse(null);
        if (payment == null || !StringUtils.hasText(payment.getPaymentId())) {
            return false;
        }
        approveOpenPaymentLocally(payment);
        cancelMismatchedApprovedPayment(tenantId, order, payment, actualPaidAmount);
        return true;
    }

    /**
     * 사이클 방지를 위해 {@link PaymentService#approveShopOrderPayment} 를 쓰지 않고
     * PENDING/PROCESSING 만 APPROVED 로 올린다.
     *
     * @param payment 로컬 결제 건
     */
    private void approveOpenPaymentLocally(Payment payment) {
        if (payment.getStatus() != Payment.PaymentStatus.PENDING
                && payment.getStatus() != Payment.PaymentStatus.PROCESSING) {
            return;
        }
        payment.setStatus(Payment.PaymentStatus.APPROVED);
        payment.setApprovedAt(LocalDateTime.now());
        paymentRepository.save(payment);
    }

    /**
     * 이번에 EXPIRED 로 전이한 주문의 대기 결제 건(PENDING/PROCESSING)을 EXPIRED 로 닫는다.
     * 만료 전에 PortOne {@code PAID} 는 확정/불일치 취소로 처리하므로, 여기까지 온 대기 건은
     * {@code NOT_PAID} 등으로 확인된 경우다. 그 뒤 늦게 온 PG 승인은 주문을 되살리지 않고
     * PG 자동 취소된다({@code ShopLatePaymentRefundService}).
     *
     * @param tenantId      테넌트 ID
     * @param orderPublicId 주문 공개 ID
     */
    private void expireOpenPaymentsForOrder(String tenantId, String orderPublicId) {
        for (Payment payment : paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(tenantId, orderPublicId)) {
            if (payment.getStatus() != Payment.PaymentStatus.PENDING
                    && payment.getStatus() != Payment.PaymentStatus.PROCESSING) {
                continue;
            }
            payment.setStatus(Payment.PaymentStatus.EXPIRED);
            payment.setFailureReason(ShopUserPaymentCancelConstants.PAYMENT_FAILURE_REASON_ORDER_EXPIRED);
            paymentRepository.save(payment);
        }
    }

    private void markOrderPaidAndCommitPoints(String tenantId, ShopClientOrder order) {
        if (order.getStatus() == ShopClientOrderStatus.PAID) {
            // 이미 PAID: commit/earn/카트/알림 재실행 금지. FAILED fulfillment 수리만 허용.
            fulfillPaidOrderAfterPaymentCommit(tenantId, order);
            return;
        }
        long points = order.getPointsRedeemMinor();
        if (points > 0L) {
            clientPointWalletService.commitHold(
                    tenantId,
                    order.getClientId(),
                    order.getPublicId(),
                    points,
                    ShopCheckoutConstants.pointCommitKey(order.getPublicId()));
        }
        long earnAmount = creditEarnOnPaid(tenantId, order);
        order.setStatus(ShopClientOrderStatus.PAID);
        shopClientOrderRepository.save(order);
        // APPROVED Payment 이 부모 TX 에만 있고 아직 미커밋이면 fulfill 의 REQUIRES_NEW 가
        // APPROVED 를 못 봐 첫 자동 이행이 FAILED 된다 → 커밋 후 이행.
        fulfillPaidOrderAfterPaymentCommit(tenantId, order);
        if (!ShopCheckoutConstants.CHECKOUT_SOURCE_BUY_NOW.equals(order.getCheckoutSource())) {
            clearCartLines(tenantId, order.getClientId());
        }
        try {
            shopNotificationHelper.notifyOrderPaid(tenantId, order);
        } catch (Exception ex) {
            log.warn("쇼핑 주문 결제 완료 알림 실패: orderPublicId={}", order.getPublicId(), ex);
        }
        if (earnAmount > 0L) {
            try {
                shopNotificationHelper.notifyPointEarned(tenantId, order, earnAmount);
            } catch (Exception ex) {
                log.warn("포인트 적립 알림 실패: orderPublicId={}", order.getPublicId(), ex);
            }
        }
    }

    /**
     * PAID/APPROVED 부모 트랜잭션이 커밋된 뒤에 상담 이행을 실행한다.
     * <p>
     * {@code approveShopOrderPayment} 는 클래스 {@code @Transactional} 안에서 Payment APPROVED 를
     * 저장한 뒤 이 경로를 호출한다. fulfill 이 {@code REQUIRES_NEW} 로 APPROVED 를 재조회하면
     * 미커밋 스냅샷을 못 봐 첫 자동 이행이 자주 FAILED 되고 재이행 클릭에만 성공한다.
     * 활성 동기화가 있으면 {@code afterCommit} 으로 미루고, 없으면(재시도·테스트) 즉시 실행한다.
     * </p>
     *
     * @param tenantId 테넌트 ID
     * @param order PAID(또는 곧 PAID) 주문
     */
    private void fulfillPaidOrderAfterPaymentCommit(String tenantId, ShopClientOrder order) {
        if (order == null || !StringUtils.hasText(tenantId) || !StringUtils.hasText(order.getPublicId())) {
            return;
        }
        final String tid = tenantId;
        final String orderPublicId = order.getPublicId().trim();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    // webhook @Transactional finally 가 TenantContext 를 clear 한 뒤
                    // Spring 이 afterCommit 을 호출하면 tenant null → fulfill 실패/미영속.
                    // 콜백 진입 시 tid 복원·종료 시 previous 복구 (runInNewTransaction 과 동일 패턴).
                    String previousTenantId = TenantContextHolder.peekTenantId();
                    try {
                        TenantContextHolder.setTenantId(tid);
                        // afterCommit 시점에는 부모 리소스가 아직 바인딩되어 있어 REQUIRED 는 이미 커밋된
                        // 트랜잭션에 합류하고 FAILED 이벤트가 영속되지 않는다 → REQUIRES_NEW 로 분리.
                        TransactionTemplate requiresNew = new TransactionTemplate(transactionManager);
                        requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                        requiresNew.executeWithoutResult(status -> {
                            ShopClientOrder fresh = shopClientOrderRepository
                                    .findByTenantIdAndPublicId(tid, orderPublicId)
                                    .orElse(null);
                            if (fresh == null) {
                                log.warn(
                                        "afterCommit fulfill 스킵 — 주문 없음: tenantId={}, orderPublicId={}",
                                        tid,
                                        orderPublicId);
                                return;
                            }
                            shopOrderFulfillmentService.fulfillPaidOrder(tid, fresh);
                        });
                    } catch (RuntimeException ex) {
                        // 결제·PAID 는 이미 커밋됨. fulfill 내부는 라인 FAILED 로 흡수하지만
                        // 예외 전파 시 webhook/approve 호출부를 깨지 않도록 기록만 한다.
                        // empty events / retryable FAILED 없음 → 재이행 버튼이 안 보이므로
                        // FAILED(retryable) sentinel 을 REQUIRES_NEW 로 영속한다.
                        log.error(
                                "afterCommit fulfill 실패(재이행 가능): tenantId={}, orderPublicId={}, error={}",
                                tid,
                                orderPublicId,
                                ex.getMessage(),
                                ex);
                        try {
                            ShopClientOrder freshForSentinel = shopClientOrderRepository
                                    .findByTenantIdAndPublicId(tid, orderPublicId)
                                    .orElse(null);
                            if (freshForSentinel != null) {
                                shopOrderFulfillmentService.persistRetryableFailedSentinelIfNeeded(
                                        tid, freshForSentinel, ex);
                            }
                        } catch (RuntimeException sentinelEx) {
                            log.error(
                                    "afterCommit FAILED sentinel 영속 실패: tenantId={}, orderPublicId={}, error={}",
                                    tid,
                                    orderPublicId,
                                    sentinelEx.getMessage(),
                                    sentinelEx);
                        }
                    } finally {
                        TenantContextHolder.setTenantIdOrClear(previousTenantId);
                    }
                }
            });
            log.info(
                    "쇼핑 주문 fulfill afterCommit 예약: tenantId={}, orderPublicId={}",
                    tid,
                    orderPublicId);
            return;
        }
        shopOrderFulfillmentService.fulfillPaidOrder(tenantId, order);
    }

    /**
     * @return 적립 포인트 minor(0이면 미적립)
     */
    private long creditEarnOnPaid(String tenantId, ShopClientOrder order) {
        EffectivePointTenantPolicies policies = pointTenantPolicyService.getEffectivePoliciesTyped(tenantId);
        long earnAmount = policies.computeEarnAmountMinor(order.getSubtotalMinor(), order.getCashDueMinor());
        if (earnAmount <= 0L) {
            return 0L;
        }
        clientPointWalletService.creditEarn(
                tenantId,
                order.getClientId(),
                order.getPublicId(),
                earnAmount,
                ShopCheckoutConstants.pointEarnKey(order.getPublicId()));
        return earnAmount;
    }

    private void releasePointsHoldIfAny(
            String tenantId, Long clientUserId, String orderPublicId, long pointsMinor) {
        if (pointsMinor > 0L) {
            clientPointWalletService.releaseHold(
                    tenantId,
                    clientUserId,
                    orderPublicId,
                    pointsMinor,
                    ShopCheckoutConstants.pointReleaseKey(orderPublicId));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShopOrderSummaryResponse> listMyOrders(String tenantId, Long clientUserId, int page, int size) {
        int p = Math.max(0, page);
        int s = Math.min(Math.max(1, size), 50);
        List<ShopClientOrder> list = shopClientOrderRepository.findRecentByTenantAndClient(
                tenantId, clientUserId, PageRequest.of(p, s));
        List<ShopOrderSummaryResponse> result = new ArrayList<>();
        for (ShopClientOrder o : list) {
            result.add(ShopOrderSummaryResponse.builder()
                    .orderPublicId(o.getPublicId())
                    .status(o.getStatus())
                    .subtotalMinor(o.getSubtotalMinor())
                    .pointsRedeemMinor(o.getPointsRedeemMinor())
                    .cashDueMinor(o.getCashDueMinor())
                    .createdAt(o.getCreatedAt())
                    .build());
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public ShopOrderResponse getOrder(String tenantId, Long clientUserId, String orderPublicId) {
        ShopClientOrder order = shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId)
                .orElseThrow(() -> new IllegalArgumentException("주문을 찾을 수 없습니다."));
        if (!order.getClientId().equals(clientUserId)) {
            throw new IllegalArgumentException("주문에 접근할 수 없습니다.");
        }
        List<ShopClientOrderLine> lines =
                shopClientOrderLineRepository.findByClientOrder_IdAndIsDeletedFalseOrderByLineNoAsc(order.getId());
        List<ShopOrderLineResponse> lr = new ArrayList<>();
        for (ShopClientOrderLine l : lines) {
            int sessionCount = resolveOrderLineSessionCount(l);
            lr.add(ShopOrderLineResponse.builder()
                    .lineNo(l.getLineNo())
                    .skuCode(l.getSkuCodeSnapshot())
                    .title(l.getTitleSnapshot())
                    .quantity(l.getQuantity())
                    .unitPriceMinor(l.getUnitPriceMinor())
                    .lineTotalMinor(l.getLineTotalMinor())
                    .sessionCount(sessionCount)
                    .packageType(ShopSessionCountConstants.resolvePackageType(sessionCount))
                    .validityMonths(l.getValidityMonthsSnapshot())
                    .build());
        }
        List<ShopOrderFulfillmentEvent> fulfillmentEvents =
                shopOrderFulfillmentEventRepository.findByTenantIdAndOrderPublicIdAndIsDeletedFalseOrderBySkuCodeAsc(
                        tenantId, orderPublicId);
        List<ShopOrderFulfillmentLineResponse> fulfillmentLines = new ArrayList<>();
        for (ShopOrderFulfillmentEvent event : fulfillmentEvents) {
            fulfillmentLines.add(ShopOrderFulfillmentLineResponse.builder()
                    .skuCode(event.getSkuCode())
                    .category(event.getCategory())
                    .status(event.getStatus())
                    .message(event.getMessage())
                    .retryable(ShopOrderFulfillmentRetryConstants.isRetryableFailed(
                            event.getStatus(), event.getMessage()))
                    .build());
        }
        Optional<Payment> paymentOpt = resolveLatestPayment(tenantId, orderPublicId);
        return ShopOrderResponse.builder()
                .orderPublicId(order.getPublicId())
                .status(order.getStatus())
                .subtotalMinor(order.getSubtotalMinor())
                .pointsRedeemMinor(order.getPointsRedeemMinor())
                .cashDueMinor(order.getCashDueMinor())
                .paymentId(paymentOpt.map(Payment::getPaymentId).orElse(null))
                .paymentStatus(paymentOpt.map(Payment::getStatus).map(Enum::name).orElse(null))
                .lines(lr)
                .fulfillmentLines(fulfillmentLines)
                .fulfillmentEvents(fulfillmentLines)
                .clientFulfillRetryAttempted(
                        Boolean.TRUE.equals(order.getClientFulfillRetryAttempted()))
                .checkoutSource(order.getCheckoutSource())
                .build();
    }

    @Override
    @Transactional
    public ShopOrderResponse retryOrderFulfillment(String tenantId, Long clientUserId, String orderPublicId) {
        ShopClientOrder order = shopClientOrderRepository.findByTenantIdAndPublicId(tenantId, orderPublicId)
                .orElseThrow(() -> new IllegalArgumentException(
                        ShopOrderFulfillmentRetryConstants.MSG_ORDER_NOT_FOUND));
        if (!order.getClientId().equals(clientUserId)) {
            throw new IllegalArgumentException(ShopOrderFulfillmentRetryConstants.MSG_ORDER_ACCESS_DENIED);
        }
        shopOrderFulfillmentService.retryFailedFulfillment(tenantId, order, true);
        return getOrder(tenantId, clientUserId, orderPublicId);
    }

    /**
     * 주문에 연결된 최신 결제 — APPROVED 우선, 없으면 REFUNDED, 아니면 id 최대 1건.
     *
     * @param tenantId      테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @return 결제 (없으면 empty)
     */
    private Optional<Payment> resolveLatestPayment(String tenantId, String orderPublicId) {
        Optional<Payment> approved = paymentRepository
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        tenantId, orderPublicId, Payment.PaymentStatus.APPROVED);
        if (approved.isPresent()) {
            return approved;
        }
        Optional<Payment> refunded = paymentRepository
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        tenantId, orderPublicId, Payment.PaymentStatus.REFUNDED);
        if (refunded.isPresent()) {
            return refunded;
        }
        return paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(tenantId, orderPublicId)
                .stream()
                .max(Comparator.comparing(Payment::getId, Comparator.nullsLast(Long::compareTo)));
    }

    private ShopCatalogOffer resolveOffer(String tenantId, ShopCatalogSku sku) {
        if (sku == null || !StringUtils.hasText(sku.getSourcePackageCode())) {
            return ShopCatalogOffer.unlinked(sku);
        }
        return shopCatalogPackageOfferResolver.resolveLinked(tenantId, sku);
    }

    private Map<Long, ShopCatalogSkuEventPrice> loadActiveEvents(String tenantId, List<CheckoutLine> lines) {
        List<Long> skuIds = new ArrayList<>(lines.size());
        for (CheckoutLine line : lines) {
            if (line.sku() != null && line.sku().getId() != null) {
                skuIds.add(line.sku().getId());
            }
        }
        return shopCatalogSkuEventPriceResolver.loadActiveBySkuId(tenantId, skuIds);
    }

    private static ShopCatalogSkuEventPrice activeEvent(
            Map<Long, ShopCatalogSkuEventPrice> activeEvents, ShopCatalogSku sku) {
        if (activeEvents == null || sku == null || sku.getId() == null) {
            return null;
        }
        return activeEvents.get(sku.getId());
    }

    /** 체크아웃 입력 한 줄 — 장바구니 라인 또는 바로 구매 라인. */
    private record CheckoutLine(ShopCatalogSku sku, int quantity) {
    }

    /**
     * 가격 확정된 라인.
     *
     * @param line 입력 라인
     * @param offer 판매 조건(정상가·상품명·회기)
     * @param unitPriceMinor 확정 판매 단가 — 활성·유효 이벤트가 또는 정상가
     */
    private record PricedCartLine(CheckoutLine line, ShopCatalogOffer offer, long unitPriceMinor) {
    }

    private static int resolveOrderLineSessionCount(ShopClientOrderLine line) {
        return ShopOrderLineDisplaySsot.resolveSessionCountPerUnit(line);
    }
}
