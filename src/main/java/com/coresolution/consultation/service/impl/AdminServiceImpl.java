package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.service.support.ConsultationPackageUsageTypeResolver;
import com.coresolution.consultation.service.support.MonthlySubscriptionBookingGuard;
import com.coresolution.consultation.service.support.MonthlySubscriptionPlanResolver;
import com.coresolution.consultation.util.DashboardTrendPeriodUtils;
import com.coresolution.consultation.util.MappingZeroChargeActivation;
import com.coresolution.consultation.util.ConsultationsByDayOfWeekUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.coresolution.consultation.service.MonthlySubscriptionDeferredStartService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundCalculator;
import com.coresolution.consultation.util.MonthlySubscriptionPlan;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.util.StatusCodeHelper;
import com.coresolution.consultation.constant.ClientEngagementTypeConstants;
import com.coresolution.consultation.constant.ClientInstitutionLinkBinder;
import com.coresolution.consultation.constant.ClientRegistrationConstants;
import com.coresolution.consultation.constant.InstitutionLinkConstants;
import com.coresolution.consultation.constant.MappingStatusConstants;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.ClientVisibilityPolicy;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminMappingCreateDuplicateWindowConstants;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.constant.userprofile.UserProfileServiceUserFacingMessages;
import com.coresolution.consultation.dto.AdminListPageResult;
import com.coresolution.consultation.dto.ClientRegistrationRequest;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.MappingPackageErpSyncPlan;
import com.coresolution.consultation.dto.ConsultantClientMappingResponse;
import com.coresolution.consultation.dto.ConsultantRegistrationRequest;
import com.coresolution.consultation.dto.ConsultationsByDayOfWeekResponse;
import com.coresolution.consultation.dto.NewClientMonthlyItemResponse;
import com.coresolution.consultation.dto.NewClientsStatisticsResponse;
import com.coresolution.consultation.dto.MappingStatusCloseResponse;
import com.coresolution.consultation.dto.PartialRefundPreviewResponse;
import com.coresolution.consultation.dto.PendingPaymentPackageUpdateRequest;
import com.coresolution.consultation.dto.WeeklyReservationDayItemResponse;
import com.coresolution.consultation.dto.WeeklyReservationStatusItemResponse;
import com.coresolution.consultation.dto.WeeklyReservationsResponse;
import com.coresolution.consultation.dto.ResolvedProfessionalRegistration;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.FinancialTransactionRequest;
import com.coresolution.consultation.dto.StaffRegistrationRequest;
import com.coresolution.consultation.dto.shop.ShopOrderIncomeClaim;
import com.coresolution.consultation.entity.Branch;
import com.coresolution.consultation.entity.Client;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.Consultant;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.InstitutionLinkContract;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.CardMerchantFeeConstants;
import com.coresolution.consultation.constant.PaymentConstants;
import com.coresolution.consultation.constant.PaymentMethodSsotConstants;
import com.coresolution.consultation.constant.ShopClientOrderStatus;
import com.coresolution.consultation.constant.ShopSessionCountConstants;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.entity.ShopClientOrder;
import com.coresolution.consultation.entity.ShopClientOrderLine;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.exception.AdminDeleteBlockedException;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.exception.MappingAlreadyProcessedException;
import com.coresolution.consultation.exception.MappingErpSyncFailedException;
import com.coresolution.consultation.exception.RefundLedgerNotRecordedException;
import com.coresolution.consultation.service.AdminRequestIdempotencyService;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.PartnerInstitutionRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultantRatingRepository;
import com.coresolution.consultation.repository.ConsultantRepository;
import com.coresolution.consultation.repository.ConsultantSalaryProfileRepository;
import com.coresolution.consultation.repository.InstitutionLinkContractRepository;
import com.coresolution.consultation.repository.PaymentRepository;
import com.coresolution.consultation.repository.ShopClientOrderLineRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.statistics.ConsultationCompletionCountIndex;
import com.coresolution.consultation.service.AmountManagementService;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.BranchService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.consultation.service.ConsultantAvailabilityService;
import com.coresolution.consultation.service.ConsultantRatingService;
import com.coresolution.consultation.service.ConsultantStatsService;
import com.coresolution.consultation.service.ClientStatsService;
import com.coresolution.consultation.service.ConsultationMessageService;
import com.coresolution.consultation.service.MappingSettlementNotificationHelper;
import com.coresolution.consultation.service.MappingSettlementScenario;
import com.coresolution.consultation.service.PaymentMethodSsotService;
import com.coresolution.consultation.service.erp.financial.CardMerchantFeeResolutionService;
import com.coresolution.consultation.service.erp.financial.FinancialTransactionService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.PasswordResetService;
import com.coresolution.consultation.service.ProfessionalProviderTypeService;
import com.coresolution.consultation.service.RealTimeStatisticsService;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.SalaryLateSessionAutoSyncService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.consultation.service.StoredProcedureService;
import com.coresolution.consultation.constant.LifecycleState;
import com.coresolution.consultation.dto.lifecycle.Actor;
import com.coresolution.consultation.service.UserLifecycleService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.service.support.ClientEventWriteSupport;
import com.coresolution.consultation.service.support.ConsultationDepositIncomeLedger;
import com.coresolution.consultation.service.support.MergedPackageDisplayResolver;
import com.coresolution.consultation.service.support.MergedPackageDisplayResolver.MergedPackageDisplay;
import com.coresolution.consultation.service.support.DeferredExternalCalls;
import com.coresolution.consultation.dto.PaymentSource;
import com.coresolution.consultation.entity.Payment;
import com.coresolution.consultation.util.CardMerchantFeeFromPaymentJsonUtil;
import com.coresolution.consultation.util.ClientPaymentHistorySsotUtils;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.consultation.util.FreelanceWithholdingTaxUtil;
import com.coresolution.consultation.util.LoginIdentifierUtils;
import com.coresolution.consultation.util.MappingPartialRefundLedger;
import com.coresolution.consultation.util.MappingSessionCountInvariant;
import com.coresolution.consultation.util.PaymentSourceResolver;
import com.coresolution.consultation.util.TaxCalculationUtil;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.util.PhoneLogMasking;
import com.coresolution.consultation.util.ProfileImageUrlGuard;
import com.coresolution.consultation.util.RrnValidationUtil;
import com.coresolution.consultation.util.ScheduleCancelLinkedMappingReopen;
import com.coresolution.consultation.util.ShopOrderLineDisplaySsot;
import com.coresolution.consultation.util.VehiclePlateText;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.service.impl.BaseTenantAwareService;
import com.coresolution.core.domain.UserRoleAssignment;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.TenantRole;
import com.coresolution.core.repository.UserRoleAssignmentRepository;
import com.coresolution.core.repository.TenantRoleRepository;
import com.coresolution.core.service.UserRoleQueryService;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import com.coresolution.core.security.PasswordService;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import java.math.BigDecimal;
import org.hibernate.Hibernate;
import com.coresolution.consultation.service.ScheduleAutoCompleteService;
import com.coresolution.consultation.service.support.TemporaryPasswordGenerator;
import com.coresolution.consultation.util.ServerErrorResponses;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AdminServiceImpl extends BaseTenantAwareService implements AdminService {

    /**
     * Path B fulfill/heal — {@link #ensureConsultationDepositIncome} 호출 동안만 유효한 claim.
     * create/heal/display/attribution 이 동일 주문 SSOT 를 쓰도록 ThreadLocal 로 전달.
     */
    private static final ThreadLocal<ShopOrderIncomeClaim> DEPOSIT_INCOME_CLAIM =
            new ThreadLocal<>();

    /**
     * 환불 이력/통계 조회 대상 financial_transactions.subcategory 값 집합.
     *
     * <p>P0 hotfix 2026-05-29 (옵션 A): 기존 코드는 partial 분기에서
     * "CONSULTATION_PARTIAL_REFUND" 단일 값만 조회하여 "CONSULTATION_REFUND" (전체환불)
     * 가 어느 분기에도 카운팅되지 않는 결함(H11)을 보유했다. 두 값을 모두 한 번에
     * 조회하도록 IN 절로 통합. 매핑 단위 dedup 은 {@link #dedupRefundTransactionsByMapping}
     * 가 수행한다 (CONSULTATION_REFUND 우선, 동일 일자라면 id 가 작은 것 우선).</p>
     *
     * <p>디버그 보고서:
     * docs/project-management/2026-05-29/REFUND_MANAGEMENT_MAY_MISSING_DEBUG.md</p>
     */
    private static final java.util.List<String> REFUND_SUBCATEGORIES =
        java.util.List.of("CONSULTATION_REFUND", "CONSULTATION_PARTIAL_REFUND");

    /** {@link #dedupRefundTransactionsByMapping} 에서 우선순위 비교에 쓰는 전체환불 subcategory 값. */
    private static final String REFUND_SUBCATEGORY_FULL = "CONSULTATION_REFUND";

    /** 전체 환불 FT relatedEntityType (createConsultationRefundTransaction SSOT). */
    private static final String RELATED_ENTITY_TYPE_MAPPING_REFUND = "CONSULTANT_CLIENT_MAPPING_REFUND";

    /** 부분 환불 FT relatedEntityType (createPartialConsultationRefundTransaction SSOT). */
    private static final String RELATED_ENTITY_TYPE_MAPPING_PARTIAL_REFUND =
            "CONSULTANT_CLIENT_MAPPING_PARTIAL_REFUND";

    /** 2번째 이후 부분 환불 FT relatedEntityType 접두사 ({@code 기본_n}). */
    private static final String RELATED_ENTITY_TYPE_MAPPING_PARTIAL_REFUND_SEQ_PREFIX =
            FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_PARTIAL_REFUND_SEQ_PREFIX;

    /**
     * {@link #dedupRefundTransactionsByMapping} 슬롯 키 — 부분 환불 순번 슬롯이 아닌
     * 레거시/전액 환불 relatedEntityType 을 하나로 묶는다 (기존 매핑당 1건 규칙 유지).
     */
    private static final String REFUND_DEDUP_LEGACY_SLOT_KEY = "";

    /**
     * 전액·부분 환불 전표가 같은 금액으로 이 시간(초) 이내에 생성되면 동일 환불 건의 중복 분개(M2)로 본다.
     */
    private static final long REFUND_DUPLICATE_EVENT_WINDOW_SECONDS = 60L;

    private static final java.util.regex.Pattern PARTIAL_REFUND_NOTE_SESSIONS_PATTERN =
            java.util.regex.Pattern.compile(AdminServiceUserFacingMessages.NOTES_PARTIAL_REFUND_SESSIONS_REGEX);

    @Autowired
    private TemporaryPasswordGenerator temporaryPasswordGenerator;

    /**
     * 내담자 타임라인({@code client_event}) 실시간 기록.
     * 생성자 DI 호환 유지용 필드 주입. 단위 테스트에서 빈이 없으면 skip.
     */
    @Autowired(required = false)
    private ClientEventWriteSupport clientEventWriteSupport;

    /** 월 정액 환불액 계산. 생성자 DI 호환 유지용 필드 주입. */
    @Autowired
    private MonthlySubscriptionRefundCalculator monthlySubscriptionRefundCalculator;

    @Autowired
    private com.coresolution.consultation.service.MonthlySubscriptionRefundBasisService monthlySubscriptionRefundBasisService;

    /** 회기권 소진 후 시작하는 월 정액. 생성자 DI 호환 유지용 필드 주입. 단위 테스트에서 빈이 없으면 skip. */
    @Autowired(required = false)
    private MonthlySubscriptionDeferredStartService monthlySubscriptionDeferredStartService;

    private final UserRepository userRepository;
    private final ConsultantRepository consultantRepository;
    private final ClientRepository clientRepository;
    private final ConsultantClientMappingRepository mappingRepository;
    private final ConsultantRatingRepository consultantRatingRepository;
    private final ConsultantRatingService consultantRatingService;
    private final ScheduleRepository scheduleRepository;
    private final ConsultationRecordRepository consultationRecordRepository;
    private final CommonCodeRepository commonCodeRepository;
    private final CommonCodeService commonCodeService;
    private final PasswordService passwordService;
    private final PersonalDataEncryptionUtil encryptionUtil;
    private final ConsultantAvailabilityService consultantAvailabilityService;
    private final ConsultationMessageService consultationMessageService;
    private final BranchService branchService;
    private final NotificationService notificationService;
    private final FinancialTransactionService financialTransactionService;
    /**
     * 생성자 DI 호환 유지. 매핑 ONLINE INCOME fee는 정산 JSON만 사용(요율 fallback 없음).
     * 터미널·일괄 입력 평균요율은 FinancialTransactionServiceImpl 경로.
     */
    @SuppressWarnings("unused")
    private final CardMerchantFeeResolutionService cardMerchantFeeResolutionService;
    private final PaymentMethodSsotService paymentMethodSsotService;
    private final RealTimeStatisticsService realTimeStatisticsService;
    private final FinancialTransactionRepository financialTransactionRepository;
    private final AmountManagementService amountManagementService;
    private final StoredProcedureService storedProcedureService;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final UserRoleQueryService userRoleQueryService;
    private final StatusCodeHelper statusCodeHelper;
    private final UserPersonalDataCacheService userPersonalDataCacheService;
    private final ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;
    private final ConsultantStatsService consultantStatsService;
    private final ClientStatsService clientStatsService;
    private final NotificationChannelPreferenceResolutionService notificationChannelPreferenceResolutionService;
    private final PasswordResetService passwordResetService;
    private final org.springframework.transaction.PlatformTransactionManager transactionManager;
    private final com.coresolution.consultation.service.UserIdGenerator userIdGenerator;
    private final UserService userService;
    private final ConsultantSalaryProfileRepository consultantSalaryProfileRepository;
    private final ScheduleService scheduleService;
    private final SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService;
    private final ProfessionalProviderTypeService professionalProviderTypeService;
    private final MappingSettlementNotificationHelper mappingSettlementNotificationHelper;
    private final BatchNotificationDispatchService batchNotificationDispatchService;
    private final RefundAutoCancelNotificationService refundAutoCancelNotificationService;
    private final UserLifecycleService userLifecycleService;
    private final AdminRequestIdempotencyService adminRequestIdempotencyService;
    private final SalaryTaxRateLookupService salaryTaxRateLookupService;
    private final PartnerInstitutionRepository partnerInstitutionRepository;
    private final InstitutionLinkContractRepository institutionLinkContractRepository;
    private final ShopClientOrderLineRepository shopClientOrderLineRepository;
    /** PG/PortOne Payment 조인 — ONLINE fee(D5)·PaymentSource 판정 */
    private final PaymentRepository paymentRepository;

    @Override
    public User registerConsultant(ConsultantRegistrationRequest request) {
        // 표준화 2025-12-08: 이메일만 입력받고 userId, password, name 자동 생성
        String email = request.getEmail();
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_EMAIL_REQUIRED);
        }
        email = email.trim().toLowerCase();
        
        String tenantId = getTenantIdOrNull();
        if (tenantId == null) {
            log.warn("⚠️ TenantContext에 tenantId가 없습니다. 세션에서 조회 시도...");
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_TENANT_INFO_MISSING);
        }

        ResolvedProfessionalRegistration resolved = professionalProviderTypeService.resolve(
                tenantId, request.getProfessionalTypeCode(), request.getRole());
        UserRole registrationRole = resolved.userRole();
        String professionalProviderTypeCode = resolved.professionalProviderTypeCode();

        // 1. 테넌트별 고유한 userId 자동 생성 (표준화 2025-12-08)
        String userId = userIdGenerator.generateUniqueUserId(email, tenantId);
        log.info("✅ 테넌트별 상담사 사용자 ID 자동 생성 완료: email={}, tenantId={}, userId={}", 
                EmailLogMasking.maskForLog(email), tenantId, userId);
        
        // 요청 비밀번호는 쓰지 않는다. 서버가 임시 비밀번호를 만들고 변경 전 상태로 저장한다.
        String password = generateTempPassword();
        log.info("상담사 임시 비밀번호 생성: email={}", EmailLogMasking.maskForLog(email));
        
        // 3. 이름 자동 생성 (이메일 로컬 파트 또는 기본값 사용) (표준화 2025-12-08)
        String name = request.getName();
        if (name == null || name.trim().isEmpty()) {
            // 이메일 로컬 파트에서 이름 생성
            String localPart = email.split("@")[0];
            name = localPart.replaceAll("[^a-zA-Z0-9가-힣]", "");
            if (name.isEmpty()) {
                name = AdminServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME;
            }
        }
        name = name.trim();
        
        // 기존 비활성화된 상담사 확인 (재활성화)
        Optional<User> existingConsultant = userRepository.findByTenantIdAndUserIdAndIsActive(tenantId, userId, false);
        userService.rejectIfPhoneAlreadyRegistered(request.getPhone(), tenantId,
                existingConsultant.map(User::getId).orElse(null));

        if (existingConsultant.isPresent()) {
            // 기존 상담사 재활성화
            User consultant = existingConsultant.get();
            
            // 개인정보 암호화
            String encryptedName = encryptionUtil.safeEncrypt(name);
            String encryptedEmail = encryptionUtil.safeEncrypt(email);
            String encryptedPhone = null;
            if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
                encryptedPhone = encryptionUtil.safeEncrypt(request.getPhone());
                log.info("🔐 관리자 상담사 등록 시 전화번호 암호화 완료: {}", PhoneLogMasking.maskForLog(request.getPhone()));
            }
            log.info("🔐 관리자 상담사 등록 시 이름, 이메일 암호화 완료");
            
            consultant.setEmail(encryptedEmail);
            // 사용자 입력 비밀번호는 정책 적용, 임시 자동 생성은 정책 미적용
            consultant.setPassword(passwordService.encodeSecret(password));
            consultant.setName(encryptedName); // 자동 생성된 이름 사용
            consultant.setPhone(encryptedPhone);
            consultant.setIsActive(true); // 활성화
            consultant.setIsPasswordChanged(false);
            consultant.setSpecialization(request.getSpecialization());
            consultant.setTenantId(tenantId); // 테넌트 ID 설정
            consultant.setRole(registrationRole);
            consultant.setProfessionalProviderTypeCode(professionalProviderTypeCode);
            applyProfileImageUrlIfPresent(consultant, request.getProfileImageUrl());
            if (consultant instanceof Consultant) {
                Consultant c = (Consultant) consultant;
                c.setCertification(request.getQualifications());
                if (request.getWorkHistory() != null && !request.getWorkHistory().trim().isEmpty()) {
                    c.setWorkHistory(request.getWorkHistory().trim());
                }
                if (request.getVehiclePlate() != null) {
                    String plate = VehiclePlateText.normalizeOrNull(request.getVehiclePlate());
                    c.setVehiclePlate(plate);
                    if (plate != null) {
                        log.info("🚗 상담사 재활성화: 차량번호 저장 (마스킹): {}", maskVehiclePlate(plate));
                    }
                }
            }
            if (request.getGrade() != null && !request.getGrade().trim().isEmpty()) {
                consultant.setGrade(request.getGrade().trim());
            }
            applyRrnAndAddressToUser(consultant, request.getRrnFirst6(), request.getRrnLast1(),
                    request.getAddress(), request.getAddressDetail(), request.getPostalCode());

            User savedConsultant = userRepository.save(consultant);
            
            createUserRoleAssignment(savedConsultant, tenantId, registrationRole);
            
            // 표준화 2025-12-08: 상담사 등록 시 캐시에 복호화 데이터 저장 (성능 최적화)
            try {
                userPersonalDataCacheService.decryptAndCacheUserPersonalData(savedConsultant);
                log.debug("✅ 상담사 개인정보 복호화 캐시 저장 완료: userId={}, tenantId={}", 
                         savedConsultant.getId(), savedConsultant.getTenantId());
            } catch (Exception e) {
                log.warn("⚠️ 상담사 개인정보 캐시 저장 실패 (등록은 계속 진행): userId={}", 
                        savedConsultant.getId(), e);
            }
            
            log.info("✅ 기존 상담사 재활성화 완료: id={}, userId={}, tenantId={}", 
                    savedConsultant.getId(), savedConsultant.getUserId(), savedConsultant.getTenantId());
            
            // 상담사 목록 캐시 무효화 (재활성화 후 목록에 즉시 반영되도록)
            try {
                consultantStatsService.evictAllConsultantStatsCache();
                log.debug("✅ 상담사 목록 캐시 무효화 완료: tenantId={}", tenantId);
            } catch (Exception e) {
                log.warn("⚠️ 상담사 목록 캐시 무효화 실패 (등록은 계속 진행): tenantId={}", tenantId, e);
            }
            
            // 등록 시 임시 비밀번호 SMS 미발송(정책). 최초 로그인 후 비밀번호 변경.
            return savedConsultant;
        } else {
            // 새로운 상담사 생성
            // 개인정보 암호화
            String encryptedName = encryptionUtil.safeEncrypt(name);
            String encryptedEmail = encryptionUtil.safeEncrypt(email);
            String encryptedPhone = null;
            if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
                encryptedPhone = encryptionUtil.safeEncrypt(request.getPhone());
                log.info("🔐 관리자 상담사 등록 시 전화번호 암호화 완료: {}", PhoneLogMasking.maskForLog(request.getPhone()));
            }
            log.info("🔐 관리자 상담사 등록 시 이름, 이메일 암호화 완료");
            
            Consultant consultant = new Consultant();
            consultant.setUserId(userId); // 자동 생성된 userId 사용
            consultant.setEmail(encryptedEmail);
            // 사용자 입력 비밀번호는 정책 적용, 임시 자동 생성은 정책 미적용
            consultant.setPassword(passwordService.encodeSecret(password));
            consultant.setName(encryptedName); // 자동 생성된 이름 사용
            consultant.setPhone(encryptedPhone);
            consultant.setRole(registrationRole);
            consultant.setIsActive(true);
            consultant.setIsPasswordChanged(false);
            consultant.setTenantId(tenantId); // 테넌트 ID 설정
            consultant.setProfessionalProviderTypeCode(professionalProviderTypeCode);

            consultant.setSpecialty(request.getSpecialization());
            consultant.setCertification(request.getQualifications());
            if (request.getWorkHistory() != null && !request.getWorkHistory().trim().isEmpty()) {
                consultant.setWorkHistory(request.getWorkHistory().trim());
            }
            if (request.getVehiclePlate() != null) {
                String plate = VehiclePlateText.normalizeOrNull(request.getVehiclePlate());
                consultant.setVehiclePlate(plate);
                if (plate != null) {
                    log.info("🚗 상담사 등록: 차량번호 저장 (마스킹): {}", maskVehiclePlate(plate));
                }
            }
            applyProfileImageUrlIfPresent(consultant, request.getProfileImageUrl());
            if (request.getGrade() != null && !request.getGrade().trim().isEmpty()) {
                consultant.setGrade(request.getGrade().trim());
            }
            applyRrnAndAddressToUser(consultant, request.getRrnFirst6(), request.getRrnLast1(),
                    request.getAddress(), request.getAddressDetail(), request.getPostalCode());
            log.info("🔧 상담사 엔티티 생성 완료: userId={}, tenantId={}, specialization={}",
                    consultant.getUserId(), consultant.getTenantId(), consultant.getSpecialty());

            User savedConsultant = userRepository.save(consultant);
            
            log.info("✅ 상담사 등록 성공: id={}, userId={}, tenantId={}", 
                    savedConsultant.getId(), savedConsultant.getUserId(), savedConsultant.getTenantId());
            
            createUserRoleAssignment(savedConsultant, tenantId, registrationRole);
            
            // 표준화 2025-12-08: 상담사 등록 시 캐시에 복호화 데이터 저장 (성능 최적화)
            try {
                userPersonalDataCacheService.decryptAndCacheUserPersonalData(savedConsultant);
                log.debug("✅ 상담사 개인정보 복호화 캐시 저장 완료: userId={}, tenantId={}", 
                         savedConsultant.getId(), savedConsultant.getTenantId());
            } catch (Exception e) {
                log.warn("⚠️ 상담사 개인정보 캐시 저장 실패 (등록은 계속 진행): userId={}", 
                        savedConsultant.getId(), e);
            }
            
            // 상담사 목록 캐시 무효화 (등록 후 목록에 즉시 반영되도록)
            try {
                consultantStatsService.evictAllConsultantStatsCache();
                log.debug("✅ 상담사 목록 캐시 무효화 완료: tenantId={}", tenantId);
            } catch (Exception e) {
                log.warn("⚠️ 상담사 목록 캐시 무효화 실패 (등록은 계속 진행): tenantId={}", tenantId, e);
            }
            
            // 등록 시 임시 비밀번호 SMS 미발송(정책). 최초 로그인 후 비밀번호 변경.
            return savedConsultant;
        }
    }

    @Override
    public Client registerClient(ClientRegistrationRequest request) {
        String tenantId = getTenantIdOrNull();
        if (tenantId == null) {
            log.warn("⚠️ TenantContext에 tenantId가 없습니다. 세션에서 조회 시도...");
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_TENANT_INFO_MISSING);
        }

        String rawEmail = request.getEmail();
        String rawPhone = request.getPhone();
        boolean hasEmail = rawEmail != null && !rawEmail.trim().isEmpty();
        boolean hasPhone = rawPhone != null && !rawPhone.trim().isEmpty();
        if (!hasEmail && !hasPhone) {
            throw new IllegalArgumentException(ClientRegistrationConstants.MSG_EMAIL_OR_PHONE_REQUIRED);
        }

        String normalizedPhoneDigits = null;
        if (hasPhone) {
            normalizedPhoneDigits = LoginIdentifierUtils.normalizeKoreanMobileDigits(rawPhone);
            if (!LoginIdentifierUtils.isValidKoreanMobileDigits(normalizedPhoneDigits)) {
                throw new IllegalArgumentException(ClientRegistrationConstants.MSG_INVALID_PHONE);
            }
            if (userService.existsPhoneDuplicateForPublicSignup(normalizedPhoneDigits, tenantId)) {
                throw new IllegalArgumentException(ClientRegistrationConstants.MSG_DUPLICATE_PHONE);
            }
        }

        String emailPlain;
        if (hasEmail) {
            emailPlain = rawEmail.trim().toLowerCase();
            String encryptedForLookup = encryptionUtil.safeEncrypt(emailPlain);
            if (userRepository.existsByTenantIdAndEmail(tenantId, encryptedForLookup)) {
                throw new IllegalArgumentException(ClientRegistrationConstants.MSG_DUPLICATE_EMAIL);
            }
        } else {
            emailPlain = allocateUniqueSyntheticEmailForClient(normalizedPhoneDigits, tenantId);
        }

        // 1. userId: 이메일 우선, 전화만이면 정규화 번호 기반
        String userId;
        if (hasEmail) {
            userId = userIdGenerator.generateUniqueUserId(emailPlain, tenantId);
        } else {
            userId = userIdGenerator.generateUniqueUserIdFromPhone(normalizedPhoneDigits, tenantId);
        }
        log.info("✅ 내담자 사용자 ID 자동 생성: hasEmail={}, tenantId={}, userId={}", hasEmail, tenantId, userId);

        // 요청 비밀번호는 무시한다. 서버가 항상 임시 비밀번호를 만든다.
        String password = generateTempPassword();
        log.info("내담자 임시 비밀번호 생성");

        // 3. 표시 이름
        String name = request.getName();
        if (name == null || name.trim().isEmpty()) {
            if (hasEmail) {
                String localPart = emailPlain.split("@")[0];
                name = localPart.replaceAll("[^a-zA-Z0-9가-힣]", "");
                if (name.isEmpty()) {
                    name = ClientRegistrationConstants.DEFAULT_CLIENT_DISPLAY_NAME;
                }
            } else {
                name = PhoneLogMasking.maskForLog(normalizedPhoneDigits);
                if (name == null || name.length() < 4) {
                    name = ClientRegistrationConstants.DEFAULT_CLIENT_DISPLAY_NAME;
                }
            }
        }
        name = name.trim();

        // 개인정보 암호화
        String encryptedName = encryptionUtil.safeEncrypt(name);
        String encryptedEmail = encryptionUtil.safeEncrypt(emailPlain);
        String encryptedPhone = null;
        if (hasPhone) {
            encryptedPhone = encryptionUtil.safeEncrypt(normalizedPhoneDigits);
            log.info("🔐 관리자 내담자 등록 시 전화번호 암호화 완료: {}", PhoneLogMasking.maskForLog(normalizedPhoneDigits));
        }
        log.info("🔐 관리자 내담자 등록 시 이름, 이메일 암호화 완료");
        
        // 등록 시 상태 반영: request.getStatus()가 있으면 ACTIVE→true, 그 외→false (없으면 기본 true)
        boolean isActive = true;
        if (request.getStatus() != null && !request.getStatus().trim().isEmpty()) {
            isActive = "ACTIVE".equalsIgnoreCase(request.getStatus().trim());
        }

        // User 엔티티 생성
        // 사용자 입력 비밀번호는 정책 적용, 임시 자동 생성은 정책 미적용
        User clientUser = User.builder()
                .userId(userId)
                .email(encryptedEmail)
                .password(passwordService.encodeSecret(password))
                .name(encryptedName)
                .phone(encryptedPhone)
                .role(UserRole.CLIENT)
                .isActive(isActive)
                .isPasswordChanged(false)
                .branchId(null)
                .branchCode(null)
                .build();

        clientUser.setTenantId(tenantId);
        applyProfileImageUrlIfPresent(clientUser, request.getProfileImageUrl());
        applyRrnAndAddressToUser(clientUser, request.getRrnFirst6(), request.getRrnLast1(),
                request.getAddress(), request.getAddressDetail(), request.getPostalCode());

        if (request.getNotes() != null) {
            clientUser.setNotes(request.getNotes().trim().isEmpty() ? null : request.getNotes().trim());
        }
        if (request.getGrade() != null) {
            String newGrade = request.getGrade().trim().isEmpty() ? null : request.getGrade().trim();
            if (!Objects.equals(clientUser.getGrade(), newGrade)) {
                clientUser.setLastGradeUpdate(LocalDateTime.now());
            }
            clientUser.setGrade(newGrade);
        }
        if (clientUser.getBirthDate() == null && request.getAge() != null) {
            clientUser.setAge(request.getAge());
        }

        // 과거 회기수: NULL = 신규 내담자(외부 이력 없음), 0 이상 정수 = 외부 상담 이력 회기수
        if (request.getPastSessionCount() != null) {
            clientUser.setPastSessionCount(request.getPastSessionCount());
        }

        log.info("🔧 내담자 등록 - User 엔티티 정보: userId={}, email={}, tenantId={}, isActive={}, role={}",
                clientUser.getUserId(), EmailLogMasking.maskForLog(emailPlain), tenantId, clientUser.getIsActive(), clientUser.getRole());

        User savedUser = userRepository.saveAndFlush(clientUser);
        validateClientUserTenantIntegrity(savedUser, tenantId);

        log.info("✅ 내담자 등록 완료 - 저장된 User 정보: id={}, userId={}, tenantId={}, isActive={}, role={}", 
                savedUser.getId(), savedUser.getUserId(), savedUser.getTenantId(), savedUser.getIsActive(), savedUser.getRole());
        
        createUserRoleAssignment(savedUser, tenantId, UserRole.CLIENT);
        
        // 표준화 2025-12-08: 내담자 등록 시 캐시에 복호화 데이터 저장 (성능 최적화)
        try {
            userPersonalDataCacheService.decryptAndCacheUserPersonalData(savedUser);
            log.debug("✅ 내담자 개인정보 복호화 캐시 저장 완료: userId={}, tenantId={}", 
                     savedUser.getId(), savedUser.getTenantId());
        } catch (Exception e) {
            log.warn("⚠️ 내담자 개인정보 캐시 저장 실패 (등록은 계속 진행): userId={}", 
                    savedUser.getId(), e);
        }
        
        // 내담자 목록 캐시 무효화 (등록 후 목록에 즉시 반영되도록)
        try {
            clientStatsService.evictAllClientStatsCache();
            log.debug("✅ 내담자 목록 캐시 무효화 완료: tenantId={}", tenantId);
        } catch (Exception e) {
            log.warn("⚠️ 내담자 목록 캐시 무효화 실패 (등록은 계속 진행): tenantId={}", tenantId, e);
        }
        
        Client client = new Client();
        client.setId(savedUser.getId());
        client.setTenantId(tenantId);
        client.setName(savedUser.getName());
        client.setEmail(savedUser.getEmail());
        client.setPhone(savedUser.getPhone());
        client.setBirthDate(savedUser.getBirthDate());
        client.setGender(savedUser.getGender());
        client.setAddress(savedUser.getAddress());
        client.setAddressDetail(savedUser.getAddressDetail());
        client.setPostalCode(savedUser.getPostalCode());
        String vehiclePlate = VehiclePlateText.normalizeOrNull(request.getVehiclePlate());
        client.setVehiclePlate(vehiclePlate);
        client.setEmergencyContact(encryptOptionalPiiForStorage(request.getEmergencyContact()));
        client.setEmergencyPhone(encryptOptionalPiiForStorage(request.getEmergencyPhone()));
        client.setConsultationPurpose(trimToNull(request.getConsultationPurpose()));
        client.setConsultationHistory(trimToNull(request.getConsultationHistory()));
        applyClientEngagementFields(client, request, true);
        client.setIsDeleted(false);
        client.setCreatedAt(savedUser.getCreatedAt());
        client.setUpdatedAt(savedUser.getUpdatedAt());
        client.setBranchCode(null);
        
        log.info("✅ Client 엔티티 생성 완료: id={}, userId={}, isDeleted={}, isActive={}, tenantId={}", 
                client.getId(), savedUser.getUserId(), client.getIsDeleted(), savedUser.getIsActive(), tenantId);
        if (vehiclePlate != null) {
            log.info("🚗 내담자 등록: 차량번호 저장 (마스킹): {}", maskVehiclePlate(vehiclePlate));
        }

        Client persisted = clientRepository.saveAndFlush(client);
        // 등록 시 임시 비밀번호 SMS 미발송(정책). 최초 로그인 후 비밀번호 변경.
        return persisted;
    }

    /**
     * 내담자 연계 유형·기관 필드를 저장한다. 일반이면 기관 값을 비운다.
     *
     * @param client 내담자 행
     * @param request 등록·수정 요청
     * @param creating 신규 등록이면 유형 기본값(일반)을 강제
     */
    private void applyClientEngagementFields(Client client, ClientRegistrationRequest request, boolean creating) {
        boolean anyField = request.getEngagementType() != null
                || request.getPartnerInstitutionId() != null
                || request.getInstitutionPrepaid() != null
                || request.getInstitutionPrepaidDate() != null
                || request.getInstitutionPrepaidAmount() != null;
        if (!creating && !anyField) {
            return;
        }
        String engagementType = ClientEngagementTypeConstants.normalizeOrThrow(request.getEngagementType());
        if (!ClientEngagementTypeConstants.isInstitutionLink(engagementType)) {
            client.setEngagementType(ClientEngagementTypeConstants.SESSION_TICKET);
            clearClientInstitutionFields(client);
            return;
        }
        if (request.getPartnerInstitutionId() == null) {
            throw new IllegalArgumentException(ClientEngagementTypeConstants.MSG_INSTITUTION_REQUIRED);
        }
        if (request.getInstitutionPrepaid() == null) {
            throw new IllegalArgumentException(ClientEngagementTypeConstants.MSG_PREPAID_REQUIRED);
        }
        if (Boolean.TRUE.equals(request.getInstitutionPrepaid())) {
            if (request.getInstitutionPrepaidDate() == null) {
                throw new IllegalArgumentException(ClientEngagementTypeConstants.MSG_PREPAID_DATE_REQUIRED);
            }
            if (request.getInstitutionPrepaidAmount() == null || request.getInstitutionPrepaidAmount() < 0L) {
                throw new IllegalArgumentException(ClientEngagementTypeConstants.MSG_PREPAID_AMOUNT_REQUIRED);
            }
        }
        String tenantId = client.getTenantId();
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = getTenantIdOrNull();
        }
        ClientInstitutionLinkBinder.bind(
                client,
                request.getPartnerInstitutionId(),
                partnerInstitutionRepository,
                tenantId);
        client.setEngagementType(engagementType);
        client.setInstitutionPrepaid(request.getInstitutionPrepaid());
        if (Boolean.TRUE.equals(request.getInstitutionPrepaid())) {
            client.setInstitutionPrepaidDate(request.getInstitutionPrepaidDate());
            client.setInstitutionPrepaidAmount(request.getInstitutionPrepaidAmount());
        } else {
            client.setInstitutionPrepaidDate(null);
            client.setInstitutionPrepaidAmount(null);
        }
    }

    private void clearClientInstitutionFields(Client client) {
        ClientInstitutionLinkBinder.clear(client);
    }

    private void copyClientEngagementToClient(Client target, Client source) {
        if (target == null || source == null) {
            return;
        }
        target.setEngagementType(source.getEngagementType());
        target.setPartnerInstitutionId(source.getPartnerInstitutionId());
        target.setInstitutionName(source.getInstitutionName());
        target.setInstitutionContactName(source.getInstitutionContactName());
        target.setInstitutionContactPhone(source.getInstitutionContactPhone());
        target.setInstitutionDocumentPhone(source.getInstitutionDocumentPhone());
        target.setInstitutionDocumentEmail(source.getInstitutionDocumentEmail());
        target.setInstitutionPrepaid(source.getInstitutionPrepaid());
        target.setInstitutionPrepaidDate(source.getInstitutionPrepaidDate());
        target.setInstitutionPrepaidAmount(source.getInstitutionPrepaidAmount());
    }

    private void putClientEngagementOnMap(Map<String, Object> target, Client source) {
        if (target == null) {
            return;
        }
        if (source == null) {
            target.put("engagementType", ClientEngagementTypeConstants.SESSION_TICKET);
            return;
        }
        target.put("engagementType", source.getEngagementType() != null
                ? source.getEngagementType()
                : ClientEngagementTypeConstants.SESSION_TICKET);
        target.put("partnerInstitutionId", source.getPartnerInstitutionId());
        target.put("institutionName", source.getInstitutionName());
        target.put("institutionContactName", source.getInstitutionContactName());
        target.put("institutionContactPhone", source.getInstitutionContactPhone());
        target.put("institutionDocumentPhone", source.getInstitutionDocumentPhone());
        target.put("institutionDocumentEmail", source.getInstitutionDocumentEmail());
        target.put("institutionPrepaid", source.getInstitutionPrepaid());
        target.put("institutionPrepaidDate", source.getInstitutionPrepaidDate());
        target.put("institutionPrepaidAmount", source.getInstitutionPrepaidAmount());
    }

    /**
     * 내담자 유형에 맞는 배정 paymentTiming. 교차 배정은 거부한다.
     *
     * @param tenantId 테넌트
     * @param clientId 내담자 ID
     * @param requestedTiming 요청 시점
     * @return 저장할 paymentTiming
     */
    private String resolvePaymentTimingForNewMapping(String tenantId, Long clientId, String requestedTiming) {
        if (clientId == null) {
            return ClientEngagementTypeConstants.resolveAssignmentPaymentTiming(
                    ClientEngagementTypeConstants.SESSION_TICKET, requestedTiming);
        }
        Client client = clientRepository.findByTenantIdAndIdIncludingDeleted(tenantId, clientId)
                .orElse(null);
        String engagementType = client != null
                ? client.getEngagementType()
                : ClientEngagementTypeConstants.SESSION_TICKET;
        return ClientEngagementTypeConstants.resolveAssignmentPaymentTiming(engagementType, requestedTiming);
    }

    @Override
    public User registerStaff(StaffRegistrationRequest request) {
        String email = request.getEmail();
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_EMAIL_REQUIRED);
        }
        email = email.trim().toLowerCase();

        String tenantId = getTenantIdOrNull();
        if (tenantId == null) {
            log.warn("TenantContext에 tenantId가 없습니다.");
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_TENANT_INFO_MISSING);
        }

        String userId = userIdGenerator.generateUniqueUserId(email, tenantId);
        log.info("스태프 사용자 ID 자동 생성: email={}, tenantId={}, userId={}", EmailLogMasking.maskForLog(email), tenantId, userId);

        String password;
        boolean isTempPassword = false;
        if (request.getPassword() != null && !request.getPassword().trim().isEmpty()) {
            password = request.getPassword().trim();
        } else {
            password = generateTempPassword();
            isTempPassword = true;
        }

        String name = request.getName();
        if (name == null || name.trim().isEmpty()) {
            String localPart = email.split("@")[0];
            name = localPart.replaceAll("[^a-zA-Z0-9가-힣]", "");
            if (name.isEmpty()) {
                name = AdminServiceUserFacingMessages.DEFAULT_STAFF_DISPLAY_NAME;
            }
        }
        name = name.trim();

        String encryptedName = encryptionUtil.safeEncrypt(name);
        String encryptedEmail = encryptionUtil.safeEncrypt(email);
        String encryptedPhone = null;
        if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
            String normalizedPhoneDigits = LoginIdentifierUtils.normalizeKoreanMobileDigits(request.getPhone());
            if (!LoginIdentifierUtils.isValidKoreanMobileDigits(normalizedPhoneDigits)) {
                throw new IllegalArgumentException(ClientRegistrationConstants.MSG_INVALID_PHONE);
            }
            if (userService.existsPhoneDuplicate(normalizedPhoneDigits, tenantId, null)) {
                throw new IllegalArgumentException(ClientRegistrationConstants.MSG_DUPLICATE_PHONE);
            }
            encryptedPhone = encryptionUtil.safeEncrypt(normalizedPhoneDigits);
        }

        User staffUser = User.builder()
                .userId(userId)
                .email(encryptedEmail)
                .password(isTempPassword ? passwordService.encodeSecret(password) : passwordService.encodePassword(password))
                .name(encryptedName)
                .phone(encryptedPhone)
                .role(UserRole.STAFF)
                .isActive(true)
                .isPasswordChanged(!isTempPassword)
                .branchId(null)
                .branchCode(null)
                .build();
        staffUser.setTenantId(tenantId);
        applyProfileImageUrlIfPresent(staffUser, request.getProfileImageUrl());
        applyRrnAndAddressToUser(staffUser, request.getRrnFirst6(), request.getRrnLast1(),
                request.getAddress(), request.getAddressDetail(), request.getPostalCode());

        User savedUser = userRepository.save(staffUser);
        createUserRoleAssignment(savedUser, tenantId, UserRole.STAFF);

        try {
            userPersonalDataCacheService.decryptAndCacheUserPersonalData(savedUser);
        } catch (Exception e) {
            log.warn("스태프 개인정보 캐시 저장 실패: userId={}", savedUser.getId(), e);
        }

        log.info("스태프 등록 완료: id={}, userId={}, tenantId={}", savedUser.getId(), savedUser.getUserId(), tenantId);
        return savedUser;
    }

    @Override
    public ConsultantClientMapping createMapping(ConsultantClientMappingCreateRequest dto) {
        return createMappingInternal(dto, false, false);
    }

    @Override
    public ConsultantClientMapping createMappingFromAdmin(ConsultantClientMappingCreateRequest dto) {
        // 동시 관리자 요청을 내담자 단위로 직렬화: 트랜잭션의 첫 조회로 내담자 users 행을 FOR UPDATE 잠금.
        String tenantId = getTenantId();
        userRepository.lockClientRowForMappingCreate(tenantId, dto.getClientId());
        return createMappingInternal(dto, true, false);
    }

    @Override
    public ConsultantClientMapping createSessionPassMappingWithoutAutoTerminate(
            ConsultantClientMappingCreateRequest dto) {
        return createMappingInternal(dto, false, true);
    }

    /**
     * 새 월 정액의 이용 기간을 정하고, 같은 상담사·내담자에게 기간이 겹치는 월 정액이 있으면 거절한다.
     * 내담자 행을 먼저 잠가 같은 내담자의 동시 등록도 한 건만 통과시킨다.
     */
    private void applyMonthlyRefundBasisSnapshot(
            String tenantId, ConsultantClientMappingCreateRequest dto, ConsultantClientMapping mapping) {
        String monthlyCode = monthlySubscriptionRefundBasisService.resolveMonthlyPackageCode(
                tenantId, dto.getPackageCode(), dto.getPackageName());
        String basisCode = monthlySubscriptionRefundBasisService.requireRefundBasisCodeFromMonthlyPackage(
                tenantId, monthlyCode);
        long basisPrice = monthlySubscriptionRefundBasisService.resolveActiveRefundBasisPrice(tenantId, basisCode);
        mapping.setRefundSingleSessionCode(basisCode);
        mapping.setRefundSingleSessionPrice(basisPrice);
    }

    private MonthlySubscriptionPlan resolveMonthlyPlanForNewMapping(
            String tenantId, User consultant, User client, ConsultantClientMappingCreateRequest dto) {
        userRepository.lockClientRowForMappingCreate(tenantId, client.getId());
        MonthlySubscriptionPlan plan = MonthlySubscriptionPlanResolver.resolve(
                mappingRepository, tenantId, consultant.getId(), client.getId(),
                dto.getUsagePeriodStart(), dto.getConsultationWeekday());
        MonthlySubscriptionPlanResolver.requireNoOverlap(mappingRepository, tenantId,
                consultant.getId(), client.getId(), plan);
        return plan;
    }

    /**
     * 내담자에게 회기권이 남아 있으면 대기 월 정액의 임시 계획을 돌려준다.
     */
    private MonthlySubscriptionPlan resolveDeferredMonthlyPlanForNewMapping(
            String tenantId, User consultant, User client, ConsultantClientMappingCreateRequest dto) {
        if (monthlySubscriptionDeferredStartService == null) {
            return null;
        }
        userRepository.lockClientRowForMappingCreate(tenantId, client.getId());
        return monthlySubscriptionDeferredStartService.planDeferredAssignment(tenantId, consultant.getId(),
                client.getId(), dto.getUsagePeriodStart(), dto.getConsultationWeekday()).orElse(null);
    }

    /**
     * 회기권 잔여가 없어졌으면 대기 중인 월 정액의 이용 기간을 확정한다.
     */
    private void confirmDeferredMonthlyStart(ConsultantClientMapping sessionPass) {
        if (monthlySubscriptionDeferredStartService != null) {
            monthlySubscriptionDeferredStartService.confirmAfterSessionPassClosed(getTenantId(), sessionPass);
        }
    }

    /**
     * 상담사 이전·삭제 이전 시 대상 상담사에게 같은 내담자·이용 기간의 월 정액이 겹치지 않는지 확인한다.
     */
    private void requireNoMonthlyOverlapForTransfer(
            String tenantId,
            User targetConsultant,
            User client,
            ConsultantClientMapping sourceMapping) {
        if (!sourceMapping.isMonthlySubscription()
                || sourceMapping.getUsagePeriodStart() == null
                || sourceMapping.getUsagePeriodEnd() == null) {
            return;
        }
        userRepository.lockClientRowForMappingCreate(tenantId, client.getId());
        int anchorDay = sourceMapping.getUsagePeriodAnchorDay() != null
                ? sourceMapping.getUsagePeriodAnchorDay()
                : sourceMapping.getUsagePeriodStart().getDayOfMonth();
        int weekday = sourceMapping.getConsultationWeekday() != null
                ? sourceMapping.getConsultationWeekday()
                : sourceMapping.getUsagePeriodStart().getDayOfWeek().getValue();
        MonthlySubscriptionPlan plan = new MonthlySubscriptionPlan(
                sourceMapping.getUsagePeriodStart(),
                sourceMapping.getUsagePeriodEnd(),
                anchorDay,
                java.time.DayOfWeek.of(weekday),
                MappingSessionCountInvariant.nullToZero(sourceMapping.getTotalSessions()));
        java.util.Set<Long> exclude = sourceMapping.getId() != null
                ? java.util.Set.of(sourceMapping.getId())
                : java.util.Set.of();
        MonthlySubscriptionPlanResolver.requireNoOverlap(
                mappingRepository, tenantId, targetConsultant.getId(), client.getId(), plan, exclude);
    }

    /**
     * 매칭 생성 공통 처리.
     *
     * @param dto                  매칭 생성 요청
     * @param applyDuplicateWindowGuard 짧은 시간창 중복 생성 가드 적용 여부.
     *                             {@code true}이면 호출 전에 {@link #createMappingFromAdmin}에서
     *                             내담자 행 잠금이 선행되어야 레이스 없이 직렬화된다.
     * @param skipAutoTerminateOnNewMapping {@code true}이면 같은 쌍의 기존 회기권을 자동 종료하지 않는다.
     *                             월 정액 연결 온라인 회기권 spawn 전용이다.
     * @return 생성된 매칭
     * @author MindGarden
     * @since 2026-10-14
     */
    private ConsultantClientMapping createMappingInternal(ConsultantClientMappingCreateRequest dto,
            boolean applyDuplicateWindowGuard, boolean skipAutoTerminateOnNewMapping) {
        // 표준화 2025-12-05: tenantId 필터링 필수 (BaseTenantAwareService 상속으로 자동 처리)
        String tenantId = getTenantId();
        User consultant = userRepository.findByTenantIdAndId(tenantId, dto.getConsultantId())
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND));

        User clientUser = userRepository.findByTenantIdAndId(tenantId, dto.getClientId())
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_CLIENT_NOT_FOUND));

        // 표준화 2025-12-06: 브랜치 코드 사용 금지 - branchCode는 null로 설정
        String branchCode = null;

        boolean monthlyPackage = ConsultationPackageUsageTypeResolver.resolve(
                commonCodeRepository, tenantId, dto.getPackageCode(), dto.getPackageName())
                == ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION;
        MonthlySubscriptionPlan deferredMonthlyPlan = monthlyPackage
                ? resolveDeferredMonthlyPlanForNewMapping(tenantId, consultant, clientUser, dto)
                : null;
        MonthlySubscriptionPlan monthlyPlan = deferredMonthlyPlan != null
                ? deferredMonthlyPlan
                : monthlyPackage
                        ? resolveMonthlyPlanForNewMapping(tenantId, consultant, clientUser, dto)
                        : null;
        
        Set<ConsultantClientMapping.MappingStatus> existingLookupStatuses =
                EnumSet.copyOf(ConsultantClientMapping.MappingStatus.AUTO_TERMINATE_ON_NEW_MAPPING);
        existingLookupStatuses.add(ConsultantClientMapping.MappingStatus.ACTIVE);
        List<ConsultantClientMapping> existingMappings = mappingRepository
            .findByTenantIdAndConsultantAndClientAndStatusIn(tenantId, consultant, clientUser, existingLookupStatuses);

        // ACTIVE가 있으면 결제용 PENDING 행을 추가 패키지로 생성하고, 확정(approve) 시 기존 ACTIVE에 회기 합산.
        // 기존 ACTIVE는 TERMINATED/회기 소진하지 않는다 (이중 ACTIVE 금지).
        // 월 정액은 어느 쪽이든 합산하지 않고 항상 따로 배정한다 (다음 기간·회기권과 함께 ACTIVE 가능).
        List<ConsultantClientMapping> activeMappings = existingMappings.stream()
                .filter(m -> m.getStatus() == ConsultantClientMapping.MappingStatus.ACTIVE)
                .collect(Collectors.toList());
        ConsultantClientMapping activeExisting = monthlyPlan != null ? null : activeMappings.stream()
                .filter(m -> !m.isMonthlySubscription())
                .findFirst()
                .orElse(null);
        // spawn 전용 경로(skipAutoTerminateOnNewMapping)는 합산 메모를 남기지 않아 별도 배정으로 활성화한다.
        final boolean isAdditionalPackageAgainstActive =
                !skipAutoTerminateOnNewMapping && activeExisting != null;
        if (isAdditionalPackageAgainstActive) {
            log.info("📦 ACTIVE 매핑 존재 — 추가 패키지 PENDING 생성: activeMappingId={}",
                    activeExisting.getId());
        }

        // ACTIVE remaining≥1 이면 SAME_DAY_CARD 신규 생성 차단 (박혜선 케이스 재발 방지).
        // paymentTiming 은 상품명/회기수 하드코딩이 아니라 resolve 결과(공통코드·engagement)로 판별.
        // 월 정액은 이번 기간 회기가 남아 있어도 다음 기간을 등록할 수 있어야 하므로 제외한다.
        String resolvedPaymentTimingEarly = resolvePaymentTimingForNewMapping(
                tenantId, clientUser.getId(), dto.getPaymentTiming());
        if (monthlyPlan == null
                && PaymentTimingConstants.isSameDayCard(resolvedPaymentTimingEarly)
                && activeMappings.stream()
                        .filter(m -> m == activeExisting || m.isMonthlySubscription())
                        .anyMatch(m -> m.getRemainingSessions() != null && m.getRemainingSessions() >= 1)) {
            throw new IllegalArgumentException(
                    AdminServiceUserFacingMessages.MSG_MAPPING_CREATE_SAME_DAY_WHILE_ACTIVE_REMAINING);
        }

        if (!existingMappings.isEmpty() && !skipAutoTerminateOnNewMapping) {
            log.info("🔍 기존 매칭 발견, 자동 종료 처리: 기존 매칭 수={}", 
                existingMappings.size());
            
            String terminatedStatus = getMappingStatusCode("TERMINATED");
            
            for (ConsultantClientMapping existingMapping : existingMappings) {
                if (!ConsultantClientMapping.MappingStatus.AUTO_TERMINATE_ON_NEW_MAPPING
                        .contains(existingMapping.getStatus())) {
                    continue;
                }
                if (monthlyPlan != null || existingMapping.isMonthlySubscription()) {
                    // 월 정액은 서로 대체하는 배정이 아니다. 결제한 회기를 소진 처리하지 않고 둘 다 유지한다.
                    continue;
                }
                try {
                existingMapping.setStatus(ConsultantClientMapping.MappingStatus.valueOf(terminatedStatus));
                } catch (IllegalArgumentException e) {
                    log.warn("⚠️ 종료 상태 값이 enum에 없음: {}, 기본값 사용: TERMINATED", terminatedStatus, e);
                    existingMapping.setStatus(ConsultantClientMapping.MappingStatus.TERMINATED);
                }
                existingMapping.setTerminatedAt(LocalDateTime.now());
                existingMapping.setNotes((existingMapping.getNotes() != null ? existingMapping.getNotes() + "\n" : "")
                        + AdminServiceUserFacingMessages.NOTES_AUTO_TERMINATED_ON_NEW_MAPPING);
                
                int remainingSessions = existingMapping.getRemainingSessions();
                if (remainingSessions > 0) {
                    existingMapping.setUsedSessions(existingMapping.getUsedSessions() + remainingSessions);
                    existingMapping.setRemainingSessions(0);
                    log.info("🔄 기존 매칭 회기 자동 소진: 매칭ID={}, 소진 회기={}", 
                        existingMapping.getId(), remainingSessions);
                }
                
                existingMapping.setUpdatedAt(LocalDateTime.now());
                mappingRepository.save(existingMapping);
                
                log.info("✅ 기존 매칭 자동 종료 완료: 매칭ID={}, 상태={}", 
                    existingMapping.getId(), existingMapping.getStatus());
            }
        }
        
        log.info("🆕 새로운 매칭 생성");
            
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setConsultant(consultant);
        mapping.setClient(clientUser);
        mapping.setStartDate(dto.getStartDate() != null ? 
            dto.getStartDate().atStartOfDay() : 
            LocalDateTime.now());
        String defaultMappingStatus = getMappingStatusCode("PENDING_PAYMENT");
        String defaultPaymentStatus = getPaymentStatusCode("PENDING");
        
        try {
        mapping.setStatus(dto.getStatus() != null ? 
            ConsultantClientMapping.MappingStatus.valueOf(dto.getStatus()) : 
            ConsultantClientMapping.MappingStatus.valueOf(defaultMappingStatus));
        } catch (IllegalArgumentException e) {
            log.warn("⚠️ 잘못된 매칭 상태 값: {}, 기본값 사용: {}", dto.getStatus(), defaultMappingStatus, e);
            mapping.setStatus(ConsultantClientMapping.MappingStatus.valueOf(defaultMappingStatus));
        }
        
        try {
        mapping.setPaymentStatus(dto.getPaymentStatus() != null ? 
            ConsultantClientMapping.PaymentStatus.valueOf(dto.getPaymentStatus()) : 
            ConsultantClientMapping.PaymentStatus.valueOf(defaultPaymentStatus));
        } catch (IllegalArgumentException e) {
            log.warn("⚠️ 잘못된 결제 상태 값: {}, 기본값 사용: {}", dto.getPaymentStatus(), defaultPaymentStatus, e);
            mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.valueOf(defaultPaymentStatus));
        }
        int totalSessionsValue = dto.getTotalSessions() != null ? dto.getTotalSessions() : 10;
        mapping.setTotalSessions(totalSessionsValue);
        mapping.setUsageType(ConsultationPackageUsageType.SESSION_PASS);
        if (monthlyPlan != null) {
            if (deferredMonthlyPlan != null) {
                MonthlySubscriptionDeferredStartService.applyDeferredAssignment(mapping, deferredMonthlyPlan);
            } else {
                monthlyPlan.applyTo(mapping);
            }
            applyMonthlyRefundBasisSnapshot(tenantId, dto, mapping);
        }
        // 신규 매칭: 입금 확인 전까지 사용 가능 회기는 0 (입금 확인 시 confirmDeposit에서 채움)
        mapping.setRemainingSessions(0);
        mapping.setUsedSessions(0);
        // 요청 정규화: packageName trim. 비어 있으면 기존 DEFAULT_PACKAGE_NAME 처리 유지.
        String normalizedPackageName = dto.getPackageName() != null ? dto.getPackageName().trim() : null;
        if (normalizedPackageName != null && normalizedPackageName.isEmpty()) {
            normalizedPackageName = null;
        }
        mapping.setPackageName(normalizedPackageName != null ? normalizedPackageName
                : AdminServiceUserFacingMessages.DEFAULT_PACKAGE_NAME);
        mapping.setPackagePrice(dto.getPackagePrice() != null ? dto.getPackagePrice() : 0L);
        String tenantIdForPayment = getTenantId();
        mapping.setPaymentMethod(dto.getPaymentMethod() != null
                ? paymentMethodSsotService.normalizeToCanonicalCodeValue(tenantIdForPayment, dto.getPaymentMethod())
                : null);
        mapping.setPaymentReference(dto.getPaymentReference());
        mapping.setPaymentAmount(dto.getPaymentAmount());
        mapping.setAssignedAt(LocalDateTime.now());
        if (isAdditionalPackageAgainstActive) {
            String additionalLine = String.format(
                    AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_LINE_FMT,
                    activeExisting.getId(),
                    totalSessionsValue);
            mapping.setNotes(appendMappingNoteLine(dto.getNotes(), additionalLine));
        } else {
            mapping.setNotes(dto.getNotes());
        }
        mapping.setResponsibility(dto.getResponsibility());
        mapping.setSpecialConsiderations(dto.getSpecialConsiderations());
        mapping.setBranchCode(null); // 표준화 2025-12-06: 브랜치 코드 사용 금지
        // 내담자 등록 유형이 SSOT. 타기관이면 기관연계만, 일반이면 회기·가예약만.
        // 상단 SAME_DAY_CARD×ACTIVE 잔여 가드와 동일 resolve 결과를 재사용한다.
        mapping.setPaymentTiming(resolvedPaymentTimingEarly);

        // 짧은 시간창 중복 생성 가드: 관리자 수동 배정 경로(createMappingFromAdmin)에만 적용한다.
        // 결제 확정(PaymentServiceImpl) 등 기존 호출자는 이 가드로 부분 성공(결제는 성공, 매칭만 거부)이
        // 발생하지 않도록 미적용 상태를 유지한다. 같은 tenant + 상담사 + 내담자 + 동일 packageName
        // (trim 정규화) 매칭이 시간창(기본 30초) 안에 이미 있으면 신규 생성을 거부한다.
        // 서로 다른 packageName 은 허용.
        if (applyDuplicateWindowGuard) {
            LocalDateTime duplicateWindowStart = LocalDateTime.now()
                    .minusSeconds(AdminMappingCreateDuplicateWindowConstants.MAPPING_CREATE_DUPLICATE_WINDOW_SECONDS);
            boolean duplicateWithinWindow = mappingRepository
                    .existsByTenantIdAndConsultant_IdAndClient_IdAndPackageNameAndCreatedAtGreaterThanEqual(
                            tenantId, consultant.getId(), clientUser.getId(), mapping.getPackageName(),
                            duplicateWindowStart);
            if (duplicateWithinWindow) {
                throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_MAPPING_CREATE_DUPLICATE_WINDOW);
            }
        }

        ConsultantClientMapping savedMapping = mappingRepository.save(mapping);

        // 트랙 C (NOTIFICATION_BATCH_MESSAGE_DESIGN §11) — 신규 매칭 환영 알림톡 (user 영구 1회 멱등).
        // 매핑 update/재활성화는 본 분기를 통과하지 않으며, 동일 user 이력은 dispatch 측 멱등 가드로 차단됨.
        // 단회기 가드 (docs/standards/NOTIFICATION_BUSINESS_RULES.md):
        // total_sessions == 1 인 신규 매핑은 환영 메시지(CLIENT_WELCOME_FIRST) 를 모든 채널(SMS/알림톡/인앱/푸시) 차단한다.
        // 단회기 빈도가 높아 매번 환영 메시지를 발송하면 스팸이 되므로 호출자 가드(옵션 A)로 dispatch 호출 자체를 skip.
        // null(컬럼 NULL) 은 안전하게 단회기 아님으로 간주하여 정상 발송한다.
        // 추가 패키지 합산 건·월 정액 다음 기간은 이미 ACTIVE 관계가 있으므로 CLIENT_WELCOME_FIRST 를 skip.
        Integer totalSessions = savedMapping.getTotalSessions();
        if (!activeMappings.isEmpty()) {
            log.info("📭 추가 패키지 매핑 — CLIENT_WELCOME_FIRST skip: mappingId={}, activeMappingId={}",
                    savedMapping.getId(), activeMappings.get(0).getId());
        } else if (totalSessions != null && totalSessions == 1) {
            log.info("📭 단회기 매핑(total_sessions=1) — CLIENT_WELCOME_FIRST 모든 채널 차단: mappingId={}, clientId={}",
                savedMapping.getId(),
                savedMapping.getClient() != null ? savedMapping.getClient().getId() : null);
        } else {
            Long welcomeMappingId = savedMapping.getId();
            Runnable welcomeNotice = () -> {
                try {
                    batchNotificationDispatchService.dispatchClientWelcomeFirst(welcomeMappingId);
                } catch (Exception welcomeError) {
                    log.warn("CLIENT_WELCOME_FIRST 발송 실패(무시): mappingId={}, error={}",
                        welcomeMappingId, welcomeError.getMessage());
                }
            };
            if (!DeferredExternalCalls.deferIfActive(welcomeNotice)) {
                welcomeNotice.run();
            }
        }
        if (applyDuplicateWindowGuard) {
            savedMapping = activateZeroChargeRegularAssignmentIfEligible(savedMapping);
        }
        recordClientMappingCreated(savedMapping);
        return savedMapping;
    }

    /**
     * 관리자 일반 회기 0원 배정: 결제확인·입금·승인·PG·ERP 없이 회기를 충전하고 ACTIVE 로 전환한다.
     * 기관연계·당일카드는 건너뛴다. 추가 패키지 행은 기존 ACTIVE 에 회기를 합산한 뒤 TERMINATED 한다.
     *
     * @param mapping 방금 저장된 매핑
     * @return 활성화(또는 병합)된 매핑
     */
    private ConsultantClientMapping activateZeroChargeRegularAssignmentIfEligible(
            ConsultantClientMapping mapping) {
        if (!MappingZeroChargeActivation.isEligibleRegularAssignment(mapping)) {
            return mapping;
        }
        mapping.setNotes(appendMappingNoteLine(
                mapping.getNotes(), AdminServiceUserFacingMessages.NOTES_ZERO_CHARGE_ACTIVATED));
        if (isAdditionalPackageMapping(mapping)) {
            mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
            mapping.setStatus(ConsultantClientMapping.MappingStatus.DEPOSIT_PENDING);
            mapping = mappingRepository.save(mapping);
            return mergeAdditionalPackageIntoActiveAndTerminate(
                    mapping, AdminServiceUserFacingMessages.ZERO_CHARGE_ACTIVATION_ACTOR);
        }
        MappingZeroChargeActivation.activateWithoutPayment(mapping);
        ConsultantClientMapping activated = mappingRepository.save(mapping);
        log.info("0원 일반 배정 결제 없이 활성화: MappingID={}, remaining={}, status={}",
                activated.getId(), activated.getRemainingSessions(), activated.getStatus());
        return activated;
    }

    /**
     * 결제 확인 처리
     */
    @Override
    public ConsultantClientMapping confirmPayment(Long mappingId, String paymentMethod, String paymentReference, Long paymentAmount) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        
        if (paymentAmount != null && mapping.getPackagePrice() != null) {
            if (!paymentAmount.equals(mapping.getPackagePrice())) {
                log.warn("⚠️ 금액 불일치 감지: MappingID={}, PaymentAmount={}, PackagePrice={}", 
                    mappingId, paymentAmount, mapping.getPackagePrice());
            }
        }
        
        String tenantId = getTenantId();
        String previousStatusName = mapping.getStatus() != null ? mapping.getStatus().name() : null;
        String normalizedPaymentMethod =
                paymentMethodSsotService.normalizeToCanonicalCodeValue(tenantId, paymentMethod);
        mapping.confirmPayment(normalizedPaymentMethod, paymentReference);
        mapping.setPaymentAmount(paymentAmount);
        
        ConsultantClientMapping savedMapping = mappingRepository.save(mapping);
        // 상담료 INCOME 은 입금 확인(confirmDeposit) 트랜잭션에서만 쓴다. 여기서 쓰면 입금 확인 실패·취소 후에도 남는다.
        recordClientAdminPaymentCompleted(savedMapping, paymentAmount);
        recordClientMappingStatusChangedIfChanged(savedMapping, previousStatusName);

        // 컨트롤러에서 mapping.getConsultant()/getClient() 접근 시 no Session 방지: 같은 트랜잭션 내에서 lazy 초기화
        Hibernate.initialize(savedMapping.getConsultant());
        Hibernate.initialize(savedMapping.getClient());
        notifyMappingSettlement(savedMapping, MappingSettlementScenario.PAYMENT_CONFIRMED);
        return savedMapping;
    }

    /**
     * 상담료 입금 INCOME 을 현재 트랜잭션에 참여해 쓴다. 금액 미결정·기록 실패는 예외로 올려 호출자가 롤백한다.
     * 이미 같은 INCOME 이 있으면 멱등 정상 종료.
     *
     * @param mapping 입금 확인된 매핑
     */
    public void createConsultationIncomeTransactionInCurrentTransaction(ConsultantClientMapping mapping) {
        createConsultationIncomeTransaction(mapping, true);
    }

    /**
     * Path B(쇼핑 주문) 전액 환불 — 매핑 입금 INCOME 대응 EXPENSE 환불 전표.
     * 원본 INCOME 유지. 반대전표는 입금과 동일 장부(category)·동일 금액(posted INCOME 합).
     * 입금 INCOME이 없으면 동일 SSOT({@link #createConsultationIncomeTransaction})로 수리한 뒤 EXPENSE 생성.
     * EXPENSE-only(INCOME 없는 반대전표)는 허용하지 않는다.
     * {@link #createConsultationRefundTransaction} SSOT 재사용.
     * <p>부모(회기 원복·주문 REFUNDED) 트랜잭션에 참여한다 — PG 성공 후 clinic chain 과
     * 동일 fail-closed 단위. EXPENSE 실패 시 회기·주문도 롤백되고, 그 반대도 성립한다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param reason 환불 사유
     */
    @Override
    public void createShopOrderMappingRefundExpense(String tenantId, Long mappingId, String reason) {
        createShopOrderMappingRefundExpense(tenantId, mappingId, reason, null, null, null, null);
    }

    /**
     * Path B 전액 환불 EXPENSE — reverse 전 캡처 titleSnapshot·grantSessions 우선.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param reason 환불 사유
     * @param titleSnapshot 주문 라인 상품명 (null이면 라인 조회)
     * @param grantSessions 회기수 (null/≤0이면 라인 조회)
     */
    @Override
    public void createShopOrderMappingRefundExpense(
            String tenantId,
            Long mappingId,
            String reason,
            String titleSnapshot,
            Integer grantSessions) {
        createShopOrderMappingRefundExpense(
                tenantId, mappingId, reason, titleSnapshot, grantSessions, null, null);
    }

    /**
     * Path B 전액 환불 EXPENSE — 환불 대상 주문 귀속 claim 포함.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param reason 환불 사유
     * @param titleSnapshot 주문 라인 상품명
     * @param grantSessions 회기수
     * @param orderPublicId 환불 대상 주문 공개 ID
     * @param cashDueMinor 주문 결제 금액 SSOT
     */
    @Override
    public void createShopOrderMappingRefundExpense(
            String tenantId,
            Long mappingId,
            String reason,
            String titleSnapshot,
            Integer grantSessions,
            String orderPublicId,
            Long cashDueMinor) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException(
                    AdminServiceUserFacingMessages.MSG_TENANT_ID_REQUIRED_SHOP_MAPPING_REFUND);
        }
        if (mappingId == null) {
            throw new IllegalArgumentException(
                    AdminServiceUserFacingMessages.MSG_MAPPING_ID_REQUIRED_SHOP_REFUND);
        }

        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new IllegalArgumentException(String.format(
                        AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND_WITH_ID_FMT, mappingId)));

        String refundOrderPublicId = StringUtils.hasText(orderPublicId) ? orderPublicId.trim() : null;
        String refundPaymentId = null;
        if (StringUtils.hasText(refundOrderPublicId)) {
            refundPaymentId = resolveApprovedOrLatestPaymentId(tenantId, refundOrderPublicId);
        }

        ShopOrderIncomeClaim previousClaim = DEPOSIT_INCOME_CLAIM.get();

        // 부모 TX 참여 — EXPENSE 와 회기 원복을 동일 커밋/롤백 단위로 묶는다.
        String previousTenantId = TenantContextHolder.peekTenantId();
        try {
            TenantContextHolder.setTenantId(tenantId);
            // 주문 publicId 가 있을 때만 claim 시드 — 라인 가로채기 방지
            if (StringUtils.hasText(refundOrderPublicId)) {
                DEPOSIT_INCOME_CLAIM.set(ShopOrderIncomeClaim.builder()
                        .orderPublicId(refundOrderPublicId)
                        .paymentId(refundPaymentId)
                        .titleSnapshot(StringUtils.hasText(titleSnapshot) ? titleSnapshot.trim() : null)
                        .sessionCount(grantSessions != null && grantSessions > 0 ? grantSessions : null)
                        .cashDueMinor(cashDueMinor != null && cashDueMinor > 0L ? cashDueMinor : null)
                        .build());
            } else {
                DEPOSIT_INCOME_CLAIM.remove();
            }

            // claim 설정 후 displayCtx — 환불 대상 주문 라인 가로채기 금지
            ShopOrderRefundDisplayContext displayCtx =
                    resolveShopOrderRefundDisplayContext(tenantId, mappingId);
            String packageDisplayName = StringUtils.hasText(titleSnapshot)
                    ? titleSnapshot.trim()
                    : (StringUtils.hasText(displayCtx.titleSnapshot) ? displayCtx.titleSnapshot.trim() : null);
            int refundedSessions = (grantSessions != null && grantSessions > 0)
                    ? grantSessions.intValue()
                    : displayCtx.grantSessions;
            if (!StringUtils.hasText(packageDisplayName) || refundedSessions <= 0) {
                throw new IllegalStateException(String.format(
                        AdminServiceUserFacingMessages.MSG_SHOP_REFUND_LINE_SNAPSHOT_REQUIRED_FMT,
                        tenantId,
                        mappingId));
            }
            if (!StringUtils.hasText(refundOrderPublicId)) {
                refundOrderPublicId = displayCtx.orderPublicId;
            }
            if (!StringUtils.hasText(refundPaymentId)) {
                refundPaymentId = displayCtx.paymentId;
            }
            if (!StringUtils.hasText(refundPaymentId) && StringUtils.hasText(refundOrderPublicId)) {
                refundPaymentId = resolveApprovedOrLatestPaymentId(tenantId, refundOrderPublicId);
            }

            ShopOrderIncomeClaim refundClaim = ShopOrderIncomeClaim.builder()
                    .orderPublicId(refundOrderPublicId)
                    .paymentId(refundPaymentId)
                    .titleSnapshot(packageDisplayName)
                    .sessionCount(refundedSessions)
                    .cashDueMinor(cashDueMinor != null && cashDueMinor > 0L ? cashDueMinor : null)
                    .build();
            // 주문 publicId 가 있을 때만 order-scoped claim — 5-arg/레거시는 매핑 전체 INCOME SSOT
            if (StringUtils.hasText(refundOrderPublicId)) {
                DEPOSIT_INCOME_CLAIM.set(refundClaim);
            } else {
                DEPOSIT_INCOME_CLAIM.remove();
            }

            // 현재 주문 귀속 + 결제 이후 생성 INCOME 만 SSOT — claim 없으면 매핑 전체(레거시)
            PostedDepositIncomeSummary incomeSummary =
                    summarizeRefundableDepositIncomeForCurrentOrder(tenantId, mappingId, mapping);
            boolean incomeExists = incomeSummary.postedIncomeCount > 0;

            long refundAmount = 0L;
            BigDecimal refundFeeAmount = BigDecimal.ZERO;
            if (incomeExists) {
                refundAmount = incomeSummary.incomeAmountSum.longValue();
                refundFeeAmount = incomeSummary.incomeFeeSum;
            }

            Long expectedIncomeSsot = resolveConsultationIncomeAmount(mapping);
            if ((expectedIncomeSsot == null || expectedIncomeSsot <= 0L)
                    && cashDueMinor != null
                    && cashDueMinor > 0L) {
                expectedIncomeSsot = cashDueMinor;
            }
            boolean incomeAmountMismatch = incomeExists
                    && expectedIncomeSsot != null
                    && expectedIncomeSsot > 0L
                    && refundAmount != expectedIncomeSsot.longValue();

            // INCOME 없거나 SSOT 금액 불일치 — EXPENSE-only/stale 금액 금지
            if (refundAmount <= 0L || incomeAmountMismatch) {
                log.warn(
                        "🛒 쇼핑 환불 — PAID ERP 입금 INCOME 수리 후 EXPENSE 생성: "
                                + "tenantId={}, mappingId={}, orderPublicId={}, postedSum={}, expectedSsot={}, mismatch={}",
                        tenantId,
                        mappingId,
                        refundOrderPublicId,
                        refundAmount,
                        expectedIncomeSsot,
                        incomeAmountMismatch);
            }

            String depositLedgerCategory = incomeSummary.depositLedgerCategory;
            if (depositLedgerCategory == null || depositLedgerCategory.isBlank()) {
                depositLedgerCategory = FinancialTransactionConstants.CATEGORY_CONSULTATION_FEE;
            }

            String effectiveReason = reason != null && !reason.isBlank()
                    ? reason
                    : AdminServiceUserFacingMessages.DEFAULT_REFUND_REASON_ADMIN_PROCESS;
            String refundRemarks = String.format(
                    AdminServiceUserFacingMessages.REMARKS_SHOP_ORDER_REFUND_FMT,
                    StringUtils.hasText(refundOrderPublicId) ? refundOrderPublicId : "-",
                    StringUtils.hasText(refundPaymentId) ? refundPaymentId : "-");

            String ledgerCategoryForTx = depositLedgerCategory;
            long refundAmountForTx = refundAmount;
            BigDecimal refundFeeForTx = refundFeeAmount;
            int postedIncomeCountForLog = incomeSummary.postedIncomeCount;
            boolean repairIncomeFirst = !incomeExists
                    || refundAmountForTx <= 0L
                    || incomeAmountMismatch;

            if (repairIncomeFirst) {
                repairConsultationDepositIncomeInCurrentTx(mapping, tenantId, expectedIncomeSsot);

                PostedDepositIncomeSummary repaired =
                        summarizeRefundableDepositIncomeForCurrentOrder(tenantId, mappingId, mapping);
                if (repaired.postedIncomeCount <= 0
                        || repaired.incomeAmountSum.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalStateException(String.format(
                            AdminServiceUserFacingMessages.MSG_SHOP_REFUND_INCOME_REQUIRED_FMT,
                            tenantId,
                            mappingId));
                }
                refundAmountForTx = repaired.incomeAmountSum.longValue();
                refundFeeForTx = repaired.incomeFeeSum;
                if (repaired.depositLedgerCategory != null
                        && !repaired.depositLedgerCategory.isBlank()) {
                    ledgerCategoryForTx = repaired.depositLedgerCategory;
                } else {
                    ledgerCategoryForTx = FinancialTransactionConstants.CATEGORY_CONSULTATION_FEE;
                }
                postedIncomeCountForLog = repaired.postedIncomeCount;
            }

            if (refundAmountForTx <= 0L) {
                throw new IllegalStateException(String.format(
                        AdminServiceUserFacingMessages.MSG_SHOP_REFUND_AMOUNT_REQUIRED_FMT,
                        tenantId,
                        mappingId));
            }

            // 매핑 측 부분 환불로 이미 돌려준 금액은 주문 전액 환불 EXPENSE 에서 제외 (PG 도 잔여만 취소)
            long alreadyPartialRefunded = sumActivePartialRefundAmount(
                    tenantId, mappingId, resolvePaymentApprovedAt(tenantId, refundPaymentId));
            if (alreadyPartialRefunded > 0L) {
                long remainingRefund = refundAmountForTx - alreadyPartialRefunded;
                if (remainingRefund <= 0L) {
                    log.warn(
                            "🛒 쇼핑 환불 EXPENSE 생략 — 매핑 부분 환불로 결제액 전액 환불됨: tenantId={}, mappingId={}, "
                                    + "income={}, alreadyPartialRefunded={}, orderPublicId={}",
                            tenantId,
                            mappingId,
                            refundAmountForTx,
                            alreadyPartialRefunded,
                            refundOrderPublicId);
                    return;
                }
                if (refundFeeForTx != null && refundFeeForTx.signum() > 0) {
                    refundFeeForTx = refundFeeForTx
                            .multiply(BigDecimal.valueOf(remainingRefund))
                            .divide(BigDecimal.valueOf(refundAmountForTx), 0, java.math.RoundingMode.DOWN);
                }
                refundAmountForTx = remainingRefund;
            }

            createConsultationRefundTransaction(
                    mapping,
                    refundedSessions,
                    refundAmountForTx,
                    effectiveReason,
                    ledgerCategoryForTx,
                    refundFeeForTx,
                    packageDisplayName,
                    refundRemarks);
            log.info(
                    "✅ 쇼핑 주문 매핑 환불 EXPENSE 생성 요청 완료: tenantId={}, mappingId={}, "
                            + "refundAmount={}, refundFee={}, refundedSessions={}, incomeTxCount={}, "
                            + "ledgerCategory={}, incomeRepaired={}, packageDisplay={}, orderPublicId={}",
                    tenantId,
                    mappingId,
                    refundAmountForTx,
                    refundFeeForTx,
                    refundedSessions,
                    postedIncomeCountForLog,
                    ledgerCategoryForTx,
                    repairIncomeFirst,
                    packageDisplayName,
                    refundOrderPublicId);
        } catch (RuntimeException ex) {
            log.error(
                    "🛒 쇼핑 환불 ERP INCOME 수리/EXPENSE 실패: tenantId={}, mappingId={}, error={}",
                    tenantId,
                    mappingId,
                    ex.getMessage(),
                    ex);
            throw ex;
        } finally {
            if (previousClaim != null) {
                DEPOSIT_INCOME_CLAIM.set(previousClaim);
            } else {
                DEPOSIT_INCOME_CLAIM.remove();
            }
            TenantContextHolder.setTenantIdOrClear(previousTenantId);
        }
    }

    /**
     * Path B — 주문 귀속 posted 입금 INCOME 존재 여부(fulfillmentEvents 공백 환불 증거).
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param orderPublicId 주문 공개 ID
     * @return 해당 주문 귀속 posted INCOME 이 있으면 true
     */
    @Override
    @Transactional(readOnly = true)
    public boolean hasPostedOrderScopedConsultationDepositIncome(
            String tenantId, Long mappingId, String orderPublicId) {
        if (!StringUtils.hasText(tenantId) || mappingId == null || !StringUtils.hasText(orderPublicId)) {
            return false;
        }
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElse(null);
        if (mapping == null) {
            return false;
        }
        String trimmedOrderPublicId = orderPublicId.trim();
        String paymentId = resolveApprovedOrLatestPaymentId(tenantId, trimmedOrderPublicId);
        ShopOrderIncomeClaim previousClaim = DEPOSIT_INCOME_CLAIM.get();
        String previousTenantId = TenantContextHolder.peekTenantId();
        try {
            TenantContextHolder.setTenantId(tenantId);
            DEPOSIT_INCOME_CLAIM.set(ShopOrderIncomeClaim.builder()
                    .orderPublicId(trimmedOrderPublicId)
                    .paymentId(paymentId)
                    .build());
            return summarizePostedDepositIncomeForCurrentOrder(tenantId, mappingId, mapping)
                    .postedIncomeCount > 0;
        } finally {
            if (previousClaim != null) {
                DEPOSIT_INCOME_CLAIM.set(previousClaim);
            } else {
                DEPOSIT_INCOME_CLAIM.remove();
            }
            TenantContextHolder.setTenantIdOrClear(previousTenantId);
        }
    }

    /**
     * Path B PAID 후 상담 매핑 입금 INCOME 존재·금액 SSOT 보장.
     * <p>
     * 쓰기는 기존 {@link #createConsultationIncomeTransaction} SSOT 를
     * {@link #runInNewTransaction}({@code REQUIRES_NEW}) 안에서 호출한다.
     * posted INCOME 이 있어도 주문 PAID SSOT(cashDue/PG APPROVED 우선)와 합계가 다르거나,
     * 현재 주문(orderPublicId/paymentId/titleSnapshot)에 귀속되지 않으면 update-in-place 로 보정한다.
     * 금액만 같다고 early return 하지 않는다(stale「무료1회」가로채기 방지).
     * 성공 판정(posted INCOME 재조회)도 그 입금 트랜잭션 안에서만 한다.
     * 커밋 후 부모 트랜잭션에서 다시 읽으면 MySQL REPEATABLE READ 스냅샷이 방금 커밋된 전표를
     * 보지 못해, 전표가 있는데도 fulfill 이 FAILED 로 남는다.
     * </p>
     * <p>
     * <b>Heal 선택: update-in-place</b> (existing posted INCOME 금액·세액·적요·비고 갱신).
     * void({@code CANCELLED})+recreate 는 하지 않는다 —
     * {@link AmountManagementService#isDuplicateTransaction} 이 CANCELLED 라도
     * {@code isDeleted=false} 행을 중복으로 잡아 recreate 가 스킵되고, 새 INCOME 을
     * 강제 생성하면 이중 기표가 된다. 단건 update 로 fail-closed(다건 mismatch 는 예외).
     * </p>
     *
     * @param mapping 상담 매핑 (금액·테넌트 포함)
     * @throws IllegalStateException 입금 TX 안에서 posted INCOME 을 확인하지 못했거나 동기 생성이 실패한 때
     * @throws IllegalArgumentException mapping/tenant 가 유효하지 않을 때
     */
    @Override
    public void ensureConsultationDepositIncome(ConsultantClientMapping mapping) {
        ensureConsultationDepositIncome(mapping, null);
    }

    /**
     * Path B PAID 입금 INCOME 보장 — claim SSOT (null 이면 Path A 레거시).
     *
     * @param mapping 상담 매핑
     * @param claim Path B 주문 claim
     */
    @Override
    public void ensureConsultationDepositIncome(
            ConsultantClientMapping mapping, ShopOrderIncomeClaim claim) {
        ensureConsultationDepositIncome(mapping, claim, true);
    }

    /**
     * Path B 입금 INCOME 보장 — 현재 트랜잭션 참여(nested REQUIRES_NEW 없음).
     *
     * @param mapping 상담 매핑
     * @param claim Path B 주문 claim
     */
    @Override
    public void ensureConsultationDepositIncomeInCurrentTransaction(
            ConsultantClientMapping mapping, ShopOrderIncomeClaim claim) {
        ensureConsultationDepositIncome(mapping, claim, false);
    }

    private void ensureConsultationDepositIncome(
            ConsultantClientMapping mapping, ShopOrderIncomeClaim claim, boolean isolateInNewTx) {
        ShopOrderIncomeClaim previous = DEPOSIT_INCOME_CLAIM.get();
        try {
            DEPOSIT_INCOME_CLAIM.set(claim);
            ensureConsultationDepositIncomeInternal(mapping, isolateInNewTx);
        } finally {
            if (previous != null) {
                DEPOSIT_INCOME_CLAIM.set(previous);
            } else {
                DEPOSIT_INCOME_CLAIM.remove();
            }
        }
    }

    /**
     * claim ThreadLocal 이 설정된 상태에서 입금 INCOME 보장 본문.
     * <p>
     * 현재 주문(claim.orderPublicId) 귀속 INCOME 만 SSOT 로 본다.
     * 매핑에 과거 주문 INCOME 이 있어도 가로채기(update-in-place)하지 않고 신규 생성한다.
     * </p>
     *
     * @param mapping 상담 매핑 (금액·테넌트 포함)
     * @param isolateInNewTx true 면 쓰기·검증을 REQUIRES_NEW 안에서 수행
     * @throws IllegalStateException 입금 TX 안에서 posted INCOME 을 확인하지 못했거나 동기 생성이 실패한 때
     * @throws IllegalArgumentException mapping/tenant 가 유효하지 않을 때
     */
    private void ensureConsultationDepositIncomeInternal(
            ConsultantClientMapping mapping, boolean isolateInNewTx) {
        if (mapping == null || mapping.getId() == null) {
            throw new IllegalArgumentException(
                    AdminServiceUserFacingMessages.MSG_MAPPING_ID_REQUIRED_SHOP_REFUND);
        }
        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        if (tenantId == null || tenantId.isEmpty()) {
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_TENANT_REQUIRED_CONSULTATION_INCOME_FMT,
                    mapping.getId()));
        }
        final String tenantIdForTx = tenantId;

        Long expectedAmount = resolveConsultationIncomeAmount(mapping);
        if (expectedAmount == null || expectedAmount <= 0L) {
            throw new IllegalStateException(
                    "유효한 거래 금액을 결정할 수 없습니다: MappingID=" + mapping.getId());
        }

        // 성공/early-return 은 주문 귀속 INCOME 만 — orphan/타주문 합산으로 COMPLETED 위장 금지
        if (hasStrictlyAttributedDepositIncome(
                tenantIdForTx, mapping, expectedAmount)) {
            return;
        }

        List<FinancialTransaction> attributed =
                findAttributedPostedDepositIncomeForCurrentOrder(
                        tenantIdForTx, mapping.getId(), mapping);
        // orphan heal 은 claim.orderPublicId 있을 때만 — Path A/매핑 전체는 attributed 에 포함
        ShopOrderIncomeClaim claimForOrphan = DEPOSIT_INCOME_CLAIM.get();
        List<FinancialTransaction> orphans =
                (claimForOrphan != null && StringUtils.hasText(claimForOrphan.getOrderPublicId()))
                        ? findOrphanPostedDepositIncomes(tenantIdForTx, mapping.getId())
                        : List.of();

        if (!attributed.isEmpty()) {
            log.warn(
                    "🛒 Path B PAID — 현재 주문 posted INCOME 금액 불일치, update-in-place 보정: "
                            + "tenantId={}, mappingId={}, attributedCount={}, expectedSsot={}",
                    tenantIdForTx,
                    mapping.getId(),
                    attributed.size(),
                    expectedAmount);
            final long paidForHeal = expectedAmount;
            runEnsureWrite(tenantIdForTx, isolateInNewTx, () -> {
                healPostedDepositIncomeAmount(tenantIdForTx, mapping, paidForHeal);
                requireStrictlyAttributedDepositIncome(tenantIdForTx, mapping, paidForHeal);
            });
            log.info(
                    "✅ Path B PAID 입금 INCOME 금액·귀속 보정 완료: tenantId={}, mappingId={}, expectedSsot={}",
                    tenantIdForTx,
                    mapping.getId(),
                    expectedAmount);
            return;
        }

        if (!orphans.isEmpty()) {
            log.warn(
                    "🛒 Path B PAID — orphan posted INCOME → 현재 주문 귀속 heal: "
                            + "tenantId={}, mappingId={}, orphanCount={}, expectedSsot={}",
                    tenantIdForTx,
                    mapping.getId(),
                    orphans.size(),
                    expectedAmount);
            final long paidForHeal = expectedAmount;
            runEnsureWrite(tenantIdForTx, isolateInNewTx, () -> {
                healOrphanDepositIncomeToCurrentOrder(tenantIdForTx, mapping, paidForHeal, orphans);
                requireStrictlyAttributedDepositIncome(tenantIdForTx, mapping, paidForHeal);
            });
            log.info(
                    "✅ Path B PAID orphan INCOME 현재 주문 귀속 완료: tenantId={}, mappingId={}, expectedSsot={}",
                    tenantIdForTx,
                    mapping.getId(),
                    expectedAmount);
            return;
        }

        log.warn(
                "🛒 Path B PAID — 현재 주문 입금 INCOME 없음(타주문/없음), 동기 SSOT 생성: tenantId={}, mappingId={}",
                tenantIdForTx,
                mapping.getId());
        final Long expectedForTx = expectedAmount;
        runEnsureWrite(tenantIdForTx, isolateInNewTx, () -> {
            boolean verifyInThisPersistenceContext =
                    createConsultationIncomeTransaction(mapping, true);
            if (verifyInThisPersistenceContext) {
                requireStrictlyAttributedDepositIncome(tenantIdForTx, mapping, expectedForTx);
            }
        });
        log.info(
                "✅ Path B PAID 입금 INCOME 보장 완료: tenantId={}, mappingId={}, expectedSsot={}",
                tenantIdForTx,
                mapping.getId(),
                expectedForTx);
    }

    /**
     * 현재 주문에 엄격 귀속된 posted INCOME 이 금액 SSOT 와 일치하는지.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @param expectedAmount 기대 금액
     * @return 귀속·금액 OK 이면 true
     */
    private boolean hasStrictlyAttributedDepositIncome(
            String tenantId, ConsultantClientMapping mapping, long expectedAmount) {
        List<FinancialTransaction> attributed =
                findAttributedPostedDepositIncomeForCurrentOrder(
                        tenantId, mapping.getId(), mapping);
        if (attributed.isEmpty()) {
            return false;
        }
        PostedDepositIncomeSummary summary = summarizePostedDepositIncomeList(attributed);
        if (summary.postedIncomeCount <= 0
                || summary.incomeAmountSum.compareTo(BigDecimal.valueOf(expectedAmount)) != 0) {
            return false;
        }
        return arePostedDepositIncomesAttributedToCurrentOrder(tenantId, mapping, attributed);
    }

    /**
     * COMPLETED/"INCOME ensured" 전에 반드시 통과 — 엄격 귀속 posted INCOME 없으면 throw.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @param expectedAmount 기대 금액
     */
    private void requireStrictlyAttributedDepositIncome(
            String tenantId, ConsultantClientMapping mapping, long expectedAmount) {
        if (!hasStrictlyAttributedDepositIncome(tenantId, mapping, expectedAmount)) {
            ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
            throw new IllegalStateException(String.format(
                    "Path B PAID ERP: durable 주문귀속 입금 INCOME 없음(fail-closed, COMPLETED 금지): "
                            + "tenantId=%s, mappingId=%s, orderPublicId=%s, expectedSsot=%d",
                    tenantId,
                    mapping.getId(),
                    claim != null ? claim.getOrderPublicId() : null,
                    expectedAmount));
        }
    }

    /**
     * remarks 에 orderPublicId 없는 orphan posted INCOME 을 현재 주문 SSOT 로 update-in-place.
     * 다건이면 fail-closed(이중 기표·임의 배분 금지).
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @param paidAmount PAID SSOT
     * @param orphans orphan 목록
     */
    private void healOrphanDepositIncomeToCurrentOrder(
            String tenantId,
            ConsultantClientMapping mapping,
            long paidAmount,
            List<FinancialTransaction> orphans) {
        if (orphans == null || orphans.isEmpty()) {
            throw new IllegalStateException(String.format(
                    "Path B PAID ERP: orphan posted INCOME 없음: tenantId=%s, mappingId=%s",
                    tenantId,
                    mapping.getId()));
        }
        if (orphans.size() != 1) {
            throw new IllegalStateException(String.format(
                    "Path B PAID ERP: orphan posted INCOME 다건이라 안전 heal 불가: tenantId=%s, mappingId=%s, count=%d",
                    tenantId,
                    mapping.getId(),
                    orphans.size()));
        }
        // healPostedDepositIncomeAmount 는 현재 주문 귀속 행만 보므로,
        // orphan 단건을 임시로 귀속 판정 통과시키기 전에 직접 update-in-place 한다.
        FinancialTransaction tx = orphans.get(0);
        if (isMappingSourcedDepositIncome(tx)
                || !isCreatedAtOrAfterPaymentApproval(tx, resolveCurrentOrderPaymentApprovedAt(tenantId))) {
            throw new IllegalStateException(String.format(
                    "Path B PAID ERP: 매핑 출처·결제 전 INCOME 은 현재 주문으로 heal 불가: "
                            + "tenantId=%s, mappingId=%s, txId=%s",
                    tenantId,
                    mapping.getId(),
                    tx.getId()));
        }
        BigDecimal paidBd = BigDecimal.valueOf(paidAmount);
        BigDecimal vatRate = salaryTaxRateLookupService.getVatRate(tenantId);
        TaxCalculationUtil.TaxCalculationResult tax =
                TaxCalculationUtil.calculateTaxFromPayment(paidBd, vatRate);
        BigDecimal withholding =
                resolveFreelanceWithholdingTaxAmount(tenantId, mapping, paidAmount);
        DepositIncomeLedgerCopy copy = buildDepositIncomeLedgerCopy(
                tenantId,
                mapping,
                paidAmount,
                tax,
                withholding,
                isInstitutionLinkPaymentTiming(mapping));
        tx.setAmount(tax.getAmountIncludingTax());
        tx.setTaxAmount(tax.getVatAmount());
        tx.setAmountBeforeTax(tax.getAmountExcludingTax());
        tx.setWithholdingTaxAmount(withholding);
        tx.setDescription(copy.description);
        if (copy.remarks != null) {
            tx.setRemarks(copy.remarks);
        }
        financialTransactionRepository.save(tx);
        log.warn(
                "🛒 Path B PAID — orphan INCOME → 현재 주문 귀속 update-in-place: "
                        + "tenantId={}, mappingId={}, txId={}, paid={}",
                tenantId,
                mapping.getId(),
                tx.getId(),
                paidAmount);
    }

    /**
     * ensure 쓰기 본문 — isolate 이면 REQUIRES_NEW, 아니면 현재 TX.
     *
     * @param tenantId 테넌트 ID
     * @param isolateInNewTx nested REQUIRES_NEW 여부
     * @param action 쓰기·검증
     */
    private void runEnsureWrite(String tenantId, boolean isolateInNewTx, Runnable action) {
        final java.util.concurrent.atomic.AtomicReference<RuntimeException> failure =
                new java.util.concurrent.atomic.AtomicReference<>();
        Runnable wrapped = () -> {
            try {
                action.run();
            } catch (RuntimeException ex) {
                failure.set(ex);
                throw ex;
            }
        };
        if (isolateInNewTx) {
            runInNewTransaction(tenantId, wrapped);
        } else {
            wrapped.run();
        }
        RuntimeException ex = failure.get();
        if (ex != null) {
            throw ex;
        }
    }

    /**
     * 현재 트랜잭션에서 posted 입금 INCOME 을 주문 PAID SSOT 금액·주문 귀속에 맞춘다.
     * 금액 또는 귀속(비고/적요) 불일치 시 update-in-place(CANCELLED+recreate 금지).
     *
     * @param mapping 매핑
     * @param tenantId 테넌트 ID
     * @param expectedAmount 주문 PAID SSOT (null 이면 resolve 재시도)
     */
    private void repairConsultationDepositIncomeInCurrentTx(
            ConsultantClientMapping mapping, String tenantId, Long expectedAmount) {
        Long expected = expectedAmount != null ? expectedAmount : resolveConsultationIncomeAmount(mapping);
        if (expected == null || expected <= 0L) {
            boolean verifyInThisPersistenceContext =
                    createConsultationIncomeTransaction(mapping, true);
            if (!verifyInThisPersistenceContext) {
                return;
            }
            Long afterAmount = resolveConsultationIncomeAmount(mapping);
            if (afterAmount == null || afterAmount <= 0L) {
                throw new IllegalStateException(String.format(
                        "Path B PAID ERP: 환불 INCOME 수리 후 금액 미결정: tenantId=%s, mappingId=%s",
                        tenantId,
                        mapping.getId()));
            }
            requireStrictlyAttributedDepositIncome(tenantId, mapping, afterAmount);
            return;
        }
        if (hasStrictlyAttributedDepositIncome(tenantId, mapping, expected)) {
            return;
        }
        List<FinancialTransaction> attributed =
                findAttributedPostedDepositIncomeForCurrentOrder(tenantId, mapping.getId(), mapping);
        if (!attributed.isEmpty()) {
            healPostedDepositIncomeAmount(tenantId, mapping, expected);
            requireStrictlyAttributedDepositIncome(tenantId, mapping, expected);
            return;
        }
        ShopOrderIncomeClaim claimForOrphan = DEPOSIT_INCOME_CLAIM.get();
        List<FinancialTransaction> orphans =
                (claimForOrphan != null && StringUtils.hasText(claimForOrphan.getOrderPublicId()))
                        ? findOrphanPostedDepositIncomes(tenantId, mapping.getId())
                        : List.of();
        if (!orphans.isEmpty()) {
            healOrphanDepositIncomeToCurrentOrder(tenantId, mapping, expected, orphans);
            requireStrictlyAttributedDepositIncome(tenantId, mapping, expected);
            return;
        }
        boolean verifyInThisPersistenceContext =
                createConsultationIncomeTransaction(mapping, true);
        if (verifyInThisPersistenceContext) {
            requireStrictlyAttributedDepositIncome(tenantId, mapping, expected);
        }
    }

    /**
     * 매핑에 쇼핑 주문 라인이 연결되어 있는지 (Path B / 쇼핑 fulfill).
     *
     * @param mapping 매핑
     * @return 연결 시 true
     */
    private boolean isShopOrderLinkedMapping(ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getId() == null || shopClientOrderLineRepository == null) {
            return false;
        }
        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        if (!StringUtils.hasText(tenantId)) {
            return false;
        }
        List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                .findByTenantIdAndConsultantClientMappingIdInAndIsDeletedFalseOrderByIdDesc(
                        tenantId, List.of(mapping.getId()));
        return lines != null && !lines.isEmpty();
    }

    /**
     * posted 입금 INCOME 단건을 PAID accurate·주문 SSOT(적요/비고/결제수단)로 update-in-place 한다.
     * 금액이 일치해도 Path B shop 링크·귀속 mismatch 이면 description/remarks 를 보정한다.
     * 다건이면 fail-closed(이중 기표·임의 배분 금지).
     *
     * @param tenantId 테넌트 ID
     * @param mapping 상담 매핑
     * @param paidAmount PAID/accurate 금액
     * @author MindGarden
     * @since 2026-09-20
     */
    private void healPostedDepositIncomeAmount(
            String tenantId, ConsultantClientMapping mapping, long paidAmount) {
        // 엄격 현재 주문 귀속 행만 보정 — orphan/타주문 가로채기 금지
        List<FinancialTransaction> posted =
                findAttributedPostedDepositIncomeForCurrentOrder(tenantId, mapping.getId(), mapping);
        if (posted.isEmpty()) {
            throw new IllegalStateException(String.format(
                    "Path B PAID ERP: 보정 대상 posted INCOME 없음: tenantId=%s, mappingId=%s",
                    tenantId,
                    mapping.getId()));
        }
        BigDecimal paidBd = BigDecimal.valueOf(paidAmount);
        BigDecimal sum = BigDecimal.ZERO;
        for (FinancialTransaction tx : posted) {
            if (tx.getAmount() != null) {
                sum = sum.add(tx.getAmount());
            }
        }
        boolean amountMatches = sum.compareTo(paidBd) == 0;
        boolean attributionOk = arePostedDepositIncomesAttributedToCurrentOrder(
                tenantId, mapping, posted);
        if (amountMatches && attributionOk) {
            return;
        }
        if (posted.size() != 1) {
            throw new IllegalStateException(String.format(
                    "Path B PAID ERP: posted INCOME 금액/귀속 불일치·다건이라 안전 보정 불가"
                            + "(이중 INCOME 방지): tenantId=%s, mappingId=%s, postedCount=%d,"
                            + " postedSum=%s, paid=%d, amountMatches=%s, attributionOk=%s",
                    tenantId,
                    mapping.getId(),
                    posted.size(),
                    sum,
                    paidAmount,
                    amountMatches,
                    attributionOk));
        }
        FinancialTransaction tx = posted.get(0);
        BigDecimal vatRate = salaryTaxRateLookupService.getVatRate(tenantId);
        TaxCalculationUtil.TaxCalculationResult tax =
                TaxCalculationUtil.calculateTaxFromPayment(paidBd, vatRate);
        BigDecimal withholding =
                resolveFreelanceWithholdingTaxAmount(tenantId, mapping, paidAmount);
        if (!amountMatches) {
            tx.setAmount(tax.getAmountIncludingTax());
            tx.setTaxAmount(tax.getVatAmount());
            tx.setAmountBeforeTax(tax.getAmountExcludingTax());
            tx.setWithholdingTaxAmount(withholding);
        }
        boolean shopLinked = isShopOrderLinkedMapping(mapping);
        if (shopLinked || !attributionOk) {
            DepositIncomeLedgerCopy copy = buildDepositIncomeLedgerCopy(
                    tenantId,
                    mapping,
                    paidAmount,
                    tax,
                    withholding,
                    isInstitutionLinkPaymentTiming(mapping));
            tx.setDescription(copy.description);
            if (copy.remarks != null) {
                tx.setRemarks(copy.remarks);
            }
            // FinancialTransaction 엔티티에 paymentMethod 컬럼 없음 — 적요(description)에 표시 SSOT 반영
        }
        financialTransactionRepository.save(tx);
        log.warn(
                "🛒 Path B PAID — posted INCOME update-in-place: tenantId={}, mappingId={}, txId={},"
                        + " previousSum={}, paidAccurate={}, amountMatches={}, attributionOk={}",
                tenantId,
                mapping.getId(),
                tx.getId(),
                sum,
                paidAmount,
                amountMatches,
                attributionOk);
    }

    /**
     * posted 입금 INCOME 목록이 현재 쇼핑 주문에 모두 귀속되는지 판정.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 상담 매핑
     * @param posted posted INCOME 목록
     * @return 전부 귀속(또는 shop 링크 없음)이면 true
     * @author MindGarden
     * @since 2026-09-20
     */
    private boolean arePostedDepositIncomesAttributedToCurrentOrder(
            String tenantId, ConsultantClientMapping mapping, List<FinancialTransaction> posted) {
        if (posted == null || posted.isEmpty()) {
            // posted 없음은 귀속 검사 대상이 아님(create 경로로 진행). true 로 두면
            // amountMatches=false 와 함께 heal 분기로 가지 않고 create 로 떨어진다.
            return true;
        }
        for (FinancialTransaction tx : posted) {
            if (!isPostedDepositIncomeAttributedToCurrentOrder(tenantId, mapping, tx)) {
                return false;
            }
        }
        return true;
    }

    /**
     * posted 입금 INCOME 이 현재 주문(orderPublicId/paymentId/titleSnapshot)에 귀속되는지 판정.
     * Path A(claim 없고 shop 링크 없음): 귀속 검사 N/A(true).
     * Path B(claim 또는 shop-linked): identity 없으면 fail-closed(false) — N/A true 금지.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 상담 매핑
     * @param postedIncome posted INCOME
     * @return 현재 주문 귀속이면 true
     * @author MindGarden
     * @since 2026-09-20
     */
    private boolean isPostedDepositIncomeAttributedToCurrentOrder(
            String tenantId, ConsultantClientMapping mapping, FinancialTransaction postedIncome) {
        if (postedIncome == null || mapping == null || mapping.getId() == null) {
            return false;
        }
        ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
        // 주문 스코프 claim: 매핑 본전표 출처·결제 승인 전 생성·시각 미확인 INCOME 은 이번 주문에 귀속하지 않는다
        if (claim != null && StringUtils.hasText(claim.getOrderPublicId())) {
            if (isMappingSourcedDepositIncome(postedIncome)) {
                return false;
            }
            if (!isCreatedAtOrAfterPaymentApproval(
                    postedIncome, resolveCurrentOrderPaymentApprovedAt(tenantId))) {
                return false;
            }
        }
        ShopOrderRefundDisplayContext shopCtx =
                resolveShopOrderRefundDisplayContext(tenantId, mapping.getId());
        boolean hasShopIdentity = StringUtils.hasText(shopCtx.orderPublicId)
                || StringUtils.hasText(shopCtx.paymentId)
                || StringUtils.hasText(shopCtx.titleSnapshot)
                || (claim != null && claim.hasShopIdentity());
        boolean pathB = claim != null || isShopOrderLinkedMapping(mapping);
        if (!hasShopIdentity) {
            // Path B: identity 공란이면 fail-closed (기존 N/A true 회귀 금지)
            return !pathB;
        }
        // 주문 스코프 INCOME: relatedEntityId=shop_client_orders.id 일치면 귀속
        if (FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION
                .equals(postedIncome.getRelatedEntityType())) {
            Long expectedOrderId = resolveShopOrderEntityIdForPathBIncome(tenantId, mapping.getId());
            if (expectedOrderId != null && expectedOrderId.equals(postedIncome.getRelatedEntityId())) {
                if (StringUtils.hasText(shopCtx.titleSnapshot)) {
                    String title = shopCtx.titleSnapshot.trim();
                    String description = postedIncome.getDescription();
                    if (!StringUtils.hasText(description) || !description.contains(title)) {
                        return false;
                    }
                }
                return true;
            }
            // orderId 불일치·미해석 시 remarks 귀속으로 폴백하지 않음(타주문 가로채기 금지)
            return false;
        }
        if (StringUtils.hasText(shopCtx.orderPublicId) || StringUtils.hasText(shopCtx.paymentId)) {
            String expectedRemarks = String.format(
                    AdminServiceUserFacingMessages.REMARKS_SHOP_ORDER_INCOME_FMT,
                    StringUtils.hasText(shopCtx.orderPublicId) ? shopCtx.orderPublicId.trim() : "-",
                    StringUtils.hasText(shopCtx.paymentId) ? shopCtx.paymentId.trim() : "-");
            String actualRemarks = postedIncome.getRemarks();
            if (!StringUtils.hasText(actualRemarks) || !expectedRemarks.equals(actualRemarks.trim())) {
                return false;
            }
        }
        if (StringUtils.hasText(shopCtx.titleSnapshot)) {
            String title = shopCtx.titleSnapshot.trim();
            String description = postedIncome.getDescription();
            if (!StringUtils.hasText(description) || !description.contains(title)) {
                return false;
            }
        }
        return true;
    }

    /**
     * create·heal 공통 — 입금 INCOME description/remarks/paymentMethod SSOT.
     *
     * @author MindGarden
     * @since 2026-09-20
     */
    private static final class DepositIncomeLedgerCopy {
        private final String description;
        private final String remarks;
        private final String paymentMethodCanonical;

        private DepositIncomeLedgerCopy(
                String description, String remarks, String paymentMethodCanonical) {
            this.description = description;
            this.remarks = remarks;
            this.paymentMethodCanonical = paymentMethodCanonical;
        }
    }

    /**
     * 입금 INCOME 장부 적요·비고·결제수단을 create 경로와 동일하게 빌드한다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 상담 매핑
     * @param accurateAmount PAID/accurate 금액
     * @param tax 부가세 계산 결과
     * @param withholdingTax 원천징수 예정액
     * @param institutionLinkPrepaid 타기관 선납 여부
     * @return 장부 카피
     * @author MindGarden
     * @since 2026-09-20
     */
    private DepositIncomeLedgerCopy buildDepositIncomeLedgerCopy(
            String tenantId,
            ConsultantClientMapping mapping,
            long accurateAmount,
            TaxCalculationUtil.TaxCalculationResult tax,
            BigDecimal withholdingTax,
            boolean institutionLinkPrepaid) {
        String paymentMethodDisplay = resolveIncomePaymentMethodDisplay(tenantId, mapping);
        String packageDisplayName = resolveIncomePackageDisplayName(mapping);
        String descriptionFormat = institutionLinkPrepaid
                ? AdminServiceUserFacingMessages.DESC_INSTITUTION_LINK_PREPAID_INCOME_FMT
                : AdminServiceUserFacingMessages.DESC_INCOME_DEPOSIT_CONFIRM_FMT;
        String incomeDescription = String.format(
                descriptionFormat,
                packageDisplayName,
                paymentMethodDisplay,
                accurateAmount);
        incomeDescription = incomeDescription + String.format(
                AdminServiceUserFacingMessages.DESC_TAX_SPLIT_SUFFIX_FMT,
                tax.getAmountExcludingTax().longValue(),
                tax.getVatAmount().longValue());
        if (withholdingTax != null && withholdingTax.compareTo(BigDecimal.ZERO) > 0) {
            incomeDescription = incomeDescription + String.format(
                    AdminServiceUserFacingMessages.DESC_WITHHOLDING_SUFFIX_FMT,
                    withholdingTax.longValue());
        }
        ShopOrderRefundDisplayContext shopCtx =
                resolveShopOrderRefundDisplayContext(tenantId, mapping.getId());
        String incomeRemarks = null;
        if (StringUtils.hasText(shopCtx.orderPublicId) || StringUtils.hasText(shopCtx.paymentId)) {
            incomeRemarks = String.format(
                    AdminServiceUserFacingMessages.REMARKS_SHOP_ORDER_INCOME_FMT,
                    StringUtils.hasText(shopCtx.orderPublicId) ? shopCtx.orderPublicId : "-",
                    StringUtils.hasText(shopCtx.paymentId) ? shopCtx.paymentId : "-");
        } else if (withholdingTax != null && withholdingTax.compareTo(BigDecimal.ZERO) > 0) {
            incomeRemarks = AdminServiceUserFacingMessages.REMARKS_WITHHOLDING_VS_VAT_NOTE;
        }
        String canonicalPaymentMethod = resolveIncomePaymentMethodCanonical(tenantId, mapping);
        return new DepositIncomeLedgerCopy(incomeDescription, incomeRemarks, canonicalPaymentMethod);
    }

    /**
     * 매핑 관련 posted(비 CANCELLED/REJECTED) 입금 INCOME 목록.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @return posted INCOME 목록 (금액&gt;0)
     */
    private List<FinancialTransaction> findPostedDepositIncomeTransactions(
            String tenantId, Long mappingId) {
        List<FinancialTransaction> relatedTx = new ArrayList<>();
        relatedTx.addAll(financialTransactionRepository
                .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndIsDeletedFalse(
                        tenantId,
                        mappingId,
                        FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING));
        relatedTx.addAll(financialTransactionRepository
                .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndIsDeletedFalse(
                        tenantId,
                        mappingId,
                        FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_ADDITIONAL));
        // Path B 주문 스코프 INCOME (relatedEntityId=shop_client_orders.id)
        if (StringUtils.hasText(tenantId) && mappingId != null && shopClientOrderLineRepository != null) {
            List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                    .findByTenantIdAndConsultantClientMappingIdInAndIsDeletedFalseOrderByIdDesc(
                            tenantId, List.of(mappingId));
            if (lines != null) {
                Set<Long> seenOrderIds = new HashSet<>();
                for (ShopClientOrderLine line : lines) {
                    if (line == null || line.getClientOrder() == null || line.getClientOrder().getId() == null) {
                        continue;
                    }
                    Long orderId = line.getClientOrder().getId();
                    if (!seenOrderIds.add(orderId)) {
                        continue;
                    }
                    relatedTx.addAll(financialTransactionRepository
                            .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndIsDeletedFalse(
                                    tenantId,
                                    orderId,
                                    FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION));
                }
            }
        }
        List<FinancialTransaction> posted = new ArrayList<>();
        for (FinancialTransaction tx : relatedTx) {
            if (!FinancialTransaction.TransactionType.INCOME.equals(tx.getTransactionType())) {
                continue;
            }
            if (!isPostedIncomeForShopRefund(tx)) {
                continue;
            }
            if (tx.getAmount() == null || tx.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            posted.add(tx);
        }
        return posted;
    }

    /**
     * 매핑에 posted(비 CANCELLED/REJECTED) 입금 INCOME이 있는지.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @return posted 입금 INCOME 존재 시 true
     */
    private boolean hasPostedConsultationDepositIncome(String tenantId, Long mappingId) {
        return summarizePostedDepositIncome(tenantId, mappingId).postedIncomeCount > 0;
    }

    /**
     * 매핑 관련 posted 입금 INCOME 합·건수·장부 category 요약.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @return 요약 (없으면 count=0)
     */
    private PostedDepositIncomeSummary summarizePostedDepositIncome(String tenantId, Long mappingId) {
        return summarizePostedDepositIncomeList(findPostedDepositIncomeTransactions(tenantId, mappingId));
    }

    /**
     * 현재 주문(claim/orderPublicId)에 귀속된 posted 입금 INCOME 만 요약.
     * claim 이 없으면 매핑 전체(Path A 레거시).
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param mapping 매핑 (attribution)
     * @return 요약
     */
    private PostedDepositIncomeSummary summarizePostedDepositIncomeForCurrentOrder(
            String tenantId, Long mappingId, ConsultantClientMapping mapping) {
        // 성공/환불 SSOT — 엄격 귀속만 (orphan 합산으로 INCOME ensured 위장 금지)
        return summarizePostedDepositIncomeList(
                findAttributedPostedDepositIncomeForCurrentOrder(tenantId, mappingId, mapping));
    }

    /**
     * 환불 가드용 — 현재 주문 귀속 INCOME 중 결제 승인 이후 생성된 행만 요약.
     * 주문 claim 이 있고 결제 승인 시각을 알면 생성 시각이 없거나 승인 전인 행은 환불 대상에서 제외한다.
     * claim 이 없으면(레거시) 또는 승인 시각 미확인이면 귀속 판정 결과를 그대로 사용한다.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param mapping 매핑
     * @return 환불 대상 INCOME 요약
     */
    private PostedDepositIncomeSummary summarizeRefundableDepositIncomeForCurrentOrder(
            String tenantId, Long mappingId, ConsultantClientMapping mapping) {
        List<FinancialTransaction> attributed =
                findAttributedPostedDepositIncomeForCurrentOrder(tenantId, mappingId, mapping);
        ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
        if (claim == null || !StringUtils.hasText(claim.getOrderPublicId())) {
            return summarizePostedDepositIncomeList(attributed);
        }
        LocalDateTime paymentApprovedAt = resolveCurrentOrderPaymentApprovedAt(tenantId);
        if (paymentApprovedAt == null) {
            log.warn(
                    "🛒 쇼핑 환불 — 주문 결제 승인 시각 미확인, 귀속 INCOME 기준 진행: "
                            + "tenantId={}, mappingId={}, orderPublicId={}",
                    tenantId,
                    mappingId,
                    claim.getOrderPublicId());
            return summarizePostedDepositIncomeList(attributed);
        }
        List<FinancialTransaction> refundable = new ArrayList<>();
        for (FinancialTransaction tx : attributed) {
            if (isCreatedAtOrAfterPaymentApproval(tx, paymentApprovedAt)) {
                refundable.add(tx);
            } else {
                log.warn(
                        "🛒 쇼핑 환불 — 결제 승인 전/생성시각 미확인 INCOME 은 환불 대상 제외: "
                                + "tenantId={}, mappingId={}, orderPublicId={}, txId={}, "
                                + "createdAt={}, paymentApprovedAt={}",
                        tenantId,
                        mappingId,
                        claim.getOrderPublicId(),
                        tx.getId(),
                        tx.getCreatedAt(),
                        paymentApprovedAt);
            }
        }
        return summarizePostedDepositIncomeList(refundable);
    }

    private PostedDepositIncomeSummary summarizePostedDepositIncomeList(
            List<FinancialTransaction> posted) {
        BigDecimal incomeAmountSum = BigDecimal.ZERO;
        BigDecimal incomeFeeSum = BigDecimal.ZERO;
        int postedIncomeCount = 0;
        String depositLedgerCategory = null;
        if (posted != null) {
            for (FinancialTransaction tx : posted) {
                if (tx.getAmount() == null || tx.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                incomeAmountSum = incomeAmountSum.add(tx.getAmount());
                if (tx.getCardMerchantFeeAmount() != null
                        && tx.getCardMerchantFeeAmount().compareTo(BigDecimal.ZERO) > 0) {
                    incomeFeeSum = incomeFeeSum.add(tx.getCardMerchantFeeAmount());
                }
                postedIncomeCount++;
                if (depositLedgerCategory == null
                        && tx.getCategory() != null
                        && !tx.getCategory().isBlank()) {
                    depositLedgerCategory = tx.getCategory().trim();
                }
            }
        }
        return new PostedDepositIncomeSummary(
                incomeAmountSum, incomeFeeSum, postedIncomeCount, depositLedgerCategory);
    }

    /**
     * 현재 주문에 엄격 귀속된 posted 입금 INCOME 만.
     * claim.orderPublicId 없으면 매핑 전체(Path A).
     * orphan/타주문 행은 포함하지 않는다.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param mapping 매핑
     * @return 엄격 귀속 INCOME
     */
    private List<FinancialTransaction> findAttributedPostedDepositIncomeForCurrentOrder(
            String tenantId, Long mappingId, ConsultantClientMapping mapping) {
        List<FinancialTransaction> all = findPostedDepositIncomeTransactions(tenantId, mappingId);
        ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
        if (claim == null || !StringUtils.hasText(claim.getOrderPublicId())) {
            return all;
        }
        List<FinancialTransaction> forOrder = new ArrayList<>();
        for (FinancialTransaction tx : all) {
            if (isPostedDepositIncomeAttributedToCurrentOrder(tenantId, mapping, tx)) {
                forOrder.add(tx);
            }
        }
        return forOrder;
    }

    /**
     * remarks 에 orderPublicId 가 없는 orphan posted INCOME (heal 후보).
     * <p>
     * 매핑 본전표({@code CONSULTANT_CLIENT_MAPPING}) 출처 INCOME·현재 주문 결제 승인 전에 생성된 행·
     * 결제 승인 시각/생성 시각을 확인할 수 없는 행은 제외한다(기존 입금확인 INCOME 덮어쓰기 금지).
     * 제외된 행은 그대로 두고 호출부는 주문 스코프 신규 INCOME 생성으로 진행한다.
     * </p>
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @return orphan 목록
     */
    private List<FinancialTransaction> findOrphanPostedDepositIncomes(
            String tenantId, Long mappingId) {
        List<FinancialTransaction> all = findPostedDepositIncomeTransactions(tenantId, mappingId);
        LocalDateTime paymentApprovedAt = resolveCurrentOrderPaymentApprovedAt(tenantId);
        List<FinancialTransaction> orphans = new ArrayList<>();
        for (FinancialTransaction tx : all) {
            if (remarksContainShopOrderPublicId(tx)) {
                continue;
            }
            if (isMappingSourcedDepositIncome(tx)
                    || !isCreatedAtOrAfterPaymentApproval(tx, paymentApprovedAt)) {
                log.info(
                        "Path B PAID ERP: orphan heal 후보 제외(매핑 출처 또는 결제 전/시각 미확인): "
                                + "tenantId={}, mappingId={}, txId={}, relatedEntityType={}, "
                                + "createdAt={}, paymentApprovedAt={}",
                        tenantId,
                        mappingId,
                        tx.getId(),
                        tx.getRelatedEntityType(),
                        tx.getCreatedAt(),
                        paymentApprovedAt);
                continue;
            }
            orphans.add(tx);
        }
        return orphans;
    }

    /**
     * 현재 claim 주문의 결제 승인 시각. claim.paymentId 우선, 없으면 주문의 결제 중 최신 승인 시각.
     *
     * @param tenantId 테넌트 ID
     * @return 결제 승인 시각, 확인 불가 시 null
     */
    private LocalDateTime resolveCurrentOrderPaymentApprovedAt(String tenantId) {
        ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
        if (claim == null || !StringUtils.hasText(tenantId) || paymentRepository == null) {
            return null;
        }
        if (StringUtils.hasText(claim.getPaymentId())) {
            Optional<Payment> byPaymentId = paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(
                    tenantId, claim.getPaymentId().trim());
            if (byPaymentId != null && byPaymentId.isPresent() && byPaymentId.get().getApprovedAt() != null) {
                return byPaymentId.get().getApprovedAt();
            }
        }
        if (!StringUtils.hasText(claim.getOrderPublicId())) {
            return null;
        }
        List<Payment> payments = paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(
                tenantId, claim.getOrderPublicId().trim());
        LocalDateTime latestApprovedAt = null;
        if (payments != null) {
            for (Payment payment : payments) {
                if (payment == null || payment.getApprovedAt() == null) {
                    continue;
                }
                if (latestApprovedAt == null || payment.getApprovedAt().isAfter(latestApprovedAt)) {
                    latestApprovedAt = payment.getApprovedAt();
                }
            }
        }
        return latestApprovedAt;
    }

    /**
     * 매핑 본전표(입금확인 등) 출처 INCOME 인지.
     *
     * @param tx 재무 거래
     * @return relatedEntityType 이 CONSULTANT_CLIENT_MAPPING 이면 true
     */
    private static boolean isMappingSourcedDepositIncome(FinancialTransaction tx) {
        return tx != null
                && FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING
                        .equals(tx.getRelatedEntityType());
    }

    /**
     * 결제 승인 시각·생성 시각을 모두 알고, 생성이 승인 시각 이후(같거나 늦음)인지.
     *
     * @param tx 재무 거래
     * @param paymentApprovedAt 결제 승인 시각
     * @return 확인된 결제 이후 생성이면 true (시각 미확인은 false)
     */
    private static boolean isCreatedAtOrAfterPaymentApproval(
            FinancialTransaction tx, LocalDateTime paymentApprovedAt) {
        return tx != null
                && paymentApprovedAt != null
                && tx.getCreatedAt() != null
                && !tx.getCreatedAt().isBefore(paymentApprovedAt);
    }

    /**
     * 입금 INCOME remarks 에 orderPublicId= 식별자가 있는지.
     *
     * @param tx 재무 거래
     * @return orderPublicId 토큰이 있으면 true
     */
    private static boolean remarksContainShopOrderPublicId(FinancialTransaction tx) {
        if (tx == null || !StringUtils.hasText(tx.getRemarks())) {
            return false;
        }
        String remarks = tx.getRemarks().trim();
        int idx = remarks.indexOf("orderPublicId=");
        if (idx < 0) {
            return false;
        }
        String rest = remarks.substring(idx + "orderPublicId=".length()).trim();
        if (rest.isEmpty() || rest.startsWith("-") || rest.startsWith(";")) {
            return false;
        }
        return true;
    }

    /**
     * 주문 publicId 기준 APPROVED paymentId, 없으면 최신 paymentId.
     *
     * @param tenantId 테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @return paymentId 또는 null
     */
    /**
     * 결제 승인 시각 (tenantId 스코프). 없으면 null.
     *
     * @param tenantId  테넌트 ID
     * @param paymentId 결제 ID
     * @return approvedAt 또는 null
     */
    private LocalDateTime resolvePaymentApprovedAt(String tenantId, String paymentId) {
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(paymentId) || paymentRepository == null) {
            return null;
        }
        return paymentRepository.findByTenantIdAndPaymentIdAndIsDeletedFalse(tenantId, paymentId.trim())
                .map(Payment::getApprovedAt)
                .orElse(null);
    }

    private String resolveApprovedOrLatestPaymentId(String tenantId, String orderPublicId) {
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(orderPublicId) || paymentRepository == null) {
            return null;
        }
        Optional<Payment> approved = paymentRepository
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        tenantId, orderPublicId.trim(), Payment.PaymentStatus.APPROVED);
        if (approved.isPresent() && StringUtils.hasText(approved.get().getPaymentId())) {
            return approved.get().getPaymentId().trim();
        }
        List<Payment> any = paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(
                tenantId, orderPublicId.trim());
        if (any != null && !any.isEmpty() && StringUtils.hasText(any.get(0).getPaymentId())) {
            return any.get(0).getPaymentId().trim();
        }
        return null;
    }

    /**
     * posted 입금 INCOME 스캔 결과.
     */
    private static final class PostedDepositIncomeSummary {
        private final BigDecimal incomeAmountSum;
        private final BigDecimal incomeFeeSum;
        private final int postedIncomeCount;
        private final String depositLedgerCategory;

        private PostedDepositIncomeSummary(
                BigDecimal incomeAmountSum,
                BigDecimal incomeFeeSum,
                int postedIncomeCount,
                String depositLedgerCategory) {
            this.incomeAmountSum = incomeAmountSum != null ? incomeAmountSum : BigDecimal.ZERO;
            this.incomeFeeSum = incomeFeeSum != null ? incomeFeeSum : BigDecimal.ZERO;
            this.postedIncomeCount = postedIncomeCount;
            this.depositLedgerCategory = depositLedgerCategory;
        }
    }

    /**
     * 쇼핑 전액 환불 — posted(비 CANCELLED/REJECTED) 입금 INCOME 여부.
     *
     * @param transaction 재무 거래
     * @return posted면 true
     */
    private static boolean isPostedIncomeForShopRefund(FinancialTransaction transaction) {
        if (transaction == null) {
            return false;
        }
        FinancialTransaction.TransactionStatus status = transaction.getStatus();
        if (status == null) {
            return true;
        }
        return status != FinancialTransaction.TransactionStatus.CANCELLED
                && status != FinancialTransaction.TransactionStatus.REJECTED;
    }

    /**
     * 입금 INCOME 금액 미사용 시 매핑 금액 폴백 (paymentAmount → packagePrice → accurate).
     *
     * @param mapping 매핑
     * @return 환불 후보 금액(없으면 0)
     */
    private long resolveShopRefundAmountFallback(ConsultantClientMapping mapping) {
        if (mapping.getPaymentAmount() != null && mapping.getPaymentAmount() > 0L) {
            return mapping.getPaymentAmount();
        }
        if (mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0L) {
            return mapping.getPackagePrice();
        }
        Long accurate = amountManagementService.getAccurateTransactionAmount(mapping);
        if (accurate != null && accurate > 0L) {
            return accurate;
        }
        return 0L;
    }

    /**
     * Path B 전액 환불 회기 수 — 패키지 전체(totalSessions, 없으면 remaining+used).
     *
     * @param mapping 매핑
     * @return 환불 회기 수
     */
    private static int resolveShopFullRefundSessions(ConsultantClientMapping mapping) {
        Integer total = mapping.getTotalSessions();
        if (total != null && total > 0) {
            return total;
        }
        int remaining = mapping.getRemainingSessions() != null ? mapping.getRemainingSessions() : 0;
        int used = mapping.getUsedSessions() != null ? mapping.getUsedSessions() : 0;
        int sum = remaining + used;
        return sum > 0 ? sum : 0;
    }

    /**
     * Path B 환불/입금 표시용 — 주문 라인 titleSnapshot·grant sessions·orderPublicId·paymentId.
     * reverseSessions 후에도 라인 스냅샷이 SSOT (mapping.totalSessions=0·packageName stale 금지).
     */
    private static final class ShopOrderRefundDisplayContext {
        private final String titleSnapshot;
        private final int grantSessions;
        private final String orderPublicId;
        private final String paymentId;

        private ShopOrderRefundDisplayContext(
                String titleSnapshot, int grantSessions, String orderPublicId, String paymentId) {
            this.titleSnapshot = titleSnapshot;
            this.grantSessions = grantSessions;
            this.orderPublicId = orderPublicId;
            this.paymentId = paymentId;
        }
    }

    /**
     * 매핑에 연결된 쇼핑 주문 라인에서 환불/입금 표시 SSOT를 조회한다.
     * claim.orderPublicId 가 있으면 해당 라인을 우선(최신 id DESC 가로채기 금지).
     * claim 필드(title/payment/sessions)가 있으면 라인보다 우선.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @return 표시 컨텍스트 (없으면 빈 값)
     */
    private ShopOrderRefundDisplayContext resolveShopOrderRefundDisplayContext(
            String tenantId, Long mappingId) {
        ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
        if (!StringUtils.hasText(tenantId) || mappingId == null || shopClientOrderLineRepository == null) {
            if (claim != null && claim.hasShopIdentity()) {
                return contextFromClaim(claim, null);
            }
            return new ShopOrderRefundDisplayContext(null, 0, null, null);
        }
        List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                .findByTenantIdAndConsultantClientMappingIdInAndIsDeletedFalseOrderByIdDesc(
                        tenantId, List.of(mappingId));
        ShopClientOrderLine line = null;
        if (lines != null && !lines.isEmpty()) {
            line = ShopOrderLineDisplaySsot.resolveLineForClaim(lines, claim);
            if (line == null && (claim == null || !StringUtils.hasText(claim.getOrderPublicId()))) {
                // claim 없으면 최신 라인 (Path A / 단일 라인)
                line = lines.get(0);
            }
            // claim.orderPublicId 있는데 매칭 라인 없음 → 최신 라인 가로채기 금지(claim 값만 사용)
        }
        if (claim != null && claim.hasShopIdentity()) {
            return contextFromClaim(claim, line);
        }
        if (line == null) {
            return new ShopOrderRefundDisplayContext(null, 0, null, null);
        }
        return contextFromOrderLine(tenantId, line);
    }

    /**
     * claim 우선 + 라인 보강 표시 컨텍스트.
     *
     * @param claim Path B claim
     * @param line 매칭 라인 (nullable)
     * @return display context
     */
    private ShopOrderRefundDisplayContext contextFromClaim(
            ShopOrderIncomeClaim claim, ShopClientOrderLine line) {
        String title = StringUtils.hasText(claim.getTitleSnapshot())
                ? claim.getTitleSnapshot().trim()
                : (line != null ? ShopOrderLineDisplaySsot.resolveTitleSnapshot(line) : null);
        int grantSessions = 0;
        if (claim.getSessionCount() != null
                && claim.getSessionCount() >= ShopSessionCountConstants.MIN_SESSION_COUNT) {
            grantSessions = claim.getSessionCount();
        } else if (line != null) {
            grantSessions = resolveGrantSessionsFromOrderLine(line);
        }
        String orderPublicId = StringUtils.hasText(claim.getOrderPublicId())
                ? claim.getOrderPublicId().trim()
                : null;
        if (orderPublicId == null && line != null && line.getClientOrder() != null
                && StringUtils.hasText(line.getClientOrder().getPublicId())) {
            orderPublicId = line.getClientOrder().getPublicId().trim();
        }
        String paymentId = StringUtils.hasText(claim.getPaymentId())
                ? claim.getPaymentId().trim()
                : null;
        if (paymentId == null && StringUtils.hasText(orderPublicId) && paymentRepository != null) {
            String tenantId = TenantContextHolder.getTenantId();
            if (StringUtils.hasText(tenantId)) {
                paymentId = resolvePaymentIdForOrder(tenantId, orderPublicId);
            }
        }
        return new ShopOrderRefundDisplayContext(title, grantSessions, orderPublicId, paymentId);
    }

    /**
     * 주문 라인에서 표시 컨텍스트 구성.
     *
     * @param tenantId 테넌트 ID
     * @param line 주문 라인
     * @return display context
     */
    private ShopOrderRefundDisplayContext contextFromOrderLine(String tenantId, ShopClientOrderLine line) {
        String title = ShopOrderLineDisplaySsot.resolveTitleSnapshot(line);
        int grantSessions = resolveGrantSessionsFromOrderLine(line);
        final String orderPublicId;
        if (line.getClientOrder() != null && StringUtils.hasText(line.getClientOrder().getPublicId())) {
            orderPublicId = line.getClientOrder().getPublicId().trim();
        } else {
            orderPublicId = null;
        }
        String paymentId = resolvePaymentIdForOrder(tenantId, orderPublicId);
        return new ShopOrderRefundDisplayContext(title, grantSessions, orderPublicId, paymentId);
    }

    /**
     * 주문 publicId 기준 paymentId (APPROVED 우선).
     *
     * @param tenantId 테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @return paymentId 또는 null
     */
    private String resolvePaymentIdForOrder(String tenantId, String orderPublicId) {
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(orderPublicId) || paymentRepository == null) {
            return null;
        }
        Optional<String> approvedPaymentId = paymentRepository
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        tenantId, orderPublicId, Payment.PaymentStatus.APPROVED)
                .map(Payment::getPaymentId)
                .filter(StringUtils::hasText);
        if (approvedPaymentId.isPresent()) {
            return approvedPaymentId.get().trim();
        }
        List<Payment> any = paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(
                tenantId, orderPublicId);
        if (any != null && !any.isEmpty() && StringUtils.hasText(any.get(0).getPaymentId())) {
            return any.get(0).getPaymentId().trim();
        }
        return null;
    }

    /**
     * 주문 라인 스냅샷 기준 grant 회기수 (sessionCountSnapshot × quantity).
     *
     * @param line 주문 라인
     * @return 회기수 (없으면 0)
     */
    private static int resolveGrantSessionsFromOrderLine(ShopClientOrderLine line) {
        if (line == null) {
            return 0;
        }
        int perUnit = 0;
        Integer snapshot = line.getSessionCountSnapshot();
        if (snapshot != null && snapshot >= ShopSessionCountConstants.MIN_ASSESSMENT_SESSION_COUNT) {
            // 스냅샷 0(검사) 은 SKU 현재값으로 대체하지 않고 0 grant
            perUnit = snapshot;
        } else if (line.getSku() != null
                && line.getSku().getSessionCount() != null
                && line.getSku().getSessionCount() >= ShopSessionCountConstants.MIN_SESSION_COUNT) {
            perUnit = line.getSku().getSessionCount();
        }
        if (perUnit < ShopSessionCountConstants.MIN_SESSION_COUNT) {
            return 0;
        }
        int quantity = line.getQuantity() != null
                ? line.getQuantity()
                : ShopSessionCountConstants.MIN_SESSION_COUNT;
        return ShopSessionCountConstants.resolveSessionsToGrant(perUnit, quantity);
    }

    /**
     * 상담료 입금 INCOME 금액 SSOT.
     * Path B claim.cashDueMinor 우선 → 주문 cashDueMinor / PG APPROVED → lineTotal.
     * claim.orderPublicId 라인만 사용(최신 라인 가로채기 금지).
     * Path B 에서는 {@code getAccurateTransactionAmount}(packagePrice) fallback 금지.
     *
     * @param mapping 매핑
     * @return 양수 금액 또는 null
     */
    private Long resolveConsultationIncomeAmount(ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getId() == null) {
            return null;
        }
        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
        if (StringUtils.hasText(tenantId) && shopClientOrderLineRepository != null) {
            List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                    .findByTenantIdAndConsultantClientMappingIdInAndIsDeletedFalseOrderByIdDesc(
                            tenantId, List.of(mapping.getId()));
            ShopClientOrderLine line = null;
            if (lines != null && !lines.isEmpty()) {
                line = ShopOrderLineDisplaySsot.resolveLineForClaim(lines, claim);
                if (line == null && (claim == null || !StringUtils.hasText(claim.getOrderPublicId()))) {
                    line = lines.get(0);
                }
            }

            // claim.cashDue 우선 (Path B fulfill SSOT)
            if (claim != null && claim.getCashDueMinor() != null && claim.getCashDueMinor() > 0L) {
                syncMappingAmountsFromOrderSsot(mapping, line, claim.getCashDueMinor(), claim);
                log.info(
                        "💰 Path B INCOME 금액 = claim.cashDueMinor: mappingId={}, amount={}, orderPublicId={}",
                        mapping.getId(),
                        claim.getCashDueMinor(),
                        claim.getOrderPublicId());
                return claim.getCashDueMinor();
            }

            if (line != null) {
                Long lineTotal = line.getLineTotalMinor();
                Long cashDue = null;
                String orderPublicId = null;
                if (line.getClientOrder() != null) {
                    cashDue = line.getClientOrder().getCashDueMinor();
                    if (StringUtils.hasText(line.getClientOrder().getPublicId())) {
                        orderPublicId = line.getClientOrder().getPublicId().trim();
                    }
                }
                Long pgApprovedAmount = resolveApprovedPaymentAmountMinor(tenantId, orderPublicId);

                if (cashDue != null && cashDue > 0L) {
                    if (lineTotal != null && lineTotal > 0L && !lineTotal.equals(cashDue)) {
                        log.warn(
                                "⚠️ Path B INCOME: lineTotal({}) ≠ cashDue({}) — cashDue 우선: mappingId={}",
                                lineTotal,
                                cashDue,
                                mapping.getId());
                    }
                    syncMappingAmountsFromOrderSsot(mapping, line, cashDue, claim);
                    log.info(
                            "💰 Path B INCOME 금액 = 주문 cashDueMinor: mappingId={}, amount={}",
                            mapping.getId(),
                            cashDue);
                    return cashDue;
                }
                if (pgApprovedAmount != null && pgApprovedAmount > 0L) {
                    if (lineTotal != null && lineTotal > 0L && !lineTotal.equals(pgApprovedAmount)) {
                        log.warn(
                                "⚠️ Path B INCOME: lineTotal({}) ≠ PG APPROVED({}) — PG 우선: mappingId={}",
                                lineTotal,
                                pgApprovedAmount,
                                mapping.getId());
                    }
                    syncMappingAmountsFromOrderSsot(mapping, line, pgApprovedAmount, claim);
                    log.info(
                            "💰 Path B INCOME 금액 = PG APPROVED amount: mappingId={}, amount={}",
                            mapping.getId(),
                            pgApprovedAmount);
                    return pgApprovedAmount;
                }
                if (lineTotal != null && lineTotal > 0L) {
                    syncMappingAmountsFromOrderSsot(mapping, line, lineTotal, claim);
                    log.info(
                            "💰 Path B INCOME 금액 = 주문 라인 lineTotalMinor: mappingId={}, amount={}, title={}",
                            mapping.getId(),
                            lineTotal,
                            line.getTitleSnapshot());
                    return lineTotal;
                }
                log.error(
                        "❌ Path B INCOME 금액 미결정 — packagePrice fallback 금지: mappingId={}, "
                                + "lineTotal={}, cashDue={}, pgApproved={}",
                        mapping.getId(),
                        lineTotal,
                        cashDue,
                        pgApprovedAmount);
                return null;
            }
            // claim 에 주문 identity 가 있을 때만 Path B fail-closed.
            // 빈 claim(환불 5-arg 등)은 Path A packagePrice fallback 허용.
            if (claim != null && claim.hasShopIdentity()) {
                log.error(
                        "❌ Path B INCOME 금액 미결정(claim·라인): mappingId={}, orderPublicId={}",
                        mapping.getId(),
                        claim.getOrderPublicId());
                return null;
            }
        }
        // Path A: paymentAmount 와 packagePrice 불일치 시 payment 우선
        if (mapping.getPaymentAmount() != null && mapping.getPaymentAmount() > 0L
                && mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0L
                && !mapping.getPaymentAmount().equals(mapping.getPackagePrice())) {
            log.warn(
                    "⚠️ INCOME 금액 paymentAmount 우선(packagePrice 불일치): mappingId={}, payment={}, package={}",
                    mapping.getId(),
                    mapping.getPaymentAmount(),
                    mapping.getPackagePrice());
            return mapping.getPaymentAmount();
        }
        return amountManagementService.getAccurateTransactionAmount(mapping);
    }

    /**
     * 주문 publicId 기준 PG APPROVED 결제 금액(원).
     *
     * @param tenantId 테넌트 ID
     * @param orderPublicId 주문 공개 ID
     * @return 양수 금액 또는 null
     */
    private Long resolveApprovedPaymentAmountMinor(String tenantId, String orderPublicId) {
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(orderPublicId) || paymentRepository == null) {
            return null;
        }
        return paymentRepository
                .findFirstByTenantIdAndOrderIdAndStatusAndIsDeletedFalseOrderByIdDesc(
                        tenantId, orderPublicId.trim(), Payment.PaymentStatus.APPROVED)
                .map(Payment::getAmount)
                .filter(amount -> amount != null && amount.compareTo(BigDecimal.ZERO) > 0)
                .map(BigDecimal::longValue)
                .orElse(null);
    }

    /**
     * Path B — 매핑 packageName/packagePrice/paymentAmount 를 주문 PAID SSOT 금액으로 강제 동기화.
     * claim/line titleSnapshot 우선 (stale mapping.packageName「테스트 1,000원」금지).
     *
     * @param mapping 매핑
     * @param line 주문 라인
     * @param ssotAmount 주문 PAID SSOT (cashDue/PG/line)
     */
    private void syncMappingAmountsFromOrderSsot(
            ConsultantClientMapping mapping, ShopClientOrderLine line, long ssotAmount) {
        syncMappingAmountsFromOrderSsot(mapping, line, ssotAmount, DEPOSIT_INCOME_CLAIM.get());
    }

    /**
     * Path B — claim/line title·금액으로 packageName/price/paymentAmount 동기화.
     *
     * @param mapping 매핑
     * @param line 주문 라인 (nullable)
     * @param ssotAmount 주문 PAID SSOT
     * @param claim Path B claim (nullable)
     */
    private void syncMappingAmountsFromOrderSsot(
            ConsultantClientMapping mapping,
            ShopClientOrderLine line,
            long ssotAmount,
            ShopOrderIncomeClaim claim) {
        if (mapping == null || ssotAmount <= 0L) {
            return;
        }
        boolean dirty = false;
        String titleSsot = null;
        if (claim != null && StringUtils.hasText(claim.getTitleSnapshot())) {
            titleSsot = claim.getTitleSnapshot().trim();
        } else if (line != null && StringUtils.hasText(line.getTitleSnapshot())) {
            titleSsot = line.getTitleSnapshot().trim();
        }
        if (StringUtils.hasText(titleSsot) && !titleSsot.equals(mapping.getPackageName())) {
            mapping.setPackageName(titleSsot);
            dirty = true;
        }
        if (!Long.valueOf(ssotAmount).equals(mapping.getPackagePrice())) {
            mapping.setPackagePrice(ssotAmount);
            dirty = true;
        }
        if (!Long.valueOf(ssotAmount).equals(mapping.getPaymentAmount())) {
            mapping.setPaymentAmount(ssotAmount);
            dirty = true;
        }
        // Path B PortOne — CREDIT_CARD 강제 (CASH 오표기·confirmPayment 스킵 갭)
        String pathBMethod = PaymentMethodSsotConstants.CODE_CREDIT_CARD;
        if (!pathBMethod.equals(mapping.getPaymentMethod())) {
            mapping.setPaymentMethod(pathBMethod);
            dirty = true;
        }
        if (dirty && mapping.getId() != null) {
            mappingRepository.save(mapping);
        }
    }

    /**
     * 입금 INCOME 적요용 상품명 — Path B titleSnapshot 우선.
     *
     * @param mapping 매핑
     * @return 표시명
     */
    private String resolveIncomePackageDisplayName(ConsultantClientMapping mapping) {
        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        if (StringUtils.hasText(tenantId) && mapping.getId() != null) {
            ShopOrderRefundDisplayContext ctx =
                    resolveShopOrderRefundDisplayContext(tenantId, mapping.getId());
            if (StringUtils.hasText(ctx.titleSnapshot)) {
                return ctx.titleSnapshot.trim();
            }
        }
        return mapping.getPackageName() != null
                ? mapping.getPackageName()
                : AdminServiceUserFacingMessages.FALLBACK_PACKAGE_DISPLAY_NAME;
    }

    /**
     * 입금 INCOME 적요용 결제수단 표시. PortOne/ONLINE → 온라인(카드). CARD → CREDIT_CARD 정규화.
     * 현금(CASH) 오표기 금지.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @return 표시 문자열
     */
    private String resolveIncomePaymentMethodDisplay(String tenantId, ConsultantClientMapping mapping) {
        String canonical = resolveIncomePaymentMethodCanonical(tenantId, mapping);
        Payment payment = findPaymentForMapping(tenantId, mapping);
        PaymentSource paymentSource = PaymentSourceResolver.resolve(
                payment,
                PaymentSourceResolver.hasAdminPaymentEvidence(
                        mapping.getPaymentMethod(), mapping.getPaymentStatus()));
        if (paymentSource == PaymentSource.ONLINE
                || PaymentMethodSsotConstants.CODE_CREDIT_CARD.equals(canonical)
                || PaymentMethodSsotConstants.CODE_DEBIT_CARD.equals(canonical)
                || PaymentConstants.METHOD_CARD.equalsIgnoreCase(
                        mapping.getPaymentMethod() != null ? mapping.getPaymentMethod() : "")) {
            return AdminServiceUserFacingMessages.PAYMENT_METHOD_DISPLAY_ONLINE_CARD;
        }
        if (StringUtils.hasText(canonical)) {
            return canonical;
        }
        return AdminServiceUserFacingMessages.PAYMENT_METHOD_UNSPECIFIED;
    }

    /**
     * 입금 INCOME 요청용 결제수단 canonical. Path B CARD → CREDIT_CARD.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @return canonical code 또는 null
     */
    private String resolveIncomePaymentMethodCanonical(String tenantId, ConsultantClientMapping mapping) {
        String raw = mapping.getPaymentMethod();
        if (!StringUtils.hasText(raw)) {
            // Path B shop reference 가 있으면 PG 카드로 간주
            if (StringUtils.hasText(mapping.getPaymentReference())
                    && findPaymentForMapping(tenantId, mapping) != null) {
                return PaymentMethodSsotConstants.CODE_CREDIT_CARD;
            }
            return null;
        }
        if (PaymentConstants.METHOD_CARD.equalsIgnoreCase(raw.trim())
                || PaymentMethodSsotConstants.CODE_CREDIT_CARD.equalsIgnoreCase(raw.trim())) {
            return PaymentMethodSsotConstants.CODE_CREDIT_CARD;
        }
        // Path B 쇼핑·PortOne: CASH/기타로 남아 있어도 PG 결제면 CREDIT_CARD
        if (isShopOrderLinkedMapping(mapping) || findPaymentForMapping(tenantId, mapping) != null) {
            if (PaymentMethodSsotConstants.CODE_CASH.equalsIgnoreCase(raw.trim())
                    || PaymentConstants.METHOD_CASH.equalsIgnoreCase(raw.trim())) {
                return PaymentMethodSsotConstants.CODE_CREDIT_CARD;
            }
        }
        if (paymentMethodSsotService != null && StringUtils.hasText(tenantId)) {
            String normalized = paymentMethodSsotService.normalizeToCanonicalCodeValue(tenantId, raw);
            if (StringUtils.hasText(normalized)) {
                // 레거시 CARD alias 가 CASH 로 잘못 매핑되지 않도록 카드 계열 보호
                if (PaymentMethodSsotConstants.CODE_CASH.equals(normalized)
                        && (PaymentConstants.METHOD_CARD.equalsIgnoreCase(raw.trim())
                                || raw.trim().toUpperCase().contains("CARD"))) {
                    return PaymentMethodSsotConstants.CODE_CREDIT_CARD;
                }
                return normalized;
            }
        }
        return raw.trim();
    }

    /**
     * 매핑 소속 테넌트 ID 조회 (consultant 또는 client의 tenantId)
     */
    private String getTenantIdFromMapping(ConsultantClientMapping mapping) {
        if (mapping == null) {
            return null;
        }
        if (mapping.getConsultant() != null && mapping.getConsultant().getTenantId() != null) {
            return mapping.getConsultant().getTenantId();
        }
        if (mapping.getClient() != null && mapping.getClient().getTenantId() != null) {
            return mapping.getClient().getTenantId();
        }
        return null;
    }

    /**
     * 프리랜서 급여 프로필인 경우에만 상담료 총 입금액 기준 사업소득 원천징수(3.3%) 예정액을 반환합니다.
     * 부가세(VAT)와 별개이며, 매출(입금) 총액은 {@code amount}와 동일하게 유지합니다.
     * 활성 급여 프로필이 복수인 경우 {@code updatedAt} 최신 1건을 사용합니다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping  매핑
     * @param grossAmountKrw 총 입금 금액(원)
     * @return 원천징수 예정액(원 단위 절사), 해당 없으면 0
     */
    private BigDecimal resolveFreelanceWithholdingTaxAmount(String tenantId, ConsultantClientMapping mapping,
            long grossAmountKrw) {
        if (grossAmountKrw <= 0 || tenantId == null || tenantId.isEmpty()) {
            return BigDecimal.ZERO;
        }
        if (mapping.getConsultant() == null || mapping.getConsultant().getId() == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal nationalRate = salaryTaxRateLookupService.getWithholdingNationalRate(tenantId);
        BigDecimal localRate = salaryTaxRateLookupService.getWithholdingLocalRate(tenantId);
        return consultantSalaryProfileRepository
                .findFirstByTenantIdAndConsultantIdAndIsActiveTrueOrderByUpdatedAtDescIdDesc(tenantId,
                        mapping.getConsultant().getId())
                .filter(p -> FreelanceWithholdingTaxUtil.CONSULTANT_SALARY_TYPE_FREELANCE.equals(p.getSalaryType()))
                .map(p -> FreelanceWithholdingTaxUtil.calculateWithholdingTaxAmount(
                        grossAmountKrw, nationalRate, localRate))
                .orElse(BigDecimal.ZERO);
    }

    /**
     * 상담료 입금 INCOME SSOT 작성.
     * <p>
     * {@code throwOnSkip=false}: 금액 불가·중복 검사 예외 시 조용히 return.
     * {@code throwOnSkip=true}(입금 확인·{@link #ensureConsultationDepositIncome}·환불 수리): 금액 불가·중복 검사
     * 예외는 재전파. 이미 중복 INCOME 이 있으면 멱등 정상 종료. 현재 호출처는 모두 true 다.
     * </p>
     *
     * @param mapping 상담 매핑
     * @param throwOnSkip 스킵 조건에서 예외를 던질지
     * @return 이 영속성 컨텍스트에서 사후 조회가 안전하면 true.
     *         주문 스코프 unique 레이스로 승자 행을 다른 트랜잭션에서 확인했으면 false
     *         (실패한 insert 가 남은 세션을 조회하면 auto-flush {@code AssertionFailure} 가 난다).
     * @author MindGarden
     * @since 2026-09-19
     */
    private boolean createConsultationIncomeTransaction(ConsultantClientMapping mapping, boolean throwOnSkip) {
        log.info("💰 [중앙화] 상담료 수입 거래 생성 시작: MappingID={}", mapping.getId());

        boolean institutionLinkPrepaid = isInstitutionLinkPaymentTiming(mapping);
        // Path B(claim): relatedEntityId=shop_client_orders.id + SHOP_ORDER_CONSULTATION
        // (매핑당 본전표·ADDITIONAL 2슬롯 UK 회피). 비-Path B: 매핑 본전표 슬롯.
        String relatedEntityTypeForCreate = institutionLinkPrepaid
                ? FinancialTransactionConstants.RELATED_ENTITY_INSTITUTION_LINK_PREPAID
                : FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING;
        Long relatedEntityIdForCreate = mapping.getId();
        
        try {
            String tenantIdForDup = getTenantIdFromMapping(mapping);
            if (tenantIdForDup == null || tenantIdForDup.isEmpty()) {
                tenantIdForDup = TenantContextHolder.getTenantId();
            }
            if (institutionLinkPrepaid) {
                if (tenantIdForDup != null && !tenantIdForDup.isEmpty()
                        && financialTransactionRepository
                        .existsByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndTransactionTypeAndIsDeletedFalse(
                                tenantIdForDup,
                                mapping.getId(),
                                FinancialTransactionConstants.RELATED_ENTITY_INSTITUTION_LINK_PREPAID,
                                FinancialTransaction.TransactionType.INCOME)) {
                    log.warn("🚫 타기관 선납 중복 거래 방지: MappingID={} 수입 거래가 이미 존재합니다. 정상 종료합니다.",
                            mapping.getId());
                    return true;
                }
            } else if (tenantIdForDup != null && !tenantIdForDup.isEmpty()) {
                ShopOrderIncomeClaim claimForDup = DEPOSIT_INCOME_CLAIM.get();
                boolean pathBOrderScoped = claimForDup != null && claimForDup.hasShopIdentity();
                if (pathBOrderScoped) {
                    // Path B: 엄격 주문 귀속 INCOME 만 중복 — orphan/타주문 있으면 신규(주문 스코프 키)
                    List<FinancialTransaction> forOrder =
                            findAttributedPostedDepositIncomeForCurrentOrder(
                                    tenantIdForDup, mapping.getId(), mapping);
                    if (!forOrder.isEmpty()) {
                        log.warn(
                                "🚫 중복 거래 방지(현재 주문 귀속): MappingID={} orderPublicId={} posted INCOME 존재. 정상 종료.",
                                mapping.getId(),
                                claimForDup.getOrderPublicId());
                        return true;
                    }
                    Long shopOrderId = resolveShopOrderEntityIdForPathBIncome(
                            tenantIdForDup, mapping.getId());
                    if (shopOrderId == null) {
                        String orderPublicId = claimForDup.getOrderPublicId() != null
                                ? claimForDup.getOrderPublicId().trim() : "-";
                        if (throwOnSkip) {
                            throw new IllegalStateException(String.format(
                                    AdminServiceUserFacingMessages.MSG_SHOP_INCOME_ORDER_ENTITY_UNRESOLVED_FMT,
                                    tenantIdForDup,
                                    mapping.getId(),
                                    orderPublicId));
                        }
                        log.warn(
                                "Path B PAID ERP: 주문 엔티티 미해석 — INCOME 스킵: tenantId={}, mappingId={}, orderPublicId={}",
                                tenantIdForDup,
                                mapping.getId(),
                                orderPublicId);
                        return true;
                    }
                    relatedEntityIdForCreate = shopOrderId;
                    relatedEntityTypeForCreate =
                            FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION;
                    if (financialTransactionRepository
                            .existsByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndTransactionTypeAndIsDeletedFalse(
                                    tenantIdForDup,
                                    shopOrderId,
                                    FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION,
                                    FinancialTransaction.TransactionType.INCOME)) {
                        log.warn(
                                "🚫 중복 거래 방지(주문 스코프): MappingID={} shopOrderId={} SHOP_ORDER_CONSULTATION INCOME 존재. 정상 종료.",
                                mapping.getId(),
                                shopOrderId);
                        return true;
                    }
                    log.info(
                            "Path B PAID ERP: 주문 스코프 INCOME 기표: tenantId={}, mappingId={}, shopOrderId={}, orderPublicId={}",
                            tenantIdForDup,
                            mapping.getId(),
                            shopOrderId,
                            claimForDup.getOrderPublicId());
                } else if (ConsultationDepositIncomeLedger.hasPostedMappingSlotIncome(
                        financialTransactionRepository, tenantIdForDup, mapping.getId())) {
                    // 본전표·추가 회기 슬롯. 카테고리·금액이 다른 옛 결제확인 행도 여기 걸린다.
                    log.warn("🚫 중복 거래 방지: MappingID={}에 대한 posted 수입 거래가 이미 존재합니다. 정상 종료합니다.",
                            mapping.getId());
                    return true;
                } else if (hasPostedConsultationDepositIncome(tenantIdForDup, mapping.getId())) {
                    // 주문 스코프(SHOP_ORDER_CONSULTATION) posted INCOME. 매핑 슬롯 키와 다르다.
                    log.warn("🚫 중복 거래 방지: MappingID={}에 대한 주문 스코프 posted 수입 거래가 이미 존재합니다. 정상 종료합니다.",
                            mapping.getId());
                    return true;
                }
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("❌ 중복 거래 확인 중 오류 발생: MappingID={}, Error: {}", mapping.getId(), e.getMessage(), e);
            if (throwOnSkip) {
                throw new IllegalStateException(
                        "중복 거래 확인 중 오류: MappingID=" + mapping.getId() + ", error=" + e.getMessage(),
                        e);
            }
            return true; // 예외 발생 시에도 정상 종료하여 부모 트랜잭션에 영향을 주지 않음
        }
        
        Long accurateAmount = resolveConsultationIncomeAmount(mapping);
        
        if (accurateAmount == null || accurateAmount <= 0) {
            log.error("❌ 유효한 거래 금액을 결정할 수 없습니다: MappingID={}", mapping.getId());
            if (throwOnSkip) {
                throw new IllegalStateException(
                        "유효한 거래 금액을 결정할 수 없습니다: MappingID=" + mapping.getId());
            }
            return true;
        }
        
        AmountManagementService.AmountConsistencyResult consistency = 
            amountManagementService.checkAmountConsistency(mapping.getId());
        
        if (!consistency.isConsistent()) {
            log.warn("⚠️ 금액 일관성 문제 감지: {}", consistency.getInconsistencyReason());
            log.warn("💡 권장사항: {}", consistency.getRecommendation());
        }
        
        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        BigDecimal withholdingTax = resolveFreelanceWithholdingTaxAmount(tenantId, mapping, accurateAmount);
        BigDecimal grossAmountBd = BigDecimal.valueOf(accurateAmount);
        BigDecimal vatRate = salaryTaxRateLookupService.getVatRate(tenantId);
        TaxCalculationUtil.TaxCalculationResult consultationTax =
                TaxCalculationUtil.calculateTaxFromPayment(grossAmountBd, vatRate);
        DepositIncomeLedgerCopy ledgerCopy = buildDepositIncomeLedgerCopy(
                tenantId,
                mapping,
                accurateAmount,
                consultationTax,
                withholdingTax,
                institutionLinkPrepaid);
        FinancialTransactionRequest request = FinancialTransactionRequest.builder()
                .transactionType("INCOME")
                .category(institutionLinkPrepaid
                        ? FinancialTransactionConstants.CATEGORY_INSTITUTION_LINK_PREPAID
                        : FinancialTransactionConstants.CATEGORY_CONSULTATION_FEE)
                .subcategory(institutionLinkPrepaid
                        ? FinancialTransactionConstants.SUBCATEGORY_INSTITUTION_LINK_PREPAID
                        : "CONSULTATION_FEE")
                .amount(consultationTax.getAmountIncludingTax()) // 부가세 포함 총액(결제 자동 생성과 동일)
                .taxAmount(consultationTax.getVatAmount())
                .withholdingTaxAmount(withholdingTax)
                .amountBeforeTax(consultationTax.getAmountExcludingTax())
                .cardMerchantFeeAmount(resolveMappingCardMerchantFee(
                        tenantId, consultationTax.getAmountIncludingTax(), mapping,
                        java.time.LocalDate.now()))
                .description(ledgerCopy.description)
                .transactionDate(java.time.LocalDate.now())
                .relatedEntityId(relatedEntityIdForCreate)
                .relatedEntityType(relatedEntityTypeForCreate)
                .tenantId(tenantId) // 테넌트 명시: createTransaction 시 tenantId 누락 방지
                .branchCode(null) // 표준화 2025-12-06: 브랜치 코드 사용 금지
                .taxIncluded(true)
                .paymentMethod(ledgerCopy.paymentMethodCanonical)
                .remarks(ledgerCopy.remarks)
                .build();
        
        com.coresolution.consultation.dto.FinancialTransactionResponse response;
        try {
            response = financialTransactionService.createTransaction(request, null);
        } catch (DataIntegrityViolationException div) {
            // 실패한 insert 가 남은 세션을 조회하면 auto-flush AssertionFailure(null id).
            // 주문 스코프만 새 트랜잭션에서 승자 행을 보고, 보이면 이 세션은 더 조회하지 않는다.
            log.warn(
                    "Path B PAID ERP: INCOME create unique 충돌 MappingID={} relatedEntityId={} relatedEntityType={} root={}",
                    mapping.getId(),
                    relatedEntityIdForCreate,
                    relatedEntityTypeForCreate,
                    NestedExceptionUtils.getMostSpecificCause(div).getMessage());
            if (!institutionLinkPrepaid
                    && FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION
                            .equals(relatedEntityTypeForCreate)
                    && shopOrderConsultationIncomeExistsInNewTransaction(
                            tenantId, relatedEntityIdForCreate)) {
                log.warn(
                        "Path B PAID ERP: 주문 스코프 INCOME UK 레이스 — 다른 트랜잭션의 기존 행 확인, 멱등 성공: "
                                + "MappingID={} shopOrderId={}",
                        mapping.getId(),
                        relatedEntityIdForCreate);
                return false;
            }
            if (!throwOnSkip) {
                return true;
            }
            if (!institutionLinkPrepaid
                    && FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION
                            .equals(relatedEntityTypeForCreate)) {
                throw new IllegalStateException(String.format(
                        AdminServiceUserFacingMessages.MSG_SHOP_INCOME_ORDER_SCOPED_UK_RACE_RETRY_FMT,
                        mapping.getId(),
                        relatedEntityIdForCreate), div);
            }
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_SHOP_INCOME_UNIQUE_CONFLICT_FMT,
                    mapping.getId(),
                    relatedEntityTypeForCreate), div);
        }
        if (response == null || response.getId() == null) {
            if (throwOnSkip) {
                throw new IllegalStateException(String.format(
                        "Path B PAID ERP: createTransaction 응답 없음(COMPLETED 금지): MappingID=%s",
                        mapping.getId()));
            }
            log.error("❌ createTransaction 응답 없음: MappingID={}", mapping.getId());
            return true;
        }

        try {
            FinancialTransaction transaction =
                financialTransactionRepository.findByTenantIdAndId(tenantId, response.getId()).orElse(null);
            if (transaction == null) {
                if (throwOnSkip) {
                    throw new IllegalStateException(String.format(
                            "Path B PAID ERP: 생성 INCOME 재조회 실패(COMPLETED 금지): MappingID=%s, txId=%s",
                            mapping.getId(),
                            response.getId()));
                }
                log.error(
                        "❌ 생성 INCOME 재조회 실패: MappingID={}, txId={}",
                        mapping.getId(),
                        response.getId());
                return true;
            }
            transaction.complete(); // 완료 상태로 변경
            transaction.setApprovedAt(java.time.LocalDateTime.now());
            financialTransactionRepository.save(transaction);
            log.info("💚 매칭 연동 거래 즉시 완료 처리: TransactionID={}, relatedEntityId={}, relatedEntityType={}",
                    response.getId(), relatedEntityIdForCreate, relatedEntityTypeForCreate);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("거래 완료 처리 실패: {}", e.getMessage(), e);
            if (throwOnSkip) {
                throw new IllegalStateException(String.format(
                        "Path B PAID ERP: 생성 INCOME complete 실패(COMPLETED 금지): MappingID=%s, txId=%s, error=%s",
                        mapping.getId(),
                        response.getId(),
                        e.getMessage()), e);
            }
        }

        if (mapping.getPaymentAmount() != null && !accurateAmount.equals(mapping.getPaymentAmount())) {
            amountManagementService.recordAmountChange(mapping.getId(), 
                mapping.getPaymentAmount(), accurateAmount, 
                AdminServiceUserFacingMessages.AMOUNT_CHANGE_REASON_ERP_ACCURATE_PACKAGE, "SYSTEM_AUTO");
        }
        
        log.info("✅ [중앙화] 상담료 수입 거래 생성 완료: MappingID={}, AccurateAmount={}원, institutionLinkPrepaid={}, relatedEntityId={}, relatedEntityType={}",
            mapping.getId(), accurateAmount, institutionLinkPrepaid, relatedEntityIdForCreate, relatedEntityTypeForCreate);
        return true;
    }

    /**
     * 주문 스코프 INCOME unique 레이스의 승자 행을 현재 영속성 컨텍스트 밖에서 확인한다.
     *
     * @param tenantId 테넌트 ID
     * @param shopOrderId shop_client_orders.id
     * @return 삭제되지 않은 SHOP_ORDER_CONSULTATION INCOME 이 있으면 true
     */
    private boolean shopOrderConsultationIncomeExistsInNewTransaction(String tenantId, Long shopOrderId) {
        if (!StringUtils.hasText(tenantId) || shopOrderId == null || transactionManager == null) {
            return false;
        }
        org.springframework.transaction.support.TransactionTemplate template =
                new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        template.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setReadOnly(true);
        try {
            Boolean exists = template.execute(status -> financialTransactionRepository
                    .existsByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndTransactionTypeAndIsDeletedFalse(
                            tenantId,
                            shopOrderId,
                            FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION,
                            FinancialTransaction.TransactionType.INCOME));
            return Boolean.TRUE.equals(exists);
        } catch (org.springframework.transaction.TransactionSuspensionNotSupportedException ex) {
            // JpaTransactionManager 는 일시정지를 지원한다. 미지원 매니저는 별도 세션을 열 수 없다.
            log.warn(
                    "주문 스코프 INCOME 승자 확인을 현재 호출에서 수행합니다(트랜잭션 일시정지 미지원): shopOrderId={}",
                    shopOrderId);
            return financialTransactionRepository
                    .existsByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndTransactionTypeAndIsDeletedFalse(
                            tenantId,
                            shopOrderId,
                            FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION,
                            FinancialTransaction.TransactionType.INCOME);
        }
    }

    /**
     * Path B 현재 주문 INCOME 기표용 shop_client_orders.id 해석.
     *
     * <p>claim.orderPublicId(또는 표시 컨텍스트)로 주문 라인을 찾아 주문 PK 를 반환한다.
     * 레거시 매핑 슬롯(본전표·ADDITIONAL)을 heal/재사용하지 않는다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @return shop_client_orders.id 또는 해석 실패 시 null
     */
    private Long resolveShopOrderEntityIdForPathBIncome(String tenantId, Long mappingId) {
        if (!StringUtils.hasText(tenantId) || mappingId == null || shopClientOrderLineRepository == null) {
            return null;
        }
        String orderPublicId = null;
        ShopOrderIncomeClaim claim = DEPOSIT_INCOME_CLAIM.get();
        if (claim != null && StringUtils.hasText(claim.getOrderPublicId())) {
            orderPublicId = claim.getOrderPublicId().trim();
        }
        if (!StringUtils.hasText(orderPublicId)) {
            ShopOrderRefundDisplayContext displayCtx =
                    resolveShopOrderRefundDisplayContext(tenantId, mappingId);
            if (StringUtils.hasText(displayCtx.orderPublicId)) {
                orderPublicId = displayCtx.orderPublicId.trim();
            }
        }
        if (!StringUtils.hasText(orderPublicId)) {
            return null;
        }
        List<ShopClientOrderLine> byPublicId = shopClientOrderLineRepository
                .findByTenantIdAndClientOrderPublicIdInAndIsDeletedFalseOrderByIdDesc(
                        tenantId, List.of(orderPublicId));
        if (byPublicId != null) {
            for (ShopClientOrderLine line : byPublicId) {
                if (line != null && line.getClientOrder() != null && line.getClientOrder().getId() != null) {
                    return line.getClientOrder().getId();
                }
            }
        }
        List<ShopClientOrderLine> byMapping = shopClientOrderLineRepository
                .findByTenantIdAndConsultantClientMappingIdInAndIsDeletedFalseOrderByIdDesc(
                        tenantId, List.of(mappingId));
        if (byMapping != null) {
            for (ShopClientOrderLine line : byMapping) {
                if (line == null || line.getClientOrder() == null) {
                    continue;
                }
                ShopClientOrder order = line.getClientOrder();
                if (order.getId() != null
                        && StringUtils.hasText(order.getPublicId())
                        && orderPublicId.equals(order.getPublicId().trim())) {
                    return order.getId();
                }
            }
        }
        return null;
    }

    /**
     * 매핑 INCOME용 카드 가맹점 수수료(D5).
     * <p>
     * {@link PaymentSourceResolver} 로 ONLINE일 때만 fee 산출.
     * CARD 단독으로 ONLINE 판정하지 않음. MANUAL/터미널·오프라인 → 0
     * (일괄 입력·평균요율은 {@code FinancialTransactionForm}/{@code resolveCardMerchantFeeForRequest} 경로).
     * ONLINE: PG 정산내역 JSON만({@link CardMerchantFeeFromPaymentJsonUtil} —
     * settlement.fees / amount−payOutAmount / merchantFee 등). 요율 추정 금지.
     * 정산 수수료 미존재(PAID 시점) → 0(gross). tenantId blank → fail-closed.
     * </p>
     *
     * @param tenantId 테넌트 ID
     * @param grossAmount 승인·청구 총액(amount=gross 유지)
     * @param mapping 매핑
     * @param transactionDate 거래일
     * @return 수수료(원). ONLINE이 아니거나 정산 JSON 없으면 0
     * @throws IllegalStateException tenantId blank
     */
    private BigDecimal resolveMappingCardMerchantFee(String tenantId, BigDecimal grossAmount,
            ConsultantClientMapping mapping, java.time.LocalDate transactionDate) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalStateException(
                    AdminServiceUserFacingMessages.MSG_TENANT_ID_REQUIRED_SHOP_MAPPING_REFUND);
        }
        if (mapping == null || grossAmount == null || grossAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }

        Payment payment = findPaymentForMapping(tenantId, mapping);
        PaymentSource paymentSource = PaymentSourceResolver.resolve(
                payment,
                PaymentSourceResolver.hasAdminPaymentEvidence(
                        mapping.getPaymentMethod(), mapping.getPaymentStatus()));
        if (paymentSource != PaymentSource.ONLINE) {
            return BigDecimal.ZERO;
        }

        if (transactionDate == null
                || transactionDate.isBefore(CardMerchantFeeConstants.FEE_EFFECTIVE_FROM)) {
            return BigDecimal.ZERO;
        }

        BigDecimal fromPgJson = CardMerchantFeeFromPaymentJsonUtil.resolveCardMerchantFee(payment, log);
        if (fromPgJson != null && fromPgJson.compareTo(BigDecimal.ZERO) > 0) {
            return fromPgJson;
        }
        return BigDecimal.ZERO;
    }

    /**
     * 매핑 paymentReference → PG Payment 행 조회 (tenant 격리).
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @return Payment 또는 null
     */
    private Payment findPaymentForMapping(String tenantId, ConsultantClientMapping mapping) {
        if (paymentRepository == null || mapping == null) {
            return null;
        }
        String orderId = mapping.getPaymentReference();
        if (orderId == null || orderId.isBlank()) {
            return null;
        }
        List<Payment> payments = paymentRepository.findByTenantIdAndOrderIdAndIsDeletedFalse(
                tenantId, orderId.trim());
        if (payments == null || payments.isEmpty()) {
            return null;
        }
        return payments.get(0);
    }
    
     /**
     * 추가 회기 수입 거래 생성 (추가 매칭 입금 확인용). 입금 확인 트랜잭션에 참여하며,
     * 중복 확인·기록·완료 처리 중 실패는 예외로 올려 입금 확인 전체를 롤백시킨다.
     * 이미 같은 추가 회기 INCOME 이 있으면 멱등 정상 종료.
     *
     * @param mapping 추가 매칭
     * @param additionalPaymentAmount 추가 결제 금액
     * @throws IllegalStateException 테넌트 미확인·중복 확인 실패·기록 응답 없음·완료 처리 실패
     */
    private void createAdditionalSessionIncomeTransaction(ConsultantClientMapping mapping, Long additionalPaymentAmount) {
        log.info("💰 [중앙화] 추가 회기 수입 거래 생성 시작: MappingID={}, AdditionalAmount={}",
            mapping.getId(), additionalPaymentAmount);

        Long transactionAmount = additionalPaymentAmount != null ? additionalPaymentAmount : 0L;

        if (transactionAmount <= 0) {
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_ADDITIONAL_INCOME_AMOUNT_MISSING_FMT, mapping.getId()));
        }

        String tenantIdForAdditional = getTenantIdFromMapping(mapping);
        if (tenantIdForAdditional == null || tenantIdForAdditional.isEmpty()) {
            tenantIdForAdditional = TenantContextHolder.getTenantId();
        }
        if (tenantIdForAdditional == null || tenantIdForAdditional.isEmpty()) {
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_TENANT_REQUIRED_CONSULTATION_INCOME_FMT, mapping.getId()));
        }

        boolean exists;
        try {
            exists = ConsultationDepositIncomeLedger.hasPostedMappingSlotIncome(
                    financialTransactionRepository, tenantIdForAdditional, mapping.getId());
        } catch (RuntimeException e) {
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_ADDITIONAL_INCOME_DUP_CHECK_FAILED_FMT, mapping.getId()), e);
        }
        if (exists) {
            log.warn("🚫 중복 거래 방지: MappingID={}에 대한 추가 회기 수입 거래가 이미 존재합니다.", mapping.getId());
            return;
        }

        int additionalSessions = extractAdditionalSessionsFromNotes(mapping.getNotes());

        BigDecimal withholdingAdditional = resolveFreelanceWithholdingTaxAmount(tenantIdForAdditional, mapping,
                transactionAmount);
        BigDecimal grossAdditionalBd = BigDecimal.valueOf(transactionAmount);
        BigDecimal vatRateForAdditional = salaryTaxRateLookupService.getVatRate(tenantIdForAdditional);
        TaxCalculationUtil.TaxCalculationResult additionalTax =
                TaxCalculationUtil.calculateTaxFromPayment(grossAdditionalBd, vatRateForAdditional);
        String additionalDescription = String.format(AdminServiceUserFacingMessages.DESC_ADDITIONAL_SESSION_INCOME_FMT,
                mapping.getPackageName() != null ? mapping.getPackageName()
                        : AdminServiceUserFacingMessages.FALLBACK_PACKAGE_DISPLAY_NAME,
                additionalSessions,
                mapping.getPaymentMethod() != null ? mapping.getPaymentMethod()
                        : AdminServiceUserFacingMessages.PAYMENT_METHOD_UNSPECIFIED,
                transactionAmount);
        additionalDescription = additionalDescription + String.format(
                AdminServiceUserFacingMessages.DESC_TAX_SPLIT_SUFFIX_FMT,
                additionalTax.getAmountExcludingTax().longValue(),
                additionalTax.getVatAmount().longValue());
        if (withholdingAdditional.compareTo(BigDecimal.ZERO) > 0) {
            additionalDescription = additionalDescription + String.format(
                    AdminServiceUserFacingMessages.DESC_WITHHOLDING_SUFFIX_FMT,
                    withholdingAdditional.longValue());
        }

        FinancialTransactionRequest request = FinancialTransactionRequest.builder()
                .transactionType("INCOME")
                .category(FinancialTransactionConstants.CATEGORY_CONSULTATION_FEE) // 필수 필드: 상담료 수입 거래
                .subcategory(FinancialTransactionConstants.SUBCATEGORY_ADDITIONAL_CONSULTATION) // 추가 회기 세부카테고리
                .amount(additionalTax.getAmountIncludingTax())
                .taxAmount(additionalTax.getVatAmount())
                .withholdingTaxAmount(withholdingAdditional)
                .amountBeforeTax(additionalTax.getAmountExcludingTax())
                .cardMerchantFeeAmount(resolveMappingCardMerchantFee(
                        tenantIdForAdditional, additionalTax.getAmountIncludingTax(), mapping,
                        java.time.LocalDate.now()))
                .description(additionalDescription)
                .transactionDate(java.time.LocalDate.now())
                .relatedEntityId(mapping.getId())
                .relatedEntityType(FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_ADDITIONAL)
                .tenantId(tenantIdForAdditional)
                .taxIncluded(true)
                .remarks(withholdingAdditional.compareTo(BigDecimal.ZERO) > 0
                        ? AdminServiceUserFacingMessages.REMARKS_WITHHOLDING_VS_VAT_NOTE
                        : null)
                .build();
        
        com.coresolution.consultation.dto.FinancialTransactionResponse response = 
            financialTransactionService.createTransaction(request, null);
        if (response == null || response.getId() == null) {
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_ADDITIONAL_INCOME_CREATE_RESPONSE_MISSING_FMT,
                    mapping.getId()));
        }

        FinancialTransaction transaction = financialTransactionRepository
                .findByTenantIdAndId(tenantIdForAdditional, response.getId())
                .orElseThrow(() -> new IllegalStateException(String.format(
                        AdminServiceUserFacingMessages.MSG_ADDITIONAL_INCOME_RELOAD_FAILED_FMT,
                        mapping.getId(), response.getId())));
        transaction.complete();
        transaction.setApprovedAt(java.time.LocalDateTime.now());
        financialTransactionRepository.save(transaction);
        log.info("💚 추가 회기 거래 즉시 완료 처리: TransactionID={}", response.getId());
        
        log.info("✅ [중앙화] 추가 회기 수입 거래 생성 완료: MappingID={}, AdditionalAmount={}원, AdditionalSessions={}회", 
            mapping.getId(), transactionAmount, additionalSessions);
    }
    
     /**
     * Notes에서 추가 회기수 추출
     */
    private int extractAdditionalSessionsFromNotes(String notes) {
        if (notes == null || notes.trim().isEmpty()) {
            return 0;
        }
        
        try {
            String[] lines = notes.split("\n");
            for (String line : lines) {
                if (line.contains(AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_MARKER)) {
                    if (line.matches(".*\\d+회.*")) {
                        String sessionStr = line.replaceAll(".*?(\\d+)회.*", "$1");
                        return Integer.parseInt(sessionStr);
                    }
                    return 10;
                }
            }
        } catch (Exception e) {
            log.warn("Notes에서 추가 회기수 추출 실패: {}", e.getMessage());
        }
        
        return 10; // 기본값
    }
    
     /**
     * 상담료 환불 거래 자동 생성 (Path A 호환 — category=OTHER, fee=0).
     * 회계: AccountingServiceImpl에서 환불부채 2단계 분개 (비용/매출환입↔환불부채, 환불부채↔현금)로 처리됨.
     *
     * @param mapping 매핑
     * @param refundedSessions 환불 회기
     * @param refundAmount 환불 금액
     * @param reason 사유
     */
    private void createConsultationRefundTransaction(
            ConsultantClientMapping mapping, int refundedSessions, long refundAmount, String reason) {
        String packageOverride = null;
        String remarksOverride = null;
        if (mapping != null && mapping.getId() != null && isShopOrderLinkedMapping(mapping)) {
            String tenantId = getTenantIdFromMapping(mapping);
            if (tenantId == null || tenantId.isEmpty()) {
                tenantId = TenantContextHolder.getTenantId();
            }
            if (StringUtils.hasText(tenantId)) {
                ShopOrderRefundDisplayContext shopCtx =
                        resolveShopOrderRefundDisplayContext(tenantId, mapping.getId());
                if (StringUtils.hasText(shopCtx.titleSnapshot)) {
                    packageOverride = shopCtx.titleSnapshot.trim();
                }
                if (StringUtils.hasText(shopCtx.orderPublicId) || StringUtils.hasText(shopCtx.paymentId)) {
                    remarksOverride = String.format(
                            AdminServiceUserFacingMessages.REMARKS_SHOP_ORDER_INCOME_FMT,
                            StringUtils.hasText(shopCtx.orderPublicId) ? shopCtx.orderPublicId.trim() : "-",
                            StringUtils.hasText(shopCtx.paymentId) ? shopCtx.paymentId.trim() : "-");
                }
            }
        }
        createConsultationRefundTransaction(
                mapping,
                refundedSessions,
                refundAmount,
                reason,
                null,
                BigDecimal.ZERO,
                packageOverride,
                remarksOverride);
    }

    /**
     * 상담료 환불 거래 자동 생성.
     * Path B(쇼핑): 입금 INCOME과 동일 장부({@code ledgerCategory})로 반대전표 EXPENSE 생성.
     * Path A: {@code ledgerCategory} null/blank → {@link FinancialTransactionConstants#CATEGORY_OTHER}.
     * EXPENSE {@code amount}=INCOME gross 합, {@code cardMerchantFeeAmount}=INCOME fee 합 (fee orphan 금지).
     *
     * @param mapping 매핑
     * @param refundedSessions 환불 회기
     * @param refundAmount 환불 금액(입금 posted INCOME 합에서 산출; 하드코딩 금지)
     * @param reason 사유
     * @param ledgerCategory 장부 category(null/blank → OTHER)
     * @param cardMerchantFeeAmount INCOME fee 합(null→0). fee&gt;0이면 분개 D5 역분개
     */
    private void createConsultationRefundTransaction(
            ConsultantClientMapping mapping,
            int refundedSessions,
            long refundAmount,
            String reason,
            String ledgerCategory,
            BigDecimal cardMerchantFeeAmount) {
        createConsultationRefundTransaction(
                mapping,
                refundedSessions,
                refundAmount,
                reason,
                ledgerCategory,
                cardMerchantFeeAmount,
                null,
                null);
    }

    /**
     * 상담료 환불 거래 자동 생성 (상품명·비고 오버라이드 — Path B 주문 라인 SSOT).
     *
     * @param mapping 매핑
     * @param refundedSessions 환불 회기(원복 전 grant / 주문 라인 스냅샷)
     * @param refundAmount 환불 금액
     * @param reason 사유
     * @param ledgerCategory 장부 category
     * @param cardMerchantFeeAmount INCOME fee 합
     * @param packageDisplayNameOverride null이면 mapping.packageName
     * @param remarksOverride null이면 비고 없음
     */
    private void createConsultationRefundTransaction(
            ConsultantClientMapping mapping,
            int refundedSessions,
            long refundAmount,
            String reason,
            String ledgerCategory,
            BigDecimal cardMerchantFeeAmount,
            String packageDisplayNameOverride,
            String remarksOverride) {
        log.info("상담료 환불 거래 생성 시작: MappingID={}, RefundAmount={}, fee={}, ledgerCategory={}",
            mapping.getId(), refundAmount, cardMerchantFeeAmount, ledgerCategory);

        if (refundAmount <= 0) {
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_SHOP_REFUND_AMOUNT_REQUIRED_FMT,
                    getTenantIdFromMapping(mapping),
                    mapping.getId()));
        }

        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isEmpty()) {
            tenantId = TenantContextHolder.getTenantId();
        }
        String packageDisplay = StringUtils.hasText(packageDisplayNameOverride)
                ? packageDisplayNameOverride.trim()
                : null;
        // Path B: packageDisplayNameOverride 필수(호출측 fail-closed). Path A 레거시만 mapping.packageName.
        if (!StringUtils.hasText(packageDisplay)) {
            packageDisplay = mapping.getPackageName() != null
                    ? mapping.getPackageName()
                    : AdminServiceUserFacingMessages.FALLBACK_PACKAGE_DISPLAY_NAME;
        }
        BigDecimal grossRefundBd = BigDecimal.valueOf(refundAmount);
        BigDecimal feeAmount = cardMerchantFeeAmount != null ? cardMerchantFeeAmount : BigDecimal.ZERO;
        if (feeAmount.compareTo(BigDecimal.ZERO) < 0) {
            feeAmount = BigDecimal.ZERO;
        }
        if (feeAmount.compareTo(grossRefundBd) >= 0 && feeAmount.compareTo(BigDecimal.ZERO) > 0) {
            throw new IllegalStateException(String.format(
                    "환불 EXPENSE net(실지급)≤0 fail-closed: tenantId=%s, mappingId=%s, gross=%s, fee=%s",
                    tenantId, mapping.getId(), grossRefundBd, feeAmount));
        }
        BigDecimal vatRateForRefund = salaryTaxRateLookupService.getVatRate(tenantId);
        TaxCalculationUtil.TaxCalculationResult refundTax =
                TaxCalculationUtil.calculateTaxFromPayment(grossRefundBd, vatRateForRefund);
        String refundDescription = String.format(AdminServiceUserFacingMessages.DESC_CONSULTATION_REFUND_FMT,
                packageDisplay,
                refundedSessions,
                reason != null ? reason : AdminServiceUserFacingMessages.DEFAULT_REFUND_REASON_ADMIN_PROCESS);
        refundDescription = refundDescription + String.format(AdminServiceUserFacingMessages.DESC_TAX_SPLIT_SUFFIX_FMT,
                refundTax.getAmountExcludingTax().longValue(),
                refundTax.getVatAmount().longValue());

        if (tenantId != null && !tenantId.isEmpty() && mapping.getId() != null) {
            List<FinancialTransaction> existingRefunds = financialTransactionRepository
                    .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndIsDeletedFalse(
                            tenantId,
                            mapping.getId(),
                            RELATED_ENTITY_TYPE_MAPPING_REFUND);
            // Path B: 멱등 키 = orderPublicId(remarks). 상품명·회기만으로 타주문 슬롯과 충돌/오판 금지.
            String currentOrderPublicId = extractOrderPublicIdFromRemarks(remarksOverride);
            boolean pathBOrderScoped = StringUtils.hasText(currentOrderPublicId);
            boolean hasMatchingPosted = false;
            for (FinancialTransaction existing : existingRefunds) {
                if (!FinancialTransaction.TransactionType.EXPENSE.equals(existing.getTransactionType())) {
                    continue;
                }
                // 전액 전표 멱등은 CONSULTATION_REFUND 만 판정 — 부분환불 전표는 매칭·슬롯 해제 대상 아님
                if (StringUtils.hasText(existing.getSubcategory())
                        && !REFUND_SUBCATEGORY_FULL.equals(existing.getSubcategory())) {
                    continue;
                }
                FinancialTransaction.TransactionStatus st = existing.getStatus();
                boolean terminalStatus = st == FinancialTransaction.TransactionStatus.CANCELLED
                        || st == FinancialTransaction.TransactionStatus.REJECTED;
                boolean sameOrderAttribution = pathBOrderScoped
                        && hasOrderPublicIdInRemarks(existing.getRemarks(), currentOrderPublicId);
                boolean ssotMatch = isRefundExpenseDescriptionSsotMatch(
                        existing.getDescription(), packageDisplay, refundedSessions);

                // A) 현재 주문 귀속·비취소 posted → 멱등 no-op (재INSERT 금지)
                if (!terminalStatus && pathBOrderScoped && sameOrderAttribution && ssotMatch) {
                    hasMatchingPosted = true;
                    continue;
                }
                // Path A(주문 identity 없음): 적요 SSOT만으로 멱등 유지
                if (!terminalStatus && !pathBOrderScoped && ssotMatch) {
                    hasMatchingPosted = true;
                    continue;
                }

                // B) 타주문 점유 / SSOT 불일치 / CANCELLED·REJECTED(is_deleted=false) — UK 슬롯 해제
                // cancel()-only 금지: is_deleted 유지 시 uk_financial_transactions_dedupe 충돌
                log.warn(
                        "🛒 Path B 환불 EXPENSE UK 슬롯 해제(soft-delete)+재기표: mappingId={}, txId={}, "
                                + "status={}, sameOrder={}, ssotMatch={}, currentOrderPublicId={}, oldDesc={}",
                        mapping.getId(),
                        existing.getId(),
                        st,
                        sameOrderAttribution,
                        ssotMatch,
                        currentOrderPublicId,
                        existing.getDescription());
                releaseMappingRefundExpenseUkSlot(tenantId, mapping.getId(), existing);
            }
            if (hasMatchingPosted) {
                log.warn(
                        "🚫 중복 환불 거래 방지: MappingID={} orderPublicId={} 전체환불 FT 이미 존재(주문 귀속·SSOT 일치)",
                        mapping.getId(),
                        currentOrderPublicId);
                return;
            }
        }
        String resolvedCategory = (ledgerCategory != null && !ledgerCategory.isBlank())
                ? ledgerCategory.trim()
                : FinancialTransactionConstants.CATEGORY_OTHER;

        FinancialTransactionRequest request = FinancialTransactionRequest.builder()
                .transactionType("EXPENSE") // 환불은 지출
                .category(resolvedCategory)
                .subcategory(REFUND_SUBCATEGORY_FULL) // 환불 세부카테고리
                .amount(refundTax.getAmountIncludingTax())
                .taxAmount(refundTax.getVatAmount())
                .amountBeforeTax(refundTax.getAmountExcludingTax())
                .cardMerchantFeeAmount(feeAmount)
                .description(refundDescription)
                .transactionDate(java.time.LocalDate.now())
                .relatedEntityId(mapping.getId())
                .relatedEntityType(FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_REFUND)
                .tenantId(tenantId)
                .taxIncluded(true)
                .remarks(StringUtils.hasText(remarksOverride) ? remarksOverride.trim() : null)
                .build();

        financialTransactionService.createTransaction(request, null);

        log.info("✅ 상담료 환불 거래 생성 완료: MappingID={}, RefundAmount={}, fee={}, category={}, package={}",
            mapping.getId(), refundAmount, feeAmount, resolvedCategory, packageDisplay);
    }

    /**
     * Path B 환불 EXPENSE description 이 titleSnapshot·회기 SSOT 와 일치하는지.
     *
     * @param description 기존 EXPENSE 적요
     * @param packageDisplay 기대 상품명
     * @param refundedSessions 기대 회기수
     * @return SSOT 일치 시 true
     */
    private static boolean isRefundExpenseDescriptionSsotMatch(
            String description, String packageDisplay, int refundedSessions) {
        if (!StringUtils.hasText(description) || !StringUtils.hasText(packageDisplay) || refundedSessions <= 0) {
            return false;
        }
        String sessionsToken = refundedSessions + "회기";
        return description.contains(packageDisplay.trim()) && description.contains(sessionsToken);
    }

    /**
     * {@code uk_financial_transactions_dedupe} REFUND EXPENSE 슬롯 해제.
     * {@link FinancialTransaction#cancel()} 은 status만 바꾸므로 {@code is_deleted=true} 필수.
     * {@link FinancialTransactionServiceImpl#deleteTransaction} 과 동일 soft-delete 패턴.
     *
     * <p>순서: (1) 동일 UK 의 is_deleted=1 tombstone 이관(vacate) + flush
     * → (2) 활성 점유 건 cancel+soft-delete + save + flush.
     * flush 누락 시 persistence context 에만 UPDATE 가 남고 이어지는 INSERT 가
     * Duplicate {@code uk_financial_transactions_dedupe} 로 실패한다.</p>
     *
     * @param tenantId        테넌트 ID (호출부 fail-closed 검증값)
     * @param relatedEntityId 매핑 ID
     * @param existing        점유 중인 REFUND EXPENSE ({@code is_deleted=false})
     */
    private void releaseMappingRefundExpenseUkSlot(
            String tenantId, Long relatedEntityId, FinancialTransaction existing) {
        if (existing == null) {
            return;
        }
        if (!StringUtils.hasText(tenantId) || relatedEntityId == null) {
            throw new IllegalStateException(
                    "Path B 환불 UK 슬롯 해제 fail-closed: tenantId/relatedEntityId 필수"
                            + " txId=" + existing.getId());
        }

        vacateMappingRefundExpenseUkTombstones(tenantId.trim(), relatedEntityId);

        existing.cancel();
        existing.setIsDeleted(true);
        financialTransactionRepository.save(existing);
        financialTransactionRepository.flush();
    }

    /**
     * 동일 UK 튜플의 soft-delete tombstone 을 archive relatedEntityType 으로 이관해
     * is_deleted=1 슬롯을 비운다. (하드 DELETE 없음)
     *
     * @param tenantId        테넌트 ID (필수)
     * @param relatedEntityId 매핑 ID (필수)
     */
    private void vacateMappingRefundExpenseUkTombstones(String tenantId, Long relatedEntityId) {
        List<FinancialTransaction> tombstones = financialTransactionRepository
                .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndTransactionTypeAndIsDeletedTrue(
                        tenantId,
                        relatedEntityId,
                        FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_REFUND,
                        FinancialTransaction.TransactionType.EXPENSE);
        if (tombstones == null || tombstones.isEmpty()) {
            return;
        }
        for (FinancialTransaction tombstone : tombstones) {
            if (tombstone == null) {
                continue;
            }
            tombstone.setRelatedEntityType(
                    FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_REFUND_ARCHIVED);
            // UK (tenant, related_entity_id, type, tx_type, is_deleted) — id null 로 다중 archive 충돌 방지
            tombstone.setRelatedEntityId(null);
            financialTransactionRepository.save(tombstone);
            log.warn(
                    "🛒 Path B 환불 EXPENSE UK tombstone 이관(archive): tenantId={}, mappingId={}, txId={}",
                    tenantId,
                    relatedEntityId,
                    tombstone.getId());
        }
        financialTransactionRepository.flush();
    }

    /**
     * remarks 에 특정 {@code orderPublicId} 가 포함되는지.
     * {@link AdminServiceUserFacingMessages#REMARKS_SHOP_ORDER_INCOME_FMT} /
     * {@link AdminServiceUserFacingMessages#REMARKS_SHOP_ORDER_REFUND_FMT} 형식 가정.
     *
     * @param remarks FT remarks
     * @param orderPublicId 현재 주문 공개 ID
     * @return 동일 orderPublicId 토큰이 있으면 true
     */
    private static boolean hasOrderPublicIdInRemarks(String remarks, String orderPublicId) {
        if (!StringUtils.hasText(remarks) || !StringUtils.hasText(orderPublicId)) {
            return false;
        }
        String expected = orderPublicId.trim();
        String parsed = extractOrderPublicIdFromRemarks(remarks);
        return StringUtils.hasText(parsed) && expected.equals(parsed);
    }

    /**
     * remarks 에서 {@code orderPublicId=} 값을 파싱한다.
     * {@code -}·공란·세미콜론만 있으면 null (미귀속).
     *
     * @param remarks FT remarks ({@code orderPublicId=…; paymentId=…})
     * @return orderPublicId 또는 null
     */
    private static String extractOrderPublicIdFromRemarks(String remarks) {
        if (!StringUtils.hasText(remarks)) {
            return null;
        }
        String trimmed = remarks.trim();
        int idx = trimmed.indexOf("orderPublicId=");
        if (idx < 0) {
            return null;
        }
        String rest = trimmed.substring(idx + "orderPublicId=".length()).trim();
        if (rest.isEmpty() || rest.startsWith("-") || rest.startsWith(";")) {
            return null;
        }
        int end = rest.length();
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == ';' || Character.isWhitespace(c)) {
                end = i;
                break;
            }
        }
        String value = rest.substring(0, end).trim();
        return StringUtils.hasText(value) ? value : null;
    }

    /**
     * 환불 이력 packageName — titleSnapshot(productTitle) 우선, stale mapping.packageName 금지.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @return 표시명
     */
    private String resolveRefundHistoryPackageDisplayName(String tenantId, ConsultantClientMapping mapping) {
        String productTitle = resolveRefundHistoryProductTitle(tenantId, mapping);
        if (StringUtils.hasText(productTitle)) {
            return productTitle;
        }
        return mapping != null && mapping.getPackageName() != null
                ? mapping.getPackageName()
                : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN;
    }

    /**
     * 환불 이력 productTitle — 주문 라인 titleSnapshot.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 매핑
     * @return titleSnapshot 또는 null
     */
    private String resolveRefundHistoryProductTitle(String tenantId, ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getId() == null || !StringUtils.hasText(tenantId)) {
            return null;
        }
        ShopOrderRefundDisplayContext ctx =
                resolveShopOrderRefundDisplayContext(tenantId, mapping.getId());
        return StringUtils.hasText(ctx.titleSnapshot) ? ctx.titleSnapshot.trim() : null;
    }
    
     /**
     * 부분 환불 상담료 거래 자동 생성 (중앙화된 금액 관리 사용).
     * 회계: AccountingServiceImpl에서 환불부채 2단계 분개로 처리됨.
     */
    private void createPartialConsultationRefundTransaction(ConsultantClientMapping mapping, int refundSessions, long refundAmount, String reason) {
        log.info("💰 [중앙화] 부분 환불 거래 생성 시작: MappingID={}, RefundSessions={}, RefundAmount={}", 
            mapping.getId(), refundSessions, refundAmount);
        
        if (refundAmount <= 0) {
            log.warn("유효하지 않은 부분 환불 금액: {}", refundAmount);
            return;
        }
        
        
        AmountManagementService.AmountConsistencyResult consistency = 
            amountManagementService.checkAmountConsistency(mapping.getId());
        
        if (consistency != null && !consistency.isConsistent()) {
            log.warn("⚠️ 부분 환불 시 금액 일관성 문제 감지: {}", consistency.getInconsistencyReason());
            log.warn("💡 권장사항: {}", consistency.getRecommendation());
        }

        String tenantIdForPartial = getTenantIdFromMapping(mapping);
        if (tenantIdForPartial == null || tenantIdForPartial.isEmpty()) {
            tenantIdForPartial = TenantContextHolder.getTenantId();
        }
        BigDecimal grossPartialBd = BigDecimal.valueOf(refundAmount);
        BigDecimal vatRateForPartial = salaryTaxRateLookupService.getVatRate(tenantIdForPartial);
        TaxCalculationUtil.TaxCalculationResult partialRefundTax =
                TaxCalculationUtil.calculateTaxFromPayment(grossPartialBd, vatRateForPartial);
        // Path A shop-linked: titleSnapshot SSOT (stale mapping.packageName「무료1회」금지)
        String partialPackageDisplay = resolveIncomePackageDisplayName(mapping);
        String partialRefundDescription = String.format(
                AdminServiceUserFacingMessages.DESC_CONSULTATION_PARTIAL_REFUND_FMT,
                StringUtils.hasText(partialPackageDisplay)
                        ? partialPackageDisplay
                        : AdminServiceUserFacingMessages.FALLBACK_PACKAGE_DISPLAY_NAME,
                refundSessions,
                reason != null ? reason : AdminServiceUserFacingMessages.DEFAULT_REFUND_REASON_ADMIN_PROCESS,
                mapping.getRemainingSessions() - refundSessions);
        partialRefundDescription = partialRefundDescription + String.format(
                AdminServiceUserFacingMessages.DESC_TAX_SPLIT_SUFFIX_FMT,
                partialRefundTax.getAmountExcludingTax().longValue(),
                partialRefundTax.getVatAmount().longValue());

        // 멱등 키 = 부분 환불 건(회기 수·금액·사유·잔여회기 → 적요/금액). 매핑 단위로 막으면 2번째 부분환불 누락.
        // uk_financial_transactions_dedupe 는 (매핑, 타입)당 활성 1건 → 2번째부터 순번 relatedEntityType 슬롯 사용.
        String partialRelatedEntityType = RELATED_ENTITY_TYPE_MAPPING_PARTIAL_REFUND;
        if (tenantIdForPartial != null && !tenantIdForPartial.isEmpty() && mapping.getId() != null) {
            boolean baseSlotOccupied = financialTransactionRepository
                    .existsByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndTransactionTypeAndIsDeletedFalse(
                            tenantIdForPartial, mapping.getId(), RELATED_ENTITY_TYPE_MAPPING_PARTIAL_REFUND,
                            FinancialTransaction.TransactionType.EXPENSE);
            if (baseSlotOccupied) {
                List<FinancialTransaction> existingPartials =
                        findActivePartialRefundExpenses(tenantIdForPartial, mapping.getId());
                BigDecimal partialAmount = partialRefundTax.getAmountIncludingTax();
                String descriptionKey = partialRefundDescription;
                boolean sameRequestExists = existingPartials.stream()
                        .anyMatch(ft -> isSamePartialRefundRequest(ft, partialAmount, descriptionKey));
                if (existingPartials.isEmpty() || sameRequestExists) {
                    log.warn("🚫 중복 부분환불 거래 방지: MappingID={} 동일 부분환불 건 FT 이미 존재 (회기={}, 금액={})",
                            mapping.getId(), refundSessions, refundAmount);
                    return;
                }
                partialRelatedEntityType = resolveNextPartialRefundRelatedEntityType(existingPartials);
            }
        }
        
        FinancialTransactionRequest request = FinancialTransactionRequest.builder()
                .transactionType("EXPENSE") // 환불은 지출
                .category(FinancialTransactionConstants.CATEGORY_OTHER)
                .subcategory("CONSULTATION_PARTIAL_REFUND") // 부분 환불 세부카테고리
                .amount(partialRefundTax.getAmountIncludingTax())
                .taxAmount(partialRefundTax.getVatAmount())
                .amountBeforeTax(partialRefundTax.getAmountExcludingTax())
                .description(partialRefundDescription)
                .transactionDate(java.time.LocalDate.now())
                .relatedEntityId(mapping.getId())
                .relatedEntityType(partialRelatedEntityType)
                .tenantId(tenantIdForPartial)
                .branchCode(null) // 표준화 2025-12-06: 브랜치 코드 사용 금지
                .taxIncluded(true)
                .build();
        
        com.coresolution.consultation.dto.FinancialTransactionResponse response = 
            financialTransactionService.createTransaction(request, null);
        if (response == null || response.getId() == null) {
            throw new IllegalStateException("부분 환불 전표 생성 결과가 없습니다: mappingId=" + mapping.getId());
        }
        
        FinancialTransaction transaction = (tenantIdForPartial != null && !tenantIdForPartial.isEmpty() && response.getId() != null)
            ? financialTransactionRepository.findByTenantIdAndId(tenantIdForPartial, response.getId()).orElse(null)
            : null;
        if (transaction != null) {
            transaction.complete(); // 완료 상태로 변경
            transaction.setApprovedAt(java.time.LocalDateTime.now());
            financialTransactionRepository.save(transaction);
            log.info("💚 부분 환불 거래 즉시 완료 처리: TransactionID={}", response.getId());
        }
        
        // 부분 환불 시 매핑 notes/version은 부모 트랜잭션(partialRefundMapping)에서 한 번만 갱신함.
        // 여기서 recordAmountChange를 호출하면 T3에서 mapping.save()로 version이 올라가
        // 부모 복귀 후 StaleStateException이 발생하므로, 부분 환불 경로에서는 호출하지 않음.
        // 금액 변경 이력 문구는 T1의 refundNote에 이미 포함됨.
        
        log.info("✅ [중앙화] 부분 환불 거래 생성 완료: MappingID={}, RefundSessions={}, RefundAmount={}원", 
            mapping.getId(), refundSessions, refundAmount);
    }

    /**
     * 매핑의 활성(비삭제) 부분 환불 EXPENSE — 기본 슬롯 + 순번 슬롯 전체 (tenantId 필수).
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     * @return 부분 환불 EXPENSE 목록 (없으면 빈 목록)
     */
    private List<FinancialTransaction> findActivePartialRefundExpenses(String tenantId, Long mappingId) {
        List<FinancialTransaction> rows = financialTransactionRepository
                .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeStartingWithAndIsDeletedFalse(
                        tenantId, mappingId, RELATED_ENTITY_TYPE_MAPPING_PARTIAL_REFUND);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream()
                .filter(java.util.Objects::nonNull)
                .filter(ft -> FinancialTransaction.TransactionType.EXPENSE.equals(ft.getTransactionType()))
                .filter(ft -> isPartialRefundRelatedEntityType(ft.getRelatedEntityType()))
                .collect(Collectors.toList());
    }

    /**
     * 매핑의 활성 부분 환불 EXPENSE 금액 합 (CANCELLED·REJECTED 제외, tenantId 필수).
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     * @return 이미 환불한 금액 (없으면 0)
     */
    private long sumActivePartialRefundAmount(String tenantId, Long mappingId) {
        return sumActivePartialRefundAmount(tenantId, mappingId, null);
    }

    /**
     * 매핑의 활성 부분 환불 EXPENSE 금액 합 — {@code notBefore} 이전 생성분 제외.
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     * @param notBefore 기준 시각 (null 이면 전체)
     * @return 이미 환불한 금액 (없으면 0)
     */
    private long sumActivePartialRefundAmount(String tenantId, Long mappingId, LocalDateTime notBefore) {
        if (!StringUtils.hasText(tenantId) || mappingId == null) {
            return 0L;
        }
        return MappingPartialRefundLedger.sumActivePartialRefundAmount(
                findActivePartialRefundExpenses(tenantId, mappingId), notBefore);
    }

    /**
     * 환불 가능액 = 결제액 - 사용분 - 이미 환불한 금액 (환불 회기 비례).
     *
     * <p>부분 환불은 totalSessions 만 줄이고 packagePrice 는 유지하므로, 순결제액(결제액 - 기환불액)을
     * 현재 totalSessions 로 나눈 단가로 계산한다. 기존 비례식(packagePrice/totalSessions)·순결제액을
     * 상한으로 두어 미사용분을 넘지 않는다.</p>
     *
     * <p>회기 단가는 원래 총 회기({@link #resolveOriginalTotalSessions}) 기준 단가도 상한으로 둔다.
     * 차감된 totalSessions 로 결제액을 나누면 단가가 부풀어 과다 환불된다.</p>
     *
     * @param packagePrice          결제액(매핑 packagePrice)
     * @param totalSessions         현재 총 회기(부분 환불 차감 후)
     * @param originalTotalSessions 원래 총 회기(부분 환불 차감 전)
     * @param refundSessions        환불 회기
     * @param alreadyRefunded       이미 환불한 금액(활성 부분 환불 EXPENSE 합)
     * @return 환불 가능액 (0 이상)
     * @see #previewPartialRefund(Long, int)
     */
    static long calculateRefundableAmount(Long packagePrice, int totalSessions, int originalTotalSessions,
            int refundSessions, long alreadyRefunded) {
        if (packagePrice == null || packagePrice <= 0 || totalSessions <= 0 || refundSessions <= 0) {
            return 0L;
        }
        int sessions = Math.min(refundSessions, totalSessions);
        int originalSessions = Math.max(originalTotalSessions, totalSessions);
        long netPaid = Math.max(0L, packagePrice - Math.max(0L, alreadyRefunded));
        long unusedValue = (netPaid * sessions) / totalSessions;
        long originalUnitValue = (packagePrice * sessions) / originalSessions;
        return Math.max(0L, Math.min(unusedValue, Math.min(originalUnitValue, netPaid)));
    }

    /**
     * 병합 B 를 되돌릴 때 A 몫 환불액. B 회기를 뺀 A 회기·원래 회기로 {@link #calculateRefundableAmount} 를 쓴다.
     *
     * @param mapping 대상 A
     * @param addonRefund 되돌리기로 판정된 B
     * @param refundSessionsIncludingAddon 환불 회기 (B 회기 포함)
     * @param alreadyRefunded 이미 환불한 A 금액 (활성 부분 환불 EXPENSE 합)
     * @return A 몫 환불액 (0 이상)
     */
    private static long calculateTargetOnlyRefundableAmount(ConsultantClientMapping mapping,
            ConsultationDepositIncomeLedger.MergedAddonRefund addonRefund, int refundSessionsIncludingAddon,
            long alreadyRefunded) {
        int addonSessions = addonRefund.addonSessions();
        int targetRefundSessions = refundSessionsIncludingAddon - addonSessions;
        if (targetRefundSessions <= 0) {
            return 0L;
        }
        int total = mapping.getTotalSessions() != null ? mapping.getTotalSessions() : 0;
        return calculateRefundableAmount(mapping.getPackagePrice(), total - addonSessions,
                resolveRefundBasisOriginalTotalSessions(mapping, addonRefund) - addonSessions,
                targetRefundSessions, alreadyRefunded);
    }

    /**
     * 환불 단가 분모로 쓰는 원래 총회기. 앞선 부분 환불로 이미 되돌린 병합 B 회기는 A 회기가 아니므로 뺀다.
     *
     * @param mapping 대상 A
     * @param addonRefund 병합 B 판정 결과
     * @return 원래 총회기 (현재 총회기 이상)
     */
    private static int resolveRefundBasisOriginalTotalSessions(ConsultantClientMapping mapping,
            ConsultationDepositIncomeLedger.MergedAddonRefund addonRefund) {
        int total = mapping.getTotalSessions() != null ? mapping.getTotalSessions() : 0;
        int reversed = addonRefund != null ? addonRefund.reversedAddonSessions() : 0;
        return Math.max(total, resolveOriginalTotalSessions(mapping) - reversed);
    }

    /**
     * 병합 B 되돌리기 판정. 판정은 {@link ConsultationDepositIncomeLedger#resolveMergedAddonRefund} 한 곳에서만 한다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping 행 잠금된 A
     * @return 판정 결과
     */
    private ConsultationDepositIncomeLedger.MergedAddonRefund resolveMergedAddonRefund(
            String tenantId, ConsultantClientMapping mapping) {
        return ConsultationDepositIncomeLedger.resolveMergedAddonRefund(financialTransactionRepository, tenantId,
                mapping, findPairMappings(mapping), resolveOriginalTotalSessions(mapping));
    }

    /**
     * 같은 테넌트·상담사·내담자 쌍의 매핑 목록.
     *
     * @param mapping 기준 매핑
     * @return 쌍 매핑 (없으면 빈 목록)
     */
    private List<ConsultantClientMapping> findPairMappings(ConsultantClientMapping mapping) {
        if (mapping == null || mapping.getConsultant() == null || mapping.getClient() == null) {
            return List.of();
        }
        List<ConsultantClientMapping> found = mappingRepository.findByTenantIdAndConsultantAndClient(
                mapping.getTenantId() != null ? mapping.getTenantId() : getTenantId(),
                mapping.getConsultant(), mapping.getClient());
        return found != null ? found : List.of();
    }

    /**
     * 부분 환불 차감 전 원래 총 회기.
     *
     * <p>원래 회기 수를 저장하는 컬럼은 없다. {@link #partialRefundMapping} 은 totalSessions 를 줄이는
     * 같은 저장에서 notes 에 {@link AdminServiceUserFacingMessages#NOTES_PARTIAL_REFUND_LINE_FMT} 한 줄을
     * 남기므로, 현재 totalSessions + notes 부분 환불 줄의 환불 회기 합으로 도출한다.
     * (ERP 부분 환불 EXPENSE 는 별도 트랜잭션이라 생성 실패 시에도 회기는 이미 차감되어 notes 가 더 정확하다.)</p>
     *
     * @param mapping 매핑
     * @return 원래 총 회기 (부분 환불 이력이 없으면 현재 totalSessions)
     */
    static int resolveOriginalTotalSessions(ConsultantClientMapping mapping) {
        int total = mapping.getTotalSessions() != null ? mapping.getTotalSessions() : 0;
        String notes = mapping.getNotes();
        if (!StringUtils.hasText(notes)) {
            return total;
        }
        int refundedSessions = 0;
        for (String line : notes.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith(AdminServiceUserFacingMessages.NOTES_PARTIAL_REFUND_LINE_MARKER)) {
                continue;
            }
            java.util.regex.Matcher matcher = PARTIAL_REFUND_NOTE_SESSIONS_PATTERN.matcher(trimmed);
            if (matcher.find()) {
                refundedSessions += Integer.parseInt(matcher.group(1));
            }
        }
        return total + refundedSessions;
    }

    /**
     * 부분 환불 relatedEntityType(기본 또는 순번 슬롯) 여부.
     *
     * @param relatedEntityType relatedEntityType
     * @return 기본 타입 또는 {@code 기본_숫자} 형식이면 true
     */
    private static boolean isPartialRefundRelatedEntityType(String relatedEntityType) {
        return MappingPartialRefundLedger.isPartialRefundRelatedEntityType(relatedEntityType);
    }

    /**
     * 동일 부분 환불 건(금액·적요 일치) 여부. 적요에 상품·회기 수·사유·잔여회기가 포함된다.
     *
     * @param existing    기존 부분 환불 EXPENSE
     * @param amount      이번 부분 환불 금액(부가세 포함)
     * @param description 이번 부분 환불 적요
     * @return 동일 건이면 true
     */
    private static boolean isSamePartialRefundRequest(
            FinancialTransaction existing, BigDecimal amount, String description) {
        if (existing == null || existing.getAmount() == null || amount == null) {
            return false;
        }
        return existing.getAmount().compareTo(amount) == 0
                && description != null
                && description.equals(existing.getDescription());
    }

    /**
     * 비어 있는 다음 부분 환불 순번 relatedEntityType ({@code 기본_n}, n≥2).
     *
     * @param existingPartials 활성 부분 환불 EXPENSE
     * @return 사용 중이 아닌 순번 relatedEntityType
     */
    private static String resolveNextPartialRefundRelatedEntityType(List<FinancialTransaction> existingPartials) {
        java.util.Set<String> usedTypes = existingPartials.stream()
                .map(FinancialTransaction::getRelatedEntityType)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        int seq = FinancialTransactionConstants.PARTIAL_REFUND_RELATED_ENTITY_SEQ_START;
        String candidate = RELATED_ENTITY_TYPE_MAPPING_PARTIAL_REFUND_SEQ_PREFIX + seq;
        while (usedTypes.contains(candidate)) {
            seq++;
            candidate = RELATED_ENTITY_TYPE_MAPPING_PARTIAL_REFUND_SEQ_PREFIX + seq;
        }
        return candidate;
    }

     /**
     * 결제 확인 처리 (미수금 상태)
     */
    @Override
    public ConsultantClientMapping confirmPayment(Long mappingId, String paymentMethod, String paymentReference) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));

        String tenantId = getTenantId();
        String previousStatusName = mapping.getStatus() != null ? mapping.getStatus().name() : null;
        String normalizedPaymentMethod =
                paymentMethodSsotService.normalizeToCanonicalCodeValue(tenantId, paymentMethod);
        mapping.confirmPayment(normalizedPaymentMethod, paymentReference);
        
        ConsultantClientMapping savedMapping = mappingRepository.save(mapping);
        recordClientAdminPaymentCompleted(savedMapping, savedMapping.getPaymentAmount());
        recordClientMappingStatusChangedIfChanged(savedMapping, previousStatusName);
        
        // 통계/ERP 실패가 결제 완료 트랜잭션에 영향 주지 않도록 별도 트랜잭션에서 실행
        final Long consultantId = savedMapping.getConsultant() != null ? savedMapping.getConsultant().getId() : null;
        final Long clientId = savedMapping.getClient() != null ? savedMapping.getClient().getId() : null;
        String tenantIdForTx = getTenantIdFromMapping(savedMapping);
        if (tenantIdForTx == null) tenantIdForTx = getTenantIdOrNull();
        try {
            if (consultantId != null && clientId != null) {
                runInNewTransaction(tenantIdForTx, () -> realTimeStatisticsService.updateStatisticsOnMappingChange(
                    consultantId, clientId, null));
            }
            log.info("✅ 결제 확인시 실시간 통계 업데이트 완료: mappingId={}", mappingId);
        } catch (Exception e) {
            log.error("❌ 결제 확인시 실시간 통계 업데이트 실패: {}", e.getMessage(), e);
        }
        
        try {
            runInNewTransaction(tenantIdForTx, () -> createReceivablesTransaction(savedMapping));
            log.info("💚 매칭 결제 확인으로 인한 미수금 거래 자동 생성: MappingID={}", mappingId);
        } catch (Exception e) {
            log.error("미수금 거래 자동 생성 실패: {}", e.getMessage(), e);
        }
        // 컨트롤러에서 mapping.getConsultant()/getClient() 접근 시 no Session 방지
        Hibernate.initialize(savedMapping.getConsultant());
        Hibernate.initialize(savedMapping.getClient());
        notifyMappingSettlement(savedMapping, MappingSettlementScenario.PAYMENT_CONFIRMED);
        return savedMapping;
    }

    /**
     * REQUIRES_NEW 트랜잭션에서 실행하여, 내부 예외 시에도 부모 트랜잭션이 rollback-only로 마크되지 않도록 함.
     */
    private void runInNewTransaction(Runnable action) {
        runInNewTransaction(null, action);
    }

    /**
     * REQUIRES_NEW 트랜잭션에서 실행하며, 콜백 진입 시 tenantId를 TenantContextHolder에 설정.
     * ERP/통계 등에서 getRequiredTenantId() 사용 시 새 트랜잭션에서도 동작하도록 함.
     *
     * <p>옵션 B v2.0 합의서 §4 (2026-05-28): 종료 시 무조건 clear 하면 부모 호출 체인 (예:
     * {@link #checkoutSameDayCard}) 의 다음 단계 ({@code confirmDeposit} → {@code approveMapping})
     * 에서 {@code getRequiredTenantId()} 호출 시 {@link IllegalStateException} 이 발생해 401 응답으로
     * 누출되는 결함이 있었다. 진입 직전 ThreadLocal 의 이전 tenantId 를 백업하고 finally 에서
     * 백업 값을 복원하는 save/restore 패턴으로 교체한다.
     *
     * @param tenantId 콜백 내에서 사용할 테넌트 ID (null이면 설정 생략)
     * @param action 실행할 작업
     */
    private void runInNewTransaction(String tenantId, Runnable action) {
        org.springframework.transaction.support.TransactionTemplate template =
            new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        template.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            template.executeWithoutResult(status -> {
                String previousTenantId = TenantContextHolder.peekTenantId();
                if (tenantId != null && !tenantId.isEmpty()) {
                    TenantContextHolder.setTenantId(tenantId);
                }
                try {
                    action.run();
                } catch (RuntimeException ex) {
                    // 중첩 @Transactional 등으로 이미 rollback-only인데 예외를 상위로 올리지 않으면
                    // commit 단계에서 UnexpectedRollbackException이 날 수 있음. 명시 롤백 후 전파.
                    status.setRollbackOnly();
                    throw ex;
                } finally {
                    TenantContextHolder.setTenantIdOrClear(previousTenantId);
                }
            });
        } catch (RuntimeException e) {
            log.error("별도 트랜잭션 실행 실패: {}", e.getMessage(), e);
        }
    }

     /**
     * 미수금(매출채권) 거래 생성
     */
    private void createReceivablesTransaction(ConsultantClientMapping mapping) {
        log.info("💰 [미수금] 매출채권 거래 생성 시작: MappingID={}", mapping.getId());
        
        if (amountManagementService.isDuplicateTransaction(mapping.getId(), 
                FinancialTransaction.TransactionType.RECEIVABLES)) {
            log.warn("🚫 중복 거래 방지: MappingID={}에 대한 미수금 거래가 이미 존재합니다.", mapping.getId());
            return;
        }
        
        Long accurateAmount = amountManagementService.getAccurateTransactionAmount(mapping);
        
        if (accurateAmount == null || accurateAmount <= 0) {
            log.error("❌ 유효한 거래 금액을 결정할 수 없습니다: MappingID={}", mapping.getId());
            return;
        }
        
        FinancialTransactionRequest request = FinancialTransactionRequest.builder()
                .transactionType("RECEIVABLES") // 미수금 거래 타입
                .amount(java.math.BigDecimal.valueOf(accurateAmount))
                .description(String.format(AdminServiceUserFacingMessages.DESC_RECEIVABLES_ON_PAYMENT_CONFIRM_FMT, 
                    mapping.getPackageName() != null ? mapping.getPackageName()
                            : AdminServiceUserFacingMessages.FALLBACK_PACKAGE_DISPLAY_NAME,
                    mapping.getPaymentMethod() != null ? mapping.getPaymentMethod()
                            : AdminServiceUserFacingMessages.PAYMENT_METHOD_UNSPECIFIED,
                    accurateAmount))
                .transactionDate(java.time.LocalDate.now())
                .relatedEntityId(mapping.getId())
                .relatedEntityType(FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING)
                .branchCode(null) // 표준화 2025-12-06: 브랜치 코드 사용 금지
                .taxIncluded(false) // 상담료는 부가세 면세
                .build();
        
        com.coresolution.consultation.dto.FinancialTransactionResponse response = 
            financialTransactionService.createTransaction(request, null);
        
        if (response != null && response.getId() != null) {
            log.info("✅ [미수금] 매출채권 거래 생성 완료: TransactionID={}, MappingID={}, Amount={}원", 
                response.getId(), mapping.getId(), accurateAmount);
        } else {
            log.error("❌ [미수금] 매출채권 거래 생성 실패: MappingID={}", mapping.getId());
        }
    }
    
     /**
     * 입금 확인 처리 (현금 수입)
     * confirm-payment와 동일한 ERP 거래(INCOME) 생성 로직 적용.
     * packagePrice/paymentAmount 유효성 검사, 중복 거래 방지 포함.
     *
     * @param mappingId 매핑 ID
     * @param depositReference 입금 참조번호
     * @return 저장된 ConsultantClientMapping
     * @author MindGarden
     * @since 2025-02-22
     */
    @Override
    public ConsultantClientMapping confirmDeposit(Long mappingId, String depositReference) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));

        mapping.confirmDeposit(depositReference);

        boolean isAdditionalMapping = isAdditionalPackageMapping(mapping);
        boolean institutionLinkTiming = isInstitutionLinkPaymentTiming(mapping);

        // 입금 확인 시 회기 채우기: remaining 이 null 이면 0 으로 본다.
        // remaining==0 이고 totalSessions > 0 이면 사용 가능 회기를 total-used 로 채운다.
        // 추가 패키지 행은 approve 시 기존 ACTIVE에 합산 후 TERMINATED 되므로 self remaining 채우기를 스킵한다.
        // 타기관 연계(INSTITUTION_LINK): 선납은 초기 상담 대금 — remaining 충전 금지 (INSTITUTION_LINK_FINANCE.md).
        Integer total = mapping.getTotalSessions();
        Integer remaining = mapping.getRemainingSessions();
        int remainingVal = remaining == null ? 0 : remaining;
        if (!institutionLinkTiming
                && !isAdditionalMapping
                && total != null && total > 0
                && remainingVal == 0) {
            mapping.setRemainingSessions(MappingSessionCountInvariant.unusedSessionsOf(mapping));
        } else if (institutionLinkTiming) {
            log.info("타기관 연계 입금 확인 — remainingSessions 충전 스킵: MappingID={}, remaining={}, total={}",
                    mappingId, remaining, total);
        }

        // packagePrice/paymentAmount 유효성: ERP 거래용 금액 결정 (paymentAmount 우선, 없으면 packagePrice)
        Long effectiveAmount = mapping.getPaymentAmount() != null && mapping.getPaymentAmount() > 0
                ? mapping.getPaymentAmount()
                : mapping.getPackagePrice();
        if (effectiveAmount != null && effectiveAmount > 0) {
            mapping.setPaymentAmount(effectiveAmount);
        }

        ConsultantClientMapping savedMapping = mappingRepository.save(mapping);

        // 추가 패키지: 가예약 확정·회기 차감은 타깃 ACTIVE SSOT에서 처리. self row 차감으로 실패하지 않도록 스킵.
        // 타기관 연계: 가예약(당일카드) 매출 경로 사용 금지 — 가예약 확정 스킵.
        if (!isAdditionalMapping && !institutionLinkTiming) {
            finalizeTentativeBookingsAfterDepositPhase4b(savedMapping);
        } else if (institutionLinkTiming) {
            log.info("타기관 연계 입금 확인 — 가예약 확정 스킵: MappingID={}", mappingId);
        } else {
            log.info("📦 추가 매칭 입금 확인 — 가예약 확정 스킵(승인 시 ACTIVE 합산): MappingID={}", mappingId);
        }

        // Path B/쇼핑: ensure 가 유일한 INCOME writer — 여기서는 INCOME 을 쓰지 않는다.
        boolean shopLinked = isShopOrderLinkedMapping(savedMapping);

        // 입금 INCOME 은 이 트랜잭션에 참여해 쓴다. 실패하면 입금 확인·회기 충전까지 롤백하고 422(재시도 가능).
        // UpdateMappingInfo 는 부르지 않는다: 같은 매칭 행을 별도 커넥션에서 고치고(잠금·버전 충돌)
        // 방금 쓴 INCOME 과 같은 키로 INCOME 을 다시 넣는 중복 쓰기라 항상 실패하거나 이중 기표가 된다.
        try {
            if (effectiveAmount == null || effectiveAmount <= 0) {
                log.warn("⚠️ 입금 확인 ERP 거래 스킵: MappingID={}, packagePrice={}, paymentAmount={} (유효 금액 없음)",
                        mappingId, mapping.getPackagePrice(), mapping.getPaymentAmount());
            } else if (isAdditionalMapping) {
                log.info("🔄 추가 매칭 입금 확인 - 추가 회기 ERP 거래 생성: MappingID={}", mappingId);
                createAdditionalSessionIncomeTransaction(savedMapping, effectiveAmount);
                log.info("💚 입금 확인 ERP 거래 생성 완료 (추가 매칭): MappingID={}, Amount={}", mappingId, effectiveAmount);
            } else if (shopLinked) {
                // Path B/쇼핑: stale packagePrice 로 INCOME 쓰지 않음 — ensure 가 SSOT writer
                log.info(
                        "🛒 쇼핑 매핑 confirmDeposit — INCOME 억제(ensure 전용): MappingID={}, effectiveAmount={}",
                        mappingId,
                        effectiveAmount);
            } else {
                log.info("🆕 신규 매칭 입금 확인 - 전체 패키지 ERP 거래 생성: MappingID={}", mappingId);
                createConsultationIncomeTransactionInCurrentTransaction(savedMapping);
                log.info("💚 입금 확인 ERP 거래 생성 완료 (신규 매칭): MappingID={}", mappingId);
            }
        } catch (RuntimeException e) {
            log.error("❌ 입금 확인 ERP 거래 생성 실패 — 입금 확인 롤백: MappingID={}", mappingId, e);
            throw MappingErpSyncFailedException.of(mappingId, e);
        }

        if (institutionLinkTiming && effectiveAmount != null && effectiveAmount > 0) {
            syncInstitutionLinkContractPrepaidAmount(savedMapping, effectiveAmount);
        }

        // 컨트롤러에서 mapping.getConsultant()/getClient() 접근 시 no Session 방지
        Hibernate.initialize(savedMapping.getConsultant());
        Hibernate.initialize(savedMapping.getClient());
        notifyMappingSettlement(savedMapping, MappingSettlementScenario.DEPOSIT_CONFIRMED);
        return savedMapping;
    }

    /**
     * 매핑 paymentTiming 이 타기관 연계({@link InstitutionLinkConstants#PAYMENT_TIMING})인지 여부.
     *
     * @param mapping 매핑
     * @return INSTITUTION_LINK 이면 true
     */
    private boolean isInstitutionLinkPaymentTiming(ConsultantClientMapping mapping) {
        return mapping != null
                && InstitutionLinkConstants.PAYMENT_TIMING.equalsIgnoreCase(mapping.getPaymentTiming());
    }

    /**
     * 타기관 선납 입금 확인 시 동일 내담자 계약의 prepaid_amount 를 안전하게 동기화한다.
     * <p>계약이 없거나 특정 불가하면 no-op. 입금 확인 본 흐름을 실패시키지 않는다.</p>
     *
     * @param mapping 입금 확인된 매핑
     * @param prepaidAmount 확정 선납 금액
     */
    private void syncInstitutionLinkContractPrepaidAmount(ConsultantClientMapping mapping, Long prepaidAmount) {
        if (mapping == null || prepaidAmount == null || prepaidAmount <= 0) {
            return;
        }
        try {
            String tenantId = getTenantIdFromMapping(mapping);
            if (tenantId == null || tenantId.isEmpty()) {
                tenantId = getTenantIdOrNull();
            }
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("타기관 계약 선납 동기화 스킵(tenant 없음): mappingId={}", mapping.getId());
                return;
            }
            User client = mapping.getClient();
            if (client == null || client.getId() == null) {
                log.warn("타기관 계약 선납 동기화 스킵(client 없음): mappingId={}", mapping.getId());
                return;
            }

            Optional<InstitutionLinkContract> bySource =
                    institutionLinkContractRepository.findByTenantIdAndSourceMappingIdAndIsDeletedFalse(
                            tenantId, mapping.getId());
            InstitutionLinkContract target = bySource.orElse(null);
            if (target == null) {
                List<InstitutionLinkContract> byClient =
                        institutionLinkContractRepository.findByTenantIdAndClientIdAndIsDeletedFalse(
                                tenantId, client.getId());
                if (byClient.size() == 1) {
                    target = byClient.get(0);
                } else if (byClient.size() > 1) {
                    log.warn("타기관 계약 선납 동기화 스킵(내담자 계약 복수): mappingId={}, clientId={}, count={}",
                            mapping.getId(), client.getId(), byClient.size());
                    return;
                }
            }
            if (target == null) {
                log.info("타기관 계약 선납 동기화 스킵(계약 없음): mappingId={}, clientId={}",
                        mapping.getId(), client.getId());
                return;
            }

            target.setPrepaidAmount(prepaidAmount);
            if (target.getPrepaidAt() == null) {
                target.setPrepaidAt(LocalDateTime.now());
            }
            institutionLinkContractRepository.save(target);
            log.info("타기관 계약 선납액 동기화 완료: contractId={}, mappingId={}, prepaidAmount={}",
                    target.getId(), mapping.getId(), prepaidAmount);
        } catch (Exception e) {
            log.warn("타기관 계약 선납 동기화 실패(입금 확인은 유지): mappingId={}, error={}",
                    mapping.getId(), e.getMessage());
        }
    }

     /**
     * 관리자 승인
     */
    @Override
    public ConsultantClientMapping approveMapping(Long mappingId, String adminName) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));

        // 추가 패키지: ACTIVE로 올리지 않고 타깃 ACTIVE에 회기 합산 후 본 행 TERMINATED.
        if (isAdditionalPackageMapping(mapping)) {
            ConsultantClientMapping merged = mergeAdditionalPackageIntoActiveAndTerminate(mapping, adminName);
            Hibernate.initialize(merged.getConsultant());
            Hibernate.initialize(merged.getClient());
            notifyMappingSettlement(merged, MappingSettlementScenario.MAPPING_APPROVED);
            return merged;
        }

        String previousStatusName = mapping.getStatus() != null ? mapping.getStatus().name() : null;
        mapping.approveByAdmin(adminName);

        ConsultantClientMapping savedMapping = mappingRepository.save(mapping);
        // ERP 수입 등록은 입금 확인(confirm-deposit)에서만 수행. 승인(approve)에서는 호출하지 않음.
        recordClientMappingStatusChangedIfChanged(savedMapping, previousStatusName);

        // 통계 업데이트는 Controller에서 트랜잭션 커밋 후 별도로 호출
        // 이렇게 하면 통계 업데이트 실패가 승인 트랜잭션에 영향을 주지 않음
        // 컨트롤러/직렬화 시 no Session 방지
        Hibernate.initialize(savedMapping.getConsultant());
        Hibernate.initialize(savedMapping.getClient());
        notifyMappingSettlement(savedMapping, MappingSettlementScenario.MAPPING_APPROVED);
        return savedMapping;
    }

    /**
     * 옵션 B (예약 우선 매칭) — 당일 카드 결제 단일 트랜잭션 진입점.
     * <p>
     * 합의서 (`docs/project-management/2026-05-28/OPTION_B_RESERVATION_FIRST_PLAN.md`)
     * §2/§3 시퀀스에 따라 confirmPayment + confirmDeposit + approveMapping을 자동 연속
     * 호출하여 PENDING_PAYMENT → PAYMENT_CONFIRMED → DEPOSIT_PENDING → ACTIVE로 전이시킨다.
     * confirmDeposit 내부의 finalizeTentativeBookingsAfterDepositPhase4b()가 TENTATIVE_PENDING_PAYMENT
     * 가예약 일정 중 첫 1건을 BOOKED로 전환하고 매핑에서 회기 1회를 즉시 차감한다.
     * <p>
     * 단회기(totalSessions=1): 잔여 1 → 차감 → 잔여 0 이어도 DEPOSIT_PENDING 유지
     * ({@link com.coresolution.consultation.util.MappingSessionsExhaustedRule} 은 ACTIVE→SESSIONS_EXHAUSTED 만 허용).
     * approveMapping → approveByAdmin 이 ACTIVE 직후 rem=0 이면 SESSIONS_EXHAUSTED 로 전이.
     * n회 패키지: 잔여 n → 차감 → 잔여 n-1 → approveMapping 후 ACTIVE 도달.
     * 가예약이 없는 경우: 회기 부여만 수행되고 차감은 0회.
     * <p>
     * 클래스 레벨 {@code @Transactional} 안에서 모두 실행되며, 상담료 INCOME 은 confirmDeposit 이 이 트랜잭션에서
     * 한 번만 쓴다(어느 단계든 실패하면 회기·INCOME 모두 롤백). {@code @Version} 낙관적 잠금이 useSession 차감
     * 경합 시 OCC를 자동 적용한다.
     *
     * @param mappingId 대상 매핑 ID (PENDING_PAYMENT 상태여야 함)
     * @param paymentMethod 결제 방식
     * @param paymentReference 결제 승인번호
     * @param paymentAmount 결제 금액
     * @param sameDaySessionScheduleId 당일 세션 일정 ID (nullable — rem 부여 후 타겟 차감; null 이면 라벨 배치만)
     * @return 최종 ACTIVE 또는 SESSIONS_EXHAUSTED 상태의 매핑
     */
    @Override
    public ConsultantClientMapping checkoutSameDayCard(Long mappingId, String paymentMethod,
            String paymentReference, Long paymentAmount, Long sameDaySessionScheduleId) {
        return checkoutSameDayCard(mappingId, paymentMethod, paymentReference, paymentAmount,
                sameDaySessionScheduleId, null);
    }

    @Override
    public ConsultantClientMapping checkoutSameDayCard(Long mappingId, String paymentMethod,
            String paymentReference, Long paymentAmount, Long sameDaySessionScheduleId,
            String requestId) {
        return executeConfirmPaymentDepositAndActivate(
                mappingId,
                paymentMethod,
                paymentReference,
                paymentAmount,
                sameDaySessionScheduleId,
                requestId,
                com.coresolution.consultation.entity.AdminRequestIdempotency.OPERATION_CHECKOUT_SAME_DAY,
                "SYSTEM_AUTO_OPTION_B");
    }

    @Override
    public ConsultantClientMapping confirmAndActivate(Long mappingId, String paymentMethod,
            String paymentReference, Long paymentAmount, String requestId) {
        return executeConfirmPaymentDepositAndActivate(
                mappingId,
                paymentMethod,
                paymentReference,
                paymentAmount,
                null,
                requestId,
                com.coresolution.consultation.entity.AdminRequestIdempotency.OPERATION_CONFIRM_AND_ACTIVATE,
                "SYSTEM_AUTO_CONFIRM_ACTIVATE");
    }

    /**
     * PENDING_PAYMENT → ACTIVE(또는 SESSIONS_EXHAUSTED) 원자 전이 코어.
     * <p>
     * {@link #checkoutSameDayCard} / {@link #confirmAndActivate} 가 공유한다.
     * confirmPayment + confirmDeposit + (조건부) approveMapping을 클래스 레벨
     * {@code @Transactional} 안에서 연속 실행한다.
     *
     * @param mappingId 대상 매핑 ID
     * @param paymentMethod 결제 방식
     * @param paymentReference 결제 참조
     * @param paymentAmount 결제 금액
     * @param sameDaySessionScheduleId 당일 세션 일정 ID (nullable — rem 부여 후 타겟 차감; null 이면 라벨 배치만)
     * @param requestId 멱등 키 (nullable)
     * @param operation Idempotency operation 상수
     * @param autoApproveActorName approveMapping 호출 시 adminName
     * @return 최종 매핑
     */
    private ConsultantClientMapping executeConfirmPaymentDepositAndActivate(
            Long mappingId,
            String paymentMethod,
            String paymentReference,
            Long paymentAmount,
            Long sameDaySessionScheduleId,
            String requestId,
            String operation,
            String autoApproveActorName) {
        log.info("💳 원샷 결제+활성화 시작: mappingId={}, method={}, ref={}, amount={}, sameDaySchedule={}, requestId={}, operation={}",
                mappingId, paymentMethod, paymentReference, paymentAmount, sameDaySessionScheduleId, requestId, operation);

        if (mappingId == null) {
            throw new IllegalArgumentException("mappingId는 필수입니다.");
        }
        if (paymentMethod == null || paymentMethod.isBlank()) {
            throw new IllegalArgumentException("paymentMethod는 필수입니다.");
        }
        if (paymentReference == null || paymentReference.isBlank()) {
            throw new IllegalArgumentException("paymentReference는 필수입니다.");
        }
        if (paymentAmount == null || paymentAmount <= 0) {
            throw new IllegalArgumentException("paymentAmount는 0보다 커야 합니다.");
        }

        String tenantId = getTenantId();
        assertPaymentMethodRegistered(tenantId, paymentMethod);
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));

        // 옵션 B v2.0 합의서 §4·§6 Q11 멱등성 가드 (A-2-a, 2026-05-28).
        //   매칭 status 가 PENDING_PAYMENT 가 아니면 (이미 ACTIVE/TERMINATED/SESSIONS_EXHAUSTED 등) 즉시 차단.
        //   기존 IllegalStateException("이미 승인된 결제입니다") 가드와 함께 이중 안전망을 형성한다.
        ConsultantClientMapping.MappingStatus currentMappingStatus = mapping.getStatus();
        if (currentMappingStatus != ConsultantClientMapping.MappingStatus.PENDING_PAYMENT) {
            log.warn("🛡️ 멱등성 가드 발동 (status): mappingId={}, currentStatus={}, requestId={}, operation={}",
                    mappingId, currentMappingStatus, requestId, operation);
            throw new MappingAlreadyProcessedException(
                    mappingId, requestId,
                    MappingAlreadyProcessedException.Reason.STATUS_NOT_PENDING_PAYMENT,
                    AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_PROCESSED);
        }

        ConsultantClientMapping.PaymentStatus currentPaymentStatus = mapping.getPaymentStatus();
        if (currentPaymentStatus == ConsultantClientMapping.PaymentStatus.APPROVED) {
            // 보호적 fallback: 매칭 status 가 PENDING_PAYMENT 인데 paymentStatus 만 APPROVED 인 데이터 부정합 방어.
            throw new IllegalStateException(
                    "이미 승인된 결제입니다. mappingId=" + mappingId + ", paymentStatus=" + currentPaymentStatus);
        }

        // 옵션 B v2.0 합의서 §4·§6 Q11 멱등성 가드 (A-2-b, 2026-05-28).
        //   X-Request-Id 헤더 (클라이언트 요청 ID) 5분 윈도우 내 재사용 차단.
        //   reservation 은 REQUIRES_NEW 트랜잭션에서 commit 되어 부모 rollback 에도 보존된다.
        com.coresolution.consultation.entity.AdminRequestIdempotency idempotencyReservation =
                adminRequestIdempotencyService.reserve(
                        tenantId,
                        requestId,
                        operation,
                        mappingId);

        try {
            // Step 1: confirmPayment (상담료 INCOME 은 쓰지 않는다 — Step 2 confirmDeposit 이 이 트랜잭션에서 쓴다).
            confirmPayment(mappingId, paymentMethod, paymentReference, paymentAmount);

            // Step 2: confirmDeposit (paymentStatus → APPROVED, status → DEPOSIT_PENDING + 회기 부여).
            //   내부에서 finalizeTentativeBookingsAfterDepositPhase4b()가 TENTATIVE 가예약을 BOOKED 전환 + 회기 1회 차감.
            //   이어서 deductRemainingForAlreadyLabeledSchedulesAfterDeposit 로 라벨 일정 배치 차감.
            ConsultantClientMapping afterDeposit = confirmDeposit(mappingId, paymentReference);

            // Step 2b: sameDaySessionScheduleId 지정 시 해당 일정 타겟 rem 차감 (벨트-앤-서스펜더).
            //   라벨 배치가 mappingId 불일치 등으로 누락해도 COMPLETED/BOOKED 라벨 일정을
            //   useSessionForSpecificMapping → deductRemainingForLabeledScheduleIfStillUnpaid 로 멱등 차감.
            ConsultantClientMapping statusSource = afterDeposit;
            if (sameDaySessionScheduleId != null) {
                deductRemainingForSameDaySessionScheduleIfPresent(
                        tenantId, mappingId, afterDeposit, sameDaySessionScheduleId);
                statusSource = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                        .orElse(afterDeposit);
            }

            // Step 3: 회기 차감 결과에 따른 분기.
            //   입금 단계 useSession 은 DEPOSIT_PENDING 이라 MappingSessionsExhaustedRule 로 소진되지 않음.
            //   rem=0 이어도 보통 DEPOSIT_PENDING → approveMapping → approveByAdmin 이 ACTIVE 직후
            //   rem=0 이면 SESSIONS_EXHAUSTED 로 전이 (ERP/환불/미래일정 취소는 이 경로에서 하지 않음).
            //   방어: 이미 SESSIONS_EXHAUSTED 이면 approveMapping(DEPOSIT_PENDING 게이트)을 건너뛰고 반환.
            ConsultantClientMapping.MappingStatus statusAfterDeposit = statusSource.getStatus();
            if (statusAfterDeposit == ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED) {
                log.info("✅ 원샷 결제+활성화 완료 (이미 회기 소진): mappingId={}, status={}, operation={}",
                        mappingId, statusAfterDeposit, operation);
                adminRequestIdempotencyService.markResult(idempotencyReservation, "SUCCESS");
                return statusSource;
            }

            ConsultantClientMapping approved = approveMapping(mappingId, autoApproveActorName);
            log.info("✅ 원샷 결제+활성화 완료: mappingId={}, status={}, remainingSessions={}, operation={}",
                    mappingId, approved.getStatus(), approved.getRemainingSessions(), operation);
            adminRequestIdempotencyService.markResult(idempotencyReservation, "SUCCESS");
            return approved;
        } catch (RuntimeException ex) {
            adminRequestIdempotencyService.markResult(idempotencyReservation, "FAILED");
            throw ex;
        }
    }

    /**
     * 원샷 결제+활성화 결제 방식이 테넌트 PAYMENT_METHOD 공통코드(별칭 포함)에 등록돼 있는지 확인한다.
     * <p>
     * 공통코드 행이 하나도 조회되지 않으면(미시드 테넌트) 기존 동작 보존을 위해 통과시킨다.
     * </p>
     *
     * @param tenantId 테넌트 ID
     * @param paymentMethod 요청 결제 방식
     * @throws IllegalArgumentException 등록되지 않은 결제 방식
     */
    private void assertPaymentMethodRegistered(String tenantId, String paymentMethod) {
        List<CommonCode> codes = paymentMethodSsotService.getPaymentMethodCodes(tenantId);
        if (codes == null || codes.isEmpty()) {
            return;
        }
        if (paymentMethodSsotService.resolvePaymentMethodCode(tenantId, paymentMethod).isEmpty()) {
            log.warn("원샷 결제+활성화 차단 — 미등록 결제 방식: tenantId={}, paymentMethod={}",
                    tenantId, paymentMethod);
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_PAYMENT_METHOD_NOT_ALLOWED);
        }
    }

    /**
     * 당일 결제 후 지정 일정에 대해 잔여 회기를 타겟 차감한다.
     * <p>
     * {@code sameDaySessionScheduleId} 가 null 이면 no-op. 지정한 id가 같은 테넌트에 없으면
     * {@link EntityNotFoundException}(404)으로 결제를 롤백한다. 없는 일정을 건너뛰면
     * 결제만 성공하고 지정 회기 차감이 사라진다. 이미 used &gt;= sessionSequence 이면
     * {@link ScheduleService#useSessionForSpecificMapping} 내부에서 멱등 skip.
     *
     * @param tenantId 테넌트 ID
     * @param mappingId 매핑 ID
     * @param afterDeposit confirmDeposit 직후 매핑 (consultant/client 참조용)
     * @param sameDaySessionScheduleId 당일 세션 일정 ID (nullable)
     */
    private void deductRemainingForSameDaySessionScheduleIfPresent(
            String tenantId,
            Long mappingId,
            ConsultantClientMapping afterDeposit,
            Long sameDaySessionScheduleId) {
        if (sameDaySessionScheduleId == null) {
            return;
        }
        if (afterDeposit == null || afterDeposit.getConsultant() == null || afterDeposit.getClient() == null) {
            log.warn("sameDaySessionScheduleId rem 차감 skip: mapping consultant/client 없음. mappingId={}, scheduleId={}",
                    mappingId, sameDaySessionScheduleId);
            return;
        }
        Long consultantId = afterDeposit.getConsultant().getId();
        Long clientId = afterDeposit.getClient().getId();
        Optional<Schedule> scheduleOpt =
                scheduleRepository.findByTenantIdAndId(tenantId, sameDaySessionScheduleId);
        if (scheduleOpt.isEmpty()) {
            log.warn("sameDaySessionScheduleId 일정 없음: tenantId={}, scheduleId={}, mappingId={}",
                    tenantId, sameDaySessionScheduleId, mappingId);
            throw new EntityNotFoundException(ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND);
        }
        Schedule schedule = scheduleOpt.get();
        log.info("sameDaySessionScheduleId rem 타겟 차감: mappingId={}, scheduleId={}, status={}, sessionSequence={}",
                mappingId, schedule.getId(), schedule.getStatus(), schedule.getSessionSequence());
        scheduleService.useSessionForSpecificMapping(
                tenantId, mappingId, consultantId, clientId, schedule);
    }

    private void notifyMappingSettlement(ConsultantClientMapping mapping, MappingSettlementScenario scenario) {
        String resolvedTenantId = getTenantIdFromMapping(mapping);
        String tenantId = resolvedTenantId != null ? resolvedTenantId : getTenantIdOrNull();
        Runnable notice = () -> {
            try {
                mappingSettlementNotificationHelper.notifyAfterMappingSettlement(mapping, tenantId, scenario);
            } catch (Exception ex) {
                log.warn("매칭 정산 알림 실패: mappingId={}, scenario={}", mapping.getId(), scenario, ex);
            }
        };
        if (!DeferredExternalCalls.deferIfActive(notice)) {
            notice.run();
        }
    }

     /**
     * 관리자 거부
     */
    @Override
    public ConsultantClientMappingResponse rejectMapping(Long mappingId, String reason) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        
        String terminatedStatus = getMappingStatusCode("TERMINATED");
        mapping.setStatus(ConsultantClientMapping.MappingStatus.valueOf(terminatedStatus));
        mapping.setNotes(reason);
        mapping.setTerminatedAt(LocalDateTime.now());
        
        ConsultantClientMapping saved = mappingRepository.save(mapping);
        confirmDeferredMonthlyStart(saved);
        return ConsultantClientMappingResponse.fromEntity(saved);
    }

    /**
     * 회기 사용 처리
     */
    @Override
    public ConsultantClientMappingResponse useSession(Long mappingId) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));

        Integer remBefore = mapping.getRemainingSessions();
        Integer usedBefore = mapping.getUsedSessions();
        String beforeJson = clientEventWriteSupport != null
                ? clientEventWriteSupport.toMappingSessionJson(mapping) : null;
        Long clientId = mapping.getClient() != null ? mapping.getClient().getId() : null;

        if (mapping.isUsagePeriodDeferred()) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_DEFERRED_NOT_BOOKABLE);
        }
        mapping.useSession();

        ConsultantClientMapping saved = mappingRepository.save(mapping);
        confirmDeferredMonthlyStart(saved);
        if (clientEventWriteSupport != null && clientId != null) {
            clientEventWriteSupport.recordSessionDeducted(
                    getTenantId(),
                    clientId,
                    saved.getId(),
                    null,
                    remBefore,
                    saved.getRemainingSessions(),
                    usedBefore,
                    saved.getUsedSessions(),
                    beforeJson,
                    clientEventWriteSupport.toMappingSessionJson(saved));
        }
        return ConsultantClientMappingResponse.fromEntity(saved);
    }

    /**
     * 회기 추가 (연장) - 기존 메서드 (즉시 처리)
     *
     * @deprecated 워크플로우를 통한 회기 추가를 권장합니다.
     */
    @Override
    @Deprecated
    public ConsultantClientMappingResponse extendSessions(Long mappingId, Integer additionalSessions, String packageName, Long packagePrice) {
        log.warn("⚠️ 즉시 회기 추가 사용됨 - 워크플로우를 통한 회기 추가를 권장합니다. mappingId={}", mappingId);
        
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        if (mapping.isMonthlySubscription()) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        }

        Integer remBefore = mapping.getRemainingSessions();
        Integer usedBefore = mapping.getUsedSessions();
        String beforeJson = clientEventWriteSupport != null
                ? clientEventWriteSupport.toMappingSessionJson(mapping) : null;
        
        mapping.addSessions(additionalSessions);
        
        ConsultantClientMapping saved = mappingRepository.save(mapping);
        recordClientSessionAdjusted(saved, beforeJson, remBefore, usedBefore);
        return ConsultantClientMappingResponse.fromEntity(saved);
    }
    
     /**
     * 회기 추가 요청 생성 (워크플로우 방식)
     */
    public ConsultantClientMapping createSessionExtensionRequest(Long mappingId, Long requesterId, 
                                                               Integer additionalSessions, String packageName, 
                                                               Long packagePrice, String reason) {
        log.info("🔄 회기 추가 요청 생성: mappingId={}, requesterId={}, sessions={}", 
                mappingId, requesterId, additionalSessions);
        
        String tenantId = getTenantId();
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new RuntimeException(String.format(
                        AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND_WITH_ID_FMT, mappingId)));
        
        if (userRepository.findByTenantIdAndId(tenantId, requesterId).isEmpty()) {
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_REQUESTER_NOT_FOUND_FMT, requesterId));
        }
        
        log.info("✅ 회기 추가 요청 생성 완료 - SessionExtensionService를 통해 처리됩니다.");
        
        return mapping;
    }

    /**
     * 결제 대기(PENDING_PAYMENT) 매칭 목록 조회
     *
     * <p>트랜잭션 안에서 {@link ConsultantClientMappingResponse#fromEntity} 로 변환해
     * open-in-view=false 환경의 LazyInitializationException 을 방지한다.
     * tenantId 없으면 {@link #getTenantId()} fail-closed 예외.
     * {@code paymentStatus=REFUNDED} 는 pending-deposit 과 동일하게 제외한다
     * ({@link ClientPaymentHistorySsotUtils#isRefundedOrCancelledPaymentStatus}).
     * 매핑 status {@code PENDING_PAYMENT} 값은 변경하지 않는다.</p>
     *
     * @return DTO 목록
     */
    @Override
    @Transactional(readOnly = true)
    public List<ConsultantClientMappingResponse> getPendingPaymentMappings() {
        String pendingPaymentStatus = getMappingStatusCode(MappingStatusConstants.PENDING_PAYMENT);
        String tenantId = getTenantId();
        return mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> mapping.getStatus().name().equals(pendingPaymentStatus))
                .filter(mapping -> !ClientPaymentHistorySsotUtils
                        .isRefundedOrCancelledPaymentStatus(mapping.getPaymentStatus()))
                .map(ConsultantClientMappingResponse::fromEntity)
                .collect(Collectors.toList());
    }

    /**
     * 입금 확인된 매칭 목록 조회
     *
     * <p>트랜잭션 안에서 {@link ConsultantClientMappingResponse#fromEntity} 로 변환해
     * open-in-view=false 환경의 LazyInitializationException 을 방지한다.
     * tenantId 없으면 {@link #getTenantId()} fail-closed 예외.</p>
     *
     * @return DTO 목록
     */
    @Override
    @Transactional(readOnly = true)
    public List<ConsultantClientMappingResponse> getPaymentConfirmedMappings() {
        String paymentConfirmedStatus = getMappingStatusCode("PAYMENT_CONFIRMED");
        String tenantId = getTenantId();
        return mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> mapping.getStatus().name().equals(paymentConfirmedStatus))
                .map(ConsultantClientMappingResponse::fromEntity)
                .collect(Collectors.toList());
    }

     /**
     * 입금 확인 대기 중인 매칭 목록 조회 (결제 확인 완료, 입금 확인 대기)
     */
    @Override
    public List<ConsultantClientMapping> getPendingDepositMappings() {
        String tenantId = getTenantId();
        List<ConsultantClientMapping> list = mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> mapping.getPaymentStatus() != null &&
                                 mapping.getPaymentStatus().name().equals("CONFIRMED") &&
                                 mapping.getStatus() != null &&
                                 mapping.getStatus().name().equals("PAYMENT_CONFIRMED"))
                .collect(Collectors.toList());
        // 컨트롤러에서 mapping.getConsultant()/getClient() 접근 시 no Session 방지
        for (ConsultantClientMapping m : list) {
            Hibernate.initialize(m.getConsultant());
            Hibernate.initialize(m.getClient());
        }
        return list;
    }

     /**
     * 활성 매칭 목록 조회 (승인 완료)
     */
    @Override
    public List<ConsultantClientMapping> getActiveMappings() {
        // 표준화 2025-12-05: tenantId 필터링 필수
        String tenantId = getTenantId();
        List<ConsultantClientMapping> list = mappingRepository.findActiveMappingsWithDetailsByTenantId(tenantId);
        for (ConsultantClientMapping m : list) {
            Hibernate.initialize(m.getConsultant());
            Hibernate.initialize(m.getClient());
        }
        return list;
    }

     /**
     * 회기 소진된 매칭 목록 조회
     */
    @Override
    public List<ConsultantClientMapping> getSessionsExhaustedMappings() {
        String sessionsExhaustedStatus = getMappingStatusCode("SESSIONS_EXHAUSTED");
        String tenantId = getTenantId();
        List<ConsultantClientMapping> list = mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> mapping.getStatus().name().equals(sessionsExhaustedStatus))
                .collect(Collectors.toList());
        for (ConsultantClientMapping m : list) {
            Hibernate.initialize(m.getConsultant());
            Hibernate.initialize(m.getClient());
        }
        return list;
    }

    @Override
    public Map<String, Object> getSessionStatistics() {
        try {
            Map<String, Object> statistics = new HashMap<>();
            
            long totalMappings = mappingRepository.count();
            statistics.put("totalMappings", totalMappings);
            
            // 표준화 2025-12-05: BaseTenantAwareService 상속으로 getTenantId() 사용
            String tenantId = getTenantId();
            long activeMappings = mappingRepository.findByTenantId(tenantId).stream()
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    .filter(mapping -> mapping.getStatus() == ConsultantClientMapping.MappingStatus.ACTIVE)
                    .count();
            statistics.put("activeMappings", activeMappings);
            
            long sessionsExhaustedMappings = mappingRepository.findByTenantId(tenantId).stream()
                    .filter(mapping -> mapping.getStatus() == ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED)
                    .count();
            statistics.put("sessionsExhaustedMappings", sessionsExhaustedMappings);
            
            int totalSessions = mappingRepository.findByTenantId(tenantId).stream()
                    .mapToInt(mapping -> mapping.getTotalSessions() != null ? mapping.getTotalSessions() : 0)
                    .sum();
            statistics.put("totalSessions", totalSessions);
            
            int usedSessions = mappingRepository.findByTenantId(tenantId).stream()
                    .mapToInt(mapping -> {
                        if (mapping.getTotalSessions() != null && mapping.getRemainingSessions() != null) {
                            return mapping.getTotalSessions() - mapping.getRemainingSessions()
                                    - MappingSessionCountInvariant.expiredSessionsOf(mapping);
                        }
                        return 0;
                    })
                    .sum();
            statistics.put("usedSessions", usedSessions);
            
            int remainingSessions = mappingRepository.findByTenantId(tenantId).stream()
                    .mapToInt(mapping -> mapping.getRemainingSessions() != null ? mapping.getRemainingSessions() : 0)
                    .sum();
            statistics.put("remainingSessions", remainingSessions);
            
            return statistics;
        } catch (Exception e) {
            log.error("❌ 회기관리 통계 조회 실패: {}", e.getMessage(), e);
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_SESSION_STATS_QUERY_FAILED, e);
        }
    }

    @Override
    public List<Map<String, Object>> getSessions() {
        try {
            // 표준화 2025-12-05: BaseTenantAwareService 상속으로 getTenantId() 사용
            String tenantId = getTenantId();
            List<ConsultantClientMapping> mappings = mappingRepository.findByTenantId(tenantId);
            
            return mappings.stream()
                    .map(mapping -> {
                        Map<String, Object> sessionData = new HashMap<>();
                        sessionData.put("id", mapping.getId());
                        sessionData.put("consultantName", mapping.getConsultant() != null ? mapping.getConsultant().getName() : "N/A");
                        sessionData.put("clientName", mapping.getClient() != null ? mapping.getClient().getName() : "N/A");
                        sessionData.put("status", mapping.getStatus() != null ? mapping.getStatus().toString() : "UNKNOWN");
                        sessionData.put("totalSessions", mapping.getTotalSessions());
                        sessionData.put("remainingSessions", mapping.getRemainingSessions());
                        sessionData.put("startDate", mapping.getStartDate());
                        sessionData.put("endDate", mapping.getEndDate());
                        sessionData.put("createdAt", mapping.getCreatedAt());
                        return sessionData;
                    })
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("❌ 회기관리 목록 조회 실패: {}", e.getMessage(), e);
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_SESSION_LIST_QUERY_FAILED, e);
        }
    }

    /**
     * 상담사(Consultant) + 상담 겸직 관리자(ADMIN) 병합 목록.
     */
    private List<User> mergeConsultantActorsForTenant(String tenantId) {
        List<User> out = new ArrayList<>();
        for (Consultant c : consultantRepository.findByTenantIdAndIsDeletedFalse(tenantId)) {
            out.add(c);
        }
        for (User admin : userRepository.findCounselingEnabledAdminsByTenantId(tenantId)) {
            boolean dup = out.stream().anyMatch(u -> u.getId() != null && u.getId().equals(admin.getId()));
            if (!dup) {
                out.add(admin);
            }
        }
        return out;
    }

    private static final int COUNSELING_ADMIN_DEFAULT_MAX_CLIENTS = 20;

    private Map<String, Object> buildCounselingAdminConsultantSpecialtyRow(User admin, String tenantId,
            Map<String, Map<String, String>> gradeStyles) {
        Map<String, Object> consultantData = new HashMap<>();
        consultantData.put("id", admin.getId());
        consultantData.put("name", admin.getName());
        consultantData.put("email", admin.getEmail());
        String decryptedPhone = null;
        if (admin.getPhone() != null && !admin.getPhone().trim().isEmpty()) {
            try {
                decryptedPhone = encryptionUtil.decrypt(admin.getPhone());
                log.info("🔓 상담 겸직 관리자 전화번호 복호화 완료: {}", PhoneLogMasking.maskForLog(decryptedPhone));
            } catch (Exception e) {
                log.error("❌ 상담 겸직 관리자 전화번호 복호화 실패: {}", e.getMessage());
                decryptedPhone = AdminServiceUserFacingMessages.DISPLAY_DECRYPTION_FAILED;
            }
        }
        consultantData.put("phone", decryptedPhone);
        consultantData.put("role", admin.getRole());
        consultantData.put("isActive", admin.getIsActive());
        consultantData.put("branchCode", null);
        consultantData.put("createdAt", admin.getCreatedAt());
        consultantData.put("updatedAt", admin.getUpdatedAt());
        String grade = admin.getGrade() != null ? admin.getGrade() : "CONSULTANT_JUNIOR";
        Map<String, String> style = gradeStyles.getOrDefault(grade, Map.of("color", "#6b7280", "icon", "⭐"));
        consultantData.put("gradeColor", style.get("color"));
        consultantData.put("gradeIcon", style.get("icon"));
        consultantData.put("grade", grade);
        long actualCurrentClients = mappingRepository.countByConsultantIdAndStatusIn(
                tenantId,
                admin.getId(),
                List.of(ConsultantClientMapping.MappingStatus.ACTIVE, ConsultantClientMapping.MappingStatus.PAYMENT_CONFIRMED));
        consultantData.put("currentClients", (int) actualCurrentClients);
        consultantData.put("maxClients", COUNSELING_ADMIN_DEFAULT_MAX_CLIENTS);
        consultantData.put("totalClients", 0);
        consultantData.put("totalConsultations",
                admin.getTotalConsultations() != null ? admin.getTotalConsultations() : 0);
        consultantData.put("averageRating", 0.0);
        consultantData.put("totalRatings", 0);
        consultantData.put("yearsOfExperience", 0);
        consultantData.put("isAvailable", Boolean.TRUE);
        String specialization = admin.getSpecialization();
        if (specialization != null && !specialization.trim().isEmpty()) {
            consultantData.put("specialization", specialization);
            consultantData.put("specializationDetails", getSpecializationDetailsFromDB(specialization));
        } else {
            consultantData.put("specialization", null);
            consultantData.put("specializationDetails", new ArrayList<>());
        }
        consultantData.put("professionalProviderTypeCode", admin.getProfessionalProviderTypeCode());
        return consultantData;
    }

    private Map<String, Object> buildCounselingAdminConsultantVacationRow(User admin, String tenantId, String date,
            Map<String, Object> allVacations) {
        Map<String, Object> consultantData = new HashMap<>();
        consultantData.put("id", admin.getId());
        Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(admin);
        if (decryptedData != null) {
            consultantData.put("name", decryptedData.get("name"));
            consultantData.put("email", decryptedData.get("email"));
            consultantData.put("phone", decryptedData.get("phone"));
        } else {
            log.warn("⚠️ 상담 겸직 관리자 개인정보 캐시 없음, 직접 복호화: userId={}", admin.getId());
            consultantData.put("name", encryptionUtil.safeDecrypt(admin.getName()));
            consultantData.put("email", encryptionUtil.safeDecrypt(admin.getEmail()));
            String decryptedPhone = null;
            if (admin.getPhone() != null && !admin.getPhone().trim().isEmpty()) {
                try {
                    decryptedPhone = encryptionUtil.decrypt(admin.getPhone());
                } catch (Exception e) {
                    log.error("❌ 상담 겸직 관리자 전화번호 복호화 실패: {}", e.getMessage());
                    decryptedPhone = AdminServiceUserFacingMessages.DISPLAY_DECRYPTION_FAILED;
                }
            }
            consultantData.put("phone", decryptedPhone);
        }
        consultantData.put("role", admin.getRole());
        consultantData.put("isActive", admin.getIsActive());
        consultantData.put("branchCode", null);
        consultantData.put("createdAt", admin.getCreatedAt());
        consultantData.put("updatedAt", admin.getUpdatedAt());
        consultantData.put("profileImageUrl", admin.getProfileImageUrl());
        long actualCurrentClients = mappingRepository.countByConsultantIdAndStatusIn(
                tenantId,
                admin.getId(),
                List.of(ConsultantClientMapping.MappingStatus.ACTIVE, ConsultantClientMapping.MappingStatus.PAYMENT_CONFIRMED));
        consultantData.put("currentClients", (int) actualCurrentClients);
        consultantData.put("maxClients", COUNSELING_ADMIN_DEFAULT_MAX_CLIENTS);
        consultantData.put("totalClients", 0);
        consultantData.put("totalConsultations",
                admin.getTotalConsultations() != null ? admin.getTotalConsultations() : 0);
        consultantData.put("averageRating", 0.0);
        consultantData.put("totalRatings", 0);
        consultantData.put("yearsOfExperience", 0);
        consultantData.put("isAvailable", Boolean.TRUE);
        String specialization = admin.getSpecialization();
        if (specialization != null && !specialization.trim().isEmpty()) {
            consultantData.put("specialization", specialization);
            consultantData.put("specializationDetails", getSpecializationDetailsFromDB(specialization));
        } else {
            consultantData.put("specialization", null);
            consultantData.put("specializationDetails", new ArrayList<>());
        }
        String consultantId = admin.getId().toString();
        @SuppressWarnings("unchecked")
        Map<String, Object> consultantVacations = (Map<String, Object>) allVacations.get(consultantId);
        if (consultantVacations != null && consultantVacations.containsKey(date)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> vacationInfo = (Map<String, Object>) consultantVacations.get(date);
            consultantData.put("isOnVacation", true);
            consultantData.put("vacationType", vacationInfo.get("type"));
            consultantData.put("vacationReason", vacationInfo.get("reason"));
            consultantData.put("vacationStartTime", vacationInfo.get("startTime"));
            consultantData.put("vacationEndTime", vacationInfo.get("endTime"));
            consultantData.put("vacationConsultantName", vacationInfo.get("consultantName"));
            consultantData.put("busy", true);
            consultantData.put("isVacation", true);
        } else {
            consultantData.put("isOnVacation", false);
            consultantData.put("vacationType", null);
            consultantData.put("vacationReason", null);
            consultantData.put("vacationStartTime", null);
            consultantData.put("vacationEndTime", null);
            consultantData.put("busy", false);
            consultantData.put("isVacation", false);
        }
        consultantData.put("professionalProviderTypeCode", admin.getProfessionalProviderTypeCode());
        return consultantData;
    }

    @Override
    public List<User> getAllConsultants() {
        String tenantId = getTenantId();
        List<User> consultants = mergeConsultantActorsForTenant(tenantId);
        
        consultants.forEach(consultant -> {
            if (consultant.getPhone() != null && !consultant.getPhone().trim().isEmpty()) {
                try {
                    String decryptedPhone = encryptionUtil.decrypt(consultant.getPhone());
                    consultant.setPhone(decryptedPhone);
                    log.info("🔓 상담사 전화번호 복호화 완료: {}", PhoneLogMasking.maskForLog(decryptedPhone));
                } catch (Exception e) {
                    log.error("❌ 상담사 전화번호 복호화 실패: {}", e.getMessage());
                    consultant.setPhone(AdminServiceUserFacingMessages.DISPLAY_DECRYPTION_FAILED);
                }
            }
        });
        
        return consultants;
    }
    
    @Override
    public List<Map<String, Object>> getAllConsultantsWithSpecialty() {
        // 표준화 2025-12-05: tenantId 필터링 필수
        String tenantId = getTenantId();
        List<Consultant> consultants = consultantRepository.findActiveConsultantsByTenantId(tenantId);
        
        Map<String, Map<String, String>> gradeStyles = new HashMap<>();
        try {
            List<CommonCode> gradeCodes = commonCodeService.getCommonCodesByGroup("CONSULTANT_GRADE");
            for (CommonCode code : gradeCodes) {
                Map<String, String> style = new HashMap<>();
                style.put("color", code.getColorCode() != null ? code.getColorCode() : "#6b7280");
                style.put("icon", code.getIcon() != null ? code.getIcon() : "⭐");
                gradeStyles.put(code.getCodeValue(), style);
            }
        } catch (Exception e) {
            log.warn("상담사 등급 스타일 조회 실패, 기본값 사용: {}", e.getMessage());
        }
        
        List<Map<String, Object>> rows = consultants.stream()
            .map(consultant -> {
                Map<String, Object> consultantData = new HashMap<>();
                consultantData.put("id", consultant.getId());
                consultantData.put("name", consultant.getName());
                consultantData.put("email", consultant.getEmail());
                
                String decryptedPhone = null;
                if (consultant.getPhone() != null && !consultant.getPhone().trim().isEmpty()) {
                    try {
                        decryptedPhone = encryptionUtil.decrypt(consultant.getPhone());
                        log.info("🔓 상담사 전화번호 복호화 완료: {}", PhoneLogMasking.maskForLog(decryptedPhone));
                    } catch (Exception e) {
                        log.error("❌ 상담사 전화번호 복호화 실패: {}", e.getMessage());
                        decryptedPhone = AdminServiceUserFacingMessages.DISPLAY_DECRYPTION_FAILED;
                    }
                }
                consultantData.put("phone", decryptedPhone);
                
                consultantData.put("role", consultant.getRole());
                consultantData.put("isActive", consultant.getIsActive());
                consultantData.put("branchCode", null); // 표준화 2025-12-06: 브랜치 코드 사용 금지
                consultantData.put("createdAt", consultant.getCreatedAt());
                consultantData.put("updatedAt", consultant.getUpdatedAt());
                
                String grade = consultant.getGrade() != null ? consultant.getGrade() : "CONSULTANT_JUNIOR";
                Map<String, String> style = gradeStyles.getOrDefault(grade, Map.of("color", "#6b7280", "icon", "⭐"));
                consultantData.put("gradeColor", style.get("color"));
                consultantData.put("gradeIcon", style.get("icon"));
                consultantData.put("grade", grade);
                
                String currentTenantId = getTenantIdOrNull();
                
                long actualCurrentClients = currentTenantId != null ? 
                    mappingRepository.countByConsultantIdAndStatusIn(
                        currentTenantId,
                        consultant.getId(), 
                        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                        List.of(ConsultantClientMapping.MappingStatus.ACTIVE, ConsultantClientMapping.MappingStatus.PAYMENT_CONFIRMED)
                    ) : 0L;
                consultantData.put("currentClients", (int) actualCurrentClients);
                consultantData.put("maxClients", consultant.getMaxClients());
                consultantData.put("totalClients", consultant.getTotalClients());
                consultantData.put("totalConsultations", consultant.getTotalConsultations());
                try {
                    Map<String, Object> ratingStats = consultantRatingService.getConsultantRatingStats(consultant.getId());
                    if (ratingStats != null && !ratingStats.isEmpty()) {
                        consultantData.put("averageRating", ratingStats.getOrDefault("averageHeartScore", 0.0));
                        consultantData.put("totalRatings", ratingStats.getOrDefault("totalRatingCount", 0));
                    } else {
                        consultantData.put("averageRating", 0.0);
                        consultantData.put("totalRatings", 0);
                    }
                } catch (Exception e) {
                    log.warn("평점 데이터 조회 실패, 기본값 사용: consultantId={}, error={}", consultant.getId(), e.getMessage());
                    consultantData.put("averageRating", 0.0);
                    consultantData.put("totalRatings", 0);
                }
                consultantData.put("yearsOfExperience", consultant.getYearsOfExperience());
                consultantData.put("isAvailable", consultant.getIsAvailable());
                
                String specialization = consultant.getSpecialization();
                if (specialization != null && !specialization.trim().isEmpty()) {
                    consultantData.put("specialization", specialization);
                    consultantData.put("specializationDetails", getSpecializationDetailsFromDB(specialization));
                } else {
                    consultantData.put("specialization", null);
                    consultantData.put("specializationDetails", new ArrayList<>());
                }
                consultantData.put("professionalProviderTypeCode", consultant.getProfessionalProviderTypeCode());

                return consultantData;
            })
            .collect(Collectors.toList());
        for (User admin : userRepository.findCounselingEnabledAdminsByTenantId(tenantId)) {
            if (Boolean.TRUE.equals(admin.getIsActive())) {
                rows.add(buildCounselingAdminConsultantSpecialtyRow(admin, tenantId, gradeStyles));
            }
        }
        return rows;
    }
    
    /**
     * 휴무 정보를 포함한 상담사 목록 조회 (관리자 스케줄링·선생님 색 팔레트용).
     *
     * <p>색 순번({@code getTeacherColor}) SSOT를 위해 <strong>비활성 상담사를 포함한다</strong>.
     * 제외 기준은 {@code isDeleted = false} 만이다(삭제·소프트삭제 제외).
     * Consultant/User에 퇴사 전용 상태 필드가 없으므로 퇴사는 {@code isDeleted}로만 배제한다.
     * {@code isActive} 필드는 응답 Map에 유지되어 필터·칩·범례가 동일 배열로 색을 매기면서
     * UI에서 활성만 표시할 수 있다.</p>
     *
     * @param date 휴무 조회 기준일 (yyyy-MM-dd)
     * @return 상담사 Map 목록 (비활성 포함, isActive 유지)
     */
    @Override
    public List<Map<String, Object>> getAllConsultantsWithVacationInfo(String date) {
        log.info("휴무 정보를 포함한 상담사 목록 조회(비활성 포함·삭제 제외): date={}", date);
        
        // 표준화 2025-12-05: tenantId 필터링 필수
        String tenantId = getTenantIdOrNull();
        if (tenantId == null || tenantId.isEmpty()) {
            log.error("❌ tenantId가 설정되지 않았습니다. 상담사 목록을 조회할 수 없습니다.");
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_TENANT_ID_REQUIRED_IN_CONTEXT);
        }
        log.info("✅ tenantId 확인: {}", tenantId);
        // 색 팔레트: 비활성 포함 / 삭제(isDeleted=true)만 제외. findActive* 사용 금지(#1613).
        List<Consultant> consultants = consultantRepository.findByTenantIdAndIsDeletedFalse(tenantId);
        
        Map<String, Object> allVacations = consultantAvailabilityService.getAllConsultantsVacations(date);

        // N+1 제거: consultant 루프 내 per-consultant 집계 호출 제거
        List<Long> consultantIds = consultants.stream()
                .map(Consultant::getId)
                .collect(Collectors.toList());

        String tenantId2 = com.coresolution.core.context.TenantContextHolder.getTenantId();

        List<ConsultantClientMapping.MappingStatus> currentStatuses = List.of(
                ConsultantClientMapping.MappingStatus.ACTIVE,
                ConsultantClientMapping.MappingStatus.PAYMENT_CONFIRMED
        );

        Map<Long, Long> currentClientsByConsultantId = new HashMap<>();
        if (tenantId2 != null && !tenantId2.isEmpty()) {
            List<Object[]> mappingRows = mappingRepository.countCurrentClientsByConsultantIdsAndStatusIn(
                    tenantId2,
                    consultantIds,
                    currentStatuses
            );
            for (Object[] row : mappingRows) {
                if (row == null || row.length < 2 || row[0] == null) {
                    continue;
                }
                Long consultantId = ((Number) row[0]).longValue();
                Long count = row[1] != null ? ((Number) row[1]).longValue() : 0L;
                currentClientsByConsultantId.put(consultantId, count);
            }
        }

        Map<Long, Map<String, Object>> ratingStatsByConsultantId = new HashMap<>();
        if (tenantId2 != null && !tenantId2.isEmpty()) {
            try {
                Map<Long, Map<String, Object>> temp = consultantRatingService.getConsultantRatingStatsByConsultantIds(
                        consultantIds);
                if (temp != null) {
                    ratingStatsByConsultantId = temp;
                }
            } catch (Exception e) {
                log.warn("평점 데이터 일괄 조회 실패: tenantId={}, error={}", tenantId2, e.getMessage());
            }
        }

        final Map<Long, Map<String, Object>> ratingStatsByConsultantIdFinal = ratingStatsByConsultantId;
        
        List<Map<String, Object>> rows = consultants.stream()
            .map(consultant -> {
                Map<String, Object> consultantData = new HashMap<>();
                consultantData.put("id", consultant.getId());
                
                // 표준화 2025-12-08: 개인정보 캐시 서비스를 사용하여 복호화된 데이터 사용
                Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(consultant);
                if (decryptedData != null) {
                    consultantData.put("name", decryptedData.get("name"));
                    consultantData.put("email", decryptedData.get("email"));
                    consultantData.put("phone", decryptedData.get("phone"));
                } else {
                    // 캐시에 없으면 직접 복호화 (fallback)
                    log.warn("⚠️ 상담사 개인정보 캐시 없음, 직접 복호화: consultantId={}", consultant.getId());
                    consultantData.put("name", encryptionUtil.safeDecrypt(consultant.getName()));
                    consultantData.put("email", encryptionUtil.safeDecrypt(consultant.getEmail()));
                    
                    String decryptedPhone = null;
                    if (consultant.getPhone() != null && !consultant.getPhone().trim().isEmpty()) {
                        try {
                            decryptedPhone = encryptionUtil.decrypt(consultant.getPhone());
                        } catch (Exception e) {
                            log.error("❌ 상담사 전화번호 복호화 실패: {}", e.getMessage());
                            decryptedPhone = AdminServiceUserFacingMessages.DISPLAY_DECRYPTION_FAILED;
                        }
                    }
                    consultantData.put("phone", decryptedPhone);
                }
                
                consultantData.put("role", consultant.getRole());
                consultantData.put("isActive", consultant.getIsActive());
                consultantData.put("branchCode", null); // 표준화 2025-12-06: 브랜치 코드 사용 금지
                consultantData.put("createdAt", consultant.getCreatedAt());
                consultantData.put("updatedAt", consultant.getUpdatedAt());
                consultantData.put("profileImageUrl", consultant.getProfileImageUrl());
                
                long actualCurrentClients = currentClientsByConsultantId.getOrDefault(
                        consultant.getId(),
                        0L
                );
                consultantData.put("currentClients", (int) actualCurrentClients);
                consultantData.put("maxClients", consultant.getMaxClients());
                consultantData.put("totalClients", consultant.getTotalClients());
                consultantData.put("totalConsultations", consultant.getTotalConsultations());

                Map<String, Object> ratingStats = ratingStatsByConsultantIdFinal.get(consultant.getId());
                if (ratingStats != null && !ratingStats.isEmpty()) {
                    Object avgObj = ratingStats.get("averageHeartScore");
                    Object totalObj = ratingStats.get("totalRatingCount");
                    consultantData.put("averageRating", avgObj != null ? ((Number) avgObj).doubleValue() : 0.0);
                    consultantData.put("totalRatings", totalObj != null ? ((Number) totalObj).longValue() : 0L);
                } else {
                    consultantData.put("averageRating", 0.0);
                    consultantData.put("totalRatings", 0);
                }
                consultantData.put("yearsOfExperience", consultant.getYearsOfExperience());
                consultantData.put("isAvailable", consultant.getIsAvailable());
                
                String specialization = consultant.getSpecialization();
                if (specialization != null && !specialization.trim().isEmpty()) {
                    consultantData.put("specialization", specialization);
                    consultantData.put("specializationDetails", getSpecializationDetailsFromDB(specialization));
                } else {
                    consultantData.put("specialization", null);
                    consultantData.put("specializationDetails", new ArrayList<>());
                }
                consultantData.put("professionalProviderTypeCode", consultant.getProfessionalProviderTypeCode());

                String consultantId = consultant.getId().toString();
                @SuppressWarnings("unchecked")
                Map<String, Object> consultantVacations = (Map<String, Object>) allVacations.get(consultantId);
                
                if (consultantVacations != null && consultantVacations.containsKey(date)) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> vacationInfo = (Map<String, Object>) consultantVacations.get(date);
                    consultantData.put("isOnVacation", true);
                    consultantData.put("vacationType", vacationInfo.get("type"));
                    consultantData.put("vacationReason", vacationInfo.get("reason"));
                    consultantData.put("vacationStartTime", vacationInfo.get("startTime"));
                    consultantData.put("vacationEndTime", vacationInfo.get("endTime"));
                    consultantData.put("vacationConsultantName", vacationInfo.get("consultantName"));
                    
                    consultantData.put("busy", true); // 휴가 중이므로 바쁨
                    consultantData.put("isVacation", true); // 휴가 상태임을 명시
                } else {
                    consultantData.put("isOnVacation", false);
                    consultantData.put("vacationType", null);
                    consultantData.put("vacationReason", null);
                    consultantData.put("vacationStartTime", null);
                    consultantData.put("vacationEndTime", null);
                    
                    consultantData.put("busy", false); // 기본적으로 여유
                    consultantData.put("isVacation", false); // 휴가 아님
                }
                
                return consultantData;
            })
            .collect(Collectors.toList());
        for (User admin : userRepository.findCounselingEnabledAdminsByTenantId(tenantId)) {
            if (Boolean.TRUE.equals(admin.getIsActive())) {
                rows.add(buildCounselingAdminConsultantVacationRow(admin, tenantId, date, allVacations));
            }
        }
        return rows;
    }
    
     /**
     * 데이터베이스에서 전문분야 상세 정보 조회
     */
    private List<Map<String, String>> getSpecializationDetailsFromDB(String specialization) {
        if (specialization == null || specialization.trim().isEmpty()) {
            return new ArrayList<>();
        }
        
        String[] codes = specialization.split(",");
        List<Map<String, String>> details = new ArrayList<>();
        
        for (String code : codes) {
            code = code.trim();
            if (!code.isEmpty()) {
                Map<String, String> detail = new HashMap<>();
                detail.put("code", code);
                detail.put("name", getSpecialtyNameByCode(code));
                details.add(detail);
            }
        }
        
        return details;
    }
    
     /**
     * 코드로 전문분야 이름 조회 (한글 통일)
     */
    private String getSpecialtyNameByCode(String code) {
        if (code == null || code.trim().isEmpty()) {
            return AdminServiceUserFacingMessages.DISPLAY_SPECIALTY_NOT_SET;
        }

        if (code.matches(".*[가-힣].*")) {
            return code;
        }

        return AdminServiceUserFacingMessages.SPECIALTY_CODE_TO_KOREAN_DISPLAY_NAME.getOrDefault(code, code);
    }
    
     /**
     * 사용자 개인정보 복호화
     */
    private User decryptUserPersonalData(User user) {
        if (user == null || encryptionUtil == null) {
            return user;
        }
        
        try {
            if (user.getName() != null && !user.getName().trim().isEmpty()) {
                if (isEncryptedData(user.getName())) {
                    user.setName(encryptionUtil.decrypt(user.getName()));
                }
            }
            
            if (user.getNickname() != null && !user.getNickname().trim().isEmpty()) {
                if (isEncryptedData(user.getNickname())) {
                    user.setNickname(encryptionUtil.decrypt(user.getNickname()));
                }
            }
            
            if (user.getPhone() != null && !user.getPhone().trim().isEmpty()) {
                if (isEncryptedData(user.getPhone())) {
                    user.setPhone(encryptionUtil.decrypt(user.getPhone()));
                }
            }
            
            if (user.getGender() != null && !user.getGender().trim().isEmpty()) {
                if (isEncryptedData(user.getGender())) {
                    user.setGender(encryptionUtil.decrypt(user.getGender()));
                }
            }
            
        } catch (Exception e) {
            log.warn("사용자 개인정보 복호화 실패: {}", e.getMessage());
        }
        
        return user;
    }
    
     /**
     * 데이터가 암호화된 데이터인지 확인
     /**
     * Base64 패턴과 길이로 판단
     */
    private boolean isEncryptedData(String data) {
        if (data == null || data.trim().isEmpty()) {
            return false;
        }
        
        if (!data.matches("^[A-Za-z0-9+/]*={0,2}$")) {
            return false;
        }
        
        if (data.length() < 20) {
            return false;
        }
        
        if (data.matches(".*[가-힣].*") || data.matches(".*[^A-Za-z0-9+/=].*")) {
            return false;
        }
        
        return true;
    }

    /**
     * 스케줄 목록용: 내담자/상담사 전화·이메일 복호화(캐시 우선).
     * {@link ScheduleListUserFieldsResolver}에 위임.
     */
    private String resolveScheduleUserPhoneForList(User user) {
        return scheduleListUserFieldsResolver.resolvePhoneForScheduleList(user);
    }

    private String resolveScheduleUserEmailForList(User user) {
        return scheduleListUserFieldsResolver.resolveEmailForScheduleList(user);
    }

    @Override
    public List<Client> getAllClients() {
        String tenantId = getTenantIdOrNull();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            return new ArrayList<>();
        }
        List<User> clientUsers = userRepository.findByRoleAndIsActiveTrue(tenantId, UserRole.CLIENT);
        
        log.info("🔍 내담자 조회 - 총 {}명", clientUsers.size());
        
        for (User user : clientUsers) {
            log.debug("👤 내담자 원본 데이터 - ID: {}, 이메일: '{}', 활성상태: {}, 삭제상태: {}, 역할: {}",
                user.getId(), EmailLogMasking.maskForLog(user.getEmail()), user.getIsActive(), user.getIsDeleted(), user.getRole());
        }
        
        clientUsers = clientUsers.stream()
            .map(user -> decryptUserPersonalData(user))
            .collect(Collectors.toList());
        
        List<User> allUsers = userRepository.findByTenantId(tenantId);
        List<User> allClientUsers = allUsers.stream()
            .filter(user -> user.getRole() == UserRole.CLIENT)
            .collect(Collectors.toList());
        
        log.info("🔍 전체 사용자 중 CLIENT 역할 - 총 {}명 (삭제 포함)", allClientUsers.size());
        for (User user : allClientUsers) {
            log.debug("👤 전체 내담자 - ID: {}, 이메일: '{}', 활성상태: {}, 삭제상태: {}",
                user.getId(), EmailLogMasking.maskForLog(user.getEmail()), user.getIsActive(), user.getIsDeleted());
        }
        
        return clientUsers.stream()
            .map(user -> {
                Client client = new Client();
                client.setId(user.getId());
                client.setName(user.getName());
                client.setEmail(user.getEmail());
                
                String phone = user.getPhone();
                if (phone == null || phone.trim().isEmpty()) {
                    phone = "-"; // SNS 가입자는 전화번호가 없을 수 있음
                } else {
                    phone = scheduleListUserFieldsResolver.formatPhoneNumber(phone);
                }
                client.setPhone(phone);
                
                client.setBirthDate(user.getBirthDate());
                client.setGender(user.getGender());
                client.setBranchCode(null); // 표준화 2025-12-06: 브랜치 코드 사용 금지
                client.setIsDeleted(user.getIsDeleted()); // isDeleted 필드 직접 사용
                client.setCreatedAt(user.getCreatedAt());
                client.setUpdatedAt(user.getUpdatedAt());
                
                log.debug("👤 내담자 최종 데이터 - ID: {}, 이메일: '{}', 삭제상태: {}",
                    user.getId(), EmailLogMasking.maskForLog(user.getEmail()), user.getIsDeleted());

                return client;
            })
            .collect(Collectors.toList());
    }

    private static boolean isSummaryClientsWithMappingView(String view) {
        return view != null
                && ("summary".equalsIgnoreCase(view.trim())
                || "matching-queue".equalsIgnoreCase(view.trim()));
    }

    @Override
    public List<Map<String, Object>> getAllClientsWithMappingInfo() {
        return getAllClientsWithMappingInfo(null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAllClientsWithMappingInfo(String view) {
        try {
            boolean summary = isSummaryClientsWithMappingView(view);
            log.info("🔍 통합 내담자 데이터 조회 시작 view={}", summary ? "summary" : "full");

            String tenantId = getTenantId();
            List<User> clientUsers = userRepository.findByRole(tenantId, UserRole.CLIENT).stream()
                    .filter(ClientVisibilityPolicy::isVisible)
                    .collect(Collectors.toList());
            log.info("🔍 내담자 수: {}", clientUsers.size());

            if (summary) {
                return buildClientsWithMappingInfoSummary(tenantId, clientUsers);
            }
            return buildClientsWithMappingInfoFull(tenantId, clientUsers);
        } catch (Exception e) {
            log.error("❌ 통합 내담자 데이터 조회 실패", e);
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_INTEGRATED_CLIENT_DATA_QUERY_FAILED_FMT, e.getMessage()), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public AdminListPageResult<Map<String, Object>> getClientsWithMappingInfoPage(
            String view, Pageable pageable) {
        try {
            boolean summary = isSummaryClientsWithMappingView(view);
            String tenantId = getTenantId();
            Pageable safePageable = pageable != null ? pageable : org.springframework.data.domain.PageRequest.of(0, 20);
            Page<User> clientPage = userRepository.findVisibleClientsForMappingList(
                    tenantId, UserRole.CLIENT, ClientVisibilityPolicy.EXCLUDED_LIFECYCLES, safePageable);
            List<User> clientUsers = clientPage.getContent();
            log.info("🔍 통합 내담자 페이지 조회 view={}, page={}, size={}, total={}",
                    summary ? "summary" : "full",
                    safePageable.getPageNumber(),
                    safePageable.getPageSize(),
                    clientPage.getTotalElements());

            List<Map<String, Object>> content = summary
                    ? buildClientsWithMappingInfoSummary(tenantId, clientUsers)
                    : buildClientsWithMappingInfoFull(tenantId, clientUsers);
            return new AdminListPageResult<>(content, clientPage.getTotalElements());
        } catch (Exception e) {
            log.error("❌ 통합 내담자 페이지 조회 실패", e);
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_INTEGRATED_CLIENT_DATA_QUERY_FAILED_FMT, e.getMessage()), e);
        }
    }

    /**
     * with-mapping-info full 페이로드 — 페이지(또는 전체) 내담자만 매핑 JOIN FETCH.
     *
     * @param tenantId    테넌트 ID
     * @param clientUsers 가시 내담자
     * @return full maps
     */
    private List<Map<String, Object>> buildClientsWithMappingInfoFull(
            String tenantId, List<User> clientUsers) {
        List<Long> clientIds = clientUsers.stream()
                .map(User::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        Map<Long, Client> clientRowById = clientIds.isEmpty()
                ? Collections.emptyMap()
                : clientRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, clientIds).stream()
                        .filter(row -> row.getId() != null)
                        .collect(Collectors.toMap(Client::getId, row -> row, (left, right) -> left));

        List<ConsultantClientMapping> pageMappings = clientIds.isEmpty()
                ? Collections.emptyList()
                : mappingRepository.findAllWithDetailsByTenantIdAndClientIdIn(tenantId, clientIds);
        log.info("🔍 매칭 수(페이지 내담자 기준): {}", pageMappings.size());

        Map<Long, List<ConsultantClientMapping>> mappingsByClientId = pageMappings.stream()
                .filter(mapping -> mapping.getClient() != null && mapping.getClient().getId() != null)
                .collect(Collectors.groupingBy(
                        mapping -> mapping.getClient().getId(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        List<Map<String, Object>> result = new ArrayList<>(clientUsers.size());
        for (User user : clientUsers) {
            result.add(buildSingleClientWithMappingInfoFull(
                    user, clientRowById.get(user.getId()),
                    mappingsByClientId.getOrDefault(user.getId(), Collections.emptyList())));
        }
        log.info("🔍 통합 내담자 full 조회 완료 - {}명", result.size());
        return result;
    }

    /**
     * 단일 내담자 full with-mapping-info Map.
     *
     * @param user             내담자 User
     * @param clientRow        clients 행 (nullable)
     * @param mappingsForClient 해당 내담자 매핑
     * @return clientData map
     */
    private Map<String, Object> buildSingleClientWithMappingInfoFull(
            User user,
            Client clientRow,
            List<ConsultantClientMapping> mappingsForClient) {
        Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(user);
        String clientName = decryptedData != null ? decryptedData.get("name") : user.getName();
        String clientEmail = decryptedData != null ? decryptedData.get("email") : user.getEmail();
        String clientPhone = decryptedData != null ? decryptedData.get("phone") : user.getPhone();

        Map<String, Object> clientData = new HashMap<>();
        clientData.put("id", user.getId());
        clientData.put("name", clientName != null ? clientName : "");
        clientData.put("email", clientEmail != null ? clientEmail : "");

        String phone = clientPhone;
        if (phone == null || phone.trim().isEmpty()) {
            phone = "-";
        } else {
            phone = scheduleListUserFieldsResolver.formatPhoneNumber(phone);
        }
        clientData.put("phone", phone);

        clientData.put("birthDate", user.getBirthDate());
        clientData.put("gender", decryptedData != null ? decryptedData.get("gender") : user.getGender());
        clientData.put("grade", user.getGrade() != null ? user.getGrade() : "");
        clientData.put("isActive", user.getIsActive());
        putClientEngagementOnMap(clientData, clientRow);
        clientData.put("isDeleted", user.getIsDeleted());
        LifecycleState lifecycleState = user.getLifecycleState();
        clientData.put("lifecycleState",
                lifecycleState != null ? lifecycleState.name() : LifecycleState.ACTIVE.name());
        clientData.put("createdAt", user.getCreatedAt());
        clientData.put("updatedAt", user.getUpdatedAt());
        clientData.put("branchCode", null);
        clientData.put("profileImageUrl", user.getProfileImageUrl());

        String clientMappingTenantId = getTenantIdOrNull();
        if (clientMappingTenantId == null || clientMappingTenantId.isBlank()) {
            clientMappingTenantId = user.getTenantId();
        }
        Map<Long, MergedPackageDisplay> mergedDisplayById = MergedPackageDisplayResolver
                .resolveFromMappings(clientMappingTenantId, mappingsForClient);

        List<Map<String, Object>> mappings = mappingsForClient.stream()
                .map(mapping -> {
                    Map<String, Object> mappingData = new HashMap<>();
                    mappingData.put("mappingId", mapping.getId());
                    mappingData.put("consultantId",
                            mapping.getConsultant() != null ? mapping.getConsultant().getId() : null);
                    if (mapping.getConsultant() != null) {
                        Map<String, String> decryptedConsultant =
                                userPersonalDataCacheService.getDecryptedUserData(mapping.getConsultant());
                        String consultantName = decryptedConsultant != null
                                ? decryptedConsultant.get("name")
                                : mapping.getConsultant().getName();
                        mappingData.put("consultantName", consultantName != null ? consultantName : "");
                    } else {
                        mappingData.put("consultantName", "");
                    }
                    mappingData.put("packageName", mapping.getPackageName());
                    MergedPackageDisplay mergedDisplay = mapping.getId() != null
                            ? mergedDisplayById.getOrDefault(
                                    mapping.getId(), MergedPackageDisplay.plain(mapping.getPackageName()))
                            : MergedPackageDisplay.plain(mapping.getPackageName());
                    mappingData.put("displayPackageName", mergedDisplay.displayPackageName());
                    mappingData.put("mergedPackageNames", mergedDisplay.mergedPackageNames());
                    mappingData.put("totalSessions", mapping.getTotalSessions());
                    mappingData.put("remainingSessions", mapping.getRemainingSessions());
                    mappingData.put("usedSessions", mapping.getUsedSessions());
                    mappingData.put("paymentStatus",
                            mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().toString() : "");
                    mappingData.put("status",
                            mapping.getStatus() != null ? mapping.getStatus().toString() : "");
                    mappingData.put("packagePrice", mapping.getPackagePrice());
                    mappingData.put("createdAt", mapping.getCreatedAt());
                    mappingData.put("updatedAt", mapping.getUpdatedAt());
                    mappingData.put("terminatedAt", mapping.getTerminatedAt());
                    mappingData.put("notes", mapping.getNotes());
                    return mappingData;
                })
                .collect(Collectors.toList());

        clientData.put("mappings", mappings);
        clientData.put("mappingCount", mappings.size());

        long activeMappingCount = mappings.stream()
                .filter(mapping -> "APPROVED".equals(mapping.get("status")))
                .count();
        clientData.put("activeMappingCount", activeMappingCount);

        int totalRemainingSessions = mappings.stream()
                .filter(mapping -> "APPROVED".equals(mapping.get("status")))
                .mapToInt(mapping -> (Integer) mapping.get("remainingSessions"))
                .sum();
        clientData.put("totalRemainingSessions", totalRemainingSessions);

        Map<String, Long> paymentStatusCount = mappings.stream()
                .collect(Collectors.groupingBy(
                        mapping -> (String) mapping.get("paymentStatus"),
                        Collectors.counting()
                ));
        clientData.put("paymentStatusCount", paymentStatusCount);
        return clientData;
    }

    /**
     * 대시보드 매칭 큐/KPI 용 슬림 페이로드 (mappings[]·paymentStatusCount 등 제외).
     *
     * @param tenantId    테넌트 ID
     * @param clientUsers 가시 내담자 목록
     * @return summary maps
     */
    private List<Map<String, Object>> buildClientsWithMappingInfoSummary(
            String tenantId, List<User> clientUsers) {
        Map<Long, Long> mappingCountByClientId = new HashMap<>();
        List<Object[]> countRows = mappingRepository.countMappingsGroupedByClientId(tenantId);
        if (countRows != null) {
            for (Object[] row : countRows) {
                if (row == null || row.length < 2 || row[0] == null) {
                    continue;
                }
                mappingCountByClientId.put(
                        ((Number) row[0]).longValue(),
                        row[1] != null ? ((Number) row[1]).longValue() : 0L);
            }
        }
        List<Map<String, Object>> result = new ArrayList<>(clientUsers.size());
        for (User user : clientUsers) {
            Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(user);
            String clientName = decryptedData != null ? decryptedData.get("name") : user.getName();
            String clientEmail = decryptedData != null ? decryptedData.get("email") : user.getEmail();
            String clientPhone = decryptedData != null ? decryptedData.get("phone") : user.getPhone();

            Map<String, Object> clientData = new HashMap<>();
            clientData.put("id", user.getId());
            clientData.put("name", clientName != null ? clientName : "");
            clientData.put("email", clientEmail != null ? clientEmail : "");
            String phone = clientPhone;
            if (phone == null || phone.trim().isEmpty()) {
                phone = "-";
            } else {
                phone = scheduleListUserFieldsResolver.formatPhoneNumber(phone);
            }
            clientData.put("phone", phone);
            clientData.put("isActive", user.getIsActive());
            clientData.put("isDeleted", user.getIsDeleted());
            LifecycleState lifecycleState = user.getLifecycleState();
            clientData.put("lifecycleState",
                    lifecycleState != null ? lifecycleState.name() : LifecycleState.ACTIVE.name());
            clientData.put("mappingCount",
                    mappingCountByClientId.getOrDefault(user.getId(), 0L).intValue());
            result.add(clientData);
        }
        log.info("✅ 통합 내담자 summary 조회 완료: {}명", result.size());
        return result;
    }

    @Override
    public List<ConsultantClientMapping> getAllMappings() {
        try {
            String tenantId = getTenantId();
            return mappingRepository.findAllWithDetailsByTenantId(tenantId);
        } catch (Exception e) {
            System.err.println("매칭 목록 조회 실패 (빈 목록 반환): " + e.getMessage());
            return new java.util.ArrayList<>();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public AdminListPageResult<ConsultantClientMapping> getMappingsPage(Pageable pageable) {
        try {
            String tenantId = getTenantId();
            Pageable safePageable = pageable != null ? pageable : org.springframework.data.domain.PageRequest.of(0, 20);
            Page<Long> idPage = mappingRepository.findIdsByTenantIdOrderByUpdatedAtDesc(tenantId, safePageable);
            List<Long> ids = idPage.getContent();
            if (ids.isEmpty()) {
                return new AdminListPageResult<>(Collections.emptyList(), idPage.getTotalElements());
            }
            List<ConsultantClientMapping> fetched =
                    mappingRepository.findWithDetailsByTenantIdAndIdIn(tenantId, ids);
            Map<Long, ConsultantClientMapping> byId = fetched.stream()
                    .filter(m -> m.getId() != null)
                    .collect(Collectors.toMap(ConsultantClientMapping::getId, m -> m, (a, b) -> a));
            List<ConsultantClientMapping> ordered = new ArrayList<>(ids.size());
            for (Long id : ids) {
                ConsultantClientMapping mapping = byId.get(id);
                if (mapping != null) {
                    ordered.add(mapping);
                }
            }
            log.info("🔍 매칭 페이지 조회: page={}, size={}, total={}",
                    safePageable.getPageNumber(), safePageable.getPageSize(), idPage.getTotalElements());
            return new AdminListPageResult<>(ordered, idPage.getTotalElements());
        } catch (Exception e) {
            log.error("❌ 매칭 페이지 조회 실패", e);
            return new AdminListPageResult<>(Collections.emptyList(), 0L);
        }
    }

    @Override
    public void prepareMappingsPageForListResponse(List<ConsultantClientMapping> pageMappings) {
        if (pageMappings == null || pageMappings.isEmpty()) {
            return;
        }
        alignCompletedSingleSessionsForList(pageMappings, getTenantIdOrNull());
        for (ConsultantClientMapping m : pageMappings) {
            if (m == null) {
                continue;
            }
            if (ScheduleCancelLinkedMappingReopen.reopenIfLeftover(m)) {
                mappingRepository.save(m);
                log.info("일정 취소 잔여 매칭 ACTIVE 복구: mappingId={}, remainingSessions={}",
                        m.getId(), m.getRemainingSessions());
            }
            Hibernate.initialize(m.getConsultant());
            Hibernate.initialize(m.getClient());
        }
    }

    /**
     * 목록 조회에서 완료 일정이 있는 단회기만 소진 상태로 맞춘다.
     *
     * <p>{@code totalSessions == 1} 이고 이 매핑에 COMPLETED 상담 일정이 있으면,
     * 저장된 status 가 ACTIVE 여도 used=1, remaining=0, status=SESSIONS_EXHAUSTED 로 저장한다.
     * 이미 소진된 행은 다시 쓰지 않는다. tenantId 가 없으면 갱신하지 않는다.
     * 입금 전 가예약({@code PENDING_PAYMENT})과 결제만 확인된 미수금({@code PAYMENT_CONFIRMED})은
     * COMPLETED 일정이 있어도 소진으로 바꾸지 않는다.
     * 다회기·기관연동·바우처·예약만 있는 단회기와 패키지 금액은 바꾸지 않는다.</p>
     *
     * @param pageMappings 목록 페이지
     * @param tenantId 현재 테넌트. blank 이면 갱신하지 않음
     */
    private void alignCompletedSingleSessionsForList(List<ConsultantClientMapping> pageMappings,
            String tenantId) {
        if (tenantId == null || tenantId.isBlank() || pageMappings == null || pageMappings.isEmpty()) {
            return;
        }
        List<ConsultantClientMapping> candidates = new ArrayList<>();
        for (ConsultantClientMapping mapping : pageMappings) {
            if (isCompletedSingleSessionExhaustionCandidate(mapping, tenantId)) {
                candidates.add(mapping);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        List<Long> mappingIds = new ArrayList<>(candidates.size());
        for (ConsultantClientMapping mapping : candidates) {
            mappingIds.add(mapping.getId());
        }
        List<Schedule> completedSchedules = scheduleRepository.findOccupyingSchedulesByMappingIds(
                tenantId, mappingIds, List.of(ScheduleStatus.COMPLETED));
        Set<Long> completedMappingIds = new HashSet<>();
        if (completedSchedules != null) {
            for (Schedule schedule : completedSchedules) {
                if (schedule == null || schedule.getMappingId() == null
                        || schedule.getStatus() != ScheduleStatus.COMPLETED) {
                    continue;
                }
                completedMappingIds.add(schedule.getMappingId());
            }
        }
        for (ConsultantClientMapping mapping : candidates) {
            if (!completedMappingIds.contains(mapping.getId())) {
                continue;
            }
            if (mapping.getStatus() == ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED) {
                continue;
            }
            applyCompletedSingleSessionExhaustion(mapping);
            mappingRepository.save(mapping);
            log.info("완료 단회기 소진 정합: mappingId={}, usedSessions={}, remainingSessions={}, status={}",
                    mapping.getId(), mapping.getUsedSessions(), mapping.getRemainingSessions(),
                    mapping.getStatus());
        }
    }

    /**
     * 완료 단회기 소진 정합 후보. COMPLETED 일정 존재는 호출부에서 확인한다.
     *
     * @param mapping 매핑
     * @param tenantId 현재 테넌트
     * @return ACTIVE 단회기 회기권이고 매핑 tenantId 가 현재 테넌트와 같으면 true.
     *         입금 전 {@code PENDING_PAYMENT}/{@code PAYMENT_CONFIRMED} 는 false
     */
    private boolean isCompletedSingleSessionExhaustionCandidate(ConsultantClientMapping mapping,
            String tenantId) {
        if (mapping == null || mapping.getId() == null || tenantId == null || tenantId.isBlank()) {
            return false;
        }
        String mappingTenantId = mapping.getTenantId();
        if (mappingTenantId == null || mappingTenantId.isBlank() || !tenantId.equals(mappingTenantId)) {
            return false;
        }
        ConsultantClientMapping.MappingStatus status = mapping.getStatus();
        // 입금 전: 가예약(PENDING_PAYMENT, 결제상태 PENDING)과 미수금(PAYMENT_CONFIRMED)은 소진하지 않는다.
        if (status == ConsultantClientMapping.MappingStatus.PENDING_PAYMENT
                || status == ConsultantClientMapping.MappingStatus.PAYMENT_CONFIRMED) {
            return false;
        }
        if (status != ConsultantClientMapping.MappingStatus.ACTIVE) {
            return false;
        }
        if (!PaymentTimingConstants.usesSessionPackRemainingGate(mapping.getPaymentTiming())) {
            return false;
        }
        Integer totalSessions = mapping.getTotalSessions();
        int total = totalSessions == null ? 0 : totalSessions;
        return ShopSessionCountConstants.isSingleSession(total);
    }

    /**
     * 단회기 사용·잔여·상태만 소진 값으로 맞춘다. 패키지 금액은 변경하지 않는다.
     *
     * @param mapping 정합 대상 매핑
     */
    private void applyCompletedSingleSessionExhaustion(ConsultantClientMapping mapping) {
        mapping.setUsedSessions(ShopSessionCountConstants.SINGLE_SESSION_COUNT);
        mapping.setRemainingSessions(0);
        mapping.setStatus(ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED);
        if (mapping.getEndDate() == null) {
            mapping.setEndDate(LocalDateTime.now());
        }
    }

    @Override
    public Set<String> getConsultantClientKeysWithOccupyingSchedulesOnOrAfter(String tenantId,
            LocalDate fromDate) {
        if (tenantId == null || tenantId.isEmpty() || fromDate == null) {
            return Collections.emptySet();
        }
        try {
            List<ScheduleStatus> occupying = List.of(
                    ScheduleStatus.BOOKED,
                    ScheduleStatus.TENTATIVE_PENDING_PAYMENT,
                    ScheduleStatus.CONFIRMED);
            List<Object[]> rows = scheduleRepository.findConsultantClientPairsOccupyingSchedulesOnOrAfter(
                    tenantId, fromDate, occupying);
            Set<String> keys = new HashSet<>();
            for (Object[] row : rows) {
                if (row != null && row.length >= 2 && row[0] != null && row[1] != null) {
                    keys.add(row[0].toString() + "_" + row[1].toString());
                }
            }
            return keys;
        } catch (Exception e) {
            log.warn("getConsultantClientKeysWithOccupyingSchedulesOnOrAfter 실패: {}", e.getMessage());
            return Collections.emptySet();
        }
    }

    @Override
    public Set<Long> getMappingIdsWithOccupyingConsultationSchedules(String tenantId) {
        if (tenantId == null || tenantId.isEmpty()) {
            return Collections.emptySet();
        }
        try {
            return collectMappingIdsWithStatuses(
                    tenantId, ScheduleStatus.occupyingStatusesForConsultationScheduleHistory());
        } catch (Exception e) {
            log.warn("getMappingIdsWithOccupyingConsultationSchedules 실패: {}", e.getMessage());
            return Collections.emptySet();
        }
    }

    @Override
    public Set<Long> getMappingIdsWithOpenOccupyingConsultationSchedules(String tenantId) {
        if (tenantId == null || tenantId.isEmpty()) {
            return Collections.emptySet();
        }
        try {
            return collectMappingIdsWithStatuses(
                    tenantId, ScheduleStatus.occupyingStatusesForProvisionalMapping());
        } catch (Exception e) {
            log.warn("getMappingIdsWithOpenOccupyingConsultationSchedules 실패: {}", e.getMessage());
            return Collections.emptySet();
        }
    }

    /**
     * mappingId 점유 배치 조회 공통.
     *
     * @param tenantId 테넌트 ID
     * @param occupying 상태 목록
     * @return mappingId 집합
     */
    private Set<Long> collectMappingIdsWithStatuses(String tenantId, List<ScheduleStatus> occupying) {
        List<Long> ids = scheduleRepository.findDistinctMappingIdsWithOccupyingSchedules(
                tenantId, occupying);
        Set<Long> result = new HashSet<>();
        if (ids != null) {
            for (Long id : ids) {
                if (id != null) {
                    result.add(id);
                }
            }
        }
        return result;
    }

    @Override
    public Set<String> getConsultantClientKeysWithOccupyingConsultationSchedules(String tenantId) {
        if (tenantId == null || tenantId.isEmpty()) {
            return Collections.emptySet();
        }
        try {
            List<ScheduleStatus> occupying = ScheduleStatus.occupyingStatusesForConsultationScheduleHistory();
            List<Object[]> rows = scheduleRepository.findConsultantClientPairsOccupyingSchedules(
                    tenantId, occupying);
            Set<String> keys = new HashSet<>();
            if (rows != null) {
                for (Object[] row : rows) {
                    if (row != null && row.length >= 2 && row[0] != null && row[1] != null) {
                        keys.add(row[0].toString() + "_" + row[1].toString());
                    }
                }
            }
            return keys;
        } catch (Exception e) {
            log.warn("getConsultantClientKeysWithOccupyingConsultationSchedules 실패: {}", e.getMessage());
            return Collections.emptySet();
        }
    }

    @Override
    public Map<Long, LocalDate> getNextConsultationDateByMappingId(String tenantId, LocalDate fromDate) {
        if (tenantId == null || tenantId.isEmpty() || fromDate == null) {
            return Collections.emptyMap();
        }
        try {
            List<ScheduleStatus> occupying = List.of(
                    ScheduleStatus.BOOKED,
                    ScheduleStatus.TENTATIVE_PENDING_PAYMENT,
                    ScheduleStatus.CONFIRMED);
            List<Object[]> rows = scheduleRepository.findNextConsultationDateByMappingIdOnOrAfter(
                    tenantId, fromDate, occupying);
            Map<Long, LocalDate> result = new HashMap<>();
            if (rows != null) {
                for (Object[] row : rows) {
                    if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
                        continue;
                    }
                    Long mappingId = row[0] instanceof Long
                            ? (Long) row[0]
                            : Long.valueOf(row[0].toString());
                    LocalDate nextDate = row[1] instanceof LocalDate
                            ? (LocalDate) row[1]
                            : LocalDate.parse(row[1].toString());
                    result.put(mappingId, nextDate);
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("getNextConsultationDateByMappingId 실패: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * 매핑 목록 조회마다 schedules 를 재조회한다 (스냅샷·캐시 고정 금지).
     * 상태 SSOT: {@link ScheduleStatus#occupyingStatusesForConsultationScheduleHistory()}
     * — COMPLETED 포함. 월 청구 한눈·완료일 갱신·카드 노출용.
     */
    @Override
    public Map<Long, List<Map<String, Object>>> getConsultationSchedulesByMappingId(
            String tenantId, Collection<Long> mappingIds) {
        if (tenantId == null || tenantId.isEmpty()
                || mappingIds == null || mappingIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            List<Long> distinctIds = mappingIds.stream()
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (distinctIds.isEmpty()) {
                return Collections.emptyMap();
            }
            // OPEN 가드(occupyingStatusesForProvisionalMapping)와 분리 — COMPLETED 필수
            List<ScheduleStatus> occupying =
                    ScheduleStatus.occupyingStatusesForConsultationScheduleHistory();
            List<Schedule> schedules = scheduleRepository.findOccupyingSchedulesByMappingIds(
                    tenantId, distinctIds, occupying);
            Map<Long, List<Map<String, Object>>> result = new HashMap<>();
            if (schedules == null || schedules.isEmpty()) {
                return result;
            }
            for (Schedule schedule : schedules) {
                if (schedule == null || schedule.getMappingId() == null) {
                    continue;
                }
                Map<String, Object> item = new HashMap<>();
                item.put("id", schedule.getId());
                item.put("mappingId", schedule.getMappingId());
                item.put("date", schedule.getDate() != null ? schedule.getDate().toString() : null);
                item.put("startTime", schedule.getStartTime() != null
                        ? schedule.getStartTime().toString()
                        : null);
                item.put("status", schedule.getStatus() != null ? schedule.getStatus().name() : null);
                item.put("sessionSequence", schedule.getSessionSequence());
                result.computeIfAbsent(schedule.getMappingId(), key -> new ArrayList<>()).add(item);
            }
            // 표시 상한·「외 N건」은 FE(CardBillingProgress)에서 처리
            return result;
        } catch (Exception e) {
            log.warn("getConsultationSchedulesByMappingId 실패: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    @Override
    public Map<Long, List<Map<String, Object>>> getConsultationSchedulesByClientId(
            String tenantId, Collection<Long> clientIds) {
        if (tenantId == null || tenantId.isEmpty()
                || clientIds == null || clientIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            List<Long> distinctIds = clientIds.stream()
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (distinctIds.isEmpty()) {
                return Collections.emptyMap();
            }
            List<ScheduleStatus> occupying =
                    ScheduleStatus.occupyingStatusesForConsultationScheduleHistory();
            List<Schedule> schedules = scheduleRepository.findOccupyingSchedulesByClientIds(
                    tenantId, distinctIds, occupying);
            Map<Long, List<Map<String, Object>>> result = new HashMap<>();
            if (schedules == null || schedules.isEmpty()) {
                return result;
            }
            for (Schedule schedule : schedules) {
                if (schedule == null || schedule.getClientId() == null) {
                    continue;
                }
                Map<String, Object> item = new HashMap<>();
                item.put("id", schedule.getId());
                item.put("mappingId", schedule.getMappingId());
                item.put("clientId", schedule.getClientId());
                item.put("date", schedule.getDate() != null ? schedule.getDate().toString() : null);
                item.put("startTime", schedule.getStartTime() != null
                        ? schedule.getStartTime().toString()
                        : null);
                item.put("status", schedule.getStatus() != null ? schedule.getStatus().name() : null);
                item.put("sessionSequence", schedule.getSessionSequence());
                result.computeIfAbsent(schedule.getClientId(), key -> new ArrayList<>())
                        .add(item);
            }
            return result;
        } catch (Exception e) {
            log.warn("getConsultationSchedulesByClientId 실패: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    @Override
    public Map<Long, Long> getCompletedConsultationCountByClientId(
            String tenantId, Collection<Long> clientIds) {
        if (tenantId == null || tenantId.isEmpty()
                || clientIds == null || clientIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            List<Long> distinctIds = clientIds.stream()
                    .filter(java.util.Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (distinctIds.isEmpty()) {
                return Collections.emptyMap();
            }
            List<Object[]> rows = scheduleRepository.countCompletedSchedulesByClientIds(
                    tenantId, distinctIds, ScheduleStatus.COMPLETED);
            Map<Long, Long> result = new HashMap<>();
            if (rows == null || rows.isEmpty()) {
                return result;
            }
            for (Object[] row : rows) {
                if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
                    continue;
                }
                Long clientId = ((Number) row[0]).longValue();
                Long count = ((Number) row[1]).longValue();
                result.put(clientId, count);
            }
            return result;
        } catch (Exception e) {
            log.warn("getCompletedConsultationCountByClientId 실패: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<Long, Map<String, Object>> getInitialConsultationPaymentByClientId(
            String tenantId,
            Map<Long, Long> mappingIdToClientId,
            Collection<Long> institutionLinkClientIds) {
        if (tenantId == null || tenantId.isEmpty()
                || mappingIdToClientId == null || mappingIdToClientId.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            List<Long> mappingIds = mappingIdToClientId.keySet().stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (mappingIds.isEmpty()) {
                return Collections.emptyMap();
            }
            Set<Long> ilClientIds = institutionLinkClientIds == null
                    ? Collections.emptySet()
                    : institutionLinkClientIds.stream()
                            .filter(Objects::nonNull)
                            .collect(Collectors.toSet());

            List<String> relatedTypes = new ArrayList<>(2);
            relatedTypes.add(FinancialTransactionConstants.RELATED_ENTITY_INSTITUTION_LINK_PREPAID);
            if (!ilClientIds.isEmpty()) {
                relatedTypes.add(
                        FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING);
            }

            List<FinancialTransaction> transactions =
                    financialTransactionRepository
                            .findByTenantIdAndTransactionTypeAndRelatedEntityTypeInAndRelatedEntityIdInAndIsDeletedFalse(
                                    tenantId,
                                    FinancialTransaction.TransactionType.INCOME,
                                    relatedTypes,
                                    mappingIds);
            if (transactions == null || transactions.isEmpty()) {
                return Collections.emptyMap();
            }

            Map<Long, FinancialTransaction> bestByClientId = new HashMap<>();
            for (FinancialTransaction tx : transactions) {
                if (tx == null || tx.getRelatedEntityId() == null || tx.getAmount() == null) {
                    continue;
                }
                if (tx.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                Long clientId = mappingIdToClientId.get(tx.getRelatedEntityId());
                if (clientId == null) {
                    continue;
                }
                String relatedType = tx.getRelatedEntityType();
                boolean isPrepaid = FinancialTransactionConstants.RELATED_ENTITY_INSTITUTION_LINK_PREPAID
                        .equals(relatedType);
                boolean isMappingIncome = FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING
                        .equals(relatedType);
                if (!isPrepaid && !(isMappingIncome && ilClientIds.contains(clientId))) {
                    continue;
                }
                FinancialTransaction existing = bestByClientId.get(clientId);
                if (existing == null || isPreferredInitialConsultationPayment(tx, existing)) {
                    bestByClientId.put(clientId, tx);
                }
            }

            Map<Long, Map<String, Object>> result = new HashMap<>();
            for (Map.Entry<Long, FinancialTransaction> entry : bestByClientId.entrySet()) {
                FinancialTransaction tx = entry.getValue();
                Map<String, Object> item = new HashMap<>();
                item.put("financialTransactionId", tx.getId());
                item.put("amount", tx.getAmount() != null ? tx.getAmount().longValue() : null);
                item.put("transactionDate",
                        tx.getTransactionDate() != null ? tx.getTransactionDate().toString() : null);
                item.put("status", tx.getStatus() != null ? tx.getStatus().name() : null);
                item.put("relatedMappingId", tx.getRelatedEntityId());
                item.put("relatedEntityType", tx.getRelatedEntityType());
                result.put(entry.getKey(), item);
            }
            return result;
        } catch (Exception e) {
            log.warn("getInitialConsultationPaymentByClientId 실패: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<Long, Long> getInstitutionLinkMonthlyAmountByClientId(
            String tenantId, Collection<Long> clientIds) {
        if (tenantId == null || tenantId.isEmpty()
                || clientIds == null || clientIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            List<Long> distinctIds = clientIds.stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .collect(Collectors.toList());
            if (distinctIds.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<Long, Long> result = new HashMap<>();
            for (Long clientId : distinctIds) {
                List<InstitutionLinkContract> contracts =
                        institutionLinkContractRepository
                                .findByTenantIdAndClientIdAndIsDeletedFalse(tenantId, clientId);
                if (contracts == null || contracts.isEmpty()) {
                    continue;
                }
                InstitutionLinkContract best = null;
                for (InstitutionLinkContract contract : contracts) {
                    if (contract == null) {
                        continue;
                    }
                    if (!InstitutionLinkConstants.STATUS_ACTIVE.equalsIgnoreCase(
                            contract.getStatus())) {
                        continue;
                    }
                    Long monthlyAmount = contract.getMonthlyAmount();
                    if (monthlyAmount == null || monthlyAmount <= 0L) {
                        continue;
                    }
                    if (best == null
                            || (contract.getId() != null && best.getId() != null
                            && contract.getId() > best.getId())
                            || (best.getId() == null && contract.getId() != null)) {
                        best = contract;
                    }
                }
                if (best != null && best.getMonthlyAmount() != null) {
                    result.put(clientId, best.getMonthlyAmount());
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("getInstitutionLinkMonthlyAmountByClientId 실패: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * 초기상담 결제 FT 우선순위: 타기관선납 우선, 매핑 INCOME 차선, COMPLETED 우선, 이른 일자, 낮은 id.
     *
     * @param candidate 후보
     * @param current   현재 선택
     * @return candidate 가 더 적합하면 true
     */
    private boolean isPreferredInitialConsultationPayment(
            FinancialTransaction candidate, FinancialTransaction current) {
        int candidateTypeRank = initialConsultationPaymentTypeRank(candidate.getRelatedEntityType());
        int currentTypeRank = initialConsultationPaymentTypeRank(current.getRelatedEntityType());
        if (candidateTypeRank != currentTypeRank) {
            return candidateTypeRank < currentTypeRank;
        }
        int candidateStatusRank = initialConsultationPaymentStatusRank(candidate.getStatus());
        int currentStatusRank = initialConsultationPaymentStatusRank(current.getStatus());
        if (candidateStatusRank != currentStatusRank) {
            return candidateStatusRank < currentStatusRank;
        }
        LocalDate candidateDate = candidate.getTransactionDate();
        LocalDate currentDate = current.getTransactionDate();
        if (candidateDate != null && currentDate != null && !candidateDate.equals(currentDate)) {
            return candidateDate.isBefore(currentDate);
        }
        if (candidateDate != null && currentDate == null) {
            return true;
        }
        if (candidateDate == null && currentDate != null) {
            return false;
        }
        Long candidateId = candidate.getId();
        Long currentId = current.getId();
        if (candidateId == null) {
            return false;
        }
        if (currentId == null) {
            return true;
        }
        return candidateId < currentId;
    }

    private static int initialConsultationPaymentTypeRank(String relatedEntityType) {
        if (FinancialTransactionConstants.RELATED_ENTITY_INSTITUTION_LINK_PREPAID
                .equals(relatedEntityType)) {
            return 0;
        }
        if (FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING
                .equals(relatedEntityType)) {
            return 1;
        }
        return 9;
    }

    private static int initialConsultationPaymentStatusRank(
            FinancialTransaction.TransactionStatus status) {
        if (status == FinancialTransaction.TransactionStatus.COMPLETED) {
            return 0;
        }
        if (status == FinancialTransaction.TransactionStatus.PENDING) {
            return 1;
        }
        return 2;
    }

    @Override
    public User updateConsultant(Long id, ConsultantRegistrationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_REQUEST_BODY_MISSING);
        }

        Consultant consultant = consultantRepository.findByTenantIdAndId(getTenantId(), id)
                .orElseThrow(() -> new EntityNotFoundException(AdminServiceUserFacingMessages.ENTITY_LABEL_CONSULTANT, id));

        if (consultant.getRole() == null || !consultant.getRole().isProfessionalProvider()) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_USER_NOT_CONSULTANT);
        }

        // null/blank 시 기존 값 유지 (빈 문자열 저장으로 인한 NOT NULL 등 제약 500 방지)
        if (request.getName() != null && !request.getName().trim().isEmpty()) {
            consultant.setName(encryptionUtil.safeEncrypt(request.getName()));
        }
        if (request.getEmail() != null && !request.getEmail().trim().isEmpty()) {
            consultant.setEmail(encryptionUtil.safeEncrypt(request.getEmail()));
        }
        if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
            consultant.setPhone(encryptionUtil.safeEncrypt(request.getPhone()));
        }

        if (request.getSpecialization() != null) {
            consultant.setSpecialization(request.getSpecialization());
        }
        applyProfileImageUrlIfPresent(consultant, request.getProfileImageUrl());

        boolean consultantPasswordChange = request.getPassword() != null && !request.getPassword().trim().isEmpty();
        if (consultantPasswordChange) {
            log.info("🔧 상담사 비밀번호 변경: ID={}", id);
            consultant.setUpdatedAt(LocalDateTime.now());
            consultant.setVersion(consultant.getVersion() + 1);
        }

        // 주민번호: 입력한 경우에만 RrnValidationUtil 검증 후 나이/성별 계산·암호화 저장
        if (request.getRrnFirst6() != null && !request.getRrnFirst6().trim().isEmpty()
                && request.getRrnLast1() != null && !request.getRrnLast1().trim().isEmpty()) {
            applyRrnAndAddressToUser(consultant, request.getRrnFirst6(), request.getRrnLast1(),
                    null, null, null);
        }
        // 주소: request 값 반영 (빈 문자열이면 null로 두지 않고 요청대로 저장 가능)
        if (request.getAddress() != null) {
            consultant.setAddress(request.getAddress().trim().isEmpty() ? null : request.getAddress().trim());
        }
        if (request.getAddressDetail() != null) {
            consultant.setAddressDetail(request.getAddressDetail().trim().isEmpty() ? null : request.getAddressDetail().trim());
        }
        if (request.getPostalCode() != null) {
            consultant.setPostalCode(request.getPostalCode().trim().isEmpty() ? null : request.getPostalCode().trim());
        }

        // 자격·경력 (Consultant 전용)
        if (request.getQualifications() != null) {
            consultant.setCertification(request.getQualifications().trim().isEmpty() ? null : request.getQualifications().trim());
        }
        if (request.getWorkHistory() != null) {
            consultant.setWorkHistory(request.getWorkHistory().trim().isEmpty() ? null : request.getWorkHistory().trim());
        }
        if (request.getVehiclePlate() != null) {
            String plate = VehiclePlateText.normalizeOrNull(request.getVehiclePlate());
            consultant.setVehiclePlate(plate);
            if (plate != null) {
                log.info("🚗 상담사 수정: 차량번호 갱신 (마스킹): {}", maskVehiclePlate(plate));
            }
        }
        if (request.getGrade() != null) {
            consultant.setGrade(request.getGrade().trim().isEmpty() ? null : request.getGrade().trim());
        }

        if (request.getProfessionalTypeCode() != null && !request.getProfessionalTypeCode().trim().isEmpty()) {
            ResolvedProfessionalRegistration r = professionalProviderTypeService.resolve(
                    getTenantId(), request.getProfessionalTypeCode().trim(), consultant.getRole().name());
            consultant.setProfessionalProviderTypeCode(r.professionalProviderTypeCode());
            consultant.setRole(r.userRole());
        }

        // 상태 반영: request.getStatus()가 null/empty가 아니면 ACTIVE→true, 그 외→false
        if (request.getStatus() != null && !request.getStatus().trim().isEmpty()) {
            consultant.setIsActive("ACTIVE".equalsIgnoreCase(request.getStatus().trim()));
        }

        applyManagedUserNotificationPreferenceIfRequested(consultant, request.getNotificationChannelPreference());

        User savedConsultant = consultantRepository.save(consultant);

        if (consultantPasswordChange) {
            userService.changePassword(id, request.getPassword().trim());
            savedConsultant = userRepository.findByTenantIdAndId(getTenantId(), id)
                    .orElseThrow(() -> new EntityNotFoundException(AdminServiceUserFacingMessages.ENTITY_LABEL_CONSULTANT, id));
        }

        // 표준화 2025-12-08: 사용자 정보 업데이트 시 캐시 무효화
        if (savedConsultant.getTenantId() != null) {
            userPersonalDataCacheService.evictUserPersonalDataCache(
                savedConsultant.getTenantId(),
                savedConsultant.getId()
            );
        }

        // 상담사 목록 캐시 무효화 (프로필 사진 등 수정 후 목록에서 즉시 반영)
        consultantStatsService.evictAllConsultantStatsCache();

        return savedConsultant;
    }

    @Override
    public User updateConsultantGrade(Long id, String grade) {
        User consultant = userRepository.findByTenantIdAndId(getTenantId(), id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND));
        
        consultant.setGrade(grade);
        consultant.setLastGradeUpdate(LocalDateTime.now());
        consultant.setUpdatedAt(LocalDateTime.now());
        
        log.info("🔧 상담사 등급 업데이트: ID={}, 등급={}", id, grade);
        User saved = userRepository.save(consultant);

        if (saved.getTenantId() != null) {
            userPersonalDataCacheService.evictUserPersonalDataCache(saved.getTenantId(), saved.getId());
        }
        consultantStatsService.evictAllConsultantStatsCache();

        return saved;
    }

    /**
     * 통합 사용자 관리(내담자·상담사)에서 알림 채널 선호를 반영합니다. 값이 있으면 ADMIN만 적용 가능합니다.
     *
     * @param targetUser           수정 대상 사용자
     * @param preferenceRequested  요청 선호 코드(빈 값이면 무시)
     */
    private void applyManagedUserNotificationPreferenceIfRequested(User targetUser, String preferenceRequested) {
        if (preferenceRequested == null || preferenceRequested.isBlank()) {
            return;
        }
        User caller = SessionUtils.getCurrentUser(null);
        if (caller == null || caller.getRole() == null || !caller.getRole().isAdmin()) {
            throw new AccessDeniedException(UserProfileServiceUserFacingMessages.MSG_STAFF_CANNOT_SET_NOTIFICATION_CHANNEL);
        }
        if (!UserRole.CLIENT.equals(targetUser.getRole())
                && (targetUser.getRole() == null || !targetUser.getRole().isProfessionalProvider())) {
            return;
        }
        String normalized = notificationChannelPreferenceResolutionService.normalizeIncomingPreference(
            preferenceRequested.trim(), targetUser.getTenantId());
        targetUser.setNotificationChannelPreference(normalized);
    }

    @Override
    public Client updateClient(Long id, ClientRegistrationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_REQUEST_BODY_MISSING);
        }

        String tenantIdForClient = getTenantId();
        User clientUser = userRepository.findByTenantIdAndId(tenantIdForClient, id)
                .orElseThrow(() -> new EntityNotFoundException(AdminServiceUserFacingMessages.ENTITY_LABEL_CLIENT, id));

        if (clientUser.getRole() != UserRole.CLIENT) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_USER_NOT_CLIENT);
        }

        if (request.getName() != null && !request.getName().trim().isEmpty()) {
            clientUser.setName(encryptionUtil.safeEncrypt(request.getName()));
        }
        if (request.getEmail() != null && !request.getEmail().trim().isEmpty()) {
            clientUser.setEmail(encryptionUtil.safeEncrypt(request.getEmail()));
        }
        if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
            clientUser.setPhone(encryptionUtil.safeEncrypt(request.getPhone()));
        }
        applyProfileImageUrlIfPresent(clientUser, request.getProfileImageUrl());
        if (request.getNotes() != null) {
            clientUser.setNotes(request.getNotes().trim().isEmpty() ? null : request.getNotes().trim());
        }
        if (request.getGrade() != null) {
            String newGrade = request.getGrade().trim().isEmpty() ? null : request.getGrade().trim();
            if (!Objects.equals(clientUser.getGrade(), newGrade)) {
                clientUser.setLastGradeUpdate(LocalDateTime.now());
            }
            clientUser.setGrade(newGrade);
        }

        // 주민번호: 입력한 경우에만 검증 후 나이/성별 계산·암호화 저장
        if (request.getRrnFirst6() != null && !request.getRrnFirst6().trim().isEmpty()
                && request.getRrnLast1() != null && !request.getRrnLast1().trim().isEmpty()) {
            applyRrnAndAddressToUser(clientUser, request.getRrnFirst6(), request.getRrnLast1(),
                    null, null, null);
        }
        // 주소: User에 반영
        if (request.getAddress() != null) {
            clientUser.setAddress(request.getAddress().trim().isEmpty() ? null : request.getAddress().trim());
        }
        if (request.getAddressDetail() != null) {
            clientUser.setAddressDetail(request.getAddressDetail().trim().isEmpty() ? null : request.getAddressDetail().trim());
        }
        if (request.getPostalCode() != null) {
            clientUser.setPostalCode(request.getPostalCode().trim().isEmpty() ? null : request.getPostalCode().trim());
        }

        // 상태 반영: request.getStatus()가 null/empty가 아니면 ACTIVE→true, 그 외→false
        if (request.getStatus() != null && !request.getStatus().trim().isEmpty()) {
            clientUser.setIsActive("ACTIVE".equalsIgnoreCase(request.getStatus().trim()));
        }

        // 과거 회기수: request.pastSessionCount 가 null 이면 변경 없음 (명시적 NULL 화는 별도 정책 합의 필요)
        if (request.getPastSessionCount() != null) {
            clientUser.setPastSessionCount(request.getPastSessionCount());
        }

        applyManagedUserNotificationPreferenceIfRequested(clientUser, request.getNotificationChannelPreference());

        User savedUser = userRepository.saveAndFlush(clientUser);
        validateClientUserTenantIntegrity(savedUser, tenantIdForClient);

        // 표준화 2025-12-08: 사용자 정보 업데이트 시 캐시 무효화
        if (savedUser.getTenantId() != null) {
            userPersonalDataCacheService.evictUserPersonalDataCache(
                savedUser.getTenantId(),
                savedUser.getId()
            );
        }

        // Client upsert: 테넌트+id(삭제 포함) → 없으면 동일 PK로 clients 행 존재 여부 확인
        // clients.tenant_id 가 NULL·users와 불일치하면 첫 조회가 비어 INSERT 시도 → PK 중복·제약 위반
        Optional<Client> existingClientOpt =
                clientRepository.findByTenantIdAndIdIncludingDeleted(tenantIdForClient, id);
        if (existingClientOpt.isEmpty()) {
            existingClientOpt = clientRepository.findById(id)
                    .filter(c -> Objects.equals(c.getId(), savedUser.getId()));
        }
        Client persistedClient;
        if (existingClientOpt.isPresent()) {
            Client client = existingClientOpt.get();
            if (!Objects.equals(client.getTenantId(), savedUser.getTenantId())) {
                log.warn("clients.tenant_id 정합 복구: clientId={}, before={}, after={}",
                        id, client.getTenantId(), savedUser.getTenantId());
                client.setTenantId(savedUser.getTenantId());
            }
            if (Boolean.TRUE.equals(client.getIsDeleted())) {
                client.restore();
            }
            client.setName(savedUser.getName());
            client.setEmail(savedUser.getEmail());
            client.setPhone(savedUser.getPhone());
            client.setAddress(savedUser.getAddress());
            client.setAddressDetail(savedUser.getAddressDetail());
            client.setPostalCode(savedUser.getPostalCode());
            client.setBirthDate(savedUser.getBirthDate());
            client.setGender(savedUser.getGender());
            if (request.getVehiclePlate() != null) {
                String plate = VehiclePlateText.normalizeOrNull(request.getVehiclePlate());
                client.setVehiclePlate(plate);
                if (plate != null) {
                    log.info("🚗 내담자 수정: 차량번호 갱신 (마스킹): {}", maskVehiclePlate(plate));
                }
            }
            if (request.getEmergencyContact() != null) {
                client.setEmergencyContact(request.getEmergencyContact().trim().isEmpty()
                        ? null
                        : encryptionUtil.safeEncrypt(request.getEmergencyContact().trim()));
            }
            if (request.getEmergencyPhone() != null) {
                client.setEmergencyPhone(request.getEmergencyPhone().trim().isEmpty()
                        ? null
                        : encryptionUtil.safeEncrypt(request.getEmergencyPhone().trim()));
            }
            if (request.getConsultationPurpose() != null) {
                client.setConsultationPurpose(trimToNull(request.getConsultationPurpose()));
            }
            if (request.getConsultationHistory() != null) {
                client.setConsultationHistory(trimToNull(request.getConsultationHistory()));
            }
            applyClientEngagementFields(client, request, false);
            persistedClient = clientRepository.save(client);
        } else {
            Client client = new Client();
            client.setId(savedUser.getId());
            client.setTenantId(savedUser.getTenantId());
            client.setName(savedUser.getName());
            client.setEmail(savedUser.getEmail());
            client.setPhone(savedUser.getPhone());
            client.setBirthDate(savedUser.getBirthDate());
            client.setGender(savedUser.getGender());
            client.setAddress(savedUser.getAddress());
            client.setAddressDetail(savedUser.getAddressDetail());
            client.setPostalCode(savedUser.getPostalCode());
            String vehiclePlate = VehiclePlateText.normalizeOrNull(request.getVehiclePlate());
            client.setVehiclePlate(vehiclePlate);
            client.setEmergencyContact(encryptOptionalPiiForStorage(request.getEmergencyContact()));
            client.setEmergencyPhone(encryptOptionalPiiForStorage(request.getEmergencyPhone()));
            client.setConsultationPurpose(trimToNull(request.getConsultationPurpose()));
            client.setConsultationHistory(trimToNull(request.getConsultationHistory()));
            applyClientEngagementFields(client, request, false);
            client.setIsDeleted(false);
            client.setCreatedAt(savedUser.getCreatedAt());
            client.setUpdatedAt(savedUser.getUpdatedAt());
            client.setBranchCode(null);
            if (vehiclePlate != null) {
                log.info("🚗 내담자 수정: Client 신규 저장, 차량번호 (마스킹): {}", maskVehiclePlate(vehiclePlate));
            }
            persistedClient = clientRepository.save(client);
        }

        // 내담자 목록 캐시 무효화 (수정 후 목록/재진입 시 주소 등 즉시 반영)
        clientStatsService.evictAllClientStatsCache();

        Client response = new Client();
        response.setId(savedUser.getId());
        response.setName(savedUser.getName());
        response.setEmail(savedUser.getEmail());
        response.setPhone(savedUser.getPhone());
        response.setBirthDate(savedUser.getBirthDate());
        response.setGender(savedUser.getGender());
        response.setAddress(savedUser.getAddress());
        response.setAddressDetail(savedUser.getAddressDetail());
        response.setPostalCode(savedUser.getPostalCode());
        response.setVehiclePlate(persistedClient.getVehiclePlate());
        copyClientEngagementToClient(response, persistedClient);
        response.setIsDeleted(Boolean.FALSE.equals(savedUser.getIsActive()));
        response.setCreatedAt(savedUser.getCreatedAt());
        response.setUpdatedAt(savedUser.getUpdatedAt());

        return response;
    }

    /**
     * 입금 확인된(INCOME 이 있는) 매칭의 금액·회기 변경이면 UpdateMappingInfo 인자를 돌려준다. 입금 전이거나 금액·회기가
     * 그대로면 비어 있다. 상태값 오류는 여기서 거부해 동기화만 되고 수정은 실패하는 일을 막는다.
     *
     * @param id 매칭 ID
     * @param dto 수정 요청
     * @param updatedBy 수정자
     * @return 동기화 인자 (불필요하면 empty)
     * @throws MappingErpSyncFailedException 동기화 경로 없는 매칭(쇼핑·타기관 연계·추가 패키지)의 금액·회기 변경
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<MappingPackageErpSyncPlan> planMappingPackageErpSync(Long id,
            ConsultantClientMappingCreateRequest dto, String updatedBy) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), id)
                .orElseThrow(() -> new EntityNotFoundException(
                        AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        if (dto.getStatus() != null) {
            ConsultantClientMapping.MappingStatus.valueOf(dto.getStatus());
        }
        if (dto.getPaymentStatus() != null) {
            ConsultantClientMapping.PaymentStatus.valueOf(dto.getPaymentStatus());
        }
        boolean priceChanged = dto.getPackagePrice() != null
                && !dto.getPackagePrice().equals(mapping.getPackagePrice());
        Integer requestedTotal = editableSessions(mapping, dto.getTotalSessions());
        boolean sessionsChanged = requestedTotal != null
                && !requestedTotal.equals(mapping.getTotalSessions());
        ConsultantClientMapping.PaymentStatus paymentStatus = mapping.getPaymentStatus();
        boolean depositIncomePosted = paymentStatus == ConsultantClientMapping.PaymentStatus.APPROVED
                || paymentStatus == ConsultantClientMapping.PaymentStatus.DEP;
        if (!depositIncomePosted || (!priceChanged && !sessionsChanged)) {
            return Optional.empty();
        }
        if (isShopOrderLinkedMapping(mapping) || isInstitutionLinkPaymentTiming(mapping)
                || isAdditionalPackageMapping(mapping)) {
            throw MappingErpSyncFailedException.unsupported(id);
        }
        String name = dto.getPackageName() != null ? dto.getPackageName() : mapping.getPackageName();
        Long price = dto.getPackagePrice() != null ? dto.getPackagePrice() : mapping.getPackagePrice();
        Integer total = requestedTotal != null ? requestedTotal : mapping.getTotalSessions();
        String actor = updatedBy != null && !updatedBy.isEmpty()
                ? updatedBy
                : AdminServiceUserFacingMessages.ERP_MAPPING_PROCEDURE_ACTOR_FALLBACK;
        return Optional.of(new MappingPackageErpSyncPlan(id, name, price != null ? price.doubleValue() : 0.0,
                total != null ? total : 0, actor));
    }

    /**
     * 매칭 회기 수 변경 요청의 dry-run 불변식 검증 (엔티티 mutate/save 없음).
     *
     * <p>ERP UpdateMappingInfo 자체 COMMIT 이전에 호출해야 한다.</p>
     *
     * @param id 매칭 ID
     * @param dto 수정 요청
     * @throws IllegalArgumentException 회기 불변식·파생 규칙 위반
     */
    @Override
    @Transactional(readOnly = true)
    public void assertMappingSessionUpdate(Long id, ConsultantClientMappingCreateRequest dto) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), id)
                .orElseThrow(() -> new EntityNotFoundException(
                        AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        assertMappingSessionUpdateDryRun(id, mapping, dto);
    }

    /**
     * {@link #applyMappingUpdate} 와 동일한 회기 derive/assert 로직의 dry-run (저장 없음).
     *
     * @param mappingId 매핑 ID
     * @param mapping   현재 매핑 (변경하지 않음)
     * @param dto       수정 요청
     */
    private void assertMappingSessionUpdateDryRun(Long mappingId, ConsultantClientMapping mapping,
            ConsultantClientMappingCreateRequest dto) {
        requireSameUsageTypeOnPackageChange(mapping, dto.getPackageCode(), dto.getPackageName());
        if (mapping.isMonthlySubscription()
                || (dto.getTotalSessions() == null && dto.getRemainingSessions() == null)) {
            return;
        }
        Integer total = mapping.getTotalSessions();
        Integer used = mapping.getUsedSessions();
        Integer remaining = mapping.getRemainingSessions();
        if (dto.getTotalSessions() != null) {
            total = dto.getTotalSessions();
            remaining = MappingSessionCountInvariant.deriveRemainingFromTotalAndUsed(
                    dto.getTotalSessions(), used);
        }
        if (dto.getRemainingSessions() != null
                && (remaining == null || !dto.getRemainingSessions().equals(remaining))) {
            used = MappingSessionCountInvariant.deriveUsedFromTotalAndRemaining(
                    total, dto.getRemainingSessions());
            remaining = dto.getRemainingSessions();
        }
        MappingSessionCountInvariant.assertInvariant(mappingId, total, used, remaining);
    }

    /**
     * 매칭 수정(JPA). ERP 동기화(UpdateMappingInfo)는 호출하지 않는다 — {@code MappingUpdateService} 가
     * 트랜잭션 밖에서 먼저 실행한다. 프로시저는 자체 COMMIT 하고 같은 행·version 을 고치므로 이 트랜잭션 안에서
     * 부르면 행 잠금 대기·낙관적 잠금 충돌이 난다.
     */
    @Override
    @Transactional
    public ConsultantClientMappingResponse updateMapping(Long id, ConsultantClientMappingCreateRequest dto, String updatedBy) {
        return applyMappingUpdate(id, dto, updatedBy);
    }

    /**
     * 수정 요청의 회기 수 중 실제로 반영할 값. 월 정액은 서버가 계산한 회기 수만 쓰므로 항상 null 이다.
     *
     * @param mapping   수정할 매핑
     * @param requested 요청 회기 수
     * @return 반영할 회기 수, 반영하지 않으면 null
     */
    private static Integer editableSessions(ConsultantClientMapping mapping, Integer requested) {
        return mapping.isMonthlySubscription() ? null : requested;
    }

    /**
     * 패키지를 바꿀 때 회기권↔월 정액 전환을 막는다. 이용 기간·회기 산식이 달라 이름만 바꿀 수 없다.
     *
     * @param mapping        수정할 매핑
     * @param newPackageCode 새 패키지 코드 (null 허용)
     * @param newPackageName 새 패키지 이름 (null 이면 변경 없음)
     * @throws IllegalArgumentException 이용 방식이 다른 패키지로 바꾸는 경우
     */
    private void requireSameUsageTypeOnPackageChange(
            ConsultantClientMapping mapping, String newPackageCode, String newPackageName) {
        if (newPackageName == null || newPackageName.trim().equals(mapping.getPackageName())) {
            return;
        }
        boolean monthly = ConsultationPackageUsageTypeResolver.resolve(
                commonCodeRepository, getTenantId(), newPackageCode, newPackageName)
                == ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION;
        if (monthly != mapping.isMonthlySubscription()) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_USAGE_TYPE_CHANGE_NOT_ALLOWED);
        }
    }

    private ConsultantClientMappingResponse applyMappingUpdate(Long id, ConsultantClientMappingCreateRequest dto,
            String updatedBy) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), id)
                .orElseThrow(() -> new EntityNotFoundException(
                        AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        
        log.info("🔄 매핑 정보 수정: id={}, packageName={}, packagePrice={}, totalSessions={}, consultantId={}", 
                id, dto.getPackageName(), dto.getPackagePrice(), dto.getTotalSessions(), dto.getConsultantId());
        
        requireSameUsageTypeOnPackageChange(mapping, dto.getPackageCode(), dto.getPackageName());
        Integer requestedTotal = editableSessions(mapping, dto.getTotalSessions());
        Integer requestedRemaining = editableSessions(mapping, dto.getRemainingSessions());

        String oldPackageName = mapping.getPackageName();
        Long oldPackagePrice = mapping.getPackagePrice();
        Integer oldTotalSessions = mapping.getTotalSessions();
        Integer remBefore = mapping.getRemainingSessions();
        Integer usedBefore = mapping.getUsedSessions();
        String sessionBeforeJson = null;
        boolean totalSessionsChanging = requestedTotal != null
                && (oldTotalSessions == null || !requestedTotal.equals(oldTotalSessions));
        boolean remainingSessionsChanging = requestedRemaining != null
                && (remBefore == null || !requestedRemaining.equals(remBefore));
        boolean sessionAdjusting = totalSessionsChanging || remainingSessionsChanging;
        if (sessionAdjusting && clientEventWriteSupport != null) {
            sessionBeforeJson = clientEventWriteSupport.toMappingSessionJson(mapping);
        }

        // 동일 매핑 in-place 상담사 변경 (스케줄 bulk-move·/mappings/transfer 아님)
        applyInPlaceConsultantChangeIfRequested(mapping, dto.getConsultantId(), updatedBy);
        
        if (dto.getPackageName() != null) {
            mapping.setPackageName(dto.getPackageName());
        }
        if (dto.getPackagePrice() != null) {
            mapping.setPackagePrice(dto.getPackagePrice());
        }
        
        if (requestedTotal != null) {
            mapping.setTotalSessions(requestedTotal);
            // 모든 paymentTiming(타기관 연계 포함): used 고정 → remaining = total - used
            mapping.setRemainingSessions(MappingSessionCountInvariant.deriveRemainingFromTotalAndUsed(
                    requestedTotal, mapping.getUsedSessions()));
        }
        // remainingSessions 단독 정정(또는 total 변경 후 명시 remaining 덮어쓰기): remaining SSOT → used 동기화
        if (requestedRemaining != null
                && (mapping.getRemainingSessions() == null
                        || !requestedRemaining.equals(mapping.getRemainingSessions()))) {
            int syncedUsed = MappingSessionCountInvariant.deriveUsedFromTotalAndRemaining(
                    mapping.getTotalSessions(), requestedRemaining);
            mapping.setRemainingSessions(requestedRemaining);
            mapping.setUsedSessions(syncedUsed);
        }
        // 월 정액은 회기 수를 바꾸지 않는다. 결제 전(잔여 0)에도 다른 항목은 수정할 수 있어야 한다.
        if (!mapping.isMonthlySubscription()) {
            MappingSessionCountInvariant.assertInvariant(mapping);
        }

        String previousStatusName = mapping.getStatus() != null ? mapping.getStatus().name() : null;
        boolean statusChanging = false;
        if (dto.getStatus() != null) {
            ConsultantClientMapping.MappingStatus newStatus =
                    ConsultantClientMapping.MappingStatus.valueOf(dto.getStatus());
            statusChanging = mapping.getStatus() != newStatus;
            mapping.setStatus(newStatus);
        }
        if (dto.getPaymentStatus() != null) {
            mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.valueOf(dto.getPaymentStatus()));
        }
        
        ConsultantClientMapping savedMapping = mappingRepository.save(mapping);
        Hibernate.initialize(savedMapping.getConsultant());
        Hibernate.initialize(savedMapping.getClient());
        if (sessionAdjusting) {
            recordClientSessionAdjusted(savedMapping, sessionBeforeJson, remBefore, usedBefore);
        }
        if (statusChanging) {
            recordClientMappingStatusChanged(savedMapping, previousStatusName);
        }
        if (sessionAdjusting || statusChanging) {
            confirmDeferredMonthlyStart(savedMapping);
        }
        
        boolean packageChanged = (dto.getPackageName() != null && oldPackageName != null && !dto.getPackageName().equals(oldPackageName)) ||
                                (dto.getPackageName() != null && oldPackageName == null) ||
                                (dto.getPackagePrice() != null && oldPackagePrice != null && !dto.getPackagePrice().equals(oldPackagePrice)) ||
                                (requestedTotal != null && oldTotalSessions != null && !requestedTotal.equals(oldTotalSessions)) ||
                                (dto.getPackagePrice() != null && oldPackagePrice == null) ||
                                (requestedTotal != null && oldTotalSessions == null);
        
        try {
            if (savedMapping.getConsultant() != null && savedMapping.getClient() != null) {
                // 표준화 2025-12-06: 브랜치 코드 사용 금지 - null 전달
                realTimeStatisticsService.updateStatisticsOnMappingChange(
                    savedMapping.getConsultant().getId(), 
                    savedMapping.getClient().getId(), 
                    null // 브랜치 코드 사용 금지
                );
                
                if (packageChanged && savedMapping.getPackagePrice() != null) {
                    // 표준화 2025-12-06: 브랜치 코드 사용 금지 - null 전달
                    realTimeStatisticsService.updateFinancialStatisticsOnPayment(
                        null, // 브랜치 코드 사용 금지
                        savedMapping.getPackagePrice(), 
                        LocalDate.now()
                    );
                }
                
                log.info("✅ 매핑 수정시 실시간 통계 업데이트 완료: mappingId={}", id);
            }
        } catch (Exception e) {
            log.error("❌ 매핑 수정시 실시간 통계 업데이트 실패: mappingId={}, error={}", id, e.getMessage(), e);
        }
        
        log.info("✅ 매핑 정보 수정 완료: id={}, packageName={}, packagePrice={}, totalSessions={}", 
                savedMapping.getId(), savedMapping.getPackageName(), 
                savedMapping.getPackagePrice(), savedMapping.getTotalSessions());
        
        return ConsultantClientMappingResponse.fromEntity(savedMapping);
    }

    /**
     * 동일 매핑에서 상담사만 in-place 변경한다.
     *
     * <p>점유 스케줄({@code schedules.consultant_id})은 일괄 이전하지 않는다.
     * {@code POST /mappings/transfer}(신규 매핑 생성)와 분리된 write 경로다.</p>
     *
     * @param mapping 영속 매핑
     * @param newConsultantId 요청 상담사 ID (null이면 no-op)
     * @param updatedBy 감사 메모용 갱신자
     */
    private void applyInPlaceConsultantChangeIfRequested(
            ConsultantClientMapping mapping,
            Long newConsultantId,
            String updatedBy) {
        if (newConsultantId == null) {
            return;
        }
        Long currentConsultantId = mapping.getConsultant() != null ? mapping.getConsultant().getId() : null;
        if (newConsultantId.equals(currentConsultantId)) {
            return;
        }
        if (mapping.getStatus() != ConsultantClientMapping.MappingStatus.ACTIVE) {
            throw new IllegalStateException(
                    AdminServiceUserFacingMessages.MSG_TRANSFER_CONSULTANT_ACTIVE_MAPPING_ONLY);
        }
        String tenantId = getTenantId();
        User newConsultant = userRepository.findByTenantIdAndId(tenantId, newConsultantId)
                .orElseThrow(() -> new IllegalArgumentException(
                        AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND));
        if (newConsultant.getRole() == null || !newConsultant.getRole().isProfessionalProvider()) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_NOT_CONSULTANT_USER);
        }
        Long clientId = mapping.getClient() != null ? mapping.getClient().getId() : null;
        if (clientId == null) {
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_CLIENT_NOT_FOUND);
        }
        List<ConsultantClientMapping> candidates =
                mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                        tenantId, newConsultantId, clientId);
        boolean conflict = candidates.stream()
                .anyMatch(m -> !Objects.equals(m.getId(), mapping.getId())
                        && m.getStatus() == ConsultantClientMapping.MappingStatus.ACTIVE);
        if (conflict) {
            throw new IllegalStateException(
                    AdminServiceUserFacingMessages.MSG_MAPPING_CONSULTANT_TARGET_CONFLICT);
        }
        String oldName = mapping.getConsultant() != null ? mapping.getConsultant().getName() : "?";
        mapping.setConsultant(newConsultant);
        String actor = updatedBy != null && !updatedBy.isBlank() ? updatedBy : "System";
        String noteLine = String.format(
                "[상담사 변경] %s → %s (동일 매핑 in-place, 스케줄 비이전) by %s",
                oldName,
                newConsultant.getName(),
                actor);
        String existingNotes = mapping.getNotes();
        mapping.setNotes(existingNotes == null || existingNotes.isBlank()
                ? noteLine
                : existingNotes + "\n" + noteLine);
        log.info("매핑 상담사 in-place 변경: mappingId={}, {} → {}",
                mapping.getId(), currentConsultantId, newConsultantId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ConsultantClientMappingResponse updatePendingPaymentPackage(
            Long id,
            PendingPaymentPackageUpdateRequest request,
            String updatedBy) {
        if (request == null
                || request.getPackageName() == null || request.getPackageName().isBlank()
                || request.getPackagePrice() == null
                || request.getTotalSessions() == null) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_PENDING_PACKAGE_REQUEST_REQUIRED);
        }

        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));

        String pendingPaymentStatus = getMappingStatusCode(MappingStatusConstants.PENDING_PAYMENT);
        ConsultantClientMapping.MappingStatus currentStatus = mapping.getStatus();
        if (currentStatus == null || !pendingPaymentStatus.equals(currentStatus.name())) {
            log.warn("가계약 패키지 변경 거부 (status): mappingId={}, status={}", id, currentStatus);
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_PENDING_PACKAGE_STATUS_NOT_ALLOWED);
        }

        String pendingPaymentCode = getPaymentStatusCode(MappingStatusConstants.PENDING);
        ConsultantClientMapping.PaymentStatus currentPaymentStatus = mapping.getPaymentStatus();
        if (currentPaymentStatus == null || !pendingPaymentCode.equals(currentPaymentStatus.name())) {
            log.warn("가계약 패키지 변경 거부 (paymentStatus): mappingId={}, paymentStatus={}",
                    id, currentPaymentStatus);
            throw new IllegalStateException(
                    AdminServiceUserFacingMessages.MSG_PENDING_PACKAGE_PAYMENT_STATUS_NOT_ALLOWED);
        }

        requireSameUsageTypeOnPackageChange(mapping, null, request.getPackageName());

        Integer preservedRemaining = mapping.getRemainingSessions();
        Integer preservedUsed = mapping.getUsedSessions();

        log.info("가계약 패키지 변경: id={}, packageName={}, packagePrice={}, totalSessions={}, remaining={}, used={}, by={}",
                id,
                request.getPackageName(),
                request.getPackagePrice(),
                request.getTotalSessions(),
                preservedRemaining,
                preservedUsed,
                updatedBy);

        mapping.setPackageName(request.getPackageName().trim());
        mapping.setPackagePrice(request.getPackagePrice());
        if (!mapping.isMonthlySubscription()) {
            mapping.setTotalSessions(request.getTotalSessions());
        }
        // remaining=total-used 재계산 금지 — 가계약은 remaining/used 모두 0 유지
        mapping.setRemainingSessions(preservedRemaining);
        mapping.setUsedSessions(preservedUsed);

        ConsultantClientMapping saved = mappingRepository.save(mapping);
        // UpdateMappingInfo / createConsultationIncome / FT / schedule / ScheduleSlotGuard 호출 금지
        log.info("가계약 패키지 변경 완료: id={}, packageName={}, packagePrice={}, totalSessions={}, remaining={}, used={}",
                saved.getId(),
                saved.getPackageName(),
                saved.getPackagePrice(),
                saved.getTotalSessions(),
                saved.getRemainingSessions(),
                saved.getUsedSessions());
        return ConsultantClientMappingResponse.fromEntity(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteConsultant(
            Long id, Long adminUserId, String adminRoleCode, String reason) {
        log.info("🗑️ 상담사 강제 종료 처리 시작 (Q5 7일 보존 윈도우): ID={}, adminUserId={}, reason={}",
                id, adminUserId, reason);

        String tenantId = getTenantId();
        User consultant = userRepository.findByTenantIdAndId(tenantId, id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND));

        if (consultant.getRole() == null || !consultant.getRole().isProfessionalProvider()) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_CANNOT_DELETE_NON_CONSULTANT);
        }

        // 활성 매핑 가드 — 이관이 필요한 경우 deleteConsultantWithTransfer 를 사용
        List<ConsultantClientMapping> activeMappings = mappingRepository
                .findByConsultantIdAndStatusNot(tenantId, id, ConsultantClientMapping.MappingStatus.TERMINATED);

        if (!activeMappings.isEmpty()) {
            log.warn("⚠️ 상담사에게 {} 개의 활성 매칭이 있습니다. 다른 상담사로 이전이 필요합니다.", activeMappings.size());
            Map<String, Object> consultantActiveMappingDetails = new LinkedHashMap<>();
            consultantActiveMappingDetails.put("activeMappingCount", activeMappings.size());
            throw new AdminDeleteBlockedException(
                    AdminServiceUserFacingMessages.DELETE_BLOCKED_CODE_CONSULTANT_ACTIVE_MAPPINGS,
                    String.format(
                            AdminServiceUserFacingMessages.MSG_CONSULTANT_ACTIVE_MAPPINGS_TRANSFER_FMT,
                            activeMappings.size()),
                    consultantActiveMappingDetails);
        }

        List<Schedule> futureSchedules = scheduleRepository.findByTenantIdAndConsultantIdAndDateGreaterThanEqual(tenantId, id, LocalDate.now());

        if (!futureSchedules.isEmpty()) {
            log.warn("⚠️ 상담사에게 {} 개의 예정된 스케줄이 있습니다. 다른 상담사로 이전이 필요합니다.", futureSchedules.size());
            Map<String, Object> consultantFutureScheduleDetails = new LinkedHashMap<>();
            consultantFutureScheduleDetails.put("futureScheduleCount", futureSchedules.size());
            throw new AdminDeleteBlockedException(
                    AdminServiceUserFacingMessages.DELETE_BLOCKED_CODE_CONSULTANT_FUTURE_SCHEDULES,
                    String.format(
                            AdminServiceUserFacingMessages.MSG_CONSULTANT_FUTURE_SCHEDULES_TRANSFER_FMT,
                            futureSchedules.size()),
                    consultantFutureScheduleDetails);
        }

        // Phase 2-β redirect — 직접 setIsActive(false) 대신 lifecycle 단일 진입점 호출.
        // UserLifecycleService 가 (a) 전이 그래프 가드, (b) deleted_at + deleted_by_admin_id stamp,
        // (c) audit_logs (ADMIN_FORCED_DELETE) 기록을 단일 트랜잭션으로 수행한다.
        Actor actor = resolveAdminActor(adminUserId, adminRoleCode);
        String resolvedReason = resolveAdminReason(reason, "ADMIN_FORCED_DELETE_CONSULTANT");
        userLifecycleService.transitionTo(id, LifecycleState.DELETED_BY_ADMIN, actor, resolvedReason);

        log.info("✅ 상담사 강제 종료 완료 (DELETED_BY_ADMIN, 7일 윈도우 진입): ID={}",
                id);
    }

    @Override
    @Deprecated
    @Transactional(rollbackFor = Exception.class)
    public void deleteConsultant(Long id) {
        // 레거시 호환 — SessionUtils 에서 현재 어드민 정보 추출 후 새 시그니처로 위임.
        // 신규 호출은 모두 deleteConsultant(id, adminUserId, adminRoleCode, reason) 사용.
        Long currentAdminId = SessionUtils.getCurrentUserId();
        deleteConsultant(id, currentAdminId, UserRole.ADMIN.name(),
                "ADMIN_FORCED_DELETE_CONSULTANT_LEGACY");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteConsultantWithTransfer(Long consultantId, Long transferToConsultantId, String reason) {
        log.info("🔄 상담사 삭제 및 이전 처리 시작: 삭제 상담사 ID={}, 이전 대상 상담사 ID={}", 
                consultantId, transferToConsultantId);
        String tenantId = getTenantId();
        
        User consultantToDelete = userRepository.findByTenantIdAndId(tenantId, consultantId)
                .orElseThrow(() -> new RuntimeException(
                        AdminServiceUserFacingMessages.MSG_CONSULTANT_TO_DELETE_NOT_FOUND));
        
        User transferToConsultant = userRepository.findByTenantIdAndId(tenantId, transferToConsultantId)
                .orElseThrow(() -> new RuntimeException(
                        AdminServiceUserFacingMessages.MSG_TRANSFER_TARGET_CONSULTANT_NOT_FOUND));
        
        if (consultantToDelete.getRole() == null || !consultantToDelete.getRole().isProfessionalProvider()) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_DELETE_TARGET_NOT_CONSULTANT);
        }
        
        if (transferToConsultant.getRole() == null || !transferToConsultant.getRole().isProfessionalProvider()) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_TRANSFER_TARGET_NOT_CONSULTANT);
        }
        
        if (!transferToConsultant.getIsActive()) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_TRANSFER_TARGET_CONSULTANT_INACTIVE);
        }
        
        String terminatedStatus = getMappingStatusCode("TERMINATED");
        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> mapping.getConsultant().getId().equals(consultantId))
                .filter(mapping -> !mapping.getStatus().name().equals(terminatedStatus))
                .collect(Collectors.toList());
        
        for (ConsultantClientMapping mapping : activeMappings) {
            String transferReason = String.format("상담사 삭제로 인한 이전: %s -> %s. 사유: %s", 
                    consultantToDelete.getName(), transferToConsultant.getName(), reason);
            
            List<ConsultantClientMapping> existingTransferMappings = 
                mappingRepository.findByTenantIdAndConsultantAndClient(tenantId, transferToConsultant, mapping.getClient());
            
            String activeStatus = getMappingStatusCode("ACTIVE");
            Optional<ConsultantClientMapping> existingActiveMapping = existingTransferMappings.stream()
                .filter(m -> m.getStatus().name().equals(activeStatus))
                .filter(m -> !m.isMonthlySubscription() && !mapping.isMonthlySubscription())
                .findFirst();
            
            if (existingActiveMapping.isPresent()) {
                ConsultantClientMapping existing = existingActiveMapping.get();
                log.info("🔍 이전 대상 상담사와 내담자 간 기존 활성 매칭 발견, 회기수 합산");
                
                int totalSessions = existing.getTotalSessions() + mapping.getTotalSessions();
                int remainingSessions = existing.getRemainingSessions() + mapping.getRemainingSessions();
                int usedSessions = existing.getUsedSessions() + mapping.getUsedSessions();
                
                existing.setTotalSessions(totalSessions);
                existing.setRemainingSessions(remainingSessions);
                existing.setUsedSessions(usedSessions);
                
                if (mapping.getPackagePrice() != null && 
                    (existing.getPackagePrice() == null || mapping.getPackagePrice() > existing.getPackagePrice())) {
                    existing.setPackagePrice(mapping.getPackagePrice());
                    existing.setPackageName(mapping.getPackageName());
                }
                
                if (mapping.getPaymentAmount() != null && 
                    (existing.getPaymentAmount() == null || mapping.getPaymentAmount() > existing.getPaymentAmount())) {
                    existing.setPaymentAmount(mapping.getPaymentAmount());
                    existing.setPaymentDate(mapping.getPaymentDate());
                    existing.setPaymentMethod(mapping.getPaymentMethod());
                    existing.setPaymentReference(mapping.getPaymentReference());
                }
                
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                if (mapping.getPaymentStatus() == ConsultantClientMapping.PaymentStatus.APPROVED) {
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    existing.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED);
                }
                
                existing.setNotes((existing.getNotes() != null ? existing.getNotes() + "\n" : "") + 
                    "상담사 이전으로 회기수 합산: " + transferReason);
                existing.setUpdatedAt(LocalDateTime.now());
                
                mappingRepository.save(existing);
                
                log.info("✅ 기존 매칭에 회기수 합산 완료: 총 회기수={}, 남은 회기수={}", totalSessions, remainingSessions);
            } else {
                log.info("🆕 새로운 매칭 생성");
                
                ConsultantClientMapping newMapping = new ConsultantClientMapping();
                newMapping.setConsultant(transferToConsultant);
                newMapping.setClient(mapping.getClient());
                newMapping.setBranchCode(null); // 표준화 2025-12-06: 브랜치 코드 사용 금지
                newMapping.setStartDate(mapping.getStartDate()); // 기존 시작일 유지
                newMapping.setTotalSessions(mapping.getTotalSessions());
                newMapping.setRemainingSessions(mapping.getRemainingSessions());
                newMapping.setUsedSessions(mapping.getUsedSessions());
                newMapping.setExpiredSessions(mapping.getExpiredSessions());
                newMapping.copyUsagePeriodFrom(mapping);
                newMapping.setTransferredFromMappingId(mapping.getId());
                if (mapping.isMonthlySubscription()) {
                    // 월 정액 사용 회기는 일정이 남은 이전 매핑에서 센다. 옮겨 적으면 환불 때 두 번 빠지고,
                    // 매핑별 일정으로 맞추는 회기 동기화가 사용분을 되돌린다.
                    newMapping.setTotalSessions(MappingSessionCountInvariant.nullToZero(mapping.getTotalSessions())
                            - MappingSessionCountInvariant.nullToZero(mapping.getUsedSessions()));
                    newMapping.setUsedSessions(0);
                }
                newMapping.setPackageName(mapping.getPackageName());
                newMapping.setPackagePrice(mapping.getPackagePrice());
                newMapping.setPaymentAmount(mapping.getPaymentAmount());
                newMapping.setPaymentDate(mapping.getPaymentDate()); // 결제일도 유지
                newMapping.setPaymentMethod(mapping.getPaymentMethod());
                newMapping.setPaymentReference(mapping.getPaymentReference()); // 결제 참조번호도 유지
                newMapping.setStatus(mapping.getStatus());
                newMapping.setPaymentStatus(mapping.getPaymentStatus());
                newMapping.setNotes("상담사 이전: " + transferReason);
                newMapping.setAssignedAt(LocalDateTime.now());
                newMapping.setAssignedBy("SYSTEM_AUTO_TRANSFER"); // 배정자 정보도 추가

                requireNoMonthlyOverlapForTransfer(tenantId, transferToConsultant, mapping.getClient(), mapping);

                mappingRepository.save(newMapping);
                
                log.info("✅ 새로운 매칭 생성 완료: 회기수={}", mapping.getTotalSessions());
            }
            
            mapping.transferToNewConsultant(transferReason, "SYSTEM_AUTO_TRANSFER");
            mappingRepository.save(mapping);
            
            log.info("📋 매칭 이전 완료: 내담자 ID {} -> 새 상담사 ID {}", 
                    mapping.getClient().getId(), transferToConsultant.getId());
        }
        
        List<Schedule> futureSchedules = scheduleRepository.findByTenantIdAndConsultantIdAndDateGreaterThanEqual(tenantId, consultantId, LocalDate.now());
        Map<Long, ConsultantClientMapping> transferredMappings = activeMappings.stream()
                .collect(Collectors.toMap(ConsultantClientMapping::getId, mapping -> mapping));
        
        for (Schedule schedule : futureSchedules) {
            if (schedule.getStatus() != null && schedule.getStatus().occupiesForConsultationScheduleHistory()) {
                MonthlySubscriptionBookingGuard.requireWithinPeriod(
                        transferredMappings.get(schedule.getMappingId()), schedule.getDate());
            }
            schedule.setConsultantId(transferToConsultantId);
            schedule.setDescription((schedule.getDescription() != null ? schedule.getDescription() + "\n" : "") + 
                    "[상담사 이전] " + consultantToDelete.getName() + " -> " + transferToConsultant.getName());
            scheduleRepository.save(schedule);
            
            log.info("📅 스케줄 이전 완료: 스케줄 ID {} -> 새 상담사 ID {}", 
                    schedule.getId(), transferToConsultant.getId());
        }
        
        consultantToDelete.setIsActive(false);
        userRepository.save(consultantToDelete);
        
        log.info("✅ 상담사 삭제 및 이전 완료: 이전된 매칭 수={}, 이전된 스케줄 수={}", 
                activeMappings.size(), futureSchedules.size());
    }

    @Override
    public Map<String, Object> checkConsultantDeletionStatus(Long consultantId) {
        log.info("🔍 상담사 삭제 가능 여부 확인: ID={}", consultantId);
        String tenantId = getTenantId();
        
        User consultant = userRepository.findByTenantIdAndId(tenantId, consultantId)
                .orElseThrow(() -> new EntityNotFoundException(
                        AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND));

        if (consultant.getRole() == null || !consultant.getRole().isProfessionalProvider()) {
            throw new EntityNotFoundException(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND);
        }

        String terminatedStatus = getMappingStatusCode("TERMINATED");
        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantId(tenantId).stream()
            .filter(mapping -> mapping.getConsultant().getId().equals(consultantId))
                .filter(mapping -> !mapping.getStatus().name().equals(terminatedStatus))
                .collect(Collectors.toList());

        String bookedStatus = getScheduleStatusCode("BOOKED");
        String confirmedStatus = getScheduleStatusCode("CONFIRMED");
        List<Schedule> futureSchedules = scheduleRepository.findByTenantIdAndConsultantIdAndDateGreaterThanEqual(tenantId, consultantId, LocalDate.now())
                .stream()
                .filter(schedule -> schedule.getStatus().name().equals(bookedStatus) ||
                                  schedule.getStatus().name().equals(confirmedStatus))
                .collect(Collectors.toList());

        Map<String, Object> result = new HashMap<>();
        result.put("consultantId", consultantId);
        result.put("consultantName", consultant.getName());
        result.put("canDeleteDirectly", activeMappings.isEmpty() && futureSchedules.isEmpty());
        result.put("requiresTransfer", !activeMappings.isEmpty() || !futureSchedules.isEmpty());
        
        Map<String, Object> details = new HashMap<>();
        details.put("activeMappingCount", activeMappings.size());
        details.put("futureScheduleCount", futureSchedules.size());
        
        long todayScheduleCount = futureSchedules.stream()
                .filter(schedule -> schedule.getDate().equals(LocalDate.now()))
                .count();
        details.put("todayScheduleCount", (int) todayScheduleCount);
        
        List<Map<String, Object>> mappedClients = activeMappings.stream()
                .map(mapping -> {
                    Map<String, Object> clientInfo = new HashMap<>();
                    clientInfo.put("clientId", mapping.getClient().getId());
                    clientInfo.put("clientName", mapping.getClient().getName());
                    clientInfo.put("remainingSessions", mapping.getRemainingSessions());
                    clientInfo.put("totalSessions", mapping.getTotalSessions());
                    return clientInfo;
                })
                .collect(Collectors.toList());
        details.put("mappedClients", mappedClients);
        
        List<Map<String, Object>> upcomingSchedules = futureSchedules.stream()
                .limit(5)
                .map(schedule -> {
                    Map<String, Object> scheduleInfo = new HashMap<>();
                    scheduleInfo.put("scheduleId", schedule.getId());
                    scheduleInfo.put("date", schedule.getDate());
                    scheduleInfo.put("startTime", schedule.getStartTime());
                    scheduleInfo.put("endTime", schedule.getEndTime());
                    scheduleInfo.put("title", schedule.getTitle());
                    scheduleInfo.put("status", schedule.getStatus());
                    return scheduleInfo;
                })
                .collect(Collectors.toList());
        details.put("upcomingSchedules", upcomingSchedules);
        
        result.put("details", details);
        
        StringBuilder message = new StringBuilder();
        if (activeMappings.isEmpty() && futureSchedules.isEmpty()) {
            message.append(AdminServiceUserFacingMessages.MSG_CONSULTANT_CAN_DELETE_SAFELY);
        } else {
            message.append(AdminServiceUserFacingMessages.MSG_CONSULTANT_DELETE_NEED_TRANSFER_INTRO);
            if (!activeMappings.isEmpty()) {
                message.append(String.format(AdminServiceUserFacingMessages.MSG_BULLET_CONSULTANT_ACTIVE_MAPPINGS_FMT,
                        activeMappings.size()));
            }
            if (todayScheduleCount > 0) {
                message.append(String.format(AdminServiceUserFacingMessages.MSG_BULLET_CONSULTANT_TODAY_SCHEDULE_FMT,
                        todayScheduleCount));
            }
            if (!futureSchedules.isEmpty()) {
                long futureOnlyCount = futureSchedules.size() - todayScheduleCount;
                if (futureOnlyCount > 0) {
                    message.append(String.format(AdminServiceUserFacingMessages.MSG_BULLET_CONSULTANT_FUTURE_SCHEDULE_FMT,
                            futureOnlyCount));
                }
            }
        }
        result.put("message", message.toString());
        
        log.info("✅ 상담사 삭제 가능 여부 확인 완료: ID={}, 직접삭제가능={}, 이전필요={}", 
                consultantId, result.get("canDeleteDirectly"), result.get("requiresTransfer"));
        
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteClient(
            Long id, Long adminUserId, String adminRoleCode, String reason) {
        log.info("🗑️ 내담자 강제 종료 처리 시작 (Q5 7일 보존 윈도우): ID={}, adminUserId={}, reason={}",
                id, adminUserId, reason);
        String tenantId = getTenantId();

        User client = userRepository.findByTenantIdAndId(tenantId, id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_CLIENT_NOT_FOUND));

        if (client.getRole() != UserRole.CLIENT) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_CANNOT_DELETE_NON_CLIENT);
        }
        
        String terminatedStatus = getMappingStatusCode("TERMINATED");
        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantId(tenantId).stream()
            .filter(mapping -> mapping.getClient().getId().equals(id))
                .filter(mapping -> !mapping.getStatus().name().equals(terminatedStatus))
                .collect(Collectors.toList());
        
        List<ConsultantClientMapping> mappingsWithRemainingSessions = activeMappings.stream()
                .filter(mapping -> mapping.getRemainingSessions() > 0)
                .collect(Collectors.toList());
        
        if (!mappingsWithRemainingSessions.isEmpty()) {
            int totalRemainingSessions = mappingsWithRemainingSessions.stream()
                    .mapToInt(ConsultantClientMapping::getRemainingSessions)
                    .sum();

            log.warn("⚠️ 내담자에게 {} 개의 활성 매칭에서 총 {} 회기가 남아있습니다.",
                    mappingsWithRemainingSessions.size(), totalRemainingSessions);

            Map<String, Object> remainingSessionsDetails = new LinkedHashMap<>();
            remainingSessionsDetails.put("activeMappingCount", mappingsWithRemainingSessions.size());
            remainingSessionsDetails.put("remainingSessions", totalRemainingSessions);
            throw new AdminDeleteBlockedException(
                    AdminServiceUserFacingMessages.DELETE_BLOCKED_CODE_REMAINING_SESSIONS,
                    String.format(
                            AdminServiceUserFacingMessages.MSG_CLIENT_ACTIVE_MAPPINGS_REMAINING_SESSIONS_FMT,
                            mappingsWithRemainingSessions.size(), totalRemainingSessions),
                    remainingSessionsDetails);
        }
        
        String pendingPaymentStatus = getPaymentStatusCode("PENDING");
        List<ConsultantClientMapping> pendingPaymentMappings = activeMappings.stream()
                .filter(mapping -> mapping.getPaymentStatus().name().equals(pendingPaymentStatus))
                .collect(Collectors.toList());
        
        if (!pendingPaymentMappings.isEmpty()) {
            log.warn("⚠️ 내담자에게 {} 개의 결제 대기 중인 매칭이 있습니다.", pendingPaymentMappings.size());
            Map<String, Object> pendingPaymentDetails = new LinkedHashMap<>();
            pendingPaymentDetails.put("pendingMappingCount", pendingPaymentMappings.size());
            throw new AdminDeleteBlockedException(
                    AdminServiceUserFacingMessages.DELETE_BLOCKED_CODE_PENDING_PAYMENT_MAPPING,
                    String.format(
                            AdminServiceUserFacingMessages.MSG_CLIENT_PENDING_PAYMENT_MAPPINGS_FMT,
                            pendingPaymentMappings.size()),
                    pendingPaymentDetails);
        }
        
        List<Schedule> futureSchedules = scheduleRepository.findByTenantIdAndClientIdAndDateGreaterThanEqual(tenantId, id, LocalDate.now());
        
        String bookedStatus = getScheduleStatusCode("BOOKED");
        String confirmedStatus = getScheduleStatusCode("CONFIRMED");
        List<Schedule> activeSchedules = futureSchedules.stream()
                .filter(schedule -> schedule.getStatus().name().equals(bookedStatus) || 
                                  schedule.getStatus().name().equals(confirmedStatus))
                .collect(Collectors.toList());
        
        if (!activeSchedules.isEmpty()) {
            log.warn("⚠️ 내담자에게 {} 개의 예정된 스케줄이 있습니다.", activeSchedules.size());

            for (Schedule schedule : activeSchedules) {
                User consultant = schedule.getConsultantId() != null
                    ? userRepository.findByTenantIdAndId(tenantId, schedule.getConsultantId()).orElse(null)
                    : null;
                log.warn("📅 예정 스케줄: ID={}, 날짜={}, 시간={}-{} (활성:{})",
                    schedule.getId(), schedule.getDate(), schedule.getStartTime(), schedule.getEndTime(),
                    consultant != null ? consultant.getIsActive() : "알 수 없음");
            }

            Map<String, Object> futureScheduleDetails = new LinkedHashMap<>();
            futureScheduleDetails.put("futureScheduleCount", activeSchedules.size());
            throw new AdminDeleteBlockedException(
                    AdminServiceUserFacingMessages.DELETE_BLOCKED_CODE_FUTURE_SCHEDULES,
                    String.format(
                            AdminServiceUserFacingMessages.MSG_CLIENT_FUTURE_SCHEDULES_FMT,
                            activeSchedules.size()),
                    futureScheduleDetails);
        }
        
        List<Schedule> allFutureSchedules = scheduleRepository.findByTenantIdAndClientIdAndDateGreaterThanEqual(tenantId, id, LocalDate.now());
        int cancelledScheduleCount = 0;
        
        for (Schedule schedule : allFutureSchedules) {
            if (schedule.getStatus().name().equals(bookedStatus) || schedule.getStatus().name().equals(confirmedStatus)) {
                User consultant = schedule.getConsultantId() != null
                    ? userRepository.findByTenantIdAndId(tenantId, schedule.getConsultantId()).orElse(null)
                    : null;
                
                log.info("📅 내담자 삭제로 인한 스케줄 취소: ID={}, 날짜={} (활성:{})", 
                    schedule.getId(), schedule.getDate(), 
                    consultant != null ? consultant.getIsActive() : "알 수 없음");
                
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                schedule.setStatus(ScheduleStatus.CANCELLED);
                schedule.setNotes(schedule.getNotes() != null ? 
                    schedule.getNotes() + "\n[내담자 삭제로 인한 자동 취소]" :
                    "[내담자 삭제로 인한 자동 취소]");
                schedule.setUpdatedAt(LocalDateTime.now());
                scheduleRepository.save(schedule);
                cancelledScheduleCount++;
            }
        }
        
        log.info("📅 내담자 삭제로 인한 스케줄 자동 취소: {}개", cancelledScheduleCount);

        transitionClientToDeletedByAdmin(id, client, adminUserId, adminRoleCode, reason);

        clientStatsService.evictTenantClientsWithStatsListCache(tenantId);
        clientStatsService.evictClientStatsCache(tenantId, id);

        log.info("✅ 내담자 강제 종료 완료 (DELETED_BY_ADMIN, 7일 윈도우 진입): ID={}, 취소된 스케줄={}개",
                id, cancelledScheduleCount);
    }

    @Override
    @Deprecated
    @Transactional(rollbackFor = Exception.class)
    public void deleteClient(Long id) {
        // 레거시 호환 — SessionUtils 에서 현재 어드민 정보 추출 후 새 시그니처로 위임.
        // 신규 호출은 모두 deleteClient(id, adminUserId, adminRoleCode, reason) 사용.
        Long currentAdminId = SessionUtils.getCurrentUserId();
        deleteClient(id, currentAdminId, UserRole.ADMIN.name(),
                "ADMIN_FORCED_DELETE_CLIENT_LEGACY");
    }

    /**
     * 스태프(STAFF) / 관리자(ADMIN) 강제 종료 — Phase 2-β redirect.
     *
     * <p>가드:
     * <ol>
     *   <li>대상 user 존재 + 동일 테넌트.</li>
     *   <li>대상 role 이 STAFF 또는 ADMIN.</li>
     *   <li>자기 자신(adminUserId == id) 삭제 차단.</li>
     *   <li>대상이 ADMIN 이면 테넌트의 활성(isActive=true, isDeleted=false) ADMIN 수가 1 이하인 경우 차단
     *       (마지막 ADMIN 삭제 방지).</li>
     * </ol>
     * 가드 통과 후 UserLifecycleService.transitionTo(DELETED_BY_ADMIN) 단일 진입점으로 위임.</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteStaff(Long id, Long adminUserId, String adminRoleCode, String reason) {
        log.info("🗑️ 스태프 강제 종료 처리 시작 (Q5 7일 보존 윈도우): ID={}, adminUserId={}, reason={}",
                id, adminUserId, reason);

        if (adminUserId != null && adminUserId.equals(id)) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_CANNOT_DELETE_SELF);
        }

        String tenantId = getTenantId();
        User staff = userRepository.findByTenantIdAndId(tenantId, id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_STAFF_NOT_FOUND));

        UserRole targetRole = staff.getRole();
        if (targetRole != UserRole.STAFF && targetRole != UserRole.ADMIN) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_CANNOT_DELETE_NON_STAFF);
        }

        // 마지막 활성 ADMIN 가드: 대상이 ADMIN 인 경우 테넌트 내 활성 ADMIN 1명 이상 잔존 보장.
        if (targetRole == UserRole.ADMIN) {
            long activeAdmins = userRepository.countByRoleAndIsActiveTrueAndIsDeletedFalse(
                    tenantId, UserRole.ADMIN);
            if (activeAdmins <= 1) {
                throw new IllegalStateException(
                        AdminServiceUserFacingMessages.MSG_CANNOT_DELETE_LAST_ADMIN);
            }
        }

        // Phase 2-β redirect — UserLifecycleService 단일 진입점.
        // (a) 전이 그래프 가드, (b) deleted_at + deleted_by_admin_id stamp,
        // (c) audit_logs (ADMIN_FORCED_DELETE) 기록을 단일 트랜잭션으로 수행.
        Actor actor = resolveAdminActor(adminUserId, adminRoleCode);
        String resolvedReason = resolveAdminReason(reason, "ADMIN_FORCED_DELETE_STAFF");
        userLifecycleService.transitionTo(id, LifecycleState.DELETED_BY_ADMIN, actor, resolvedReason);

        log.info("✅ 스태프 강제 종료 완료 (DELETED_BY_ADMIN, 7일 윈도우 진입): ID={}, role={}",
                id, targetRole);
    }

    /**
     * 내담자 어드민 강제 종료 lifecycle 전이 — §3.6 그래프 준수 (ACTIVE → DELETED_BY_ADMIN).
     *
     * <p>{@code is_active=false} 마이그레이션(SUSPENDED) 등 비-ACTIVE 상태는 ACTIVE 브릿지 후
     * DELETED_BY_ADMIN 전이. 이미 DELETED_BY_ADMIN 이면 409, ACTIVE 복귀 불가 상태면 차단.</p>
     */
    private void transitionClientToDeletedByAdmin(
            Long id, User client, Long adminUserId, String adminRoleCode, String reason) {
        Actor actor = resolveAdminActor(adminUserId, adminRoleCode);
        String resolvedReason = resolveAdminReason(reason, "ADMIN_FORCED_DELETE_CLIENT");

        LifecycleState current = client.getLifecycleState() != null
                ? client.getLifecycleState() : LifecycleState.ACTIVE;

        if (current == LifecycleState.DELETED_BY_ADMIN) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("lifecycleState", current.getCode());
            throw new AdminDeleteBlockedException(
                    AdminServiceUserFacingMessages.DELETE_BLOCKED_CODE_ALREADY_DELETED_BY_ADMIN,
                    AdminServiceUserFacingMessages.MSG_CLIENT_ALREADY_DELETED_BY_ADMIN,
                    details);
        }

        if (current != LifecycleState.ACTIVE) {
            if (!current.canTransitionTo(LifecycleState.ACTIVE)) {
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("lifecycleState", current.getCode());
                throw new AdminDeleteBlockedException(
                        AdminServiceUserFacingMessages.DELETE_BLOCKED_CODE_LIFECYCLE_TRANSITION_NOT_ALLOWED,
                        String.format(
                                AdminServiceUserFacingMessages.MSG_CLIENT_DELETE_LIFECYCLE_BLOCKED_FMT,
                                current.getCode()),
                        details);
            }
            userLifecycleService.transitionTo(
                    id, LifecycleState.ACTIVE, actor, "ADMIN_DELETE_CLIENT_LIFECYCLE_BRIDGE");
        }

        userLifecycleService.transitionTo(id, LifecycleState.DELETED_BY_ADMIN, actor, resolvedReason);
    }

    /**
     * 어드민 actor 빌드 헬퍼 — adminUserId/roleCode null/blank 가드 + Actor.user 생성.
     *
     * <p>USER_LIFECYCLE_TERMINATION_POLICY §8 — 어드민 강제 종료/되돌리기 시 actor.actorUserId
     * 누락은 audit 추적 불가하므로 즉시 IllegalArgumentException 으로 차단한다.</p>
     */
    private static Actor resolveAdminActor(Long adminUserId, String adminRoleCode) {
        if (adminUserId == null) {
            throw new IllegalArgumentException(
                    "adminUserId must not be null for admin lifecycle transition");
        }
        String role = (adminRoleCode == null || adminRoleCode.isBlank())
                ? UserRole.ADMIN.name() : adminRoleCode;
        return Actor.user(adminUserId, role);
    }

    /**
     * 어드민 강제 종료 사유 검증 헬퍼 — null/blank 시 기본값으로 폴백.
     *
     * <p>정책 §8 = 사유 필수. 그러나 레거시 호출 (deleteClient(Long) 등) 호환을 위해
     * blank 인 경우 호출 컨텍스트의 기본 사유를 사용한다. 신규 호출은 모두 명시 사유 전달.</p>
     */
    private static String resolveAdminReason(String reason, String defaultReason) {
        if (reason != null && !reason.isBlank()) {
            return reason;
        }
        return defaultReason;
    }

    @Override
    public Map<String, Object> checkClientDeletionStatus(Long clientId) {
        String tenantId = getTenantId();
        log.info("🔍 내담자 삭제 가능 여부 확인: ID={}", clientId);
        
        User client = userRepository.findByTenantIdAndId(tenantId, clientId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_CLIENT_NOT_FOUND));
        
        if (client.getRole() != UserRole.CLIENT) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_NOT_CLIENT_USER);
        }
        
        String terminatedStatus = getMappingStatusCode("TERMINATED");
        List<ConsultantClientMapping> activeMappings = mappingRepository.findByTenantId(tenantId).stream()
            .filter(mapping -> mapping.getClient().getId().equals(clientId))
                .filter(mapping -> !mapping.getStatus().name().equals(terminatedStatus))
                .collect(Collectors.toList());
        
        List<ConsultantClientMapping> mappingsWithRemainingSessions = activeMappings.stream()
                .filter(mapping -> mapping.getRemainingSessions() > 0)
                .collect(Collectors.toList());
        
        String pendingPaymentStatus = getPaymentStatusCode("PENDING");
        List<ConsultantClientMapping> pendingPaymentMappings = activeMappings.stream()
                .filter(mapping -> mapping.getPaymentStatus().name().equals(pendingPaymentStatus))
                .collect(Collectors.toList());
        
        String bookedStatus = getScheduleStatusCode("BOOKED");
        String confirmedStatus = getScheduleStatusCode("CONFIRMED");
        List<Schedule> futureSchedules = scheduleRepository.findByTenantIdAndClientIdAndDateGreaterThanEqual(tenantId, clientId, LocalDate.now())
                .stream()
                .filter(schedule -> schedule.getStatus().name().equals(bookedStatus) || 
                                  schedule.getStatus().name().equals(confirmedStatus))
                .collect(Collectors.toList());
        
        Map<String, Object> result = new HashMap<>();
        result.put("clientId", clientId);
        result.put("clientName", client.getName());
        
        boolean canDeleteDirectly = mappingsWithRemainingSessions.isEmpty() && 
                                  pendingPaymentMappings.isEmpty() && 
                                  futureSchedules.isEmpty();
        
        result.put("canDeleteDirectly", canDeleteDirectly);
        result.put("requiresCleanup", !canDeleteDirectly);
        
        Map<String, Object> details = new HashMap<>();
        details.put("activeMappingCount", activeMappings.size());
        details.put("remainingSessionCount", mappingsWithRemainingSessions.stream()
                .mapToInt(ConsultantClientMapping::getRemainingSessions).sum());
        details.put("pendingPaymentCount", pendingPaymentMappings.size());
        details.put("futureScheduleCount", futureSchedules.size());
        
        List<Map<String, Object>> sessionMappings = mappingsWithRemainingSessions.stream()
                .map(mapping -> {
                    Map<String, Object> mappingInfo = new HashMap<>();
                    mappingInfo.put("mappingId", mapping.getId());
                    mappingInfo.put("consultantName", mapping.getConsultant().getName());
                    mappingInfo.put("remainingSessions", mapping.getRemainingSessions());
                    mappingInfo.put("totalSessions", mapping.getTotalSessions());
                    mappingInfo.put("packageName", mapping.getPackageName());
                    return mappingInfo;
                })
                .collect(Collectors.toList());
        details.put("sessionMappings", sessionMappings);
        
        List<Map<String, Object>> paymentMappings = pendingPaymentMappings.stream()
                .map(mapping -> {
                    Map<String, Object> mappingInfo = new HashMap<>();
                    mappingInfo.put("mappingId", mapping.getId());
                    mappingInfo.put("consultantName", mapping.getConsultant().getName());
                    mappingInfo.put("packageName", mapping.getPackageName());
                    mappingInfo.put("packagePrice", mapping.getPackagePrice());
                    return mappingInfo;
                })
                .collect(Collectors.toList());
        details.put("paymentMappings", paymentMappings);
        
        result.put("details", details);
        
        StringBuilder message = new StringBuilder();
        if (canDeleteDirectly) {
            message.append(AdminServiceUserFacingMessages.MSG_CLIENT_CAN_DELETE_SAFELY);
        } else {
            message.append(AdminServiceUserFacingMessages.MSG_CLIENT_DELETE_BLOCKED_INTRO);
            if (!mappingsWithRemainingSessions.isEmpty()) {
                int totalSessions = mappingsWithRemainingSessions.stream()
                        .mapToInt(ConsultantClientMapping::getRemainingSessions).sum();
                message.append(String.format(AdminServiceUserFacingMessages.MSG_BULLET_CLIENT_REMAINING_SESSIONS_FMT,
                        totalSessions));
            }
            if (!pendingPaymentMappings.isEmpty()) {
                message.append(String.format(AdminServiceUserFacingMessages.MSG_BULLET_CLIENT_PENDING_PAYMENT_FMT,
                        pendingPaymentMappings.size()));
            }
            if (!futureSchedules.isEmpty()) {
                message.append(String.format(AdminServiceUserFacingMessages.MSG_BULLET_CLIENT_FUTURE_SCHEDULE_FMT,
                        futureSchedules.size()));
            }
        }
        result.put("message", message.toString());
        
        log.info("✅ 내담자 삭제 가능 여부 확인 완료: ID={}, 직접삭제가능={}, 정리필요={}", 
                clientId, result.get("canDeleteDirectly"), result.get("requiresCleanup"));
        
        return result;
    }

    @Override
    public void deleteMapping(Long id) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(getTenantId(), id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        String previousStatusName = mapping.getStatus() != null ? mapping.getStatus().name() : null;
        String terminatedStatus = getMappingStatusCode("TERMINATED");
        mapping.setStatus(ConsultantClientMapping.MappingStatus.valueOf(terminatedStatus));
        mapping.setTerminatedAt(LocalDateTime.now());
        ConsultantClientMapping saved = mappingRepository.save(mapping);
        recordClientMappingStatusChanged(saved, previousStatusName);
        confirmDeferredMonthlyStart(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void terminateMapping(Long id, String reason) {
        log.info("🔧 매칭 강제 종료 처리 시작: ID={}, 사유={}", id, reason);
        String tenantId = getTenantId();

        // 원장 환불·결제 대기 취소는 행 잠금으로 읽어 동시 요청의 이중 환불을 막는다.
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndIdForUpdate(tenantId, id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        Hibernate.initialize(mapping.getConsultant());
        Hibernate.initialize(mapping.getClient());

        String terminatedStatus = getMappingStatusCode(MappingStatusConstants.TERMINATED);
        String cancelledStatus = getMappingStatusCode(MappingStatusConstants.CANCELLED);
        if (isClosedMappingStatus(mapping.getStatus(), terminatedStatus, cancelledStatus)) {
            throw new MappingAlreadyProcessedException(id, null, MappingAlreadyProcessedException.Reason.ALREADY_CLOSED,
                    AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_TERMINATED);
        }

        // R4 (옵션 B 디러티 PENDING_PAYMENT 정리) — 결제 대기 매칭은 별도 정리 흐름을 탄다.
        // 합의서: docs/project-management/2026-05-28/R4_PENDING_PAYMENT_CLEANUP_UI_PLAN.md.
        // 결제가 발생하지 않은 매칭이므로 환불 (sendRefundToErp / 4채널 통지) 트리거를 우회하고,
        // 연결된 점유 일정(BOOKED/CONFIRMED/TENTATIVE)과 paymentStatus 만 정리한다.
        String previousStatusName = mapping.getStatus() != null ? mapping.getStatus().name() : null;
        String pendingPaymentStatus = getMappingStatusCode(MappingStatusConstants.PENDING_PAYMENT);
        if (mapping.getStatus().name().equals(pendingPaymentStatus)) {
            terminatePendingPaymentMapping(mapping, tenantId, reason, cancelledStatus);
            recordClientMappingStatusChanged(mapping, previousStatusName);
            return;
        }

        // Path B(쇼핑 PAID/REFUNDED 주문 라인): PortOne 취소가 필요해 트랜잭션 밖 주문 환불
        // (MappingTerminationService → AdminShopOrderRefundService.refundPaidOrder)로만 처리한다.
        if (findPathBShopOrderPublicIdForRefund(tenantId, id).isPresent()) {
            throw new MappingAlreadyProcessedException(id, null,
                    MappingAlreadyProcessedException.Reason.SHOP_ORDER_REFUND_REQUIRED,
                    AdminServiceUserFacingMessages.MSG_BULK_CANCEL_SHOP_ORDER_REFUND_REQUIRED);
        }

        int refundedSessions = mapping.getRemainingSessions();
        int totalSessions = mapping.getTotalSessions();
        long alreadyPartialRefunded = sumActivePartialRefundAmount(tenantId, id);
        // 입금 확인 전(paymentStatus != APPROVED) 미사용 매칭: 회기가 부여되지 않아 remaining 이 0 이어도 전액 무효.
        // 남아 있는 posted INCOME 은 취소한다(입금 확인 전 INCOME 은 수입이 아니다).
        int usedSessions = mapping.getUsedSessions() != null ? mapping.getUsedSessions() : 0;
        final boolean preDepositVoid = mapping.getPaymentStatus() != ConsultantClientMapping.PaymentStatus.APPROVED
                && usedSessions == 0
                && alreadyPartialRefunded <= 0;
        // 추가 패키지 행은 입금 확인 후에도 회기를 자기 remaining 에 채우지 않는다.
        // 사용 회기 0 이면 수입을 유지할 소진이 아니므로 전액 무효다.
        final boolean additionalPackageUnused = isAdditionalPackageMapping(mapping)
                && usedSessions == 0
                && alreadyPartialRefunded <= 0;
        final boolean monthly = mapping.isMonthlySubscription() && !preDepositVoid
                && !PaymentConstants.isZeroCharge(mapping.getPackagePrice(), mapping.getPaymentAmount());
        if (monthly) {
            monthlySubscriptionRefundCalculator.requireRefundable(tenantId, mapping);
        }
        // 미사용 전액 무효(remaining==total, 입금 전, 미사용 추가 패키지): INCOME 취소 + EXPENSE 환불 스킵
        // 부분 환불(0<remaining<total): 원본 INCOME 유지 + EXPENSE 환불 경로
        // remaining==0 이고 추가 패키지가 아님: 이미 소진된 수입은 유지(정상 종료)
        // 기존 부분환불 EXPENSE 가 있으면 INCOME 취소 시 부분환불분이 이중 차감되므로 EXPENSE 경로로 처리한다.
        final boolean unusedFullVoid = preDepositVoid
                || additionalPackageUnused
                || (totalSessions > 0 && refundedSessions == totalSessions && alreadyPartialRefunded <= 0
                        // 상담사를 바꾼 월 정액은 새 매핑이 미사용이어도 이전 상담사에게 쓴 회기가 있을 수 있고,
                        // 입금 수입도 이전 매핑에 있어 취소할 수 없으므로 환불 전표로 처리한다.
                        && (!monthly || mapping.getTransferredFromMappingId() == null));
        // 부분 사용 종료: 병합 B 회기를 쓰지 않았으면 B 수입 취소 + 환불액에 B 가격 포함.
        // A 몫은 B 회기를 뺀 A 회기로 계산하고, 전표(EXPENSE)는 A 몫만 남긴다(B 는 INCOME 취소로 이미 빠짐).
        ConsultationDepositIncomeLedger.MergedAddonRefund addonRefund = unusedFullVoid || monthly
                ? ConsultationDepositIncomeLedger.MergedAddonRefund.none()
                : resolveMergedAddonRefund(tenantId, mapping);
        long ledgerRefundAmount;
        long refundAmount;
        if (addonRefund.reversible()) {
            ledgerRefundAmount = calculateTargetOnlyRefundableAmount(
                    mapping, addonRefund, refundedSessions, alreadyPartialRefunded);
            refundAmount = ledgerRefundAmount + addonRefund.addonIncomeAmount();
        } else if (monthly) {
            // 사용 0회면 기준가가 필요 없다. 미리보기·확정 모두 전액.
            if (usedSessions > 0) {
                monthlySubscriptionRefundBasisService.persistRefundBasisSnapshotOnConfirm(mapping);
            }
            ledgerRefundAmount = monthlySubscriptionRefundCalculator.calculate(tenantId, mapping);
            refundAmount = ledgerRefundAmount;
        } else {
            ledgerRefundAmount = calculateRefundableAmount(mapping.getPackagePrice(), totalSessions,
                    resolveRefundBasisOriginalTotalSessions(mapping, addonRefund), refundedSessions,
                    alreadyPartialRefunded);
            refundAmount = ledgerRefundAmount;
        }
        // 환불 전표는 매칭 변경과 같은 트랜잭션에서 기록한다. 기록하지 못하면 매칭 변경까지 롤백(fail-closed).
        // 0원 배정은 입금 INCOME·PG 가 없으므로 전표·PG 취소 없이 매핑만 종료한다.
        boolean zeroCharge = PaymentConstants.isZeroCharge(mapping.getPackagePrice(), mapping.getPaymentAmount());
        final boolean refundOccurred = !zeroCharge && (unusedFullVoid || refundAmount > 0L);
        if (zeroCharge) {
            log.info("0원 배정 종료 — 환불 전표·PG 취소 생략: MappingID={}, remaining={}",
                    id, refundedSessions);
        } else if (refundOccurred) {
            sendRefundToErp(mapping, refundedSessions, refundAmount, ledgerRefundAmount, reason, unusedFullVoid,
                    addonRefund);
        } else {
            log.info("환불할 금액 없음 — 환불 전표 생략: MappingID={}, remaining={}, alreadyPartialRefunded={}",
                    id, refundedSessions, alreadyPartialRefunded);
        }
        
        // 유료 전액 취소 SSOT: CANCELLED + paymentStatus REFUNDED (TERMINATED는 이관·병합·자연종료용)
        mapping.setStatus(ConsultantClientMapping.MappingStatus.valueOf(cancelledStatus));
        String refundedPaymentStatus = getPaymentStatusCode(MappingStatusConstants.REFUNDED);
        mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.valueOf(refundedPaymentStatus));
        mapping.setTerminatedAt(LocalDateTime.now());
        
        String currentNotes = mapping.getNotes() != null ? mapping.getNotes() : "";
        String terminationNote = String.format(AdminServiceUserFacingMessages.NOTES_FORCE_TERMINATION_LINE_FMT,
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                reason != null ? reason : AdminServiceUserFacingMessages.DEFAULT_MAPPING_NOTE_REASON_ADMIN_REQUEST,
                refundedSessions,
                refundAmount);
        
        String updatedNotes = currentNotes.isEmpty() ? terminationNote : currentNotes + "\n" + terminationNote;
        mapping.setNotes(updatedNotes);
        
        mapping.setRemainingSessions(0);
        mapping.setUsedSessions(mapping.getTotalSessions()); // 종료 시 남은 회기 없음: used=total 로 두어 total=used+remaining 유지

        mappingRepository.save(mapping);
        recordClientMappingStatusChanged(mapping, previousStatusName);
        if (refundOccurred) {
            recordClientAdminPaymentRefunded(mapping, refundAmount, reason);
        }
        
        // SSOT 핫픽스 2026-05-26 (P0-B): 미래 BOOKED/CONFIRMED/TENTATIVE 일정 일괄 CANCELLED 전이.
        // 사유는 회기관리 합의서 v2 (Q3=3A) 에 따라 REFUND_AUTO_CANCEL 코드로 표준화.
        // fail-closed: 일정 취소 실패 시 매핑 CANCELLED 커밋을 롤백한다.
        int cancelledScheduleCount = cancelFutureSchedulesForExhaustedMappingFailClosed(
                mapping, tenantId, AdminServiceUserFacingMessages.REFUND_AUTO_CANCEL_REASON_CODE);
        // Phase 0 (Q3=3A·보조=C): 4채널 의무 통지 (인앱·이메일·푸시·알림톡) + audit notes 누적.
        notifyRefundAutoCancel4Channels(mapping, tenantId, cancelledScheduleCount);
        
        User refundClient = mapping.getClient();
        Runnable refundCompletedNotice = () -> {
            try {
                if (refundClient != null) {
                    log.info("📤 환불 완료 알림 발송 시작: MappingID={}", id);
                    boolean notificationSent = notificationService.sendRefundCompleted(
                            refundClient, refundedSessions, refundAmount);
                    if (notificationSent) {
                        log.info("✅ 환불 완료 알림 발송 성공: MappingID={}", id);
                    } else {
                        log.warn("⚠️ 환불 완료 알림 발송 실패: MappingID={}", id);
                    }
                }
            } catch (Exception e) {
                log.error("❌ 환불 완료 알림 발송 중 오류: MappingID={}", id, e);
            }
        };
        if (!DeferredExternalCalls.deferIfActive(refundCompletedNotice)) {
            refundCompletedNotice.run();
        }
        
        confirmDeferredMonthlyStart(mapping);

        log.info("✅ 매칭 강제 종료(취소) 완료: ID={}, status={}, paymentStatus={}, 환불 회기={}, 환불 금액={}", 
                id, mapping.getStatus(), mapping.getPaymentStatus(), refundedSessions, refundAmount);
    }

    /**
     * 매칭 상태-only 종료 — {@link ConsultantClientMapping#terminate(String, String)} 재사용.
     * 환불·remaining/used·paymentStatus·ERP 변경 금지. 이미 종료면 멱등 성공.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public MappingStatusCloseResponse closeMappingStatusOnly(Long id, String reason, String terminatedBy) {
        if (!StringUtils.hasText(reason)) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_STATUS_CLOSE_REASON_REQUIRED);
        }
        String trimmedReason = reason.trim();
        String actor = StringUtils.hasText(terminatedBy) ? terminatedBy.trim() : "ADMIN";

        log.info("🔧 매칭 상태-only 종료 시작: ID={}, 사유={}, by={}", id, trimmedReason, actor);
        String tenantId = getTenantId();

        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndIdForUpdate(tenantId, id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        Hibernate.initialize(mapping.getConsultant());
        Hibernate.initialize(mapping.getClient());

        String terminatedStatus = getMappingStatusCode(MappingStatusConstants.TERMINATED);
        String cancelledStatus = getMappingStatusCode(MappingStatusConstants.CANCELLED);
        if (isClosedMappingStatus(mapping.getStatus(), terminatedStatus, cancelledStatus)) {
            log.info("ℹ️ 매칭 상태-only 종료 멱등: ID={}, status={}", id, mapping.getStatus());
            return MappingStatusCloseResponse.builder()
                    .mappingId(id)
                    .status(mapping.getStatus() != null ? mapping.getStatus().name() : null)
                    .alreadyClosed(true)
                    .cancelledScheduleCount(0)
                    .remainingSessions(mapping.getRemainingSessions())
                    .usedSessions(mapping.getUsedSessions())
                    .paymentStatus(mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().name() : null)
                    .build();
        }

        mapping.terminate(trimmedReason, actor);

        String nowLabel = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        String statusCloseNote = String.format(
                AdminServiceUserFacingMessages.NOTES_STATUS_CLOSE_LINE_FMT,
                nowLabel,
                trimmedReason,
                actor);
        String currentNotes = mapping.getNotes() != null ? mapping.getNotes() : "";
        mapping.setNotes(currentNotes.isEmpty() ? statusCloseNote : currentNotes + "\n" + statusCloseNote);

        mappingRepository.save(mapping);

        int cancelledScheduleCount = cancelFutureSchedulesForExhaustedMappingFailClosed(
                mapping, tenantId, AdminServiceUserFacingMessages.STATUS_CLOSE_AUTO_CANCEL_REASON_CODE);

        confirmDeferredMonthlyStart(mapping);

        log.info("✅ 매칭 상태-only 종료 완료: ID={}, status={}, remaining={}, used={}, paymentStatus={}, 취소일정={}건",
                id, mapping.getStatus(), mapping.getRemainingSessions(), mapping.getUsedSessions(),
                mapping.getPaymentStatus(), cancelledScheduleCount);

        return MappingStatusCloseResponse.builder()
                .mappingId(id)
                .status(mapping.getStatus() != null ? mapping.getStatus().name() : null)
                .alreadyClosed(false)
                .cancelledScheduleCount(cancelledScheduleCount)
                .remainingSessions(mapping.getRemainingSessions())
                .usedSessions(mapping.getUsedSessions())
                .paymentStatus(mapping.getPaymentStatus() != null ? mapping.getPaymentStatus().name() : null)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean requiresShopOrderRefund(Long mappingId) {
        return findPathBShopOrderPublicIdForRefund(getTenantId(), mappingId).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findTerminationShopOrderPublicId(Long mappingId) {
        String tenantId = getTenantId();
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        String terminatedStatus = getMappingStatusCode(MappingStatusConstants.TERMINATED);
        String cancelledStatus = getMappingStatusCode(MappingStatusConstants.CANCELLED);
        if (isClosedMappingStatus(mapping.getStatus(), terminatedStatus, cancelledStatus)) {
            throw new MappingAlreadyProcessedException(mappingId, null,
                    MappingAlreadyProcessedException.Reason.ALREADY_CLOSED,
                    AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_TERMINATED);
        }
        String pendingPaymentStatus = getMappingStatusCode(MappingStatusConstants.PENDING_PAYMENT);
        if (mapping.getStatus() != null && mapping.getStatus().name().equals(pendingPaymentStatus)) {
            return Optional.empty();
        }
        return findPathBShopOrderPublicIdForRefund(tenantId, mappingId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ConsultantClientMapping confirmPendingPayment(Long mappingId, String paymentMethod,
            String paymentReference, Long paymentAmount) {
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndIdForUpdate(getTenantId(), mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        String pendingPaymentStatus = getMappingStatusCode(MappingStatusConstants.PENDING_PAYMENT);
        if (mapping.getStatus() == null || !mapping.getStatus().name().equals(pendingPaymentStatus)) {
            throw new MappingAlreadyProcessedException(mappingId,
                    AdminServiceUserFacingMessages.MSG_BULK_CONFIRM_NOT_PENDING_PAYMENT);
        }
        return confirmPayment(mappingId, paymentMethod, paymentReference, paymentAmount);
    }

    /**
     * Path B — 매핑에 연결된 PAID/REFUNDED 쇼핑 주문 publicId 조회.
     *
     * <p>최신 주문 라인(id DESC)부터 스캔. PAID면 환불 대상, REFUNDED면 멱등 clinic 수리.</p>
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     * @return 쇼핑 주문 publicId (없으면 empty)
     */
    private Optional<String> findPathBShopOrderPublicIdForRefund(String tenantId, Long mappingId) {
        if (!StringUtils.hasText(tenantId) || mappingId == null || shopClientOrderLineRepository == null) {
            return Optional.empty();
        }
        List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                .findByTenantIdAndConsultantClientMappingIdInAndIsDeletedFalseOrderByIdDesc(
                        tenantId, List.of(mappingId));
        if (lines == null || lines.isEmpty()) {
            return Optional.empty();
        }
        for (ShopClientOrderLine line : lines) {
            if (line == null) {
                continue;
            }
            ShopClientOrder order = line.getClientOrder();
            if (order == null) {
                continue;
            }
            ShopClientOrderStatus status = order.getStatus();
            if (status != ShopClientOrderStatus.PAID && status != ShopClientOrderStatus.REFUNDED) {
                continue;
            }
            String publicId = order.getPublicId();
            if (StringUtils.hasText(publicId)) {
                return Optional.of(publicId.trim());
            }
        }
        return Optional.empty();
    }

    /**
     * R4 — 결제 대기(PENDING_PAYMENT) 매칭의 관리자 취소 흐름.
     *
     * <p>합의서: {@code docs/project-management/2026-05-28/R4_PENDING_PAYMENT_CLEANUP_UI_PLAN.md}.
     * 결제 미발생 상태이므로 환불 거래·4채널 통지·회기 보호 트리거는 모두 우회하고,
     * 다음만 수행한다.</p>
     * <ol>
     *   <li>연결된 점유 일정(BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT, mappingId 일치 또는
     *       legacy null)을 {@code CANCELLED} 전이 — fail-closed.</li>
     *   <li>매칭 상태 {@code CANCELLED} + {@code paymentStatus REJECTED} (PENDING → REJECTED).</li>
     *   <li>매핑 {@code notes} 에 audit 한 줄 누적 (취소 사유 + 취소된 일정 수).</li>
     * </ol>
     *
     * <p>회기 보호: PENDING_PAYMENT 매칭의 {@code remainingSessions}/{@code usedSessions} 는 모두 0
     * 이므로 환불할 회기가 없다. {@code usedSessions = totalSessions} 로 채우지 않고 0 으로 둔다
     * (정합 가설: 사용된 회기 없음, 환불도 없음).</p>
     *
     * @param mapping           대상 매핑 (PENDING_PAYMENT, consultant/client 초기화 필수)
     * @param tenantId          테넌트 ID
     * @param reason            관리자 취소 사유 (audit 누적 + 스케줄 notes prefix 뒤 사유)
     * @param cancelledStatus   공통코드에서 조회한 CANCELLED 상태 코드명 (재조회 회피)
     */
    private void terminatePendingPaymentMapping(ConsultantClientMapping mapping, String tenantId,
            String reason, String cancelledStatus) {
        Long mappingId = mapping.getId();
        log.info("🧹 R4 결제 대기 매칭 관리자 취소: MappingID={}, paymentTiming={}, 사유={}",
                mappingId, mapping.getPaymentTiming(), reason);

        // fail-closed: 일정 취소 실패 시 매핑 CANCELLED 저장 전에 롤백되어야 한다.
        int cancelledScheduleCount = cancelFutureSchedulesForExhaustedMappingFailClosed(
                mapping, tenantId,
                AdminServiceUserFacingMessages.PENDING_PAYMENT_CANCEL_REASON_CODE);

        mapping.setStatus(ConsultantClientMapping.MappingStatus.valueOf(cancelledStatus));
        String rejectedPaymentStatus = getPaymentStatusCode(MappingStatusConstants.REJECTED);
        mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.valueOf(rejectedPaymentStatus));
        mapping.setTerminatedAt(LocalDateTime.now());

        String currentNotes = mapping.getNotes() != null ? mapping.getNotes() : "";
        String pendingCancelNote = String.format(
                AdminServiceUserFacingMessages.NOTES_PENDING_PAYMENT_CANCEL_LINE_FMT,
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                reason != null ? reason : AdminServiceUserFacingMessages.DEFAULT_MAPPING_NOTE_REASON_ADMIN_REQUEST,
                cancelledScheduleCount);
        String updatedNotes = currentNotes.isEmpty() ? pendingCancelNote
                : currentNotes + "\n" + pendingCancelNote;
        mapping.setNotes(updatedNotes);
        // 회기 보호 정책: PENDING_PAYMENT 는 결제 전이므로 used/remaining 모두 0 으로 보존.
        mapping.setRemainingSessions(0);
        // usedSessions 는 기존 값(통상 0) 유지 — 회기 사용 이력 없음.

        mappingRepository.save(mapping);

        log.info("✅ R4 결제 대기 매칭 취소 완료: MappingID={}, status={}, 취소 일정={}건",
                mappingId,
                mapping.getStatus(),
                cancelledScheduleCount);
    }

    /**
     * 회기 소진(remaining&lt;=0) 또는 강제 종료된 매핑의 미래 점유 일정을 일괄 CANCELLED로 전이한다.
     *
     * <p>SSOT 핫픽스 2026-05-26 (P0-B): {@code terminateMapping}과 {@code partialRefundMapping}이
     * 회기 소진 시 동일한 후처리(미래 일정 일괄 취소)를 수행하도록 정합성을 맞춘다.</p>
     *
     * <p>desync-cleanup (2026-07-18): mappingId 일치(또는 legacy null mappingId + 동일 상담사·내담자)
     * 만 대상으로 하며, 점유 상태 BOOKED / CONFIRMED / TENTATIVE_PENDING_PAYMENT 를 취소한다.
     * package 가시성으로 thin API 에서 재사용한다.</p>
     *
     * <p>소프트 모드: 예외를 삼키고 0을 반환한다(desync-cleanup·환불 후처리 호환).
     * terminate 경로(PENDING_PAYMENT)는 {@link #cancelFutureSchedulesForExhaustedMappingFailClosed} 사용.</p>
     *
     * @param mapping  대상 매핑 (consultant, client 초기화 필수)
     * @param tenantId 테넌트 ID
     * @param reason   취소 사유 (스케줄 notes 누적용)
     * @return 취소된 스케줄 개수 (실패 시 0)
     */
    int cancelFutureSchedulesForExhaustedMapping(ConsultantClientMapping mapping, String tenantId, String reason) {
        try {
            return doCancelFutureOccupyingSchedulesForMapping(mapping, tenantId, reason);
        } catch (Exception e) {
            log.error("❌ 관련 스케줄 취소 처리 실패: MappingID={}", mapping.getId(), e);
            return 0;
        }
    }

    /**
     * terminate 경로용 fail-closed 점유 일정 일괄 CANCELLED.
     * 예외를 재던져 {@code @Transactional} 롤백을 보장한다.
     *
     * @param mapping  대상 매핑
     * @param tenantId 테넌트 ID
     * @param reason   취소 사유 코드/문자열
     * @return 취소된 스케줄 개수
     */
    int cancelFutureSchedulesForExhaustedMappingFailClosed(ConsultantClientMapping mapping,
            String tenantId, String reason) {
        return doCancelFutureOccupyingSchedulesForMapping(mapping, tenantId, reason);
    }

    /**
     * 미래 점유 일정(BOOKED/CONFIRMED/TENTATIVE_PENDING_PAYMENT)을 CANCELLED로 전이하는 공유 코어.
     *
     * <p>mappingId 일치 또는 legacy {@code mappingId == null}(동일 상담사·내담자)만 대상.
     * 사유 코드에 따라 notes prefix 분기(DESYNC / PENDING_PAYMENT_CANCEL / REFUND_AUTO_CANCEL).</p>
     *
     * @param mapping  대상 매핑
     * @param tenantId 테넌트 ID
     * @param reason   취소 사유
     * @return 취소된 스케줄 개수
     */
    private int doCancelFutureOccupyingSchedulesForMapping(ConsultantClientMapping mapping,
            String tenantId, String reason) {
        if (mapping.getConsultant() == null || mapping.getClient() == null) {
            log.warn("점유 일정 자동 취소 skip: consultant/client null MappingID={}", mapping.getId());
            return 0;
        }

        log.info("🔍 환불/소진/PENDING 처리 관련 스케줄 조회 시작: MappingID={}, 상담사ID={}, 내담자ID={}, 오늘날짜={}",
                mapping.getId(), mapping.getConsultant().getId(), mapping.getClient().getId(), LocalDate.now());

        List<Schedule> futureSchedules = scheduleRepository.findByTenantIdAndConsultantIdAndClientIdAndDateGreaterThanEqual(
                tenantId,
                mapping.getConsultant().getId(),
                mapping.getClient().getId(),
                LocalDate.now()
        );

        log.info("📅 조회된 미래 스케줄: {}개", futureSchedules.size());

        String bookedStatus = getScheduleStatusCode(MappingStatusConstants.BOOKED);
        String confirmedStatus = getScheduleStatusCode(MappingStatusConstants.CONFIRMED_SCHEDULE);
        String tentativeStatus = ScheduleStatus.TENTATIVE_PENDING_PAYMENT.name();
        String cancelledStatus = getScheduleStatusCode(MappingStatusConstants.CANCELLED);
        Long mappingId = mapping.getId();

        String notesPrefix = resolveOccupyingCancelNotesPrefix(reason);

        int cancelledScheduleCount = 0;
        for (Schedule schedule : futureSchedules) {
            // mappingId 필터: 동일 상담사·내담자의 다른 매칭 일정을 침범하지 않음.
            // legacy(null mappingId)만 동일 페어 fallback 허용.
            Long scheduleMappingId = schedule.getMappingId();
            boolean mappingMatches = mappingId != null
                    && (mappingId.equals(scheduleMappingId)
                    || (scheduleMappingId == null));
            if (!mappingMatches) {
                log.info("⏭️ 스케줄 취소 스킵: ID={}, mappingId={} (대상 매핑 {} 불일치)",
                        schedule.getId(), scheduleMappingId, mappingId);
                continue;
            }

            log.info("📋 스케줄 확인: ID={}, 날짜={}, 시간={}-{}, 상태={}, 상담사ID={}, 내담자ID={}",
                    schedule.getId(), schedule.getDate(), schedule.getStartTime(), schedule.getEndTime(),
                    schedule.getStatus(), schedule.getConsultantId(), schedule.getClientId());

            String statusName = schedule.getStatus() != null ? schedule.getStatus().name() : "";
            boolean occupying = statusName.equals(bookedStatus)
                    || statusName.equals(confirmedStatus)
                    || statusName.equals(tentativeStatus);
            if (occupying) {
                log.info("🚫 스케줄 취소 처리: ID={}, 기존상태={}", schedule.getId(), schedule.getStatus());

                schedule.setStatus(ScheduleStatus.valueOf(cancelledStatus));
                schedule.setNotes(schedule.getNotes() != null
                        ? schedule.getNotes() + "\n" + notesPrefix + reason
                        : notesPrefix + reason);
                schedule.setUpdatedAt(LocalDateTime.now());
                scheduleRepository.save(schedule);
                cancelledScheduleCount++;

                log.info("✅ 스케줄 취소 완료: ID={}, 새상태={}", schedule.getId(), schedule.getStatus());
            } else {
                log.info("⏭️ 스케줄 취소 스킵: ID={}, 상태={} (점유 상태 아님)", schedule.getId(), schedule.getStatus());
            }
        }

        log.info("📅 환불/소진/desync/PENDING 처리로 인한 스케줄 자동 취소: {}개", cancelledScheduleCount);
        return cancelledScheduleCount;
    }

    /**
     * 점유 일정 일괄 취소 notes prefix 선택.
     *
     * @param reason 사유 코드/문자열
     * @return notes 접두
     */
    private static String resolveOccupyingCancelNotesPrefix(String reason) {
        if (AdminServiceUserFacingMessages.DESYNC_CLEANUP_REASON_CODE.equals(reason)) {
            return AdminServiceUserFacingMessages.SCHEDULE_NOTES_PREFIX_DESYNC_CLEANUP;
        }
        if (AdminServiceUserFacingMessages.PENDING_PAYMENT_CANCEL_REASON_CODE.equals(reason)) {
            return AdminServiceUserFacingMessages.SCHEDULE_NOTES_PREFIX_PENDING_PAYMENT_CANCEL;
        }
        if (AdminServiceUserFacingMessages.STATUS_CLOSE_AUTO_CANCEL_REASON_CODE.equals(reason)) {
            return AdminServiceUserFacingMessages.SCHEDULE_NOTES_PREFIX_STATUS_CLOSE_AUTO_CANCEL;
        }
        return AdminServiceUserFacingMessages.SCHEDULE_NOTES_PREFIX_REFUND_AUTO_CANCEL;
    }

    /**
     * desync-cleanup thin API — 매핑 terminate 없이 미래 점유 일정만 정리.
     *
     * @param mappingId 대상 매핑 ID
     * @return 취소된 스케줄 개수
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cleanupFutureSchedulesForMapping(Long mappingId) {
        log.info("🔧 desync-cleanup 미래 일정 정리 시작: MappingID={}", mappingId);
        String tenantId = getTenantId();
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        Hibernate.initialize(mapping.getConsultant());
        Hibernate.initialize(mapping.getClient());
        if (mapping.getConsultant() == null || mapping.getClient() == null) {
            log.warn("desync-cleanup skip: consultant/client null MappingID={}", mappingId);
            return 0;
        }
        int cancelled = cancelFutureSchedulesForExhaustedMapping(
                mapping, tenantId, AdminServiceUserFacingMessages.DESYNC_CLEANUP_REASON_CODE);
        if (cancelled > 0) {
            confirmDeferredMonthlyStart(mapping);
        }
        log.info("✅ desync-cleanup 완료: MappingID={}, 취소={}건, mappingStatus={}",
                mappingId, cancelled, mapping.getStatus());
        return cancelled;
    }

    /**
     * 회기 소진(remaining&lt;=0)·강제 종료 직후 4채널 의무 통지 발송 + 감사 로그 누적
     * (2026-05-26 Phase 0, Q3=3A·보조=C).
     *
     * <p>운영 정책 합의서 v2(63558fb49) 결정에 따라 인앱·이메일·푸시·알림톡 4채널 발송을 시도한다.
     * 사용자 채널 선호도와 무관한 의무 통지(약관·전자상거래법)이므로
     * {@link RefundAutoCancelNotificationService} 가 채널 선호도 우회·예외 격리·결과 집계를 모두
     * 담당한다. 채널별 결과는 {@code mapping.notes} 에 한 줄 audit 로그로 누적해 운영자가
     * 사후 점검할 수 있도록 한다(별도 매핑 이력 테이블이 도입되면 그쪽으로 이관).</p>
     *
     * <p>호출 전 {@link #cancelFutureSchedulesForExhaustedMapping}으로 미래 일정 일괄 CANCELLED 전이
     * 가 완료되어 있어야 한다. {@code cancelCount &lt;= 0} 이면 통지를 skip 한다 — 취소된 일정이
     * 없으면 사용자에게 알릴 내용이 없다(예: 강제 종료 시 미래 예약 0건).</p>
     *
     * @param mapping     대상 매핑 (consultant, client 초기화 필수)
     * @param tenantId    테넌트 ID
     * @param cancelCount 자동 취소된 일정 수
     */
    private void notifyRefundAutoCancel4Channels(ConsultantClientMapping mapping, String tenantId, int cancelCount) {
        if (cancelCount <= 0) {
            log.info("자동 취소 4채널 통지 skip: 취소된 일정 없음 MappingID={}", mapping.getId());
            return;
        }
        if (mapping.getClient() == null) {
            log.warn("자동 취소 4채널 통지 skip: client null MappingID={}", mapping.getId());
            return;
        }
        User client = mapping.getClient();
        Long mappingId = mapping.getId();
        boolean deferred = DeferredExternalCalls.deferIfActive(() -> {
            String auditLine = dispatchRefundAutoCancel(tenantId, client, mappingId, cancelCount);
            if (auditLine != null) {
                runInNewTransaction(tenantId, () -> appendMappingNoteLine(tenantId, mappingId, auditLine));
            }
        });
        if (deferred) {
            return;
        }
        String auditLine = dispatchRefundAutoCancel(tenantId, client, mappingId, cancelCount);
        if (auditLine != null) {
            String prevNotes = mapping.getNotes() != null ? mapping.getNotes() : "";
            mapping.setNotes(prevNotes.isEmpty() ? auditLine : prevNotes + "\n" + auditLine);
            mappingRepository.save(mapping);
        }
    }

    /**
     * 4채널 통지를 보내고 매핑 notes 에 남길 audit 한 줄을 돌려준다. 통지 실패는 환불·취소 본 흐름을 막지 않도록 격리.
     *
     * @return audit 한 줄, 통지 중 예외면 null
     */
    private String dispatchRefundAutoCancel(String tenantId, User client, Long mappingId, int cancelCount) {
        try {
            Map<String, String> channelResults = refundAutoCancelNotificationService
                    .dispatchRefundAutoCancelNotification(tenantId, client, mappingId, cancelCount,
                            AdminServiceUserFacingMessages.AUTO_CANCEL_MYPAGE_PATH);
            return String.format(
                    AdminServiceUserFacingMessages.NOTES_AUTO_CANCEL_NOTIFY_LINE_FMT,
                    LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                    cancelCount,
                    serializeChannelResults(channelResults));
        } catch (Exception e) {
            log.error("❌ 자동 취소 4채널 통지 실패: MappingID={}", mappingId, e);
            return null;
        }
    }

    private void appendMappingNoteLine(String tenantId, Long mappingId, String line) {
        mappingRepository.findByTenantIdAndId(tenantId, mappingId).ifPresent(m -> {
            String prevNotes = m.getNotes() != null ? m.getNotes() : "";
            m.setNotes(prevNotes.isEmpty() ? line : prevNotes + "\n" + line);
            mappingRepository.save(m);
        });
    }

    /**
     * 4채널 결과 맵을 {@code {"key":"OK", ...}} JSON 한 줄 문자열로 직렬화. 외부 라이브러리 미사용
     * (BaseEntity 외 의존 추가 회피). 값에 포함될 수 있는 문자는 영문/숫자/하이픈/괄호로 제한되어
     * JSON 이스케이프 부담이 적다.
     */
    private static String serializeChannelResults(Map<String, String> results) {
        StringBuilder sb = new StringBuilder(64);
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, String> e : results.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(e.getKey()).append("\":\"");
            String v = e.getValue() != null ? e.getValue() : "";
            // JSON 안전성을 위해 큰따옴표·역슬래시만 escape.
            for (int i = 0; i < v.length(); i++) {
                char c = v.charAt(i);
                if (c == '"' || c == '\\') {
                    sb.append('\\');
                }
                sb.append(c);
            }
            sb.append('"');
        }
        sb.append('}');
        return sb.toString();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public PartialRefundPreviewResponse previewPartialRefund(Long id, int refundSessions) {
        log.info("회기권 부분 환불 미리보기: ID={}, refundSessions={}", id, refundSessions);
        String tenantId = getTenantId();
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        if (mapping.isMonthlySubscription()) {
            throw new IllegalArgumentException(
                    AdminServiceUserFacingMessages.MSG_PARTIAL_REFUND_PREVIEW_NOT_SESSION_PASS);
        }
        if (refundSessions <= 0) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_REFUND_SESSIONS_AT_LEAST_ONE);
        }
        int remaining = mapping.getRemainingSessions() != null ? mapping.getRemainingSessions() : 0;
        if (refundSessions > remaining) {
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_REFUND_SESSIONS_EXCEED_REMAINING_FMT,
                    refundSessions, remaining));
        }
        long alreadyPartialRefunded = sumActivePartialRefundAmount(tenantId, id);
        int totalSessions = mapping.getTotalSessions() != null ? mapping.getTotalSessions() : 0;
        int originalTotalSessions = resolveOriginalTotalSessions(mapping);
        long refundAmount = calculateRefundableAmount(
                mapping.getPackagePrice(),
                totalSessions,
                originalTotalSessions,
                refundSessions,
                alreadyPartialRefunded);
        if (mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0) {
            refundAmount = Math.min(refundAmount, Math.max(0L, mapping.getPackagePrice() - alreadyPartialRefunded));
        }
        // 회기당 단가 = 결제액 ÷ 원래 총회기. 부분 환불 후 줄어든 totalSessions 로 나누면 단가가 부푼다.
        Long perSessionPrice = null;
        if (mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0 && originalTotalSessions > 0) {
            perSessionPrice = mapping.getPackagePrice() / originalTotalSessions;
        }
        return new PartialRefundPreviewResponse(refundSessions, refundAmount, perSessionPrice);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void partialRefundMapping(Long id, int refundSessions, String reason) {
        log.info("🔧 부분 환불 처리 시작: ID={}, 환불회기={}, 사유={}", id, refundSessions, reason);
        
        String tenantId = getTenantId();
        // 누적 환불 상한(기환불 합계 조회 → 전표 기록)을 동시 요청에서도 지키도록 매칭 행을 잠근다.
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndIdForUpdate(tenantId, id)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND));
        Hibernate.initialize(mapping.getConsultant());
        Hibernate.initialize(mapping.getClient());
        
        String terminatedStatus = getMappingStatusCode(MappingStatusConstants.TERMINATED);
        String cancelledStatus = getMappingStatusCode(MappingStatusConstants.CANCELLED);
        // 이미 환불·종료된 배정에 대한 재요청은 RuntimeException(500)이 아니라 409 도메인 예외로 거절한다.
        if (mapping.getPaymentStatus() == ConsultantClientMapping.PaymentStatus.REFUNDED) {
            throw new MappingAlreadyProcessedException(id, null,
                    MappingAlreadyProcessedException.Reason.ALREADY_CLOSED,
                    AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_REFUNDED);
        }
        if (isClosedMappingStatus(mapping.getStatus(), terminatedStatus, cancelledStatus)) {
            throw new MappingAlreadyProcessedException(id, null,
                    MappingAlreadyProcessedException.Reason.ALREADY_CLOSED,
                    AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_TERMINATED);
        }

        Map<String, Object> lastAddedPackage = getLastAddedPackageInfo(mapping);
        int lastAddedSessions = (Integer) lastAddedPackage.getOrDefault("sessions", 0);
        Long lastAddedPrice = (Long) lastAddedPackage.getOrDefault("price", 0L);
        String lastAddedPackageName = (String) lastAddedPackage.getOrDefault("packageName", "");
        
        log.info("📦 가장 최근 추가된 패키지 정보: 회기수={}, 가격={}, 패키지명={}", 
                lastAddedSessions, lastAddedPrice, lastAddedPackageName);
        
        if (refundSessions <= 0) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_REFUND_SESSIONS_AT_LEAST_ONE);
        }
        
        if (refundSessions > mapping.getRemainingSessions()) {
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_REFUND_SESSIONS_EXCEED_REMAINING_FMT,
                    refundSessions, mapping.getRemainingSessions()));
        }
        
        final boolean monthly = mapping.isMonthlySubscription();
        if (monthly) {
            // 환불액이 사용 회기로만 정해지므로 일부 회기만 환불하면 남은 회기를 무료로 쓰게 된다.
            if (refundSessions != mapping.getRemainingSessions()) {
                throw new IllegalArgumentException(String.format(
                        MonthlySubscriptionMessages.MSG_REFUND_ALL_REMAINING_ONLY_FMT,
                        mapping.getRemainingSessions()));
            }
            monthlySubscriptionRefundCalculator.requireRefundable(tenantId, mapping);
        } else if (mapping.getPaymentDate() != null) {
            LocalDateTime paymentDate = mapping.getPaymentDate();
            LocalDateTime now = LocalDateTime.now();
            long daysSincePayment = java.time.Duration.between(paymentDate, now).toDays();
            
            if (daysSincePayment > 15) {
                log.warn("⚠️ 청약 철회 기간 초과: 결제일={}, 현재일={}, 경과일수={}일", 
                        paymentDate.toLocalDate(), now.toLocalDate(), daysSincePayment);
                throw new RuntimeException(String.format(
                        AdminServiceUserFacingMessages.MSG_COOLING_OFF_PERIOD_EXCEEDED_FMT,
                        daysSincePayment));
            } else {
                log.info("✅ 청약 철회 기간 내 환불: 결제일={}, 경과일수={}일 (15일 이내)", 
                        paymentDate.toLocalDate(), daysSincePayment);
            }
        } else {
            log.warn("⚠️ 결제일 정보가 없어 청약 철회 기간을 확인할 수 없습니다.");
        }
        
        if (lastAddedSessions > 0 && refundSessions > lastAddedSessions) {
            log.warn("⚠️ 환불 요청 회기수({})가 최근 추가분({})보다 많습니다. 단회기 또는 임의 회기수 환불로 처리됩니다.", 
                    refundSessions, lastAddedSessions);
        }
        
        long refundAmount = 0;
        String calculationMethod = "";
        long alreadyPartialRefunded = sumActivePartialRefundAmount(tenantId, id);
        if (!monthly && mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0
                && alreadyPartialRefunded >= mapping.getPackagePrice()) {
            throw new RuntimeException(String.format(AdminServiceUserFacingMessages.MSG_REFUND_AMOUNT_EXHAUSTED_FMT,
                    mapping.getPackagePrice(), alreadyPartialRefunded));
        }
        
        // 병합 B 회기가 전부 남아 있고 이번 환불이 B 회기를 모두 덮으면 B 수입 취소 + 환불액에 B 가격 포함.
        // 덮지 못하면(환불 회기 < B 회기) B 를 쪼갤 수 없으므로 현행 계산을 유지한다.
        ConsultationDepositIncomeLedger.MergedAddonRefund resolvedAddon = monthly
                ? ConsultationDepositIncomeLedger.MergedAddonRefund.none()
                : resolveMergedAddonRefund(tenantId, mapping);
        ConsultationDepositIncomeLedger.MergedAddonRefund addonRefund =
                resolvedAddon.reversible() && refundSessions >= resolvedAddon.addonSessions()
                        ? resolvedAddon
                        : ConsultationDepositIncomeLedger.MergedAddonRefund.none();
        long ledgerRefundAmount = 0L;
        if (addonRefund.reversible()) {
            ledgerRefundAmount = calculateTargetOnlyRefundableAmount(
                    mapping, addonRefund, refundSessions, alreadyPartialRefunded);
            if (mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0) {
                ledgerRefundAmount = Math.min(ledgerRefundAmount, mapping.getPackagePrice() - alreadyPartialRefunded);
            }
            refundAmount = ledgerRefundAmount + addonRefund.addonIncomeAmount();
            calculationMethod = "병합 추가 패키지 미사용 포함";
            log.info("💰 병합 추가 패키지 미사용 환불: addonIds={}, addon회기={}, addon금액={}, A몫={}",
                    addonRefund.addonMappingIds(), addonRefund.addonSessions(),
                    addonRefund.addonIncomeAmount(), ledgerRefundAmount);
        } else if (monthly) {
            int monthlyUsed = mapping.getUsedSessions() != null ? mapping.getUsedSessions() : 0;
            if (monthlyUsed > 0) {
                monthlySubscriptionRefundBasisService.persistRefundBasisSnapshotOnConfirm(mapping);
            }
            refundAmount = monthlySubscriptionRefundCalculator.calculate(tenantId, mapping);
            calculationMethod = "월 정액 사용분 차감";
        } else if (lastAddedSessions > 0 && lastAddedPrice > 0 && refundSessions <= lastAddedSessions) {
            refundAmount = (lastAddedPrice * refundSessions) / lastAddedSessions;
            calculationMethod = "최근 추가 패키지 기준";
            log.info("💰 최근 추가 패키지 기준 환불: 추가가격={}, 추가회기={}, 환불회기={}, 환불금액={}", 
                    lastAddedPrice, lastAddedSessions, refundSessions, refundAmount);
        } else if (mapping.getPackagePrice() != null && mapping.getTotalSessions() > 0) {
            refundAmount = calculateRefundableAmount(mapping.getPackagePrice(), mapping.getTotalSessions(),
                    resolveRefundBasisOriginalTotalSessions(mapping, resolvedAddon), refundSessions,
                    alreadyPartialRefunded);
            calculationMethod = "전체 패키지 비례 계산";
            log.info("💰 전체 패키지 비례 계산: 전체가격={}, 전체회기={}, 환불회기={}, 환불금액={}", 
                    mapping.getPackagePrice(), mapping.getTotalSessions(), refundSessions, refundAmount);
        } else {
            log.warn("❌ 환불 금액 계산 불가: 패키지 가격 정보 없음");
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_REFUND_AMOUNT_CALCULATION_IMPOSSIBLE);
        }
        if (!addonRefund.reversible()) {
            if (!monthly && mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0) {
                // 누적 환불(기환불 + 이번 환불)은 결제액을 넘지 않는다 — 계산 방식과 무관한 최종 상한
                refundAmount = Math.min(refundAmount, mapping.getPackagePrice() - alreadyPartialRefunded);
            }
            ledgerRefundAmount = refundAmount;
        }
        
        log.info("💰 부분 환불 금액 계산 완료: 환불회기={}, 계산방식={}, 환불금액={}원", 
                refundSessions, calculationMethod, refundAmount);
        
        // 부분환불: ERP 페이로드 전송 + 부분 환불 전표(단일 write + 멱등)를 매칭 변경과 같은 트랜잭션에서 기록한다.
        // 전표를 기록하지 못하면 회기 차감까지 롤백(fail-closed). 전액 CONSULTATION_REFUND FT 는 생성하지 않음.
        // 병합 B 를 되돌리면 B INCOME 을 같은 트랜잭션에서 취소하고 EXPENSE 는 A 몫만 남긴다.
        if (monthly && refundAmount <= 0L) {
            log.info("환불할 금액 없음 — 환불 전표 생략: MappingID={}, usedSessions={}", id, mapping.getUsedSessions());
        } else {
            try {
                if (!sendRefundPayloadToErp(mapping, refundSessions, refundAmount, reason, false)) {
                    throw new IllegalStateException("ERP 부분 환불 페이로드 전송 실패");
                }
                int addonCancelled = ConsultationDepositIncomeLedger.cancelMergedAddonIncome(
                        financialTransactionService, addonRefund);
                if (addonCancelled > 0) {
                    log.info("🛑 부분 환불 — 병합 추가 패키지 INCOME 취소: MappingID={}, addonIds={}, CANCELLED={}건",
                            id, addonRefund.addonMappingIds(), addonCancelled);
                }
                createPartialConsultationRefundTransaction(mapping, refundSessions, ledgerRefundAmount, reason);
            } catch (RuntimeException e) {
                log.error("❌ 부분 환불 전표 기록 실패(매칭 변경 롤백): MappingID={}, cause={}",
                        id, e.getClass().getSimpleName(), e);
                throw RefundLedgerNotRecordedException.of(id, e);
            }
            log.info("💚 부분 환불 거래 자동 생성 완료: MappingID={}, RefundSessions={}, RefundAmount={}",
                    id, refundSessions, refundAmount);
        }
        
        mapping.setRemainingSessions(mapping.getRemainingSessions() - refundSessions);
        mapping.setTotalSessions(mapping.getTotalSessions() - refundSessions);
        
        String currentNotes = mapping.getNotes() != null ? mapping.getNotes() : "";
        String refundNote = String.format(AdminServiceUserFacingMessages.NOTES_PARTIAL_REFUND_LINE_FMT,
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                reason != null ? reason : AdminServiceUserFacingMessages.DEFAULT_MAPPING_NOTE_REASON_ADMIN_REQUEST,
                refundSessions,
                refundAmount,
                mapping.getRemainingSessions());
        
        String updatedNotes = currentNotes.isEmpty() ? refundNote : currentNotes + "\n" + refundNote;
        mapping.setNotes(updatedNotes);
        
        boolean sessionsExhaustedAfterRefund = mapping.getRemainingSessions() <= 0;
        LocalDateTime refundClosedAt = LocalDateTime.now();
        // 잔여 전량 부분 환불은 월 정액·회기권 모두 CANCELLED+REFUNDED (자연 회기 소진 SESSIONS_EXHAUSTED 와 구분).
        if (sessionsExhaustedAfterRefund) {
            String terminationReason = monthly
                    ? MonthlySubscriptionConstants.TERMINATION_REASON_REFUNDED
                    : MappingStatusConstants.TERMINATION_REASON_PARTIAL_REFUND_EXHAUSTED;
            markCancelledAndRefundedAfterPartialRefundExhaust(
                    mapping, cancelledStatus, refundClosedAt, terminationReason);
            log.info("🎯 잔여 전량 부분 환불 종료: CANCELLED + REFUNDED (monthly={}, mappingId={})",
                    monthly, id);
        }
        
        mappingRepository.save(mapping);
        
        // SSOT 핫픽스 2026-05-26 (P0-B): remaining<=0 도달 시 terminateMapping 과 동일하게 미래
        // BOOKED/CONFIRMED 일정을 일괄 CANCELLED 로 전이해 정합성을 맞춘다.
        // 회기관리 합의서 v2 (Q3=3A) 에 따라 사유 코드 REFUND_AUTO_CANCEL 명시 + 4채널 의무 통지 (보조=C).
        if (sessionsExhaustedAfterRefund) {
            int cancelledScheduleCount = cancelFutureSchedulesForExhaustedMapping(
                    mapping, tenantId, AdminServiceUserFacingMessages.REFUND_AUTO_CANCEL_REASON_CODE);
            notifyRefundAutoCancel4Channels(mapping, tenantId, cancelledScheduleCount);
        }
        
        User refundClient = mapping.getClient();
        long refundAmountForNotice = refundAmount;
        Runnable partialRefundNotice = () -> {
            try {
                if (refundClient != null) {
                    log.info("📤 부분 환불 완료 알림 발송 시작: MappingID={}", id);
                    boolean notificationSent = notificationService.sendRefundCompleted(
                            refundClient, refundSessions, refundAmountForNotice);
                    if (notificationSent) {
                        log.info("✅ 부분 환불 완료 알림 발송 성공: MappingID={}", id);
                    } else {
                        log.warn("⚠️ 부분 환불 완료 알림 발송 실패: MappingID={}", id);
                    }
                }
            } catch (Exception e) {
                log.error("❌ 부분 환불 완료 알림 발송 중 오류: MappingID={}", id, e);
            }
        };
        if (!DeferredExternalCalls.deferIfActive(partialRefundNotice)) {
            partialRefundNotice.run();
        }
        
        if (sessionsExhaustedAfterRefund) {
            confirmDeferredMonthlyStart(mapping);
        }

        log.info("✅ 부분 환불 완료: ID={}, 환불회기={}, 환불금액={}, 남은회기={}, 총회기={}", 
                id, refundSessions, refundAmount, mapping.getRemainingSessions(), mapping.getTotalSessions());
    }

    @Override
    public Map<String, Object> getRefundStatistics(String period) {
        return getRefundStatistics(period, null);
    }
    
    @Override
    public Map<String, Object> getRefundStatistics(String period, String branchCode) {
        // 표준화 2025-12-06: 브랜치 코드 사용 금지 - branchCode 파라미터는 무시하고 tenantId만 사용
        if (branchCode != null && !branchCode.trim().isEmpty()) {
            // 표준화 2025-12-07: 브랜치 개념 제거됨, 로그에서 branchCode 제거
            log.warn("⚠️ 브랜치 코드는 더 이상 사용하지 않습니다. 파라미터는 무시됩니다.");
        }
        log.info("📊 환불 통계 조회 시작: period={}", period);
        String tenantId = getTenantId();
        
        initializeRefundCommonCodes();
        
        LocalDateTime startDate;
        LocalDateTime endDate = LocalDateTime.now();
        
        startDate = getRefundPeriodStartDate(period);
        
        String terminatedStatus = getMappingStatusCode(MappingStatusConstants.TERMINATED);
        String cancelledStatus = getMappingStatusCode(MappingStatusConstants.CANCELLED);
        // 표준화 2025-12-06: 브랜치 코드 필터링 제거 - tenantId만 사용
        // 유료 전액 취소는 CANCELLED 로 persist (레거시 TERMINATED + 강제 종료 notes 포함)
        List<ConsultantClientMapping> terminatedMappings = mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> isClosedMappingStatus(mapping.getStatus(), terminatedStatus, cancelledStatus))
                .filter(mapping -> mapping.getTerminatedAt() != null)
                .filter(mapping -> mapping.getTerminatedAt().isAfter(startDate) && mapping.getTerminatedAt().isBefore(endDate))
                .filter(mapping -> mapping.getNotes() != null && mapping.getNotes().contains("강제 종료"))
                .filter(mapping -> !MonthlySubscriptionConstants.TERMINATION_REASON_REFUNDED
                        .equals(mapping.getTerminationReason()))
                .collect(Collectors.toList());
        
        // 표준화 2025-12-06: 브랜치 코드 필터링 제거 - tenantId만 사용
        // P0 hotfix 2026-05-29 (옵션 A): CONSULTATION_REFUND 전체환불도 함께 조회 + mapping_id 단위 dedup.
        List<FinancialTransaction> allRefundTransactionsRaw =
            financialTransactionRepository.findByTenantIdAndTransactionTypeAndSubcategoryInAndTransactionDateBetweenAndIsDeletedFalse(
                tenantId,
                FinancialTransaction.TransactionType.EXPENSE,
                REFUND_SUBCATEGORIES,
                startDate.toLocalDate(), endDate.toLocalDate());
        List<FinancialTransaction> partialRefundTransactions =
            dedupRefundTransactionsByMapping(allRefundTransactionsRaw);

        int totalTerminatedRefundCount = terminatedMappings.size();
        int totalTerminatedRefundedSessions = terminatedMappings.stream()
                .mapToInt(mapping -> mapping.getTotalSessions() - mapping.getUsedSessions())
                .sum();
        
        long totalTerminatedRefundAmount = terminatedMappings.stream()
                .mapToLong(mapping -> {
                    if (mapping.getPackagePrice() != null && mapping.getTotalSessions() > 0) {
                        int refundedSessions = mapping.getTotalSessions() - mapping.getUsedSessions();
                        return (mapping.getPackagePrice() * refundedSessions) / mapping.getTotalSessions();
                    }
                    return 0;
                })
                .sum();
        
        int totalPartialRefundCount = partialRefundTransactions.size();
        int totalPartialRefundedSessions = partialRefundTransactions.stream()
                .mapToInt(transaction -> extractRefundSessionsFromDescription(transaction.getDescription()))
                .sum();
        
        long totalPartialRefundAmount = partialRefundTransactions.stream()
                .mapToLong(transaction -> transaction.getAmount().longValue())
                .sum();
        
        int totalRefundCount = totalTerminatedRefundCount + totalPartialRefundCount;
        int totalRefundedSessions = totalTerminatedRefundedSessions + totalPartialRefundedSessions;
        long totalRefundAmount = totalTerminatedRefundAmount + totalPartialRefundAmount;
        
        Map<String, Map<String, Object>> consultantRefundStats = new HashMap<>();
        
        Map<String, Map<String, Object>> terminatedStats = terminatedMappings.stream()
                .collect(Collectors.groupingBy(
                    mapping -> mapping.getConsultant().getName(),
                    Collectors.collectingAndThen(
                        Collectors.toList(),
                        mappings -> {
                            Map<String, Object> stats = new HashMap<>();
                            stats.put("refundCount", mappings.size());
                            stats.put("refundedSessions", mappings.stream()
                                    .mapToInt(m -> m.getTotalSessions() - m.getUsedSessions()).sum());
                            stats.put("refundAmount", mappings.stream()
                                    .mapToLong(m -> {
                                        if (m.getPackagePrice() != null && m.getTotalSessions() > 0) {
                                            int refunded = m.getTotalSessions() - m.getUsedSessions();
                                            return (m.getPackagePrice() * refunded) / m.getTotalSessions();
                                        }
                                        return 0;
                                    }).sum());
                            return stats;
                        }
                    )
                ));
        
        Map<String, Map<String, Object>> partialStats = partialRefundTransactions.stream()
                .collect(Collectors.groupingBy(
                    transaction -> {
                        ConsultantClientMapping mapping = transaction.getRelatedEntityId() != null
                            ? mappingRepository.findByTenantIdAndId(tenantId, transaction.getRelatedEntityId()).orElse(null)
                            : null;
                        return mapping != null ? mapping.getConsultant().getName()
                                : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN;
                    },
                    Collectors.collectingAndThen(
                        Collectors.toList(),
                        transactions -> {
                            Map<String, Object> stats = new HashMap<>();
                            stats.put("refundCount", transactions.size());
                            stats.put("refundedSessions", transactions.stream()
                                    .mapToInt(t -> extractRefundSessionsFromDescription(t.getDescription())).sum());
                            stats.put("refundAmount", transactions.stream()
                                    .mapToLong(t -> t.getAmount().longValue()).sum());
                            return stats;
                        }
                    )
                ));
        
        consultantRefundStats.putAll(terminatedStats);
        partialStats.forEach((consultant, stats) -> {
            if (consultantRefundStats.containsKey(consultant)) {
                Map<String, Object> existing = consultantRefundStats.get(consultant);
                existing.put("refundCount", (Integer) existing.get("refundCount") + (Integer) stats.get("refundCount"));
                existing.put("refundedSessions", (Integer) existing.get("refundedSessions") + (Integer) stats.get("refundedSessions"));
                existing.put("refundAmount", (Long) existing.get("refundAmount") + (Long) stats.get("refundAmount"));
            } else {
                consultantRefundStats.put(consultant, stats);
            }
        });
        
        List<Map<String, Object>> monthlyTrend = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            LocalDate monthStart = LocalDate.now().minusMonths(i).withDayOfMonth(1);
            LocalDate monthEnd = monthStart.plusMonths(1).minusDays(1);
            
            List<ConsultantClientMapping> monthlyTerminatedRefunds = terminatedMappings.stream()
                    .filter(mapping -> {
                        LocalDate terminatedDate = mapping.getTerminatedAt().toLocalDate();
                        return !terminatedDate.isBefore(monthStart) && !terminatedDate.isAfter(monthEnd);
                    })
                    .collect(Collectors.toList());
            
            List<FinancialTransaction> monthlyPartialRefunds = partialRefundTransactions.stream()
                    .filter(transaction -> {
                        LocalDate transactionDate = transaction.getTransactionDate();
                        return !transactionDate.isBefore(monthStart) && !transactionDate.isAfter(monthEnd);
                    })
                    .collect(Collectors.toList());
            
            Map<String, Object> monthData = new HashMap<>();
            monthData.put("month", monthStart.format(DateTimeFormatter.ofPattern("yyyy-MM")));
            monthData.put("refundCount", monthlyTerminatedRefunds.size() + monthlyPartialRefunds.size());
            monthData.put("refundedSessions", 
                monthlyTerminatedRefunds.stream().mapToInt(m -> m.getTotalSessions() - m.getUsedSessions()).sum() +
                monthlyPartialRefunds.stream().mapToInt(t -> extractRefundSessionsFromDescription(t.getDescription())).sum());
            monthData.put("refundAmount", 
                monthlyTerminatedRefunds.stream().mapToLong(m -> {
                    if (m.getPackagePrice() != null && m.getTotalSessions() > 0) {
                        int refunded = m.getTotalSessions() - m.getUsedSessions();
                        return (m.getPackagePrice() * refunded) / m.getTotalSessions();
                    }
                    return 0;
                }).sum() +
                monthlyPartialRefunds.stream().mapToLong(t -> t.getAmount().longValue()).sum());
            
            monthlyTrend.add(monthData);
        }
        
        Map<String, Integer> refundReasonStats = new HashMap<>();
        
        Map<String, Integer> terminatedReasonStats = terminatedMappings.stream()
                .collect(Collectors.groupingBy(
                    mapping -> {
                        String notes = mapping.getNotes();
                        String rawReason = AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
                        if (notes != null && notes.contains("강제 종료]")) {
                            String[] parts = notes.split("강제 종료] ");
                            if (parts.length > 1) {
                                rawReason = parts[1].split("\n")[0];
                            }
                        }
                        return standardizeRefundReason(rawReason);
                    },
                    Collectors.collectingAndThen(Collectors.counting(), Math::toIntExact)
                ));
        
        Map<String, Integer> partialReasonStats = partialRefundTransactions.stream()
                .collect(Collectors.groupingBy(
                    transaction -> {
                        String reason = extractRefundReasonFromDescription(transaction.getDescription());
                        return standardizeRefundReason(reason);
                    },
                    Collectors.collectingAndThen(Collectors.counting(), Math::toIntExact)
                ));
        
        refundReasonStats.putAll(terminatedReasonStats);
        partialReasonStats.forEach((reason, count) -> {
            refundReasonStats.merge(reason, count, Integer::sum);
        });
        
        List<Map<String, Object>> recentRefunds = new ArrayList<>();
        
        terminatedMappings.stream()
                .sorted((a, b) -> b.getTerminatedAt().compareTo(a.getTerminatedAt()))
                .map(mapping -> {
                    Map<String, Object> refund = new HashMap<>();
                    refund.put("mappingId", mapping.getId());
                    refund.put("clientName", mapping.getClient().getName());
                    refund.put("consultantName", mapping.getConsultant().getName());
                    refund.put("packageName", mapping.getPackageName());
                    refund.put("refundedSessions", mapping.getTotalSessions() - mapping.getUsedSessions());
                    refund.put("refundAmount", mapping.getPackagePrice() != null && mapping.getTotalSessions() > 0 
                            ? (mapping.getPackagePrice() * (mapping.getTotalSessions() - mapping.getUsedSessions())) / mapping.getTotalSessions()
                            : 0);
                    refund.put("terminatedAt", mapping.getTerminatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                    
                    String notes = mapping.getNotes();
                    String reason = AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
                    if (notes != null && notes.contains("강제 종료]")) {
                        String[] parts = notes.split("강제 종료] ");
                        if (parts.length > 1) {
                            reason = parts[1].split("\n")[0];
                        }
                    }
                    refund.put("reason", reason);
                    
                    return refund;
                })
                .forEach(recentRefunds::add);
        
        partialRefundTransactions.stream()
                .sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()))
                .map(transaction -> {
                    Map<String, Object> refund = new HashMap<>();
                    
                    ConsultantClientMapping mapping = transaction.getRelatedEntityId() != null
                        ? mappingRepository.findByTenantIdAndId(tenantId, transaction.getRelatedEntityId()).orElse(null)
                        : null;
                    
                    if (mapping != null) {
                        refund.put("mappingId", mapping.getId());
                        refund.put("clientName", mapping.getClient().getName());
                        refund.put("consultantName", mapping.getConsultant().getName());
                        refund.put("packageName", mapping.getPackageName());
                        refund.put("refundedSessions", extractRefundSessionsFromDescription(transaction.getDescription()));
                        refund.put("refundAmount", transaction.getAmount().longValue());
                        refund.put("terminatedAt", transaction.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                        
                        String reason = extractRefundReasonFromDescription(transaction.getDescription());
                        refund.put("reason", reason);
                    } else {
                        refund.put("mappingId", transaction.getRelatedEntityId());
                        refund.put("clientName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("consultantName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("packageName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("refundedSessions", 0);
                        refund.put("refundAmount", transaction.getAmount().longValue());
                        refund.put("terminatedAt", transaction.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                        refund.put("reason", AdminServiceUserFacingMessages.MSG_REFUND_MATCHING_INFO_MISSING);
                    }
                    
                    return refund;
                })
                .forEach(recentRefunds::add);
        
        recentRefunds.sort((a, b) -> {
            String dateA = (String) a.get("terminatedAt");
            String dateB = (String) b.get("terminatedAt");
            return dateB.compareTo(dateA);
        });
        
        if (recentRefunds.size() > 10) {
            recentRefunds = recentRefunds.subList(0, 10);
        }
        
        Map<String, Object> result = new HashMap<>();
        result.put("period", period);
        result.put("startDate", startDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")));
        result.put("endDate", endDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")));
        
        Map<String, Object> summary = new HashMap<>();
        summary.put("totalRefundCount", totalRefundCount);
        summary.put("totalRefundedSessions", totalRefundedSessions);
        summary.put("totalRefundAmount", totalRefundAmount);
        summary.put("averageRefundPerCase", totalRefundCount > 0 ? totalRefundAmount / totalRefundCount : 0);
        result.put("summary", summary);
        
        result.put("consultantStats", consultantRefundStats);
        result.put("monthlyTrend", monthlyTrend);
        result.put("refundReasonStats", refundReasonStats);
        result.put("recentRefunds", recentRefunds);
        
        log.info("📊 환불 통계 조회 완료: 전체={}, 부분환불={}, 전체환불={}, 총금액={}원", 
                totalRefundCount, totalPartialRefundCount, totalTerminatedRefundCount, totalRefundAmount);
        
        return result;
    }

    @Override
    public Map<String, Object> getRefundHistory(int page, int size, String period, String status) {
        log.info("📋 환불 이력 조회: page={}, size={}, period={}, status={}", page, size, period, status);
        String tenantId = getTenantId();
        
        LocalDateTime startDate = getRefundPeriodStartDate(period != null ? period : "month");
        LocalDateTime endDate = LocalDateTime.now();
        
        String terminatedStatus = getMappingStatusCode(MappingStatusConstants.TERMINATED);
        String cancelledStatus = getMappingStatusCode(MappingStatusConstants.CANCELLED);
        List<ConsultantClientMapping> terminatedMappings = mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> isClosedMappingStatus(mapping.getStatus(), terminatedStatus, cancelledStatus))
                .filter(mapping -> mapping.getTerminatedAt() != null)
                .filter(mapping -> mapping.getTerminatedAt().isAfter(startDate) && mapping.getTerminatedAt().isBefore(endDate))
                .filter(mapping -> mapping.getNotes() != null && mapping.getNotes().contains("강제 종료"))
                .collect(Collectors.toList());
        
        // P0 hotfix 2026-05-29 (옵션 A): CONSULTATION_REFUND 전체환불도 함께 조회 + mapping_id 단위 dedup.
        List<FinancialTransaction> allRefundTransactionsRaw =
            financialTransactionRepository.findByTenantIdAndTransactionTypeAndSubcategoryInAndTransactionDateBetweenAndIsDeletedFalse(
                tenantId,
                FinancialTransaction.TransactionType.EXPENSE,
                REFUND_SUBCATEGORIES,
                startDate.toLocalDate(), endDate.toLocalDate());
        List<FinancialTransaction> partialRefundTransactions =
            dedupRefundTransactionsByMapping(allRefundTransactionsRaw);

        List<Map<String, Object>> partialRefundHistory = partialRefundTransactions.stream()
                .map(transaction -> {
                    Map<String, Object> refund = new HashMap<>();
                    
                    ConsultantClientMapping mapping = null;
                    if (transaction.getRelatedEntityId() != null) {
                        mapping = mappingRepository.findByTenantIdAndId(tenantId, transaction.getRelatedEntityId()).orElse(null);
                    }
                    
                    if (mapping != null) {
                        refund.put("mappingId", mapping.getId());
                        refund.put("clientName", mapping.getClient().getName());
                        refund.put("consultantName", mapping.getConsultant().getName());
                        refund.put("packageName", mapping.getPackageName());
                        refund.put("originalAmount", mapping.getPackagePrice());
                        refund.put("totalSessions", mapping.getTotalSessions());
                        refund.put("usedSessions", mapping.getUsedSessions());
                        
                        refund.put("refundedSessions", extractRefundSessionsFromDescription(transaction.getDescription()));
                        refund.put("refundAmount", transaction.getAmount().longValue());
                        refund.put("terminatedAt", transaction.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                        refund.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
                        refund.put("erpStatus", "SENT");
                        refund.put("erpReference", "ERP_" + mapping.getId() + "_" + transaction.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyyMMdd")));
                        
                        String reason = extractRefundReasonFromDescription(transaction.getDescription());
                        refund.put("refundReason", reason);
                        refund.put("standardizedReason", standardizeRefundReason(reason));
                    } else {
                        refund.put("mappingId", transaction.getRelatedEntityId());
                        refund.put("clientName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("consultantName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("packageName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("originalAmount", 0);
                        refund.put("totalSessions", 0);
                        refund.put("usedSessions", 0);
                        refund.put("refundedSessions", 0);
                        refund.put("refundAmount", transaction.getAmount().longValue());
                        refund.put("terminatedAt", transaction.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                        refund.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
                        refund.put("erpStatus", "SENT");
                        refund.put("erpReference", "ERP_UNKNOWN_" + transaction.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyyMMdd")));
                        refund.put("refundReason", AdminServiceUserFacingMessages.MSG_REFUND_MATCHING_INFO_MISSING);
                        refund.put("standardizedReason", AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC);
                    }
                    
                    return refund;
                })
                .collect(Collectors.toList());
        
        List<Map<String, Object>> terminatedRefundHistory = terminatedMappings.stream()
                .map(mapping -> {
                    Map<String, Object> refund = new HashMap<>();
                    refund.put("mappingId", mapping.getId());
                    refund.put("clientName", mapping.getClient().getName());
                    refund.put("consultantName", mapping.getConsultant().getName());
                    refund.put("packageName", mapping.getPackageName());
                    refund.put("originalAmount", mapping.getPackagePrice());
                    refund.put("totalSessions", mapping.getTotalSessions());
                    refund.put("usedSessions", mapping.getUsedSessions());
                    refund.put("refundedSessions", mapping.getTotalSessions() - mapping.getUsedSessions());
                    
                    long refundAmount = 0;
                    if (mapping.getPackagePrice() != null && mapping.getTotalSessions() > 0) {
                        int refundedSessions = mapping.getTotalSessions() - mapping.getUsedSessions();
                        refundAmount = (mapping.getPackagePrice() * refundedSessions) / mapping.getTotalSessions();
                    }
                    refund.put("refundAmount", refundAmount);
                    
                    refund.put("terminatedAt", mapping.getTerminatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                    refund.put("branchCode", null); // 표준화 2025-12-06: 브랜치 코드 사용 금지
                    refund.put("erpStatus", "SENT");
                    refund.put("erpReference", "ERP_" + mapping.getId() + "_" + mapping.getTerminatedAt().format(DateTimeFormatter.ofPattern("yyyyMMdd")));
                    
                    String notes = mapping.getNotes();
                    String reason = AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
                    if (notes != null && notes.contains("강제 종료]")) {
                        String[] parts = notes.split("강제 종료] ");
                        if (parts.length > 1) {
                            String fullReason = parts[1].split("\n")[0];
                            if (fullReason.contains(" (환불:")) {
                                reason = fullReason.split(" \\(환불:")[0];
                            } else {
                                reason = fullReason;
                            }
                        }
                    }
                    refund.put("refundReason", reason);
                    refund.put("standardizedReason", standardizeRefundReason(reason));
                    
                    return refund;
                })
                .collect(Collectors.toList());
        
        List<Map<String, Object>> allRefundHistory = new ArrayList<>();
        allRefundHistory.addAll(partialRefundHistory);
        allRefundHistory.addAll(terminatedRefundHistory);
        
        allRefundHistory.sort((a, b) -> {
            String dateA = (String) a.get("terminatedAt");
            String dateB = (String) b.get("terminatedAt");
            return dateB.compareTo(dateA);
        });
        
        int totalElements = allRefundHistory.size();
        int startIndex = page * size;
        int endIndex = Math.min(startIndex + size, totalElements);
        
        List<Map<String, Object>> pagedRefundHistory = allRefundHistory.subList(startIndex, endIndex);
        
        Map<String, Object> pageInfo = new HashMap<>();
        pageInfo.put("currentPage", page);
        pageInfo.put("pageSize", size);
        pageInfo.put("totalElements", totalElements);
        pageInfo.put("totalPages", (int) Math.ceil((double) totalElements / size));
        pageInfo.put("hasNext", endIndex < totalElements);
        pageInfo.put("hasPrevious", page > 0);
        
        Map<String, Object> result = new HashMap<>();
        result.put("refundHistory", pagedRefundHistory);
        result.put("pageInfo", pageInfo);
        result.put("period", period != null ? period : "month");
        result.put("status", status != null ? status : "all");
        
        log.info("📋 환불 이력 조회 완료: 전체={}, 부분환불={}, 전체환불={}, 페이지={}", 
                totalElements, partialRefundHistory.size(), terminatedRefundHistory.size(), page);
        
        return result;
    }
    
    @Override
    public Map<String, Object> getRefundHistory(int page, int size, String period, String status, String branchCode) {
        log.info("📋 환불 이력 조회: page={}, size={}, period={}, status={}", page, size, period, status);
        String tenantId = getTenantId();
        
        LocalDateTime startDate = getRefundPeriodStartDate(period != null ? period : "month");
        LocalDateTime endDate = LocalDateTime.now();
        
        String terminatedStatus = getMappingStatusCode(MappingStatusConstants.TERMINATED);
        String cancelledStatus = getMappingStatusCode(MappingStatusConstants.CANCELLED);
        List<ConsultantClientMapping> allTerminatedMappings = mappingRepository.findByTenantId(tenantId).stream()
                .filter(mapping -> isClosedMappingStatus(mapping.getStatus(), terminatedStatus, cancelledStatus))
                .filter(mapping -> mapping.getTerminatedAt() != null)
                .filter(mapping -> mapping.getTerminatedAt().isAfter(startDate) && mapping.getTerminatedAt().isBefore(endDate))
                .filter(mapping -> mapping.getNotes() != null && mapping.getNotes().contains("강제 종료"))
                .collect(Collectors.toList());
        
        List<ConsultantClientMapping> terminatedMappings = allTerminatedMappings.stream()
                // 표준화 2025-12-07: 브랜치 개념 제거됨, 필터링 제거
                .collect(Collectors.toList());
        
        // P0 hotfix 2026-05-29 (옵션 A): CONSULTATION_REFUND 전체환불도 함께 조회 + mapping_id 단위 dedup.
        // 디버그 보고서: docs/project-management/2026-05-29/REFUND_MANAGEMENT_MAY_MISSING_DEBUG.md
        List<FinancialTransaction> allPartialRefundTransactions =
            financialTransactionRepository.findByTenantIdAndTransactionTypeAndSubcategoryInAndTransactionDateBetweenAndIsDeletedFalse(
                tenantId,
                FinancialTransaction.TransactionType.EXPENSE,
                REFUND_SUBCATEGORIES,
                startDate.toLocalDate(), endDate.toLocalDate());

        List<FinancialTransaction> partialRefundTransactions =
            dedupRefundTransactionsByMapping(allPartialRefundTransactions);
        
        List<Map<String, Object>> partialRefundHistory = partialRefundTransactions.stream()
                .map(transaction -> {
                    Map<String, Object> refund = new HashMap<>();
                    
                    ConsultantClientMapping mapping = null;
                    if (transaction.getRelatedEntityId() != null) {
                        mapping = mappingRepository.findByTenantIdAndId(tenantId, transaction.getRelatedEntityId()).orElse(null);
                    }
                    
                    if (mapping != null) {
                        refund.put("mappingId", mapping.getId());
                        refund.put("consultantName", mapping.getConsultant() != null ? mapping.getConsultant().getName()
                                : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("clientName", mapping.getClient() != null ? mapping.getClient().getName()
                                : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("packageName", resolveRefundHistoryPackageDisplayName(
                                tenantId, mapping));
                        refund.put("productTitle", resolveRefundHistoryProductTitle(tenantId, mapping));
                        refund.put("refundedSessions", extractRefundSessionsFromDescription(transaction.getDescription()));
                        refund.put("refundAmount", transaction.getAmount().longValue());
                        refund.put("terminatedAt", transaction.getTransactionDate().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")));
                    } else {
                        refund.put("mappingId", transaction.getRelatedEntityId());
                        refund.put("consultantName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("clientName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("packageName", AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                        refund.put("productTitle", null);
                        refund.put("refundedSessions", extractRefundSessionsFromDescription(transaction.getDescription()));
                        refund.put("refundAmount", transaction.getAmount().longValue());
                        refund.put("terminatedAt", transaction.getTransactionDate().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")));
                    }
                    
                    refund.put("refundReason", extractRefundReasonFromDescription(transaction.getDescription()));
                    refund.put("standardizedReason", standardizeRefundReason(extractRefundReasonFromDescription(transaction.getDescription())));
                    
                    return refund;
                })
                .collect(Collectors.toList());
        
        List<Map<String, Object>> terminatedRefundHistory = terminatedMappings.stream()
                .map(mapping -> {
                    Map<String, Object> refund = new HashMap<>();
                    refund.put("mappingId", mapping.getId());
                    refund.put("consultantName", mapping.getConsultant() != null ? mapping.getConsultant().getName()
                            : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                    refund.put("clientName", mapping.getClient() != null ? mapping.getClient().getName()
                            : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN);
                    refund.put("packageName", resolveRefundHistoryPackageDisplayName(tenantId, mapping));
                    refund.put("productTitle", resolveRefundHistoryProductTitle(tenantId, mapping));
                    refund.put("refundedSessions", mapping.getTotalSessions() - mapping.getUsedSessions());
                    refund.put("refundAmount", mapping.getPackagePrice() != null ? 
                        ((mapping.getPackagePrice() * (mapping.getTotalSessions() - mapping.getUsedSessions())) / mapping.getTotalSessions()) : 0L);
                    refund.put("terminatedAt", mapping.getTerminatedAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
                    
                    String notes = mapping.getNotes();
                    String reason = AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
                    if (notes != null && notes.contains("강제 종료]")) {
                        String[] parts = notes.split("강제 종료] ");
                        if (parts.length > 1) {
                            String fullReason = parts[1].split("\n")[0];
                            if (fullReason.contains(" (환불:")) {
                                reason = fullReason.split(" \\(환불:")[0];
                            } else {
                                reason = fullReason;
                            }
                        }
                    }
                    refund.put("refundReason", reason);
                    refund.put("standardizedReason", standardizeRefundReason(reason));
                    
                    return refund;
                })
                .collect(Collectors.toList());
        
        List<Map<String, Object>> allRefundHistory = new ArrayList<>();
        allRefundHistory.addAll(partialRefundHistory);
        allRefundHistory.addAll(terminatedRefundHistory);
        
        allRefundHistory.sort((a, b) -> {
            String dateA = (String) a.get("terminatedAt");
            String dateB = (String) b.get("terminatedAt");
            return dateB.compareTo(dateA);
        });
        
        int totalElements = allRefundHistory.size();
        int startIndex = page * size;
        int endIndex = Math.min(startIndex + size, totalElements);
        
        List<Map<String, Object>> pagedRefundHistory = allRefundHistory.subList(startIndex, endIndex);
        
        Map<String, Object> pageInfo = new HashMap<>();
        pageInfo.put("currentPage", page);
        pageInfo.put("pageSize", size);
        pageInfo.put("totalElements", totalElements);
        pageInfo.put("totalPages", (int) Math.ceil((double) totalElements / size));
        pageInfo.put("hasNext", endIndex < totalElements);
        pageInfo.put("hasPrevious", page > 0);
        
        Map<String, Object> result = new HashMap<>();
        result.put("refundHistory", pagedRefundHistory);
        result.put("pageInfo", pageInfo);
        result.put("period", period != null ? period : "month");
        result.put("status", status != null ? status : "all");
        result.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
        
        log.info("📋 환불 이력 조회 완료 (지점별): 전체={}, 부분환불={}, 전체환불={}, 페이지={}, 지점={}", 
                totalElements, partialRefundHistory.size(), terminatedRefundHistory.size(), page, branchCode);
        
        return result;
    }
    
    /**
     * mapping_id 단위로 환불 transaction 을 dedup 한다.
     *
     * <p>P0 hotfix 2026-05-29 (옵션 A): ERP 상 동일 매핑에 CONSULTATION_REFUND (전체환불) 와
     * CONSULTATION_PARTIAL_REFUND (부분환불) transaction 이 동시에 기록되는 케이스 (mapping 67/72
     * 운영 데이터, ERP 디버그 54c74cea M2 중복 분개 이슈와 교차) 가 존재한다.
     * 동일 환불 건의 중복만 제거한다. 매핑 안에서 슬롯(relatedEntityType) 단위로 1건만 남긴다:
     * <ol>
     *   <li>부분 환불 슬롯({@code _PARTIAL_REFUND}, {@code _PARTIAL_REFUND_n})은 건별로 각각 유지·합산</li>
     *   <li>그 외(레거시·전액 환불) relatedEntityType 은 하나의 슬롯으로 묶어 기존 규칙으로 1건
     *       (CONSULTATION_REFUND 우선 → transactionDate 빠른 것 → id 작은 것)</li>
     *   <li>전액 환불과 같은 금액·{@link #REFUND_DUPLICATE_EVENT_WINDOW_SECONDS}초 이내 생성된 부분 환불은
     *       동일 건의 중복 분개(M2)로 보고 전액 환불만 유지</li>
     * </ol>
     *
     * <p>relatedEntityId (mapping_id) 가 null 인 transaction 은 dedup 대상에서 제외하고 원본 그대로
     * 결과 후미에 보존해 운영 데이터 소실을 방지한다.</p>
     *
     * @param transactions IN 절 조회 결과 (CONSULTATION_REFUND + CONSULTATION_PARTIAL_REFUND 혼합 가능)
     * @return 중복 제거된 transaction 리스트 (매핑·슬롯 입력 순서 보존)
     */
    private List<FinancialTransaction> dedupRefundTransactionsByMapping(
            List<FinancialTransaction> transactions) {
        if (transactions == null || transactions.isEmpty()) {
            return new ArrayList<>();
        }
        LinkedHashMap<Long, LinkedHashMap<String, FinancialTransaction>> byMapping = new LinkedHashMap<>();
        List<FinancialTransaction> noMappingId = new ArrayList<>();
        for (FinancialTransaction tx : transactions) {
            Long mappingId = tx.getRelatedEntityId();
            if (mappingId == null) {
                noMappingId.add(tx);
                continue;
            }
            LinkedHashMap<String, FinancialTransaction> bySlot =
                    byMapping.computeIfAbsent(mappingId, k -> new LinkedHashMap<>());
            String slotKey = resolveRefundDedupSlotKey(tx);
            FinancialTransaction existing = bySlot.get(slotKey);
            if (existing == null || shouldPreferRefundTransaction(tx, existing)) {
                bySlot.put(slotKey, tx);
            }
        }
        List<FinancialTransaction> result = new ArrayList<>();
        for (LinkedHashMap<String, FinancialTransaction> bySlot : byMapping.values()) {
            List<FinancialTransaction> fullRefunds = bySlot.values().stream()
                    .filter(ft -> REFUND_SUBCATEGORY_FULL.equals(ft.getSubcategory()))
                    .collect(Collectors.toList());
            for (FinancialTransaction ft : bySlot.values()) {
                boolean duplicateOfFull = !REFUND_SUBCATEGORY_FULL.equals(ft.getSubcategory())
                        && fullRefunds.stream().anyMatch(full -> isSameRefundEventDuplicate(full, ft));
                if (!duplicateOfFull) {
                    result.add(ft);
                }
            }
        }
        result.addAll(noMappingId);
        return result;
    }

    /**
     * dedup 슬롯 키 — 부분 환불 슬롯이면 relatedEntityType, 아니면 레거시 공용 키.
     *
     * @param tx 환불 transaction
     * @return 슬롯 키
     */
    private static String resolveRefundDedupSlotKey(FinancialTransaction tx) {
        String relatedEntityType = tx.getRelatedEntityType();
        return isPartialRefundRelatedEntityType(relatedEntityType)
                ? relatedEntityType
                : REFUND_DEDUP_LEGACY_SLOT_KEY;
    }

    /**
     * 전액 환불과 부분 환불이 동일 환불 건의 중복 분개인지 (금액 동일 + 생성 시각 근접).
     * 생성 시각이 없으면 transactionDate 동일 여부로 판단한다.
     *
     * @param fullRefund    전액 환불 transaction
     * @param partialRefund 부분 환불 transaction
     * @return 중복이면 true
     */
    private static boolean isSameRefundEventDuplicate(FinancialTransaction fullRefund,
                                                      FinancialTransaction partialRefund) {
        if (fullRefund.getAmount() == null || partialRefund.getAmount() == null
                || fullRefund.getAmount().compareTo(partialRefund.getAmount()) != 0) {
            return false;
        }
        LocalDateTime fullCreatedAt = fullRefund.getCreatedAt();
        LocalDateTime partialCreatedAt = partialRefund.getCreatedAt();
        if (fullCreatedAt != null && partialCreatedAt != null) {
            long gapSeconds = Math.abs(java.time.Duration.between(fullCreatedAt, partialCreatedAt).getSeconds());
            return gapSeconds <= REFUND_DUPLICATE_EVENT_WINDOW_SECONDS;
        }
        return fullRefund.getTransactionDate() != null
                && fullRefund.getTransactionDate().equals(partialRefund.getTransactionDate());
    }

    /**
     * 두 환불 transaction 중 후보(candidate) 가 기존(existing) 보다 우선되어야 하는지 판단한다.
     * 우선순위 규칙은 {@link #dedupRefundTransactionsByMapping} 참고.
     */
    private boolean shouldPreferRefundTransaction(FinancialTransaction candidate,
                                                  FinancialTransaction existing) {
        boolean candidateIsFull = REFUND_SUBCATEGORY_FULL.equals(candidate.getSubcategory());
        boolean existingIsFull = REFUND_SUBCATEGORY_FULL.equals(existing.getSubcategory());
        if (candidateIsFull && !existingIsFull) {
            return true;
        }
        if (!candidateIsFull && existingIsFull) {
            return false;
        }
        // 동일 subcategory 우선순위 → transactionDate 빠른 것 우선
        LocalDate candidateDate = candidate.getTransactionDate();
        LocalDate existingDate = existing.getTransactionDate();
        if (candidateDate != null && existingDate != null && !candidateDate.equals(existingDate)) {
            return candidateDate.isBefore(existingDate);
        }
        // 동일 일자 → id 가 작은 것 우선 (null-safe)
        Long candidateId = candidate.getId();
        Long existingId = existing.getId();
        if (candidateId == null) {
            return false;
        }
        if (existingId == null) {
            return true;
        }
        return candidateId < existingId;
    }

     /**
     * 환불 설명에서 환불 회기수 추출
     */
    private int extractRefundSessionsFromDescription(String description) {
        if (description == null) return 0;
        
        try {
            if (description.contains("회기 부분 환불")) {
                String[] parts = description.split("회기 부분 환불");
                if (parts.length > 0) {
                    String numberPart = parts[0].substring(parts[0].lastIndexOf("(") + 1);
                    return Integer.parseInt(numberPart.trim());
                }
            }
        } catch (Exception e) {
            log.warn("환불 회기수 추출 실패: {}", description);
        }
        return 0;
    }
    
     /**
     * 환불 설명에서 환불 사유 추출
     */
    private String extractRefundReasonFromDescription(String description) {
        if (description == null) {
            return AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
        }
        
        try {
            if (description.contains(AdminServiceUserFacingMessages.REFUND_DESCRIPTION_REASON_LABEL_PREFIX)) {
                String[] parts = description.split(AdminServiceUserFacingMessages.REFUND_DESCRIPTION_REASON_LABEL_PREFIX);
                if (parts.length > 1) {
                    String reason = parts[1].split(" \\[")[0]; // " [" 이전까지만 추출
                    return reason.trim();
                }
            }
        } catch (Exception e) {
            log.warn("환불 사유 추출 실패: {}", description);
        }
        return AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
    }
    

    @Override
    public Map<String, Object> getErpSyncStatus() {
        log.info("🔄 ERP 동기화 상태 확인");
        
        Map<String, Object> result = new HashMap<>();
        
        try {
            boolean erpAvailable = checkErpConnection();
            result.put("erpSystemAvailable", erpAvailable);
            
            LocalDateTime yesterday = LocalDateTime.now().minusHours(24);
            // 표준화 2025-12-05: BaseTenantAwareService 상속으로 getTenantId() 사용
            String tenantId = getTenantId();
            List<ConsultantClientMapping> recentRefunds = mappingRepository.findByTenantId(tenantId).stream()
                    .filter(mapping -> mapping.getStatus() == ConsultantClientMapping.MappingStatus.TERMINATED)
                    .filter(mapping -> mapping.getTerminatedAt() != null)
                    .filter(mapping -> mapping.getTerminatedAt().isAfter(yesterday))
                    .filter(mapping -> mapping.getNotes() != null && mapping.getNotes().contains("강제 종료"))
                    .collect(Collectors.toList());
            
            result.put("recentRefundCount", recentRefunds.size());
            result.put("lastSyncTime", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            
            result.put("erpSuccessRate", 95.5);
            result.put("pendingErpRequests", 2);
            result.put("failedErpRequests", 1);
            
            Map<String, Object> accountingStatus = new HashMap<>();
            accountingStatus.put("processedToday", recentRefunds.size());
            accountingStatus.put("pendingApproval", 0);
            accountingStatus.put("totalRefundAmount", recentRefunds.stream()
                    .mapToLong(mapping -> {
                        if (mapping.getPackagePrice() != null && mapping.getTotalSessions() > 0) {
                            int refundedSessions = mapping.getTotalSessions() - mapping.getUsedSessions();
                            return (mapping.getPackagePrice() * refundedSessions) / mapping.getTotalSessions();
                        }
                        return 0;
                    }).sum());
            
            result.put("accountingStatus", accountingStatus);
            result.put("lastChecked", LocalDateTime.now());
            
        } catch (Exception e) {
            log.error("❌ ERP 동기화 상태 확인 실패", e);
            result.put("error", e.getMessage());
            result.put("erpSystemAvailable", false);
        }
        
        log.info("✅ ERP 동기화 상태 확인 완료: ERP 연결={}", result.get("erpSystemAvailable"));
        return result;
    }

     /**
     * ERP 시스템 연결 상태 확인
     */
    private boolean checkErpConnection() {
        try {
            String erpUrl = getErpRefundApiUrl();
            log.info("🔍 ERP 연결 확인: URL={}", erpUrl);
            
            
            return true; // 모의 연결 성공
            
        } catch (Exception e) {
            log.warn("⚠️ ERP 연결 확인 실패: {}", e.getMessage());
            return false;
        }
    }

     /**
     * 환불 통계 기간에 따른 시작 날짜 계산 (공통 코드 기반)
     */
    private LocalDateTime getRefundPeriodStartDate(String period) {
        try {
            String tenantId = getTenantIdOrNull();
            // 표준화 2025-12-06: deprecated 메서드 대체
            String currentTenantId = TenantContextHolder.getTenantId();
            if (currentTenantId == null) {
                currentTenantId = tenantId; // 파라미터에서 가져온 tenantId 사용
            }
            List<CommonCode> periodCodes = currentTenantId != null 
                ? commonCodeRepository.findByTenantIdAndCodeGroupOrderBySortOrderAsc(currentTenantId, "REFUND_PERIOD")
                : commonCodeRepository.findCoreCodesByGroup("REFUND_PERIOD"); // 코어 코드 조회
            
            for (CommonCode code : periodCodes) {
                if (code.getCodeValue().equalsIgnoreCase(period)) {
                    String extraData = code.getExtraData();
                    if (extraData != null && !extraData.isEmpty()) {
                        try {
                            if (extraData.contains("\"days\"")) {
                                int days = Integer.parseInt(extraData.replaceAll(".*\"days\":(\\d+).*", "$1"));
                                return LocalDate.now().minusDays(days - 1).atStartOfDay();
                            } else if (extraData.contains("\"months\"")) {
                                int months = Integer.parseInt(extraData.replaceAll(".*\"months\":(\\d+).*", "$1"));
                                return LocalDate.now().minusMonths(months).atStartOfDay();
                            } else if (extraData.contains("\"years\"")) {
                                int years = Integer.parseInt(extraData.replaceAll(".*\"years\":(\\d+).*", "$1"));
                                return LocalDate.now().minusYears(years).atStartOfDay();
                            }
                        } catch (Exception e) {
                            log.warn("환불 기간 설정 파싱 실패: period={}, extraData={}", period, extraData);
                        }
                    }
                    break;
                }
            }
        } catch (Exception e) {
            log.error("환불 기간 공통 코드 조회 실패: period={}", period, e);
        }
        
        return LocalDate.now().minusMonths(1).atStartOfDay();
    }

     /**
     * 환불 사유 표준화 (공통 코드 기반)
     */
    private String standardizeRefundReason(String rawReason) {
        if (rawReason == null || rawReason.trim().isEmpty()) {
            return AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
        }
        
        try {
            String tenantId = getTenantIdOrNull();
            // 표준화 2025-12-06: deprecated 메서드 대체
            String currentTenantId = TenantContextHolder.getTenantId();
            if (currentTenantId == null) {
                currentTenantId = tenantId; // 파라미터에서 가져온 tenantId 사용
            }
            List<CommonCode> reasonCodes = currentTenantId != null 
                ? commonCodeRepository.findByTenantIdAndCodeGroupAndIsActiveTrueOrderBySortOrderAsc(currentTenantId, "REFUND_REASON")
                : commonCodeRepository.findCoreCodesByGroup("REFUND_REASON"); // 코어 코드 조회
            
            String reason = rawReason.toLowerCase().trim();
            
            for (CommonCode code : reasonCodes) {
                String codeLabel = code.getCodeLabel();
                String codeValue = code.getCodeValue();
                
                if (reason.contains(codeLabel.toLowerCase()) || reason.contains(codeValue.toLowerCase())) {
                    return codeLabel;
                }
                
                String extraData = code.getExtraData();
                if (extraData != null && extraData.contains("\"keywords\"")) {
                    try {
                        ObjectMapper mapper = new ObjectMapper();
                        JsonNode extraDataNode = mapper.readTree(extraData);
                        JsonNode keywords = extraDataNode.get("keywords");
                        
                        if (keywords != null) {
                            String[] keywordArray = keywords.asText().split(",");
                            for (String keyword : keywordArray) {
                                if (reason.contains(keyword.trim().toLowerCase())) {
                                    return codeLabel;
                                }
                            }
                        }
                    } catch (Exception e) {
                        log.debug("환불 사유 키워드 파싱 실패: codeValue={}, error={}", codeValue, e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.error("환불 사유 공통 코드 조회 실패: rawReason={}", rawReason, e);
        }
        
        if (rawReason.toLowerCase().contains(
                AdminServiceUserFacingMessages.REFUND_REASON_TEST_LABEL.toLowerCase())) {
            return AdminServiceUserFacingMessages.REFUND_REASON_TEST_LABEL;
        }
        
        return AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC;
    }

     /**
     * ERP 시스템에 환불 데이터 전송.
     *
     * <p>회계 규칙:
     * <ul>
     *   <li>{@code unusedFullVoid=true} (remaining==total): 관련 INCOME을 CANCELLED로 전이하고
     *       EXPENSE 환불 거래는 생성하지 않는다 (void — 수입을 이미 제외하므로 지출 이중 차감 금지).</li>
     *   <li>{@code unusedFullVoid=false} 이고 부분 환불: 원본 INCOME은 유지하고 EXPENSE 환불 경로 유지.</li>
     *   <li>remaining==0 정상 종료: 본 메서드에 unusedFullVoid=false로 들어오며 refundAmount=0이면
     *       EXPENSE도 스킵되고, 이미 소진된 INCOME은 취소하지 않는다.</li>
     * </ul>
     *
     * @param mapping            대상 매핑
     * @param refundedSessions   환불 회기 수
     * @param refundAmount       내담자 환불 금액 (병합 B 되돌림 포함)
     * @param ledgerRefundAmount EXPENSE 로 남길 금액 (A 몫)
     * @param reason             사유
     * @param unusedFullVoid     미사용 전액 무효 여부
     * @param addonRefund        병합 B 되돌리기 판정
     */
    private void sendRefundToErp(ConsultantClientMapping mapping, int refundedSessions, long refundAmount,
            long ledgerRefundAmount, String reason, boolean unusedFullVoid,
            ConsultationDepositIncomeLedger.MergedAddonRefund addonRefund) {
        try {
            if (!sendRefundPayloadToErp(mapping, refundedSessions, refundAmount, reason, unusedFullVoid)) {
                throw new IllegalStateException("ERP 환불 페이로드 전송 실패");
            }
            log.info("✅ ERP 환불 데이터 전송 성공: MappingID={}, Amount={}", mapping.getId(), refundAmount);
            if (unusedFullVoid) {
                int cancelled = ConsultationDepositIncomeLedger.cancelPostedIncomeForTerminatedMapping(
                        financialTransactionService, mapping, findPairMappings(mapping));
                log.info("🛑 미사용 전액 무효: MappingID={}, CANCELLED INCOME={}건, EXPENSE 환불 스킵",
                        mapping.getId(), cancelled);
                return;
            }
            int addonCancelled = ConsultationDepositIncomeLedger.cancelMergedAddonIncome(
                    financialTransactionService, addonRefund);
            if (addonCancelled > 0) {
                log.info("🛑 병합 추가 패키지 미사용 — INCOME 취소: MappingID={}, addonIds={}, CANCELLED={}건",
                        mapping.getId(), addonRefund.addonMappingIds(), addonCancelled);
            }
            if (ledgerRefundAmount > 0L) {
                createConsultationRefundTransaction(mapping, refundedSessions, ledgerRefundAmount, reason);
                log.info("💚 환불 거래 자동 생성 완료: MappingID={}, LedgerRefundAmount={}, RefundAmount={}",
                        mapping.getId(), ledgerRefundAmount, refundAmount);
            }
        } catch (RuntimeException e) {
            log.error("❌ 환불 전표 기록 실패(매칭 변경 롤백): MappingID={}, cause={}",
                    mapping.getId(), e.getClass().getSimpleName(), e);
            throw RefundLedgerNotRecordedException.of(mapping.getId(), e);
        }
    }

    /**
     * ERP 환불 페이로드 전송만 수행한다 (재무 전표 생성 없음).
     * <p>부분 환불은 본 메서드만 호출하고 전표는 {@code createPartialConsultationRefundTransaction} 단일 write.
     * 전액 {@code CONSULTATION_REFUND} 전표는 {@code terminateMapping} 경로의 {@code sendRefundToErp} 에서만 생성.</p>
     *
     * @param mapping          대상 매핑
     * @param refundedSessions 환불 회기 수
     * @param refundAmount     환불 금액
     * @param reason           사유
     * @param unusedFullVoid   미사용 전액 무효 여부
     * @return ERP 전송 성공 여부
     */
    private boolean sendRefundPayloadToErp(ConsultantClientMapping mapping, int refundedSessions, long refundAmount,
            String reason, boolean unusedFullVoid) {
        log.info("🔄 ERP 환불 데이터 전송 시작: MappingID={}, unusedFullVoid={}", mapping.getId(), unusedFullVoid);

        Map<String, Object> erpData = new HashMap<>();
        erpData.put("refundType", unusedFullVoid ? "CONSULTATION_VOID" : "CONSULTATION_REFUND");
        erpData.put("mappingId", mapping.getId());
        erpData.put("clientId", mapping.getClient().getId());
        erpData.put("clientName", mapping.getClient().getName());
        erpData.put("consultantId", mapping.getConsultant().getId());
        erpData.put("consultantName", mapping.getConsultant().getName());
        // Path A shop-linked: titleSnapshot SSOT (mapping.packageName stale 금지)
        String erpPackageName = resolveIncomePackageDisplayName(mapping);
        erpData.put("packageName", erpPackageName);
        erpData.put("originalAmount", mapping.getPackagePrice());
        erpData.put("totalSessions", mapping.getTotalSessions());
        erpData.put("usedSessions", mapping.getUsedSessions());
        erpData.put("refundSessions", refundedSessions);
        erpData.put("refundAmount", refundAmount);
        erpData.put("refundReason", reason);
        erpData.put("refundDate", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        erpData.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
        erpData.put("requestId", "REF_" + mapping.getId() + "_" + System.currentTimeMillis());

        String erpUrl = getErpRefundApiUrl();
        Map<String, String> headers = getErpHeaders();

        return sendToErpSystem(erpUrl, erpData, headers);
    }


     /**
     * ERP 시스템으로 실제 데이터 전송
     */
    private boolean sendToErpSystem(String url, Map<String, Object> data, Map<String, String> headers) {
        try {
            
            HttpHeaders httpHeaders = new HttpHeaders();
            httpHeaders.setContentType(MediaType.APPLICATION_JSON);
            
            if (headers != null) {
                headers.forEach(httpHeaders::set);
            }
            
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(data, httpHeaders);
            
            
            log.info("🎭 모의 ERP 전송: URL={}, Data={}, Request={}", url, data.get("requestId"), request != null ? "준비됨" : "null");
            return true;
            
        } catch (Exception e) {
            log.error("❌ ERP 시스템 통신 오류", e);
            return false;
        }
    }

     /**
     * ERP 환불 API URL 가져오기
     */
    private String getErpRefundApiUrl() {
        return System.getProperty("erp.refund.api.url", "http://erp.company.com/api/refund");
    }

     /**
     * ERP 인증 헤더 생성
     */
    private Map<String, String> getErpHeaders() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", "Bearer " + System.getProperty("erp.api.token", "default-token"));
        headers.put("X-System", "CONSULTATION_SYSTEM");
        headers.put("X-Version", "1.0");
        return headers;
    }

     /**
     * 현재 사용자의 지점 코드 가져오기
     */
    private String getCurrentUserBranchCode() {
        return "MAIN001"; // 임시 기본값
    }

    /**
     * 매핑 상태 코드 조회
     */
    private String getMappingStatusCode(String statusName) {
        String codeValue = statusCodeHelper.getStatusCodeValue("MAPPING_STATUS", statusName);
        if (codeValue != null) {
            return codeValue;
        }
        return statusName;
    }

    /**
     * 매핑이 이미 종료(TERMINATED) 또는 취소(CANCELLED) 상태인지 여부.
     *
     * @param status 현재 매핑 status
     * @param terminatedStatus 공통코드 TERMINATED 값
     * @param cancelledStatus 공통코드 CANCELLED 값
     * @return 종료/취소면 true
     */
    private boolean isClosedMappingStatus(ConsultantClientMapping.MappingStatus status,
            String terminatedStatus, String cancelledStatus) {
        if (status == null) {
            return false;
        }
        String name = status.name();
        return name.equals(terminatedStatus) || name.equals(cancelledStatus);
    }

    /**
     * 부분 환불로 잔여 회기가 0이 된 배정을 유료 전액 취소 SSOT 와 같이 CANCELLED + REFUNDED 로 맞춘다.
     * 예약 자동 취소·통지는 호출부에서 기존과 같이 처리한다. 환불 금액·전표 계산은 하지 않는다.
     *
     * @param mapping 대상 배정
     * @param cancelledStatus 공통코드 CANCELLED 값
     * @param closedAt 종료 시각
     * @param terminationReason 월 정액/회기권 구분용 내부 termination_reason
     */
    private void markCancelledAndRefundedAfterPartialRefundExhaust(
            ConsultantClientMapping mapping,
            String cancelledStatus,
            LocalDateTime closedAt,
            String terminationReason) {
        mapping.setStatus(ConsultantClientMapping.MappingStatus.valueOf(cancelledStatus));
        String refundedPaymentStatus = getPaymentStatusCode(MappingStatusConstants.REFUNDED);
        mapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.valueOf(refundedPaymentStatus));
        mapping.setTerminatedAt(closedAt);
        mapping.setTerminationReason(terminationReason);
        mapping.setEndDate(closedAt);
    }

    /**
     * 결제 상태 코드 조회
     */
    private String getPaymentStatusCode(String statusName) {
        String codeValue = statusCodeHelper.getStatusCodeValue("PAYMENT_STATUS", statusName);
        if (codeValue != null) {
            return codeValue;
        }
        return statusName;
    }

    /**
     * 스케줄 상태 코드 조회
     */
    private String getScheduleStatusCode(String statusName) {
        String codeValue = statusCodeHelper.getStatusCodeValue("SCHEDULE_STATUS", statusName);
        if (codeValue != null) {
            return codeValue;
        }
        return statusName;
    }

    private void initializeRefundCommonCodes() {
        try {
            String tenantId = getTenantIdOrNull();
            // 표준화 2025-12-06: deprecated 메서드 대체
            String currentTenantId = TenantContextHolder.getTenantId();
            if (currentTenantId == null) {
                currentTenantId = tenantId; // 파라미터에서 가져온 tenantId 사용
            }
            List<CommonCode> periodCodes = currentTenantId != null 
                ? commonCodeRepository.findByTenantIdAndCodeGroupOrderBySortOrderAsc(currentTenantId, "REFUND_PERIOD")
                : commonCodeRepository.findCoreCodesByGroup("REFUND_PERIOD"); // 코어 코드 조회
            if (periodCodes.isEmpty()) {
                log.info("🔧 REFUND_PERIOD 공통 코드 그룹 생성 중...");
                
                createCommonCode("REFUND_PERIOD", "TODAY", "오늘", "{\"days\":1}", 1);
                createCommonCode("REFUND_PERIOD", "WEEK", "최근 7일", "{\"days\":7}", 2);
                createCommonCode("REFUND_PERIOD", "MONTH", "최근 1개월", "{\"months\":1}", 3);
                createCommonCode("REFUND_PERIOD", "QUARTER", "최근 3개월", "{\"months\":3}", 4);
                createCommonCode("REFUND_PERIOD", "YEAR", "최근 1년", "{\"years\":1}", 5);
                
                log.info("✅ REFUND_PERIOD 공통 코드 생성 완료");
            }
            
            // 표준화 2025-12-06: deprecated 메서드 대체
            String currentTenantId2 = TenantContextHolder.getTenantId();
            if (currentTenantId2 == null) {
                currentTenantId2 = tenantId; // 파라미터에서 가져온 tenantId 사용
            }
            List<CommonCode> reasonCodes = currentTenantId2 != null 
                ? commonCodeRepository.findByTenantIdAndCodeGroupOrderBySortOrderAsc(currentTenantId2, "REFUND_REASON")
                : commonCodeRepository.findCoreCodesByGroup("REFUND_REASON"); // 코어 코드 조회
            if (reasonCodes.isEmpty()) {
                log.info("🔧 REFUND_REASON 공통 코드 그룹 생성 중...");
                
                createCommonCode("REFUND_REASON", "CUSTOMER_REQUEST", "고객 요청", "{\"keywords\":\"고객,요청,개인사정\"}", 1);
                createCommonCode("REFUND_REASON", "SERVICE_UNSATISFIED", "서비스 불만족", "{\"keywords\":\"불만족,서비스,품질\"}", 2);
                createCommonCode("REFUND_REASON", "CONSULTANT_CHANGE", "상담사 변경", "{\"keywords\":\"상담사,변경,교체\"}", 3);
                createCommonCode("REFUND_REASON", "SCHEDULE_CONFLICT", "일정 충돌", "{\"keywords\":\"일정,시간,충돌\"}", 4);
                createCommonCode("REFUND_REASON", "HEALTH_ISSUE", "건강상 이유", "{\"keywords\":\"건강,병원,치료\"}", 5);
                createCommonCode("REFUND_REASON", "RELOCATION", "이사/이전", "{\"keywords\":\"이사,이전,거리\"}", 6);
                createCommonCode("REFUND_REASON", "FINANCIAL_DIFFICULTY", "경제적 어려움", "{\"keywords\":\"경제,재정,돈\"}", 7);
                createCommonCode("REFUND_REASON", "ADMIN_DECISION", "관리자 결정", "{\"keywords\":\"관리자,결정,정책\"}", 8);
                createCommonCode("REFUND_REASON", "OTHER", AdminServiceUserFacingMessages.REFUND_REASON_FALLBACK_ETC,
                        "{\"keywords\":\"기타,etc\"}", 9);
                
                log.info("✅ REFUND_REASON 공통 코드 생성 완료");
            }
            
            // 표준화 2025-12-06: deprecated 메서드 대체
            String currentTenantId3 = TenantContextHolder.getTenantId();
            if (currentTenantId3 == null) {
                currentTenantId3 = tenantId; // 파라미터에서 가져온 tenantId 사용
            }
            List<CommonCode> statusCodes = currentTenantId3 != null 
                ? commonCodeRepository.findByTenantIdAndCodeGroupOrderBySortOrderAsc(currentTenantId3, "REFUND_STATUS")
                : commonCodeRepository.findCoreCodesByGroup("REFUND_STATUS"); // 코어 코드 조회
            if (statusCodes.isEmpty()) {
                log.info("🔧 REFUND_STATUS 공통 코드 그룹 생성 중...");
                
                createCommonCode("REFUND_STATUS", "REQUESTED", "환불 요청", "{\"color\":\"#ffc107\"}", 1);
                createCommonCode("REFUND_STATUS", "APPROVED", "환불 승인", "{\"color\":\"#28a745\"}", 2);
                createCommonCode("REFUND_STATUS", "PROCESSING", "환불 처리중", "{\"color\":\"#17a2b8\"}", 3);
                createCommonCode("REFUND_STATUS", "COMPLETED", "환불 완료", "{\"color\":\"#6f42c1\"}", 4);
                createCommonCode("REFUND_STATUS", "REJECTED", "환불 거부", "{\"color\":\"#dc3545\"}", 5);
                
                log.info("✅ REFUND_STATUS 공통 코드 생성 완료");
            }
            
        } catch (Exception e) {
            log.error("❌ 환불 관련 공통 코드 초기화 실패", e);
        }
    }

     /**
     * 공통 코드 생성 헬퍼 메서드
     */
    private void createCommonCode(String codeGroup, String codeValue, String codeLabel, String extraData, int sortOrder) {
        try {
            CommonCode commonCode = new CommonCode();
            commonCode.setCodeGroup(codeGroup);
            commonCode.setCodeValue(codeValue);
            commonCode.setCodeLabel(codeLabel);
            commonCode.setExtraData(extraData);
            commonCode.setSortOrder(sortOrder);
            commonCode.setIsActive(true);
            commonCode.setCreatedAt(LocalDateTime.now());
            commonCode.setUpdatedAt(LocalDateTime.now());
            
            commonCodeRepository.save(commonCode);
            log.debug("📝 공통 코드 생성: {}:{} = {}", codeGroup, codeValue, codeLabel);
            
        } catch (Exception e) {
            log.error("❌ 공통 코드 생성 실패: {}:{}", codeGroup, codeValue, e);
        }
    }

    @Override
    public List<ConsultantClientMapping> getMappingsByConsultantId(Long consultantId) {
        String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            return new ArrayList<>();
        }
        
        List<ConsultantClientMapping> mappings = mappingRepository.findByConsultantIdAndStatusNot(tenantId, consultantId, ConsultantClientMapping.MappingStatus.TERMINATED);
        
        for (ConsultantClientMapping mapping : mappings) {
            if (mapping.getConsultant() != null) {
                decryptUserPersonalData(mapping.getConsultant());
            }
            if (mapping.getClient() != null) {
                decryptUserPersonalData(mapping.getClient());
            }
        }
        
        return mappings;
    }

    @Override
    public List<ConsultantClientMapping> getMappingsByConsultantId(Long consultantId, String branchCode) {
        log.info("🔍 상담사별 매칭 조회 - 상담사 ID: {}", consultantId);
        
        String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            return new ArrayList<>();
        }
        
        List<ConsultantClientMapping> mappings = mappingRepository.findByConsultantIdAndBranchCodeAndStatusNot(
            tenantId, consultantId, branchCode, ConsultantClientMapping.MappingStatus.TERMINATED);
        
        log.info("🔍 브랜치 코드 필터링된 매칭 수: {}", mappings.size());
        
        for (ConsultantClientMapping mapping : mappings) {
            if (mapping.getConsultant() != null) {
                decryptUserPersonalData(mapping.getConsultant());
            }
            if (mapping.getClient() != null) {
                decryptUserPersonalData(mapping.getClient());
            }
        }
        
        return mappings;
    }

    @Override
    public List<ConsultantClientMapping> getMappingsByClient(Long clientId) {
        try {
            log.info("🔍 내담자별 매칭 조회 시작: clientId={}", clientId);
            
            String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
            if (tenantId == null) {
                log.warn("tenantId 미설정으로 내담자 매핑 조회를 건너뜁니다: clientId={}", clientId);
                return new ArrayList<>();
            }
            
            List<ConsultantClientMapping> mappings = new ArrayList<>();
            try {
                mappings = mappingRepository.findByClientIdAndStatusNot(tenantId, clientId, ConsultantClientMapping.MappingStatus.TERMINATED);
                log.info("🔍 내담자별 매칭 조회 완료: clientId={}, 매칭 수={}", clientId, mappings.size());
                
                for (ConsultantClientMapping mapping : mappings) {
                    if (mapping.getConsultant() != null) {
                        decryptUserPersonalData(mapping.getConsultant());
                        log.info("🔐 상담사 정보 복호화 완료: ID={}", 
                            mapping.getConsultant().getId());
                    }
                    if (mapping.getClient() != null) {
                        decryptUserPersonalData(mapping.getClient());
                        log.info("🔐 내담자 정보 복호화 완료: ID={}", 
                            mapping.getClient().getId());
                    }
                }
                
            } catch (Exception e) {
                log.error("❌ 매칭 조회 중 오류: clientId={}, error={}", clientId, e.getMessage(), e);
                mappings = new ArrayList<>();
            }
            
            return mappings;
        } catch (Exception e) {
            log.error("❌ 내담자별 매칭 조회 실패: clientId={}, error={}", clientId, e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ConsultantClientMapping getMappingById(Long mappingId) {
        // Lazy 프록시 초기화를 위해 트랜잭션에서 조회
        String tenantId = getTenantIdOrNull();
        if (tenantId == null || tenantId.isEmpty()) {
            return null;
        }
        ConsultantClientMapping mapping = mappingRepository.findByTenantIdAndId(tenantId, mappingId).orElse(null);
        if (mapping != null) {
            // Lazy 프록시 초기화를 위해 관계 엔티티 접근
            if (mapping.getConsultant() != null) {
                mapping.getConsultant().getId(); // 프록시 초기화
            }
            if (mapping.getClient() != null) {
                mapping.getClient().getId(); // 프록시 초기화
            }
        }
        return mapping;
    }


    @Override
    @Transactional(readOnly = true)
    public Map<Long, MergedPackageDisplay> resolveMergedPackageDisplayMap(
            String tenantId,
            Collection<ConsultantClientMapping> mappings) {
        return MergedPackageDisplayResolver.resolveBatch(tenantId, mappings, mappingRepository);
    }

    @Override
    @Transactional(readOnly = true)
    public ConsultantClientMappingResponse getMappingDetail(Long mappingId) {
        String tenantId = getTenantIdOrNull();
        if (tenantId == null || tenantId.isEmpty()) {
            return null;
        }
        return mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .map(mapping -> {
                    ConsultantClientMappingResponse response = ConsultantClientMappingResponse.fromEntity(mapping);
                    response.setConsultantName(decryptedNameOf(mapping.getConsultant()));
                    response.setClientName(decryptedNameOf(mapping.getClient()));
                    Long clientIdForDisplay = mapping.getClient() != null ? mapping.getClient().getId() : null;
                    response.applyMergedPackageDisplay(MergedPackageDisplayResolver.resolveSingle(
                            tenantId, mapping, clientIdForDisplay, mappingRepository));
                    return response;
                })
                .orElse(null);
    }

    private String decryptedNameOf(User user) {
        if (user == null) {
            return null;
        }
        Map<String, String> decrypted = userPersonalDataCacheService.getDecryptedUserData(user);
        return decrypted != null ? decrypted.get("name") : user.getName();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ConsultantClientMapping transferConsultant(ConsultantTransferRequest request) {
        log.info("상담사 변경 처리 시작: 기존 매칭 ID={}, 새 상담사 ID={}", 
                request.getCurrentMappingId(), request.getNewConsultantId());
        
        String tenantId = getTenantId();
        ConsultantClientMapping currentMapping = mappingRepository.findByTenantIdAndId(tenantId, request.getCurrentMappingId())
                .orElseThrow(() -> new RuntimeException(
                        AdminServiceUserFacingMessages.MSG_EXISTING_MAPPING_NOT_FOUND));
        
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        if (currentMapping.getStatus() != ConsultantClientMapping.MappingStatus.ACTIVE) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_TRANSFER_CONSULTANT_ACTIVE_MAPPING_ONLY);
        }
        
        User newConsultant = userRepository.findByTenantIdAndId(tenantId, request.getNewConsultantId())
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_NEW_CONSULTANT_NOT_FOUND));
        
        if (newConsultant.getRole() == null || !newConsultant.getRole().isProfessionalProvider()) {
            throw new RuntimeException(AdminServiceUserFacingMessages.MSG_NOT_CONSULTANT_USER);
        }
        
        String transferReason = String.format("상담사 변경: %s -> %s. 사유: %s", 
                currentMapping.getConsultant().getName(), 
                newConsultant.getName(), 
                request.getTransferReason());
        
        currentMapping.transferToNewConsultant(transferReason, request.getTransferredBy());
        mappingRepository.save(currentMapping);
        
        ConsultantClientMapping newMapping = new ConsultantClientMapping();
        newMapping.setConsultant(newConsultant);
        newMapping.setClient(currentMapping.getClient());
        newMapping.setStartDate(LocalDateTime.now());
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        newMapping.setStatus(ConsultantClientMapping.MappingStatus.ACTIVE);
        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
        newMapping.setPaymentStatus(ConsultantClientMapping.PaymentStatus.APPROVED); // 이전 매칭에서 승인된 상태 유지
        // 월 정액 회기 수는 요청값을 쓰지 않는다. 남은 회기와 이용 기간을 그대로 이어받는다.
        boolean monthly = currentMapping.isMonthlySubscription();
        newMapping.copyUsagePeriodFrom(currentMapping);
        newMapping.setTransferredFromMappingId(currentMapping.getId());
        newMapping.setTotalSessions(!monthly && request.getTotalSessions() != null ? 
                request.getTotalSessions() : currentMapping.getRemainingSessions());
        newMapping.setRemainingSessions(!monthly && request.getRemainingSessions() != null ? 
                request.getRemainingSessions() : currentMapping.getRemainingSessions());
        newMapping.setUsedSessions(0); // 새 매칭이므로 사용된 회기수는 0
        newMapping.setPackageName(request.getPackageName() != null ? 
                request.getPackageName() : currentMapping.getPackageName());
        newMapping.setPackagePrice(request.getPackagePrice() != null ? 
                request.getPackagePrice() : currentMapping.getPackagePrice());
        newMapping.setPaymentAmount(currentMapping.getPaymentAmount());
        newMapping.setPaymentMethod(currentMapping.getPaymentMethod());
        newMapping.setPaymentReference(currentMapping.getPaymentReference());
        newMapping.setAssignedAt(LocalDateTime.now());
        newMapping.setNotes(String.format(
                AdminServiceUserFacingMessages.NOTES_CONSULTANT_TRANSFER_FMT, currentMapping.getId()));
        newMapping.setSpecialConsiderations(request.getSpecialConsiderations());

        if (monthly) {
            requireNoMonthlyOverlapForTransfer(
                    tenantId, newConsultant, currentMapping.getClient(), currentMapping);
        }

        ConsultantClientMapping savedMapping = mappingRepository.save(newMapping);
        
        log.info("상담사 변경 완료: 새 매칭 ID={}", 
                savedMapping.getId());
        
        Hibernate.initialize(savedMapping.getConsultant());
        Hibernate.initialize(savedMapping.getClient());
        return savedMapping;
    }

    @Override
    public List<ConsultantClientMapping> getTransferHistory(Long clientId) {
        String tenantId = getTenantId();
        User client = userRepository.findByTenantIdAndId(tenantId, clientId)
                .orElseThrow(() -> new RuntimeException(AdminServiceUserFacingMessages.MSG_CLIENT_NOT_FOUND));
        
        return mappingRepository.findByTenantIdAndClient(tenantId, client).stream()
                .filter(mapping -> mapping.getStatus() == ConsultantClientMapping.MappingStatus.TERMINATED)
                .filter(mapping -> mapping.getTerminationReason() != null && 
                        mapping.getTerminationReason().contains("상담사 변경"))
                .collect(Collectors.toList());
    }
    
    @Override
    public List<Map<String, Object>> getSchedulesByConsultantId(Long consultantId) {
        return getSchedulesFiltered(consultantId, null, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getSchedulesFiltered(
            Long consultantId, String status, LocalDate startDate, LocalDate endDate) {
        try {
            log.info("🔍 스케줄 필터 조회: consultantId={}, status={}, start={}, end={}",
                    consultantId, status, startDate, endDate);
            String tenantId = getTenantId();

            if (consultantId != null) {
                userRepository.findByTenantIdAndId(tenantId, consultantId)
                        .orElseThrow(() -> new RuntimeException(String.format(
                                AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND_WITH_ID_FMT,
                                consultantId)));
            }

            ScheduleStatus statusEnum = resolveScheduleStatusFilter(status);
            if (status != null && !status.isEmpty() && !"ALL".equalsIgnoreCase(status.trim())
                    && statusEnum == null) {
                log.warn("알 수 없는 스케줄 상태 무시: {}", status);
                return new ArrayList<>();
            }

            List<Schedule> schedules = scheduleRepository.findFilteredByTenant(
                    tenantId, consultantId, statusEnum, startDate, endDate);
            List<Map<String, Object>> scheduleMaps = toScheduleMapsBatched(tenantId, schedules);
            log.info("✅ 스케줄 필터 조회 완료: {}개", scheduleMaps.size());
            return scheduleMaps;
        } catch (Exception e) {
            log.error("❌ 스케줄 필터 조회 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public AdminListPageResult<Map<String, Object>> getSchedulesFilteredPaged(
            Long consultantId, Long clientId, String status, LocalDate startDate, LocalDate endDate,
            Pageable pageable) {
        try {
            String tenantId = getTenantId();
            Pageable safePageable = pageable != null
                    ? pageable
                    : org.springframework.data.domain.PageRequest.of(0, 20);

            if (consultantId != null) {
                userRepository.findByTenantIdAndId(tenantId, consultantId)
                        .orElseThrow(() -> new RuntimeException(String.format(
                                AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND_WITH_ID_FMT,
                                consultantId)));
            }

            ScheduleStatus statusEnum = resolveScheduleStatusFilter(status);
            if (status != null && !status.isEmpty() && !"ALL".equalsIgnoreCase(status.trim())
                    && statusEnum == null) {
                log.warn("알 수 없는 스케줄 상태 무시: {}", status);
                return new AdminListPageResult<>(Collections.emptyList(), 0L);
            }

            Page<Schedule> schedulePage = scheduleRepository.findFilteredByTenant(
                    tenantId, consultantId, clientId, statusEnum, startDate, endDate, safePageable);
            List<Map<String, Object>> scheduleMaps =
                    toScheduleMapsBatched(tenantId, schedulePage.getContent());
            log.info("✅ 스케줄 필터 페이지 조회 완료: page={}, size={}, total={}",
                    safePageable.getPageNumber(), safePageable.getPageSize(),
                    schedulePage.getTotalElements());
            return new AdminListPageResult<>(scheduleMaps, schedulePage.getTotalElements());
        } catch (Exception e) {
            log.error("❌ 스케줄 필터 페이지 조회 실패: consultantId={}, clientId={}, error={}",
                    consultantId, clientId, e.getMessage(), e);
            return new AdminListPageResult<>(Collections.emptyList(), 0L);
        }
    }

    /**
     * 스케줄 status 쿼리 파라미터 파싱. ALL/blank → null(필터 없음). 알 수 없으면 null + 호출부에서 빈 결과.
     *
     * @param status 상태 문자열
     * @return enum 또는 null
     */
    private ScheduleStatus resolveScheduleStatusFilter(String status) {
        if (status == null || status.isEmpty() || "ALL".equalsIgnoreCase(status.trim())) {
            return null;
        }
        try {
            return ScheduleStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 스케줄 → Map 변환 (상담사/내담자 이름·연락처 배치 로드).
     *
     * @param tenantId  테넌트 ID
     * @param schedules 스케줄 목록
     * @return Map 목록
     */
    private List<Map<String, Object>> toScheduleMapsBatched(String tenantId, List<Schedule> schedules) {
        if (schedules == null || schedules.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, String> vehiclePlateByClientId = buildVehiclePlateByClientIdForSchedules(tenantId, schedules);
        Map<Long, String> vehiclePlateByConsultantId =
                buildVehiclePlateByConsultantIdForSchedules(tenantId, schedules);

        java.util.Set<Long> userIds = new java.util.HashSet<>();
        for (Schedule schedule : schedules) {
            if (schedule.getConsultantId() != null) {
                userIds.add(schedule.getConsultantId());
            }
            if (schedule.getClientId() != null) {
                userIds.add(schedule.getClientId());
            }
        }
        Map<Long, User> userById = userIds.isEmpty()
                ? Collections.emptyMap()
                : userRepository.findByTenantIdAndIdIn(tenantId, userIds).stream()
                        .filter(u -> u.getId() != null)
                        .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        List<Map<String, Object>> scheduleMaps = new ArrayList<>(schedules.size());
        for (Schedule schedule : schedules) {
            Map<String, Object> scheduleMap = new HashMap<>();
            scheduleMap.put("id", schedule.getId());
            scheduleMap.put("title", schedule.getTitle());
            scheduleMap.put("date", schedule.getDate());
            scheduleMap.put("startTime", schedule.getStartTime());
            scheduleMap.put("endTime", schedule.getEndTime());
            scheduleMap.put("consultationType", schedule.getConsultationType());
            scheduleMap.put("status", schedule.getStatus());
            scheduleMap.put("notes", schedule.getNotes());
            scheduleMap.put("consultantId", schedule.getConsultantId());

            if (schedule.getConsultantId() != null) {
                scheduleMap.put("consultantVehiclePlate",
                        vehiclePlateByConsultantId.get(schedule.getConsultantId()));
                User consultant = userById.get(schedule.getConsultantId());
                putScheduleConsultantFields(scheduleMap, consultant);
            } else {
                scheduleMap.put("consultantName", AdminServiceUserFacingMessages.PAYMENT_METHOD_UNSPECIFIED);
                scheduleMap.put("consultantEmail", "");
                scheduleMap.put("consultantPhone", "");
                scheduleMap.put("consultantVehiclePlate", null);
            }

            if (schedule.getClientId() != null) {
                scheduleMap.put("clientId", schedule.getClientId());
                scheduleMap.put("vehiclePlate", vehiclePlateByClientId.get(schedule.getClientId()));
                User clientUser = userById.get(schedule.getClientId());
                putScheduleClientFields(scheduleMap, clientUser);
            } else {
                scheduleMap.put("clientId", null);
                scheduleMap.put("clientName", AdminServiceUserFacingMessages.PAYMENT_METHOD_UNSPECIFIED);
                scheduleMap.put("clientEmail", "");
                scheduleMap.put("clientPhone", "");
                scheduleMap.put("vehiclePlate", null);
            }
            scheduleMaps.add(scheduleMap);
        }
        return scheduleMaps;
    }

    private void putScheduleConsultantFields(Map<String, Object> scheduleMap, User consultant) {
        if (consultant != null && Boolean.TRUE.equals(consultant.getIsActive())) {
            scheduleMap.put("consultantName", consultant.getName());
            scheduleMap.put("consultantEmail", resolveScheduleUserEmailForList(consultant));
            scheduleMap.put("consultantPhone", resolveScheduleUserPhoneForList(consultant));
        } else if (consultant != null) {
            scheduleMap.put("consultantName", consultant.getName()
                    + AdminServiceUserFacingMessages.SCHEDULE_CONSULTANT_NAME_DELETED_SUFFIX);
            scheduleMap.put("consultantEmail", resolveScheduleUserEmailForList(consultant));
            scheduleMap.put("consultantPhone", resolveScheduleUserPhoneForList(consultant));
        } else {
            scheduleMap.put("consultantName", AdminServiceUserFacingMessages.PAYMENT_METHOD_UNSPECIFIED);
            scheduleMap.put("consultantEmail", "");
            scheduleMap.put("consultantPhone", "");
        }
    }

    private void putScheduleClientFields(Map<String, Object> scheduleMap, User clientUser) {
        if (clientUser != null) {
            scheduleMap.put("clientName", clientUser.getName());
            scheduleMap.put("clientEmail", resolveScheduleUserEmailForList(clientUser));
            scheduleMap.put("clientPhone", resolveScheduleUserPhoneForList(clientUser));
        } else {
            scheduleMap.put("clientName", AdminServiceUserFacingMessages.PAYMENT_METHOD_UNSPECIFIED);
            scheduleMap.put("clientEmail", "");
            scheduleMap.put("clientPhone", "");
        }
    }
    
    @Override
    public List<Map<String, Object>> getConsultationCompletionStatistics(String period) {
        try {
            log.info("📊 상담사별 상담 완료 건수 통계 조회: period={}", period);
            // 표준화 2025-12-05: BaseTenantAwareService 상속으로 getTenantId() 사용
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getConsultationCompletionStatistics: tenantId 없음");
                return new ArrayList<>();
            }

            List<User> consultants = mergeConsultantActorsForTenant(tenantId);
            LocalDate startDate;
            LocalDate endDate;
            if (period != null && !period.isEmpty()) {
                String[] parts = period.split("-");
                int year = Integer.parseInt(parts[0]);
                int month = Integer.parseInt(parts[1]);
                startDate = LocalDate.of(year, month, 1);
                endDate = startDate.withDayOfMonth(startDate.lengthOfMonth());
            } else {
                startDate = LocalDate.of(LocalDate.now().getYear(), 1, 1);
                endDate = LocalDate.of(LocalDate.now().getYear(), 12, 31);
            }
            List<Long> consultantIds = consultantActorIds(consultants);
            Map<Long, Long> completedByConsultant = consultantIds.isEmpty()
                    ? Map.of()
                    : ConsultationCompletionCountIndex.byConsultant(
                            scheduleRepository.countCompletedByConsultantIdsAndDateBetween(
                                    tenantId, ScheduleStatus.COMPLETED, consultantIds, startDate, endDate));
            Map<Long, Long> totalByConsultant = consultantIds.isEmpty()
                    ? Map.of()
                    : ConsultationCompletionCountIndex.byConsultant(
                            scheduleRepository.countSchedulesByConsultantIds(tenantId, consultantIds));

            List<Map<String, Object>> statistics = new ArrayList<>();

            for (User consultant : consultants) {
                try {
                    int completedCount = (int) ConsultationCompletionCountIndex.countOf(
                            completedByConsultant, consultant.getId());
                    long totalCount = ConsultationCompletionCountIndex.countOf(
                            totalByConsultant, consultant.getId());
                    
                    // 표준화: with-vacation과 동일하게 복호화된 상담사명 사용 (순위 목록 3·4위 실명 표시)
                    String consultantName = null;
                    String consultantEmail = null;
                    Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(consultant);
                    if (decryptedData != null) {
                        consultantName = decryptedData.get("name");
                        consultantEmail = decryptedData.get("email");
                    }
                    if (consultantName == null || consultantName.trim().isEmpty()) {
                        consultantName = encryptionUtil.safeDecrypt(consultant.getName());
                    }
                    if (consultantEmail == null || consultantEmail.trim().isEmpty()) {
                        consultantEmail = encryptionUtil.safeDecrypt(consultant.getEmail());
                    }
                    if (consultantName == null || consultantName.trim().isEmpty()) {
                        consultantName = consultant.getName() != null ? consultant.getName()
                                : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN;
                    }

                    Map<String, Object> consultantStats = new HashMap<>();
                    consultantStats.put("consultantId", consultant.getId());
                    consultantStats.put("consultantName", consultantName);
                    consultantStats.put("consultantEmail", consultantEmail != null ? consultantEmail : consultant.getEmail());
                    consultantStats.put("consultantPhone", PhoneLogMasking.maskForLog(consultant.getPhone()));
                    consultantStats.put("specialization", consultant.getSpecialization());
                    consultantStats.put("grade", consultant.getGrade());
                    consultantStats.put("completedCount", completedCount);
                    consultantStats.put("totalCount", totalCount);
                    consultantStats.put("completionRate", totalCount > 0 ? 
                        Math.round((double) completedCount / totalCount * 100) : 0);
                    consultantStats.put("period", period != null ? period : AdminServiceUserFacingMessages.STATS_PERIOD_LABEL_ALL);
                    consultantStats.put("startDate", startDate.toString());
                    consultantStats.put("endDate", endDate.toString());
                    
                    statistics.add(consultantStats);
                    
                } catch (Exception e) {
                    log.warn("상담사 ID {} 통계 조회 실패: {}", consultant.getId(), e.getMessage());
                }
            }
            
            statistics.sort((a, b) -> {
                Integer countA = (Integer) a.get("completedCount");
                Integer countB = (Integer) b.get("completedCount");
                return countB.compareTo(countA);
            });
            
            log.info("✅ 상담 완료 건수 통계 조회 완료: {}명", statistics.size());
            return statistics;
            
        } catch (Exception e) {
            log.error("❌ 상담 완료 건수 통계 조회 실패", e);
            return new ArrayList<>();
        }
    }

    @Override
    public List<Map<String, Object>> getConsultationMonthlyTrend(int lastMonths) {
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getConsultationMonthlyTrend: tenantId 없음");
                return new ArrayList<>();
            }
            List<User> consultants = mergeConsultantActorsForTenant(tenantId);
            List<Map<String, Object>> monthlyData = new ArrayList<>();
            LocalDate now = DashboardTrendPeriodUtils.todayInTrendZone();
            List<LocalDate> monthStarts = DashboardTrendPeriodUtils.rollingMonthStarts(lastMonths, now);
            Map<LocalDate, Long> completedByDate = loadCompletedCountsByDate(
                    tenantId, consultants, monthStarts.get(0), now);
            for (LocalDate monthStart : monthStarts) {
                LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
                if (monthEnd.isAfter(now)) {
                    monthEnd = now;
                }
                String period = monthStart.format(DateTimeFormatter.ofPattern("yyyy-MM"));
                monthlyData.add(buildConsultationTrendRow(
                        tenantId, consultants, monthStart, monthEnd, period, completedByDate));
            }
            log.info("✅ 월별 상담 완료 추이 조회 완료: {}개월 (rolling, KST)", monthlyData.size());
            return monthlyData;
        } catch (Exception e) {
            log.error("❌ 월별 상담 완료 추이 조회 실패 (반환: 빈 목록). 원인: {} - {}", e.getClass().getSimpleName(), e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    @Override
    public List<Map<String, Object>> getConsultationWeeklyTrend(int lastWeeks) {
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getConsultationWeeklyTrend: tenantId 없음");
                return new ArrayList<>();
            }
            List<User> consultants = mergeConsultantActorsForTenant(tenantId);
            List<Map<String, Object>> weeklyData = new ArrayList<>();
            LocalDate now = DashboardTrendPeriodUtils.todayInTrendZone();
            int weeks = lastWeeks > 0 ? lastWeeks : 1;
            LocalDate weeklyRangeStart = now.minusWeeks(weeks - 1L).minusDays(6);
            Map<LocalDate, Long> completedByDate = loadCompletedCountsByDate(
                    tenantId, consultants, weeklyRangeStart, now);
            for (int i = weeks - 1; i >= 0; i--) {
                LocalDate weekEnd = now.minusWeeks(i);
                LocalDate weekStart = weekEnd.minusDays(6);
                String period = weekEnd.format(DateTimeFormatter.ofPattern("MM/dd"));
                weeklyData.add(buildConsultationTrendRow(
                        tenantId, consultants, weekStart, weekEnd, period, completedByDate));
            }
            log.info("✅ 주간 상담 완료 추이 조회 완료: {}주 (KPI와 동일 집계)", weeklyData.size());
            return weeklyData;
        } catch (Exception e) {
            log.error("❌ 주간 상담 완료 추이 조회 실패 (반환: 빈 목록). 원인: {} - {}", e.getClass().getSimpleName(), e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    @Override
    public List<Map<String, Object>> getConsultationDailyTrend(int lastDays) {
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getConsultationDailyTrend: tenantId 없음");
                return new ArrayList<>();
            }
            List<User> consultants = mergeConsultantActorsForTenant(tenantId);
            List<Map<String, Object>> dailyData = new ArrayList<>();
            LocalDate now = DashboardTrendPeriodUtils.todayInTrendZone();
            List<LocalDate> days = DashboardTrendPeriodUtils.rollingDays(lastDays, now);
            Map<LocalDate, Long> completedByDate = loadCompletedCountsByDate(
                    tenantId, consultants, days.get(0), days.get(days.size() - 1));
            for (LocalDate day : days) {
                String period = day.format(DateTimeFormatter.ofPattern("MM/dd"));
                dailyData.add(buildConsultationTrendRow(
                        tenantId, consultants, day, day, period, completedByDate));
            }
            log.info("✅ 일별 상담 추이 조회 완료: {}일 (rolling, KST)", dailyData.size());
            return dailyData;
        } catch (Exception e) {
            log.error("❌ 일별 상담 추이 조회 실패 (반환: 빈 목록). 원인: {} - {}", e.getClass().getSimpleName(), e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    @Override
    public List<Map<String, Object>> getConsultationYearlyTrend(int lastYears) {
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getConsultationYearlyTrend: tenantId 없음");
                return new ArrayList<>();
            }
            List<User> consultants = mergeConsultantActorsForTenant(tenantId);
            List<Map<String, Object>> yearlyData = new ArrayList<>();
            LocalDate now = DashboardTrendPeriodUtils.todayInTrendZone();
            List<LocalDate> yearStarts = DashboardTrendPeriodUtils.rollingYearStarts(lastYears, now);
            Map<LocalDate, Long> completedByDate = loadCompletedCountsByDate(
                    tenantId, consultants, yearStarts.get(0), now);
            for (LocalDate yearStart : yearStarts) {
                LocalDate yearEnd = yearStart.withDayOfYear(yearStart.lengthOfYear());
                if (yearEnd.isAfter(now)) {
                    yearEnd = now;
                }
                String period = yearStart.format(DateTimeFormatter.ofPattern("yyyy"));
                yearlyData.add(buildConsultationTrendRow(
                        tenantId, consultants, yearStart, yearEnd, period, completedByDate));
            }
            log.info("✅ 연별 상담 추이 조회 완료: {}년 (rolling, KST)", yearlyData.size());
            return yearlyData;
        } catch (Exception e) {
            log.error("❌ 연별 상담 추이 조회 실패 (반환: 빈 목록). 원인: {} - {}", e.getClass().getSimpleName(), e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    /**
     * 상담 추이 row 공통 빌더 (예약·취소·진행·완료).
     *
     * <p>bookedCount SSOT: 기간({@code Schedule.date})에 등록된 실제 상담 “최초 예약” 볼륨.
     * 취소는 {@link ScheduleStatus#CANCELLED}로 집계하며,
     * {@link #reservationStatusesForVolumeCount}(= {@code BOOKED}/{@code CONFIRMED}/{@code COMPLETED})에 포함되지 않는 취소를
     * 별도로 {@code cancelledCount}로 분리해 bookedCount 산술을 맞춘다.</p>
     *
     * <p><b>취소 정의(근거):</b> {@code ScheduleStatus}에는 {@code CANCELLED}만 존재하며 {@code NO_SHOW}는 존재하지 않는다.
     * 또한 {@link StatisticsTestDataServiceImpl} 테스트 시나리오에서 {@code NO_SHOW} 대신 {@code ScheduleStatus.CANCELLED}로 마킹한다.
     * 따라서 이 차트(스케줄 기준)의 취소는 {@code ScheduleStatus.CANCELLED}로 fail-open/closed 없이 결정 가능하다.</p>
     *
     * <p><b>기간 밖으로 옮겨진 일정 처리 원칙:</b> 본 메서드의 booked/cancelled/inProgress는 모두 {@code s.date BETWEEN :start AND :end}
     * 조건으로 집계된다. 즉, 어떤 상태 값이더라도 {@code Schedule.date}가 해당 기간 밖으로 이동(변경)되면 해당 기간 집계에서 제외된다.</p>
     *
     * <p>산술: {@code bookedCount == cancelledCount + BOOKED/CONFIRMED/COMPLETED 합계}.</p>
     *
     * @param tenantId         테넌트 ID
     * @param consultants      상담사 목록
     * @param start            기간 시작
     * @param end              기간 종료
     * @param periodLabel      period 라벨
     * @param completedByDate  테넌트·상담사 범위의 일자별 완료 건수
     * @return period, bookedCount, cancelledCount, inProgressCount, completedCount
     */
    private Map<String, Object> buildConsultationTrendRow(
            String tenantId,
            List<User> consultants,
            LocalDate start,
            LocalDate end,
            String periodLabel,
            Map<LocalDate, Long> completedByDate) {
        int completedSum = (consultants == null || consultants.isEmpty())
                ? 0
                : (int) ConsultationCompletionCountIndex.sumBetween(completedByDate, start, end);
        long cancelledSum = scheduleRepository.countByStatusAndDateBetween(
                tenantId, ScheduleStatus.CANCELLED, start, end);
        long bookedBaseSum = scheduleRepository.countByDateBetweenAndStatuses(
                tenantId, start, end, reservationStatusesForVolumeCount());
        long bookedSum = bookedBaseSum + cancelledSum;
        long inProgressSum = scheduleRepository.countByStatusAndDateBetween(
                tenantId, ScheduleStatus.IN_PROGRESS, start, end);
        Map<String, Object> row = new HashMap<>();
        row.put("period", periodLabel);
        row.put("cancelledCount", cancelledSum);
        row.put("completedCount", completedSum);
        row.put("bookedCount", bookedSum);
        row.put("inProgressCount", inProgressSum);
        return row;
    }

    @Override
    public double getCompletionRateForMonth(int year, int month) {
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                return 0.0;
            }
            LocalDate monthStart = LocalDate.of(year, month, 1);
            LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
            long totalScheduled = scheduleRepository.countByDateBetween(tenantId, monthStart, monthEnd);
            if (totalScheduled == 0) {
                return 0.0;
            }
            long totalCompleted = scheduleRepository.countByStatusAndDateBetween(
                    tenantId, ScheduleStatus.COMPLETED, monthStart, monthEnd);
            return Math.round((double) totalCompleted / totalScheduled * 100.0 * 10.0) / 10.0;
        } catch (Exception e) {
            log.warn("월별 완료율 조회 실패: year={}, month={}, error={}", year, month, e.getMessage());
            return 0.0;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public NewClientsStatisticsResponse getNewClientMonthlyStatistics(int lastMonths) {
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getNewClientMonthlyStatistics: tenantId 없음");
                return NewClientsStatisticsResponse.builder().items(new ArrayList<>()).build();
            }
            LocalDate now = DashboardTrendPeriodUtils.todayInTrendZone();
            List<LocalDate> monthStarts = DashboardTrendPeriodUtils.rollingMonthStarts(lastMonths, now);
            List<NewClientMonthlyItemResponse> items = new ArrayList<>(monthStarts.size());
            long previousCount = -1L;
            Double latestGrowthRate = null;
            for (LocalDate monthStart : monthStarts) {
                LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
                LocalDateTime rangeStart = monthStart.atStartOfDay();
                LocalDateTime rangeEnd = monthEnd.atTime(23, 59, 59);
                long count = userRepository.countByTenantIdAndCreatedAtBetweenAndRole(
                        tenantId, rangeStart, rangeEnd, UserRole.CLIENT);
                String period = monthStart.format(DateTimeFormatter.ofPattern("yyyy-MM"));
                Double growthRate = null;
                if (previousCount >= 0L) {
                    growthRate = ConsultationsByDayOfWeekUtils.calcGrowthRatePercent(count, previousCount);
                }
                items.add(NewClientMonthlyItemResponse.builder()
                        .period(period)
                        .newClientCount(count)
                        .growthRate(growthRate)
                        .build());
                latestGrowthRate = growthRate;
                previousCount = count;
            }
            log.info("✅ 월별 신규 내담자 유입 조회 완료: tenantId={}, months={}", tenantId, items.size());
            return NewClientsStatisticsResponse.builder()
                    .items(items)
                    .growthRate(latestGrowthRate)
                    .build();
        } catch (Exception e) {
            log.error("❌ 월별 신규 내담자 유입 조회 실패: {}", e.getMessage(), e);
            return NewClientsStatisticsResponse.builder().items(new ArrayList<>()).build();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ConsultationsByDayOfWeekResponse getConsultationsByDayOfWeek(int lastMonths) {
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getConsultationsByDayOfWeek: tenantId 없음");
                return ConsultationsByDayOfWeekUtils.buildResponse(null);
            }
            LocalDate now = DashboardTrendPeriodUtils.todayInTrendZone();
            List<LocalDate> monthStarts = DashboardTrendPeriodUtils.rollingMonthStarts(lastMonths, now);
            if (monthStarts.isEmpty()) {
                return ConsultationsByDayOfWeekUtils.buildResponse(null);
            }
            LocalDate startDate = monthStarts.get(0);
            LocalDate endDate = now;
            List<ScheduleStatus> excluded = List.of(
                    ScheduleStatus.CANCELLED,
                    ScheduleStatus.AVAILABLE,
                    ScheduleStatus.VACATION);
            List<Object[]> rows = scheduleRepository.countSchedulesByDateBetweenExcludingStatuses(
                    tenantId, startDate, endDate, excluded);
            ConsultationsByDayOfWeekResponse response =
                    ConsultationsByDayOfWeekUtils.aggregateFromDateCounts(rows);
            log.info("✅ 요일별 상담 건수 조회 완료: tenantId={}, peakDay={}, peakCount={}",
                    tenantId, response.getPeakDayOfWeek(), response.getPeakCount());
            return response;
        } catch (Exception e) {
            log.error("❌ 요일별 상담 건수 조회 실패: {}", e.getMessage(), e);
            return ConsultationsByDayOfWeekUtils.buildResponse(null);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public WeeklyReservationsResponse getWeeklyReservations(int weekOffset) {
        int safeOffset = (weekOffset == -1) ? -1 : 0;
        try {
            String tenantId = getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("⚠️ getWeeklyReservations: tenantId 없음");
                return emptyWeeklyReservations(safeOffset);
            }

            LocalDate today = DashboardTrendPeriodUtils.todayInTrendZone();
            LocalDate thisMonday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(
                    java.time.DayOfWeek.MONDAY));
            LocalDate weekStart = thisMonday.plusWeeks(safeOffset);
            LocalDate weekEnd = weekStart.plusDays(6);
            LocalDate previousWeekStart = weekStart.minusWeeks(1);
            LocalDate previousWeekEnd = weekStart.minusDays(1);

            // total·요일 막대: 취소 제외 / byStatus: 취소 포함(상태별 섹션용)
            List<ScheduleStatus> activeStatuses = weeklyReservationActiveStatuses();
            List<ScheduleStatus> statusBreakdownStatuses = weeklyReservationStatusBreakdownStatuses();

            long totalCount = scheduleRepository.countByDateBetweenAndStatuses(
                    tenantId, weekStart, weekEnd, activeStatuses);
            long previousWeekTotalCount = scheduleRepository.countByDateBetweenAndStatuses(
                    tenantId, previousWeekStart, previousWeekEnd, activeStatuses);
            long changeAbs = totalCount - previousWeekTotalCount;
            Double changePercent = ConsultationsByDayOfWeekUtils.calcGrowthRatePercent(
                    totalCount, previousWeekTotalCount);

            List<Object[]> dateRows = scheduleRepository.countSchedulesByDateBetweenAndStatuses(
                    tenantId, weekStart, weekEnd, activeStatuses);
            List<WeeklyReservationDayItemResponse> byDayOfWeek = buildWeeklyByDayOfWeek(dateRows);

            List<Object[]> statusRows = scheduleRepository.countSchedulesByStatusBetweenAndStatuses(
                    tenantId, weekStart, weekEnd, statusBreakdownStatuses);
            List<WeeklyReservationStatusItemResponse> byStatus =
                    buildWeeklyByStatus(statusRows, statusBreakdownStatuses);

            WeeklyReservationsResponse response = WeeklyReservationsResponse.builder()
                    .weekStart(weekStart)
                    .weekEnd(weekEnd)
                    .weekOffset(safeOffset)
                    .totalCount(totalCount)
                    .previousWeekTotalCount(previousWeekTotalCount)
                    .changeAbs(changeAbs)
                    .changePercent(changePercent)
                    .byDayOfWeek(byDayOfWeek)
                    .byStatus(byStatus)
                    .build();
            log.info("✅ 주간 예약 현황 조회 완료: tenantId={}, weekOffset={}, total={}, prev={}",
                    tenantId, safeOffset, totalCount, previousWeekTotalCount);
            return response;
        } catch (Exception e) {
            log.error("❌ 주간 예약 현황 조회 실패: {}", e.getMessage(), e);
            return emptyWeeklyReservations(safeOffset);
        }
    }

    /**
     * 일자별 COUNT 행을 월~일 7버킷으로 변환한다.
     *
     * @param dateCountRows Object[]{LocalDate, Number}
     * @return 월~일 7항목
     */
    private List<WeeklyReservationDayItemResponse> buildWeeklyByDayOfWeek(List<Object[]> dateCountRows) {
        Map<java.time.DayOfWeek, Long> counts = new EnumMap<>(java.time.DayOfWeek.class);
        for (java.time.DayOfWeek dow : java.time.DayOfWeek.values()) {
            counts.put(dow, 0L);
        }
        if (dateCountRows != null) {
            for (Object[] row : dateCountRows) {
                if (row == null || row.length < 2 || !(row[0] instanceof LocalDate)) {
                    continue;
                }
                LocalDate date = (LocalDate) row[0];
                long count = row[1] instanceof Number ? ((Number) row[1]).longValue() : 0L;
                if (count <= 0L) {
                    continue;
                }
                java.time.DayOfWeek dow = date.getDayOfWeek();
                counts.put(dow, counts.get(dow) + count);
            }
        }
        List<WeeklyReservationDayItemResponse> items = new ArrayList<>(7);
        for (java.time.DayOfWeek dow : java.time.DayOfWeek.values()) {
            items.add(WeeklyReservationDayItemResponse.builder()
                    .dayOfWeek(dow.getValue())
                    .dayOfWeekCode(dow.name().substring(0, 3))
                    .count(counts.get(dow))
                    .build());
        }
        return items;
    }

    /**
     * 상태별 COUNT 행을 BOOKED~CANCELLED 고정 순서로 변환한다.
     *
     * @param statusRows Object[]{ScheduleStatus, Number}
     * @param statuses   출력 순서·포함 상태
     * @return 상태별 항목
     */
    private List<WeeklyReservationStatusItemResponse> buildWeeklyByStatus(
            List<Object[]> statusRows, List<ScheduleStatus> statuses) {
        Map<ScheduleStatus, Long> counts = new EnumMap<>(ScheduleStatus.class);
        for (ScheduleStatus status : statuses) {
            counts.put(status, 0L);
        }
        if (statusRows != null) {
            for (Object[] row : statusRows) {
                if (row == null || row.length < 2 || !(row[0] instanceof ScheduleStatus)) {
                    continue;
                }
                ScheduleStatus status = (ScheduleStatus) row[0];
                long count = row[1] instanceof Number ? ((Number) row[1]).longValue() : 0L;
                if (counts.containsKey(status)) {
                    counts.put(status, count);
                }
            }
        }
        List<WeeklyReservationStatusItemResponse> items = new ArrayList<>(statuses.size());
        for (ScheduleStatus status : statuses) {
            items.add(WeeklyReservationStatusItemResponse.builder()
                    .status(status.name())
                    .count(counts.get(status))
                    .build());
        }
        return items;
    }

    /**
     * 예약 볼륨 집계 상태 SSOT (추이 bookedCount · 주간 예약 active 공통).
     * CANCELLED / AVAILABLE / VACATION / TENTATIVE_PENDING_PAYMENT 제외.
     *
     * @return BOOKED, CONFIRMED, COMPLETED
     */
    private List<ScheduleStatus> reservationStatusesForVolumeCount() {
        return List.of(
                ScheduleStatus.BOOKED,
                ScheduleStatus.CONFIRMED,
                ScheduleStatus.COMPLETED);
    }

    /**
     * 주간 예약 KPI·요일 막대에 합산할 상태 (취소 제외).
     *
     * @return {@link #reservationStatusesForVolumeCount()} 와 동일
     */
    private List<ScheduleStatus> weeklyReservationActiveStatuses() {
        return reservationStatusesForVolumeCount();
    }

    /**
     * 주간 예약 상태별 섹션에 표시할 상태 (취소 포함).
     *
     * @return BOOKED, CONFIRMED, COMPLETED, CANCELLED
     */
    private List<ScheduleStatus> weeklyReservationStatusBreakdownStatuses() {
        return List.of(
                ScheduleStatus.BOOKED,
                ScheduleStatus.CONFIRMED,
                ScheduleStatus.COMPLETED,
                ScheduleStatus.CANCELLED);
    }

    /**
     * tenant 없거나 오류 시 빈 주간 예약 응답.
     *
     * @param weekOffset 0 또는 -1
     * @return 빈 응답
     */
    private WeeklyReservationsResponse emptyWeeklyReservations(int weekOffset) {
        LocalDate today = DashboardTrendPeriodUtils.todayInTrendZone();
        LocalDate weekStart = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(
                java.time.DayOfWeek.MONDAY)).plusWeeks(weekOffset);
        LocalDate weekEnd = weekStart.plusDays(6);
        return WeeklyReservationsResponse.builder()
                .weekStart(weekStart)
                .weekEnd(weekEnd)
                .weekOffset(weekOffset)
                .totalCount(0L)
                .previousWeekTotalCount(0L)
                .changeAbs(0L)
                .changePercent(null)
                .byDayOfWeek(buildWeeklyByDayOfWeek(null))
                .byStatus(buildWeeklyByStatus(null, weeklyReservationStatusBreakdownStatuses()))
                .build();
    }
    
    @Override
    public List<Map<String, Object>> getConsultationCompletionStatisticsByBranch(String period, String branchCode) {
        try {
            log.info("📊 상담 완료 건수 통계 조회: period={}", period);
            
            // 표준화 2025-12-05: BaseTenantAwareService 상속으로 getTenantId() 사용
            String tenantId = getTenantId();
            
            if (branchCode == null || branchCode.trim().isEmpty()) {
                return new ArrayList<>();
            }
            
            List<User> consultants;
            try {
                Branch branch = branchService.getBranchByCode(branchCode);
                consultants = userRepository.findByBranchAndRolesInAndIsDeletedFalseOrderByUserId(tenantId, branch.getId(),
                        UserRole.getProfessionalProviderRoles());
                consultants = consultants.stream()
                    .filter(u -> Boolean.TRUE.equals(u.getIsActive()))
                    .collect(Collectors.toList());
            } catch (com.coresolution.consultation.exception.EntityNotFoundException e) {
                // 표준화 2025-12-07: 브랜치 개념 제거됨, 로그 제거
                // log.warn("브랜치를 찾을 수 없습니다: {}", branchCode);
                consultants = new ArrayList<>();
            }
            log.info("👥 활성 상담사 수: {}명", consultants.size());
            
            List<Map<String, Object>> statistics = new ArrayList<>();
            
            for (User consultant : consultants) {
                try {
                    LocalDate startDate, endDate;
                    if (period != null && !period.isEmpty()) {
                        String[] parts = period.split("-");
                        int year = Integer.parseInt(parts[0]);
                        int month = Integer.parseInt(parts[1]);
                        startDate = LocalDate.of(year, month, 1);
                        endDate = startDate.withDayOfMonth(startDate.lengthOfMonth());
                    } else {
                        startDate = LocalDate.of(LocalDate.now().getYear(), 1, 1);
                        endDate = LocalDate.of(LocalDate.now().getYear(), 12, 31);
                    }
                    
                    int completedCount = getCompletedScheduleCount(consultant.getId(), startDate, endDate);
                    
                    long totalCount = getTotalScheduleCount(consultant.getId());
                    
                    // 표준화: with-vacation과 동일하게 복호화된 상담사명 사용 (순위 목록 3·4위 실명 표시)
                    String consultantName = null;
                    String consultantEmail = null;
                    Map<String, String> decryptedData = userPersonalDataCacheService.getDecryptedUserData(consultant);
                    if (decryptedData != null) {
                        consultantName = decryptedData.get("name");
                        consultantEmail = decryptedData.get("email");
                    }
                    if (consultantName == null || consultantName.trim().isEmpty()) {
                        consultantName = encryptionUtil.safeDecrypt(consultant.getName());
                    }
                    if (consultantEmail == null || consultantEmail.trim().isEmpty()) {
                        consultantEmail = encryptionUtil.safeDecrypt(consultant.getEmail());
                    }
                    if (consultantName == null || consultantName.trim().isEmpty()) {
                        consultantName = consultant.getName() != null ? consultant.getName()
                                : AdminServiceUserFacingMessages.DISPLAY_NAME_UNKNOWN;
                    }

                    Map<String, Object> consultantStats = new HashMap<>();
                    consultantStats.put("consultantId", consultant.getId());
                    consultantStats.put("consultantName", consultantName);
                    consultantStats.put("consultantEmail", consultantEmail != null ? consultantEmail : consultant.getEmail());
                    consultantStats.put("consultantPhone", PhoneLogMasking.maskForLog(consultant.getPhone()));
                    consultantStats.put("specialization", consultant.getSpecialization());
                    consultantStats.put("grade", consultant.getGrade());
                    consultantStats.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
                    consultantStats.put("completedCount", completedCount);
                    consultantStats.put("totalCount", totalCount);
                    consultantStats.put("completionRate", totalCount > 0 ? 
                        Math.round((double) completedCount / totalCount * 100) : 0);
                    consultantStats.put("period", period != null ? period : AdminServiceUserFacingMessages.STATS_PERIOD_LABEL_ALL);
                    consultantStats.put("startDate", startDate.toString());
                    consultantStats.put("endDate", endDate.toString());
                    
                    statistics.add(consultantStats);
                    
                } catch (Exception e) {
                    log.warn("상담사 ID {} 통계 조회 실패: {}", consultant.getId(), e.getMessage());
                }
            }
            
            statistics.sort((a, b) -> {
                Integer countA = (Integer) a.get("completedCount");
                Integer countB = (Integer) b.get("completedCount");
                return countB.compareTo(countA);
            });
            
            log.info("✅ 상담 완료 건수 통계 조회 완료: {}명", statistics.size());
            return statistics;
            
        } catch (Exception e) {
            log.error("❌ 지점별 상담 완료 건수 통계 조회 실패: {}", e.getMessage(), e);
            return new ArrayList<>();
        }
    }
    
    @Override
    public List<Map<String, Object>> getAllSchedules() {
        return getSchedulesFiltered(null, null, null, null);
    }

    /**
     * 스케줄 목록의 clientId 기준 차량번호 배치 맵 ({@code clients.vehicle_plate}).
     *
     * @param tenantId 테넌트 ID
     * @param schedules 스케줄 목록
     * @return clientId → vehiclePlate
     * @since 2026-08-13
     */
    private Map<Long, String> buildVehiclePlateByClientIdForSchedules(String tenantId, List<Schedule> schedules) {
        if (tenantId == null || tenantId.isEmpty() || schedules == null || schedules.isEmpty()) {
            return Map.of();
        }
        List<Long> clientIds = schedules.stream()
                .map(Schedule::getClientId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (clientIds.isEmpty()) {
            return Map.of();
        }
        try {
            Map<Long, String> out = new HashMap<>();
            clientRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, clientIds)
                    .forEach(client -> out.put(client.getId(), client.getVehiclePlate()));
            return out;
        } catch (Exception e) {
            log.warn("⚠️ 내담자 차량번호 배치 조회 실패: tenantId={}, error={}", tenantId, e.getMessage());
            return Map.of();
        }
    }

    /**
     * 스케줄 목록의 consultantId 기준 차량번호 배치 맵 ({@code consultants.vehicle_plate}).
     *
     * @param tenantId 테넌트 ID
     * @param schedules 스케줄 목록
     * @return consultantId → vehiclePlate
     * @since 2026-09-04
     */
    private Map<Long, String> buildVehiclePlateByConsultantIdForSchedules(String tenantId, List<Schedule> schedules) {
        if (tenantId == null || tenantId.isEmpty() || schedules == null || schedules.isEmpty()) {
            return Map.of();
        }
        List<Long> consultantIds = schedules.stream()
                .map(Schedule::getConsultantId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (consultantIds.isEmpty()) {
            return Map.of();
        }
        try {
            Map<Long, String> out = new HashMap<>();
            consultantRepository.findByTenantIdAndIdInAndIsDeletedFalse(tenantId, consultantIds)
                    .forEach(consultant -> out.put(consultant.getId(), consultant.getVehiclePlate()));
            return out;
        } catch (Exception e) {
            log.warn("⚠️ 상담사 차량번호 배치 조회 실패: tenantId={}, error={}", tenantId, e.getMessage());
            return Map.of();
        }
    }
    
    @Override
    public Map<String, Object> getScheduleStatistics() {
        try {
            log.info("📊 스케줄 상태별 통계 조회 시작");
            
            log.debug("🔍 모든 스케줄 조회 중...");
            // 표준화 2025-12-05: BaseTenantAwareService 상속으로 getTenantId() 사용
            String tenantId = getTenantId();
            List<Schedule> allSchedules = scheduleRepository.findByTenantId(tenantId);
            log.info("📋 조회된 스케줄 수: {}", allSchedules.size());
            
            log.debug("📊 상태별 카운트 계산 중...");
            Map<String, Long> statusCount = allSchedules.stream()
                .collect(Collectors.groupingBy(
                    schedule -> {
                        String status = schedule.getStatus() != null ? schedule.getStatus().name() : "UNKNOWN";
                        log.trace("스케줄 ID {}: 상태 = {}", schedule.getId(), status);
                        return status;
                    },
                    Collectors.counting()
                ));
            log.info("📊 상태별 카운트: {}", statusCount);
            
            log.debug("👥 상담사별 완료 건수 계산 중...");
            Map<Long, Long> consultantCompletedCount = allSchedules.stream()
                .filter(schedule -> {
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    boolean isCompleted = ScheduleStatus.COMPLETED.equals(schedule.getStatus());
                    if (isCompleted) {
                        log.trace("완료된 스케줄 ID {}: 상담사 ID = {}", schedule.getId(), schedule.getConsultantId());
                    }
                    return isCompleted;
                })
                .filter(schedule -> schedule.getConsultantId() != null)
                .collect(Collectors.groupingBy(
                    Schedule::getConsultantId,
                    Collectors.counting()
                ));
            log.info("👥 상담사별 완료 건수: {}", consultantCompletedCount);
            
            Map<String, Object> statistics = new HashMap<>();
            statistics.put("totalSchedules", allSchedules.size());
            statistics.put("statusCount", statusCount);
            statistics.put("consultantCompletedCount", consultantCompletedCount);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            statistics.put("completedSchedules", statusCount.getOrDefault(ScheduleStatus.COMPLETED.name(), 0L));
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            statistics.put("bookedSchedules", statusCount.getOrDefault(ScheduleStatus.BOOKED.name(), 0L));
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            statistics.put("cancelledSchedules", statusCount.getOrDefault(ScheduleStatus.CANCELLED.name(), 0L));
            
            log.info("✅ 스케줄 통계 조회 완료: 총 {}개, 완료 {}개, 예약 {}개, 취소 {}개", 
                    allSchedules.size(), 
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    statusCount.getOrDefault(ScheduleStatus.COMPLETED.name(), 0L),
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    statusCount.getOrDefault(ScheduleStatus.BOOKED.name(), 0L),
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    statusCount.getOrDefault(ScheduleStatus.CANCELLED.name(), 0L));
            return statistics;
            
        } catch (Exception e) {
            log.error("❌ 스케줄 통계 조회 실패: {}", e.getMessage(), e);
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_SCHEDULE_STATS_QUERY_FAILED_FMT, e.getMessage()), e);
        }
    }
    
    @Override
    public Map<String, Object> getScheduleStatisticsByBranch(String branchCode) {
        try {
            log.info("📊 스케줄 상태별 통계 조회 시작");
            
            log.debug("🔍 지점별 스케줄 조회 중...");
            // 표준화 2025-12-05: BaseTenantAwareService 상속으로 getTenantId() 사용
            String tenantId = getTenantId();
            List<Schedule> allSchedules = scheduleRepository.findByTenantId(tenantId);
            List<Schedule> branchSchedules = allSchedules.stream()
                    // 표준화 2025-12-07: 브랜치 개념 제거됨, 필터링 제거
                    .filter(schedule -> true)
                    .collect(Collectors.toList());
            log.info("📋 조회된 스케줄 수: {} (전체: {})", branchSchedules.size(), allSchedules.size());
            
            log.debug("📊 상태별 카운트 계산 중...");
            Map<String, Long> statusCount = branchSchedules.stream()
                .collect(Collectors.groupingBy(
                    schedule -> {
                        String status = schedule.getStatus() != null ? schedule.getStatus().name() : "UNKNOWN";
                        log.trace("스케줄 ID {}: 상태 = {}", schedule.getId(), status);
                        return status;
                    },
                    Collectors.counting()
                ));
            log.info("📊 상태별 카운트: {}", statusCount);
            
            log.debug("👥 상담사별 완료 건수 계산 중...");
            Map<Long, Long> consultantCompletedCount = branchSchedules.stream()
                .filter(schedule -> {
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    boolean isCompleted = ScheduleStatus.COMPLETED.equals(schedule.getStatus());
                    if (isCompleted) {
                        log.trace("완료된 스케줄 ID {}: 상담사 ID = {}", schedule.getId(), schedule.getConsultantId());
                    }
                    return isCompleted;
                })
                .filter(schedule -> schedule.getConsultantId() != null)
                .collect(Collectors.groupingBy(
                    Schedule::getConsultantId,
                    Collectors.counting()
                ));
            log.info("👥 상담사별 완료 건수: {}", consultantCompletedCount);
            
            Map<String, Object> statistics = new HashMap<>();
            statistics.put("totalSchedules", branchSchedules.size());
            statistics.put("statusCount", statusCount);
            statistics.put("consultantCompletedCount", consultantCompletedCount);
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            statistics.put("completedSchedules", statusCount.getOrDefault(ScheduleStatus.COMPLETED.name(), 0L));
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            statistics.put("bookedSchedules", statusCount.getOrDefault(ScheduleStatus.BOOKED.name(), 0L));
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
            statistics.put("cancelledSchedules", statusCount.getOrDefault(ScheduleStatus.CANCELLED.name(), 0L));
            statistics.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
            
            log.info("✅ 스케줄 통계 조회 완료 (지점별): 총 {}개, 완료 {}개, 예약 {}개, 취소 {}개", 
                    branchSchedules.size(), 
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    statusCount.getOrDefault(ScheduleStatus.COMPLETED.name(), 0L),
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    statusCount.getOrDefault(ScheduleStatus.BOOKED.name(), 0L),
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    statusCount.getOrDefault(ScheduleStatus.CANCELLED.name(), 0L));
            return statistics;
            
        } catch (Exception e) {
            log.error("❌ 스케줄 통계 조회 실패 (지점별): {}", e.getMessage(), e);
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_SCHEDULE_STATS_QUERY_FAILED_FMT, e.getMessage()), e);
        }
    }
    
    /**
     * 스케줄 자동 완료 처리 및 상담일지 미작성 알림 (수동 실행).
     *
     * <p>2026-10-05 (#1407·#1408 검증 FAIL 보완)</p>
     * <ul>
     *   <li><b>동시 실행 차단</b> — 호출 진입점(AdminController)이 배치와 같은 run lock
     *       ({@link ScheduleAutoCompleteService#runExclusively}) 으로 직렬화한다.</li>
     *   <li><b>멱등성</b> — 일정별로 최신 상태를 다시 읽어 이미 {@code BOOKED} 가 아니면 건너뛴다.
     *       따라서 두 번째 호출은 회기를 다시 차감하지 않는다(0건).</li>
     *   <li><b>오류 문구</b> — 실패 응답에 원시 예외 문구를 싣지 않는다.</li>
     * </ul>
     * <p>처리 규칙 자체는 바꾸지 않는다: 지난 {@code BOOKED} 일정은 상담일지 작성 여부와 무관하게
     * 완료 처리·회기 차감되고, 일지가 없으면 추가로 미작성 알림 메시지를 보낸다.</p>
     *
     * @return 처리 결과 (완료 건수·알림 건수·대상 상담사)
     */
    @Override
    public Map<String, Object> autoCompleteSchedulesWithReminder() {
        String tenantId = getTenantIdOrNull();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            Map<String, Object> errorResult = new HashMap<>();
            errorResult.put("success", false);
            errorResult.put("message", ScheduleAutoCompleteService.TENANT_REQUIRED);
            errorResult.put("completedSchedules", 0);
            errorResult.put("reminderMessagesSent", 0);
            return errorResult;
        }
        return runAutoCompleteWithReminder(tenantId);
    }

    /**
     * 자동 완료 + 미작성 알림 본 처리 (진입점의 run lock 안에서만 호출된다).
     *
     * @param tenantId 호출자 테넌트 ID
     * @return 처리 결과
     */
    private Map<String, Object> runAutoCompleteWithReminder(String tenantId) {
        try {
            log.info("🔄 스케줄 자동 완료 처리 및 상담일지 미작성 알림 시작");

            List<Schedule> expiredSchedules = scheduleRepository.findByDateBeforeAndStatus(
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                tenantId, LocalDate.now(), ScheduleStatus.BOOKED);

            int completedCount = 0;
            int reminderSentCount = 0;
            List<Long> consultantIdsWithReminder = new ArrayList<>();

            for (Schedule candidate : expiredSchedules) {
                try {
                    // 멱등성: 최신 상태를 다시 읽어 이미 완료·취소된 일정은 건너뛴다 (재차감 방지).
                    Schedule schedule = scheduleRepository
                            .findByTenantIdAndId(tenantId, candidate.getId())
                            .orElse(null);
                    if (schedule == null || !ScheduleStatus.BOOKED.equals(schedule.getStatus())) {
                        continue;
                    }
                    scheduleService.deductSessionAtCompletionIfNeeded(schedule);
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                    schedule.setStatus(ScheduleStatus.COMPLETED);
                    schedule.setUpdatedAt(LocalDateTime.now());
                    scheduleRepository.save(schedule);
                    salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(schedule);
                    scheduleService.dispatchSessionLifecycleAfterCompletion(schedule);
                    completedCount++;

                    boolean hasConsultationRecord = checkConsultationRecord(schedule);

                    if (!hasConsultationRecord) {
                        sendConsultationReminderMessage(schedule);
                        reminderSentCount++;

                        if (!consultantIdsWithReminder.contains(schedule.getConsultantId())) {
                            consultantIdsWithReminder.add(schedule.getConsultantId());
                        }
                    }

                } catch (Exception e) {
                    log.error("❌ 스케줄 ID {} 자동 완료 처리 실패", candidate.getId(), e);
                }
            }

            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("completedSchedules", completedCount);
            result.put("reminderMessagesSent", reminderSentCount);
            result.put("consultantsNotified", consultantIdsWithReminder.size());
            result.put("consultantIds", consultantIdsWithReminder);
            result.put("message", String.format(AdminServiceUserFacingMessages.MSG_SCHEDULE_AUTO_COMPLETE_SUCCESS_FMT,
                completedCount, consultantIdsWithReminder.size()));

            log.info("✅ 스케줄 자동 완료 처리 완료: 완료 {}개, 알림 발송 {}개", completedCount, reminderSentCount);
            return result;

        } catch (Exception e) {
            // 원시 예외 문구(SQL·프로시저 부재 등)를 응답에 싣지 않는다. 추적은 traceId 로그로만.
            String traceId = ServerErrorResponses.logInternalError("스케줄 자동 완료 처리", e);
            Map<String, Object> errorResult = new HashMap<>();
            errorResult.put("success", false);
            errorResult.put("message", AdminServiceUserFacingMessages.MSG_SCHEDULE_AUTO_COMPLETE_FAILED);
            errorResult.put(ServerErrorResponses.TRACE_ID_KEY, traceId);
            errorResult.put("completedSchedules", 0);
            errorResult.put("reminderMessagesSent", 0);
            return errorResult;
        }
    }
    
     /**
     * 상담일지 작성 여부 확인 (회기권 + 타기관, schedule id only SSOT).
     *
     * <p>일자 B(consultant+client+sessionDate) 는 사용하지 않음.
     * {@link ScheduleService#hasActiveConsultationLogSsot} 위임.</p>
     *
     * @param schedule 대상 일정
     * @return 일지 존재 여부
     */
    private boolean checkConsultationRecord(Schedule schedule) {
        try {
            if (schedule == null || schedule.getId() == null) {
                return false;
            }
            String tenantId = schedule.getTenantId();
            if (tenantId == null || tenantId.isEmpty()) {
                tenantId = TenantContextHolder.getTenantId();
            }
            if (tenantId == null || tenantId.isEmpty()) {
                log.warn("상담일지 작성 여부 확인 스킵: tenantId 없음 scheduleId={}", schedule.getId());
                return false;
            }
            return scheduleService.hasActiveConsultationLogSsot(tenantId, schedule.getId());
        } catch (Exception e) {
            log.warn("상담일지 작성 여부 확인 실패: {}", e.getMessage());
            return false;
        }
    }
    
     /**
     * 상담일지 작성 독려 메시지 발송
     */
    private void sendConsultationReminderMessage(Schedule schedule) {
        try {
            if (schedule.getConsultantId() == null || schedule.getClientId() == null) {
                log.warn("스케줄 ID {} 상담사 또는 내담자 정보가 없어 메시지 발송을 건너뜁니다.", schedule.getId());
                return;
            }
            
            String title = AdminServiceUserFacingMessages.MSG_CONSULTATION_DIARY_REMINDER_TITLE;
            String content = String.format(
                AdminServiceUserFacingMessages.MSG_CONSULTATION_DIARY_REMINDER_BODY_FMT,
                schedule.getDate(),
                schedule.getDate(),
                schedule.getStartTime(),
                schedule.getEndTime(),
                schedule.getClientId() // 실제로는 내담자 이름을 조회해야 함
            );
            
            // 표준화 2025-12-05: sendMessage 메서드 시그니처에 맞게 수정 (senderType 추가)
            consultationMessageService.sendMessage(
                schedule.getConsultantId(),
                schedule.getClientId(),
                null, // consultationId는 null
                UserRole.ADMIN.name(), // senderType: 관리자가 발신
                title,
                content,
                "REMINDER", // 메시지 타입
                true, // 중요 메시지
                false // 긴급 메시지 아님
            );
            
            log.info("📨 상담일지 작성 독려 메시지 발송 완료: 상담사 ID={}, 스케줄 ID={}", 
                schedule.getConsultantId(), schedule.getId());
                
        } catch (Exception e) {
            log.error("❌ 상담일지 작성 독려 메시지 발송 실패: 스케줄 ID={}, error={}", 
                schedule.getId(), e.getMessage());
        }
    }
    
    /**
     * 상담 완료 추이에 쓸 일자별 완료 건수. 상담사 수만큼 쿼리하지 않는다.
     *
     * @param tenantId 테넌트 ID. 없으면 조회하지 않는다
     * @param consultants 집계 대상 상담사
     * @param start 시작일(포함)
     * @param end 종료일(포함)
     * @return 일자 → 완료 건수
     */
    private Map<LocalDate, Long> loadCompletedCountsByDate(
            String tenantId, List<User> consultants, LocalDate start, LocalDate end) {
        if (tenantId == null || tenantId.isEmpty() || start == null || end == null) {
            return Map.of();
        }
        List<Long> consultantIds = consultantActorIds(consultants);
        if (consultantIds.isEmpty()) {
            return Map.of();
        }
        return ConsultationCompletionCountIndex.byDate(
                scheduleRepository.countCompletedByDateForConsultantIds(
                        tenantId, ScheduleStatus.COMPLETED, consultantIds, start, end));
    }

    /**
     * @param consultants 상담사 목록
     * @return null ID 를 뺀 상담사 ID
     */
    private List<Long> consultantActorIds(List<User> consultants) {
        if (consultants == null || consultants.isEmpty()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (User consultant : consultants) {
            if (consultant != null && consultant.getId() != null) {
                ids.add(consultant.getId());
            }
        }
        return ids;
    }

     /**
     * 상담사별 완료된 스케줄 건수 조회 (기간별)
     */
    private int getCompletedScheduleCount(Long consultantId, LocalDate startDate, LocalDate endDate) {
        try {
            String tenantId = getTenantIdOrNull();
            // 표준화 2025-12-06: deprecated 메서드 대체
            String currentTenantId = TenantContextHolder.getTenantId();
            if (currentTenantId == null) {
                currentTenantId = tenantId; // 파라미터에서 가져온 tenantId 사용
            }
            List<Schedule> completedSchedules = currentTenantId != null
                ? scheduleRepository.findByTenantIdAndConsultantIdAndStatusAndDateBetween(
                    currentTenantId, consultantId, ScheduleStatus.COMPLETED, startDate, endDate)
                : new ArrayList<>(); // tenantId가 없으면 빈 리스트 반환
            return completedSchedules.size();
        } catch (Exception e) {
            log.warn("상담사 {} 완료 스케줄 건수 조회 실패: {}", consultantId, e.getMessage());
            return 0;
        }
    }
    
     /**
     * 상담사별 총 스케줄 건수 조회
     */
    private long getTotalScheduleCount(Long consultantId) {
        try {
            String tenantId = getTenantIdOrNull();
            if (tenantId == null) {
                log.error("❌ tenantId가 설정되지 않았습니다");
                return 0;
            }
            return scheduleRepository.countByConsultantId(tenantId, consultantId);
        } catch (Exception e) {
            log.warn("상담사 {} 총 스케줄 건수 조회 실패: {}", consultantId, e.getMessage());
            return 0;
        }
    }
    
    /**
     * 전화만 등록 시 DB NOT NULL용 합성 이메일을 테넌트 범위에서 유일하게 할당합니다.
     *
     * @param normalizedDigits 정규화된 휴대폰 숫자열
     * @param tenantId         테넌트 ID
     * @return 평문 합성 이메일
     */
    private String allocateUniqueSyntheticEmailForClient(String normalizedDigits, String tenantId) {
        String sanitized = ClientRegistrationConstants.sanitizeTenantIdForSyntheticEmailDomain(tenantId);
        for (int i = 0; i < 1000; i++) {
            String candidate = ClientRegistrationConstants.buildSyntheticEmail(normalizedDigits, sanitized, i);
            String enc = encryptionUtil.safeEncrypt(candidate);
            if (!userRepository.existsByTenantIdAndEmail(tenantId, enc)) {
                return candidate;
            }
        }
        throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_SYNTHETIC_EMAIL_ALLOCATION_FAILED);
    }

    /**
     * 차량번호 로그용 마스킹 (평문 전체 출력 금지).
     */
    private String maskVehiclePlate(String plate) {
        if (plate == null || plate.isEmpty()) {
            return "(없음)";
        }
        if (plate.length() <= 2) {
            return "**";
        }
        return plate.charAt(0) + "***" + plate.charAt(plate.length() - 1);
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<User> getUsers(boolean includeInactive, String role, String branchCode) {
        // 표준화 2025-12-06: 브랜치 코드 사용 금지 - branchCode 파라미터는 무시하고 tenantId만 사용
        if (branchCode != null && !branchCode.isEmpty()) {
            // 표준화 2025-12-07: 브랜치 개념 제거됨, 로그에서 branchCode 제거
            log.warn("⚠️ 브랜치 코드는 더 이상 사용하지 않습니다. 파라미터는 무시됩니다.");
        }
        log.info("🔍 사용자 목록 조회: includeInactive={}, role={}", includeInactive, role);
        try {
            // 표준화 2025-12-06: BaseTenantAwareService 상속으로 getTenantId() 사용, 브랜치 코드 무시
            String tenantId = getTenantId();
            
            List<User> users;
            
            if (role != null && !role.isEmpty()) {
                UserRole userRole = UserRole.valueOf(role);
                users = userRepository.findByTenantIdAndRoleAndIsActive(tenantId, userRole, includeInactive ? null : true);
            } else {
                if (includeInactive) {
                    users = userRepository.findByTenantId(tenantId);
                } else {
                    users = userRepository.findByIsActive(tenantId, true);
                }
            }
            
            log.info("✅ 사용자 목록 조회 완료: {}명", users.size());
            return users;
        } catch (Exception e) {
            log.error("❌ 사용자 목록 조회 중 오류 발생: {}", e.getMessage(), e);
            return List.of();
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public User getUserById(Long id) {
        log.info("🔍 사용자 ID로 조회: {}", id);
        try {
            return userRepository.findByTenantIdAndId(getTenantId(), id).orElse(null);
        } catch (Exception e) {
            log.error("❌ 사용자 조회 중 오류 발생: {}", e.getMessage(), e);
            return null;
        }
    }
    
    @Override
    @Transactional
    public User changeUserRole(Long userId, String newRole) {
        log.info("🔧 사용자 역할 변경: userId={}, newRole={}", userId, newRole);
        try {
            User user = userRepository.findByTenantIdAndId(getTenantId(), userId).orElse(null);
            if (user == null) {
                log.warn("❌ 사용자를 찾을 수 없습니다: userId={}", userId);
                return null;
            }
            
            UserRole role = UserRole.valueOf(newRole);
            user.setRole(role);
            user.setUpdatedAt(LocalDateTime.now());
            
            User savedUser = userRepository.save(user);
            
            log.info("✅ 사용자 역할 변경 완료: userId={}, oldRole={}, newRole={}", 
                    userId, user.getRole(), newRole);
            
            return savedUser;
        } catch (Exception e) {
            log.error("❌ 사용자 역할 변경 중 오류 발생: {}", e.getMessage(), e);
            throw new RuntimeException(String.format(
                    AdminServiceUserFacingMessages.MSG_USER_ROLE_CHANGE_FAILED_FMT, e.getMessage()));
        }
    }

    @Override
    @Transactional
    public User updateCounselingEnabled(Long userId, boolean counselingEnabled) {
        String tenantId = getTenantId();
        User user = userRepository.findByTenantIdAndId(tenantId, userId)
                .orElseThrow(() -> new EntityNotFoundException("사용자", userId));
        if (user.getRole() != UserRole.ADMIN) {
            throw new IllegalArgumentException(AdminServiceUserFacingMessages.MSG_COUNSELING_ENABLED_ADMIN_ONLY);
        }
        user.setCounselingEnabled(counselingEnabled);
        return userRepository.save(user);
    }
    
    @Override
    public Map<String, Object> mergeDuplicateMappings() {
        Map<String, Object> result = new HashMap<>();
        int mergedCount = 0;
        int deletedCount = 0;
        
        try {
            log.info("🔄 중복 매칭 통합 시작");
            
            // 표준화 2025-12-05: tenantId 필터링 필수
            String tenantId = getTenantId();
            List<ConsultantClientMapping> allMappings = mappingRepository
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                .findByTenantIdAndStatus(tenantId, ConsultantClientMapping.MappingStatus.ACTIVE);
            
            // 월 정액은 기간별로 여러 개가 정상이므로 중복으로 보지 않는다.
            Map<String, List<ConsultantClientMapping>> groupedMappings = allMappings.stream()
                .filter(mapping -> !mapping.isMonthlySubscription())
                .collect(Collectors.groupingBy(mapping -> 
                    mapping.getConsultant().getId() + "-" + mapping.getClient().getId()));
            
            for (Map.Entry<String, List<ConsultantClientMapping>> entry : groupedMappings.entrySet()) {
                List<ConsultantClientMapping> mappings = entry.getValue();
                
                if (mappings.size() > 1) {
                    log.info("🔍 중복 매칭 발견: 개수={}", 
                        mappings.size());
                    
                    ConsultantClientMapping primaryMapping = mappings.stream()
                        .max(Comparator.comparing(ConsultantClientMapping::getCreatedAt))
                        .orElse(mappings.get(0));
                    
                    int totalSessions = mappings.stream()
                        .mapToInt(ConsultantClientMapping::getTotalSessions)
                        .sum();
                    int usedSessions = mappings.stream()
                        .mapToInt(ConsultantClientMapping::getUsedSessions)
                        .sum();
                    int remainingSessions = totalSessions - usedSessions;
                    
                    primaryMapping.setTotalSessions(totalSessions);
                    primaryMapping.setUsedSessions(usedSessions);
                    primaryMapping.setRemainingSessions(remainingSessions);
                    primaryMapping.setNotes("중복 매칭 통합으로 생성됨");
                    
                    mappingRepository.save(primaryMapping);
                    mergedCount++;
                    
                    List<ConsultantClientMapping> toDelete = mappings.stream()
                        .filter(m -> !m.getId().equals(primaryMapping.getId()))
                        .collect(Collectors.toList());
                    
                    for (ConsultantClientMapping mapping : toDelete) {
                        mapping.setStatus(ConsultantClientMapping.MappingStatus.TERMINATED);
                        mapping.setNotes(AdminServiceUserFacingMessages.NOTES_DUPLICATE_MAPPING_MERGE_TERMINATED);
                        mappingRepository.save(mapping);
                        deletedCount++;
                    }
                    
                    log.info("✅ 중복 매칭 통합 완료: 통합된 회기수={}", 
                        totalSessions);
                }
            }
            
            result.put("success", true);
            result.put("mergedCount", mergedCount);
            result.put("deletedCount", deletedCount);
            result.put("message", String.format(AdminServiceUserFacingMessages.MSG_DUPLICATE_MAPPING_MERGE_SUCCESS_FMT, 
                mergedCount, deletedCount));
            
            log.info("✅ 중복 매칭 통합 완료: {}개 그룹 통합, {}개 매칭 종료", mergedCount, deletedCount);
            
        } catch (Exception e) {
            log.error("❌ 중복 매칭 통합 실패", e);
            result.put("success", false);
            result.put("error", e.getMessage());
        }
        
        return result;
    }
    
    @Override
    public List<Map<String, Object>> findDuplicateMappings() {
        List<Map<String, Object>> duplicates = new ArrayList<>();
        
        try {
            log.info("🔍 중복 매칭 조회 시작");
            
            // 표준화 2025-12-05: tenantId 필터링 필수
            String tenantId = getTenantId();
            List<ConsultantClientMapping> allMappings = mappingRepository
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. CommonCodeService 사용
                .findByTenantIdAndStatus(tenantId, ConsultantClientMapping.MappingStatus.ACTIVE);
            
            // 월 정액은 기간별로 여러 개가 정상이므로 중복으로 보지 않는다.
            Map<String, List<ConsultantClientMapping>> groupedMappings = allMappings.stream()
                .filter(mapping -> !mapping.isMonthlySubscription())
                .collect(Collectors.groupingBy(mapping -> 
                    mapping.getConsultant().getId() + "-" + mapping.getClient().getId()));
            
            for (Map.Entry<String, List<ConsultantClientMapping>> entry : groupedMappings.entrySet()) {
                List<ConsultantClientMapping> mappings = entry.getValue();
                
                if (mappings.size() > 1) {
                    Map<String, Object> duplicateGroup = new HashMap<>();
                    duplicateGroup.put("consultantId", mappings.get(0).getConsultant().getId());
                    duplicateGroup.put("consultantName", mappings.get(0).getConsultant().getName());
                    duplicateGroup.put("clientId", mappings.get(0).getClient().getId());
                    duplicateGroup.put("clientName", mappings.get(0).getClient().getName());
                    duplicateGroup.put("mappingCount", mappings.size());
                    duplicateGroup.put("mappings", mappings.stream().map(mapping -> {
                        Map<String, Object> mappingInfo = new HashMap<>();
                        mappingInfo.put("id", mapping.getId());
                        mappingInfo.put("totalSessions", mapping.getTotalSessions());
                        mappingInfo.put("usedSessions", mapping.getUsedSessions());
                        mappingInfo.put("remainingSessions", mapping.getRemainingSessions());
                        mappingInfo.put("createdAt", mapping.getCreatedAt());
                        mappingInfo.put("status", mapping.getStatus());
                        return mappingInfo;
                    }).collect(Collectors.toList()));
                    
                    duplicates.add(duplicateGroup);
                }
            }
            
            log.info("🔍 중복 매칭 조회 완료: {}개 그룹", duplicates.size());
            
        } catch (Exception e) {
            log.error("❌ 중복 매칭 조회 실패", e);
        }
        
        return duplicates;
    }
    
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getConsultantVacationStats(String period) {
        log.info("📊 상담사별 휴가 통계 조회: period={}", period);
        
        Map<String, Object> result = new HashMap<>();
        
        try {
            LocalDate startDate = getVacationPeriodStartDate(period);
            LocalDate endDate = LocalDate.now().plusMonths(1); // 미래 1개월까지 포함
            
            log.info("📅 휴가 통계 조회 기간: {} ~ {} (period={})", startDate, endDate, period);
            
            String tenantId = getTenantIdOrNull();
            if (tenantId == null) {
                log.error("❌ tenantId가 설정되지 않았습니다");
                return new HashMap<>();
            }
            
            List<User> activeConsultants = userRepository.findByTenantIdAndRolesInAndIsActiveTrueAndIsDeletedFalse(
                    tenantId, UserRole.getProfessionalProviderRoles());
            log.info("👥 활성 상담사 수: {}명", activeConsultants.size());
            
            List<Map<String, Object>> consultantStats = new ArrayList<>();
            double totalVacationDays = 0.0;
            
            for (User consultant : activeConsultants) {
                Map<String, Object> consultantData = new HashMap<>();
                consultantData.put("consultantId", consultant.getId());
                consultantData.put("consultantName", consultant.getName());
                consultantData.put("email", consultant.getEmail());
                
                double vacationCount = getConsultantVacationCount(consultant.getId(), startDate, endDate);
                consultantData.put("vacationDays", vacationCount);
                
                Map<String, Integer> vacationByType = getVacationCountByType(consultant.getId(), startDate, endDate);
                consultantData.put("vacationByType", vacationByType);
                
                Map<String, Double> vacationDaysByType = getVacationDaysByType(consultant.getId(), startDate, endDate);
                consultantData.put("vacationDaysByType", vacationDaysByType);
                
                log.info("🏖️ 상담사 ID {} 휴가 통계: 총 {}일, 유형별 개수={}, 유형별 일수={}", 
                    consultant.getId(), vacationCount, vacationByType, vacationDaysByType);
                
                LocalDate lastVacationDate = getLastVacationDate(consultant.getId());
                consultantData.put("lastVacationDate", lastVacationDate != null ? lastVacationDate.toString() : null);
                
                consultantStats.add(consultantData);
                totalVacationDays += vacationCount;
            }
            
            Map<String, Object> summary = new HashMap<>();
            summary.put("totalConsultants", activeConsultants.size());
            summary.put("totalVacationDays", totalVacationDays);
            summary.put("averageVacationDays", activeConsultants.size() > 0 ? 
                (double) totalVacationDays / activeConsultants.size() : 0.0);
            
            List<Map<String, Object>> topVacationConsultants = consultantStats.stream()
                .sorted((a, b) -> Double.compare((Double) b.get("vacationDays"), (Double) a.get("vacationDays")))
                .limit(3)
                .collect(Collectors.toList());
            
            result.put("success", true);
            result.put("period", period);
            result.put("startDate", startDate.toString());
            result.put("endDate", endDate.toString());
            result.put("summary", summary);
            result.put("consultantStats", consultantStats);
            result.put("topVacationConsultants", topVacationConsultants);
            
            log.info("✅ 상담사별 휴가 통계 조회 완료: 총 {}명, 총 휴가 {}일", 
                activeConsultants.size(), totalVacationDays);
            
        } catch (Exception e) {
            log.error("❌ 상담사별 휴가 통계 조회 실패: {}", e.getMessage(), e);
            result.put("success", false);
            result.put("message", String.format(AdminServiceUserFacingMessages.MSG_VACATION_STATS_QUERY_FAILED_FMT,
                    e.getMessage()));
        }
        
        return result;
    }
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getConsultantVacationStatsByBranch(String period, String branchCode) {
        log.info("📊 상담사 휴가 통계 조회: period={}", period);
        
        Map<String, Object> result = new HashMap<>();
        
        try {
            LocalDate startDate = getVacationPeriodStartDate(period);
            LocalDate endDate = LocalDate.now().plusMonths(1); // 미래 1개월까지 포함
            
            log.info("📅 휴가 통계 조회 기간: {} ~ {} (period={})", startDate, endDate, period);
            
            String tenantId = getTenantIdOrNull();
            if (tenantId == null) {
                log.error("❌ tenantId가 설정되지 않았습니다");
                return new HashMap<>();
            }
            
            List<User> activeConsultants;
            if (branchCode == null || branchCode.trim().isEmpty()) {
                activeConsultants = new ArrayList<>();
            } else {
                try {
                    Branch branch = branchService.getBranchByCode(branchCode);
                    activeConsultants = userRepository.findByBranchAndRolesInAndIsDeletedFalseOrderByUserId(tenantId,
                            branch.getId(), UserRole.getProfessionalProviderRoles());
                    activeConsultants = activeConsultants.stream()
                        .filter(u -> Boolean.TRUE.equals(u.getIsActive()))
                        .collect(Collectors.toList());
                } catch (com.coresolution.consultation.exception.EntityNotFoundException e) {
                    // 표준화 2025-12-07: 브랜치 개념 제거됨, 로그 제거
                // log.warn("브랜치를 찾을 수 없습니다: {}", branchCode);
                    activeConsultants = new ArrayList<>();
                }
            }
            log.info("👥 활성 상담사 수: {}명", activeConsultants.size());
            
            List<Map<String, Object>> consultantStats = new ArrayList<>();
            double totalVacationDays = 0.0;
            
            for (User consultant : activeConsultants) {
                Map<String, Object> consultantData = new HashMap<>();
                consultantData.put("consultantId", consultant.getId());
                consultantData.put("consultantName", consultant.getUserId());
                consultantData.put("consultantEmail", consultant.getEmail());
                consultantData.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
                
                double vacationDays = getConsultantVacationCount(consultant.getId(), startDate, endDate);
                consultantData.put("vacationDays", vacationDays);
                totalVacationDays += vacationDays;
                
                Map<String, Double> vacationByType = new HashMap<>();
                vacationByType.put("annual", vacationDays);
                vacationByType.put("sick", 0.0);
                vacationByType.put("personal", 0.0);
                consultantData.put("vacationByType", vacationByType);
                
                consultantStats.add(consultantData);
            }
            
            consultantStats.sort((a, b) -> Double.compare(
                (Double) b.get("vacationDays"), 
                (Double) a.get("vacationDays")
            ));
            
            List<Map<String, Object>> topVacationConsultants = consultantStats.stream()
                .limit(5)
                .collect(Collectors.toList());
            
            Map<String, Object> summary = new HashMap<>();
            summary.put("totalConsultants", activeConsultants.size());
            summary.put("totalVacationDays", totalVacationDays);
            summary.put("averageVacationDays", activeConsultants.isEmpty() ? 0.0 : totalVacationDays / activeConsultants.size());
            summary.put("branchCode", null); // 표준화 2025-12-07: 브랜치 개념 제거됨
            
            result.put("success", true);
            result.put("summary", summary);
            result.put("consultantStats", consultantStats);
            result.put("topVacationConsultants", topVacationConsultants);
            
            log.info("✅ 지점별 상담사 휴가 통계 조회 완료: 지점={}, 총 {}명, 총 휴가 {}일", 
                branchCode, activeConsultants.size(), totalVacationDays);
            
        } catch (Exception e) {
            log.error("❌ 지점별 상담사 휴가 통계 조회 실패: {}", e.getMessage(), e);
            result.put("success", false);
            result.put("message", String.format(AdminServiceUserFacingMessages.MSG_VACATION_STATS_BY_BRANCH_FAILED_FMT,
                    e.getMessage()));
        }
        
        return result;
    }
    
     /**
     * 휴가 기간 시작일 계산
     */
    private LocalDate getVacationPeriodStartDate(String period) {
        LocalDate now = LocalDate.now();
        if (period == null) {
            return now.minusMonths(1); // 기본값: 1개월
        }
        
        switch (period.toLowerCase()) {
            case "week":
                return now.minusWeeks(1);
            case "month":
                return now.minusMonths(1);
            case "quarter":
                return now.minusMonths(3);
            case "year":
                return now.minusYears(1);
            default:
                return now.minusMonths(1); // 기본값: 1개월
        }
    }
    
     /**
     * 상담사의 특정 기간 휴가 일수 조회 (가중치 적용)
     */
    private double getConsultantVacationCount(Long consultantId, LocalDate startDate, LocalDate endDate) {
        try {
            List<Map<String, Object>> vacations = consultantAvailabilityService.getVacations(
                consultantId, 
                startDate.toString(), 
                endDate.toString()
            );
            
            double totalDays = vacations.stream()
                .filter(vacation -> Boolean.TRUE.equals(vacation.get("isApproved")))
                .mapToDouble(vacation -> getVacationWeight((String) vacation.get("type")))
                .sum();
            
            log.debug("상담사 {} 휴가 일수: {}일 ({}~{})", consultantId, totalDays, startDate, endDate);
            return totalDays;
            
        } catch (Exception e) {
            log.error("상담사 휴가 일수 조회 실패: consultantId={}", consultantId, e);
            return 0.0;
        }
    }
    
     /**
     * 휴가 유형별 가중치 반환
     */
    private double getVacationWeight(String vacationType) {
        if (vacationType == null) {
            return 1.0; // 기본값: 종일
        }
        
        switch (vacationType.toUpperCase()) {
            case "MORNING_HALF_1": // 오전 반반차 1
            case "MORNING_HALF_2": // 오전 반반차 2  
            case "AFTERNOON_HALF_1": // 오후 반반차 1
            case "AFTERNOON_HALF_2": // 오후 반반차 2
            case "QUARTER": 
            case "QUARTER_DAY":
                return 0.25;
                
            case "MORNING": // 오전 반차
            case "AFTERNOON": // 오후 반차
            case "MORNING_HALF_DAY": // 오전반차
            case "AFTERNOON_HALF_DAY": // 오후반차
            case "HALF": 
            case "HALF_DAY":
                return 0.5;
                
            case "ALL_DAY": // 하루 종일
            case "FULL_DAY": // 종일
            case "FULL":
            default:
                return 1.0;
        }
    }
    
     /**
     * 휴가 유형별 개수 조회
     */
    private Map<String, Integer> getVacationCountByType(Long consultantId, LocalDate startDate, LocalDate endDate) {
        Map<String, Integer> vacationByType = new HashMap<>();
        
        try {
            List<Map<String, Object>> vacations = consultantAvailabilityService.getVacations(
                consultantId, 
                startDate.toString(), 
                endDate.toString()
            );
            
            for (Map<String, Object> vacation : vacations) {
                if (Boolean.TRUE.equals(vacation.get("isApproved"))) {
                    String typeName = (String) vacation.get("typeName");
                    String type = (String) vacation.get("type");
                    
                    if (typeName == null && type != null) {
                        typeName = mapVacationTypeToCategory(type);
                    }
                    
                    if (typeName != null) {
                        vacationByType.merge(typeName, 1, Integer::sum);
                    }
                }
            }
            
            if (!vacationByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL)) {
                vacationByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL, 0);
            }
            if (!vacationByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_HALF_DAY)) {
                vacationByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_HALF_DAY, 0);
            }
            if (!vacationByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_QUARTER_DAY)) {
                vacationByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_QUARTER_DAY, 0);
            }
            if (!vacationByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL)) {
                vacationByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL, 0);
            }
            
        } catch (Exception e) {
            log.error("휴가 유형별 개수 조회 실패: consultantId={}", consultantId, e);
            vacationByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL, 0);
            vacationByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_SICK, 0);
            vacationByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL, 0);
        }
        
        return vacationByType;
    }
    
     /**
     * 휴가 유형별 일수 조회 (가중치 적용)
     */
    private Map<String, Double> getVacationDaysByType(Long consultantId, LocalDate startDate, LocalDate endDate) {
        Map<String, Double> vacationDaysByType = new HashMap<>();
        
        try {
            List<Map<String, Object>> vacations = consultantAvailabilityService.getVacations(
                consultantId, 
                startDate.toString(), 
                endDate.toString()
            );
            
            log.info("🔍 상담사 {} 휴가 데이터 분석 시작: 총 {}개 휴가", consultantId, vacations.size());
            
            for (Map<String, Object> vacation : vacations) {
                log.info("📋 휴가 데이터: {}", vacation);
                
                if (Boolean.TRUE.equals(vacation.get("isApproved"))) {
                    String typeName = (String) vacation.get("typeName");
                    String type = (String) vacation.get("type");
                    double weight = getVacationWeight(type);
                    
                    if (typeName == null && type != null) {
                        typeName = mapVacationTypeToCategory(type);
                    }
                    
                    log.info("✅ 휴가 처리: type={}, typeName={}, weight={}", type, typeName, weight);
                    
                    if (typeName != null) {
                        vacationDaysByType.merge(typeName, weight, Double::sum);
                    }
                } else {
                    log.warn("⚠️ 미승인 휴가 스킵: {}", vacation);
                }
            }
            
            log.info("📊 최종 휴가 유형별 일수: {}", vacationDaysByType);
            
            if (!vacationDaysByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL)) {
                vacationDaysByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL, 0.0);
            }
            if (!vacationDaysByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_HALF_DAY)) {
                vacationDaysByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_HALF_DAY, 0.0);
            }
            if (!vacationDaysByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_QUARTER_DAY)) {
                vacationDaysByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_QUARTER_DAY, 0.0);
            }
            if (!vacationDaysByType.containsKey(AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL)) {
                vacationDaysByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL, 0.0);
            }
            
        } catch (Exception e) {
            log.error("휴가 유형별 일수 조회 실패: consultantId={}", consultantId, e);
            vacationDaysByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL, 0.0);
            vacationDaysByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_SICK, 0.0);
            vacationDaysByType.put(AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL, 0.0);
        }
        
        return vacationDaysByType;
    }
    
     /**
     * 최근 휴가 일자 조회
     */
    private LocalDate getLastVacationDate(Long consultantId) {
        try {
            List<Map<String, Object>> vacations = consultantAvailabilityService.getVacations(
                consultantId, 
                null, // 전체 기간
                null
            );
            
            return vacations.stream()
                .filter(vacation -> Boolean.TRUE.equals(vacation.get("isApproved")))
                .map(vacation -> {
                    try {
                        String dateStr = (String) vacation.get("date");
                        return LocalDate.parse(dateStr);
                    } catch (Exception e) {
                        return null;
                    }
                })
                .filter(date -> date != null)
                .max(LocalDate::compareTo)
                .orElse(null);
                
        } catch (Exception e) {
            log.error("최근 휴가 일자 조회 실패: consultantId={}", consultantId, e);
            return null;
        }
    }
    
     /**
     * 휴가 유형을 카테고리로 매칭 (한글명도 처리)
     */
    private String mapVacationTypeToCategory(String vacationType) {
        if (vacationType == null) {
            return AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL;
        }
        
        String type = vacationType.toUpperCase();
        
        switch (type) {
            case "MORNING_HALF_1":
            case "MORNING_HALF_2":
            case "AFTERNOON_HALF_1":
            case "AFTERNOON_HALF_2":
                return AdminServiceUserFacingMessages.VACATION_CATEGORY_QUARTER_DAY;
                
            case "MORNING":
            case "AFTERNOON":
            case "MORNING_HALF_DAY":
            case "AFTERNOON_HALF_DAY":
                return AdminServiceUserFacingMessages.VACATION_CATEGORY_HALF_DAY;
                
            case "CUSTOM_TIME":
                return AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL;
                
            case "ALL_DAY":
            case "FULL_DAY":
                return AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL;
        }
        
        if (vacationType.contains(AdminServiceUserFacingMessages.VACATION_CATEGORY_QUARTER_DAY)
                || vacationType.contains("HALF_1") || vacationType.contains("HALF_2")) {
            return AdminServiceUserFacingMessages.VACATION_CATEGORY_QUARTER_DAY;
        } else if (vacationType.contains(AdminServiceUserFacingMessages.VACATION_CATEGORY_HALF_DAY)
                || vacationType.contains("오전") || vacationType.contains("오후")) {
            return AdminServiceUserFacingMessages.VACATION_CATEGORY_HALF_DAY;
        } else if (vacationType.contains("개인") || vacationType.contains("사용자") || vacationType.contains("CUSTOM")) {
            return AdminServiceUserFacingMessages.VACATION_CATEGORY_PERSONAL;
        } else if (vacationType.contains("종일") || vacationType.contains("하루") || vacationType.contains("ALL") || vacationType.contains("FULL")) {
            return AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL;
        }
        
        return AdminServiceUserFacingMessages.VACATION_CATEGORY_ANNUAL;
    }
    
     /**
     * UserRoleAssignment 자동 생성
     /**
     * 
     /**
     * @param user 사용자
     /**
     * @param tenantId 테넌트 ID
     /**
     * @param userRole 사용자 역할
     */
    private void createUserRoleAssignment(User user, String tenantId, UserRole userRole) {
        try {
            String roleNameEn = mapUserRoleToTenantRoleNameEn(userRole);
            
            Optional<TenantRole> tenantRoleOpt = tenantRoleRepository.findByTenantIdAndNameEnAndIsDeletedFalse(
                tenantId, roleNameEn
            );
            
            if (tenantRoleOpt.isEmpty()) {
                log.warn("⚠️ TenantRole을 찾을 수 없습니다: tenantId={}, roleNameEn={}, userRole={}", 
                    tenantId, roleNameEn, userRole);
                return;
            }
            
            TenantRole tenantRole = tenantRoleOpt.get();
            
            boolean exists = userRoleAssignmentRepository.existsByUserAndTenantAndRoleAndBranch(
                user.getId(), tenantId, tenantRole.getTenantRoleId(), null
            );
            
            if (exists) {
                log.info("✅ UserRoleAssignment가 이미 존재합니다: userId={}, tenantId={}, roleId={}", 
                    user.getId(), tenantId, tenantRole.getTenantRoleId());
                return;
            }
            
            String assignmentId = UUID.randomUUID().toString();
            UserRoleAssignment assignment = UserRoleAssignment.builder()
                .assignmentId(assignmentId)
                .userId(user.getId())
                .tenantId(tenantId)
                .tenantRoleId(tenantRole.getTenantRoleId())
                .branchId(null)
                .effectiveFrom(LocalDate.now())
                .effectiveTo(null)
                .isActive(true)
                .assignedBy("SYSTEM")
                .assignmentReason("관리자 등록 시 자동 할당")
                .build();
            
            userRoleAssignmentRepository.save(assignment);
            log.info("✅ UserRoleAssignment 생성 완료: userId={}, tenantId={}, roleId={}, assignmentId={}", 
                user.getId(), tenantId, tenantRole.getTenantRoleId(), assignmentId);
        } catch (Exception e) {
            log.error("❌ UserRoleAssignment 생성 실패: userId={}, tenantId={}, userRole={}, error={}", 
                user.getId(), tenantId, userRole, e.getMessage(), e);
        }
    }
    
    /**
     * UserRole을 TenantRole name_en으로 매핑. 실제 TenantRole name_en과 일치시켜야 함.
     *
     * @param userRole 사용자 역할
     * @return TenantRole 영문명
     */
    private String mapUserRoleToTenantRoleNameEn(UserRole userRole) {
        if (userRole == null) {
            return "Client";
        }
        
        switch (userRole) {
            case ADMIN:
                return "Director";
            case CONSULTANT:
                return "Counselor";
            case CLIENT:
                return "Client";
            case STAFF:
                return "Staff";
            default:
                return "Client";
        }
    }
    
     /**
     * 매칭의 notes에서 가장 최근 추가된 패키지 정보 추출
     */
    private Map<String, Object> getLastAddedPackageInfo(ConsultantClientMapping mapping) {
        Map<String, Object> result = new HashMap<>();
        result.put("sessions", 0);
        result.put("price", 0L);
        result.put("packageName", "");
        
        String notes = mapping.getNotes();
        if (notes == null || notes.trim().isEmpty()) {
            log.info("📋 매칭 notes가 없어서 최근 추가 패키지 정보를 찾을 수 없습니다.");
            return result;
        }
        
        try {
            String[] noteLines = notes.split("\n");
            
            for (int i = noteLines.length - 1; i >= 0; i--) {
                String line = noteLines[i].trim();
                
                if (line.contains(AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_MARKER)) {
                    result.put("sessions", 10); // 기본 패키지 회기수
                    result.put("price", mapping.getPackagePrice() != null ? mapping.getPackagePrice() : 0L);
                    result.put("packageName", mapping.getPackageName() != null ? mapping.getPackageName()
                            : AdminServiceUserFacingMessages.PACKAGE_NAME_ADDITIONAL_FALLBACK);
                    log.info("📦 추가 매칭 정보 발견: {}", line);
                    break;
                }
                
                if (line.contains("회기 추가") || line.contains("EXTENSION")) {
                    try {
                        if (line.matches(".*\\d+회.*")) {
                            String sessionStr = line.replaceAll(".*?(\\d+)회.*", "$1");
                            int sessions = Integer.parseInt(sessionStr);
                            result.put("sessions", sessions);
                            
                            if (line.matches(".*\\d+원.*")) {
                                String priceStr = line.replaceAll(".*?(\\d+)원.*", "$1");
                                Long price = Long.parseLong(priceStr.replaceAll(",", ""));
                                result.put("price", price);
                            }
                            
                            log.info("📦 회기 추가 정보 발견: 회기수={}, 라인={}", sessions, line);
                            break;
                        }
                    } catch (Exception e) {
                        log.warn("회기 추가 정보 파싱 실패: {}", line, e);
                    }
                }
            }
            
            if ((Integer) result.get("sessions") == 0) {
                int totalSessions = mapping.getTotalSessions();
                if (totalSessions >= 10) {
                    int estimatedLastPackage = totalSessions % 10 == 0 ? 10 : totalSessions % 10;
                    if (estimatedLastPackage == 0) estimatedLastPackage = 10; // 10의 배수면 10회 패키지
                    
                    result.put("sessions", estimatedLastPackage);
                    
                    // 단가는 원래 총 회기 기준 — 부분 환불로 줄어든 totalSessions 로 나누면 단가가 부풀어 과다 환불
                    int originalTotalSessions = Math.max(resolveOriginalTotalSessions(mapping), totalSessions);
                    if (mapping.getPackagePrice() != null && originalTotalSessions > 0) {
                        Long estimatedPrice =
                                (mapping.getPackagePrice() * estimatedLastPackage) / originalTotalSessions;
                        result.put("price", estimatedPrice);
                    }
                    
                    result.put("packageName", String.format(
                            AdminServiceUserFacingMessages.PACKAGE_NAME_ESTIMATED_SESSIONS_FMT, estimatedLastPackage));
                    
                    log.info("📦 표준 패키지 단위로 추정: 총회기수={}, 추정최근패키지={}회", 
                            totalSessions, estimatedLastPackage);
                }
            }
            
        } catch (Exception e) {
            log.error("❌ 최근 추가 패키지 정보 추출 실패", e);
        }
        
        return result;
    }

    @Override
    public List<ConsultantClientMapping> getMappingsByConsultantEmail(String consultantEmail) {
        log.info("🔍 상담사 이메일로 매칭 조회 - 이메일: {}", EmailLogMasking.maskForLog(consultantEmail));
        String tenantId = getTenantId();
        
        Optional<User> consultantOpt = userRepository.findByTenantIdAndEmail(tenantId, consultantEmail);
        if (consultantOpt.isEmpty()) {
            log.warn("❌ 상담사를 찾을 수 없습니다 - 이메일: {}", EmailLogMasking.maskForLog(consultantEmail));
            return new ArrayList<>();
        }
        
        User consultant = consultantOpt.get();
        log.info("🔍 찾은 상담사 정보 - ID: {}, 역할: {}, 브랜치코드: {}", 
                consultant.getId(), consultant.getRole(), consultant.getBranchCode());
        
        List<ConsultantClientMapping> allMappings = mappingRepository.findByConsultantId(tenantId, consultant.getId());
        List<ConsultantClientMapping> mappings = allMappings.stream()
            .filter(mapping -> mapping.getStatus() != ConsultantClientMapping.MappingStatus.TERMINATED)
            .collect(java.util.stream.Collectors.toList());
        
        log.info("🔍 상담사별 매칭 수: {}", mappings.size());
        
        for (ConsultantClientMapping mapping : mappings) {
            log.info("🔍 매칭 정보 - ID: {}, 상담사ID: {}, 내담자ID: {}, 결제상태: {}, 상태: {}", 
                    mapping.getId(), 
                    mapping.getConsultant() != null ? mapping.getConsultant().getId() : "null",
                    mapping.getClient() != null ? mapping.getClient().getId() : "null",
                    mapping.getPaymentStatus(), mapping.getStatus());
        }
        
        for (ConsultantClientMapping mapping : mappings) {
            if (mapping.getConsultant() != null) {
                decryptUserPersonalData(mapping.getConsultant());
            }
            if (mapping.getClient() != null) {
                decryptUserPersonalData(mapping.getClient());
            }
        }
        
        return mappings;
    }
    
    // ==================== 표준화 2025-12-08: 유틸리티 메서드 ====================

    /**
     * 주민번호(앞6+뒤1) 검증·나이/성별 계산·암호화 저장 및 주소 필드 설정.
     * 상담일지·API에는 주민번호 노출하지 않음.
     *
     * @param user          설정 대상 User 엔티티
     * @param rrnFirst6     주민번호 앞 6자리 (null/빈값이면 RRN 처리 생략)
     * @param rrnLast1      주민번호 뒤 1자리
     * @param address       기본 주소
     * @param addressDetail 상세 주소
     * @param postalCode    우편번호
     * @throws IllegalArgumentException 주민번호 형식 오류 시
     */
    /**
     * 어드민 등록·수정 요청에서 받은 {@code profileImageUrl} 을 base64 가드와 trim 처리 후 user 에 적용한다.
     *
     * <p>2026-06-08 — {@code users.profile_image_url} 컬럼에 base64 dataURI 가 저장돼 응답 본문이 폭증하는
     * 회귀를 차단하기 위해 6 군데의 동일 패턴을 본 헬퍼로 통합한다. null·blank 는 무시한다.</p>
     *
     * @param user 대상 User 엔티티(null 이면 무시)
     * @param rawProfileImageUrl request DTO 의 profile image URL 원본
     */
    private void applyProfileImageUrlIfPresent(User user, String rawProfileImageUrl) {
        if (user == null || rawProfileImageUrl == null) {
            return;
        }
        String trimmed = rawProfileImageUrl.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        ProfileImageUrlGuard.validateInbound(trimmed);
        user.setProfileImageUrl(trimmed);
    }

    private void applyRrnAndAddressToUser(User user, String rrnFirst6, String rrnLast1,
            String address, String addressDetail, String postalCode) {
        if (user == null) {
            return;
        }
        if (rrnFirst6 != null && !rrnFirst6.trim().isEmpty() && rrnLast1 != null && !rrnLast1.trim().isEmpty()) {
            if (!RrnValidationUtil.validateFormat(rrnFirst6, rrnLast1)) {
                throw new IllegalArgumentException(
                        "주민번호 앞 6자리는 6자리 숫자, 뒤 1자리는 1자리 숫자(1~4)로 입력해 주세요.");
            }
            LocalDate birthDate = RrnValidationUtil.toBirthDate(rrnFirst6, rrnLast1);
            Integer age = RrnValidationUtil.toAge(birthDate);
            String gender = RrnValidationUtil.toGender(rrnLast1);
            String plainRrn = RrnValidationUtil.toPlainRrnForStorage(rrnFirst6, rrnLast1);
            if (plainRrn != null) {
                user.setRrnEncrypted(encryptionUtil.safeEncrypt(plainRrn));
            }
            user.setBirthDate(birthDate);
            user.setAge(age);
            user.setGender(gender);
        }
        if (address != null && !address.trim().isEmpty()) {
            user.setAddress(address.trim());
        }
        if (addressDetail != null && !addressDetail.trim().isEmpty()) {
            user.setAddressDetail(addressDetail.trim());
        }
        if (postalCode != null && !postalCode.trim().isEmpty()) {
            user.setPostalCode(postalCode.trim());
        }
    }

    /**
     * 선택 PII 문자열을 clients 등에 저장할 때 암호화 (빈값은 null).
     *
     * @param plain 평문
     * @return 암호문 또는 null
     */
    private String encryptOptionalPiiForStorage(String plain) {
        if (plain == null || plain.trim().isEmpty()) {
            return null;
        }
        return encryptionUtil.safeEncrypt(plain.trim());
    }

    private static String trimToNull(String s) {
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        return s.trim();
    }

    /**
     * users -> clients 저장 직전 tenantId 정합성 방어.
     */
    private void validateClientUserTenantIntegrity(User savedUser, String expectedTenantId) {
        if (savedUser == null || savedUser.getId() == null) {
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_CLIENT_USER_SAVE_FAILED_NO_USER_ID);
        }
        if (expectedTenantId == null || expectedTenantId.isBlank()) {
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_CLIENT_SAVE_TENANT_ID_EMPTY);
        }
        if (savedUser.getTenantId() == null || savedUser.getTenantId().isBlank()) {
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_USERS_TENANT_ID_EMPTY_CLIENT_SAVE_ABORT);
        }
        if (!expectedTenantId.equals(savedUser.getTenantId())) {
            throw new IllegalStateException(
                "users.tenant_id 불일치로 clients 저장을 중단합니다. expected=" + expectedTenantId
                    + ", actual=" + savedUser.getTenantId()
            );
        }
    }

    /**
     * 추가 패키지 매칭 notes 여부 ({@link AdminServiceUserFacingMessages#NOTES_ADDITIONAL_MAPPING_MARKER}).
     *
     * @param notes 매핑 notes
     * @return 추가 매칭 마커 포함 여부
     */
    private boolean isAdditionalPackageMappingNotes(String notes) {
        return notes != null
                && notes.contains(AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_MARKER);
    }

    /**
     * 기존 ACTIVE 에 회기를 합산할 추가 패키지 행인지. 월 정액은 notes 와 무관하게 항상 따로 활성화한다.
     *
     * @param mapping 매핑
     * @return 추가 패키지 행이면 true
     */
    private boolean isAdditionalPackageMapping(ConsultantClientMapping mapping) {
        return !mapping.isMonthlySubscription() && isAdditionalPackageMappingNotes(mapping.getNotes());
    }

    /**
     * notes에 한 줄을 append한다.
     *
     * @param existing 기존 notes (nullable)
     * @param line 추가할 한 줄
     * @return 합쳐진 notes
     */
    private String appendMappingNoteLine(String existing, String line) {
        if (line == null || line.isBlank()) {
            return existing;
        }
        if (existing == null || existing.isBlank()) {
            return line;
        }
        return existing + "\n" + line;
    }

    /**
     * notes에서 {@code activeMappingId=<id>} 를 파싱한다.
     *
     * @param notes 매핑 notes
     * @return 타깃 ACTIVE 매핑 ID, 없으면 null
     */
    private Long parseActiveMappingIdFromAdditionalNotes(String notes) {
        if (notes == null || notes.isBlank()) {
            return null;
        }
        try {
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                    .compile("activeMappingId=(\\d+)")
                    .matcher(notes);
            if (matcher.find()) {
                return Long.parseLong(matcher.group(1));
            }
        } catch (Exception e) {
            log.warn("추가 매칭 activeMappingId 파싱 실패: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 추가 패키지 결제 행을 기존 ACTIVE에 회기 합산하고 본 행을 TERMINATED 한다.
     * ACTIVE로 올리지 않아 이중 ACTIVE를 방지한다.
     *
     * @param additionalMapping DEPOSIT_PENDING 추가 패키지 매핑
     * @param adminName 승인자
     * @return TERMINATED 된 추가 패키지 매핑
     * @throws IllegalStateException 타깃 ACTIVE 부재·페어 불일치·게이트 위반
     */
    private ConsultantClientMapping mergeAdditionalPackageIntoActiveAndTerminate(
            ConsultantClientMapping additionalMapping, String adminName) {
        if (additionalMapping.getStatus() != ConsultantClientMapping.MappingStatus.DEPOSIT_PENDING) {
            throw new IllegalStateException("입금 확인이 완료되지 않았습니다. 현재 상태: "
                    + additionalMapping.getStatus());
        }
        if (additionalMapping.getPaymentStatus() != ConsultantClientMapping.PaymentStatus.APPROVED) {
            throw new IllegalStateException("결제 승인이 완료되지 않았습니다.");
        }

        Long targetId = parseActiveMappingIdFromAdditionalNotes(additionalMapping.getNotes());
        if (targetId == null) {
            throw new IllegalStateException(AdminServiceUserFacingMessages.MSG_ADDITIONAL_MAPPING_TARGET_ID_MISSING);
        }

        String tenantId = getTenantId();
        ConsultantClientMapping targetActive = mappingRepository.findByTenantIdAndId(tenantId, targetId)
                .orElse(null);
        if (targetActive == null
                || targetActive.getStatus() != ConsultantClientMapping.MappingStatus.ACTIVE) {
            throw new IllegalStateException(String.format(
                    AdminServiceUserFacingMessages.MSG_ADDITIONAL_MAPPING_TARGET_ACTIVE_MISSING_FMT, targetId));
        }

        Long additionalConsultantId = additionalMapping.getConsultant() != null
                ? additionalMapping.getConsultant().getId() : null;
        Long additionalClientId = additionalMapping.getClient() != null
                ? additionalMapping.getClient().getId() : null;
        Long targetConsultantId = targetActive.getConsultant() != null
                ? targetActive.getConsultant().getId() : null;
        Long targetClientId = targetActive.getClient() != null
                ? targetActive.getClient().getId() : null;
        if (additionalConsultantId == null || additionalClientId == null
                || !additionalConsultantId.equals(targetConsultantId)
                || !additionalClientId.equals(targetClientId)) {
            throw new IllegalStateException(
                    AdminServiceUserFacingMessages.MSG_ADDITIONAL_MAPPING_TARGET_PAIR_MISMATCH);
        }

        if (additionalMapping.isMonthlySubscription() || targetActive.isMonthlySubscription()) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        }

        int sessionsToAdd = additionalMapping.getTotalSessions() != null
                ? additionalMapping.getTotalSessions() : 0;
        if (sessionsToAdd < 1) {
            throw new IllegalStateException(
                    AdminServiceUserFacingMessages.MSG_ADDITIONAL_MAPPING_SESSIONS_INVALID);
        }

        String targetPackageNameBefore = targetActive.getPackageName();
        Integer remBefore = targetActive.getRemainingSessions();
        Integer usedBefore = targetActive.getUsedSessions();
        String sessionBeforeJson = clientEventWriteSupport != null
                ? clientEventWriteSupport.toMappingSessionJson(targetActive) : null;
        targetActive.addSessions(sessionsToAdd);
        mappingRepository.save(targetActive);
        recordClientSessionAdjusted(targetActive, sessionBeforeJson, remBefore, usedBefore);
        log.info("✅ 추가 패키지 회기 합산: targetActiveId={}, +{}회, packageName 유지={}, total={}, remaining={}",
                targetActive.getId(), sessionsToAdd, targetPackageNameBefore,
                targetActive.getTotalSessions(), targetActive.getRemainingSessions());

        scheduleService.reassignConsumingSchedulesOntoTargetAndDeduct(
                tenantId, additionalMapping.getId(), targetActive);

        additionalMapping.setStatus(ConsultantClientMapping.MappingStatus.TERMINATED);
        additionalMapping.setTerminatedAt(LocalDateTime.now());
        additionalMapping.setRemainingSessions(0);
        int totalOnAdditional = additionalMapping.getTotalSessions() != null
                ? additionalMapping.getTotalSessions() : 0;
        additionalMapping.setUsedSessions(totalOnAdditional);
        additionalMapping.setAdminApprovalDate(LocalDateTime.now());
        additionalMapping.setApprovedBy(adminName);
        additionalMapping.setNotes(appendMappingNoteLine(
                additionalMapping.getNotes(),
                String.format(AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_MERGED_FMT,
                        targetActive.getId(), sessionsToAdd)));
        additionalMapping.setUpdatedAt(LocalDateTime.now());

        ConsultantClientMapping terminated = mappingRepository.save(additionalMapping);
        log.info("✅ 추가 패키지 매핑 TERMINATED(병합): mappingId={}, targetActiveId={}",
                terminated.getId(), targetActive.getId());
        return terminated;
    }

    private void recordClientMappingCreated(ConsultantClientMapping mapping) {
        if (clientEventWriteSupport == null || mapping == null) {
            return;
        }
        clientEventWriteSupport.recordMappingCreated(mapping);
    }

    private void recordClientMappingStatusChanged(ConsultantClientMapping mapping, String previousStatusName) {
        if (clientEventWriteSupport == null || mapping == null) {
            return;
        }
        clientEventWriteSupport.recordMappingStatusChanged(mapping, previousStatusName);
    }

    private void recordClientMappingStatusChangedIfChanged(
            ConsultantClientMapping mapping, String previousStatusName) {
        if (mapping == null) {
            return;
        }
        String current = mapping.getStatus() != null ? mapping.getStatus().name() : null;
        if (Objects.equals(previousStatusName, current)) {
            return;
        }
        recordClientMappingStatusChanged(mapping, previousStatusName);
    }

    private void recordClientSessionAdjusted(
            ConsultantClientMapping mapping,
            String beforeJson,
            Integer remBefore,
            Integer usedBefore) {
        if (clientEventWriteSupport == null || mapping == null) {
            return;
        }
        clientEventWriteSupport.recordSessionAdjusted(mapping, beforeJson, remBefore, usedBefore);
    }

    /**
     * 관리자 수동 결제 확인 → PAYMENT_COMPLETED 1행.
     * payments 행이 있으면 payment 멱등 키, 없으면 mapping 멱등 키.
     */
    private void recordClientAdminPaymentCompleted(ConsultantClientMapping mapping, Long paymentAmount) {
        if (clientEventWriteSupport == null || mapping == null) {
            return;
        }
        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = getTenantIdOrNull();
        }
        Payment payment = tenantId != null ? findPaymentForMapping(tenantId, mapping) : null;
        if (payment != null) {
            clientEventWriteSupport.recordPaymentCompleted(payment, null);
            return;
        }
        BigDecimal amount = resolveClientEventPaymentAmount(mapping, paymentAmount);
        clientEventWriteSupport.recordPaymentCompletedForMapping(
                mapping, amount, mapping.getPaymentReference(), null);
    }

    /**
     * 관리자 매핑 종료 환불 → PAYMENT_REFUNDED 1행.
     */
    private void recordClientAdminPaymentRefunded(
            ConsultantClientMapping mapping, long refundAmount, String reason) {
        if (clientEventWriteSupport == null || mapping == null) {
            return;
        }
        String tenantId = getTenantIdFromMapping(mapping);
        if (tenantId == null || tenantId.isBlank()) {
            tenantId = getTenantIdOrNull();
        }
        Payment payment = tenantId != null ? findPaymentForMapping(tenantId, mapping) : null;
        if (payment != null) {
            clientEventWriteSupport.recordPaymentRefunded(payment, null, reason);
            return;
        }
        clientEventWriteSupport.recordPaymentRefundedForMapping(
                mapping, BigDecimal.valueOf(refundAmount), reason, null);
    }

    private static BigDecimal resolveClientEventPaymentAmount(
            ConsultantClientMapping mapping, Long paymentAmount) {
        if (paymentAmount != null) {
            return BigDecimal.valueOf(paymentAmount);
        }
        if (mapping.getPaymentAmount() != null) {
            return BigDecimal.valueOf(mapping.getPaymentAmount());
        }
        if (mapping.getPackagePrice() != null) {
            return BigDecimal.valueOf(mapping.getPackagePrice());
        }
        return null;
    }

    /**
     * Phase 4b: 입금(현금) 확인 직후 해당 매핑 상담사·내담자 쌍의 가예약 일정을 확정하고 회기 차감.
     * {@link ScheduleService#finalizeTentativeSchedulesAfterDepositConfirmed(ConsultantClientMapping)}에 위임한다.
     *
     * @param mapping 입금 확인된 매핑
     */
    private void finalizeTentativeBookingsAfterDepositPhase4b(ConsultantClientMapping mapping) {
        if (mapping == null) {
            return;
        }
        scheduleService.finalizeTentativeSchedulesAfterDepositConfirmed(mapping);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getUserManagementKpiCounts(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalArgumentException("tenantId는 필수입니다.");
        }

        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));
        long activeMappings = mappingRepository.countByTenantIdAndStatus(
                tenantId, ConsultantClientMapping.MappingStatus.ACTIVE);
        long totalMappings = mappingRepository.countAllByTenantId(tenantId);
        long totalSchedules = scheduleRepository.countActiveSchedulesByTenantId(tenantId);
        long todaySchedules = scheduleRepository.countByTenantIdAndDate(tenantId, today);

        Map<String, Object> counts = new HashMap<>();
        counts.put("activeMappings", activeMappings);
        counts.put("totalMappings", totalMappings);
        counts.put("totalSchedules", totalSchedules);
        counts.put("todaySchedules", todaySchedules);
        log.info("📊 user-management KPI counts: tenantId={}, activeMappings={}, totalMappings={}, totalSchedules={}, todaySchedules={}",
                tenantId, activeMappings, totalMappings, totalSchedules, todaySchedules);
        return counts;
    }

    /**
     * 임시 비밀번호. {@link TemporaryPasswordGenerator} 가 길이·문자군·정책을 담당한다.
     *
     * @return 생성된 임시 비밀번호
     */
    private String generateTempPassword() {
        return temporaryPasswordGenerator.generate();
    }
}
