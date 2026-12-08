package com.coresolution.consultation.service.impl;

import com.coresolution.consultation.constant.ScheduleServiceUserFacingMessages;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultantRatingRepository;
import com.coresolution.consultation.repository.ConsultantRepository;
import com.coresolution.consultation.repository.ConsultantSalaryProfileRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AmountManagementService;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.BranchService;
import com.coresolution.consultation.service.ClientStatsService;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.ConsultantAvailabilityService;
import com.coresolution.consultation.service.ConsultantRatingService;
import com.coresolution.consultation.service.ConsultantStatsService;
import com.coresolution.consultation.service.ConsultationMessageService;
import com.coresolution.consultation.service.MappingSettlementNotificationHelper;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.PasswordResetService;
import com.coresolution.consultation.service.ProfessionalProviderTypeService;
import com.coresolution.consultation.service.RealTimeStatisticsService;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.ScheduleListUserFieldsResolver;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.StoredProcedureService;
import com.coresolution.consultation.service.UserIdGenerator;
import com.coresolution.consultation.service.UserLifecycleService;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.service.erp.financial.FinancialTransactionService;
import com.coresolution.consultation.service.erp.financial.CardMerchantFeeResolutionService;
import com.coresolution.consultation.service.PaymentMethodSsotService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.repository.TenantRoleRepository;
import com.coresolution.core.repository.UserRoleAssignmentRepository;
import com.coresolution.core.security.PasswordService;
import com.coresolution.core.service.UserRoleQueryService;
import com.coresolution.core.util.StatusCodeHelper;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 옵션 B (예약 우선 매칭) 당일 카드 결제 단일 트랜잭션 진입점 검증.
 *
 * <p>합의서: {@code docs/project-management/2026-05-28/OPTION_B_RESERVATION_FIRST_PLAN.md}.
 *
 * <p>매트릭스:
 * <ul>
 *   <li>단회기 (totalSessions=1, 가예약 1건): 입금 후 DEPOSIT_PENDING+rem=0 → approveMapping 1회 → SESSIONS_EXHAUSTED</li>
 *   <li>n회 패키지 (totalSessions=10, 가예약 1건): 잔여 9 + ACTIVE, approveMapping 호출 1회</li>
 *   <li>가예약 없음 (totalSessions=10, finalize에서 차감 0회): 회기 부여만 + ACTIVE</li>
 *   <li>OCC: useSession 차감 경합 시 OptimisticLockingFailureException 전파</li>
 *   <li>tenantId 누락: IllegalStateException</li>
 *   <li>매핑 없음: RuntimeException(배정을 찾을 수 없습니다)</li>
 *   <li>paymentStatus 이미 APPROVED: IllegalStateException</li>
 *   <li>필수 인자(method/reference/amount) 누락: IllegalArgumentException</li>
 * </ul>
 *
 * @author MindGarden
 * @since 2026-05-28
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminServiceImpl 옵션 B 당일 카드 결제 (checkoutSameDayCard)")
class AdminServiceImplCheckoutSameDayTest {

    private static final String TEST_TENANT_ID = "tenant-option-b-" + UUID.randomUUID();
    private static final Long MAPPING_ID = 1001L;
    private static final Long CONSULTANT_ID = 901L;
    private static final Long CLIENT_ID = 902L;
    private static final String PAYMENT_METHOD = "CREDIT_CARD";
    private static final String PAYMENT_METHOD_BANK_TRANSFER = "BANK_TRANSFER";
    private static final String PAYMENT_REFERENCE = "AUTH-12345";
    private static final Long PAYMENT_AMOUNT = 500_000L;

    @Mock private UserRepository userRepository;
    @Mock private ConsultantRepository consultantRepository;
    @Mock private ClientRepository clientRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private ConsultantRatingRepository consultantRatingRepository;
    @Mock private ConsultantRatingService consultantRatingService;
    @Mock private ScheduleRepository scheduleRepository;
    @Mock private ConsultationRecordRepository consultationRecordRepository;
    @Mock private CommonCodeRepository commonCodeRepository;
    @Mock private CommonCodeService commonCodeService;
    @Mock private PasswordService passwordService;
    @Mock private PersonalDataEncryptionUtil encryptionUtil;
    @Mock private ConsultantAvailabilityService consultantAvailabilityService;
    @Mock private ConsultationMessageService consultationMessageService;
    @Mock private BranchService branchService;
    @Mock private NotificationService notificationService;
    @Mock private FinancialTransactionService financialTransactionService;
    @Mock private CardMerchantFeeResolutionService cardMerchantFeeResolutionService;
    @Mock private PaymentMethodSsotService paymentMethodSsotService;
    @Mock private RealTimeStatisticsService realTimeStatisticsService;
    @Mock private FinancialTransactionRepository financialTransactionRepository;
    @Mock private AmountManagementService amountManagementService;
    @Mock private StoredProcedureService storedProcedureService;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Mock private TenantRoleRepository tenantRoleRepository;
    @Mock private UserRoleQueryService userRoleQueryService;
    @Mock private StatusCodeHelper statusCodeHelper;
    @Mock private UserPersonalDataCacheService userPersonalDataCacheService;
    @Mock private ScheduleListUserFieldsResolver scheduleListUserFieldsResolver;
    @Mock private ConsultantStatsService consultantStatsService;
    @Mock private ClientStatsService clientStatsService;
    @Mock private NotificationChannelPreferenceResolutionService notificationChannelPreferenceResolutionService;
    @Mock private PasswordResetService passwordResetService;
    @Mock private UserIdGenerator userIdGenerator;
    @Mock private UserService userService;
    @Mock private ConsultantSalaryProfileRepository consultantSalaryProfileRepository;
    @Mock private ScheduleService scheduleService;
    @Mock private ProfessionalProviderTypeService professionalProviderTypeService;
    @Mock private MappingSettlementNotificationHelper mappingSettlementNotificationHelper;
    @Mock private BatchNotificationDispatchService batchNotificationDispatchService;
    @Mock private RefundAutoCancelNotificationService refundAutoCancelNotificationService;
    @Mock private UserLifecycleService userLifecycleService;
    @Mock private com.coresolution.consultation.service.AdminRequestIdempotencyService adminRequestIdempotencyService;

    private final PlatformTransactionManager noopTransactionManager = new AbstractPlatformTransactionManager() {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    };

    private AdminServiceImpl realService;
    private AdminServiceImpl spyService;

    @BeforeEach
    void setUp() {
        realService = new AdminServiceImpl(
                userRepository,
                consultantRepository,
                clientRepository,
                mappingRepository,
                consultantRatingRepository,
                consultantRatingService,
                scheduleRepository,
                consultationRecordRepository,
                commonCodeRepository,
                commonCodeService,
                passwordService,
                encryptionUtil,
                consultantAvailabilityService,
                consultationMessageService,
                branchService,
                notificationService,
                financialTransactionService,
                cardMerchantFeeResolutionService,
                paymentMethodSsotService,
                realTimeStatisticsService,
                financialTransactionRepository,
                amountManagementService,
                storedProcedureService,
                userRoleAssignmentRepository,
                tenantRoleRepository,
                userRoleQueryService,
                statusCodeHelper,
                userPersonalDataCacheService,
                scheduleListUserFieldsResolver,
                consultantStatsService,
                clientStatsService,
                notificationChannelPreferenceResolutionService,
                passwordResetService,
                noopTransactionManager,
                userIdGenerator,
                userService,
                consultantSalaryProfileRepository,
                scheduleService,
                org.mockito.Mockito.mock(com.coresolution.consultation.service.SalaryLateSessionAutoSyncService.class),
                professionalProviderTypeService,
                mappingSettlementNotificationHelper,
                batchNotificationDispatchService,
                refundAutoCancelNotificationService,
                userLifecycleService,
                adminRequestIdempotencyService,
                org.mockito.Mockito.mock(com.coresolution.consultation.service.SalaryTaxRateLookupService.class),
                null,
                org.mockito.Mockito.mock(com.coresolution.consultation.repository.InstitutionLinkContractRepository.class),
                org.mockito.Mockito.mock(com.coresolution.consultation.repository.ShopClientOrderLineRepository.class),
                org.mockito.Mockito.mock(com.coresolution.consultation.repository.PaymentRepository.class));
        spyService = Mockito.spy(realService);
        TenantContextHolder.setTenantId(TEST_TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("단회기 (totalSessions=1, 가예약 1건): DEPOSIT_PENDING+rem=0 → approveMapping 1회 → SESSIONS_EXHAUSTED")
    void checkoutSameDayCard_singleSessionPackage_approvesThenExhausts() {
        ConsultantClientMapping initial = newPendingPaymentMapping(1, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        ConsultantClientMapping afterPayment = newPaymentConfirmedMapping(1, 0, 0);
        doReturn(afterPayment).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));

        // 입금 단계 useSession 은 DEPOSIT_PENDING 이라 소진되지 않음 → rem=0 이어도 DEPOSIT_PENDING
        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 1, 1, 0);
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        // approveByAdmin 이 ACTIVE 직후 rem=0 이면 MappingSessionsExhaustedRule 로 SESSIONS_EXHAUSTED
        ConsultantClientMapping afterApprove = newMapping(
                MappingStatus.SESSIONS_EXHAUSTED, PaymentStatus.APPROVED, 1, 1, 0);
        doReturn(afterApprove).when(spyService).approveMapping(eq(MAPPING_ID), eq("SYSTEM_AUTO_OPTION_B"));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.SESSIONS_EXHAUSTED);
        assertThat(result.getRemainingSessions()).isZero();
        assertThat(result.getUsedSessions()).isEqualTo(1);

        verify(spyService).confirmPayment(MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT);
        verify(spyService).confirmDeposit(MAPPING_ID, PAYMENT_REFERENCE);
        verify(spyService, times(1)).approveMapping(MAPPING_ID, "SYSTEM_AUTO_OPTION_B");
        // 이 경로에서 환불 ERP·partialRefund·미래일정 취소는 호출되지 않음 (spy 공개 API 기준)
        verify(spyService, never()).partialRefundMapping(anyLong(), org.mockito.ArgumentMatchers.anyInt(), anyString());
    }

    @Test
    @DisplayName("단회기 실경로: DEPOSIT_PENDING+rem=0 → 실제 approveMapping → SESSIONS_EXHAUSTED (환불·ERP·일정취소 없음)")
    void checkoutSameDayCard_singleSession_realApproveMapping_exhaustsWithoutRefund() {
        ConsultantClientMapping initial = newPendingPaymentMapping(1, 0, 0);
        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 1, 1, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial), Optional.of(afterDeposit));
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        doReturn(newPaymentConfirmedMapping(1, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));
        // approveMapping 은 stub 하지 않음 — 실제 approveByAdmin rem=0 소진 전이 검증

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.SESSIONS_EXHAUSTED);
        assertThat(result.getRemainingSessions()).isZero();
        assertThat(result.getUsedSessions()).isEqualTo(1);
        assertThat(result.getEndDate()).isNotNull();
        assertThat(result.getApprovedBy()).isEqualTo("SYSTEM_AUTO_OPTION_B");

        verify(spyService, times(1)).approveMapping(MAPPING_ID, "SYSTEM_AUTO_OPTION_B");
        verify(spyService, never()).partialRefundMapping(anyLong(), org.mockito.ArgumentMatchers.anyInt(), anyString());
        verify(financialTransactionService, never()).createTransaction(any(), any());
        verify(scheduleRepository, never()).findByTenantIdAndConsultantIdAndClientIdAndDateGreaterThanEqual(
                anyString(), anyLong(), anyLong(), any());
        Mockito.verifyNoInteractions(refundAutoCancelNotificationService);
    }

    @Test
    @DisplayName("n회 실경로: DEPOSIT_PENDING+rem=9 → 실제 approveMapping → ACTIVE 유지 (소진·환불 없음)")
    void checkoutSameDayCard_multiSession_realApproveMapping_staysActive() {
        ConsultantClientMapping initial = newPendingPaymentMapping(10, 0, 0);
        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 1, 9);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial), Optional.of(afterDeposit));
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(result.getRemainingSessions()).isEqualTo(9);
        assertThat(result.getEndDate()).isNull();
        assertThat(result.getApprovedBy()).isEqualTo("SYSTEM_AUTO_OPTION_B");

        verify(spyService, times(1)).approveMapping(MAPPING_ID, "SYSTEM_AUTO_OPTION_B");
        verify(spyService, never()).partialRefundMapping(anyLong(), org.mockito.ArgumentMatchers.anyInt(), anyString());
        verify(financialTransactionService, never()).createTransaction(any(), any());
        Mockito.verifyNoInteractions(refundAutoCancelNotificationService);
    }

    @Test
    @DisplayName("n회 패키지 (totalSessions=10, 가예약 1건): 잔여 9 + ACTIVE → approveMapping 호출 1회")
    void checkoutSameDayCard_multiSessionPackage_callsApproveAfterDeduction() {
        ConsultantClientMapping initial = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        ConsultantClientMapping afterPayment = newPaymentConfirmedMapping(10, 0, 0);
        doReturn(afterPayment).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));

        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 1, 9);
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        ConsultantClientMapping approved = newMapping(
                MappingStatus.ACTIVE, PaymentStatus.APPROVED, 10, 1, 9);
        doReturn(approved).when(spyService).approveMapping(eq(MAPPING_ID), eq("SYSTEM_AUTO_OPTION_B"));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(result.getRemainingSessions()).isEqualTo(9);
        assertThat(result.getUsedSessions()).isEqualTo(1);

        verify(spyService).approveMapping(MAPPING_ID, "SYSTEM_AUTO_OPTION_B");
    }

    @Test
    @DisplayName("가예약 없음: 회기 부여만 (차감 0회) + ACTIVE → approveMapping 호출 1회")
    void checkoutSameDayCard_noTentativeSchedule_grantsOnlyAndActivates() {
        ConsultantClientMapping initial = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));

        // 가예약 없음 → finalize에서 차감 0회 → 회기 부여만 (잔여 10)
        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 0, 10);
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        ConsultantClientMapping approved = newMapping(
                MappingStatus.ACTIVE, PaymentStatus.APPROVED, 10, 0, 10);
        doReturn(approved).when(spyService).approveMapping(eq(MAPPING_ID), eq("SYSTEM_AUTO_OPTION_B"));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(result.getRemainingSessions()).isEqualTo(10);
        assertThat(result.getUsedSessions()).isZero();
        verify(spyService, times(1)).approveMapping(MAPPING_ID, "SYSTEM_AUTO_OPTION_B");
    }

    @Test
    @DisplayName("OCC: confirmDeposit 단계의 useSession 차감 경합 시 OptimisticLockingFailureException 전파")
    void checkoutSameDayCard_optimisticLockingConflict_propagates() {
        ConsultantClientMapping initial = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doThrow(new OptimisticLockingFailureException("동시 차감 충돌"))
                .when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null))
                .isInstanceOf(OptimisticLockingFailureException.class);

        verify(spyService, never()).approveMapping(anyLong(), anyString());
    }

    @Test
    @DisplayName("tenantId 누락: IllegalStateException")
    void checkoutSameDayCard_missingTenantId_throwsIllegalStateException() {
        TenantContextHolder.clear();

        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("매핑 없음: RuntimeException (배정을 찾을 수 없습니다)")
    void checkoutSameDayCard_mappingNotFound_throwsRuntimeException() {
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND);
    }

    @Test
    @DisplayName("매핑 status 가 PENDING_PAYMENT 가 아님 (ACTIVE + APPROVED): MappingAlreadyProcessedException")
    void checkoutSameDayCard_alreadyApproved_throwsIllegalStateException() {
        // 옵션 B v2.0 합의서 §4·§6 Q11 (2026-05-28): status 가드가 paymentStatus 보호 가드보다 먼저 발동.
        // MappingAlreadyProcessedException 은 IllegalStateException 을 상속하므로 instanceOf 회귀는 보존,
        // 메시지는 사용자 친화 카피("이미 처리 중입니다.") 로 통일된다.
        ConsultantClientMapping initial = newMapping(
                MappingStatus.ACTIVE, PaymentStatus.APPROVED, 10, 0, 10);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null))
                .isInstanceOf(IllegalStateException.class)
                .isInstanceOf(com.coresolution.consultation.exception.MappingAlreadyProcessedException.class)
                .hasMessageContaining("이미 처리 중입니다");

        verify(spyService, never()).confirmPayment(anyLong(), anyString(), anyString(), anyLong());
        verify(spyService, never()).confirmDeposit(anyLong(), anyString());
        verify(spyService, never()).approveMapping(anyLong(), anyString());
    }

    @Test
    @DisplayName("필수 인자(paymentMethod) 누락: IllegalArgumentException")
    void checkoutSameDayCard_blankPaymentMethod_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, "  ", PAYMENT_REFERENCE, PAYMENT_AMOUNT, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("필수 인자(paymentReference) 누락: IllegalArgumentException")
    void checkoutSameDayCard_nullPaymentReference_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, null, PAYMENT_AMOUNT, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("paymentAmount <= 0: IllegalArgumentException")
    void checkoutSameDayCard_nonPositiveAmount_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, 0L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, -100L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("호출 순서: confirmPayment → confirmDeposit → approveMapping (성공 분기)")
    void checkoutSameDayCard_callOrder_paymentDepositApprove() {
        ConsultantClientMapping initial = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(newMapping(MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 1, 9))
                .when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));
        doReturn(newMapping(MappingStatus.ACTIVE, PaymentStatus.APPROVED, 10, 1, 9))
                .when(spyService).approveMapping(eq(MAPPING_ID), eq("SYSTEM_AUTO_OPTION_B"));

        spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null);

        org.mockito.InOrder inOrder = Mockito.inOrder(spyService);
        inOrder.verify(spyService).confirmPayment(MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT);
        inOrder.verify(spyService).confirmDeposit(MAPPING_ID, PAYMENT_REFERENCE);
        inOrder.verify(spyService).approveMapping(MAPPING_ID, "SYSTEM_AUTO_OPTION_B");
    }

    @Test
    @DisplayName("confirmAndActivate happy path: PENDING_PAYMENT → ACTIVE (approve SYSTEM_AUTO_CONFIRM_ACTIVATE)")
    void confirmAndActivate_pendingPayment_reachesActive() {
        ConsultantClientMapping initial = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));

        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 0, 10);
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        ConsultantClientMapping approved = newMapping(
                MappingStatus.ACTIVE, PaymentStatus.APPROVED, 10, 0, 10);
        doReturn(approved).when(spyService).approveMapping(eq(MAPPING_ID), eq("SYSTEM_AUTO_CONFIRM_ACTIVATE"));

        ConsultantClientMapping result = spyService.confirmAndActivate(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, "req-confirm-1");

        assertThat(result.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        verify(spyService).confirmPayment(MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT);
        verify(spyService).confirmDeposit(MAPPING_ID, PAYMENT_REFERENCE);
        verify(spyService).approveMapping(MAPPING_ID, "SYSTEM_AUTO_CONFIRM_ACTIVATE");
    }

    @Test
    @DisplayName("confirmAndActivate: status not PENDING_PAYMENT → MappingAlreadyProcessedException (fail-closed)")
    void confirmAndActivate_notPendingPayment_throwsAlreadyProcessed() {
        ConsultantClientMapping initial = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 0, 10);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        assertThatThrownBy(() -> spyService.confirmAndActivate(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, "req-confirm-2"))
                .isInstanceOf(com.coresolution.consultation.exception.MappingAlreadyProcessedException.class);

        verify(spyService, never()).confirmPayment(anyLong(), anyString(), anyString(), anyLong());
        verify(spyService, never()).approveMapping(anyLong(), anyString());
    }

    @Test
    @DisplayName("sameDaySessionScheduleId 지정: confirmDeposit 후 useSessionForSpecificMapping 타겟 차감 호출")
    void checkoutSameDayCard_withSameDaySessionScheduleId_invokesTargetedRemDeduct() {
        final Long scheduleId = 777L;
        ConsultantClientMapping initial = newPendingPaymentMapping(1, 0, 0);
        ConsultantClientMapping afterTargetDeduct = newMapping(
                MappingStatus.SESSIONS_EXHAUSTED, PaymentStatus.APPROVED, 1, 1, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial), Optional.of(afterTargetDeduct));

        doReturn(newPaymentConfirmedMapping(1, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));

        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 1, 0, 1);
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        Schedule labeledCompleted = new Schedule();
        labeledCompleted.setId(scheduleId);
        labeledCompleted.setTenantId(TEST_TENANT_ID);
        labeledCompleted.setConsultantId(CONSULTANT_ID);
        labeledCompleted.setClientId(CLIENT_ID);
        labeledCompleted.setMappingId(MAPPING_ID);
        labeledCompleted.setSessionSequence(1);
        labeledCompleted.setStatus(ScheduleStatus.COMPLETED);
        when(scheduleRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(scheduleId)))
                .thenReturn(Optional.of(labeledCompleted));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, scheduleId);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.SESSIONS_EXHAUSTED);
        assertThat(result.getRemainingSessions()).isZero();
        verify(scheduleService).useSessionForSpecificMapping(
                eq(TEST_TENANT_ID), eq(MAPPING_ID), eq(CONSULTANT_ID), eq(CLIENT_ID), eq(labeledCompleted));
        verify(spyService, never()).approveMapping(anyLong(), anyString());
        verify(scheduleService, never()).reassignConsumingSchedulesOntoTargetAndDeduct(any(), any(), any());
    }

    @Test
    @DisplayName("sameDaySessionScheduleId가 테넌트에 없으면 EntityNotFoundException, 승인 없음")
    void checkoutSameDayCard_missingSameDaySchedule_throwsNotFound() {
        Long missingScheduleId = 404404L;
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(newPendingPaymentMapping(10, 0, 0)));
        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(newMapping(MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 0, 10))
                .when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));
        when(scheduleRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(missingScheduleId)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, missingScheduleId))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(ScheduleServiceUserFacingMessages.MSG_SCHEDULE_NOT_FOUND);

        verify(spyService, never()).approveMapping(anyLong(), anyString());
        verify(scheduleService, never()).useSessionForSpecificMapping(
                anyString(), anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("추가 패키지 당일 결제: 병합 시 타깃으로 일정 재귀속 차감을 위임")
    void checkoutSameDayCard_additionalPackage_delegatesReassignOnMerge() {
        Long targetId = 3150L;
        Long scheduleId = 5460L;
        ConsultantClientMapping initial = newPendingPaymentMapping(3, 0, 0);
        initial.setNotes(String.format(
                AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_LINE_FMT, targetId, 3));
        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 3, 0, 0);
        afterDeposit.setNotes(initial.getNotes());

        User consultant = initial.getConsultant();
        User client = initial.getClient();
        ConsultantClientMapping target = new ConsultantClientMapping();
        target.setId(targetId);
        target.setTenantId(TEST_TENANT_ID);
        target.setConsultant(consultant);
        target.setClient(client);
        target.setStatus(MappingStatus.ACTIVE);
        target.setPackageName("기존패키지");
        target.setTotalSessions(15);
        target.setUsedSessions(3);
        target.setRemainingSessions(12);

        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial), Optional.of(afterDeposit), Optional.of(afterDeposit));
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(targetId)))
                .thenReturn(Optional.of(target));
        when(mappingRepository.save(any(ConsultantClientMapping.class))).thenAnswer(inv -> inv.getArgument(0));
        doReturn(newPaymentConfirmedMapping(3, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        Schedule labeled = new Schedule();
        labeled.setId(scheduleId);
        labeled.setTenantId(TEST_TENANT_ID);
        labeled.setConsultantId(CONSULTANT_ID);
        labeled.setClientId(CLIENT_ID);
        labeled.setMappingId(MAPPING_ID);
        labeled.setSessionSequence(1);
        labeled.setStatus(ScheduleStatus.BOOKED);
        when(scheduleRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(scheduleId)))
                .thenReturn(Optional.of(labeled));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, scheduleId);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.TERMINATED);
        assertThat(target.getTotalSessions()).isEqualTo(18);
        assertThat(target.getUsedSessions()).isEqualTo(3);
        assertThat(target.getRemainingSessions()).isEqualTo(15);
        assertThat(target.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        verify(scheduleService).reassignConsumingSchedulesOntoTargetAndDeduct(
                eq(TEST_TENANT_ID), eq(MAPPING_ID), eq(target));
        verify(scheduleService).useSessionForSpecificMapping(
                eq(TEST_TENANT_ID), eq(MAPPING_ID), eq(CONSULTANT_ID), eq(CLIENT_ID), eq(labeled));
    }

    @Test
    @DisplayName("sameDaySessionScheduleId null: 타겟 차감 미호출 (라벨 배치만, 기존 동작)")
    void checkoutSameDayCard_nullSameDaySessionScheduleId_skipsTargetedDeduct() {
        ConsultantClientMapping initial = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial));

        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(newMapping(MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 1, 9))
                .when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));
        doReturn(newMapping(MappingStatus.ACTIVE, PaymentStatus.APPROVED, 10, 1, 9))
                .when(spyService).approveMapping(eq(MAPPING_ID), eq("SYSTEM_AUTO_OPTION_B"));

        spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null);

        verify(scheduleService, never()).useSessionForSpecificMapping(
                anyString(), anyLong(), anyLong(), anyLong(), any());
        verify(scheduleRepository, never()).findByTenantIdAndId(anyString(), anyLong());
    }

    @Test
    @DisplayName("sameDaySessionScheduleId 재호출: useSessionForSpecificMapping 멱등 경로 재진입 (used>=seq)")
    void checkoutSameDayCard_withSameDaySessionScheduleId_secondCallReinvokesIdempotentPath() {
        final Long scheduleId = 888L;
        ConsultantClientMapping initial = newPendingPaymentMapping(1, 0, 0);
        ConsultantClientMapping afterDeposit = newMapping(
                MappingStatus.SESSIONS_EXHAUSTED, PaymentStatus.APPROVED, 1, 1, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(initial), Optional.of(afterDeposit));

        doReturn(newPaymentConfirmedMapping(1, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(afterDeposit).when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));

        Schedule labeledCompleted = new Schedule();
        labeledCompleted.setId(scheduleId);
        labeledCompleted.setTenantId(TEST_TENANT_ID);
        labeledCompleted.setConsultantId(CONSULTANT_ID);
        labeledCompleted.setClientId(CLIENT_ID);
        labeledCompleted.setMappingId(MAPPING_ID);
        labeledCompleted.setSessionSequence(1);
        labeledCompleted.setStatus(ScheduleStatus.COMPLETED);
        when(scheduleRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(scheduleId)))
                .thenReturn(Optional.of(labeledCompleted));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, scheduleId);

        assertThat(result.getStatus()).isEqualTo(MappingStatus.SESSIONS_EXHAUSTED);
        verify(scheduleService).useSessionForSpecificMapping(
                eq(TEST_TENANT_ID), eq(MAPPING_ID), eq(CONSULTANT_ID), eq(CLIENT_ID), eq(labeledCompleted));
        // 실제 deduct 멱등은 ScheduleServiceImplFinalizeRecoveryTest 에서 used>=seq 검증.
        // 여기서는 타겟 호출이 confirmDeposit 이후 항상 1회 진입함을 고정한다.
        verify(scheduleService, times(1)).useSessionForSpecificMapping(
                anyString(), anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("미등록 결제 방식: IllegalArgumentException — 멱등 예약·결제·매핑 조회 전 차단")
    void checkoutSameDayCard_unregisteredPaymentMethod_rejectedBeforeReserve() {
        stubRegisteredPaymentMethods(PAYMENT_METHOD, PAYMENT_METHOD_BANK_TRANSFER);
        when(paymentMethodSsotService.resolvePaymentMethodCode(eq(TEST_TENANT_ID), eq("NOT_A_METHOD")))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, "NOT_A_METHOD", PAYMENT_REFERENCE, PAYMENT_AMOUNT, null, "req-invalid-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("결제 방식");

        verify(adminRequestIdempotencyService, never()).reserve(anyString(), anyString(), anyString(), anyLong());
        verify(mappingRepository, never()).findByTenantIdAndId(anyString(), anyLong());
        verify(spyService, never()).confirmPayment(anyLong(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("계좌이체(BANK_TRANSFER): 등록된 결제 방식이면 confirmPayment 로 그대로 전달")
    void checkoutSameDayCard_bankTransfer_passesMethodToConfirmPayment() {
        stubRegisteredPaymentMethods(PAYMENT_METHOD, PAYMENT_METHOD_BANK_TRANSFER);
        when(paymentMethodSsotService.resolvePaymentMethodCode(eq(TEST_TENANT_ID), eq(PAYMENT_METHOD_BANK_TRANSFER)))
                .thenReturn(Optional.of(paymentMethodCode(PAYMENT_METHOD_BANK_TRANSFER)));
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(newPendingPaymentMapping(10, 0, 0)));
        doReturn(newPaymentConfirmedMapping(10, 0, 0)).when(spyService).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD_BANK_TRANSFER), eq(PAYMENT_REFERENCE), eq(PAYMENT_AMOUNT));
        doReturn(newMapping(MappingStatus.DEPOSIT_PENDING, PaymentStatus.APPROVED, 10, 1, 9))
                .when(spyService).confirmDeposit(eq(MAPPING_ID), eq(PAYMENT_REFERENCE));
        doReturn(newMapping(MappingStatus.ACTIVE, PaymentStatus.APPROVED, 10, 1, 9))
                .when(spyService).approveMapping(eq(MAPPING_ID), eq("SYSTEM_AUTO_OPTION_B"));

        ConsultantClientMapping result = spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD_BANK_TRANSFER, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null, "req-bank-1");

        assertThat(result.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        verify(spyService, times(1)).confirmPayment(
                MAPPING_ID, PAYMENT_METHOD_BANK_TRANSFER, PAYMENT_REFERENCE, PAYMENT_AMOUNT);
        verify(spyService, never()).confirmPayment(
                eq(MAPPING_ID), eq(PAYMENT_METHOD), anyString(), anyLong());
    }

    @Test
    @DisplayName("confirmPayment 저장: 계좌이체는 BANK_TRANSFER, 카드는 CREDIT_CARD 로 매핑에 저장 (CARD 강제 없음)")
    void confirmPayment_storesSelectedCanonicalMethod_bankTransferVersusCard() {
        when(mappingRepository.save(any(ConsultantClientMapping.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ConsultantClientMapping bankMapping = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(bankMapping));
        when(paymentMethodSsotService.normalizeToCanonicalCodeValue(eq(TEST_TENANT_ID), eq(PAYMENT_METHOD_BANK_TRANSFER)))
                .thenReturn(PAYMENT_METHOD_BANK_TRANSFER);
        realService.confirmPayment(MAPPING_ID, PAYMENT_METHOD_BANK_TRANSFER, PAYMENT_REFERENCE, PAYMENT_AMOUNT);
        assertThat(bankMapping.getPaymentMethod()).isEqualTo(PAYMENT_METHOD_BANK_TRANSFER);
        assertThat(bankMapping.getPaymentReference()).isEqualTo(PAYMENT_REFERENCE);
        assertThat(bankMapping.getPaymentAmount()).isEqualTo(PAYMENT_AMOUNT);

        ConsultantClientMapping cardMapping = newPendingPaymentMapping(10, 0, 0);
        when(mappingRepository.findByTenantIdAndId(eq(TEST_TENANT_ID), eq(MAPPING_ID)))
                .thenReturn(Optional.of(cardMapping));
        when(paymentMethodSsotService.normalizeToCanonicalCodeValue(eq(TEST_TENANT_ID), eq(PAYMENT_METHOD)))
                .thenReturn(PAYMENT_METHOD);
        realService.confirmPayment(MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT);
        assertThat(cardMapping.getPaymentMethod()).isEqualTo(PAYMENT_METHOD);
    }

    @Test
    @DisplayName("다른 테넌트 컨텍스트: 타 테넌트 매핑은 조회되지 않아 결제·활성화 미진행")
    void checkoutSameDayCard_otherTenantContext_cannotReachMapping() {
        String otherTenantId = "tenant-other-" + UUID.randomUUID();
        TenantContextHolder.setTenantId(otherTenantId);
        when(mappingRepository.findByTenantIdAndId(eq(otherTenantId), eq(MAPPING_ID)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> spyService.checkoutSameDayCard(
                MAPPING_ID, PAYMENT_METHOD, PAYMENT_REFERENCE, PAYMENT_AMOUNT, null, "req-other-tenant-1"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining(AdminServiceUserFacingMessages.MSG_MAPPING_NOT_FOUND);

        verify(mappingRepository, never()).findByTenantIdAndId(eq(TEST_TENANT_ID), anyLong());
        verify(adminRequestIdempotencyService, never()).reserve(anyString(), anyString(), anyString(), anyLong());
        verify(spyService, never()).confirmPayment(anyLong(), anyString(), anyString(), anyLong());
    }

    private void stubRegisteredPaymentMethods(String... codeValues) {
        java.util.List<CommonCode> rows = new java.util.ArrayList<>();
        for (String codeValue : codeValues) {
            rows.add(paymentMethodCode(codeValue));
        }
        when(paymentMethodSsotService.getPaymentMethodCodes(eq(TEST_TENANT_ID))).thenReturn(rows);
    }

    private CommonCode paymentMethodCode(String codeValue) {
        return CommonCode.builder()
                .codeGroup("PAYMENT_METHOD")
                .codeValue(codeValue)
                .build();
    }

    /**
     * 결제 대기 상태(PENDING_PAYMENT, PaymentStatus.PENDING)의 mapping 매핑 인스턴스를 생성한다.
     */
    private ConsultantClientMapping newPendingPaymentMapping(int total, int used, int remaining) {
        return newMapping(MappingStatus.PENDING_PAYMENT, PaymentStatus.PENDING, total, used, remaining);
    }

    /**
     * 결제 확인 상태(PAYMENT_CONFIRMED, PaymentStatus.CONFIRMED)의 mapping 인스턴스를 생성한다.
     */
    private ConsultantClientMapping newPaymentConfirmedMapping(int total, int used, int remaining) {
        return newMapping(MappingStatus.PAYMENT_CONFIRMED, PaymentStatus.CONFIRMED, total, used, remaining);
    }

    private ConsultantClientMapping newMapping(MappingStatus status, PaymentStatus paymentStatus,
            int total, int used, int remaining) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(MAPPING_ID);
        mapping.setTenantId(TEST_TENANT_ID);
        mapping.setStatus(status);
        mapping.setPaymentStatus(paymentStatus);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(remaining);
        mapping.setPackageName("test-package");
        mapping.setPackagePrice(PAYMENT_AMOUNT);

        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        consultant.setTenantId(TEST_TENANT_ID);
        mapping.setConsultant(consultant);

        User client = new User();
        client.setId(CLIENT_ID);
        client.setTenantId(TEST_TENANT_ID);
        mapping.setClient(client);

        return mapping;
    }
}
