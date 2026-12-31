package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.PaymentTimingConstants;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.dto.ConsultantClientMappingCreateRequest;
import com.coresolution.consultation.dto.ConsultantTransferRequest;
import com.coresolution.consultation.dto.PendingPaymentPackageUpdateRequest;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.BatchNotificationDispatchService;
import com.coresolution.consultation.service.MappingSettlementNotificationHelper;
import com.coresolution.consultation.service.MonthlySubscriptionDeferredStartService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundBasisService;
import com.coresolution.consultation.service.PaymentMethodSsotService;
import com.coresolution.consultation.service.RealTimeStatisticsService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.util.StatusCodeHelper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 월 정액 매핑 생성·합산 차단·수정 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AdminServiceImpl — 월 정액 매핑")
class AdminServiceImplMonthlySubscriptionMappingTest {

    private static final String TENANT = "tenant-monthly";
    private static final Long CONSULTANT_ID = 11L;
    private static final Long NEW_CONSULTANT_ID = 12L;
    private static final Long CLIENT_ID = 21L;
    private static final Long NEW_MAPPING_ID = 1001L;
    private static final String MONTHLY_CODE = "PACKAGE_010";
    private static final String MONTHLY_NAME = "월 정액";
    private static final String PASS_NAME = "10회기";
    private static final String REFUND_BASIS_CODE = "SINGLE_90000";
    private static final long REFUND_BASIS_PRICE = 90_000L;
    private static final long PRICE = 320_000L;
    /** 월요일. 2027-03-01 ~ 2027-03-31 에 월요일 5번, 목요일 4번. */
    private static final LocalDate START = LocalDate.of(2027, 3, 1);
    private static final int CLIENT_SENT_SESSIONS = 99;

    @Mock private UserRepository userRepository;
    @Mock private ClientRepository clientRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private ScheduleRepository scheduleRepository;
    @Mock private CommonCodeRepository commonCodeRepository;
    @Mock private PaymentMethodSsotService paymentMethodSsotService;
    @Mock private RealTimeStatisticsService realTimeStatisticsService;
    @Mock private StatusCodeHelper statusCodeHelper;
    @Mock private ScheduleService scheduleService;
    @Mock private MappingSettlementNotificationHelper mappingSettlementNotificationHelper;
    @Mock private BatchNotificationDispatchService batchNotificationDispatchService;
    @Mock private MonthlySubscriptionRefundBasisService monthlySubscriptionRefundBasisService;
    @Mock private MonthlySubscriptionDeferredStartService monthlySubscriptionDeferredStartService;

    @InjectMocks private AdminServiceImpl adminService;

    private User consultant;
    private User client;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT);
        // @Autowired 필드 — @InjectMocks 생성자 주입만으로는 채워지지 않는다.
        ReflectionTestUtils.setField(
                adminService, "monthlySubscriptionRefundBasisService", monthlySubscriptionRefundBasisService);
        ReflectionTestUtils.setField(
                adminService, "monthlySubscriptionDeferredStartService", monthlySubscriptionDeferredStartService);
        when(monthlySubscriptionDeferredStartService.shouldDeferPeriodStart(anyString(), anyLong()))
                .thenReturn(false);
        when(monthlySubscriptionDeferredStartService.findDeferredMonthlies(anyString(), anyLong()))
                .thenReturn(List.of());
        when(mappingRepository.findOverlappingUsagePeriodForUpdate(
                anyString(), anyLong(), anyLong(), any(), anyCollection(), any(), any()))
                .thenReturn(List.of());
        consultant = user(CONSULTANT_ID, UserRole.CONSULTANT);
        client = user(CLIENT_ID, UserRole.CLIENT);
        when(mappingRepository.save(any(ConsultantClientMapping.class))).thenAnswer(inv -> {
            ConsultantClientMapping mapping = inv.getArgument(0);
            if (mapping.getId() == null) {
                mapping.setId(NEW_MAPPING_ID);
            }
            return mapping;
        });
        CommonCode monthly = packageRow(MONTHLY_CODE, MONTHLY_NAME,
                "{\"sessions\":4,\"price\":320000,\"usageType\":\"MONTHLY_SUBSCRIPTION\"}");
        when(commonCodeRepository.findTenantCodesByGroupIncludingInactive(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP))
                .thenReturn(List.of(monthly,
                        packageRow("PACKAGE_001", PASS_NAME, "{\"sessions\":10,\"price\":700000}")));
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ConsultationPackageCodeConstants.CODE_GROUP, MONTHLY_CODE))
                .thenReturn(Optional.of(monthly));
        // packageCode 는 요청에 없을 수 있어 nullable. 월 정액 생성 경로만 호출된다.
        when(monthlySubscriptionRefundBasisService.resolveMonthlyPackageCode(
                anyString(), any(), any()))
                .thenReturn(MONTHLY_CODE);
        when(monthlySubscriptionRefundBasisService.requireRefundBasisCodeFromMonthlyPackage(
                anyString(), anyString()))
                .thenReturn(REFUND_BASIS_CODE);
        when(monthlySubscriptionRefundBasisService.resolveActiveRefundBasisPrice(
                anyString(), anyString()))
                .thenReturn(REFUND_BASIS_PRICE);
        givenExisting();
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("회기 수·기간은 서버가 계산하고 클라이언트가 보낸 회기 수는 무시한다")
    void monthlySessionsAreCalculatedByServer() {
        ConsultantClientMapping saved = adminService.createMappingFromAdmin(monthlyRequest());

        assertThat(saved.getUsageType()).isEqualTo(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        assertThat(saved.getTotalSessions()).isEqualTo(5);
        assertThat(saved.getRemainingSessions()).isZero();
        assertThat(saved.getStatus()).isEqualTo(MappingStatus.PENDING_PAYMENT);
        assertThat(saved.getUsagePeriodStart()).isEqualTo(START);
        assertThat(saved.getUsagePeriodEnd()).isEqualTo(LocalDate.of(2027, 3, 31));
        assertThat(saved.getUsagePeriodAnchorDay()).isEqualTo(1);
        assertThat(saved.getConsultationWeekday()).isEqualTo(1);
    }

    @Test
    @DisplayName("상담 요일을 고르면 그 요일로 센다. 패키지 코드가 있으면 이름보다 코드를 따른다")
    void explicitWeekdayAndPackageCode() {
        ConsultantClientMappingCreateRequest request = monthlyRequest();
        request.setPackageName("화면에서 바꾼 이름");
        request.setPackageCode(MONTHLY_CODE);
        request.setConsultationWeekday(4);

        ConsultantClientMapping saved = adminService.createMappingFromAdmin(request);

        assertThat(saved.isMonthlySubscription()).isTrue();
        assertThat(saved.getConsultationWeekday()).isEqualTo(4);
        assertThat(saved.getTotalSessions()).isEqualTo(4);
    }

    @Test
    @DisplayName("이용 시작일이 없으면 저장하지 않고 안내한다")
    void monthlyRequiresPeriodStart() {
        ConsultantClientMappingCreateRequest request = monthlyRequest();
        request.setUsagePeriodStart(null);

        assertThatThrownBy(() -> adminService.createMappingFromAdmin(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED);
        verify(mappingRepository, never()).save(any());
    }

    @Test
    @DisplayName("회기권 잔여가 있으면 시작일 없이 대기 월 정액을 만들고 요일만 저장한다")
    void deferredMonthlyWhenSessionPassRemaining() {
        when(monthlySubscriptionDeferredStartService.shouldDeferPeriodStart(TENANT, CLIENT_ID))
                .thenReturn(true);
        ConsultantClientMappingCreateRequest request = monthlyRequest();
        request.setUsagePeriodStart(null);
        request.setConsultationWeekday(3);

        ConsultantClientMapping saved = adminService.createMappingFromAdmin(request);

        assertThat(saved.isMonthlySubscription()).isTrue();
        assertThat(saved.isUsagePeriodDeferred()).isTrue();
        assertThat(saved.getUsagePeriodStart()).isNull();
        assertThat(saved.getUsagePeriodEnd()).isNull();
        assertThat(saved.getConsultationWeekday()).isEqualTo(3);
        assertThat(saved.getTotalSessions()).isZero();
        assertThat(saved.getRemainingSessions()).isZero();
        assertThat(saved.getStatus()).isEqualTo(MappingStatus.PENDING_PAYMENT);
        assertThat(saved.getRefundSingleSessionCode()).isEqualTo(REFUND_BASIS_CODE);
    }

    @Test
    @DisplayName("대기 월 정액은 요일이 없으면 거절한다")
    void deferredMonthlyRequiresWeekday() {
        when(monthlySubscriptionDeferredStartService.shouldDeferPeriodStart(TENANT, CLIENT_ID))
                .thenReturn(true);
        ConsultantClientMappingCreateRequest request = monthlyRequest();
        request.setUsagePeriodStart(null);
        request.setConsultationWeekday(null);

        assertThatThrownBy(() -> adminService.createMappingFromAdmin(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_DEFERRED_WEEKDAY_REQUIRED);
        verify(mappingRepository, never()).save(any());
    }

    @Test
    @DisplayName("다른 패키지와 함께 고른 월 정액은 거절한다")
    void combinedMonthlyIsRejected() {
        ConsultantClientMappingCreateRequest request = monthlyRequest();
        request.setPackageName(PASS_NAME + " + " + MONTHLY_NAME);

        assertThatThrownBy(() -> adminService.createMappingFromAdmin(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_COMBINED_NOT_ALLOWED);
        verify(mappingRepository, never()).save(any());
    }

    @Test
    @DisplayName("usageType 이 없는 상품·모르는 이름은 회기권이고 요청 회기 수를 그대로 쓴다")
    void packageWithoutUsageTypeIsSessionPass() {
        for (String name : List.of(PASS_NAME, "10회기 + 검사", "직접 입력 상품")) {
            ConsultantClientMapping saved = adminService.createMappingFromAdmin(passRequest(name, 10));

            assertThat(saved.getUsageType()).isEqualTo(ConsultationPackageUsageType.SESSION_PASS);
            assertThat(saved.getTotalSessions()).isEqualTo(10);
            assertThat(saved.getUsagePeriodStart()).isNull();
        }
    }

    @Test
    @DisplayName("월 정액 → 기존 ACTIVE(월 정액·회기권): 합산 0, 승인하면 자기 회기로 따로 ACTIVE")
    void monthlyNeverMergesIntoActive() {
        for (ConsultationPackageUsageType existingType
                : new ConsultationPackageUsageType[] {ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, null}) {
            ConsultantClientMapping active = existing(42L, existingType, MappingStatus.ACTIVE, 5, 2, 3);
            givenExisting(active);

            ConsultantClientMapping saved = adminService.createMappingFromAdmin(monthlyRequest());
            assertThat(saved.getNotes()).isNull();

            ConsultantClientMapping approved = depositAndApprove(saved);

            assertThat(approved.getStatus()).isEqualTo(MappingStatus.ACTIVE);
            assertThat(approved.getRemainingSessions()).isEqualTo(5);
            assertUntouched(active, MappingStatus.ACTIVE, 5, 2, 3);
        }
    }

    @Test
    @DisplayName("회기권 → 기존 ACTIVE 월 정액: 추가 패키지로 표시하지 않고 따로 ACTIVE")
    void sessionPassNeverMergesIntoMonthly() {
        ConsultantClientMapping active = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        givenExisting(active);

        ConsultantClientMapping saved = adminService.createMappingFromAdmin(passRequest(PASS_NAME, 10));
        ConsultantClientMapping approved = depositAndApprove(saved);

        assertThat(approved.getStatus()).isEqualTo(MappingStatus.ACTIVE);
        assertThat(approved.getRemainingSessions()).isEqualTo(10);
        assertUntouched(active, MappingStatus.ACTIVE, 5, 2, 3);
    }

    @Test
    @DisplayName("회귀: 회기권 → 기존 ACTIVE 회기권은 승인 시 그대로 합산한다")
    void sessionPassStillMergesIntoSessionPass() {
        ConsultantClientMapping active = existing(42L, null, MappingStatus.ACTIVE, 10, 4, 6);
        ConsultantClientMapping monthly = existing(43L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        givenExisting(monthly, active);

        ConsultantClientMapping saved = adminService.createMappingFromAdmin(passRequest(PASS_NAME, 10));
        assertThat(saved.getNotes()).contains("activeMappingId=42");
        ConsultantClientMapping merged = depositAndApprove(saved);

        assertThat(merged.getStatus()).isEqualTo(MappingStatus.TERMINATED);
        assertUntouched(active, MappingStatus.ACTIVE, 20, 4, 16);
        assertUntouched(monthly, MappingStatus.ACTIVE, 5, 2, 3);
    }

    @Test
    @DisplayName("합산 대상이 월 정액으로 적힌 추가 패키지 행은 승인을 거절하고 회기를 바꾸지 않는다")
    void approveRejectsMonthlyMergeTarget() {
        ConsultantClientMapping active = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        givenExisting(active);
        ConsultantClientMapping additional = existing(77L, null, MappingStatus.DEPOSIT_PENDING, 10, 0, 0);
        additional.setNotes(String.format(
                AdminServiceUserFacingMessages.NOTES_ADDITIONAL_MAPPING_LINE_FMT, 42L, 10));
        givenFindById(additional);

        assertThatThrownBy(() -> adminService.approveMapping(77L, "admin"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        assertUntouched(active, MappingStatus.ACTIVE, 5, 2, 3);
    }

    @Test
    @DisplayName("승인 대기 중인 월 정액은 새 배정 때문에 자동 종료·소진되지 않는다")
    void pendingMonthlyIsNotAutoTerminated() {
        ConsultantClientMapping awaiting = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.DEPOSIT_PENDING, 5, 0, 5);
        givenExisting(awaiting);

        adminService.createMappingFromAdmin(monthlyRequest());
        adminService.createMappingFromAdmin(passRequest(PASS_NAME, 10));

        assertUntouched(awaiting, MappingStatus.DEPOSIT_PENDING, 5, 0, 5);
    }

    @Test
    @DisplayName("이번 기간 회기가 남아 있어도 당일 카드로 다음 기간을 등록할 수 있다")
    void nextPeriodAllowedWithSameDayCard() {
        givenExisting(existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3));
        ConsultantClientMappingCreateRequest request = monthlyRequest();
        request.setPaymentTiming(PaymentTimingConstants.SAME_DAY_CARD);

        assertThat(adminService.createMappingFromAdmin(request).getStatus())
                .isEqualTo(MappingStatus.PENDING_PAYMENT);
    }

    @Test
    @DisplayName("월 정액 매핑은 회기 추가를 거절한다")
    void extendSessionsRejectsMonthly() {
        ConsultantClientMapping monthly = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        givenFindById(monthly);

        assertThatThrownBy(() -> adminService.extendSessions(42L, 2, MONTHLY_NAME, PRICE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_MERGE_NOT_ALLOWED);
        assertUntouched(monthly, MappingStatus.ACTIVE, 5, 2, 3);
    }

    @Test
    @DisplayName("중복 매칭 통합은 기간이 다른 월 정액을 합치지 않는다")
    void mergeDuplicatesSkipsMonthly() {
        ConsultantClientMapping first = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        ConsultantClientMapping second = existing(43L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 4, 0, 4);
        when(mappingRepository.findByTenantIdAndStatus(TENANT, MappingStatus.ACTIVE))
                .thenReturn(List.of(first, second));

        assertThat(adminService.findDuplicateMappings()).isEmpty();
        assertThat(adminService.mergeDuplicateMappings().get("mergedCount")).isEqualTo(0);
        assertUntouched(first, MappingStatus.ACTIVE, 5, 2, 3);
        assertUntouched(second, MappingStatus.ACTIVE, 4, 0, 4);
    }

    @Test
    @DisplayName("수정·결제 대기 패키지 변경에서도 클라이언트 회기 수를 반영하지 않는다")
    void updateIgnoresClientSessions() {
        ConsultantClientMapping mapping = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.PENDING_PAYMENT, 5, 0, 0);
        mapping.setPackageName(MONTHLY_NAME);
        mapping.setPaymentStatus(PaymentStatus.PENDING);
        givenFindById(mapping);
        ConsultantClientMappingCreateRequest update = monthlyRequest();
        update.setConsultantId(null);
        update.setStatus(null);
        update.setPaymentStatus(null);
        update.setRemainingSessions(CLIENT_SENT_SESSIONS);

        adminService.assertMappingSessionUpdate(42L, update);
        adminService.updateMapping(42L, update, "admin");
        assertUntouched(mapping, MappingStatus.PENDING_PAYMENT, 5, 0, 0);

        adminService.updatePendingPaymentPackage(42L, PendingPaymentPackageUpdateRequest.builder()
                .packageName(MONTHLY_NAME).packagePrice(PRICE).totalSessions(CLIENT_SENT_SESSIONS).build(), "admin");
        assertUntouched(mapping, MappingStatus.PENDING_PAYMENT, 5, 0, 0);
    }

    @Test
    @DisplayName("입금 확인된 월 정액의 ERP 동기화 계획에도 서버 회기 수를 쓴다")
    void erpSyncPlanUsesServerSessions() {
        ConsultantClientMapping mapping = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        mapping.setPackageName(MONTHLY_NAME);
        mapping.setPackagePrice(PRICE);
        givenFindById(mapping);
        ConsultantClientMappingCreateRequest update = monthlyRequest();
        update.setStatus(null);
        update.setPaymentStatus(null);

        assertThat(adminService.planMappingPackageErpSync(42L, update, "admin")).isEmpty();

        update.setPackagePrice(PRICE + 1);
        assertThat(adminService.planMappingPackageErpSync(42L, update, "admin"))
                .get().extracting("totalSessions").isEqualTo(5);
    }

    @Test
    @DisplayName("회기권↔월 정액으로 패키지만 바꾸는 수정은 거절한다")
    void updateRejectsUsageTypeChange() {
        ConsultantClientMapping pass = existing(42L, null, MappingStatus.ACTIVE, 10, 4, 6);
        pass.setPackageName(PASS_NAME);
        givenFindById(pass);

        assertThatThrownBy(() -> adminService.assertMappingSessionUpdate(42L, monthlyRequest()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_USAGE_TYPE_CHANGE_NOT_ALLOWED);
        assertThatThrownBy(() -> adminService.updateMapping(42L, monthlyRequest(), "admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_USAGE_TYPE_CHANGE_NOT_ALLOWED);
        assertThat(pass.getPackageName()).isEqualTo(PASS_NAME);
    }

    @Test
    @DisplayName("대상 상담사에 겹치는 월 정액이 있으면 상담사 변경을 거절한다")
    void transferRejectsOverlappingMonthlyOnTarget() {
        ConsultantClientMapping current = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        ConsultantClientMapping blocking = existing(44L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 4, 0, 4);
        blocking.setConsultant(user(NEW_CONSULTANT_ID, UserRole.CONSULTANT));
        givenFindById(current);
        user(NEW_CONSULTANT_ID, UserRole.CONSULTANT);
        when(mappingRepository.findOverlappingUsagePeriodForUpdate(
                eq(TENANT), eq(NEW_CONSULTANT_ID), eq(CLIENT_ID), any(), anyCollection(), any(), any()))
                .thenReturn(List.of(blocking));

        ConsultantTransferRequest request = new ConsultantTransferRequest();
        request.setCurrentMappingId(42L);
        request.setNewConsultantId(NEW_CONSULTANT_ID);
        request.setTransferReason("겹침");

        assertThatThrownBy(() -> adminService.transferConsultant(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("이미 같은 기간에 이용 중인 월 정액");
    }

    @Test
    @DisplayName("상담사 변경은 남은 회기와 이용 기간을 그대로 이어받는다")
    void transferKeepsMonthlyPeriod() {
        ConsultantClientMapping current = existing(42L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 5, 2, 3);
        givenFindById(current);
        user(NEW_CONSULTANT_ID, UserRole.CONSULTANT);
        ConsultantTransferRequest request = new ConsultantTransferRequest();
        request.setCurrentMappingId(42L);
        request.setNewConsultantId(NEW_CONSULTANT_ID);
        request.setTotalSessions(CLIENT_SENT_SESSIONS);
        request.setRemainingSessions(CLIENT_SENT_SESSIONS);

        ConsultantClientMapping moved = adminService.transferConsultant(request);

        assertThat(moved.isMonthlySubscription()).isTrue();
        assertThat(moved.getUsagePeriodEnd()).isEqualTo(current.getUsagePeriodEnd());
        assertUntouched(moved, MappingStatus.ACTIVE, 3, 0, 3);
    }

    @Test
    @DisplayName("상담사 삭제·이전도 이용 기간 밖 월 정액 일정은 옮기지 않고 기간 안 일정은 옮긴다")
    void deleteWithTransferRejectsScheduleOutsidePeriod() {
        ConsultantClientMapping current = existing(43L, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION,
                MappingStatus.ACTIVE, 4, 1, 3);
        user(NEW_CONSULTANT_ID, UserRole.CONSULTANT).setIsActive(true);
        when(mappingRepository.findByTenantId(TENANT)).thenReturn(List.of(current));
        when(statusCodeHelper.getStatusCodeValue("MAPPING_STATUS", "TERMINATED")).thenReturn("TERMINATED");
        when(statusCodeHelper.getStatusCodeValue("MAPPING_STATUS", "ACTIVE")).thenReturn("ACTIVE");
        Schedule schedule = new Schedule();
        schedule.setMappingId(43L);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setStatus(ScheduleStatus.BOOKED);
        schedule.setDate(START);
        when(scheduleRepository.findByTenantIdAndConsultantIdAndDateGreaterThanEqual(
                eq(TENANT), eq(CONSULTANT_ID), any())).thenReturn(List.of(schedule));

        assertThatThrownBy(() -> adminService.deleteConsultantWithTransfer(
                CONSULTANT_ID, NEW_CONSULTANT_ID, "퇴사"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MonthlySubscriptionMessages.MSG_DATE_OUT_OF_PERIOD);
        assertThat(schedule.getConsultantId()).isEqualTo(CONSULTANT_ID);

        current.setStatus(MappingStatus.ACTIVE);
        schedule.setDate(START.minusDays(1));
        adminService.deleteConsultantWithTransfer(CONSULTANT_ID, NEW_CONSULTANT_ID, "퇴사");
        assertThat(schedule.getConsultantId()).isEqualTo(NEW_CONSULTANT_ID);
    }

    private ConsultantClientMapping depositAndApprove(ConsultantClientMapping mapping) {
        givenFindById(mapping);
        mapping.setPaymentStatus(PaymentStatus.CONFIRMED);
        // 결제 금액이 없으면 ERP 전표를 만들지 않아 회기 처리만 확인할 수 있다.
        mapping.setPackagePrice(0L);
        mapping.setPaymentAmount(0L);
        adminService.confirmDeposit(mapping.getId(), "DEPOSIT");
        return adminService.approveMapping(mapping.getId(), "admin");
    }

    private static void assertUntouched(
            ConsultantClientMapping mapping, MappingStatus status, int total, int used, int remaining) {
        assertThat(mapping.getStatus()).isEqualTo(status);
        assertThat(mapping.getTotalSessions()).isEqualTo(total);
        assertThat(mapping.getUsedSessions()).isEqualTo(used);
        assertThat(mapping.getRemainingSessions()).isEqualTo(remaining);
    }

    private void givenExisting(ConsultantClientMapping... mappings) {
        when(mappingRepository.findByTenantIdAndConsultantAndClientAndStatusIn(
                eq(TENANT), eq(consultant), eq(client), anyCollection()))
                .thenReturn(new ArrayList<>(List.of(mappings)));
        for (ConsultantClientMapping mapping : mappings) {
            givenFindById(mapping);
        }
    }

    private void givenFindById(ConsultantClientMapping mapping) {
        when(mappingRepository.findByTenantIdAndId(TENANT, mapping.getId())).thenReturn(Optional.of(mapping));
    }

    private User user(Long id, UserRole role) {
        User user = new User();
        user.setId(id);
        user.setTenantId(TENANT);
        user.setRole(role);
        user.setName("사용자" + id);
        when(userRepository.findByTenantIdAndId(TENANT, id)).thenReturn(Optional.of(user));
        when(userRepository.lockClientRowForMappingCreate(anyString(), anyLong())).thenReturn(List.of(id));
        return user;
    }

    private ConsultantClientMapping existing(Long id, ConsultationPackageUsageType usageType,
            MappingStatus status, int total, int used, int remaining) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTenantId(TENANT);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setUsageType(usageType);
        if (usageType == ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION) {
            mapping.setUsagePeriodStart(START.minusMonths(1));
            mapping.setUsagePeriodEnd(START.minusDays(1));
        }
        mapping.setStatus(status);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(remaining);
        return mapping;
    }

    private static CommonCode packageRow(String code, String name, String extraData) {
        CommonCode row = new CommonCode();
        row.setCodeGroup(ConsultationPackageCodeConstants.CODE_GROUP);
        row.setCodeValue(code);
        row.setCodeLabel(name);
        row.setKoreanName(name);
        row.setExtraData(extraData);
        row.setIsDeleted(false);
        return row;
    }

    private static ConsultantClientMappingCreateRequest monthlyRequest() {
        ConsultantClientMappingCreateRequest request = passRequest(MONTHLY_NAME, CLIENT_SENT_SESSIONS);
        request.setUsagePeriodStart(START);
        return request;
    }

    private static ConsultantClientMappingCreateRequest passRequest(String packageName, int totalSessions) {
        ConsultantClientMappingCreateRequest request = new ConsultantClientMappingCreateRequest();
        request.setConsultantId(CONSULTANT_ID);
        request.setClientId(CLIENT_ID);
        request.setPackageName(packageName);
        request.setPackagePrice(PRICE);
        request.setPaymentAmount(PRICE);
        request.setTotalSessions(totalSessions);
        request.setStatus(MappingStatus.PENDING_PAYMENT.name());
        request.setPaymentStatus(PaymentStatus.PENDING.name());
        request.setPaymentTiming(PaymentTimingConstants.ADVANCE);
        return request;
    }
}
