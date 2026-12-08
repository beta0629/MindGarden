package com.coresolution.core.controller.ops;

import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.consultation.security.PublicEndpoint;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.controller.dto.ops.PricingPlanCreateRequest;
import com.coresolution.core.controller.dto.ops.PricingPlanUpdateRequest;
import com.coresolution.core.domain.PricingPlan;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.service.ops.PricingPlanService;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.core.util.OpsPermissionUtils;
import com.coresolution.core.validation.BeanValidationSupport;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Ops 포털 요금제 관리 API 컨트롤러
 * 요금제 CRUD 및 관리 API
 * 
 * 표준화 완료: BaseApiController 상속, ApiResponse 사용, GlobalExceptionHandler에 위임
 * 
 * <p>전 테넌트를 다루므로 Ops 운영자(ROLE_OPS)만 허용한다. 테넌트 관리자(ROLE_ADMIN)는 403.</p>
 *
 * @author CoreSolution
 * @version 2.0.0
 * @since 2025-01-XX
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/ops/plans")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class PricingPlanOpsController extends BaseApiController {
    
    private final PricingPlanService pricingPlanService;
    private final Validator validator;
    
    /**
     * 모든 요금제 목록 조회
     * GET /api/v1/ops/plans
     * Trinity 직원만 접근 가능
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<PricingPlan>>> getPlans() {
        OpsPermissionUtils.requireOps();
        log.debug("모든 요금제 목록 조회");
        List<PricingPlan> plans = pricingPlanService.findAllPlans();
        return success(plans);
    }
    
    /**
     * 활성화된 요금제 목록 조회
     * GET /api/v1/ops/plans/active
     * 공개 엔드포인트 - 입점사가 온보딩 신청 시 요금제 선택을 위해 필요
     */
    @PublicEndpoint(reason = "비로그인 Trinity 온보딩 요금제 카탈로그 GET /api/v1/ops/plans/active")
    @GetMapping("/active")
    public ResponseEntity<ApiResponse<List<PricingPlan>>> getActivePlans() {
        log.debug("활성화된 요금제 목록 조회");
        List<PricingPlan> plans = pricingPlanService.findAllActivePlans();
        return success(plans);
    }
    
    /**
     * plan_code로 요금제 조회
     * GET /api/v1/ops/plans/code/{planCode}
     * 공개 엔드포인트 - 입점사가 온보딩 신청 시 요금제 조회를 위해 필요
     */
    @PublicEndpoint(reason = "비로그인 Trinity 온보딩 요금제 코드 조회 GET /api/v1/ops/plans/code/{planCode}")
    @GetMapping("/code/{planCode}")
    public ResponseEntity<ApiResponse<PricingPlan>> getPlanByCode(@PathVariable String planCode) {
        log.debug("요금제 조회: planCode={}", planCode);
        PricingPlan plan = pricingPlanService.findByPlanCode(planCode)
            .orElseThrow(() -> new EntityNotFoundException("요금제를 찾을 수 없습니다: " + planCode));
        return success(plan);
    }
    
    /**
     * plan_id로 요금제 조회
     * GET /api/v1/ops/plans/{planId}
     * 공개 엔드포인트 - 입점사가 온보딩 신청 시 요금제 조회를 위해 필요
     */
    @PublicEndpoint(reason = "비로그인 Trinity 온보딩 요금제 ID 조회 GET /api/v1/ops/plans/{planId}")
    @GetMapping("/{planId}")
    public ResponseEntity<ApiResponse<PricingPlan>> getPlanById(@PathVariable String planId) {
        log.debug("요금제 조회: planId={}", planId);
        PricingPlan plan = pricingPlanService.findByPlanId(planId)
            .orElseThrow(() -> new EntityNotFoundException("요금제를 찾을 수 없습니다: " + planId));
        return success(plan);
    }
    
    /**
     * 모든 애드온 목록 조회
     * GET /api/v1/ops/plans/addons
     * Trinity 직원만 접근 가능
     * TODO: PricingAddon 엔티티 구현 후 실제 데이터 반환하도록 수정 필요
     */
    @GetMapping("/addons")
    public ResponseEntity<ApiResponse<List<?>>> getAddons() {
        OpsPermissionUtils.requireOps();
        log.debug("모든 애드온 목록 조회 (임시: 빈 배열 반환)");
        // TODO: PricingAddon 엔티티 및 서비스 구현 후 실제 데이터 반환
        return success(List.of());
    }
    
    /**
     * 요금제 생성
     * POST /api/v1/ops/plans
     * Trinity 직원만 접근 가능.
     * {@code @PreAuthorize} 가 {@code @Valid} 보다 먼저 평가되어 비OPS 는 바디 검증 전에 403.
     */
    @PostMapping
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<PricingPlan>> createPlan(
            @RequestBody(required = false) PricingPlanCreateRequest request,
            Authentication authentication) {
        OpsPermissionUtils.requireOps();
        BeanValidationSupport.validateRequired(validator, request);
        log.info("요금제 생성 요청: planCode={}, displayName={}", request.planCode(), request.displayName());
        
        String createdBy = authentication != null && authentication.getName() != null 
            ? authentication.getName() 
            : "SYSTEM";
        
        PricingPlan created = pricingPlanService.createPlan(request, createdBy);
        return created("요금제가 생성되었습니다.", created);
    }
    
    /**
     * 요금제 수정
     * PUT /api/v1/ops/plans/{planId}
     * Trinity 직원만 접근 가능.
     * {@code @PreAuthorize} 가 {@code @Valid} 보다 먼저 평가되어 비OPS 는 바디 검증 전에 403.
     */
    @PutMapping("/{planId}")
    @PreAuthorize(PermissionExpressionConstants.HAS_PLATFORM_OPS)
    public ResponseEntity<ApiResponse<PricingPlan>> updatePlan(
            @PathVariable String planId,
            @RequestBody(required = false) PricingPlanUpdateRequest request,
            Authentication authentication) {
        OpsPermissionUtils.requireOps();
        BeanValidationSupport.validateRequired(validator, request);
        log.info("요금제 수정 요청: planId={}", planId);
        
        String updatedBy = authentication != null && authentication.getName() != null 
            ? authentication.getName() 
            : "SYSTEM";
        
        PricingPlan updated = pricingPlanService.updatePlan(planId, request, updatedBy);
        return updated("요금제가 수정되었습니다.", updated);
    }
    
    /**
     * 요금제 비활성화
     * DELETE /api/v1/ops/plans/{planId}
     * Trinity 직원만 접근 가능
     */
    @DeleteMapping("/{planId}")
    public ResponseEntity<ApiResponse<Void>> deactivatePlan(
            @PathVariable String planId,
            Authentication authentication) {
        OpsPermissionUtils.requireOps();
        log.info("요금제 비활성화 요청: planId={}", planId);
        
        String deletedBy = authentication != null && authentication.getName() != null 
            ? authentication.getName() 
            : "SYSTEM";
        
        pricingPlanService.deactivatePlan(planId, deletedBy);
        return success("요금제가 비활성화되었습니다.");
    }
}

