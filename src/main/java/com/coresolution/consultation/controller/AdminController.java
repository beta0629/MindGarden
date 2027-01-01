package com.coresolution.consultation.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import jakarta.validation.Valid;
import jakarta.validation.groups.Default;
import org.springframework.validation.annotation.Validated;
import com.coresolution.consultation.constant.ServerErrorMessages;
import com.coresolution.consultation.util.ServerErrorResponses;
import com.coresolution.consultation.validation.OnAdminClientRegister;
import com.coresolution.consultation.validation.OnAdminConsultantRegister;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.ClientEngagementTypeConstants;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.dto.ClientPackagePaymentHistoryResponse;
import com.coresolution.consultation.dto.ClientRegistrationRequest;
import com.coresolution.consultation.dto.CheckoutSameDayRequest;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.ConsultantClientMappingResponse;
import com.coresolution.consultation.dto.admin.BulkMappingPaymentResult;
import com.coresolution.consultation.dto.ConsultantRegistrationRequest;
import com.coresolution.consultation.dto.ConsultationLogGroupSummaryResponse;
import com.coresolution.consultation.dto.ConsultationLogGroupedPage;
import com.coresolution.consultation.dto.ConsultationLogTimelineBoundaryResponse;
import com.coresolution.consultation.dto.ConsultationRecordListItemResponse;
import com.coresolution.consultation.dto.ConsultationsByDayOfWeekResponse;
import com.coresolution.consultation.dto.CounselingEnabledUpdateRequest;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.NewClientsStatisticsResponse;
import com.coresolution.consultation.dto.MappingStatusCloseRequest;
import com.coresolution.consultation.dto.MappingStatusCloseResponse;
import com.coresolution.consultation.dto.PartialRefundPreviewResponse;
import com.coresolution.consultation.dto.PendingPaymentPackageUpdateRequest;
import com.coresolution.consultation.dto.ScheduleReassignMappingCandidateResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingHistoryResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingPreviewResponse;
import com.coresolution.consultation.dto.ScheduleReassignMappingRequest;
import com.coresolution.consultation.dto.ScheduleReassignMappingResponse;
import com.coresolution.consultation.dto.WeeklyReservationsResponse;
import com.coresolution.consultation.dto.StaffRegistrationRequest;
import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.ClientPackagePaymentHistoryService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.consultation.entity.Client;
// 표준화 2025-12-05: 역할 체크를 공통코드 기반 동적 조회로 변경 (COMMON_CODE_SYSTEM_STANDARD.md 준수)
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultationRecord;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.exception.RefundLedgerNotRecordedException;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.AdminBulkMappingPaymentService;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.support.MergedPackageDisplayResolver.MergedPackageDisplay;
import com.coresolution.consultation.service.BranchService;
import com.coresolution.consultation.service.ClientMappingListPayloadService;
import com.coresolution.consultation.service.ClientStatsService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.RoleCommonCodeAuthorizationService;
import com.coresolution.consultation.service.ConsultantRatingService;
import com.coresolution.consultation.service.ConsultantStatsService;
import com.coresolution.consultation.service.ConsultationRecordPersonNameResolver;
import com.coresolution.consultation.service.ConsultationRecordService;
import com.coresolution.consultation.util.ConsultationLogGroupMode;
import com.coresolution.consultation.util.ConsultationLogTimelineSort;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.erp.ErpService;
import com.coresolution.consultation.service.erp.financial.FinancialTransactionService;
import com.coresolution.consultation.service.MenuService;
import com.coresolution.consultation.service.RealTimeStatisticsService;
import com.coresolution.consultation.service.ScheduleAutoCompleteService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.service.MappingTerminationService;
import com.coresolution.consultation.service.MappingUpdateService;
import com.coresolution.consultation.service.support.DeferredExternalCalls;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.core.security.OpsAccessGuard;
import com.coresolution.consultation.service.support.ConsultationRecordAccessGuard;
import com.coresolution.consultation.service.support.ConsultationRecordWriter;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.util.DashboardTrendPeriodUtils;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.consultation.util.LoginIdentifierUtils;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.util.LoginIdentifierUtils;
import com.coresolution.consultation.util.AdminListPaging;
import com.coresolution.consultation.util.PaymentReferenceVisibility;
import com.coresolution.consultation.util.PermissionCheckUtils;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.util.ClientPaymentHistorySsotUtils;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import com.coresolution.core.service.OnboardingService;
import com.coresolution.core.util.PaginationUtils;
import com.coresolution.core.util.StatusCodeHelper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.security.PermissionExpressionConstants;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.util.StringUtils;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/api/v1/admin") // 표준화 2025-12-06: API 경로 표준화
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@PreAuthorize("isAuthenticated()") // B8 (2026-06-14): 무가드 회귀 방지 fallback. 메서드 본문 inline ADMIN/STAFF 체크는 그대로 우선 적용.
public class AdminController extends BaseApiController {

    /**
     * 어드민 상담일지 조회 전용 최대 페이지 크기 상수.
     *
     * <p>전역 {@link PaginationUtils#MAX_PAGE_SIZE}(50) 캡으로 인해 발생한
     * "4월 데이터 미노출" P0 인시던트(2026-05-29)를 해소하기 위해 본 엔드포인트
     * ({@code GET /api/v1/admin/consultation-records})에 한해서만 캡을 200 으로 상향.
     * 참고: {@code docs/project-management/2026-05-29/CONSULTATION_LOG_VIEW_APRIL_MISSING_DEBUG.md}.</p>
     *
     * @since 2026-05-29
     */
    private static final int ADMIN_CONSULTATION_RECORDS_MAX_PAGE_SIZE = 200;

    /**
     * 어드민 목록(with-mapping-info / mappings / schedules) 전용 최대 페이지 크기.
     *
     * <p>전역 {@link PaginationUtils#MAX_PAGE_SIZE}(50) 보다 크게 두어 FE drain
     * round-trip 을 줄이되, 무제한 dump 는 금지한다. FE
     * {@code ADMIN_LIST_DRAIN_PAGE_SIZE} 와 정합.</p>
     *
     * @since 2026-09-23
     */
    private static final int ADMIN_LIST_MAX_PAGE_SIZE = 200;

    /**
     * 목록 envelope — {@code {listKey: 현재 페이지, count: 전체 건수, page, size}} ({@link AdminListPaging}).
     */
    private static <T> Map<String, Object> toPagedListData(String listKey, List<T> all, Integer page,
            Integer size) {
        com.coresolution.consultation.dto.AdminListPageResult<T> paged = AdminListPaging.slice(all, page, size);
        int[] resolved = AdminListPaging.resolve(page, size);
        Map<String, Object> data = new HashMap<>();
        data.put(listKey, paged.getContent());
        data.put("count", Math.toIntExact(paged.getTotalCount()));
        data.put("page", resolved[0]);
        data.put("size", resolved[1]);
        return data;
    }

    /**
     * STAFF 응답에서 매핑 DTO 의 {@code paymentReference} 만 숨긴다 (금액·연락처 유지).
     *
     * @param mappings 매핑 응답 목록
     * @param viewerRole 호출자 역할
     */
    private static void applyPaymentReferenceVisibility(
            List<ConsultantClientMappingResponse> mappings, UserRole viewerRole) {
        if (mappings == null || mappings.isEmpty()) {
            return;
        }
        for (ConsultantClientMappingResponse mapping : mappings) {
            if (mapping == null) {
                continue;
            }
            mapping.setPaymentReference(PaymentReferenceVisibility.visibleFor(
                    viewerRole, mapping.getPaymentReference()));
        }
    }

    /**
     * Admin list endpoints: page/size missing → force defaults (never full dump).
     * Hard max = {@link #ADMIN_LIST_MAX_PAGE_SIZE} (not global 50).
     *
     * @param page requested page (0-based); null → 0
     * @param size requested size; null → {@link PaginationUtils#DEFAULT_PAGE_SIZE}
     * @return non-null Pageable
     */
    private static Pageable resolveAdminListPageable(Integer page, Integer size) {
        int effectivePage = page != null ? page : 0;
        int effectiveSize = size != null ? size : PaginationUtils.DEFAULT_PAGE_SIZE;
        int validPage = Math.max(0, effectivePage);
        int validSize = Math.min(Math.max(1, effectiveSize), ADMIN_LIST_MAX_PAGE_SIZE);
        if (effectiveSize > ADMIN_LIST_MAX_PAGE_SIZE) {
            log.warn("⚠️ 어드민 목록 페이지 크기 캡 적용: 요청값={}, 제한값={}",
                    effectiveSize, validSize);
        }
        return PageRequest.of(validPage, validSize);
    }

    private final AdminService adminService;
    private final AdminBulkMappingPaymentService adminBulkMappingPaymentService;
    private final MappingTerminationService mappingTerminationService;
    private final AuditLogService auditLogService;
    private final MappingUpdateService mappingUpdateService;
    private final ClientPackagePaymentHistoryService clientPackagePaymentHistoryService;
    private final ClientMappingListPayloadService clientMappingListPayloadService;
    private final BranchService branchService;
    private final ScheduleService scheduleService;
    private final ScheduleAutoCompleteService scheduleAutoCompleteService;
    private final ClientPathAccessGuard clientPathAccessGuard;
    private final ResourceOwnerAccessGuard resourceOwnerAccessGuard;
    private final OpsAccessGuard opsAccessGuard;
    private final ConsultationRecordAccessGuard consultationRecordAccessGuard;
    private final ConsultationRecordService consultationRecordService;
    private final ConsultationRecordPersonNameResolver consultationRecordPersonNameResolver;
    private final DynamicPermissionService dynamicPermissionService;
    private final MenuService menuService;
    private final FinancialTransactionService financialTransactionService;
    private final ErpService erpService;
    private final ConsultantRatingService consultantRatingService;
    private final UserSocialAccountRepository userSocialAccountRepository;
    private final UserService userService;
    private final PersonalDataEncryptionUtil personalDataEncryptionUtil;
    private final UserPersonalDataCacheService userPersonalDataCacheService;
    private final ConsultantStatsService consultantStatsService;
    private final ClientStatsService clientStatsService;
    private final CommonCodeService commonCodeService;
    private final RoleCommonCodeAuthorizationService roleCommonCodeAuthorizationService;
    private final StatusCodeHelper statusCodeHelper;
    private final OnboardingService onboardingService;
    private final RealTimeStatisticsService realTimeStatisticsService;
    private final UserRepository userRepository;
    private final com.coresolution.consultation.service.ScheduleClientReminderSmsStatusService
            scheduleClientReminderSmsStatusService;
    private final com.coresolution.consultation.repository.ClientRepository clientRepository;
    private final com.coresolution.consultation.repository.ConsultantRepository consultantRepository;
    private final ScheduleRepository scheduleRepository;

    /**
     * /** 상담사 통계 정보 조회 (캐시 사용) /** GET /api/admin/consultants/with-stats/{id}
     */
    @GetMapping("/consultants/with-stats/{id}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultantWithStats(
            @PathVariable Long id, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantConsultantManagerAccess(session, id);
        log.info("📊 상담사 통계 조회 API 호출: consultantId={}", id);

        Map<String, Object> stats = consultantStatsService.getConsultantWithStats(id);

        return success(stats);
    }

    /**
     * /** 전체 상담사 통계 정보 조회 (테넌트별 필터링) /** GET /api/admin/consultants/with-stats
     */
    @GetMapping("/consultants/with-stats")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllConsultantsWithStats(
            HttpSession session) {
        log.info("📊 전체 상담사 통계 조회 API 호출");

        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        // 표준화 원칙: TenantContextHolder에 이미 설정된 tenantId 우선 사용 (TenantContextFilter에서 설정됨)
        // 없으면 SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        // ⚠️ tenantId는 필수 값입니다. 없으면 보안 위험 (다른 테넌트 데이터 접근 가능)
        String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            // TenantContextHolder에 없으면 SessionUtils에서 조회
            tenantId = SessionUtils.getTenantId(session);
        }

        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ [보안 오류] tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            log.error("❌ User 객체의 tenantId: {}", currentUser.getTenantId());
            log.error("❌ TenantContextHolder의 tenantId: {}",
                    com.coresolution.core.context.TenantContextHolder.getTenantId());
            log.error("❌ 세션 정보 확인: sessionId=***, 세션 tenantId={}",
                    session != null ? session.getAttribute(
                            com.coresolution.consultation.constant.SessionConstants.TENANT_ID)
                            : "null");

            // tenantId는 필수 값이므로 에러 반환
            String errorMessage = String.format(
                    "테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요. (보안상 tenantId는 필수입니다.)",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("🔍 현재 사용자 정보: userId={}, tenantId={}, 역할={}", currentUser.getId(), tenantId,
                currentUser.getRole());

        // TenantContextHolder에 tenantId 설정 (서비스에서 getRequiredTenantId() 사용을 위해)
        // 이미 설정되어 있을 수 있지만, 명시적으로 다시 설정하여 보장
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        List<Map<String, Object>> filteredStats =
                consultantStatsService.getAllConsultantsWithStatsByTenant(tenantId);
        log.info("📊 테넌트별 상담사 조회: tenantId={}, 조회된 수={}", tenantId, filteredStats.size());

        Map<String, Object> data = new HashMap<>();
        data.put("consultants", filteredStats);
        data.put("count", filteredStats.size());

        return success(data);
    }

    /**
     * /** 내담자 통계 정보 조회 (관리자, 스태프만 가능)
     */
    @GetMapping("/clients/with-stats/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getClientWithStats(
            @PathVariable Long id,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "clientId", id);
        log.info("📊 내담자 통계 조회 API 호출: clientId={}", id);

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 역할: {}", currentUser.getId(), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
        Map<String, Object> stats = clientStatsService.getClientWithStats(tenantId, id);

        return success(stats);
    }

    /**
     * /** 전체 내담자 통계 정보 조회 (관리자, 스태프만 가능)
     */
    @GetMapping("/clients/with-stats")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllClientsWithStats(
            HttpSession session) {
        log.info("📊 전체 내담자 통계 조회 API 호출");

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("🔍 현재 사용자 정보: tenantId={}, 역할={}", tenantId, currentUser.getRole());

        // TenantContextHolder에 tenantId 설정 (서비스에서 getRequiredTenantId() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        List<Map<String, Object>> filteredStats =
                clientStatsService.getAllClientsWithStatsByTenant(tenantId);
        log.info("📊 테넌트별 내담자 조회: tenantId={}, 조회된 수={}", tenantId, filteredStats.size());

        Map<String, Object> data = new HashMap<>();
        data.put("clients", filteredStats);
        data.put("count", filteredStats.size());

        return success(data);
    }

    /**
     * /** 회기관리 통계 조회
     */
    @GetMapping("/sessions/statistics")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSessionStatistics(
            HttpSession session) {
        log.info("🔍 회기관리 통계 조회");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }

        Map<String, Object> statistics = adminService.getSessionStatistics();

        return success(statistics);
    }

    /**
     * /** 회기관리 목록 조회
     */
    @GetMapping("/sessions")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSessions(HttpSession session) {
        log.info("🔍 회기관리 목록 조회");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }

        List<Map<String, Object>> sessions = adminService.getSessions();

        Map<String, Object> data = new HashMap<>();
        data.put("sessions", sessions);
        data.put("count", sessions.size());

        return success(data);
    }

    /**
     * /** 상담사 목록 조회 (전문분야 상세 정보 포함)
     */
    @GetMapping("/consultants")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllConsultants(HttpSession session) {
        log.info("🔍 상담사 목록 조회");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "CONSULTANT_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }

        User currentUser = SessionUtils.getCurrentUser(session);

        log.info("🔍 상담사 조회 권한 확인 완료: role={}", currentUser.getRole());

        // 표준화 원칙: SessionUtils.getTenantId() 사용
        String tenantId = SessionUtils.getTenantId(session);
        log.info("🔍 현재 사용자 tenantId: {}, 역할: {}", tenantId, currentUser.getRole());

        List<Map<String, Object>> consultantsWithSpecialty =
                adminService.getAllConsultantsWithSpecialty();
        log.info("📊 상담사 조회 완료: 조회된 수={}", consultantsWithSpecialty.size());

        Map<String, Object> data = new HashMap<>();
        data.put("consultants", consultantsWithSpecialty);
        data.put("count", consultantsWithSpecialty.size());

        return success(data);
    }

    /**
     * /** 휴무 정보를 포함한 상담사 목록 조회 (관리자 스케줄링용)
     */
    @GetMapping("/consultants/with-vacation")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllConsultantsWithVacationInfo(
            @RequestParam String date, HttpSession session) {
        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);
        log.info("🔍 휴무 정보를 포함한 상담사 목록 조회: date={}", date);

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("🔍 현재 사용자 정보: userId={}, tenantId={}, 역할={}", currentUser.getId(), tenantId,
                currentUser.getRole());

        // TenantContextHolder에 tenantId 설정 (서비스에서 getTenantId() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        List<Map<String, Object>> consultantsWithVacation =
                adminService.getAllConsultantsWithVacationInfo(date);
        log.info("📊 휴무 정보를 포함한 상담사 조회 완료: 조회된 수={}", consultantsWithVacation.size());

        Map<String, Object> data = new HashMap<>();
        data.put("consultants", consultantsWithVacation);
        data.put("count", consultantsWithVacation.size());

        return success(data);
    }

    /**
     * /** 상담사별 휴가 통계 조회
     */
    @GetMapping("/vacation-statistics")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultantVacationStats(
            @RequestParam(defaultValue = "month") String period, HttpSession session) {
        log.info("📊 상담사별 휴가 통계 조회: period={}", period);

        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("👤 현재 사용자 정보: userId={}, tenantId={}, 역할={}", currentUser.getId(), tenantId,
                currentUser.getRole());

        // TenantContextHolder에 tenantId 설정 (서비스에서 getTenantIdOrNull() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        Map<String, Object> vacationStats = adminService.getConsultantVacationStats(period);
        log.info("📊 상담사 휴무 통계 조회 완료");

        return success(vacationStats);
    }

    /**
     * /** 내담자 목록 조회 (관리자, 스태프만 가능)
     */
    @GetMapping("/clients")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllClients(HttpSession session) {
        log.info("🔍 내담자 목록 조회");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "CLIENT_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        // 표준화 원칙: SessionUtils.getTenantId() 사용
        String tenantId = SessionUtils.getTenantId(session);
        log.info("🔍 현재 사용자 tenantId: {}", tenantId);

        List<Client> clients = adminService.getAllClients();
        log.info("📊 내담자 목록 조회 완료: 조회된 수={}", clients.size());

        Map<String, Object> data = new HashMap<>();
        data.put("clients", clients);
        data.put("count", clients.size());

        return success(data);
    }

    /**
     * /** 통합 내담자 데이터 조회 (관리자, 스태프만 가능)
     */
    @GetMapping("/clients/with-mapping-info")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllClientsWithMappingInfo(
            HttpSession session,
            @RequestParam(value = "view", required = false) String view,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        log.info("🔍 통합 내담자 데이터 조회 view={}", view);

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("🔍 현재 사용자 정보: userId={}, tenantId={}, 역할={}", currentUser.getId(), tenantId,
                currentUser.getRole());

        // TenantContextHolder에 tenantId 설정 (서비스에서 getTenantId() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        Pageable appliedPageable = resolveAdminListPageable(page, size);
        com.coresolution.consultation.dto.AdminListPageResult<Map<String, Object>> pageResult =
                adminService.getClientsWithMappingInfoPage(view, appliedPageable);
        List<Map<String, Object>> clientsWithMappingInfo = pageResult.getContent();
        long totalCount = pageResult.getTotalCount();
        log.info(
                "🔍 통합 내담자 데이터 조회 완료 - 전체: {}, 페이지: {}건, tenantId: {}, view={}, page={}, size={}",
                totalCount, clientsWithMappingInfo.size(), tenantId, view,
                appliedPageable.getPageNumber(), appliedPageable.getPageSize());

        Map<String, Object> data = new HashMap<>();
        data.put("clients", clientsWithMappingInfo);
        data.put("count", totalCount);
        data.put("page", appliedPageable.getPageNumber());
        data.put("size", appliedPageable.getPageSize());

        return success(data);
    }

    /**
     * /** 상담사별 매칭된 내담자 목록 조회 (스케줄 등록용)
     */
    /**
     * 상담사별 매칭 내담자 목록.
     * <p>page/size 생략 시 전체(하위 호환). 지정 시 Spring page 0-base로 슬라이스하며
     * totalElements/totalPages 를 함께 반환한다.
     * lastSessionDate 는 mapping.getClient()({@link User})가 아니라,
     * 상담사·내담자 스코프 COMPLETED 일정의 MAX(date) SSOT(없으면 null).
     * {@link Client#getLastSessionDate()} 는 {@code @Transient} 이므로 DB 조회만으로는 채울 수 없다.
     */
    @GetMapping("/mappings/consultant/{consultantId}/clients")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getClientsByConsultantMapping(
            @PathVariable Long consultantId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String status,
            HttpSession session) {
        resourceOwnerAccessGuard.requireConsultantSelfOrManagerAccess(session, consultantId);
        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_VIEW", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        User sessionUser = SessionUtils.getCurrentUser(session);
        if (sessionUser == null) {
            log.warn("❌ 세션에서 사용자 정보를 찾을 수 없습니다");
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다");
        }

        final User currentUser = userService.findByEmail(sessionUser.getEmail())
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        log.info("🔍 현재 사용자 정보 - ID: {}, 이메일: {}, 역할: {}, 브랜치코드: {}", currentUser.getId(),
                EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole(), currentUser.getBranchCode());

        String currentBranchCode = currentUser.getBranchCode();
        if (currentBranchCode != null) {
            log.info("🔧 사용자 정보에서 브랜치 코드 가져옴 (레거시 호환): {}", currentBranchCode);
        }

        if (currentBranchCode == null) {
            log.info("🔧 브랜치 코드가 없지만 상담사 매칭 조회는 계속 진행");
        }

        log.info("🔍 상담사별 매칭된 내담자 목록 조회 - 상담사 ID: {}", consultantId);

        String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = SessionUtils.getTenantId(session);
        }
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ [보안] tenantId가 필수입니다. 사용자 ID: {}, 역할: {}", currentUser.getId(),
                    currentUser.getRole());
            throw new IllegalArgumentException(
                    String.format("테넌트 정보가 없습니다. 사용자 ID: %d. 관리자에게 문의하세요.", currentUser.getId()));
        }
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        userRepository.findByTenantIdAndId(tenantId, consultantId)
                .orElseThrow(() -> new RuntimeException("상담사를 찾을 수 없습니다: " + consultantId));

        // 이메일로 다시 조회하지 않는다 — 테넌트+상담사 ID로만 매핑을 읽는다.
        List<ConsultantClientMapping> mappings =
                adminService.getMappingsByConsultantId(consultantId);

        log.info("🔍 조회된 전체 매칭 수: {}", mappings.size());
        for (ConsultantClientMapping m : mappings) {
            log.info("🔍 매칭 상세 - ID: {}, 결제상태: {}, 상태: {}", 
                    m.getId(), m.getPaymentStatus(), m.getStatus());
        }

        // ConsultantServiceImpl 과 동일 SSOT: 상담사·내담자 COMPLETED 일정 MAX(date)
        List<Long> mappingClientIdsForLastSession = mappings.stream()
                .map(m -> m.getClient() != null ? m.getClient().getId() : null)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, LocalDate> lastSessionDateByClientId = loadLastCompletedSessionDatesByConsultantAndClients(
                tenantId, consultantId, mappingClientIdsForLastSession);

        Map<Long, MergedPackageDisplay> mergedDisplayByIdForConsultant =
                adminService.resolveMergedPackageDisplayMap(tenantId, mappings);

        List<Map<String, Object>> activeMappings = mappings.stream()
                .filter(mapping -> {
                    // 표준화 2025-12-08: 필터링 로직 개선 - 모든 활성 매핑 포함
                    boolean isActive = mapping.getStatus() != ConsultantClientMapping.MappingStatus.TERMINATED
                            && mapping.getStatus() != ConsultantClientMapping.MappingStatus.CANCELLED;
                    boolean hasValidPaymentStatus = mapping.getPaymentStatus() != null
                            && (statusCodeHelper.isStatus("PAYMENT_STATUS",
                                    mapping.getPaymentStatus().toString(), "APPROVED")
                                    || statusCodeHelper.isStatus("PAYMENT_STATUS",
                                            mapping.getPaymentStatus().toString(), "PENDING"));
                    
                    boolean included = isActive && hasValidPaymentStatus;
                    if (!included) {
                        log.debug("🔍 매칭 필터링 제외 - ID: {}, 결제상태: {}, 상태: {}, isActive: {}, hasValidPaymentStatus: {}", 
                                mapping.getId(), mapping.getPaymentStatus(), mapping.getStatus(), isActive, hasValidPaymentStatus);
                    }
                    return included;
                })
                .map(mapping -> {
                    Map<String, Object> data = new java.util.HashMap<>();
                    try {
                        data.put("id", mapping.getId());

                        // 표준화 2025-12-08: 개인정보 복호화 (캐시 활용)
                        if (mapping.getClient() != null) {
                            Map<String, String> decryptedClient = userPersonalDataCacheService
                                    .getDecryptedUserData(mapping.getClient());
                            String clientName =
                                    decryptedClient != null ? decryptedClient.get("name")
                                            : mapping.getClient().getName();
                            String clientEmail =
                                    decryptedClient != null ? decryptedClient.get("email")
                                            : mapping.getClient().getEmail();
                            String clientPhone =
                                    decryptedClient != null ? decryptedClient.get("phone")
                                            : mapping.getClient().getPhone();

                            data.put("client",
                                    Map.of("id", mapping.getClient().getId(), "name",
                                            clientName != null ? clientName : "", "email",
                                            clientEmail != null ? clientEmail : "", "phone",
                                            clientPhone != null ? clientPhone : "", "status",
                                            statusCodeHelper.getStatusCode("MAPPING_STATUS",
                                                    "ACTIVE") != null ? "ACTIVE" : "ACTIVE", // Client
                                                                                             // 엔티티에
                                                                                             // status
                                                                                             // 필드가
                                                                                             // 없으므로
                                                                                             // 기본값
                                                                                             // 사용
                                            "createdAt",
                                            mapping.getClient().getCreatedAt() != null
                                                    ? mapping.getClient().getCreatedAt().toString()
                                                    : ""));
                            // mapping.client 는 User — lastSessionDate 는 스케줄 SSOT 맵에서 채움
                            LocalDate lastSessionDate =
                                    lastSessionDateByClientId.get(mapping.getClient().getId());
                            data.put("lastSessionDate",
                                    lastSessionDate != null ? lastSessionDate.toString() : null);
                        }

                        data.put("totalSessions", mapping.getTotalSessions());
                        data.put("usedSessions", mapping.getUsedSessions());
                        data.put("remainingSessions", mapping.getRemainingSessions());
                        data.put("packageName", mapping.getPackageName());
                        MergedPackageDisplay mergedDisplay = mapping.getId() != null
                                ? mergedDisplayByIdForConsultant.getOrDefault(
                                        mapping.getId(), MergedPackageDisplay.plain(mapping.getPackageName()))
                                : MergedPackageDisplay.plain(mapping.getPackageName());
                        data.put("displayPackageName", mergedDisplay.displayPackageName());
                        data.put("mergedPackageNames", mergedDisplay.mergedPackageNames());
                        data.put("paymentStatus", mapping.getPaymentStatus().toString());
                        // 보안 라운드 2 (2026-06-03): 상담사 호출 시 결제 금액·결제일·결제 수단·결제 참조 필드는 응답에서 제외.
                        // ADMIN/STAFF 호출 시에만 표시한다. UserRole.isProfessionalProvider() == false 인 경우에만 채운다.
                        if (!isProfessionalProviderCaller(currentUser)) {
                            data.put("packagePrice", mapping.getPackagePrice());
                            data.put("paymentMethod", mapping.getPaymentMethod());
                            data.put("paymentReference", PaymentReferenceVisibility.visibleFor(
                                    SessionUtils.getRole(session), mapping.getPaymentReference()));
                            data.put("paymentDate", mapping.getPaymentDate());
                        }
                        data.put("mappingId", mapping.getId());
                        data.put("startDate", mapping.getStartDate());
                        data.put("endDate", mapping.getEndDate());
                        data.put("status", mapping.getStatus());
                        data.put("createdAt", mapping.getCreatedAt());
                        data.put("assignedAt", mapping.getAssignedAt());
                    } catch (Exception e) {
                        log.warn("매칭 ID {} 정보 추출 실패: {}", mapping.getId(), e.getMessage());
                    }
                    return data;
                }).collect(java.util.stream.Collectors.toList());

        log.info("🔍 필터링 후 활성 매칭 수: {} (전체: {})", activeMappings.size(), mappings.size());
        if (activeMappings.isEmpty() && !mappings.isEmpty()) {
            log.warn("⚠️ 매칭 데이터가 있지만 필터링으로 인해 모두 제외되었습니다. 결제상태를 확인하세요.");
        }

        // assignedAt 최신순 (FE 기존 정렬과 동일)
        activeMappings.sort((a, b) -> {
            Object aAt = a.get("assignedAt");
            Object bAt = b.get("assignedAt");
            String aStr = aAt != null ? aAt.toString() : "";
            String bStr = bAt != null ? bAt.toString() : "";
            return bStr.compareTo(aStr);
        });

        // statusCounts 는 상태 필터·페이징 전 전체 활성 매핑 기준 (칩 ALL/상태별 총계 SSOT)
        Map<String, Long> statusCounts = new HashMap<>();
        statusCounts.put("ALL", (long) activeMappings.size());
        for (Map<String, Object> mappingRow : activeMappings) {
            Object statusValue = mappingRow.get("status");
            if (statusValue == null) {
                continue;
            }
            String statusKey = statusValue.toString();
            statusCounts.merge(statusKey, 1L, Long::sum);
        }

        String statusFilter = status != null ? status.trim() : "";
        if (!statusFilter.isEmpty() && !"ALL".equalsIgnoreCase(statusFilter)) {
            final String wantedStatus = statusFilter;
            activeMappings = activeMappings.stream()
                    .filter(mappingRow -> {
                        Object statusValue = mappingRow.get("status");
                        return statusValue != null
                                && wantedStatus.equalsIgnoreCase(statusValue.toString());
                    })
                    .collect(Collectors.toList());
        }

        Map<String, Object> data = new HashMap<>();
        data.put("statusCounts", statusCounts);
        int totalElements = activeMappings.size();
        if (page != null || size != null) {
            int pageIndex = page != null && page >= 0 ? page : 0;
            int pageSize = size != null && size > 0
                    ? Math.min(size, AdminListPaging.MAX_PAGE_SIZE)
                    : PaginationUtils.DEFAULT_PAGE_SIZE;
            int from = Math.min(pageIndex * pageSize, totalElements);
            int to = Math.min(from + pageSize, totalElements);
            List<Map<String, Object>> pageSlice = activeMappings.subList(from, to);
            int totalPages = pageSize <= 0 ? 0 : (int) Math.ceil((double) totalElements / pageSize);
            data.put("mappings", pageSlice);
            data.put("count", pageSlice.size());
            data.put("totalElements", totalElements);
            data.put("totalPages", totalPages);
            data.put("currentPage", pageIndex);
            data.put("size", pageSize);
        } else {
            data.put("mappings", activeMappings);
            data.put("count", totalElements);
            data.put("totalElements", totalElements);
        }

        return success(data);
    }

    /**
     * 상담사·내담자별 COMPLETED 일정 최근일 배치 조회.
     * {@link com.coresolution.consultation.service.impl.ConsultantServiceImpl} 과 동일 SSOT.
     *
     * @param tenantId 테넌트 ID
     * @param consultantId 상담사 ID
     * @param clientIds 내담자 ID 목록
     * @return clientId → MAX(COMPLETED schedule.date)
     */
    private Map<Long, LocalDate> loadLastCompletedSessionDatesByConsultantAndClients(
            String tenantId, Long consultantId, List<Long> clientIds) {
        if (tenantId == null || tenantId.isBlank() || consultantId == null
                || clientIds == null || clientIds.isEmpty()) {
            return Map.of();
        }
        try {
            List<Object[]> rows = scheduleRepository.findMaxCompletedSessionDateByConsultantAndClientIds(
                    tenantId, consultantId, clientIds, ScheduleStatus.COMPLETED);
            Map<Long, LocalDate> out = new HashMap<>();
            for (Object[] row : rows) {
                if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
                    continue;
                }
                Long cid = ((Number) row[0]).longValue();
                LocalDate maxDate = (LocalDate) row[1];
                out.put(cid, maxDate);
            }
            return out;
        } catch (Exception e) {
            log.warn("⚠️ 상담사 매칭 내담자 lastSessionDate 배치 조회 실패: tenantId={}, consultantId={}, error={}",
                    tenantId, consultantId, e.getMessage());
            return Map.of();
        }
    }

    /**
     * 호출자가 상담·놀이·언어 등 전문가 역할인지 판단한다.
     *
     * <p>보안 라운드 2 (2026-06-03): 상담사 메시지함·내담자 목록 응답에 결제 금액/결제일 등 금융 정보가
     * 노출되지 않도록, 응답 빌더에서 본 메서드로 호출자 역할을 확인한 뒤 결제 필드를 마스킹/제거한다.
     *
     * @param caller 현재 호출자 User (세션에서 조회)
     * @return CONSULTANT (4종 SSOT 후 전문가 단일 role) 인 경우 true.
     *         세부 specialization(놀이·언어 등) 은 users.professional_provider_type_code 로 표현됨.
     */
    private boolean isProfessionalProviderCaller(User caller) {
        if (caller == null) {
            return false;
        }
        return caller.resolvesAsProfessionalProvider();
    }

    /**
     * 매칭 목록 조회에 사용할 내담자 id를 호출자 역할·소유권으로 정한다.
     *
     * <p>{@link ClientPathAccessGuard#requireClientAccess} 로 검증한다.
     * CLIENT 는 본인 id만, CONSULTANT 는 매칭된 내담자만, ADMIN·STAFF 는 같은 테넌트만 허용한다.
     * CLIENT 는 요청 값을 쓰지 않고 세션 사용자 id로만 조회한다.</p>
     *
     * @param session           현재 세션
     * @param requestedClientId 쿼리 clientId
     * @return 조회에 사용할 내담자 id
     * @throws org.springframework.security.access.AccessDeniedException 소유권·매칭·테넌트 위반
     */
    private Long resolveMappingsClientIdForCaller(HttpSession session, Long requestedClientId) {
        User caller = clientPathAccessGuard.requireClientAccess(session, requestedClientId);
        if (caller.getRole() != null && caller.getRole().isClient()) {
            return caller.getId();
        }
        return requestedClientId;
    }

    /**
     * 내담자별 매칭 조회.
     *
     * <p>CLIENT 는 본인 id만, CONSULTANT 는 매칭된 내담자만, ADMIN·STAFF 는 같은 테넌트만
     * {@link ClientPathAccessGuard#requireClientAccess} 로 허용한다.
     * 다른 테넌트 행은 {@link AdminService#getMappingsByClient(Long)} 가
     * 호출자 테넌트({@code TenantContextHolder})로만 조회하는 기존 경로를 유지한다.</p>
     *
     * <p>money-path SSOT 보강 필드({@code paymentAmount}, {@code productTitle},
     * {@code lineTotalMinor}, {@code paymentProvider})는
     * {@link ClientMappingListPayloadService} 가 채운다.</p>
     *
     * @param clientId 요청 내담자 ID
     * @param session  현재 세션
     * @return 매핑 목록·건수
     * @throws org.springframework.security.access.AccessDeniedException
     *         소유권·매칭·테넌트 조건을 만족하지 않을 때
     * @author CoreSolution
     * @since 2026-09-17
     */
    @GetMapping("/mappings/client")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getMappingsByClient(
            @RequestParam Long clientId,
            HttpSession session) {
        Long queryClientId = resolveMappingsClientIdForCaller(session, clientId);
        log.info("내담자별 매칭 조회: clientId={}", queryClientId);
        List<ConsultantClientMapping> mappings = adminService.getMappingsByClient(queryClientId);
        UserRole viewerRole = SessionUtils.getRole(session);
        List<Map<String, Object>> mappingData =
                clientMappingListPayloadService.buildPayloads(mappings, viewerRole);

        Map<String, Object> data = new HashMap<>();
        data.put("mappings", mappingData);
        data.put("count", mappingData.size());

        return success("내담자별 매칭 조회 성공", data);
    }

    /**
     * /** 매칭 통계 정보 조회 (위젯용) /** GET /api/admin/mappings/stats
     */
    @GetMapping("/mappings/stats")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getMappingStats(HttpSession session) {
        log.info("📊 매칭 통계 조회 API 호출");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_VIEW", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(
                    ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
        }
        // 센터 전체 매칭 집계 — CONSULTANT/CLIENT 는 403 (self-scoped clients API 와 분리)
        clientPathAccessGuard.requireTenantManagerForRead(session);

        List<ConsultantClientMapping> mappings = adminService.getAllMappings();

        long totalMappings = mappings.size();
        long activeMappings = mappings.stream()
                .filter(m -> statusCodeHelper.isStatus("MAPPING_STATUS",
                        m.getStatus() != null ? m.getStatus().toString() : "", "ACTIVE"))
                .count();
        long completedMappings = mappings.stream()
                .filter(m -> statusCodeHelper.isStatus("MAPPING_STATUS",
                        m.getStatus() != null ? m.getStatus().toString() : "", "COMPLETED"))
                .count();
        long pendingMappings = mappings.stream()
                .filter(m -> statusCodeHelper.isStatus("MAPPING_STATUS",
                        m.getStatus() != null ? m.getStatus().toString() : "", "PENDING"))
                .count();

        Map<String, Object> stats = new java.util.HashMap<>();
        stats.put("totalMappings", totalMappings);
        stats.put("activeMappings", activeMappings);
        stats.put("completedMappings", completedMappings);
        stats.put("pendingMappings", pendingMappings);
        stats.put("lastUpdated", java.time.LocalDateTime.now());

        log.info("📊 매칭 통계 조회 완료: 전체={}, 활성={}, 완료={}, 대기={}", totalMappings, activeMappings,
                completedMappings, pendingMappings);

        return success(stats);

    }

    /**
     * 통합 사용자 관리 KPI count-only.
     *
     * <p>{@code GET /api/v1/admin/user-management/kpi-counts}.
     * 풀 mappings·schedules 리스트를 내리지 않고 DB COUNT 만 반환한다.</p>
     *
     * @param session HTTP 세션
     * @return activeMappings, totalMappings, totalSchedules, todaySchedules
     * @author CoreSolution
     * @since 2026-09-08
     */
    @GetMapping("/user-management/kpi-counts")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUserManagementKpiCounts(HttpSession session) {
        log.info("📊 사용자 관리 KPI count-only 조회");

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 역할: {}", currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(String.format(
                    "테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole()));
        }

        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
        Map<String, Object> counts = adminService.getUserManagementKpiCounts(tenantId);
        return success(counts);
    }

    /**
     * /** 오늘의 통계 조회 (위젯용) /** GET /api/admin/today-stats
     */
    @GetMapping("/today-stats")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getTodayStats(HttpSession session) {
        log.info("📊 오늘의 통계 조회 API 호출");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "DASHBOARD_VIEW", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 → TenantContextHolder 순서)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null) {
            tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        }

        java.time.LocalDate today = java.time.LocalDate.now();
        java.time.LocalDate weekAgo = today.minusDays(7);

        // 오늘의 통계
        List<com.coresolution.consultation.entity.Schedule> todaySchedules =
                scheduleService.getSchedulesByDate(today, null);

        long totalToday = todaySchedules.size();
        long completedToday = todaySchedules.stream()
                .filter(s -> statusCodeHelper.isStatus("SCHEDULE_STATUS",
                        s.getStatus() != null ? s.getStatus().toString() : "", "COMPLETED"))
                .count();
        long inProgressToday = todaySchedules.stream()
                .filter(s -> statusCodeHelper.isStatus("SCHEDULE_STATUS",
                        s.getStatus() != null ? s.getStatus().toString() : "", "IN_PROGRESS"))
                .count();
        long cancelledToday = todaySchedules.stream()
                .filter(s -> statusCodeHelper.isStatus("SCHEDULE_STATUS",
                        s.getStatus() != null ? s.getStatus().toString() : "", "CANCELLED"))
                .count();
        long bookedToday = todaySchedules.stream()
                .filter(s -> statusCodeHelper.isStatus("SCHEDULE_STATUS",
                        s.getStatus() != null ? s.getStatus().toString() : "", "BOOKED"))
                .count();

        // 지난 주 동일 요일 통계 (증가율 계산용)
        java.time.LocalDate lastWeekSameDay = today.minusDays(7);
        List<com.coresolution.consultation.entity.Schedule> lastWeekSchedules =
                scheduleService.getSchedulesByDate(lastWeekSameDay, null);

        long lastWeekTotal = lastWeekSchedules.size();
        long lastWeekCompleted = lastWeekSchedules.stream()
                .filter(s -> statusCodeHelper.isStatus("SCHEDULE_STATUS",
                        s.getStatus() != null ? s.getStatus().toString() : "", "COMPLETED"))
                .count();
        long lastWeekBooked = lastWeekSchedules.stream()
                .filter(s -> statusCodeHelper.isStatus("SCHEDULE_STATUS",
                        s.getStatus() != null ? s.getStatus().toString() : "", "BOOKED"))
                .count();

        // 증가율 계산
        double bookedGrowthRate = lastWeekBooked > 0
                ? ((double) (bookedToday - lastWeekBooked) / lastWeekBooked) * 100
                : 0.0;
        double completedGrowthRate = lastWeekCompleted > 0
                ? ((double) (completedToday - lastWeekCompleted) / lastWeekCompleted) * 100
                : 0.0;

        // 총 사용자 증가율 계산 (이번 주 vs 지난 주)
        long currentWeekUsers =
                adminService.getAllConsultants().size() + adminService.getAllClients().size();
        // 지난 주 사용자 수는 이번 주 기준으로 계산 (실제로는 지난 주 데이터가 필요하지만, 간단하게 현재 데이터 사용)
        // TODO: 실제 지난 주 데이터를 조회하도록 개선 필요
        long lastWeekUsers = currentWeekUsers; // 임시로 동일 값 사용 (실제 데이터 없음)
        double totalUsersGrowthRate = 0.0; // 데이터가 없으면 0

        Map<String, Object> stats = new java.util.HashMap<>();
        stats.put("totalToday", totalToday);
        stats.put("completedToday", completedToday);
        stats.put("inProgressToday", inProgressToday);
        stats.put("cancelledToday", cancelledToday);
        stats.put("bookedToday", bookedToday);
        stats.put("date", today);
        stats.put("lastUpdated", java.time.LocalDateTime.now());

        // 증가율 추가 (데이터가 있을 때만)
        if (lastWeekBooked > 0) {
            stats.put("bookedGrowthRate", Math.round(bookedGrowthRate * 10.0) / 10.0);
        }
        if (lastWeekCompleted > 0) {
            stats.put("completedGrowthRate", Math.round(completedGrowthRate * 10.0) / 10.0);
        }
        if (lastWeekUsers > 0 && currentWeekUsers != lastWeekUsers) {
            stats.put("totalUsersGrowthRate", Math.round(totalUsersGrowthRate * 10.0) / 10.0);
        }

        log.info("📊 오늘의 통계 조회 완료: 전체={}, 완료={}, 진행중={}, 취소={}, 예약 증가율={}%, 완료 증가율={}%",
                totalToday, completedToday, inProgressToday, cancelledToday, bookedGrowthRate,
                completedGrowthRate);

        return success(stats);

    }

    /**
     * 입금 대기 통계 조회 (위젯용).
     * money-path SSOT: 환불·취소 제외 후 pgAmount→paymentAmount→… 합산.
     * GET /api/v1/admin/pending-deposit-stats
     */
    @GetMapping("/pending-deposit-stats")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getPendingDepositStats(
            HttpSession session) {
        log.info("📊 입금 대기 통계 조회 API 호출");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_VIEW", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(
                    ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
        }
        // 입금 대기 금액 집계 — 관리자·사무원만 (money-path)
        clientPathAccessGuard.requireTenantManagerForRead(session);

        List<ConsultantClientMapping> pendingDeposits =
                adminService.getPendingDepositMappings();
        List<Map<String, Object>> payloads =
                clientMappingListPayloadService.buildPayloads(pendingDeposits);

        List<Map<String, Object>> waitingPayloads = payloads.stream()
                .filter(p -> !ClientPaymentHistorySsotUtils.isRefundedOrCancelled(p))
                .collect(Collectors.toList());

        Set<Long> waitingIds = waitingPayloads.stream()
                .map(AdminController::payloadMappingId)
                .filter(id -> id != null)
                .collect(Collectors.toCollection(HashSet::new));

        long count = waitingPayloads.size();
        long totalAmount = waitingPayloads.stream()
                .mapToLong(ClientPaymentHistorySsotUtils::resolveAmount)
                .sum();

        long oldestHours = 0;
        if (!waitingIds.isEmpty()) {
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            oldestHours = pendingDeposits.stream()
                    .filter(m -> m.getId() != null && waitingIds.contains(m.getId()))
                    .filter(m -> m.getCreatedAt() != null)
                    .mapToLong(m -> java.time.Duration.between(m.getCreatedAt(), now).toHours())
                    .max()
                    .orElse(0L);
        }

        Map<String, Object> stats = new java.util.HashMap<>();
        stats.put("count", count);
        stats.put("totalAmount", totalAmount);
        stats.put("oldestHours", oldestHours);
        stats.put("lastUpdated", java.time.LocalDateTime.now());

        log.info("📊 입금 대기 통계 조회 완료: 건수={}, 총금액={}, 최장대기={}시간", count, totalAmount,
                oldestHours);

        return success(stats);

    }

    /**
     * /** 오늘의 스케줄 조회 (관리자용) /** GET /api/admin/schedules/today
     */
    @GetMapping("/schedules/today")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getTodaySchedules(
            HttpSession session) {
        log.info("📅 오늘의 스케줄 조회 API 호출");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "SCHEDULE_VIEW", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }

        java.time.LocalDate today = java.time.LocalDate.now();
        List<com.coresolution.consultation.entity.Schedule> schedules =
                scheduleService.getSchedulesByDate(today, null);

        List<Map<String, Object>> scheduleData = schedules.stream().map(s -> {
            Map<String, Object> data = new java.util.HashMap<>();
            data.put("id", s.getId());
            data.put("date", s.getDate());
            data.put("startTime", s.getStartTime());
            data.put("endTime", s.getEndTime());
            data.put("status", s.getStatus() != null ? s.getStatus().toString() : "UNKNOWN");
            return data;
        }).collect(java.util.stream.Collectors.toList());

        return success(scheduleData);

    }

    /**
     * 재무 요약 조회 /** GET /api/admin/finance/summary
     */
    @GetMapping("/finance/summary")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getFinanceSummary(HttpSession session) {
        log.info("💰 재무 요약 조회 API 호출");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "FINANCE_VIEW", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }

        Map<String, Object> summary = new java.util.HashMap<>();
        summary.put("totalRevenue", 0);
        summary.put("pendingPayments", 0);
        summary.put("lastUpdated", java.time.LocalDateTime.now());

        return success(summary);

    }

    /**
     * 매칭 목록 조회 (중앙화 - 모든 매칭 조회)
     */
    @GetMapping("/mappings")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getAllMappings(HttpSession session,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        log.info("🔍 매칭 목록 조회 (중앙화) page={} size={}", page, size);

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_VIEW", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException(
                    ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
        }
        // 센터 전체 매칭 목록 — CONSULTANT/CLIENT 는 403.
        // 상담사 self-scoped 는 GET /mappings/consultant/{id}/clients (MAPPING_VIEW 유지).
        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("🔍 현재 사용자 정보: userId={}, tenantId={}, 역할={}", currentUser.getId(), tenantId,
                currentUser.getRole());

        // TenantContextHolder에 tenantId 설정 (서비스에서 getTenantId() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        Pageable appliedPageable = resolveAdminListPageable(page, size);
        com.coresolution.consultation.dto.AdminListPageResult<ConsultantClientMapping> pageResult =
                adminService.getMappingsPage(appliedPageable);
        List<ConsultantClientMapping> mappings = pageResult.getContent();
        long totalMappingCount = pageResult.getTotalCount();
        adminService.prepareMappingsPageForListResponse(mappings);
        log.info("🔍 매칭 목록 조회 완료 - 전체 {}개, 페이지 {}건 (page={}, size={})",
                totalMappingCount, mappings.size(), appliedPageable.getPageNumber(),
                appliedPageable.getPageSize());

        LocalDate occupyingScheduleFromDate = LocalDate.now();
        Set<String> consultantClientKeysWithOccupyingSchedules =
                adminService.getConsultantClientKeysWithOccupyingSchedulesOnOrAfter(tenantId,
                        occupyingScheduleFromDate);
        Set<Long> mappingIdsWithConsultationSchedule =
                adminService.getMappingIdsWithOccupyingConsultationSchedules(tenantId);
        // 날짜 무관·COMPLETED 포함 쌍 이력 — 카드 「일정 이력 있음」표시.
        // 가예약 일정등록 차단은 hasOpenOccupyingConsultationSchedule(현재 mappingId OPEN)만.
        Set<String> consultantClientKeysWithAnyOccupyingConsultation =
                adminService.getConsultantClientKeysWithOccupyingConsultationSchedules(tenantId);
        Set<Long> mappingIdsWithOpenOccupyingConsultation =
                adminService.getMappingIdsWithOpenOccupyingConsultationSchedules(tenantId);
        Map<Long, LocalDate> nextConsultationDateByMappingId =
                adminService.getNextConsultationDateByMappingId(tenantId, occupyingScheduleFromDate);
        List<Long> mappingIdsForSms = mappings.stream()
                .map(ConsultantClientMapping::getId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, List<Map<String, Object>>> consultationSchedulesByMappingId =
                adminService.getConsultationSchedulesByMappingId(tenantId, mappingIdsForSms);
        // consultationSchedules: mappingId 스코프·COMPLETED 포함·매 목록 조회 재조회(스냅샷 금지)
        Map<Long, com.coresolution.consultation.dto.ClientReminderSmsStatusDto> nextReminderSmsByMappingId =
                scheduleClientReminderSmsStatusService.resolveForNextConsultationByMappingIds(
                        tenantId, occupyingScheduleFromDate, mappingIdsForSms);

        List<Long> mappingClientIds = mappings.stream()
                .map(m -> m.getClient() != null ? m.getClient().getId() : null)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, MergedPackageDisplay> mergedDisplayByIdForList =
                adminService.resolveMergedPackageDisplayMap(tenantId, mappings);

        Map<Long, String> vehiclePlateByClientId = new HashMap<>();
        Map<Long, String> engagementTypeByClientId = new HashMap<>();
        if (!mappingClientIds.isEmpty()) {
            try {
                clientRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, mappingClientIds)
                        .forEach(client -> {
                            vehiclePlateByClientId.put(client.getId(), client.getVehiclePlate());
                            engagementTypeByClientId.put(client.getId(), client.getEngagementType());
                        });
            } catch (Exception e) {
                log.warn("⚠️ 매핑 목록 차량번호 배치 조회 실패: tenantId={}, error={}", tenantId, e.getMessage());
            }
        }
        Map<Long, Long> completedConsultationCountByClientId =
                adminService.getCompletedConsultationCountByClientId(tenantId, mappingClientIds);
        Map<Long, List<Map<String, Object>>> consultationSchedulesByClientId =
                adminService.getConsultationSchedulesByClientId(tenantId, mappingClientIds);
        Map<Long, Long> mappingIdToClientIdForPayment = new HashMap<>();
        Set<Long> institutionLinkClientIdsForPayment = new HashSet<>();
        for (ConsultantClientMapping mappingForPayment : mappings) {
            if (mappingForPayment == null || mappingForPayment.getId() == null
                    || mappingForPayment.getClient() == null
                    || mappingForPayment.getClient().getId() == null) {
                continue;
            }
            Long paymentClientId = mappingForPayment.getClient().getId();
            mappingIdToClientIdForPayment.put(mappingForPayment.getId(), paymentClientId);
            boolean mappingIsInstitutionLink = PaymentTimingConstants.isInstitutionLink(
                    mappingForPayment.getPaymentTiming());
            boolean clientIsInstitutionLink = ClientEngagementTypeConstants.isInstitutionLink(
                    engagementTypeByClientId.get(paymentClientId));
            if (mappingIsInstitutionLink || clientIsInstitutionLink) {
                institutionLinkClientIdsForPayment.add(paymentClientId);
            }
        }
        Map<Long, Map<String, Object>> initialConsultationPaymentByClientId =
                adminService.getInitialConsultationPaymentByClientId(
                        tenantId,
                        mappingIdToClientIdForPayment,
                        institutionLinkClientIdsForPayment);
        Map<Long, Long> institutionLinkMonthlyAmountByClientId =
                adminService.getInstitutionLinkMonthlyAmountByClientId(
                        tenantId, institutionLinkClientIdsForPayment);
        List<Long> mappingConsultantIds = mappings.stream()
                .map(m -> m.getConsultant() != null ? m.getConsultant().getId() : null)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, String> vehiclePlateByConsultantId = new HashMap<>();
        if (!mappingConsultantIds.isEmpty()) {
            try {
                consultantRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, mappingConsultantIds)
                        .forEach(c -> vehiclePlateByConsultantId.put(c.getId(), c.getVehiclePlate()));
            } catch (Exception e) {
                log.warn("⚠️ 매핑 목록 상담사 차량번호 배치 조회 실패: tenantId={}, error={}", tenantId, e.getMessage());
            }
        }

        List<Map<String, Object>> mappingData = mappings.stream().map(mapping -> {
            Map<String, Object> data = new java.util.HashMap<>();
            try {
                data.put("id", mapping.getId());

                // 표준화 2025-12-08: 개인정보 복호화
                if (mapping.getConsultant() != null) {
                    data.put("consultantId", mapping.getConsultant().getId());
                    String consultantName = mapping.getConsultant().getName();
                    if (consultantName != null && !consultantName.trim().isEmpty()) {
                        try {
                            consultantName = personalDataEncryptionUtil.safeDecrypt(consultantName);
                        } catch (Exception e) {
                            log.warn("🔓 상담사 이름 복호화 실패: mappingId={}, consultantId={}, error={}",
                                    mapping.getId(), mapping.getConsultant().getId(),
                                    e.getMessage());
                        }
                    }
                    data.put("consultantName", consultantName);
                    data.put("consultantVehiclePlate",
                            vehiclePlateByConsultantId.get(mapping.getConsultant().getId()));
                } else {
                    data.put("consultantId", null);
                    data.put("consultantName", "알 수 없음");
                    data.put("consultantVehiclePlate", null);
                }

                // 표준화 2025-12-08: 개인정보 복호화 (캐시 활용)
                if (mapping.getClient() != null) {
                    data.put("clientId", mapping.getClient().getId());
                    Map<String, String> decryptedClient =
                            userPersonalDataCacheService.getDecryptedUserData(mapping.getClient());
                    String clientName = decryptedClient != null ? decryptedClient.get("name")
                            : mapping.getClient().getName();
                    data.put("clientName", clientName != null ? clientName : "알 수 없음");
                    data.put("vehiclePlate", vehiclePlateByClientId.get(mapping.getClient().getId()));
                    data.put("clientEngagementType",
                            engagementTypeByClientId.get(mapping.getClient().getId()));
                } else {
                    data.put("clientId", null);
                    data.put("clientName", "알 수 없음");
                    data.put("vehiclePlate", null);
                }

                data.put("status",
                        mapping.getStatus() != null ? mapping.getStatus().toString() : "UNKNOWN");
                data.put("paymentStatus",
                        mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().toString()
                                : "UNKNOWN");
                data.put("totalSessions", mapping.getTotalSessions());
                data.put("remainingSessions", mapping.getRemainingSessions());
                data.put("usedSessions", mapping.getUsedSessions());
                data.put("packageName", mapping.getPackageName());
                MergedPackageDisplay mergedDisplay = mapping.getId() != null
                        ? mergedDisplayByIdForList.getOrDefault(
                                mapping.getId(), MergedPackageDisplay.plain(mapping.getPackageName()))
                        : MergedPackageDisplay.plain(mapping.getPackageName());
                data.put("displayPackageName", mergedDisplay.displayPackageName());
                data.put("mergedPackageNames", mergedDisplay.mergedPackageNames());
                data.put("packagePrice", mapping.getPackagePrice());
                data.put("paymentAmount", mapping.getPaymentAmount());
                data.put("paymentMethod", mapping.getPaymentMethod());
                data.put("paymentReference", PaymentReferenceVisibility.visibleFor(
                        SessionUtils.getRole(session), mapping.getPaymentReference()));
                data.put("paymentDate", mapping.getPaymentDate());
                data.put("adminApprovalDate", mapping.getAdminApprovalDate());
                data.put("approvedBy", mapping.getApprovedBy());
                data.put("assignedAt", mapping.getAssignedAt());
                data.put("createdAt", mapping.getCreatedAt());
                data.put("startDate", mapping.getStartDate());
                data.put("endDate", mapping.getEndDate());
                // 옵션 B: 사이드바 카드 액션 분기/드래그 허용 결정에 사용 (ADVANCE / SAME_DAY_CARD / INSTITUTION_LINK).
                data.put("paymentTiming", mapping.getPaymentTiming());
                data.put("usageType", mapping.getUsageType() != null ? mapping.getUsageType().name() : null);
                data.put("usagePeriodStart", mapping.getUsagePeriodStart());
                data.put("usagePeriodEnd", mapping.getUsagePeriodEnd());
                data.put("consultationWeekday", mapping.getConsultationWeekday());
                data.put("expiredSessions", mapping.getExpiredSessions());

                Long cid = (Long) data.get("consultantId");
                Long clid = (Long) data.get("clientId");
                boolean hasUpcomingConsultationSchedule = cid != null && clid != null
                        && consultantClientKeysWithOccupyingSchedules.contains(cid + "_" + clid);
                data.put("hasUpcomingConsultationSchedule", hasUpcomingConsultationSchedule);

                Long mappingId = mapping.getId();
                boolean hasConsultationScheduleByMappingId = mappingId != null
                        && mappingIdsWithConsultationSchedule.contains(mappingId);
                boolean hasConsultationScheduleByPair = cid != null && clid != null
                        && consultantClientKeysWithAnyOccupyingConsultation.contains(cid + "_" + clid);
                boolean hasConsultationSchedule =
                        hasConsultationScheduleByMappingId || hasConsultationScheduleByPair;
                data.put("hasConsultationSchedule", hasConsultationSchedule);
                boolean hasOpenOccupyingConsultationSchedule = mappingId != null
                        && mappingIdsWithOpenOccupyingConsultation.contains(mappingId);
                data.put("hasOpenOccupyingConsultationSchedule", hasOpenOccupyingConsultationSchedule);
                LocalDate nextConsultationDate = mappingId != null
                        ? nextConsultationDateByMappingId.get(mappingId)
                        : null;
                data.put("nextConsultationDate",
                        nextConsultationDate != null ? nextConsultationDate.toString() : null);
                data.put("consultationSchedules",
                        mappingId != null
                                ? consultationSchedulesByMappingId.getOrDefault(
                                        mappingId, java.util.Collections.emptyList())
                                : java.util.Collections.emptyList());
                Long clidForLifetime = mapping.getClient() != null ? mapping.getClient().getId() : null;
                data.put("clientCompletedConsultationCount",
                        clidForLifetime != null
                                ? completedConsultationCountByClientId.getOrDefault(clidForLifetime, 0L)
                                : 0L);
                java.util.List<java.util.Map<String, Object>> clientSchedules =
                        clidForLifetime != null
                                ? consultationSchedulesByClientId.getOrDefault(
                                        clidForLifetime, java.util.Collections.emptyList())
                                : java.util.Collections.emptyList();
                data.put("clientConsultationSchedules", clientSchedules);
                // Side Peek 월 청구 union — 카드 consultationSchedules(mapping) 와 분리.
                // IL 매핑 또는 IL 내담자: 내담자 점유 일정 전체(형제 IL·관련 SAME_DAY COMPLETED 포함).
                String paymentTimingRaw = mapping.getPaymentTiming();
                boolean mappingIsInstitutionLink = PaymentTimingConstants.isInstitutionLink(paymentTimingRaw);
                String clientEngagementRaw = clidForLifetime != null
                        ? engagementTypeByClientId.get(clidForLifetime)
                        : null;
                boolean clientIsInstitutionLink = ClientEngagementTypeConstants.isInstitutionLink(
                        clientEngagementRaw);
                data.put("institutionLinkConsultationSchedules",
                        (mappingIsInstitutionLink || clientIsInstitutionLink)
                                ? clientSchedules
                                : java.util.Collections.emptyList());
                // 초기상담 결제: 재무 FT SSOT (contract prepaid_amount 금지). 형제 IL에도 동일 내담자 FT.
                java.util.Map<String, Object> initialPayment = clidForLifetime != null
                        ? initialConsultationPaymentByClientId.get(clidForLifetime)
                        : null;
                data.put("initialConsultationPayment", initialPayment);
                data.put("hasInstitutionLinkInitialPayment", initialPayment != null);
                data.put("institutionLinkMonthlyAmount",
                        clidForLifetime != null
                                ? institutionLinkMonthlyAmountByClientId.get(clidForLifetime)
                                : null);
                data.put("clientReminderSms",
                        mappingId != null ? nextReminderSmsByMappingId.get(mappingId) : null);
            } catch (Exception e) {
                log.warn("매칭 ID {} 정보 추출 실패: {}", mapping.getId(), e.getMessage());
                data.put("id", mapping.getId());
                data.put("consultantId", null);
                data.put("consultantName", "오류");
                data.put("clientId", null);
                data.put("clientName", "오류");
                data.put("vehiclePlate", null);
                data.put("consultantVehiclePlate", null);
                data.put("status", "ERROR");
                data.put("paymentStatus", "ERROR");
                data.put("assignedAt", null);
                data.put("createdAt", mapping.getCreatedAt());
                data.put("hasUpcomingConsultationSchedule", false);
                data.put("hasConsultationSchedule", false);
                data.put("hasOpenOccupyingConsultationSchedule", false);
                data.put("nextConsultationDate", null);
                data.put("consultationSchedules", java.util.Collections.emptyList());
                data.put("clientCompletedConsultationCount", 0L);
                data.put("clientConsultationSchedules", java.util.Collections.emptyList());
                data.put("institutionLinkConsultationSchedules", java.util.Collections.emptyList());
                data.put("initialConsultationPayment", null);
                data.put("hasInstitutionLinkInitialPayment", false);
                data.put("institutionLinkMonthlyAmount", null);
                data.put("clientReminderSms", null);
            }
            return data;
        }).collect(java.util.stream.Collectors.toList());

        Map<String, Object> data = new HashMap<>();
        data.put("mappings", mappingData);
        data.put("count", totalMappingCount);
        data.put("page", appliedPageable.getPageNumber());
        data.put("size", appliedPageable.getPageSize());

        return success(data);
    }


    /**
     * 입금 대기 중인 매칭 목록 조회
     *
     * <p>응답 data 는 {@code { mappings, count }} 형태를 유지한다.
     * mappings 는 raw entity 가 아닌 {@link ConsultantClientMappingResponse} 목록이다.</p>
     *
     * @return ApiResponse with mappings DTO list and count
     */
    @GetMapping("/mappings/pending-payment")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getPendingPaymentMappings(HttpSession session,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        clientPathAccessGuard.requireTenantManagerForRead(session);
        log.info("🔍 입금 대기 중인 매칭 목록 조회 page={} size={}", page, size);
        UserRole viewerRole = SessionUtils.getRole(session);
        List<ConsultantClientMappingResponse> mappings = adminService.getPendingPaymentMappings();
        applyPaymentReferenceVisibility(mappings, viewerRole);
        return success(toPagedListData("mappings", mappings, page, size));
    }

    /**
     * 입금 확인된 매칭 목록 조회
     *
     * <p>응답 data 는 {@code { mappings, count }} 형태를 유지한다.
     * mappings 는 raw entity 가 아닌 {@link ConsultantClientMappingResponse} 목록이다.</p>
     *
     * @return ApiResponse with mappings DTO list and count
     */
    @GetMapping("/mappings/payment-confirmed")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getPaymentConfirmedMappings(
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        log.info("🔍 입금 확인된 매칭 목록 조회");
        UserRole viewerRole = SessionUtils.getRole(session);
        List<ConsultantClientMappingResponse> mappings = adminService.getPaymentConfirmedMappings();
        applyPaymentReferenceVisibility(mappings, viewerRole);

        Map<String, Object> data = new HashMap<>();
        data.put("mappings", mappings);
        data.put("count", mappings.size());

        return success(data);
    }

    /**
     * 입금 확인 대기 중인 매칭 목록 조회.
     *
     * <p>money-path SSOT: {@link ClientMappingListPayloadService} 보강 후
     * 환불·취소({@code effectivePaymentStatus}/order/pg) 행은 대기 목록에서 제외한다.
     * 어드민 UI용 {@code clientName}/{@code consultantName}/{@code hoursElapsed} 는 병합 유지.</p>
     */
    @GetMapping("/mappings/pending-deposit")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getPendingDepositMappings(
            HttpSession session,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        log.info("🔔 입금 확인 대기 매칭 조회 요청");

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        // STAFF == ADMIN 동등(1.0.5): 매핑 조회는 STAFF 도 허용
        if (!(currentUser.getRole().isAdmin() || currentUser.getRole().isStaff())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
        }

        List<ConsultantClientMapping> pendingMappings = adminService.getPendingDepositMappings();
        UserRole viewerRole = SessionUtils.getRole(session);
        List<Map<String, Object>> payloads =
                clientMappingListPayloadService.buildPayloads(pendingMappings, viewerRole);

        Map<Long, Map<String, Object>> adminExtrasById = buildPendingDepositAdminExtras(pendingMappings);

        List<Map<String, Object>> responseData = new ArrayList<>();
        for (Map<String, Object> payload : payloads) {
            if (ClientPaymentHistorySsotUtils.isRefundedOrCancelled(payload)) {
                continue;
            }
            Long mappingId = payloadMappingId(payload);
            Map<String, Object> extras =
                    mappingId != null ? adminExtrasById.get(mappingId) : null;
            if (extras != null) {
                payload.putAll(extras);
            }
            responseData.add(payload);
        }

        log.info("✅ 입금 확인 대기 매칭 조회 완료: {}개", responseData.size());
        return success("입금 확인 대기 매칭 조회 완료", toPagedListData("mappings", responseData, page, size));
    }

    /**
     * 입금 대기 목록용 어드민 표시 필드 (clientName·consultantName·hoursElapsed).
     *
     * @param pendingMappings 대기 매핑 엔티티
     * @return mappingId → 추가 필드
     */
    private Map<Long, Map<String, Object>> buildPendingDepositAdminExtras(
            List<ConsultantClientMapping> pendingMappings) {
        Map<Long, Map<String, Object>> extrasById = new HashMap<>();
        if (pendingMappings == null) {
            return extrasById;
        }
        for (ConsultantClientMapping mapping : pendingMappings) {
            if (mapping == null || mapping.getId() == null) {
                continue;
            }
            Map<String, Object> extras = new HashMap<>();
            if (mapping.getClient() != null) {
                Map<String, String> decryptedClient =
                        userPersonalDataCacheService.getDecryptedUserData(mapping.getClient());
                String clientName = decryptedClient != null ? decryptedClient.get("name")
                        : mapping.getClient().getName();
                extras.put("clientName", clientName != null ? clientName : "알 수 없음");
            } else {
                extras.put("clientName", "알 수 없음");
            }

            if (mapping.getConsultant() != null) {
                Map<String, String> decryptedConsultant =
                        userPersonalDataCacheService.getDecryptedUserData(mapping.getConsultant());
                String consultantName =
                        decryptedConsultant != null ? decryptedConsultant.get("name")
                                : mapping.getConsultant().getName();
                extras.put("consultantName",
                        consultantName != null ? consultantName : "알 수 없음");
            } else {
                extras.put("consultantName", "알 수 없음");
            }

            if (mapping.getPaymentDate() != null) {
                long hoursElapsed = java.time.Duration
                        .between(mapping.getPaymentDate(), java.time.LocalDateTime.now()).toHours();
                extras.put("hoursElapsed", hoursElapsed);
            } else {
                extras.put("hoursElapsed", 0L);
            }
            extrasById.put(mapping.getId(), extras);
        }
        return extrasById;
    }

    private static Long payloadMappingId(Map<String, Object> payload) {
        if (payload == null) {
            return null;
        }
        Object id = payload.get("id");
        if (id instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    /**
     * 활성 매칭 목록 조회 (승인 완료)
     */
    @GetMapping("/mappings/active")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getActiveMappings(HttpSession session) {
        clientPathAccessGuard.requireTenantManagerForRead(session);
        log.info("🔍 활성 매칭 목록 조회");
        List<ConsultantClientMapping> mappings = adminService.getActiveMappings();
        String activeTenantId = SessionUtils.getTenantId(session);
        Map<Long, MergedPackageDisplay> mergedDisplayByIdForActive =
                adminService.resolveMergedPackageDisplayMap(activeTenantId, mappings);

        List<Map<String, Object>> mappingData = mappings.stream().map(mapping -> {
            Map<String, Object> data = new java.util.HashMap<>();
            try {
                data.put("id", mapping.getId());

                // 표준화 2025-12-08: 개인정보 복호화 (캐시 활용)
                if (mapping.getConsultant() != null) {
                    data.put("consultantId", mapping.getConsultant().getId());

                    Map<String, String> decryptedConsultant = userPersonalDataCacheService
                            .getDecryptedUserData(mapping.getConsultant());
                    String consultantName =
                            decryptedConsultant != null ? decryptedConsultant.get("name")
                                    : mapping.getConsultant().getName();
                    String consultantEmail =
                            decryptedConsultant != null ? decryptedConsultant.get("email")
                                    : mapping.getConsultant().getEmail();
                    String consultantPhone =
                            decryptedConsultant != null ? decryptedConsultant.get("phone")
                                    : mapping.getConsultant().getPhone();

                    data.put("consultantName", consultantName != null ? consultantName : "알 수 없음");

                    Map<String, Object> consultantInfo = new java.util.HashMap<>();
                    consultantInfo.put("id", mapping.getConsultant().getId());
                    consultantInfo.put("name", consultantName);
                    consultantInfo.put("email", consultantEmail);
                    consultantInfo.put("phone", consultantPhone);
                    consultantInfo.put("role", mapping.getConsultant().getRole() != null
                            ? mapping.getConsultant().getRole().toString()
                            : com.coresolution.consultation.constant.UserRole.CONSULTANT.name());
                    data.put("consultant", consultantInfo);
                } else {
                    data.put("consultantId", null);
                    data.put("consultantName", "알 수 없음");
                    data.put("consultant", null);
                }

                // 표준화 2025-12-08: 개인정보 복호화 (캐시 활용)
                if (mapping.getClient() != null) {
                    data.put("clientId", mapping.getClient().getId());

                    Map<String, String> decryptedClient =
                            userPersonalDataCacheService.getDecryptedUserData(mapping.getClient());
                    String clientName = decryptedClient != null ? decryptedClient.get("name")
                            : mapping.getClient().getName();
                    String clientEmail = decryptedClient != null ? decryptedClient.get("email")
                            : mapping.getClient().getEmail();
                    String clientPhone = decryptedClient != null ? decryptedClient.get("phone")
                            : mapping.getClient().getPhone();

                    data.put("clientName", clientName != null ? clientName : "알 수 없음");

                    Map<String, Object> clientInfo = new java.util.HashMap<>();
                    clientInfo.put("id", mapping.getClient().getId());
                    clientInfo.put("name", clientName);
                    clientInfo.put("email", clientEmail);
                    clientInfo.put("phone", clientPhone);
                    clientInfo.put("role", mapping.getClient().getRole() != null
                            ? mapping.getClient().getRole().toString()
                            : com.coresolution.consultation.constant.UserRole.CLIENT.name());
                    data.put("client", clientInfo);
                } else {
                    data.put("clientId", null);
                    data.put("clientName", "알 수 없음");
                    data.put("client", null);
                }

                data.put("status",
                        mapping.getStatus() != null ? mapping.getStatus().toString() : "UNKNOWN");
                data.put("paymentStatus",
                        mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().toString()
                                : "UNKNOWN");
                data.put("totalSessions", mapping.getTotalSessions());
                data.put("remainingSessions", mapping.getRemainingSessions());
                data.put("usedSessions", mapping.getUsedSessions());
                data.put("packageName", mapping.getPackageName());
                MergedPackageDisplay mergedDisplay = mapping.getId() != null
                        ? mergedDisplayByIdForActive.getOrDefault(
                                mapping.getId(), MergedPackageDisplay.plain(mapping.getPackageName()))
                        : MergedPackageDisplay.plain(mapping.getPackageName());
                data.put("displayPackageName", mergedDisplay.displayPackageName());
                data.put("mergedPackageNames", mergedDisplay.mergedPackageNames());
                data.put("packagePrice", mapping.getPackagePrice());
                data.put("startDate", mapping.getStartDate());
                data.put("endDate", mapping.getEndDate());
                data.put("paymentDate", mapping.getPaymentDate());
                data.put("paymentMethod", mapping.getPaymentMethod());
                data.put("adminApprovalDate", mapping.getAdminApprovalDate());
                data.put("approvedBy", mapping.getApprovedBy());
                data.put("notes", mapping.getNotes());

                return data;
            } catch (Exception e) {
                log.warn("매칭 데이터 추출 중 오류 (ID: {}): {}", mapping.getId(), e.getMessage());
                Map<String, Object> errorData = new java.util.HashMap<>();
                errorData.put("id", mapping.getId());
                errorData.put("error", "데이터를 불러오지 못했습니다.");
                return errorData;
            }
        }).collect(java.util.stream.Collectors.toList());

        Map<String, Object> data = new HashMap<>();
        data.put("mappings", mappingData);
        data.put("count", mappingData.size());

        return success(data);
    }

    /**
     * 회기 소진된 매칭 목록 조회.
     *
     * <p>raw entity 대신 {@link ConsultantClientMappingResponse} 로 변환한다.
     * {@code username} 은 포함하지 않으며, STAFF 에게는 {@code paymentReference} 를 숨긴다.
     * page/size 생략 시 {@link AdminListPaging} 기본값으로 자른다(전체 dump 금지).</p>
     */
    @GetMapping("/mappings/sessions-exhausted")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSessionsExhaustedMappings(
            HttpSession session,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        clientPathAccessGuard.requireTenantManagerForRead(session);
        log.info("🔍 회기 소진된 매칭 목록 조회 page={} size={}", page, size);
        UserRole viewerRole = SessionUtils.getRole(session);
        List<ConsultantClientMappingResponse> mappings = adminService.getSessionsExhaustedMappings().stream()
                .map(mapping -> ConsultantClientMappingResponse.fromEntity(mapping, viewerRole))
                .collect(Collectors.toList());
        return success(toPagedListData("mappings", mappings, page, size));
    }

    /**
     * 개별 매칭 조회
     */
    @GetMapping("/mappings/{mappingId}")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> getMappingById(
            @PathVariable Long mappingId, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, mappingId);
        log.info("🔍 매칭 ID {} 조회", mappingId);
        ConsultantClientMappingResponse mapping = adminService.getMappingDetail(mappingId);
        if (mapping == null) {
            throw new EntityNotFoundException("매칭을 찾을 수 없습니다.");
        }
        mapping.setPaymentReference(PaymentReferenceVisibility.visibleFor(
                SessionUtils.getRole(session), mapping.getPaymentReference()));
        return success(mapping);
    }

    /**
     * 결제 확인 (미수금 상태)
     */
    @PostMapping("/mappings/{mappingId}/confirm-payment")
    public ResponseEntity<ApiResponse<Map<String, Object>>> confirmPayment(
            @PathVariable Long mappingId, @RequestBody Map<String, Object> request, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, mappingId);
        log.info("💰 매칭 ID {} 결제 확인 시작", mappingId);

        String paymentMethod = (String) request.get("paymentMethod");
        String paymentReference = (String) request.get("paymentReference");
        Long paymentAmount = request.get("paymentAmount") != null
                ? ((Number) request.get("paymentAmount")).longValue()
                : null;

        log.info("💰 요청 데이터 - paymentMethod: {}, paymentReference: {}, paymentAmount: {}",
                paymentMethod, paymentReference, paymentAmount);

        ConsultantClientMapping mapping = DeferredExternalCalls.run(() -> adminService.confirmPayment(mappingId,
                paymentMethod, paymentReference, paymentAmount));

        log.info("💰 매칭 ID {} 결제 확인 완료 (미수금 상태)", mappingId);

        Map<String, Object> mappingData = new HashMap<>();
        mappingData.put("id", mapping.getId());
        mappingData.put("status",
                mapping.getStatus() != null ? mapping.getStatus().toString() : "UNKNOWN");
        mappingData.put("paymentStatus",
                mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().toString()
                        : "UNKNOWN");
        mappingData.put("paymentMethod", mapping.getPaymentMethod());
        mappingData.put("paymentReference", PaymentReferenceVisibility.visibleFor(
                SessionUtils.getRole(session), mapping.getPaymentReference()));
        mappingData.put("paymentAmount", mapping.getPaymentAmount());
        mappingData.put("paymentDate", mapping.getPaymentDate());
        mappingData.put("totalSessions", mapping.getTotalSessions());
        mappingData.put("remainingSessions", mapping.getRemainingSessions());
        mappingData.put("packageName", mapping.getPackageName());
        mappingData.put("packagePrice", mapping.getPackagePrice());

        // 표준화 2025-12-08: 개인정보 복호화 (캐시 활용)
        if (mapping.getConsultant() != null) {
            Map<String, Object> consultantData = new HashMap<>();
            consultantData.put("id", mapping.getConsultant().getId());
            Map<String, String> decryptedConsultant =
                    userPersonalDataCacheService.getDecryptedUserData(mapping.getConsultant());
            consultantData.put("name", decryptedConsultant != null ? decryptedConsultant.get("name")
                    : mapping.getConsultant().getName());
            consultantData.put("email",
                    decryptedConsultant != null ? decryptedConsultant.get("email")
                            : mapping.getConsultant().getEmail());
            mappingData.put("consultant", consultantData);
        }

        if (mapping.getClient() != null) {
            Map<String, Object> clientData = new HashMap<>();
            clientData.put("id", mapping.getClient().getId());
            Map<String, String> decryptedClient =
                    userPersonalDataCacheService.getDecryptedUserData(mapping.getClient());
            clientData.put("name", decryptedClient != null ? decryptedClient.get("name")
                    : mapping.getClient().getName());
            clientData.put("email", decryptedClient != null ? decryptedClient.get("email")
                    : mapping.getClient().getEmail());
            mappingData.put("client", clientData);
        }

        return success("입금이 확인되었습니다. 이제 관리자 승인을 기다려주세요.", mappingData);
    }

    /**
     * 관리자 승인
     */
    @PostMapping("/mappings/{mappingId}/approve")
    public ResponseEntity<ApiResponse<Map<String, Object>>> approveMapping(
            @PathVariable Long mappingId, @RequestBody Map<String, Object> request,
            HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, mappingId);
        log.info("✅ 매칭 ID {} 관리자 승인", mappingId);

        String adminName = (String) request.get("adminName");

        ConsultantClientMapping mapping = DeferredExternalCalls.run(
                () -> adminService.approveMapping(mappingId, adminName));

        log.info("✅ 매칭 ID {} 관리자 승인 완료", mappingId);

        // 트랜잭션이 커밋된 후 별도의 트랜잭션에서 통계 업데이트
        // LazyInitializationException 방지를 위해 트랜잭션 내에서 필요한 ID를 미리 추출
        Long consultantId = null;
        Long clientId = null;

        try {
            // 트랜잭션이 끝나기 전에 필요한 데이터를 미리 조회
            ConsultantClientMapping mappingWithRelations = adminService.getMappingById(mappingId);
            if (mappingWithRelations != null) {
                if (mappingWithRelations.getConsultant() != null) {
                    consultantId = mappingWithRelations.getConsultant().getId();
                }
                if (mappingWithRelations.getClient() != null) {
                    clientId = mappingWithRelations.getClient().getId();
                }
            }
        } catch (Exception e) {
            log.warn("⚠️ 매핑 정보 재조회 실패 (통계 업데이트는 건너뜀): {}", e.getMessage());
        }

        try {
            // TenantContextHolder 설정 (RealTimeStatisticsService.getRequiredTenantId() 방지)
            String tenantId = SessionUtils.getTenantId(session);
            if (tenantId != null) {
                com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
            }
            // 통계 업데이트 (독립적인 트랜잭션)
            if (consultantId != null && clientId != null) {
                realTimeStatisticsService.updateStatisticsOnMappingChange(consultantId, clientId,
                        null // 브랜치 코드 사용 금지
                );
                log.info("✅ 관리자 승인 후 실시간 통계 업데이트 완료: mappingId={}", mappingId);
            }
        } catch (Exception e) {
            log.error("❌ 관리자 승인 후 실시간 통계 업데이트 실패 (승인은 이미 완료됨): {}", e.getMessage(), e);
        }

        Map<String, Object> mappingData = new HashMap<>();
        mappingData.put("id", mapping.getId());
        mappingData.put("status",
                mapping.getStatus() != null ? mapping.getStatus().toString() : "UNKNOWN");
        mappingData.put("paymentStatus",
                mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().toString()
                        : "UNKNOWN");
        mappingData.put("packageName", mapping.getPackageName());
        mappingData.put("packagePrice", mapping.getPackagePrice());
        mappingData.put("paymentAmount", mapping.getPaymentAmount());
        mappingData.put("paymentMethod", mapping.getPaymentMethod());
        mappingData.put("paymentReference", PaymentReferenceVisibility.visibleFor(
                SessionUtils.getRole(session), mapping.getPaymentReference()));
        mappingData.put("paymentDate", mapping.getPaymentDate());
        mappingData.put("adminApprovalDate", mapping.getAdminApprovalDate());
        mappingData.put("approvedBy", mapping.getApprovedBy());
        mappingData.put("totalSessions", mapping.getTotalSessions());
        mappingData.put("remainingSessions", mapping.getRemainingSessions());
        mappingData.put("usedSessions", mapping.getUsedSessions());

        // LazyInitializationException 방지를 위해 트랜잭션 내에서 조회한 데이터 사용
        try {
            ConsultantClientMapping mappingWithRelations = adminService.getMappingById(mappingId);
            if (mappingWithRelations != null) {
                // 표준화 2025-12-08: 개인정보 복호화 (캐시 활용)
                if (mappingWithRelations.getConsultant() != null) {
                    Map<String, Object> consultantData = new HashMap<>();
                    consultantData.put("id", mappingWithRelations.getConsultant().getId());
                    Map<String, String> decryptedConsultant = userPersonalDataCacheService
                            .getDecryptedUserData(mappingWithRelations.getConsultant());
                    consultantData.put("name",
                            decryptedConsultant != null ? decryptedConsultant.get("name")
                                    : mappingWithRelations.getConsultant().getName());
                    consultantData.put("email",
                            decryptedConsultant != null ? decryptedConsultant.get("email")
                                    : mappingWithRelations.getConsultant().getEmail());
                    mappingData.put("consultant", consultantData);
                }

                if (mappingWithRelations.getClient() != null) {
                    Map<String, Object> clientData = new HashMap<>();
                    clientData.put("id", mappingWithRelations.getClient().getId());
                    Map<String, String> decryptedClient = userPersonalDataCacheService
                            .getDecryptedUserData(mappingWithRelations.getClient());
                    clientData.put("name", decryptedClient != null ? decryptedClient.get("name")
                            : mappingWithRelations.getClient().getName());
                    clientData.put("email", decryptedClient != null ? decryptedClient.get("email")
                            : mappingWithRelations.getClient().getEmail());
                    mappingData.put("client", clientData);
                }
            }
        } catch (Exception e) {
            log.warn("⚠️ 매핑 관계 데이터 조회 실패 (기본 데이터만 반환): {}", e.getMessage());
        }

        return success("매칭이 승인되었습니다. 이제 스케줄을 작성할 수 있습니다.", mappingData);
    }

    /**
     * 관리자 거부
     */
    @PostMapping("/mappings/{mappingId}/reject")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> rejectMapping(
            @PathVariable Long mappingId, @RequestBody Map<String, Object> request, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingAdminAccess(session, mappingId);
        log.info("❌ 매칭 ID {} 관리자 거부", mappingId);

        String reason = (String) request.get("reason");

        ConsultantClientMappingResponse mapping = adminService.rejectMapping(mappingId, reason);

        return success("매칭이 거부되었습니다.", mapping);
    }

    /**
     * 회기 사용 처리
     */
    @PostMapping("/mappings/{mappingId}/use-session")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> useSession(
            @PathVariable Long mappingId, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingAdminAccess(session, mappingId);
        log.info("📅 매칭 ID {} 회기 사용 처리", mappingId);

        ConsultantClientMappingResponse mapping = adminService.useSession(mappingId);

        return success("회기가 사용되었습니다.", mapping);
    }

    /**
     * 회기 추가 (연장)
     */
    @PostMapping("/mappings/{mappingId}/extend-sessions")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> extendSessions(
            @PathVariable Long mappingId, @RequestBody Map<String, Object> request, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingAdminAccess(session, mappingId);
        log.info("🔄 매칭 ID {} 회기 추가 (연장)", mappingId);

        Integer additionalSessions = (Integer) request.get("additionalSessions");
        String packageName = (String) request.get("packageName");
        Long packagePrice = Long.valueOf(request.get("packagePrice").toString());

        ConsultantClientMappingResponse mapping = adminService.extendSessions(mappingId, additionalSessions,
                packageName, packagePrice);

        return success("회기가 추가되었습니다.", mapping);
    }

    /**
     * 상담사 등록
     */
    @PostMapping("/consultants")
    public ResponseEntity<ApiResponse<User>> registerConsultant(
            @RequestBody @Validated({Default.class, OnAdminConsultantRegister.class}) ConsultantRegistrationRequest request,
            HttpSession session) {
        log.info("🔧 상담사 등록: {}", request.getUserId());

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "CONSULTANT_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("🔧 현재 사용자 정보: userId={}, tenantId={}", currentUser.getId(), tenantId);

        // TenantContextHolder에 tenantId 설정 (서비스에서 getTenantIdOrNull() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        /*
         * 주석 처리됨 - 지점코드 검증 로직 if (request.getBranchCode() == null ||
         * request.getBranchCode().trim().isEmpty()) { log.error("❌ 지점코드가 없습니다. 상담사 등록을 거부합니다.");
         * throw new IllegalArgumentException("지점코드는 필수입니다. 관리자에게 문의하세요."); }
         */

        User consultant = adminService.registerConsultant(request);
        return created("상담사가 성공적으로 등록되었습니다", consultant);
    }

    /**
     * 내담자 등록 (관리자, 스태프만 가능).
     * 이메일과 휴대폰 중 최소 하나는 필수이며, 전화만인 경우 서비스에서 합성 이메일을 부여해 저장합니다.
     */
    @PostMapping("/clients")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Client>> registerClient(
            @RequestBody @Validated({Default.class, OnAdminClientRegister.class}) ClientRegistrationRequest request,
            HttpSession session) {
        log.info("🔧 내담자 등록");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "CLIENT_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("🔧 세션 사용자 확인: tenantId={}", tenantId);

        // TenantContextHolder에 tenantId 설정 (서비스에서 getTenantIdOrNull() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        /*
         * 주석 처리됨 - 지점코드 검증 로직 if (request.getBranchCode() == null ||
         * request.getBranchCode().trim().isEmpty()) { log.error("❌ 지점코드가 없습니다. 등록을 거부합니다."); throw
         * new IllegalArgumentException("지점코드는 필수입니다. 관리자에게 문의하세요."); }
         */

        Client client = adminService.registerClient(request);
        log.info("✅ 내담자 등록 완료: id={}, branchCode={}", client.getId(), request.getBranchCode());

        return created("내담자가 성공적으로 등록되었습니다", client);
    }

    /**
     * 스태프(사무원) 등록 - 신규 사용자 생성 후 role=STAFF 부여 (관리자 전용)
     */
    @PostMapping("/staff")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<User>> registerStaff(
            @RequestBody StaffRegistrationRequest request, HttpSession session) {
        log.info("🔧 스태프 등록: {}", EmailLogMasking.maskForLog(request.getEmail()));

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "USER_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalArgumentException("테넌트 정보가 없습니다. 관리자에게 문의하세요.");
        }

        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        User staff = adminService.registerStaff(request);
        return created("스태프가 성공적으로 등록되었습니다", staff);
    }

    /**
     * 스태프(STAFF) / 관리자(ADMIN) 강제 종료 — DELETED_BY_ADMIN 7일 보존 윈도우 진입.
     *
     * <p>USER_LIFECYCLE_TERMINATION_POLICY §0.1 Q5. 안전 가드:
     * 자기 자신 삭제 불가 + 테넌트 마지막 활성 ADMIN 삭제 불가.</p>
     */
    @DeleteMapping("/staff/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteStaff(
            @PathVariable Long id,
            @RequestParam(name = "reason", required = false) String reason,
            HttpSession session) {
        log.info("🔧 스태프 강제 종료: ID={}, reason={}", id, reason);
        User currentAdmin = SessionUtils.getCurrentUser(session);
        if (currentAdmin == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }
        Long adminUserId = currentAdmin.getId();
        String adminRole = currentAdmin.getRole() != null
                ? currentAdmin.getRole().name() : UserRole.ADMIN.name();
        adminService.deleteStaff(id, adminUserId, adminRole, reason);
        return deleted("스태프가 성공적으로 삭제되었습니다 (7일 내 되돌리기 가능)");
    }

    /**
     * 이메일 중복 확인 (내담자/상담사 등록용)
     * GET /api/v1/admin/duplicate-check/email?email={email}
     */
    @GetMapping("/duplicate-check/email")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkEmailDuplicate(
            @RequestParam String email,
            HttpSession session) {
        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);
        log.info("🔍 이메일 중복 확인 요청: email={}", EmailLogMasking.maskForLog(email));

        String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        if (tenantId == null) {
            tenantId = currentUser.getTenantId();
        }
        
        if (tenantId == null) {
            log.warn("⚠️ 테넌트 ID를 찾을 수 없습니다.");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("테넌트 정보를 찾을 수 없습니다."));
        }
        
        // 테넌트별 이메일 중복 확인
        boolean isDuplicate = userRepository.existsByTenantIdAndEmail(tenantId, email);
        
        Map<String, Object> result = new HashMap<>();
        result.put("email", email);
        result.put("isDuplicate", isDuplicate);
        result.put("available", !isDuplicate);
        result.put("message", isDuplicate ? "이미 사용 중인 이메일입니다." : "사용 가능한 이메일입니다.");
        
        log.info("✅ 이메일 중복 확인 완료: email={}, isDuplicate={}, tenantId={}", EmailLogMasking.maskForLog(email), isDuplicate, tenantId);
        
        return success(result);
    }

    /**
     * 휴대폰 중복 확인 (스태프·내담자·상담사 등록/수정용)
     * GET /api/v1/admin/duplicate-check/phone?phone={phone}&excludeUserId={optional}
     */
    @GetMapping("/duplicate-check/phone")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkPhoneDuplicate(
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) Long excludeUserId,
            HttpSession session) {
        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);
        log.info("🔍 휴대폰 중복 확인 요청");

        String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        if (tenantId == null) {
            tenantId = currentUser.getTenantId();
        }

        if (tenantId == null || tenantId.isEmpty()) {
            log.warn("⚠️ 테넌트 ID를 찾을 수 없습니다.");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("테넌트 정보를 찾을 수 없습니다."));
        }

        String normalized = LoginIdentifierUtils.normalizeKoreanMobileDigits(phone != null ? phone : "");
        Map<String, Object> result = new HashMap<>();
        result.put("phone", normalized);

        if (!StringUtils.hasText(normalized) || !LoginIdentifierUtils.isValidKoreanMobileDigits(normalized)) {
            result.put("isDuplicate", false);
            result.put("available", false);
            result.put("message", AdminServiceUserFacingMessages.MSG_DUPLICATE_CHECK_PHONE_INVALID);
            return success(result);
        }

        String previousTenant = com.coresolution.core.context.TenantContextHolder.getTenantId();
        try {
            com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
            boolean isDuplicate = userService.isDuplicateExcludingId(excludeUserId, "phone", normalized);
            result.put("isDuplicate", isDuplicate);
            result.put("available", !isDuplicate);
            result.put("message", isDuplicate
                    ? AdminServiceUserFacingMessages.MSG_DUPLICATE_CHECK_PHONE_IN_USE
                    : AdminServiceUserFacingMessages.MSG_DUPLICATE_CHECK_PHONE_AVAILABLE);
            log.info("✅ 휴대폰 중복 확인 완료: isDuplicate={}, tenantId={}", isDuplicate, tenantId);
            return success(result);
        } finally {
            if (previousTenant != null) {
                com.coresolution.core.context.TenantContextHolder.setTenantId(previousTenant);
            } else {
                com.coresolution.core.context.TenantContextHolder.clear();
            }
        }
    }

    /**
     * 매칭 생성
     */
    @PostMapping("/mappings")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> createMapping(
            @RequestBody @Valid ConsultantClientMappingCreateRequest request, HttpSession session) {
        log.info("🔧 매칭 생성 시작: 상담사={}, 내담자={}", request.getConsultantId(), request.getClientId());

        User currentUser = SessionUtils.getCurrentUser(session);
        log.info("🔧 SessionUtils.getCurrentUser() 결과 존재={}", currentUser != null);

        if (currentUser == null) {
            log.warn("❌ 세션이 없습니다. 로그인이 필요합니다. 세션ID: ***");
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        String currentBranchCode = currentUser.getBranchCode();
        log.info("🔧 현재 사용자 지점코드: {}", currentBranchCode);

        ConsultantClientMapping mapping =
                DeferredExternalCalls.run(() -> adminService.createMappingFromAdmin(request));

        log.info("🔧 생성된 매칭 지점코드: {}", mapping.getBranchCode());

        ConsultantClientMappingResponse response =
                ConsultantClientMappingResponse.fromEntity(mapping, SessionUtils.getRole(session));

        return created("매칭이 성공적으로 생성되었습니다", response);
    }

    /**
     * 옵션 B (예약 우선 매칭) — 당일 카드 결제 단일 진입점.
     * <p>
     * 합의서: {@code docs/project-management/2026-05-28/OPTION_B_RESERVATION_FIRST_PLAN.md}.
     * PENDING_PAYMENT 상태 매핑 1건에 대해 결제 정보를 입력받아
     * confirmPayment + confirmDeposit + approveMapping을 단일 트랜잭션으로 연속 호출하여
     * 매핑을 ACTIVE(또는 단회기 소진 시 SESSIONS_EXHAUSTED)로 전이시킨다.
     *
     * @param mappingId 대상 매핑 ID
     * @param request 결제 정보 (paymentMethod, paymentReference, paymentAmount, sameDaySessionScheduleId)
     * @param session HTTP 세션 (MAPPING_MANAGE 권한 + tenantId 검증)
     * @return 최종 매핑 상태가 반영된 응답 DTO
     */
    @PostMapping("/mappings/{mappingId}/checkout-same-day")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> checkoutSameDay(
            @PathVariable Long mappingId,
            @RequestBody @Valid CheckoutSameDayRequest request,
            @RequestHeader(value = "X-Request-Id", required = false) String requestIdHeader,
            HttpSession session) {
        // 옵션 B v2.0 합의서 §4·§6 Q11 (2026-05-28): X-Request-Id 헤더 누락 시 UUID 자동 생성.
        //   서버 측에서 멱등성 키를 보장하므로 클라이언트 누락 시에도 단일 요청은 reservation 으로 보호된다.
        String resolvedRequestId = (requestIdHeader != null && !requestIdHeader.isBlank())
                ? requestIdHeader.trim()
                : java.util.UUID.randomUUID().toString();
        log.info("💳 옵션 B 당일 카드 결제 요청: mappingId={}, requestId={}, headerProvided={}",
                mappingId, resolvedRequestId, (requestIdHeader != null && !requestIdHeader.isBlank()));

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        ConsultantClientMapping mapping = adminService.checkoutSameDayCard(
                mappingId,
                request.getPaymentMethod(),
                request.getPaymentReference(),
                request.getPaymentAmount(),
                request.getSameDaySessionScheduleId(),
                resolvedRequestId);

        ConsultantClientMappingResponse response =
                ConsultantClientMappingResponse.fromEntity(mapping, SessionUtils.getRole(session));
        return success("옵션 B 당일 결제가 완료되었습니다.", response);
    }

    /**
     * PENDING_PAYMENT 매칭 원샷 결제 확인 + 활성화.
     * <p>
     * ADVANCE/일반 결제 타이밍용. confirmPayment + confirmDeposit + approveMapping을
     * 단일 트랜잭션으로 연속 호출한다. 권한·멱등성 가드는 checkout-same-day 와 동일하다.
     *
     * @param mappingId 대상 매핑 ID
     * @param request 결제 정보 (paymentMethod, paymentReference, paymentAmount)
     * @param requestIdHeader X-Request-Id (누락 시 UUID 자동 생성)
     * @param session HTTP 세션 (MAPPING_MANAGE)
     * @return 최종 매핑 응답
     * @since 2026-09-07
     */
    @PostMapping("/mappings/{mappingId}/confirm-and-activate")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> confirmAndActivate(
            @PathVariable Long mappingId,
            @RequestBody @Valid CheckoutSameDayRequest request,
            @RequestHeader(value = "X-Request-Id", required = false) String requestIdHeader,
            HttpSession session) {
        String resolvedRequestId = (requestIdHeader != null && !requestIdHeader.isBlank())
                ? requestIdHeader.trim()
                : java.util.UUID.randomUUID().toString();
        log.info("💳 원샷 결제+활성화 요청: mappingId={}, requestId={}, headerProvided={}",
                mappingId, resolvedRequestId, (requestIdHeader != null && !requestIdHeader.isBlank()));

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        ConsultantClientMapping mapping = adminService.confirmAndActivate(
                mappingId,
                request.getPaymentMethod(),
                request.getPaymentReference(),
                request.getPaymentAmount(),
                resolvedRequestId);

        ConsultantClientMappingResponse response =
                ConsultantClientMappingResponse.fromEntity(mapping, SessionUtils.getRole(session));
        return success("결제 확인 후 매칭이 활성화되었습니다.", response);
    }

    /**
     * 상담사 정보 수정
     */
    @PutMapping("/consultants/{id}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateConsultant(@PathVariable Long id,
            @RequestBody @Valid ConsultantRegistrationRequest request, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "consultantId", id);
        log.info("🔧 상담사 정보 수정: ID={}", id);

        if (request == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("요청 본문이 없습니다."));
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser != null) {
            String reqBranch = request.getBranchCode();
            if (currentUser.getBranchCode() != null && !currentUser.getBranchCode().trim().isEmpty()
                    && (reqBranch == null || reqBranch.trim().isEmpty())) {
                request.setBranchCode(currentUser.getBranchCode());
            }
        }

        User consultant = adminService.updateConsultant(id, request);
        // LazyInitializationException 방지: User 엔티티 대신 id만 반환 (LAZY 연관 미직렬화)
        Map<String, Object> data = new HashMap<>();
        data.put("id", consultant.getId());
        return updated("상담사 정보가 성공적으로 수정되었습니다", data);
    }

    /**
     * 상담사 등급 업데이트
     */
    @PutMapping("/consultants/{id}/grade")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateConsultantGrade(
            @PathVariable Long id, @RequestBody Map<String, Object> request, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserAdminAccess(session, "consultantId", id);
        Object gradeObj = request != null ? request.get("grade") : null;
        String grade = gradeObj != null ? gradeObj.toString().trim() : null;
        if (grade == null || grade.isEmpty()) {
            log.warn("🔧 상담사 등급 업데이트: grade 누락 또는 빈 값, ID={}", id);
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("등급(grade)을 선택해 주세요."));
        }
        log.info("🔧 상담사 등급 업데이트: ID={}, 등급={}", id, grade);

        User consultant = adminService.updateConsultantGrade(id, grade);

        Map<String, Object> data = new HashMap<>();
        data.put("id", consultant.getId());
        data.put("name", consultant.getName());
        data.put("grade", consultant.getGrade());

        return updated("상담사 등급이 성공적으로 업데이트되었습니다", data);
    }

    /**
     * 내담자 정보 수정 (관리자, 스태프만 가능)
     * LazyInitializationException 방지: Client 엔티티 대신 Map(id) 반환 (상담사 updateConsultant와 동일)
     */
    @PutMapping("/clients/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateClient(@PathVariable Long id,
            @RequestBody @Valid ClientRegistrationRequest request, HttpSession session) {
        log.info("🔧 내담자 정보 수정: ID={}", id);

        if (request == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("요청 본문이 없습니다."));
        }

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser != null) {
            if (currentUser.getBranchCode() != null && !currentUser.getBranchCode().trim().isEmpty()
                    && (request.getBranchCode() == null
                            || request.getBranchCode().trim().isEmpty())) {
                request.setBranchCode(currentUser.getBranchCode());
            }
        }

        Client client = adminService.updateClient(id, request);
        Map<String, Object> data = new HashMap<>();
        data.put("id", client.getId());
        return updated("내담자 정보가 성공적으로 수정되었습니다", data);
    }

    /**
     * 매칭 정보 수정
     *
     * <p>역할 기반 어노테이션 가드로 통일 (2026-05-22).
     * 기존 MAPPING_MANAGE 동적 권한 체크는 STAFF 시드 권한에 누락되어 항상 403 을 발생시켰음.
     * 본 메서드는 ADMIN/STAFF 가 매칭을 수정할 수 있어야 한다는 요구에 맞춰
     * {@code @PreAuthorize} 만으로 인가를 처리한다. 다른 MAPPING_MANAGE 가드 메서드는
     * 별도 PR 에서 일괄 정리한다 (잔여 위험 참조).</p>
     */
    @PutMapping("/mappings/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> updateMapping(@PathVariable Long id,
            @RequestBody ConsultantClientMappingCreateRequest request, HttpSession session) {
        log.info("🔧 매칭 정보 수정: ID={}", id);

        User currentUser = SessionUtils.getCurrentUser(session);
        String updatedBy = currentUser != null ? currentUser.getName() : "System";

        ConsultantClientMappingResponse response = mappingUpdateService.update(id, request, updatedBy);
        return updated("매칭 정보가 성공적으로 수정되었습니다", response);
    }

    /**
     * 가계약(PENDING_PAYMENT) 전용 패키지·가격 수정 — 동일 매핑 write SSOT.
     *
     * <p>일반 {@code PUT /mappings/{id}} 는 remaining=total-used·ERP UpdateMappingInfo 를 타므로
     * PENDING 에 재사용하지 않는다. 본 엔드포인트는 패키지 필드만 갱신하며 스케줄/ERP/FT 를 건드리지 않는다.
     * 연결된 스케줄 start_time 과거 여부와 무관(ScheduleSlotGuard 미호출).</p>
     */
    @PostMapping("/mappings/{id}/pending-package")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<ConsultantClientMappingResponse>> updatePendingPaymentPackage(
            @PathVariable Long id,
            @Valid @RequestBody PendingPaymentPackageUpdateRequest request,
            HttpSession session) {
        log.info("가계약 패키지 변경: ID={}", id);

        User currentUser = SessionUtils.getCurrentUser(session);
        String updatedBy = currentUser != null ? currentUser.getName() : "System";

        ConsultantClientMappingResponse mapping = adminService.updatePendingPaymentPackage(id, request, updatedBy);
        return updated(AdminServiceUserFacingMessages.MSG_PENDING_PACKAGE_UPDATED, mapping);
    }

    /**
     * 상담사 강제 종료 — DELETED_BY_ADMIN 7일 보존 윈도우 진입.
     *
     * <p>USER_LIFECYCLE_TERMINATION_POLICY §0.1 Q5. 사유(reason)는 audit_logs 적재 위해 필수.
     * 본 컨트롤러는 세션에서 어드민 사용자 정보를 추출하여 service 로 위임한다.</p>
     */
    @DeleteMapping("/consultants/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteConsultant(
            @PathVariable Long id,
            @RequestParam(name = "reason", required = false) String reason,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "consultantId", id);
        log.info("🔧 상담사 강제 종료: ID={}, reason={}", id, reason);
        User currentAdmin = SessionUtils.getCurrentUser(session);
        Long adminUserId = currentAdmin != null ? currentAdmin.getId()
                : SessionUtils.getCurrentUserId();
        String adminRole = currentAdmin != null && currentAdmin.getRole() != null
                ? currentAdmin.getRole().name() : UserRole.ADMIN.name();
        adminService.deleteConsultant(id, adminUserId, adminRole, reason);
        return deleted("상담사가 성공적으로 강제 종료되었습니다 (7일 내 되돌리기 가능)");
    }

    /**
     * 상담사 삭제 (다른 상담사로 이전 포함)
     */
    @PostMapping("/consultants/{id}/delete-with-transfer")
    public ResponseEntity<ApiResponse<Void>> deleteConsultantWithTransfer(@PathVariable Long id,
            @RequestBody Map<String, Object> request, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserAdminAccess(session, "consultantId", id);
        Long transferToConsultantId =
                Long.valueOf(request.get("transferToConsultantId").toString());
        String reason = (String) request.get("reason");

        log.info("🔄 상담사 이전 삭제: ID={}, 이전 대상={}, 사유={}", id, transferToConsultantId, reason);
        resourceOwnerAccessGuard.requireTenantUserAdminAccess(session, "transferToConsultantId", transferToConsultantId);
        adminService.deleteConsultantWithTransfer(id, transferToConsultantId, reason);

        return deleted("상담사가 성공적으로 이전 처리되어 삭제되었습니다");
    }

    /**
     * 상담사 삭제 가능 여부 확인
     */
    @GetMapping("/consultants/{id}/deletion-status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkConsultantDeletionStatus(
            @PathVariable Long id, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantConsultantManagerAccess(session, id);
        log.info("🔍 상담사 삭제 가능 여부 확인: ID={}", id);
        Map<String, Object> status = adminService.checkConsultantDeletionStatus(id);

        return success(status);
    }

    /**
     * 내담자 강제 종료 — DELETED_BY_ADMIN 7일 보존 윈도우 진입 (관리자, 스태프만 가능).
     *
     * <p>USER_LIFECYCLE_TERMINATION_POLICY §0.1 Q5. 사유(reason)는 audit_logs 적재 위해 필수.
     * 본 컨트롤러는 세션에서 어드민 사용자 정보를 추출하여 service 로 위임한다.</p>
     */
    @DeleteMapping("/clients/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Void>> deleteClient(
            @PathVariable Long id,
            @RequestParam(name = "reason", required = false) String reason,
            HttpSession session) {
        log.info("🔧 내담자 강제 종료: ID={}, reason={}", id, reason);
        User currentAdmin = SessionUtils.getCurrentUser(session);
        Long adminUserId = currentAdmin != null ? currentAdmin.getId()
                : SessionUtils.getCurrentUserId();
        String adminRole = currentAdmin != null && currentAdmin.getRole() != null
                ? currentAdmin.getRole().name() : UserRole.ADMIN.name();
        adminService.deleteClient(id, adminUserId, adminRole, reason);
        return deleted("내담자가 성공적으로 강제 종료되었습니다 (7일 내 되돌리기 가능)");
    }

    /**
     * 내담자 삭제 가능 여부 확인 (관리자, 스태프만 가능)
     */
    @GetMapping("/clients/{id}/deletion-status")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkClientDeletionStatus(
            @PathVariable Long id, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "clientId", id);
        log.info("🔍 내담자 삭제 가능 여부 확인: ID={}", id);
        Map<String, Object> status = adminService.checkClientDeletionStatus(id);

        return success(status);
    }

    /**
     * 매칭 삭제 (비활성화)
     */
    @DeleteMapping("/mappings/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteMapping(@PathVariable Long id,
            HttpSession session) {
        log.info("🔧 매칭 삭제: ID={}", id);

        User currentUser = SessionUtils.getCurrentUser(session);
        log.info("📋 현재 사용자: {}, Role: {}", currentUser != null ? EmailLogMasking.maskForLog(currentUser.getEmail()) : "null",
                currentUser != null ? currentUser.getRole() : "null");

        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_DELETE", dynamicPermissionService);
        if (permissionResponse != null) {
            log.error("❌ 권한 체크 실패: status={}", permissionResponse.getStatusCode());
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }
        log.info("✅ 권한 체크 통과");

        adminService.deleteMapping(id);
        return deleted("매칭이 성공적으로 삭제되었습니다");
    }

    /**
     * 매칭 강제 종료 (전체 환불 처리)
     */
    @PostMapping("/mappings/{id}/terminate")
    public ResponseEntity<ApiResponse<Void>> terminateMapping(@PathVariable Long id,
            @RequestBody Map<String, Object> requestBody, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingAdminAccess(session, id);
        log.info("🔧 매칭 강제 종료: ID={}", id);
        String reason = (String) requestBody.get("reason");
        DeferredExternalCalls.run(() -> mappingTerminationService.terminate(id, reason));
        return success("매칭이 성공적으로 종료되었습니다");
    }

    /**
     * 매칭 상태-only 종료 (환불·회기·결제·ERP 변경 없음).
     *
     * <p>전액 환불 {@code POST .../terminate} 와 분리. ADMIN + 동일 테넌트만.
     * 이미 TERMINATED/CANCELLED면 멱등 성공.</p>
     */
    @PostMapping("/mappings/{id}/status-close")
    public ResponseEntity<ApiResponse<MappingStatusCloseResponse>> closeMappingStatusOnly(
            @PathVariable Long id,
            @Valid @RequestBody MappingStatusCloseRequest request,
            HttpSession session) {
        User actor = resourceOwnerAccessGuard.requireMappingAdminActor(session, id);
        String reason = request != null ? request.getReason() : null;
        if (!StringUtils.hasText(reason)) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_STATUS_CLOSE_REASON_REQUIRED);
        }
        String terminatedBy = resolveStatusCloseActorLabel(actor);
        log.info("🔧 매칭 상태-only 종료: ID={}, by={}", id, terminatedBy);
        MappingStatusCloseResponse result = adminService.closeMappingStatusOnly(id, reason.trim(), terminatedBy);
        if (result != null && !result.isAlreadyClosed()) {
            recordMappingStatusCloseAudit(actor, id, reason.trim(), result);
        }
        return success(AdminServiceUserFacingMessages.MSG_STATUS_CLOSE_SUCCESS, result);
    }

    private static String resolveStatusCloseActorLabel(User actor) {
        if (actor == null) {
            return "ADMIN";
        }
        if (StringUtils.hasText(actor.getEmail())) {
            return actor.getEmail().trim();
        }
        if (StringUtils.hasText(actor.getName())) {
            return actor.getName().trim();
        }
        return actor.getId() != null ? String.valueOf(actor.getId()) : "ADMIN";
    }

    private void recordMappingStatusCloseAudit(
            User actor, Long mappingId, String reason, MappingStatusCloseResponse result) {
        try {
            String tenantId = TenantContextHolder.getTenantId();
            if (!StringUtils.hasText(tenantId) && actor != null) {
                tenantId = actor.getTenantId();
            }
            if (!StringUtils.hasText(tenantId)) {
                log.warn("상태 종료 audit 생략: tenantId 없음 mappingId={}", mappingId);
                return;
            }
            String metadataJson = String.format(
                    "{\"reason\":%s,\"cancelledScheduleCount\":%d,\"remainingSessions\":%s}",
                    quoteJson(reason),
                    result.getCancelledScheduleCount(),
                    result.getRemainingSessions() != null ? result.getRemainingSessions() : "null");
            AuditLog entry = AuditLog.builder()
                    .tenantId(tenantId)
                    .actorUserId(actor != null ? actor.getId() : null)
                    .actorRole(actor != null && actor.getRole() != null ? actor.getRole().name() : UserRole.ADMIN.name())
                    .targetUserId(null)
                    .action(AuditAction.MAPPING_STATUS_CLOSE)
                    .entityType("MAPPING")
                    .entityId(mappingId)
                    .metadataJson(metadataJson)
                    .build();
            auditLogService.record(entry);
        } catch (RuntimeException ex) {
            log.warn("상태 종료 audit 기록 실패: mappingId={}, error={}", mappingId, ex.getMessage());
        }
    }

    private static String quoteJson(String value) {
        if (value == null) {
            return "null";
        }
        String escaped = value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
        return "\"" + escaped + "\"";
    }

    /**
     * desync-cleanup — 스케줄-only 미래 점유 일정 정리.
     * 매핑 terminate/환불 없음. 이미 TERMINATED여도 스케줄만 CANCELLED.
     */
    @PostMapping("/mappings/{id}/cleanup-future-schedules")
    public ResponseEntity<ApiResponse<Map<String, Object>>> cleanupFutureSchedulesForMapping(
            @PathVariable Long id, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, id);
        log.info("🔧 desync-cleanup 미래 일정 정리: MappingID={}", id);
        int cancelledCount = adminService.cleanupFutureSchedulesForMapping(id);
        Map<String, Object> data = new HashMap<>();
        data.put("mappingId", id);
        data.put("cancelledScheduleCount", cancelledCount);
        return success("잔여 일정을 정리했습니다.", data);
    }

    /**
     * 매칭 부분 환불 처리 (지정된 회기수만 환불)
     */
    @PostMapping("/mappings/{id}/partial-refund")
    @PreAuthorize(PermissionExpressionConstants.HAS_REFUND_MANAGE)
    public ResponseEntity<ApiResponse<Void>> partialRefundMapping(@PathVariable Long id,
            @RequestBody Map<String, Object> requestBody, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingAdminAccess(session, id);
        log.info("🔧 매칭 부분 환불: ID={}", id);

        String reason = (String) requestBody.get("reason");
        Object refundSessionsObj = requestBody.get("refundSessions");

        if (refundSessionsObj == null) {
            throw new IllegalArgumentException("환불할 회기수를 지정해주세요.");
        }

        int refundSessions;
        try {
            refundSessions = Integer.parseInt(refundSessionsObj.toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("환불 회기수는 숫자여야 합니다.");
        }

        int sessionsToRefund = refundSessions;
        DeferredExternalCalls.run(() -> adminService.partialRefundMapping(id, sessionsToRefund, reason));
        return success(String.format("%d회기 부분 환불이 성공적으로 처리되었습니다", refundSessions));
    }

    /**
     * 회기권 부분 환불 예상액 미리보기 (저장하지 않음). 환불과 같은 권한이 필요하다.
     *
     * <p>월 정액은 {@code GET /api/v1/admin/mappings/monthly-subscription/{id}/refund-preview} 를 사용한다.</p>
     *
     * @param id             매핑 ID
     * @param refundSessions 환불할 회기수
     * @param session        HTTP 세션
     * @return 예상 환불액
     * @since 2027-01-01
     */
    @GetMapping("/mappings/{id}/partial-refund-preview")
    @PreAuthorize(PermissionExpressionConstants.HAS_REFUND_MANAGE)
    public ResponseEntity<ApiResponse<PartialRefundPreviewResponse>> previewPartialRefund(
            @PathVariable Long id,
            @RequestParam int refundSessions,
            HttpSession session) {
        resourceOwnerAccessGuard.requireMappingAdminAccess(session, id);
        log.info("회기권 부분 환불 미리보기: ID={}, refundSessions={}", id, refundSessions);
        return success(adminService.previewPartialRefund(id, refundSessions));
    }

    /**
     * 환불 통계 조회
     */
    @GetMapping("/refund-statistics")
    @PreAuthorize(PermissionExpressionConstants.HAS_REFUND_MANAGE)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRefundStatistics(
            @RequestParam(defaultValue = "month") String period, HttpSession session) {
        User currentUser = resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        log.info("📊 환불 통계 조회: period={}", period);

        String currentBranchCode = currentUser.getBranchCode();
        log.info("🔍 현재 사용자 지점코드: {}", currentBranchCode);

        Map<String, Object> statistics =
                adminService.getRefundStatistics(period, currentBranchCode);

        return success(statistics);
    }

    /**
     * 환불 이력 조회
     */
    @GetMapping("/refund-history")
    @PreAuthorize(PermissionExpressionConstants.HAS_REFUND_MANAGE)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRefundHistory(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String period,
            @RequestParam(required = false) String status, HttpSession session) {
        User currentUser = resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        log.info("📋 환불 이력 조회: page={}, size={}, period={}, status={}", page, size, period, status);

        String currentBranchCode = currentUser.getBranchCode();
        log.info("🔍 현재 사용자 지점코드: {}", currentBranchCode);

        Map<String, Object> result =
                adminService.getRefundHistory(page, size, period, status, currentBranchCode);

        return success(result);
    }

    /**
     * ERP 동기화 상태 확인
     */
    @GetMapping("/erp-sync-status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getErpSyncStatus(HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        log.info("🔄 ERP 동기화 상태 확인");
        Map<String, Object> status = adminService.getErpSyncStatus();

        return success(status);
    }


    /**
     * 상담사 변경 처리
     */
    @PostMapping("/mappings/transfer")
    public ResponseEntity<ApiResponse<Map<String, Object>>> transferConsultant(
            @RequestBody ConsultantTransferRequest request, HttpSession session) {
        resourceOwnerAccessGuard.requireMappingManagerAccess(session, request.getCurrentMappingId());
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "newConsultantId", request.getNewConsultantId());
        log.info("🔄 상담사 변경 요청: 기존 매칭 ID={}, 새 상담사 ID={}", request.getCurrentMappingId(),
                request.getNewConsultantId());

        ConsultantClientMapping newMapping = adminService.transferConsultant(request);

        Map<String, Object> mappingData = new HashMap<>();
        mappingData.put("id", newMapping.getId());
        mappingData.put("status",
                newMapping.getStatus() != null ? newMapping.getStatus().toString() : "UNKNOWN");
        mappingData.put("paymentStatus",
                newMapping.getPaymentStatus() != null ? newMapping.getPaymentStatus().toString()
                        : "UNKNOWN");
        mappingData.put("totalSessions", newMapping.getTotalSessions());
        mappingData.put("remainingSessions", newMapping.getRemainingSessions());
        mappingData.put("packageName", newMapping.getPackageName());
        mappingData.put("packagePrice", newMapping.getPackagePrice());
        mappingData.put("assignedAt", newMapping.getAssignedAt());
        mappingData.put("createdAt", newMapping.getCreatedAt());

        if (newMapping.getConsultant() != null) {
            Map<String, Object> consultantData = new HashMap<>();
            consultantData.put("id", newMapping.getConsultant().getId());
            consultantData.put("name", newMapping.getConsultant().getName());
            consultantData.put("email", newMapping.getConsultant().getEmail());
            mappingData.put("consultant", consultantData);
        }

        if (newMapping.getClient() != null) {
            Map<String, Object> clientData = new HashMap<>();
            clientData.put("id", newMapping.getClient().getId());
            clientData.put("name", newMapping.getClient().getName());
            clientData.put("email", newMapping.getClient().getEmail());
            mappingData.put("client", clientData);
        }

        return success("상담사가 성공적으로 변경되었습니다.", mappingData);
    }

    /**
     * 내담자별 패키지 결제 이력 (TERMINATED 매핑 + 회기추가, 최신순).
     *
     * <p>GET /api/v1/admin/clients/{clientId}/package-payment-history</p>
     *
     * @param clientId 내담자 ID
     * @param session HTTP 세션 (상담사 호출 시 본인 담당 필터)
     * @return 합산 요약 + 타임라인
     * @since 2026-07-28
     */
    @GetMapping("/clients/{clientId}/package-payment-history")
    @PreAuthorize("hasAnyRole('ADMIN', 'STAFF', 'CONSULTANT')")
    public ResponseEntity<ApiResponse<ClientPackagePaymentHistoryResponse>> getClientPackagePaymentHistory(
            @PathVariable Long clientId,
            HttpSession session) {
        log.info("내담자 패키지 결제 이력 조회: clientId={}", clientId);
        // CONSULTANT: ACTIVE 매핑만 허용. 미배정·없는 clientId 동일 403 (존재 열거 방지).
        User currentUser = clientPathAccessGuard.requireActiveMappedClientAccess(session, clientId);
        Long viewerConsultantId = null;
        if (currentUser.resolvesAsProfessionalProvider()) {
            viewerConsultantId = currentUser.getId();
        }
        ClientPackagePaymentHistoryResponse data =
                clientPackagePaymentHistoryService.getPackagePaymentHistory(clientId, viewerConsultantId);
        UserRole viewerRole = SessionUtils.getRole(session);
        if (data != null && data.getItems() != null) {
            for (com.coresolution.consultation.dto.PackagePaymentHistoryItemResponse item : data.getItems()) {
                item.setPaymentReference(PaymentReferenceVisibility.visibleFor(
                        viewerRole, item.getPaymentReference()));
            }
        }
        return success("내담자 패키지 결제 이력 조회 성공", data);
    }

    /**
     * 내담자별 상담사 변경 이력 조회
     */
    @GetMapping("/clients/{clientId}/transfer-history")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getTransferHistory(
            @PathVariable Long clientId, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "clientId", clientId);
        log.info("🔍 내담자 ID {} 상담사 변경 이력 조회", clientId);
        List<ConsultantClientMapping> transferHistory = adminService.getTransferHistory(clientId);

        List<Map<String, Object>> historyData = transferHistory.stream().map(mapping -> {
            Map<String, Object> data = new HashMap<>();
            data.put("id", mapping.getId());
            data.put("status",
                    mapping.getStatus() != null ? mapping.getStatus().toString() : "UNKNOWN");
            data.put("terminationReason", mapping.getTerminationReason());
            data.put("terminatedAt", mapping.getTerminatedAt());
            data.put("terminatedBy", mapping.getTerminatedBy());
            data.put("startDate", mapping.getStartDate());
            data.put("endDate", mapping.getEndDate());

            if (mapping.getConsultant() != null) {
                Map<String, Object> consultantData = new HashMap<>();
                consultantData.put("id", mapping.getConsultant().getId());
                consultantData.put("name", mapping.getConsultant().getName());
                consultantData.put("email", mapping.getConsultant().getEmail());
                data.put("consultant", consultantData);
            }

            return data;
        }).collect(java.util.stream.Collectors.toList());

        Map<String, Object> data = new HashMap<>();
        data.put("history", historyData);
        data.put("count", historyData.size());

        return success(data);
    }

    /**
     * 입금 확인 (현금 수입)
     */
    @PostMapping("/mappings/{mappingId}/confirm-deposit")
    public ResponseEntity<ApiResponse<Map<String, Object>>> confirmDeposit(
            @PathVariable Long mappingId, @RequestBody Map<String, Object> request,
            HttpSession session) {
        ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session,
                "MAPPING_MANAGE", dynamicPermissionService);
        if (permissionResponse != null) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        log.info("💰 매칭 ID {} 입금 확인 시작", mappingId);

        String depositReference = (String) request.get("depositReference");

        log.info("💰 요청 데이터 - depositReference: {}", depositReference);

        ConsultantClientMapping existingMapping = adminService.getMappingById(mappingId);
        if (existingMapping == null) {
            log.error("❌ 매핑 ID {}를 찾을 수 없습니다", mappingId);
            throw new IllegalArgumentException("매핑을 찾을 수 없습니다.");
        }

        log.info("💰 현재 매핑 상태 - status: {}, paymentStatus: {}", existingMapping.getStatus(),
                existingMapping.getPaymentStatus());

        ConsultantClientMapping mapping = DeferredExternalCalls.run(
                () -> adminService.confirmDeposit(mappingId, depositReference));

        log.info("💰 매칭 ID {} 입금 확인 완료 (현금 수입)", mappingId);

        // 트랜잭션이 커밋된 후 별도의 트랜잭션에서 통계 업데이트 및 상담료 수입 거래 생성
        // 이렇게 하면 실패가 입금 확인 트랜잭션에 영향을 주지 않음
        // LazyInitializationException 방지를 위해 트랜잭션 내에서 필요한 ID를 미리 추출
        Long consultantId = null;
        Long clientId = null;
        Long paymentAmount = null;

        try {
            // 트랜잭션이 끝나기 전에 필요한 데이터를 미리 조회
            ConsultantClientMapping mappingWithRelations = adminService.getMappingById(mappingId);
            if (mappingWithRelations != null) {
                if (mappingWithRelations.getConsultant() != null) {
                    consultantId = mappingWithRelations.getConsultant().getId();
                }
                if (mappingWithRelations.getClient() != null) {
                    clientId = mappingWithRelations.getClient().getId();
                }
                paymentAmount = mappingWithRelations.getPaymentAmount();
            }
        } catch (Exception e) {
            log.warn("⚠️ 매핑 정보 재조회 실패 (통계 업데이트는 건너뜀): {}", e.getMessage());
        }

        try {
            // TenantContextHolder 설정 (RealTimeStatisticsService.getRequiredTenantId() 방지)
            String tenantId = SessionUtils.getTenantId(session);
            if (tenantId != null) {
                com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
            }
            // 통계 업데이트 (독립적인 트랜잭션)
            if (consultantId != null && clientId != null) {
                realTimeStatisticsService.updateStatisticsOnMappingChange(consultantId, clientId,
                        null // 브랜치 코드 사용 금지
                );

                if (paymentAmount != null) {
                    realTimeStatisticsService.updateFinancialStatisticsOnPayment(null, // 브랜치 코드 사용
                                                                                       // 금지
                            paymentAmount, java.time.LocalDate.now());
                }

                log.info("✅ 입금 확인 후 실시간 통계 업데이트 완료: mappingId={}", mappingId);
            }
        } catch (Exception e) {
            log.error("❌ 입금 확인 후 실시간 통계 업데이트 실패 (입금 확인은 이미 완료됨): {}", e.getMessage(), e);
        }

        // ERP 거래(INCOME) 생성은 AdminServiceImpl.confirmDeposit() 내부에서 처리
        // (confirm-payment와 동일한 createConsultationIncomeTransaction / createAdditionalSessionIncomeTransaction 재사용)

        Map<String, Object> mappingData = new HashMap<>();
        mappingData.put("id", mapping.getId());
        mappingData.put("status",
                mapping.getStatus() != null ? mapping.getStatus().toString() : "UNKNOWN");
        mappingData.put("paymentStatus",
                mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().toString()
                        : "UNKNOWN");
        mappingData.put("paymentMethod", mapping.getPaymentMethod());
        mappingData.put("paymentReference", PaymentReferenceVisibility.visibleFor(
                SessionUtils.getRole(session), mapping.getPaymentReference()));
        mappingData.put("paymentAmount", mapping.getPaymentAmount());
        mappingData.put("paymentDate", mapping.getPaymentDate());
        mappingData.put("totalSessions", mapping.getTotalSessions());
        mappingData.put("remainingSessions", mapping.getRemainingSessions());
        mappingData.put("packageName", mapping.getPackageName());
        mappingData.put("packagePrice", mapping.getPackagePrice());

        // LazyInitializationException 방지를 위해 트랜잭션 내에서 조회한 데이터 사용
        try {
            ConsultantClientMapping mappingWithRelations = adminService.getMappingById(mappingId);
            if (mappingWithRelations != null) {
                if (mappingWithRelations.getConsultant() != null) {
                    Map<String, Object> consultantData = new HashMap<>();
                    consultantData.put("id", mappingWithRelations.getConsultant().getId());
                    consultantData.put("userId", mappingWithRelations.getConsultant().getUserId());
                    consultantData.put("email", mappingWithRelations.getConsultant().getEmail());
                    mappingData.put("consultant", consultantData);
                }

                if (mappingWithRelations.getClient() != null) {
                    Map<String, Object> clientData = new HashMap<>();
                    clientData.put("id", mappingWithRelations.getClient().getId());
                    clientData.put("userId", mappingWithRelations.getClient().getUserId());
                    clientData.put("email", mappingWithRelations.getClient().getEmail());
                    mappingData.put("client", clientData);
                }
            }
        } catch (Exception e) {
            log.warn("⚠️ 매핑 관계 데이터 조회 실패 (기본 데이터만 반환): {}", e.getMessage());
        }

        return success("입금이 성공적으로 확인되었습니다.", mappingData);
    }

    /**
     * 일괄 매칭 결제 확인 (관리자·사무원). 결제 대기 매칭만. 사전 검증에 걸리면 요청 전체를 거부한다.
     *
     * <p>mappingIds: 정수 숫자·숫자 문자열(중복은 한 번만), 비었거나 형식 오류·최대 개수 초과 400,
     * 다른 기관·없는 id 가 하나라도 있으면 403(아무것도 처리 안 함), 결제 대기가 아닌 매칭 포함 409(아무것도 처리 안 함).
     * 2건 이상이면 amount 는 패키지 금액 합계와 같아야 하고 각 매칭에 자기 패키지 금액이 기록된다.
     * 처리는 매칭마다 독립 트랜잭션이며 응답 {@code results} 에 매칭별 결과(SUCCEEDED·FAILED·SKIPPED)를 담는다.</p>
     */
    @PostMapping("/mapping/payment/confirm")
    public ResponseEntity<ApiResponse<Map<String, Object>>> confirmMappingPayment(
            @RequestBody Map<String, Object> request, HttpSession session) {
        List<Long> mappingIds = resourceOwnerAccessGuard.requireMappingsManagerAccess(session,
                request.get("mappingIds"));
        Object paymentMethod = request.get("paymentMethod");
        log.info("일괄 결제 확인 요청: count={}", mappingIds.size());

        BulkMappingPaymentResult result = adminBulkMappingPaymentService.confirmMappings(mappingIds,
                paymentMethod instanceof String method ? method : null, request.get("amount"));

        Map<String, Object> data = bulkResultData(result);
        data.put("confirmedMappings", result.getProcessedMappingIds());
        data.put("confirmedAt", System.currentTimeMillis());
        return bulkResponse(result, "결제가 성공적으로 확인되었습니다.", data);
    }

    /**
     * 일괄 매칭 결제 취소 (같은 기관 관리자 전용) — 매칭마다 {@link AdminService#terminateMapping} 위임 (원장 환불만, PG 호출 없음).
     *
     * <p>mappingIds 규칙은 결제 확인과 같다. 이미 종료·취소된 매칭이나 쇼핑 주문(PG) 결제 매칭이 하나라도 있으면
     * 409(아무것도 처리 안 함). 같은 요청 반복·동시 요청은 매칭 행 잠금으로 두 번째부터 건너뛰어 재환불하지 않는다.
     * 처리는 매칭마다 독립 트랜잭션이며 응답 {@code results} 에 매칭별 결과를 담는다.</p>
     */
    @PostMapping("/mapping/payment/cancel")
    public ResponseEntity<ApiResponse<Map<String, Object>>> cancelMappingPayment(
            @RequestBody Map<String, Object> request, HttpSession session) {
        List<Long> mappingIds = resourceOwnerAccessGuard.requireMappingsAdminAccess(session,
                request.get("mappingIds"));
        String reason = request.get("reason") != null
                ? String.valueOf(request.get("reason"))
                : AdminServiceUserFacingMessages.DEFAULT_MAPPING_NOTE_REASON_ADMIN_REQUEST;
        log.info("일괄 결제 취소 요청(terminateMapping 위임): count={}", mappingIds.size());

        BulkMappingPaymentResult result = adminBulkMappingPaymentService.cancelMappings(mappingIds, reason);

        Map<String, Object> data = bulkResultData(result);
        data.put("cancelledMappings", result.getProcessedMappingIds());
        data.put("cancelledAt", System.currentTimeMillis());
        return bulkResponse(result, "결제가 성공적으로 취소되었습니다.", data);
    }

    private static Map<String, Object> bulkResultData(BulkMappingPaymentResult result) {
        List<Map<String, Object>> items = new ArrayList<>(result.getItems().size());
        for (BulkMappingPaymentResult.Item item : result.getItems()) {
            Map<String, Object> row = new HashMap<>();
            row.put("mappingId", item.getMappingId());
            row.put("status", item.getStatus().name());
            row.put("code", item.getCode());
            row.put("message", item.getMessage());
            items.add(row);
        }
        Map<String, Object> summary = new HashMap<>();
        summary.put("total", result.getItems().size());
        summary.put("succeeded", result.getProcessedMappingIds().size());
        summary.put("failed", result.getFailedMappingIds().size());
        summary.put("skipped", result.getSkippedMappingIds().size());

        Map<String, Object> data = new HashMap<>();
        data.put("results", items);
        data.put("summary", summary);
        data.put("skippedMappings", result.getSkippedMappingIds());
        data.put("failedMappings", result.getFailedMappingIds());
        data.put("allSucceeded", result.isAllSucceededOrSkipped());
        return data;
    }

    /**
     * 일괄 처리 응답. 이번 요청으로 커밋된 매칭이 하나라도 있으면 일부 실패여도 200 + 매칭별 결과로 답한다
     * (커밋된 매칭이 있는데 요청 전체를 실패로 답하지 않는다). 커밋된 매칭 없이 실패만 있으면 422(전부 환불 전표
     * 미기록) 또는 409 로 답한다.
     */
    private ResponseEntity<ApiResponse<Map<String, Object>>> bulkResponse(BulkMappingPaymentResult result,
            String successMessage, Map<String, Object> data) {
        if (result.isAllSucceededOrSkipped()) {
            return success(successMessage, data);
        }
        if (!result.getProcessedMappingIds().isEmpty()) {
            return success(AdminServiceUserFacingMessages.MSG_BULK_MAPPING_PARTIAL_FAILURE, data);
        }
        List<BulkMappingPaymentResult.Item> failures = result.getItems().stream()
                .filter(item -> item.getStatus() == BulkMappingPaymentResult.ItemStatus.FAILED)
                .collect(Collectors.toList());
        boolean allLedgerFailures = failures.stream()
                .allMatch(item -> RefundLedgerNotRecordedException.ERROR_CODE.equals(item.getCode()));
        if (allLedgerFailures) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(ApiResponse.error(failures.get(0).getMessage(), data));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(AdminServiceUserFacingMessages.MSG_BULK_MAPPING_ALL_FAILED, data));
    }

    /**
     * 상담사별 상담 완료 건수 통계 조회
     */
    @GetMapping("/statistics/consultation-completion")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultationCompletionStatistics(
            @RequestParam(required = false) String period, HttpSession session) {
        log.info("📊 상담사별 상담 완료 건수 통계 조회: period={}", period);

        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("👤 현재 사용자 정보: userId={}, tenantId={}, 역할={}", currentUser.getId(), tenantId,
                currentUser.getRole());

        // TenantContextHolder에 tenantId 설정 (서비스에서 getTenantId() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        // 표준화 2025-12-08: branchCode 제거, tenantId 기반으로만 조회
        List<Map<String, Object>> statistics =
                adminService.getConsultationCompletionStatistics(period);
        List<Map<String, Object>> monthlyData = adminService.getConsultationMonthlyTrend(
                DashboardTrendPeriodUtils.DEFAULT_ROLLING_MONTHS);
        List<Map<String, Object>> weeklyData = adminService.getConsultationWeeklyTrend(6);
        List<Map<String, Object>> dailyData = adminService.getConsultationDailyTrend(14);
        List<Map<String, Object>> yearlyData = adminService.getConsultationYearlyTrend(5);

        // 대시보드 KPI용: 전체 완료 건수·완료율 집계 (프론트 완료율 0% 방지)
        int totalCompleted = 0;
        long totalScheduled = 0;
        for (Map<String, Object> row : statistics) {
            Object completed = row.get("completedCount");
            Object total = row.get("totalCount");
            totalCompleted += completed instanceof Number ? ((Number) completed).intValue() : 0;
            totalScheduled += total instanceof Number ? ((Number) total).longValue() : 0;
        }
        double completionRate = totalScheduled > 0
                ? Math.round((double) totalCompleted / totalScheduled * 100.0 * 10.0) / 10.0
                : 0.0;

        // 이번 달·지난달 완료율로 증감 계산 (KPI 배지용)
        LocalDate now = LocalDate.now();
        double thisMonthRate = adminService.getCompletionRateForMonth(now.getYear(), now.getMonthValue());
        LocalDate lastMonth = now.minusMonths(1);
        double lastMonthRate = adminService.getCompletionRateForMonth(lastMonth.getYear(), lastMonth.getMonthValue());
        double completionRateChange = Math.round((thisMonthRate - lastMonthRate) * 10.0) / 10.0;

        Map<String, Object> data = new HashMap<>();
        data.put("statistics", statistics);
        data.put("count", statistics.size());
        data.put("period", period != null ? period : "전체");
        data.put("monthlyData", monthlyData);
        data.put("weeklyData", weeklyData);
        data.put("dailyData", dailyData);
        data.put("yearlyData", yearlyData);
        data.put("totalCompleted", totalCompleted);
        data.put("completionRate", completionRate);
        data.put("completionRateChange", completionRateChange);

        log.info("📊 consultation-completion 응답: tenantId={}, daily={}건, weekly={}건, monthly={}건, yearly={}건",
                tenantId, dailyData.size(), weeklyData.size(), monthlyData.size(), yearlyData.size());

        return success(data);
    }

    /**
     * 월별 신규 내담자(CLIENT) 유입 통계.
     *
     * @param months  최근 개월 수 (기본 {@link DashboardTrendPeriodUtils#DEFAULT_ROLLING_MONTHS})
     * @param session 세션
     * @return period / newClientCount / growthRate
     */
    @GetMapping("/statistics/new-clients")
    public ResponseEntity<ApiResponse<NewClientsStatisticsResponse>> getNewClientStatistics(
            @RequestParam(required = false, defaultValue = "12") int months,
            HttpSession session) {
        log.info("📊 월별 신규 내담자 유입 통계 조회: months={}", months);

        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalArgumentException(String.format(
                    "테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole()));
        }

        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
        int safeMonths = months > 0 ? months : DashboardTrendPeriodUtils.DEFAULT_ROLLING_MONTHS;
        NewClientsStatisticsResponse data = adminService.getNewClientMonthlyStatistics(safeMonths);
        log.info("📊 new-clients 응답: tenantId={}, items={}", tenantId,
                data.getItems() != null ? data.getItems().size() : 0);
        return success(data);
    }

    /**
     * 요일별(월~일) 상담 건수 통계 (취소 제외).
     *
     * @param months  집계 기간(최근 N개월, 기본 {@link DashboardTrendPeriodUtils#DEFAULT_ROLLING_MONTHS})
     * @param session 세션
     * @return items + peakDayOfWeek
     */
    @GetMapping("/statistics/consultations-by-day-of-week")
    public ResponseEntity<ApiResponse<ConsultationsByDayOfWeekResponse>> getConsultationsByDayOfWeek(
            @RequestParam(required = false, defaultValue = "12") int months,
            HttpSession session) {
        log.info("📊 요일별 상담 건수 통계 조회: months={}", months);

        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalArgumentException(String.format(
                    "테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole()));
        }

        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
        int safeMonths = months > 0 ? months : DashboardTrendPeriodUtils.DEFAULT_ROLLING_MONTHS;
        ConsultationsByDayOfWeekResponse data = adminService.getConsultationsByDayOfWeek(safeMonths);
        log.info("📊 consultations-by-day-of-week 응답: tenantId={}, peakDay={}",
                tenantId, data.getPeakDayOfWeek());
        return success(data);
    }

    /**
     * 주간 예약 현황 통계 (월~일 캘린더 주).
     *
     * <p>weekOffset 0=이번 주, -1=지난주. dayOfWeek는 ISO 1=월 … 7=일.
     * 집계 상태: BOOKED, CONFIRMED, COMPLETED, CANCELLED.</p>
     *
     * @param weekOffset 주 오프셋 (0 또는 -1, 그 외는 0으로 처리)
     * @param session    세션
     * @return 총량·전주 대비·요일별·상태별
     */
    @GetMapping("/statistics/weekly-reservations")
    public ResponseEntity<ApiResponse<WeeklyReservationsResponse>> getWeeklyReservations(
            @RequestParam(required = false, defaultValue = "0") int weekOffset,
            HttpSession session) {
        log.info("📊 주간 예약 현황 통계 조회: weekOffset={}", weekOffset);

        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalArgumentException(String.format(
                    "테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole()));
        }

        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
        WeeklyReservationsResponse data = adminService.getWeeklyReservations(weekOffset);
        log.info("📊 weekly-reservations 응답: tenantId={}, weekOffset={}, total={}",
                tenantId, data.getWeekOffset(), data.getTotalCount());
        return success(data);
    }

    /**
     * 상담사별 스케줄 조회 (필터링).
     * page/size missing → force defaults (never full dump); in-memory slice like mappings.
     *
     * @param consultantId optional consultant filter
     * @param clientId     optional client filter (호출자 테넌트 안에서만 좁힘 — 관리자 권한 검사 후 적용)
     * @param status       optional schedule status filter
     * @param startDate    optional start date (yyyy-MM-dd)
     * @param endDate      optional end date (yyyy-MM-dd)
     * @param page         0-based page; null → 0
     * @param size         page size; null → {@link PaginationUtils#DEFAULT_PAGE_SIZE}
     * @return schedules slice + count (full filtered total) + page/size
     * @throws IllegalArgumentException when startDate/endDate are not yyyy-MM-dd
     */
    @GetMapping("/schedules")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSchedules(
            @RequestParam(required = false) Long consultantId,
            @RequestParam(required = false) Long clientId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            HttpSession session) {
        clientPathAccessGuard.requireTenantManagerForRead(session);
        log.info("📅 어드민 스케줄 조회: consultantId={}, clientId={}, status={}, startDate={}, endDate={}, "
                + "page={}, size={}", consultantId, clientId, status, startDate, endDate, page, size);

        java.time.LocalDate start = null;
        java.time.LocalDate end = null;
        try {
            if (startDate != null && !startDate.isEmpty()) {
                start = java.time.LocalDate.parse(startDate.trim());
            }
            if (endDate != null && !endDate.isEmpty()) {
                end = java.time.LocalDate.parse(endDate.trim());
            }
        } catch (java.time.format.DateTimeParseException e) {
            log.warn("스케줄 날짜 파싱 실패: startDate={}, endDate={}", startDate, endDate);
            throw new IllegalArgumentException("startDate/endDate 형식이 올바르지 않습니다 (yyyy-MM-dd).");
        }

        Pageable applied = resolveAdminListPageable(page, size);
        com.coresolution.consultation.dto.AdminListPageResult<Map<String, Object>> pageResult =
                adminService.getSchedulesFilteredPaged(consultantId, clientId, status, start, end, applied);
        List<Map<String, Object>> schedules = pageResult.getContent();
        long total = pageResult.getTotalCount();
        log.info("📅 어드민 스케줄 조회 완료 - 전체 {}개, 페이지 {}건 (page={}, size={})",
                total, schedules.size(), applied.getPageNumber(), applied.getPageSize());

        Map<String, Object> data = new HashMap<>();
        data.put("schedules", schedules);
        data.put("count", total);
        data.put("page", applied.getPageNumber());
        data.put("size", applied.getPageSize());
        data.put("consultantId", consultantId);
        data.put("clientId", clientId);
        data.put("status", status);
        data.put("startDate", startDate);
        data.put("endDate", endDate);
        return success(data);
    }

    /**
     * 일정 배정 변경(회기 정정) — ADMIN only.
     *
     * <p>원 매핑 차감분 복원 → 대상 매핑 라벨·차감 → 양쪽 회차 재번호. 금액·결제·알림 없음.
     * STAFF·CONSULTANT 는 403.</p>
     *
     * @param id 일정 ID
     * @param request targetMappingId·reason
     * @param session HTTP 세션
     * @return 실행 결과
     */
    @PostMapping("/schedules/{id}/reassign-mapping")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ScheduleReassignMappingResponse>> reassignScheduleMapping(
            @PathVariable("id") Long id,
            @Valid @RequestBody ScheduleReassignMappingRequest request,
            HttpSession session) {
        User actor = resourceOwnerAccessGuard.requireTenantAdminAccess(session);
        Long actorUserId = actor != null ? actor.getId() : null;
        log.info("🔧 일정 배정 변경(회기 정정): scheduleId={}, targetMappingId={}, actorUserId={}",
                id, request != null ? request.getTargetMappingId() : null, actorUserId);
        ScheduleReassignMappingResponse result = scheduleService.reassignScheduleMapping(
                id,
                request.getTargetMappingId(),
                request.getReason(),
                actorUserId);
        return success("일정 배정이 변경되었습니다.", result);
    }

    /**
     * 일정 배정 변경 후보 매핑 목록 — ADMIN only.
     *
     * <p>같은 상담사·내담자 관련 매핑을 모두 반환한다(고를 수 있는·없는 항목, {@code selectable}/{@code blockReason}/{@code current}).</p>
     *
     * @param id 일정 ID
     * @param session HTTP 세션
     * @return 후보 목록
     */
    @GetMapping("/schedules/{id}/reassign-mapping/candidates")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<ScheduleReassignMappingCandidateResponse>>>
            getReassignMappingCandidates(@PathVariable("id") Long id, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        List<ScheduleReassignMappingCandidateResponse> candidates =
                scheduleService.findReassignMappingCandidates(id);
        return success(candidates);
    }

    /**
     * 일정 배정 변경 미리보기 — ADMIN only. DB 변경 없음.
     *
     * @param id 일정 ID
     * @param request targetMappingId (reason 미사용)
     * @param session HTTP 세션
     * @return 미리보기
     */
    @PostMapping("/schedules/{id}/reassign-mapping/preview")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ScheduleReassignMappingPreviewResponse>> previewReassignMapping(
            @PathVariable("id") Long id,
            @RequestBody ScheduleReassignMappingRequest request,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminAccess(session);
        if (request == null || request.getTargetMappingId() == null) {
            throw new IllegalArgumentException("대상 배정 ID는 필수입니다.");
        }
        ScheduleReassignMappingPreviewResponse preview =
                scheduleService.previewReassignMapping(id, request.getTargetMappingId());
        return success(preview);
    }

    /**
     * 일정 배정 변경 미리보기(GET) — ADMIN only.
     *
     * @param id 일정 ID
     * @param targetMappingId 대상 매핑 ID
     * @param session HTTP 세션
     * @return 미리보기
     */
    @GetMapping("/schedules/{id}/reassign-mapping/preview")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ScheduleReassignMappingPreviewResponse>> previewReassignMappingGet(
            @PathVariable("id") Long id,
            @RequestParam("targetMappingId") Long targetMappingId,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        ScheduleReassignMappingPreviewResponse preview =
                scheduleService.previewReassignMapping(id, targetMappingId);
        return success(preview);
    }

    /**
     * 일정 배정 변경 서버 이력 — ADMIN only.
     *
     * <p>일정의 상담사·내담자 쌍 배정들의 {@code SESSION_REASSIGN_IN}/{@code SESSION_REASSIGN_OUT} 이력을 최신순으로 반환한다.</p>
     *
     * @param id 일정 ID
     * @param session HTTP 세션
     * @return 이력 목록
     */
    @GetMapping("/schedules/{id}/reassign-mapping/history")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<ScheduleReassignMappingHistoryResponse>>>
            getReassignMappingHistory(@PathVariable("id") Long id, HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        List<ScheduleReassignMappingHistoryResponse> history =
                scheduleService.findReassignMappingHistory(id);
        return success(history);
    }

    /**
     * 스케줄 자동 완료 처리 (수동 실행).
     *
     * <p>세션 역할이 같은 기관의 관리자·사무원일 때만 허용하고(내담자·상담사는 403, 미인증은 401),
     * 처리 범위는 {@code TenantContext} 의 호출자 테넌트 1건으로 강제한다. 완료 전환·회기 차감은
     * 배치와 같은 {@link ScheduleAutoCompleteService} 경로를 쓴다.</p>
     *
     * @param session HTTP 세션
     * @return 처리 완료 응답
     */
    @PostMapping("/schedules/auto-complete")
    public ResponseEntity<ApiResponse<Void>> autoCompleteSchedules(HttpSession session) {
        User caller = clientPathAccessGuard.requireTenantManager(session);
        String tenantId = clientPathAccessGuard.requireCallerTenantId(caller);
        log.info("🔄 스케줄 자동 완료 처리 수동 실행: userId={}, role={}", caller.getId(), caller.getRole());

        var result = scheduleAutoCompleteService.autoCompleteExpiredSchedulesForTenant(tenantId);

        log.info("✅ 스케줄 자동 완료 처리 완료: 완료 {}건, 알림 {}건",
                result.completedCount(), result.reminderSentCount());
        return success("스케줄 자동 완료 처리가 실행되었습니다.");
    }

    /**
     * 스케줄 자동 완료 처리 및 상담일지 미작성 알림 (수동 실행).
     *
     * <p>2026-10-05 (#1407·#1408 검증 FAIL 보완) — 배치와 같은 run lock 으로 직렬화한다.
     * 이미 실행 중이면 409 로 거부하고, 두 번째 실행은 이미 완료된 일정을 건너뛰어 회기를
     * 다시 차감하지 않는다(멱등). 처리 규칙(지난 BOOKED 일정은 상담일지 유무와 무관하게
     * 완료·차감)은 바꾸지 않는다.</p>
     */
    @PostMapping("/schedules/auto-complete-with-reminder")
    public ResponseEntity<ApiResponse<Map<String, Object>>> autoCompleteSchedulesWithReminder(HttpSession session) {
        User caller = clientPathAccessGuard.requireTenantManager(session);
        clientPathAccessGuard.requireCallerTenantId(caller);
        log.info("🔄 스케줄 자동 완료 처리 및 상담일지 미작성 알림 수동 실행: userId={}, role={}",
                caller.getId(), caller.getRole());

        Map<String, Object> result;
        try {
            result = scheduleAutoCompleteService.runExclusively(
                    "autoCompleteSchedulesWithReminder",
                    adminService::autoCompleteSchedulesWithReminder);
        } catch (IllegalStateException e) {
            if (!ScheduleAutoCompleteService.ALREADY_RUNNING.equals(e.getMessage())) {
                throw e;
            }
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error(ScheduleAutoCompleteService.ALREADY_RUNNING));
        }
        Object traceId = result.get(ServerErrorResponses.TRACE_ID_KEY);
        if (traceId != null) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(ApiResponse.error(ServerErrorMessages.INTERNAL_SERVER_ERROR,
                            ServerErrorResponses.body(traceId.toString())));
        }
        return success(result);
    }

    /**
     * 스케줄 상태별 통계 조회
     */
    @GetMapping("/schedules/statistics")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getScheduleStatistics(
            @RequestParam(required = false) String userRole, HttpSession session) {
        log.info("📊 스케줄 상태별 통계 조회 요청 - 사용자 역할: {}", userRole);

        User currentUser = resourceOwnerAccessGuard.requireTenantAdminForRead(session);

        log.info("👤 현재 사용자: {} (역할: {}, 지점코드: {})", currentUser.getUserId(), currentUser.getRole(),
                currentUser.getBranchCode());

        Map<String, Object> statistics;
        if (roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(currentUser.getRole())
                && currentUser.getBranchCode() != null) {
            log.info("🏢 지점 관리자 - 자신의 지점 스케줄만 조회 (역할: {}, 지점: {})", currentUser.getRole(),
                    currentUser.getBranchCode());
            statistics = adminService.getScheduleStatisticsByBranch(currentUser.getBranchCode());
        } else {
            log.info("🏢 본사 관리자 - 모든 스케줄 조회 (역할: {})", currentUser.getRole());
            statistics = adminService.getScheduleStatistics();
        }

        if (statistics == null) {
            log.warn("⚠️ 스케줄 통계가 null입니다.");
            throw new RuntimeException("스케줄 통계를 조회할 수 없습니다.");
        }

        log.info("✅ 스케줄 통계 조회 완료 - 총 스케줄: {}", statistics.get("totalSchedules"));

        return success(statistics);
    }

    /**
     * 사용자 목록 조회
     */
    @GetMapping("/users")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUsers(
            @RequestParam(value = "includeInactive",
                    defaultValue = "false") boolean includeInactive,
            @RequestParam(value = "role", required = false) String role,
            @RequestParam(value = "branchCode", required = false) String branchCode,
            HttpSession session) {
        log.info("🔍 사용자 목록 조회: includeInactive={}, role={}", includeInactive, role);

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        // STAFF == ADMIN 동등(1.0.5): 사용자 목록 조회는 STAFF 도 허용
        if (!(currentUser.getRole().isAdmin() || currentUser.getRole().isStaff())) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        String targetBranchCode = branchCode; // 레거시 호환용 (사용하지 않음)

        List<User> users = adminService.getUsers(includeInactive, role, targetBranchCode);

        List<Map<String, Object>> userList = users.stream().map(user -> {
            Map<String, Object> userData = new HashMap<>();
            userData.put("id", user.getId());
            userData.put("name", user.getName() != null ? user.getName() : "");
            userData.put("email", user.getEmail() != null ? user.getEmail() : "");
            userData.put("phone", user.getPhone() != null ? user.getPhone() : "");
            userData.put("role", user.getRole() != null ? user.getRole().name() : "");
            userData.put("roleDisplayName",
                    user.getRole() != null ? user.getRole().getDisplayName() : "");
            userData.put("branchCode", user.getBranchCode() != null ? user.getBranchCode() : "");
            userData.put("isActive", user.getIsActive() != null ? user.getIsActive() : false);
            userData.put("createdAt",
                    user.getCreatedAt() != null ? user.getCreatedAt().toString() : "");
            return userData;
        }).collect(Collectors.toList());

        log.info("✅ 사용자 목록 조회 완료: {}명", userList.size());

        Map<String, Object> data = new HashMap<>();
        data.put("users", userList);
        data.put("total", userList.size());

        return success(data);
    }

    /**
     * 사용자 역할 변경
     */
    @PutMapping("/users/{userId}/role")
    public ResponseEntity<ApiResponse<Map<String, Object>>> changeUserRole(
            @PathVariable Long userId, @RequestParam String newRole, HttpSession session) {
        log.info("🔧 사용자 역할 변경: userId={}, newRole={}", userId, newRole);

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        UserRole userRole = currentUser.getRole();
        boolean hasPermission = userRole.isAdmin();

        if (!hasPermission) {
            log.warn("❌ 사용자 역할 변경 권한 없음: role={}", userRole);
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        User updatedUser = adminService.changeUserRole(userId, newRole);

        if (updatedUser == null) {
            throw new IllegalArgumentException("사용자를 찾을 수 없습니다.");
        }

        log.info("✅ 사용자 역할 변경 완료: userId={}, newRole={}", userId, newRole);

        Map<String, Object> data = new HashMap<>();
        data.put("id", updatedUser.getId());
        data.put("name", updatedUser.getName());
        data.put("role", updatedUser.getRole().name());
        data.put("roleDisplayName", updatedUser.getRole().getDisplayName());

        return updated("사용자 역할이 성공적으로 변경되었습니다.", data);
    }

    /**
     * 관리자(ADMIN) 계정 상담 겸직 플래그 설정
     */
    @PutMapping("/users/{userId}/counseling-enabled")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateCounselingEnabled(
            @PathVariable Long userId,
            @RequestBody @Valid CounselingEnabledUpdateRequest body,
            HttpSession session) {
        log.info("🔧 상담 겸직 플래그 변경: userId={}, counselingEnabled={}", userId, body.isCounselingEnabled());

        User currentUser = SessionUtils.getCurrentUser(session);
        // STAFF == ADMIN 동등(1.0.5): 상담 겸직 플래그 변경은 STAFF 도 허용
        if (currentUser == null
                || !(currentUser.getRole().isAdmin() || currentUser.getRole().isStaff())) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        User updatedUser = adminService.updateCounselingEnabled(userId, body.isCounselingEnabled());

        Map<String, Object> data = new HashMap<>();
        data.put("id", updatedUser.getId());
        data.put("counselingEnabled", Boolean.TRUE.equals(updatedUser.getCounselingEnabled()));

        return updated("상담 겸직 설정이 반영되었습니다.", data);
    }

    /**
     * 사용자 상세 정보 조회
     */
    @GetMapping("/users/{id}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getUserById(@PathVariable Long id,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "userId", id);
        log.info("🔍 사용자 상세 정보 조회: ID={}", id);

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null || (!roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(currentUser.getRole()))) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        User user = adminService.getUserById(id);
        if (user == null) {
            throw new IllegalArgumentException("사용자를 찾을 수 없습니다.");
        }

        Map<String, Object> userData = new HashMap<>();
        userData.put("id", user.getId());
        userData.put("name", user.getName() != null ? user.getName() : "");
        userData.put("email", user.getEmail() != null ? user.getEmail() : "");
        userData.put("phone", user.getPhone() != null ? user.getPhone() : "");
        userData.put("role", user.getRole() != null ? user.getRole().name() : "");
        userData.put("roleDisplayName",
                user.getRole() != null ? user.getRole().getDisplayName() : "");
        userData.put("branchCode", user.getBranchCode() != null ? user.getBranchCode() : "");
        userData.put("isActive", user.getIsActive() != null ? user.getIsActive() : false);
        userData.put("createdAt",
                user.getCreatedAt() != null ? user.getCreatedAt().toString() : "");
        userData.put("counselingEnabled", Boolean.TRUE.equals(user.getCounselingEnabled()));
        userData.put("professionalProviderTypeCode", user.getProfessionalProviderTypeCode());

        log.info("✅ 사용자 상세 정보 조회 완료({})", user.getRole());

        return success(userData);
    }

    /**
     * 사용자 소셜 계정 정보 조회
     */
    @GetMapping("/users/{id}/social-accounts")
    public ResponseEntity<ApiResponse<List<?>>> getUserSocialAccounts(@PathVariable Long id,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantUserManagerAccess(session, "userId", id);
        log.info("🔍 사용자 소셜 계정 정보 조회: ID={}", id);

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null || (!roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(currentUser.getRole()))) {
            throw new org.springframework.security.access.AccessDeniedException("권한이 없습니다.");
        }

        // 테넌트별 소셜 계정 조회
        String tenantId = SessionUtils.getTenantId(session);
        var socialAccounts = tenantId != null
                ? userSocialAccountRepository.findByTenantIdAndUserIdAndIsDeletedFalse(tenantId, id)
                : userSocialAccountRepository.findByUserIdAndIsDeletedFalse(id); // 레거시 호환

        log.info("✅ 사용자 소셜 계정 정보 조회 완료: ID={}, count={}", id, socialAccounts.size());

        return success(socialAccounts);
    }

    /**
     * 사용자 역할 정보 조회 (동적 표시명) - 기존 호환성
     */
    @GetMapping("/user-roles")
    public ResponseEntity<ApiResponse<Map<String, Map<String, String>>>> getUserRolesLegacy() {
        return getUserRoles();
    }

    /**
     * 사용자 역할 정보 조회 (동적 표시명)
     */
    @GetMapping("/users/roles")
    public ResponseEntity<ApiResponse<Map<String, Map<String, String>>>> getUserRoles() {
        log.info("🔍 사용자 역할 정보 조회");

        Map<String, Map<String, String>> roleInfo = new HashMap<>();

        for (UserRole role : UserRole.values()) {
            Map<String, String> roleData = new HashMap<>();
            roleData.put("value", role.name());
            roleData.put("displayName", role.getDisplayName());
            roleData.put("displayNameEn", getEnglishDisplayName(role));
            roleInfo.put(role.name(), roleData);
        }

        log.info("✅ 사용자 역할 정보 조회 완료: {}개 역할", roleInfo.size());

        return success(roleInfo);
    }

    /**
     * 역할별 영문 표시명 매칭
     */
    private String getEnglishDisplayName(UserRole role) {
        switch (role) {
            case CLIENT:
                return "Client";
            case CONSULTANT:
                return "Consultant";
            case ADMIN:
                return "Admin";
            case STAFF:
                return "Staff";
            default:
                return role.name();
        }
    }

    /**
     * 메뉴 목록 조회 (사용자 역할별)
     */
    @GetMapping("/menus")
    public ResponseEntity<Map<String, Object>> getMenus(HttpSession session) {
        try {
            log.info("🔍 메뉴 목록 조회");

            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "로그인이 필요합니다.");
                return ResponseEntity.status(401).body(response);
            }

            Map<String, Object> menuStructure =
                    menuService.getMenuStructureByRole(currentUser.getRole());
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> menus =
                    (List<Map<String, Object>>) menuStructure.get("menus");

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", menus);
            response.put("totalCount", menus.size());

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("❌ 메뉴 목록 조회 실패: {}", e.getMessage(), e);
            throw ServerErrorResponses.propagate(e);
        }
    }

    /**
     * 재무 거래 목록 조회 (테넌트별 필터링 적용)
     */
    @GetMapping("/financial-transactions")
    @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_VIEW)
    public ResponseEntity<Map<String, Object>> getFinancialTransactions(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String transactionType,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate, HttpSession session) {
        User currentUser = resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        try {
            log.info("🔍 재무 거래 목록 조회: 유형={}, 카테고리={}, startDate={}, endDate={}", transactionType,
                    category, startDate, endDate);

            String tenantId = SessionUtils.getTenantId(session);
            if (tenantId == null || tenantId.isBlank()) {
                log.warn("❌ 재무 거래 목록: tenantId 없음 userId={}", currentUser.getId());
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "테넌트 정보가 없습니다. 관리자에게 문의하세요.");
                return ResponseEntity.badRequest().body(response);
            }

            com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
            log.info("👤 현재 사용자: 이메일={}, 역할={}, tenantId={}", EmailLogMasking.maskForLog(currentUser.getEmail()),
                    currentUser.getRole(), tenantId);

            LocalDate parsedStart = null;
            LocalDate parsedEnd = null;
            if (StringUtils.hasText(startDate) && StringUtils.hasText(endDate)) {
                try {
                    parsedStart = LocalDate.parse(startDate.trim());
                    parsedEnd = LocalDate.parse(endDate.trim());
                } catch (Exception ex) {
                    log.warn("❌ 재무 거래 목록: 날짜 파싱 실패 startDate={} endDate={}", startDate, endDate);
                    Map<String, Object> response = new HashMap<>();
                    response.put("success", false);
                    response.put("message", "시작일·종료일 형식이 올바르지 않습니다.");
                    return ResponseEntity.badRequest().body(response);
                }
            }

            org.springframework.data.domain.Pageable pageable = resolveAdminListPageable(page, size);
            org.springframework.data.domain.Page<com.coresolution.consultation.dto.FinancialTransactionResponse> transactions =
                    financialTransactionService.getTransactionsFiltered(
                            transactionType, category, parsedStart, parsedEnd, pageable);

            Map<String, Object> ledgerSummary = financialTransactionService.getTransactionsFilteredSummary(
                    transactionType, category, parsedStart, parsedEnd);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", transactions.getContent());
            response.put("totalCount", transactions.getTotalElements());
            response.put("totalPages", transactions.getTotalPages());
            response.put("currentPage", transactions.getNumber());
            response.put("size", transactions.getSize());
            response.put("summary", ledgerSummary);

            log.info("✅ 재무 거래 목록 조회 완료: tenantId={}, 총 {}건, summaryIncome={}", tenantId,
                    transactions.getTotalElements(), ledgerSummary.get("totalIncome"));

            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("❌ 재무 거래 목록 조회: 잘못된 요청 {}", e.getMessage());
            // 예외 원문을 응답에 직접 싣지 않는다 — 전역 처리기가 사용자 문구만 400 으로 내보낸다.
            throw e;
        } catch (Exception e) {
            log.error("❌ 재무 거래 목록 조회 실패: {}", e.getMessage(), e);
            throw ServerErrorResponses.propagate(e);
        }
    }

    /**
     * 예산 목록 조회
     */
    @GetMapping("/budgets")
    public ResponseEntity<Map<String, Object>> getBudgets(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        try {
            log.info("🔍 예산 목록 조회");

            java.util.List<com.coresolution.consultation.entity.Budget> budgets =
                    erpService.getAllActiveBudgets();

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", budgets);
            response.put("totalCount", budgets.size());
            response.put("totalPages", 1);
            response.put("currentPage", 0);
            response.put("size", budgets.size());

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("❌ 예산 목록 조회 실패: {}", e.getMessage(), e);
            throw ServerErrorResponses.propagate(e);
        }
    }

    /**
     * 세금 계산 목록 조회
     */
    @GetMapping("/tax/calculations")
    public ResponseEntity<Map<String, Object>> getTaxCalculations(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            HttpSession session) {
        try {
            log.info("🔍 세금 계산 목록 조회");

            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "로그인이 필요합니다.");
                return ResponseEntity.status(401).body(response);
            }

            if (!currentUser.getRole().isAdmin()) {
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
                return ResponseEntity.status(403).body(response);
            }

            List<Map<String, Object>> taxCalculations = new ArrayList<>();

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", taxCalculations);
            response.put("totalCount", taxCalculations.size());
            response.put("totalPages", 1);
            response.put("currentPage", 0);
            response.put("size", taxCalculations.size());

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("❌ 세금 계산 목록 조회 실패: {}", e.getMessage(), e);
            throw ServerErrorResponses.propagate(e);
        }
    }

    /**
     * 세금 계산 항목 생성
     */
    @PostMapping("/tax/calculations")
    public ResponseEntity<Map<String, Object>> createTaxCalculation(
            @RequestBody Map<String, Object> taxData, HttpSession session) {
        try {
            log.info("🔍 세금 계산 항목 생성");

            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "로그인이 필요합니다.");
                return ResponseEntity.status(401).body(response);
            }

            if (!currentUser.getRole().isAdmin()) {
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "세금 관리 권한이 없습니다.");
                return ResponseEntity.status(403).body(response);
            }

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("message", "세금 계산 항목이 생성되었습니다.");
            response.put("data", taxData);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("❌ 세금 계산 항목 생성 실패: {}", e.getMessage(), e);
            throw ServerErrorResponses.propagate(e);
        }
    }


    /**
     * 관리자용 상담일지 목록 조회.
     *
     * <p>P0 핫픽스 (2026-05-29): {@code startDate}/{@code endDate} 쿼리 파라미터를 추가하여
     * 백엔드 단에서 기간 필터를 적용한다. 또한 본 엔드포인트에 한해 페이지 크기 캡을
     * {@link #ADMIN_CONSULTATION_RECORDS_MAX_PAGE_SIZE}(200) 로 상향하여
     * {@link PaginationUtils#MAX_PAGE_SIZE}(50) 캡으로 인한 과거 데이터 미노출 회귀를 방지한다.
     * 참고: {@code docs/project-management/2026-05-29/CONSULTATION_LOG_VIEW_APRIL_MISSING_DEBUG.md}.</p>
     *
     * @param consultantId 상담사 ID (nullable)
     * @param clientId 내담자 ID (nullable)
     * @param startDate 세션 일자 시작 (ISO-8601, nullable)
     * @param endDate 세션 일자 종료 (ISO-8601, nullable)
     * @param page 페이지 번호 (0-base)
     * @param size 페이지 크기 (1~200, 초과 시 200 으로 캡)
     * @param session HTTP 세션 (현재 사용자/테넌트 추출)
     * @return 페이징된 상담일지 목록
     */
    @GetMapping("/consultation-records")
    public ResponseEntity<Map<String, Object>> getConsultationRecords(
            @RequestParam(required = false) Long consultantId,
            @RequestParam(required = false) Long clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Boolean sessionCompleted,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String matchedClientIds,
            @RequestParam(required = false) String timelineSort,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            HttpSession session) {
        try {
            log.info("📝 관리자용 상담일지 목록 조회 - 상담사 ID: {}, 내담자 ID: {}, 기간: {}~{}, page={}, size={}",
                    consultantId, clientId, startDate, endDate, page, size);

            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                return ResponseEntity.status(401)
                        .body(Map.of("success", false, "message", "로그인이 필요합니다."));
            }

            if (!roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(currentUser.getRole())) {
                return ResponseEntity.status(403)
                        .body(Map.of("success", false, "message", "관리자 권한이 필요합니다."));
            }

            String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                tenantId = SessionUtils.getTenantId(session);
            }
            if (tenantId == null && currentUser.getTenantId() != null) {
                tenantId = currentUser.getTenantId();
            }
            if (tenantId != null && !tenantId.isEmpty()) {
                com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
            }

            int validPage = Math.max(0, page);
            int validSize = Math.min(Math.max(1, size), ADMIN_CONSULTATION_RECORDS_MAX_PAGE_SIZE);
            if (size > ADMIN_CONSULTATION_RECORDS_MAX_PAGE_SIZE) {
                log.warn("⚠️ 어드민 상담일지 조회 페이지 크기 캡 적용: 요청값={}, 제한값={}",
                        size, validSize);
            }
            Pageable pageable = PageRequest.of(validPage, validSize);

            ConsultationLogGroupMode groupMode = ConsultationLogGroupMode.from(consultantId, clientId);
            Page<ConsultationRecord> consultationRecords;
            ConsultationLogGroupSummaryResponse groupSummary;
            ConsultationLogTimelineBoundaryResponse timelineBoundary = null;
            if (groupMode == ConsultationLogGroupMode.NONE) {
                consultationRecords = consultationRecordService.getConsultationRecordsForLogView(
                        consultantId, clientId, startDate, endDate, sessionCompleted, keyword,
                        matchedClientIds, pageable);
                groupSummary = ConsultationLogGroupSummaryResponse.none();
            } else {
                ConsultationLogGroupedPage grouped = consultationRecordService.getGroupedConsultationLogPage(
                        consultantId, clientId, startDate, endDate, sessionCompleted, keyword,
                        matchedClientIds, pageable, ConsultationLogTimelineSort.from(timelineSort));
                consultationRecords = grouped.getPage();
                groupSummary = grouped.getSummary();
                timelineBoundary = grouped.getBoundary();
            }

            // 본문은 단건 상세에서만. 내담자·상담사 표시명은 목록 메타로, 같은 테넌트를 한 번에 채운다.
            List<ConsultationRecord> pageContent = consultationRecords.getContent();
            Map<Long, String> resolvedNames = consultationRecordPersonNameResolver
                    .resolveForRecords(tenantId, pageContent);
            Map<Long, String> displayNames = resolvedNames != null ? resolvedNames : Map.of();
            List<ConsultationRecordListItemResponse> metaItems = pageContent.stream()
                    .map(record -> ConsultationRecordListItemResponse.fromEntity(
                            record,
                            ConsultationRecordPersonNameResolver.nameOrNull(displayNames, record.getClientId()),
                            ConsultationRecordPersonNameResolver.nameOrNull(displayNames, record.getConsultantId())))
                    .toList();

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", metaItems);
            response.put("totalCount", consultationRecords.getTotalElements());
            response.put("totalPages", consultationRecords.getTotalPages());
            response.put("currentPage", consultationRecords.getNumber());
            response.put("size", consultationRecords.getSize());
            response.put("groupSummary", groupSummary);
            response.put("timelineBoundary", timelineBoundary);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            return ServerErrorResponses.internalError("관리자용 상담일지 목록 조회 실패", e);
        }
    }

    /**
     * 관리자용 상담일지 상세 조회.
     *
     * <p>공용 가드 {@link ConsultationRecordAccessGuard#requireReadAccess} 로 판정한다(작성 상담사 본인 또는
     * 같은 테넌트 관리자 계열). 거부는 403/401 로 그대로 위임한다.</p>
     *
     * @param recordId 상담일지 ID
     * @param session HTTP 세션
     * @return 상담일지 상세
     */
    @GetMapping("/consultation-records/{recordId}")
    public ResponseEntity<Map<String, Object>> getConsultationRecord(@PathVariable Long recordId,
            HttpSession session) {
        try {
            log.info("📝 관리자용 상담일지 상세 조회 - 기록 ID: {}", recordId);

            ConsultationRecord record = consultationRecordAccessGuard.requireReadAccess(session, recordId);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", record);

            return ResponseEntity.ok(response);

        } catch (org.springframework.security.access.AccessDeniedException
                | com.coresolution.consultation.exception.UnauthorizedException e) {
            throw e;
        } catch (Exception e) {
            return ServerErrorResponses.internalError("관리자용 상담일지 상세 조회 실패", e);
        }
    }

    /**
     * 관리자용 상담일지 수정.
     *
     * <p>공용 가드 {@link ConsultationRecordAccessGuard#requireWriteAccess} 로 판정한다(작성 상담사 본인 또는
     * 같은 테넌트 관리자 계열). 거부는 403/401 로 그대로 위임한다. 실제 수정자는 {@code updated_by_*} 와
     * 수정 감사(바뀐 필드명만)에 남는다.</p>
     *
     * @param recordId   상담일지 ID
     * @param recordData 수정 본문
     * @param session    HTTP 세션
     * @return 수정된 상담일지
     */
    @PutMapping("/consultation-records/{recordId}")
    public ResponseEntity<Map<String, Object>> updateConsultationRecord(@PathVariable Long recordId,
            @RequestBody Map<String, Object> recordData, HttpSession session) {
        try {
            log.info("📝 관리자용 상담일지 수정 - 기록 ID: {}", recordId);

            ConsultationRecordWriter writer = consultationRecordAccessGuard.requireWriteAccess(session, recordId);
            com.coresolution.consultation.entity.ConsultationRecord updatedRecord =
                    consultationRecordService.updateConsultationRecord(recordId, recordData, writer);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("message", "상담일지가 성공적으로 수정되었습니다.");
            response.put("data", updatedRecord);

            return ResponseEntity.ok(response);

        } catch (com.coresolution.consultation.exception.ValidationException
                | IllegalArgumentException
                | org.springframework.security.access.AccessDeniedException
                | com.coresolution.consultation.exception.UnauthorizedException e) {
            throw e;
        } catch (Exception e) {
            return ServerErrorResponses.internalError("관리자용 상담일지 수정 실패", e);
        }
    }

    /**
     * 관리자용 상담일지 삭제.
     *
     * <p>회기수({@code sessionNumber})와 대상 일정({@code consultationId})은 쿼리 파라미터 필수.
     * 누락·불일치 시 4xx.</p>
     *
     * <p>존재 여부를 보기 전에 공용 가드 {@link ConsultationRecordAccessGuard#requireDeleteAccess} 로 판정한다
     * (작성 상담사 본인 또는 같은 테넌트 관리자, 사무원 제외). 권한이 없으면 일지가 없어도 있어도 같은 403 이고
     * 서비스는 호출하지 않는다.</p>
     *
     * @param recordId 삭제 대상 상담일지 ID
     * @param consultationId 의도한 Schedule.id
     * @param sessionNumber 의도한 회기수
     * @param session HTTP 세션
     * @return 삭제 결과
     */
    @DeleteMapping("/consultation-records/{recordId}")
    public ResponseEntity<Map<String, Object>> deleteConsultationRecord(@PathVariable Long recordId,
            @RequestParam Long consultationId,
            @RequestParam Integer sessionNumber,
            HttpSession session) {
        log.info("📝 관리자용 상담일지 삭제 - 기록 ID: {}, consultationId={}, sessionNumber={}",
                recordId, consultationId, sessionNumber);
        consultationRecordAccessGuard.requireDeleteAccess(session, recordId);

        try {
            consultationRecordService.deleteConsultationRecord(recordId, consultationId, sessionNumber);

            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("message", "상담일지가 성공적으로 삭제되었습니다.");

            return ResponseEntity.ok(response);

        } catch (com.coresolution.consultation.exception.ValidationException
                | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            return ServerErrorResponses.internalError("관리자용 상담일지 삭제 실패", e);
        }
    }

    /**
     * 중복 매칭 조회
     */
    @GetMapping("/duplicate-mappings")
    public ResponseEntity<ApiResponse<Map<String, Object>>> findDuplicateMappings(
            HttpSession session) {
        log.info("🔍 중복 매칭 조회");

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        if (!roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(currentUser.getRole())) {
            throw new org.springframework.security.access.AccessDeniedException("관리자 권한이 필요합니다.");
        }

        List<Map<String, Object>> duplicates = adminService.findDuplicateMappings();

        Map<String, Object> data = new HashMap<>();
        data.put("duplicates", duplicates);
        data.put("count", duplicates.size());

        return success(data);
    }

    /**
     * /** 중복 매칭 통합
     */
    @PostMapping("/merge-duplicate-mappings")
    public ResponseEntity<ApiResponse<Map<String, Object>>> mergeDuplicateMappings(
            HttpSession session) {
        log.info("🔄 중복 매칭 통합 시작");

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        if (!roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(currentUser.getRole())) {
            throw new org.springframework.security.access.AccessDeniedException("관리자 권한이 필요합니다.");
        }

        Map<String, Object> result = adminService.mergeDuplicateMappings();

        return success(result);
    }

    /**
     * 관리자용 상담사 평가 통계 조회
     */
    @GetMapping("/consultant-rating-stats")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultantRatingStatistics(
            HttpSession session) {
        log.info("💖 관리자 평가 통계 조회 요청");

        User currentUser = clientPathAccessGuard.requireTenantManagerForRead(session);

        // 표준화 원칙: SessionUtils.getTenantId() 사용 (세션 → User 객체 순서로 확인)
        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}, 역할: {}", currentUser.getId(),
                    EmailLogMasking.maskForLog(currentUser.getEmail()), currentUser.getRole());
            String errorMessage = String.format("테넌트 정보가 없습니다. 사용자 ID: %d, 역할: %s. 관리자에게 문의하세요.",
                    currentUser.getId(), currentUser.getRole());
            throw new IllegalArgumentException(errorMessage);
        }

        log.info("👤 현재 사용자: {} (역할: {}, tenantId: {})", currentUser.getUserId(),
                currentUser.getRole(), tenantId);

        // TenantContextHolder에 tenantId 설정 (서비스에서 getRequiredTenantId() 사용을 위해)
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        // 표준화 2025-12-08: branchCode 제거, tenantId 기반으로만 조회
        Map<String, Object> statistics = consultantRatingService.getAdminRatingStatistics();

        log.info("✅ 관리자 평가 통계 조회 완료: tenantId={}", tenantId);

        return success(statistics);
    }


    /**
     * 상담사 전문분야 업데이트
     */
    @PutMapping("/consultants/{consultantId}/specialty")
    public ResponseEntity<Map<String, Object>> updateConsultantSpecialty(
            @PathVariable Long consultantId, @RequestBody Map<String, String> request,
            HttpSession session) {
        try {
            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "인증이 필요합니다."));
            }

            if (!dynamicPermissionService.hasPermission(currentUser, "CONSULTANT_MANAGE")) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "상담사 관리 권한이 없습니다."));
            }

            String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                tenantId = SessionUtils.getTenantId(session);
            }
            if (tenantId == null || tenantId.isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("success", false, "message", "테넌트 정보가 없습니다."));
            }
            com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

            String specialty = request.get("specialty");
            if (specialty == null || specialty.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("success", false, "message", "전문분야를 입력해주세요."));
            }

            User consultant = userRepository.findByTenantIdAndId(tenantId, consultantId).orElse(null);
            if (consultant == null) {
                return ResponseEntity.notFound().build();
            }

            consultant.setSpecialty(specialty.trim());
            userService.save(consultant);

            return ResponseEntity.ok(Map.of("success", true, "message", "상담사 전문분야가 업데이트되었습니다."));

        } catch (Exception e) {
            return ServerErrorResponses.internalError("상담사 전문분야 업데이트 실패", e);
        }
    }

    /**
     * 전문분야 통계 조회 (통합 상담사 데이터 사용, 지점별 필터링 + 삭제 제외)
     */
    @GetMapping("/statistics/specialty")
    public ResponseEntity<Map<String, Object>> getSpecialtyStatistics(HttpSession session) {
        try {
            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "인증이 필요합니다."));
            }

            if (!dynamicPermissionService.hasPermission(currentUser, "CONSULTANT_MANAGE")) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY));
            }

            List<Map<String, Object>> consultantsList =
                    consultantStatsService.getAllConsultantsWithStats();

            long totalConsultants = consultantsList.size();
            long specialtySet = 0;
            Set<String> specialtyTypesSet = new HashSet<>();

            for (Map<String, Object> item : consultantsList) {
                Map<String, Object> consultantMap = (Map<String, Object>) item.get("consultant");
                if (consultantMap != null) {
                    String specialty = (String) consultantMap.get("specialty");
                    String specialization = (String) consultantMap.get("specialization");

                    if ((specialty != null && !specialty.trim().isEmpty())
                            || (specialization != null && !specialization.trim().isEmpty())) {
                        specialtySet++;
                    }

                    if (specialty != null && !specialty.trim().isEmpty()) {
                        specialtyTypesSet.add(specialty.trim());
                    }
                    if (specialization != null && !specialization.trim().isEmpty()) {
                        String[] specialties = specialization.split(",");
                        for (String s : specialties) {
                            if (!s.trim().isEmpty()) {
                                specialtyTypesSet.add(s.trim());
                            }
                        }
                    }
                }
            }

            long specialtyTypes = specialtyTypesSet.size();

            Map<String, Object> statistics = Map.of("totalConsultants", totalConsultants,
                    "specialtySet", specialtySet, "specialtyTypes", specialtyTypes);

            return ResponseEntity
                    .ok(Map.of("success", true, "data", statistics, "message", "전문분야 통계 조회 완료"));

        } catch (Exception e) {
            return ServerErrorResponses.internalError("전문분야 통계 조회 실패", e);
        }
    }

    /**
     * 반복 지출 목록 조회
     */
    @GetMapping("/recurring-expenses")
    @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_VIEW)
    public ResponseEntity<Map<String, Object>> getRecurringExpenses(HttpSession session) {
        try {
            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "인증이 필요합니다."));
            }

            if (!dynamicPermissionService.hasPermission(
                    currentUser, ErpRestrictedPermissions.FINANCIAL_VIEW)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "재무 조회 권한이 없습니다."));
            }

            List<Map<String, Object>> expenses = new ArrayList<>();

            return ResponseEntity.ok(Map.of("success", true, "data", expenses, "count",
                    expenses.size(), "message", "반복 지출 목록 조회 완료"));

        } catch (Exception e) {
            return ServerErrorResponses.internalError("반복 지출 목록 조회 실패", e);
        }
    }

    /**
     * 반복 지출 통계 조회
     */
    @GetMapping("/statistics/recurring-expenses")
    @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_VIEW)
    public ResponseEntity<Map<String, Object>> getRecurringExpenseStatistics(HttpSession session) {
        try {
            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "인증이 필요합니다."));
            }

            if (!dynamicPermissionService.hasPermission(
                    currentUser, ErpRestrictedPermissions.FINANCIAL_VIEW)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "재무 조회 권한이 없습니다."));
            }

            Map<String, Object> statistics = Map.of("totalExpenses", 0, "totalAmount", 0,
                    "monthlyAmount", 0, "activeExpenses", 0);

            return ResponseEntity
                    .ok(Map.of("success", true, "data", statistics, "message", "반복 지출 통계 조회 완료"));

        } catch (Exception e) {
            return ServerErrorResponses.internalError("반복 지출 통계 조회 실패", e);
        }
    }

    /**
     * 지출 카테고리 목록 조회
     */
    @GetMapping("/expense-categories")
    @PreAuthorize(PermissionExpressionConstants.HAS_FINANCIAL_VIEW)
    public ResponseEntity<Map<String, Object>> getExpenseCategories(HttpSession session) {
        try {
            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "인증이 필요합니다."));
            }

            if (!dynamicPermissionService.hasPermission(
                    currentUser, ErpRestrictedPermissions.FINANCIAL_VIEW)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "재무 조회 권한이 없습니다."));
            }

            List<Map<String, Object>> categories = new ArrayList<>();

            return ResponseEntity.ok(Map.of("success", true, "data", categories, "count",
                    categories.size(), "message", "지출 카테고리 목록 조회 완료"));

        } catch (Exception e) {
            return ServerErrorResponses.internalError("지출 카테고리 목록 조회 실패", e);
        }
    }

    /**
     * 상담 이력 조회
     */
    @GetMapping("/consultations")
    public ResponseEntity<Map<String, Object>> getConsultations(
            @RequestParam(required = false) Long consultantId,
            @RequestParam(required = false) Long clientId, HttpSession session) {
        try {
            log.info("🔍 상담 이력 조회 요청 - 상담사ID: {}, 내담자ID: {}", consultantId, clientId);

            User currentUser = SessionUtils.getCurrentUser(session);
            if (currentUser == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("success", false, "message", "인증이 필요합니다."));
            }

            com.coresolution.consultation.constant.UserRole userRole = currentUser.getRole();
            // STAFF == ADMIN 동등(1.0.5): 상담 이력 조회는 STAFF 도 허용
            boolean hasAdminRole = userRole != null && (userRole.isAdmin() || userRole.isStaff());
            boolean hasPermission =
                    dynamicPermissionService.hasPermission(currentUser, "ADMIN_CONSULTATION_VIEW");

            if (!hasAdminRole && !hasPermission) {
                log.warn("⚠️ 상담 이력 조회 권한 없음: user={}, role={}", currentUser.getId(),
                        currentUser.getRole());
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("success", false, "message", "상담 이력 조회 권한이 없습니다."));
            }

            // 테넌트 필수: getAllClientsWithStats()와 동일하게 Controller에서 명시 설정 (상담 이력 0건 버그 방지)
            String tenantId = SessionUtils.getTenantId(session);
            if (tenantId == null || tenantId.isEmpty()) {
                log.error("❌ 상담 이력 조회 실패: tenantId가 필수입니다. 사용자 ID: {}, 이메일: {}", currentUser.getId(),
                        EmailLogMasking.maskForLog(currentUser.getEmail()));
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("success", false, "message", "테넌트 정보가 없습니다. 관리자에게 문의하세요."));
            }
            com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

            Pageable pageable = Pageable.ofSize(100); // 최대 100개
            Page<ConsultationRecord> consultationRecords = consultationRecordService
                    .getConsultationRecords(consultantId, clientId, pageable);

            List<Map<String, Object>> consultations =
                    consultationRecords.getContent().stream().map(record -> {
                        Map<String, Object> consultation = new HashMap<>();
                        consultation.put("id", record.getId());
                        consultation.put("consultantId", record.getConsultantId());
                        consultation.put("clientId", record.getClientId());
                        consultation.put("sessionDate", record.getSessionDate());
                        consultation.put("sessionNumber", record.getSessionNumber());
                        consultation.put("sessionDurationMinutes",
                                record.getSessionDurationMinutes());
                        consultation.put("progressScore", record.getProgressScore());
                        consultation.put("riskAssessment", record.getRiskAssessment());
                        consultation.put("clientCondition", record.getClientCondition());
                        consultation.put("mainIssues", record.getMainIssues());
                        consultation.put("interventionMethods", record.getInterventionMethods());
                        consultation.put("clientResponse", record.getClientResponse());
                        consultation.put("consultantObservations",
                                record.getConsultantObservations());
                        consultation.put("consultantAssessment", record.getConsultantAssessment());
                        consultation.put("isSessionCompleted", record.getIsSessionCompleted());
                        consultation.put("createdAt", record.getCreatedAt());
                        consultation.put("updatedAt", record.getUpdatedAt());
                        return consultation;
                    }).collect(Collectors.toList());

            log.info("✅ 상담 이력 조회 완료 - 조회된 건수: {}", consultations.size());

            return ResponseEntity.ok(Map.of("success", true, "data", consultations, "count",
                    consultations.size(), "totalElements", consultationRecords.getTotalElements(),
                    "message", "상담 이력 조회 완료"));
        } catch (Exception e) {
            return ServerErrorResponses.internalError("상담 이력 조회 중 오류 발생", e);
        }
    }

    /**
     * 현재 테넌트에 기본 공통코드 추가 (기존 테넌트용) POST /api/v1/admin/initialize-default-codes
     */
    @PostMapping("/initialize-default-codes")
    public ResponseEntity<ApiResponse<Map<String, Object>>> initializeDefaultCodes(
            HttpSession session) {
        opsAccessGuard.requireHqOps();
        log.info("📋 현재 테넌트 기본 공통코드 추가 요청");

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }

        // 관리자 권한 확인
        if (!SessionUtils.isAdmin(session)) {
            throw new org.springframework.security.access.AccessDeniedException("관리자 권한이 필요합니다.");
        }

        String tenantId = SessionUtils.getTenantId(session);
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalArgumentException("테넌트 ID가 없습니다. 로그인 상태를 확인해주세요.");
        }

        try {
            String createdBy = currentUser.getId().toString();
            int addedCount =
                    ((com.coresolution.core.service.impl.OnboardingServiceImpl) onboardingService)
                            .addDefaultTenantCommonCodes(tenantId, createdBy);

            Map<String, Object> result = new HashMap<>();
            result.put("tenantId", tenantId);
            result.put("addedCount", addedCount);
            result.put("message", String.format("기본 공통코드 %d개가 추가되었습니다.", addedCount));

            log.info("✅ 기본 공통코드 추가 완료: tenantId={}, addedCount={}", tenantId, addedCount);
            return success(result);
        } catch (Exception e) {
            log.error("❌ 기본 공통코드 추가 실패: tenantId={}, error={}", tenantId, e.getMessage(), e);
            throw new RuntimeException("기본 공통코드 추가 중 오류가 발생했습니다: " + e.getMessage(), e);
        }
    }
}

