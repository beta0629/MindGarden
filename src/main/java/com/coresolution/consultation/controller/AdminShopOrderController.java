package com.coresolution.consultation.controller;

import com.coresolution.consultation.constant.ShopAdminOrderConstants;
import com.coresolution.consultation.constant.ShopOrderReconcileConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.shop.admin.ShopOrderAdminDetailResponse;
import com.coresolution.consultation.dto.shop.admin.ShopOrderAdminListQuery;
import com.coresolution.consultation.dto.shop.admin.ShopOrderAdminListResponse;
import com.coresolution.consultation.dto.shop.admin.ShopOrderExpiryExtendRequest;
import com.coresolution.consultation.dto.shop.admin.ShopOrderExpiryExtensionItem;
import com.coresolution.consultation.dto.shop.admin.ShopOrderReconcilePaymentRequest;
import com.coresolution.consultation.dto.shop.admin.ShopOrderReconcilePaymentResponse;
import com.coresolution.consultation.dto.shop.admin.ShopOrderRefundRequest;
import com.coresolution.consultation.dto.shop.admin.ShopOrderRefundResponse;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AdminShopOrderLedgerService;
import com.coresolution.consultation.service.AdminShopOrderReconcileService;
import com.coresolution.consultation.service.AdminShopOrderRefundService;
import com.coresolution.consultation.service.AdminShopOrderService;
import com.coresolution.consultation.util.PaymentReferenceVisibility;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.constant.PlatformComponentCodes;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.service.TenantComponentActivationService;
import com.coresolution.core.util.PaginationUtils;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 테넌트 어드민 — 온라인 주문(환불) API.
 *
 * @author MindGarden
 * @since 2026-05-19
 */
@RestController
@RequestMapping("/api/v1/admin/shop/orders")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
public class AdminShopOrderController extends BaseApiController {

    private static final String ADMIN_SHOP_DISABLED_MESSAGE =
            "어드민 쇼핑 카탈로그 컴포넌트가 활성화되지 않았습니다.";

    private final AdminShopOrderService adminShopOrderService;
    private final AdminShopOrderRefundService adminShopOrderRefundService;
    private final AdminShopOrderReconcileService adminShopOrderReconcileService;
    private final AdminShopOrderLedgerService adminShopOrderLedgerService;
    private final TenantComponentActivationService tenantComponentActivationService;

    /**
     * 테넌트 최근 온라인 주문 목록 (page/size 페이징).
     *
     * <p>{@code page}/{@code size} 우선. 둘 다 없으면 legacy {@code limit} 을 size 로 사용(page=0).
     * 모두 없으면 기본 page={@link ShopAdminOrderConstants#DEFAULT_LIST_PAGE},
     * size={@link ShopAdminOrderConstants#DEFAULT_LIST_LIMIT}.
     * 상한은 {@link PaginationUtils#createPageable}.</p>
     *
     * @param page  0-based 페이지 (선택)
     * @param size  페이지 크기 (선택)
     * @param limit legacy 최대 건수 (page/size 미지정 시에만 사용)
     * @param segment 세그먼트 ({@code ALL|PAID|EXPIRING_SOON|EXPIRED|PENDING|RECONCILE|REFUNDED|UNPAID})
     * @param from  주문 일시 시작일 (포함, 선택)
     * @param to    주문 일시 종료일 (미포함, 선택)
     * @param q     주문번호·내담자·상품 검색어 (선택)
     * @return orders + totalElements + page + size + counts + summary
     */
    @GetMapping
    public ResponseEntity<ApiResponse<ShopOrderAdminListResponse>> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String segment,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<ShopOrderAdminListResponse>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        Pageable pageable = resolveListPageable(page, size, limit);
        ShopOrderAdminListQuery query = new ShopOrderAdminListQuery(
                pageable.getPageNumber(), pageable.getPageSize(), segment, from, to, q);
        return success(adminShopOrderLedgerService.listOrders(tenantId, query));
    }

    static Pageable resolveListPageable(Integer page, Integer size, Integer limit) {
        if (page != null || size != null) {
            int effectivePage = page != null ? page : ShopAdminOrderConstants.DEFAULT_LIST_PAGE;
            int effectiveSize = size != null ? size : ShopAdminOrderConstants.DEFAULT_LIST_LIMIT;
            return PaginationUtils.createPageable(effectivePage, effectiveSize);
        }
        if (limit != null) {
            return PaginationUtils.createPageable(ShopAdminOrderConstants.DEFAULT_LIST_PAGE, limit);
        }
        return PaginationUtils.createPageable(
                ShopAdminOrderConstants.DEFAULT_LIST_PAGE,
                ShopAdminOrderConstants.DEFAULT_LIST_LIMIT);
    }

    /**
     * 주문 상세(라인·이행 이벤트 요약).
     *
     * @param orderPublicId 주문 공개 ID
     * @param session       HTTP 세션 (결제 참조 가시성용 역할 조회)
     * @return 상세
     */
    @GetMapping("/{orderPublicId}")
    public ResponseEntity<ApiResponse<ShopOrderAdminDetailResponse>> get(
            @PathVariable String orderPublicId,
            HttpSession session) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<ShopOrderAdminDetailResponse>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        return success(scrubShopOrderPaymentId(session, adminShopOrderLedgerService.enrichDetail(
                tenantId, adminShopOrderService.getOrderDetail(tenantId, orderPublicId))));
    }

    /**
     * PAID 주문 이행 재시도 (FAILED·retryable 라인만). 주문 상태는 PAID 유지.
     *
     * @param orderPublicId 주문 공개 ID
     * @param session       HTTP 세션 (결제 참조 가시성용 역할 조회)
     * @return 재시도 후 주문 상세
     */
    @PostMapping("/{orderPublicId}/fulfill-retry")
    public ResponseEntity<ApiResponse<ShopOrderAdminDetailResponse>> retryFulfillment(
            @PathVariable String orderPublicId,
            HttpSession session) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<ShopOrderAdminDetailResponse>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        try {
            return success(scrubShopOrderPaymentId(session, adminShopOrderLedgerService.enrichDetail(
                    tenantId, adminShopOrderService.retryOrderFulfillment(tenantId, orderPublicId))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.error(e.getMessage()));
        }
    }

    /**
     * PAID 주문 상담 입금 INCOME 수리 — COMPLETED 이행이어도 posted 합≠cashDue 이면 ensure(멱등).
     *
     * @param orderPublicId 주문 공개 ID
     * @param session       HTTP 세션 (결제 참조 가시성용 역할 조회)
     * @return 수리 후 주문 상세
     */
    @PostMapping("/{orderPublicId}/repair-deposit-income")
    public ResponseEntity<ApiResponse<ShopOrderAdminDetailResponse>> repairDepositIncome(
            @PathVariable String orderPublicId,
            HttpSession session) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<ShopOrderAdminDetailResponse>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        try {
            return success(scrubShopOrderPaymentId(session, adminShopOrderLedgerService.enrichDetail(
                    tenantId, adminShopOrderService.repairDepositIncome(tenantId, orderPublicId))));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.error(e.getMessage()));
        }
    }

    /**
     * 허용 상태 주문 soft-delete (확인 모달 후 호출). 감사 로그 기록.
     *
     * <p>허용: CREATED / PENDING_PAYMENT / EXPIRED / CANCELLED / REFUNDED.
     * 거부: PAID, 환불 진행 중.</p>
     *
     * @param orderPublicId 주문 공개 ID
     * @return 삭제 완료 메시지
     */
    @DeleteMapping("/{orderPublicId}")
    public ResponseEntity<ApiResponse<Void>> softDelete(@PathVariable String orderPublicId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<Void>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        adminShopOrderService.softDeleteOrder(tenantId, orderPublicId);
        return deleted();
    }

    /**
     * PAID 주문 전액 환불(이행 전 MVP) — 포인트 복원·clawback·주문 REFUNDED.
     *
     * @param orderPublicId 주문 공개 ID
     * @param request       환불 사유 코드
     * @return 환불 결과
     */
    @PostMapping("/{orderPublicId}/refund")
    public ResponseEntity<ApiResponse<ShopOrderRefundResponse>> refund(
            @PathVariable String orderPublicId,
            @Valid @RequestBody ShopOrderRefundRequest request) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<ShopOrderRefundResponse>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        ShopOrderRefundResponse result = adminShopOrderRefundService.refundPaidOrder(
                tenantId, orderPublicId, request.reasonCode());
        return success(result);
    }

    /**
     * 미결제·만료 주문의 PortOne 결제 정합 — V2 검증 후 APPROVED/PAID SSOT 반영.
     * <p>
     * Ops 가 아는 PortOne {@code paymentId}(예: PG 메일) 또는 카드 승인번호
     * {@code cardApprovalNumber}로 웹훅 미매칭 주문을 복구한다.
     * {@code EXPIRED} 이어도 PortOne PAID·금액 일치 시 복구 가능.
     * </p>
     *
     * @param orderPublicId 주문 공개 ID
     * @param request       PortOne paymentId 및/또는 cardApprovalNumber
     * @param session       HTTP 세션 (결제 참조 가시성용 역할 조회)
     * @return 정합 결과
     */
    @PostMapping("/{orderPublicId}/reconcile-payment")
    public ResponseEntity<ApiResponse<ShopOrderReconcilePaymentResponse>> reconcilePayment(
            @PathVariable String orderPublicId,
            @Valid @RequestBody ShopOrderReconcilePaymentRequest request,
            HttpSession session) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<ShopOrderReconcilePaymentResponse>> denied =
                requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        ShopOrderReconcilePaymentResponse result = adminShopOrderReconcileService.reconcilePayment(
                tenantId, orderPublicId, request.paymentId(), request.cardApprovalNumber());
        return success(scrubReconcilePaymentId(session, result));
    }

    /**
     * PortOne 이미 취소된 결제의 Clinic 환불 체인 정합 (PG cancel 생략).
     * <p>
     * PortOne/이니시스에서 취소됐으나 Clinic Payment 가 APPROVED·주문이 PAID 로 남은
     * LOCKED FAIL 을 Ops 가 복구할 때 사용한다.
     * 예: {@link ShopAdminOrderConstants#OPS_HEAL_RECONCILE_REFUND_EXAMPLE_ORDER_PUBLIC_ID}.
     * </p>
     * <p>
     * {@code force=false}(기본): PortOne CANCELLED/PARTIAL_CANCELLED 확인 후 clinic 체인.
     * {@code force=true}: PortOne 이 PAID 여도 관리자 기취소 attest 로 PG cancel 생략.
     * </p>
     *
     * @param orderPublicId 주문 공개 ID
     * @param force         관리자 기취소 attest (기본 false)
     * @param session       HTTP 세션 (결제 참조 가시성용 역할 조회)
     * @return 정합 결과 ({@code recovered} = APPROVED/PAID 불일치에서 복구 여부)
     */
    @PostMapping("/{orderPublicId}" + ShopAdminOrderConstants.RECONCILE_REFUND_PATH_SUFFIX)
    public ResponseEntity<ApiResponse<ShopOrderReconcilePaymentResponse>> reconcileRefund(
            @PathVariable String orderPublicId,
            @RequestParam(
                    value = ShopOrderReconcileConstants.REQUEST_PARAM_FORCE,
                    defaultValue = "false")
                    boolean force,
            HttpSession session) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<ShopOrderReconcilePaymentResponse>> denied =
                requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        ShopOrderReconcilePaymentResponse result =
                adminShopOrderReconcileService.reconcileRefund(tenantId, orderPublicId, force);
        return success(scrubReconcilePaymentId(session, result));
    }

    /**
     * 사용 기한 연장 이력 조회 (최신 먼저).
     *
     * @param orderPublicId 주문 공개 ID
     * @return 연장 이력
     */
    @GetMapping("/{orderPublicId}" + ShopAdminOrderConstants.EXPIRY_EXTENSIONS_PATH_SUFFIX)
    public ResponseEntity<ApiResponse<List<ShopOrderExpiryExtensionItem>>> listExpiryExtensions(
            @PathVariable String orderPublicId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<List<ShopOrderExpiryExtensionItem>>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        try {
            return success(adminShopOrderLedgerService.listExpiryExtensions(tenantId, orderPublicId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(e.getMessage()));
        }
    }

    /**
     * 사용 기한 연장 — 센터 관리자 전용. 새 만료일·사유 필수, 이력 INSERT 만.
     *
     * @param orderPublicId 주문 공개 ID
     * @param request       새 만료일·사유
     * @return 연장 후 이력 (최신 먼저)
     */
    @PostMapping("/{orderPublicId}" + ShopAdminOrderConstants.EXPIRY_EXTENSIONS_PATH_SUFFIX)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<ShopOrderExpiryExtensionItem>>> extendExpiry(
            @PathVariable String orderPublicId,
            @Valid @RequestBody ShopOrderExpiryExtendRequest request) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        ResponseEntity<ApiResponse<List<ShopOrderExpiryExtensionItem>>> denied = requireAdminShopCatalog(tenantId);
        if (denied != null) {
            return denied;
        }
        User actor = SessionUtils.getCurrentUser(null);
        Long actorUserId = actor != null ? actor.getId() : null;
        try {
            return success(adminShopOrderLedgerService.extendExpiry(tenantId, orderPublicId, request, actorUserId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(e.getMessage()));
        }
    }

    private <T> ResponseEntity<ApiResponse<T>> requireAdminShopCatalog(String tenantId) {
        if (tenantComponentActivationService.isComponentActive(tenantId, PlatformComponentCodes.ADMIN_SHOP_CATALOG)) {
            return null;
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error(ADMIN_SHOP_DISABLED_MESSAGE));
    }

    /**
     * STAFF 응답에서 샵 주문 PG {@code paymentId} 만 숨긴다 (금액·pgAmount 유지).
     *
     * <p>역할은 {@link SessionUtils#getRole(HttpSession)} 로 세션 우선 조회한다.
     * {@code getRole(null)} 금지 — JWT ROLE_STAFF 만 있고 DB {@code User} 가 없으면 role 이 null 이 되어
     * {@link PaymentReferenceVisibility#visibleFor} 가 원문을 그대로 노출하는 누수가 난다.
     * 역할 미확인(null) 시 fail-closed 로 paymentId 를 숨긴다. ADMIN 만 원문 노출.</p>
     *
     * @param session HTTP 세션
     * @param detail  주문 상세
     * @return 동일 인스턴스 (paymentId 가시성 적용)
     */
    private static ShopOrderAdminDetailResponse scrubShopOrderPaymentId(
            HttpSession session, ShopOrderAdminDetailResponse detail) {
        if (detail == null) {
            return null;
        }
        detail.setPaymentId(scrubPaymentIdForViewer(session, detail.getPaymentId()));
        return detail;
    }

    /**
     * STAFF 응답에서 reconcile 결과의 PG {@code paymentId} 만 숨긴다.
     *
     * @param session HTTP 세션
     * @param result  reconcile 응답
     * @return 동일 인스턴스
     */
    private static ShopOrderReconcilePaymentResponse scrubReconcilePaymentId(
            HttpSession session, ShopOrderReconcilePaymentResponse result) {
        if (result == null) {
            return null;
        }
        result.setPaymentId(scrubPaymentIdForViewer(session, result.getPaymentId()));
        return result;
    }

    /**
     * 세션(+SecurityContext User) 역할로 paymentId 가시성을 적용한다. 역할 null 이면 숨김.
     *
     * @param session HTTP 세션
     * @param raw     PG paymentId 원문
     * @return ADMIN 이면 원문, STAFF·역할미확인이면 null
     */
    private static String scrubPaymentIdForViewer(HttpSession session, String raw) {
        UserRole role = SessionUtils.getRole(session);
        if (role == null) {
            return null;
        }
        return PaymentReferenceVisibility.visibleFor(role, raw);
    }
}
