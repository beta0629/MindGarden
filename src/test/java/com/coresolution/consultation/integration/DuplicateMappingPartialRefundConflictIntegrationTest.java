package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping.PaymentStatus;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionStatus;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction.TransactionType;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AdminShopOrderRefundService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.RefundAutoCancelNotificationService;
import com.coresolution.consultation.service.SalaryTaxRateLookupService;
import com.coresolution.consultation.service.portone.PortOneV2PaymentCancelService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.support.IntegrationTestTenantSync;
import com.coresolution.integrationtest.support.WithMockAdminSecurityContext;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 이미 환불이 끝난 배정에 부분 환불을 다시 요청하면 409와 한국어 문구로 거절하고,
 * 환불 전표·PG 취소가 한 번만 남는지 HTTP 경로로 확인한다 (#2108 후속).
 *
 * @author CoreSolution
 * @since 2027-01-01
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@WithMockAdminSecurityContext
@DisplayName("중복 부분 환불 — 409·문구·전표 1건·PG 미추가")
class DuplicateMappingPartialRefundConflictIntegrationTest {

    private static final long PAID = 400_000L;
    private static final long SINGLE_PRICE = 90_000L;
    private static final String PARTIAL_REFUND_SUBCATEGORY = "CONSULTATION_PARTIAL_REFUND";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private ConsultantClientMappingRepository mappingRepository;
    @Autowired private FinancialTransactionRepository financialTransactionRepository;

    @MockBean private SalaryTaxRateLookupService salaryTaxRateLookupService;
    @MockBean private NotificationService notificationService;
    @MockBean private RefundAutoCancelNotificationService refundAutoCancelNotificationService;
    @MockBean private AdminShopOrderRefundService adminShopOrderRefundService;
    @MockBean private PortOneV2PaymentCancelService portOneV2PaymentCancelService;

    private final List<Long> createdMappingIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private String tenantId;
    private User consultant;
    private User client;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        when(salaryTaxRateLookupService.getVatRate(anyString())).thenReturn(new BigDecimal("0.10"));
        when(salaryTaxRateLookupService.getWithholdingNationalRate(anyString())).thenReturn(new BigDecimal("0.03"));
        when(salaryTaxRateLookupService.getWithholdingLocalRate(anyString())).thenReturn(new BigDecimal("0.003"));
        when(notificationService.sendRefundCompleted(any(), anyInt(), anyLong())).thenReturn(true);

        tenantId = "dup-rf-" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        IntegrationTestTenantSync.syncSecurityContextUserTenant(tenantId);
        TenantContextHolder.setTenantId(tenantId);
        consultant = saveUser(UserRole.CONSULTANT, "상담사");
        client = saveUser(UserRole.CLIENT, "내담자");
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.setTenantId(tenantId);
        financialTransactionRepository.deleteAll(financialTransactionRepository.findByTenantId(tenantId));
        createdMappingIds.forEach(mappingRepository::deleteById);
        createdUserIds.forEach(userRepository::deleteById);
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("환불 완료 배정에 재요청하면 409·이미 환불 완료 문구, 전표 1건, PortOne 취소 없음")
    void duplicatePartialRefund_conflictKeepsSingleLedgerWithoutPgCancel() throws Exception {
        ConsultantClientMapping mapping = saveMonthly(4, 2);

        mockMvc.perform(post("/api/v1/admin/mappings/{id}/partial-refund", mapping.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "refundSessions", 2,
                                "reason", "개인 사정")))
                        .sessionAttr(SessionConstants.USER_OBJECT, caller())
                        .sessionAttr(SessionConstants.TENANT_ID, tenantId))
                .andExpect(status().isOk());

        assertThat(activePartialRefundExpenses(mapping)).hasSize(1);
        assertThat(reload(mapping).getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);

        mockMvc.perform(post("/api/v1/admin/mappings/{id}/partial-refund", mapping.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "refundSessions", 1,
                                "reason", "재요청")))
                        .sessionAttr(SessionConstants.USER_OBJECT, caller())
                        .sessionAttr(SessionConstants.TENANT_ID, tenantId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("MAPPING_ALREADY_PROCESSED"))
                .andExpect(jsonPath("$.reason").value("ALREADY_CLOSED"))
                .andExpect(jsonPath("$.message")
                        .value(AdminServiceUserFacingMessages.MSG_MAPPING_ALREADY_REFUNDED));

        assertThat(activePartialRefundExpenses(mapping)).hasSize(1);
        assertThat(reload(mapping).getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(portOneV2PaymentCancelService, never()).cancelPayment(anyString(), anyString(), anyString());
        verify(portOneV2PaymentCancelService, never()).cancelPayment(anyString(), anyString(), anyString(), any());
        verify(adminShopOrderRefundService, never()).refundPaidOrder(anyString(), anyString(), anyString());
    }

    private List<FinancialTransaction> activePartialRefundExpenses(ConsultantClientMapping mapping) {
        return financialTransactionRepository.findByTenantId(tenantId).stream()
                .filter(t -> mapping.getId().equals(t.getRelatedEntityId()))
                .filter(t -> t.getRelatedEntityType() != null && t.getRelatedEntityType()
                        .startsWith(FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING))
                .filter(t -> t.getTransactionType() == TransactionType.EXPENSE)
                .filter(t -> PARTIAL_REFUND_SUBCATEGORY.equals(t.getSubcategory()))
                .filter(t -> t.getStatus() != TransactionStatus.CANCELLED
                        && t.getStatus() != TransactionStatus.REJECTED)
                .filter(t -> !Boolean.TRUE.equals(t.getIsDeleted()))
                .toList();
    }

    private ConsultantClientMapping reload(ConsultantClientMapping mapping) {
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getId()).orElseThrow();
    }

    private ConsultantClientMapping saveMonthly(int total, int used) {
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setTenantId(tenantId);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStartDate(LocalDateTime.now());
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setPaymentStatus(PaymentStatus.APPROVED);
        mapping.setPaymentMethod("CARD");
        mapping.setPaymentDate(today.minusDays(20).atTime(12, 0));
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setTotalSessions(total);
        mapping.setUsedSessions(used);
        mapping.setRemainingSessions(total - used);
        mapping.setPackageName("중복 환불 검증");
        mapping.setPackagePrice(PAID);
        mapping.setPaymentAmount(PAID);
        mapping.setUsagePeriodStart(today.minusDays(25));
        mapping.setUsagePeriodEnd(today.plusDays(10));
        mapping.setRefundSingleSessionCode("PACKAGE_001");
        mapping.setRefundSingleSessionPrice(SINGLE_PRICE);
        mapping.setIsDeleted(false);
        ConsultantClientMapping saved = mappingRepository.saveAndFlush(mapping);
        createdMappingIds.add(saved.getId());
        return saved;
    }

    private User saveUser(UserRole role, String name) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setTenantId(tenantId);
        user.setUserId("dup-rf-" + role.name().toLowerCase() + "-" + suffix);
        user.setEmail("dup-rf-" + suffix + "@example.test");
        user.setPassword("not-a-real-hash");
        user.setName(name);
        user.setRole(role);
        user.setIsDeleted(false);
        User saved = userRepository.saveAndFlush(user);
        createdUserIds.add(saved.getId());
        return saved;
    }

    private User caller() {
        User user = new User();
        user.setId(1L);
        user.setUserId("dup-rf-caller-admin");
        user.setRole(UserRole.ADMIN);
        user.setTenantId(tenantId);
        return user;
    }
}
