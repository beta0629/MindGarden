package com.coresolution.consultation.controller;

import com.coresolution.consultation.dto.MonthlySubscriptionPreviewRequest;
import com.coresolution.consultation.dto.MonthlySubscriptionPreviewResponse;
import com.coresolution.consultation.dto.MonthlySubscriptionRefundPreviewResponse;
import com.coresolution.consultation.service.MonthlySubscriptionPreviewService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundPreviewService;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 월 정액 배정 보조 API. 테넌트는 서비스에서 TenantContext 로 고정한다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@RestController
@RequestMapping("/api/v1/admin/mappings/monthly-subscription")
@RequiredArgsConstructor
public class AdminMonthlySubscriptionController extends BaseApiController {

    private final MonthlySubscriptionPreviewService previewService;
    private final MonthlySubscriptionRefundPreviewService refundPreviewService;
    private final ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    /**
     * 이용 종료일·회기 수 미리보기 (저장하지 않음).
     *
     * @param request 패키지 코드·이용 시작일·상담 요일·상담사·내담자
     * @return 서버 계산 결과
     */
    @PostMapping("/preview")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<MonthlySubscriptionPreviewResponse>> preview(
            @Valid @RequestBody MonthlySubscriptionPreviewRequest request) {
        return success(previewService.preview(request));
    }

    /**
     * 환불·종료 전 환불액 미리보기 (저장하지 않음). 환불과 같은 권한이 필요하다.
     *
     * @param mappingId 매핑 ID
     * @param session   HTTP 세션
     * @return 환불액 또는 환불할 수 없는 사유
     */
    @GetMapping("/{mappingId}/refund-preview")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<MonthlySubscriptionRefundPreviewResponse>> previewRefund(
            @PathVariable Long mappingId, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingAdminAccess(session, mappingId);
        return success(refundPreviewService.preview(mappingId));
    }
}
