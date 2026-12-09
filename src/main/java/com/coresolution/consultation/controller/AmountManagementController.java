package com.coresolution.consultation.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AmountManagementService;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.consultation.util.PaymentReferenceVisibility;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 금액 관리 중앙화 컨트롤러
 * 모든 금액 관련 API를 통합 관리
 *
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-09-19
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/amount-management") // 표준화 2025-12-05: 레거시 경로 제거
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class AmountManagementController extends BaseApiController {

    private final AmountManagementService amountManagementService;
    private final ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    /**
     * 매핑의 통합 금액 정보 조회.
     *
     * <p>금액·회기 필드는 STAFF 에도 원문 유지. {@code paymentReference}/{@code paymentId} 만
     * {@link PaymentReferenceVisibility} 로 역할별 스크럽(역할 null·STAFF fail-closed).</p>
     *
     * @param mappingId 매핑 ID
     * @param session   HTTP 세션
     * @return 통합 금액 정보
     */
    @GetMapping("/mappings/{mappingId}/amount-info")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getIntegratedAmountInfo(
            @PathVariable Long mappingId,
            HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, mappingId);
        log.info("📊 통합 금액 정보 조회: MappingID={}", mappingId);

        Map<String, Object> amountInfo = amountManagementService.getIntegratedAmountInfo(mappingId);
        scrubPaymentReferences(session, amountInfo);

        return success(amountInfo);
    }

    /**
     * 금액 일관성 검사
     *
     * @param mappingId 매핑 ID
     * @param session   HTTP 세션
     * @return 일관성 검사 결과
     */
    @GetMapping("/mappings/{mappingId}/consistency-check")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkAmountConsistency(
            @PathVariable Long mappingId,
            HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, mappingId);
        log.info("🔍 금액 일관성 검사: MappingID={}", mappingId);

        AmountManagementService.AmountConsistencyResult result =
            amountManagementService.checkAmountConsistency(mappingId);

        Map<String, Object> data = new HashMap<>();
        data.put("isConsistent", result.isConsistent());
        data.put("reason", result.getInconsistencyReason());
        data.put("amountBreakdown", result.getAmountBreakdown());
        data.put("recommendation", result.getRecommendation());

        return success(data);
    }

    /**
     * 금액 검증
     *
     * @param mappingId 매핑 ID
     * @param request   요청 본문
     * @param session   HTTP 세션
     * @return 검증 결과
     */
    @PostMapping("/mappings/{mappingId}/validate-amount")
    public ResponseEntity<ApiResponse<Map<String, Object>>> validateAmount(
            @PathVariable Long mappingId,
            @RequestBody Map<String, Object> request,
            HttpSession session) {
        ConsultantClientMapping mapping =
                resourceOwnerAccessGuard.requireMappingManagerAccess(session, mappingId);
        Long inputAmount = request.get("amount") != null ?
            ((Number) request.get("amount")).longValue() : null;

        log.info("🔍 금액 검증: MappingID={}, InputAmount={}", mappingId, inputAmount);

        AmountManagementService.AmountValidationResult result =
            amountManagementService.validateAmount(mapping, inputAmount);

        Map<String, Object> data = new HashMap<>();
        data.put("isValid", result.isValid());
        data.put("message", result.getMessage());
        data.put("recommendedAmount", result.getRecommendedAmount());
        data.put("detectedAmounts", result.getDetectedAmounts());

        return success(data);
    }

    /**
     * 금액 변경 이력 기록.
     * {@code changedBy} 는 요청 본문을 무시하고 세션 사용자에서만 채운다.
     *
     * @param mappingId 매핑 ID
     * @param request   요청 본문
     * @param session   HTTP 세션
     * @return 빈 성공 응답
     */
    @PostMapping("/mappings/{mappingId}/record-change")
    public ResponseEntity<ApiResponse<Void>> recordAmountChange(
            @PathVariable Long mappingId,
            @RequestBody Map<String, Object> request,
            HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, mappingId);
        User caller = SessionUtils.getCurrentUser(session);

        Long oldAmount = request.get("oldAmount") != null ?
            ((Number) request.get("oldAmount")).longValue() : null;
        Long newAmount = request.get("newAmount") != null ?
            ((Number) request.get("newAmount")).longValue() : null;
        String changeReason = (String) request.get("changeReason");
        String changedBy = resolveChangedBy(caller);

        log.info("📝 금액 변경 이력 기록: MappingID={}, Old={}, New={}",
            mappingId, oldAmount, newAmount);

        amountManagementService.recordAmountChange(mappingId, oldAmount, newAmount, changeReason, changedBy);

        return success("금액 변경 이력이 기록되었습니다.");
    }

    /**
     * 세션 사용자의 표시명(없으면 id)을 변경자로 쓴다. 요청 본문 {@code changedBy} 는 쓰지 않는다.
     *
     * @param caller 세션 사용자
     * @return 변경자 문자열
     */
    private static String resolveChangedBy(User caller) {
        if (caller == null) {
            return null;
        }
        if (StringUtils.hasText(caller.getName())) {
            return caller.getName();
        }
        return caller.getId() != null ? String.valueOf(caller.getId()) : null;
    }

    /**
     * 응답 Map 및 {@code relatedTransactions} 항목의 결제 참조 키를 역할별로 스크럽한다.
     *
     * @param session    HTTP 세션
     * @param amountInfo 통합 금액 정보 (null 이면 no-op)
     */
    private static void scrubPaymentReferences(HttpSession session, Map<String, Object> amountInfo) {
        if (amountInfo == null) {
            return;
        }
        UserRole role = SessionUtils.getRole(session);
        scrubPaymentReferenceKeys(role, amountInfo);
        Object related = amountInfo.get("relatedTransactions");
        if (!(related instanceof List<?> list)) {
            return;
        }
        for (Object item : list) {
            if (item instanceof Map<?, ?> rawMap) {
                @SuppressWarnings("unchecked")
                Map<String, Object> tx = (Map<String, Object>) rawMap;
                scrubPaymentReferenceKeys(role, tx);
            }
        }
    }

    /**
     * Map 내 {@code paymentReference}/{@code paymentId} 키만 가시성 적용한다.
     *
     * @param role 호출자 역할 (null 이면 fail-closed)
     * @param map  대상 Map
     */
    private static void scrubPaymentReferenceKeys(UserRole role, Map<String, Object> map) {
        if (map.containsKey("paymentReference")) {
            Object raw = map.get("paymentReference");
            map.put("paymentReference",
                    PaymentReferenceVisibility.visibleFor(role, raw == null ? null : String.valueOf(raw)));
        }
        if (map.containsKey("paymentId")) {
            Object raw = map.get("paymentId");
            map.put("paymentId",
                    PaymentReferenceVisibility.visibleFor(role, raw == null ? null : String.valueOf(raw)));
        }
    }
}
