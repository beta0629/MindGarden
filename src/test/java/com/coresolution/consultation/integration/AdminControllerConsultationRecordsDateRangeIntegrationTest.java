package com.coresolution.consultation.integration;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultationRecord;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.service.ConsultationRecordPersonNameResolver;
import com.coresolution.consultation.service.RoleCommonCodeAuthorizationService;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.integrationtest.support.WithMockAdminSecurityContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AdminController GET {@code /api/v1/admin/consultation-records} —
 * P0 핫픽스 (2026-05-29) 회귀 가드 통합 테스트.
 *
 * <p>검증 항목 (4):
 * <ol>
 *   <li>{@code startDate}/{@code endDate} (ISO-8601) 가 Repository 까지 그대로 전달된다.</li>
 *   <li>{@code size=500} 요청 시 본 엔드포인트 한정 200 캡이 적용된다
 *       (기존 {@link com.coresolution.core.util.PaginationUtils#MAX_PAGE_SIZE}=50 우회).</li>
 *   <li>날짜 필터 미지정 시 기존 전체 조회 Repository 메서드를 호출한다 (backward compatibility).</li>
 *   <li>{@link TenantContextHolder} 가 세션 tenantId 로 보존된다 (멀티테넌트 격리).</li>
 * </ol>
 *
 * <p>참고: {@code docs/project-management/2026-05-29/CONSULTATION_LOG_VIEW_APRIL_MISSING_DEBUG.md}.
 *
 * @author MindGarden
 * @since 2026-05-29
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Transactional
@WithMockAdminSecurityContext
@DisplayName("AdminController /consultation-records — 기간 필터 & 200 캡 (P0 핫픽스 2026-05-29)")
class AdminControllerConsultationRecordsDateRangeIntegrationTest {

    // tenant_id 컬럼 길이(36) 한도. UUID(no-dash) 32자 + prefix 4자 = 36자.
    private static final String TEST_TENANT_ID = "acr-"
            + UUID.randomUUID().toString().replace("-", "").substring(0, 32);

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ConsultationRecordRepository consultationRecordRepository;

    @MockBean
    private RoleCommonCodeAuthorizationService roleCommonCodeAuthorizationService;

    @MockBean
    private ConsultationRecordPersonNameResolver consultationRecordPersonNameResolver;

    private User adminUser;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setUserId("admin-records");
        adminUser.setEmail("admin@records.test");
        adminUser.setName("테스트관리자");
        adminUser.setTenantId(TEST_TENANT_ID);
        adminUser.setRole(UserRole.ADMIN);
        // @WithMockAdminSecurityContext 기본 "test-tenant" 를 세션과 동일한 TEST_TENANT_ID 로 덮어쓴다.
        TenantContextHolder.setTenantId(TEST_TENANT_ID);

        when(roleCommonCodeAuthorizationService.isAdminOrStaffRoleFromCommonCode(any(UserRole.class)))
                .thenReturn(true);

        when(consultationRecordRepository
                .findByTenantIdAndIsDeletedFalseOrderBySessionDateDesc(anyString(), any(Pageable.class)))
                .thenReturn(emptyPage());
        when(consultationRecordRepository
                .findByTenantIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        anyString(), any(LocalDate.class), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(emptyPage());
        when(consultationRecordRepository
                .findByTenantIdAndConsultantIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        anyString(), anyLong(), any(LocalDate.class), any(LocalDate.class), any(Pageable.class)))
                .thenReturn(emptyPage());
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    private static Page<ConsultationRecord> emptyPage() {
        return new PageImpl<>(java.util.Collections.emptyList());
    }

    @Test
    @DisplayName("startDate/endDate (ISO-8601) 가 Repository 로 그대로 전달된다 — 4월 1일~30일")
    void startEndDate_passedThroughToRepository() throws Exception {
        mockMvc.perform(get("/api/v1/admin/consultation-records")
                        .param("startDate", "2026-04-01")
                        .param("endDate", "2026-04-30")
                        .param("page", "0")
                        .param("size", "100")
                        .sessionAttr(SessionConstants.USER_OBJECT, adminUser)
                        .sessionAttr(SessionConstants.TENANT_ID, TEST_TENANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        ArgumentCaptor<LocalDate> startCaptor = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> endCaptor = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

        verify(consultationRecordRepository)
                .findByTenantIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        eq(TEST_TENANT_ID),
                        startCaptor.capture(),
                        endCaptor.capture(),
                        pageableCaptor.capture());

        assertThat(startCaptor.getValue()).isEqualTo(LocalDate.of(2026, 4, 1));
        assertThat(endCaptor.getValue()).isEqualTo(LocalDate.of(2026, 4, 30));
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);
    }

    @Test
    @DisplayName("size=500 요청 시 본 엔드포인트 한정 200 캡 적용 (전역 MAX_PAGE_SIZE=50 우회)")
    void sizeOverCap_isCappedAt200() throws Exception {
        mockMvc.perform(get("/api/v1/admin/consultation-records")
                        .param("size", "500")
                        .sessionAttr(SessionConstants.USER_OBJECT, adminUser)
                        .sessionAttr(SessionConstants.TENANT_ID, TEST_TENANT_ID))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(consultationRecordRepository)
                .findByTenantIdAndIsDeletedFalseOrderBySessionDateDesc(
                        eq(TEST_TENANT_ID), pageableCaptor.capture());

        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(200);
    }

    @Test
    @DisplayName("startDate/endDate 미지정 시 기존 전체 조회 Repository 메서드를 호출한다 (backward compat)")
    void noDateRange_callsLegacyRepository() throws Exception {
        mockMvc.perform(get("/api/v1/admin/consultation-records")
                        .param("size", "50")
                        .sessionAttr(SessionConstants.USER_OBJECT, adminUser)
                        .sessionAttr(SessionConstants.TENANT_ID, TEST_TENANT_ID))
                .andExpect(status().isOk());

        verify(consultationRecordRepository)
                .findByTenantIdAndIsDeletedFalseOrderBySessionDateDesc(
                        eq(TEST_TENANT_ID), any(Pageable.class));
    }

    @Test
    @DisplayName("consultantId + 기간 — 같은 조건의 기간 집계와 정렬 키를 조회하고 날짜 내림차순 목록은 쓰지 않는다")
    void consultantPlusDateRange_usesPeriodAggregateNotDateDescPage() throws Exception {
        Long consultantId = 77L;

        mockMvc.perform(get("/api/v1/admin/consultation-records")
                        .param("consultantId", String.valueOf(consultantId))
                        .param("startDate", "2026-04-01")
                        .param("endDate", "2026-04-30")
                        .param("size", "100")
                        .sessionAttr(SessionConstants.USER_OBJECT, adminUser)
                        .sessionAttr(SessionConstants.TENANT_ID, TEST_TENANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupSummary.mode").value("COUNSELOR"));

        verify(consultationRecordRepository).aggregateConsultationLogByClient(
                eq(TEST_TENANT_ID),
                eq(consultantId),
                isNull(),
                eq(LocalDate.of(2026, 4, 1)),
                eq(LocalDate.of(2026, 4, 30)),
                isNull(),
                eq(false),
                eq("%"),
                anyList());
        verify(consultationRecordRepository).findConsultationLogSortKeys(
                eq(TEST_TENANT_ID),
                eq(consultantId),
                isNull(),
                eq(LocalDate.of(2026, 4, 1)),
                eq(LocalDate.of(2026, 4, 30)),
                isNull(),
                eq(false),
                eq("%"),
                anyList());
        verify(consultationRecordRepository, never())
                .findByTenantIdAndConsultantIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        anyString(), anyLong(), any(LocalDate.class), any(LocalDate.class), any(Pageable.class));
    }

    @Test
    @DisplayName("목록 응답에 복호화된 clientName·consultantName 이 있고, 맵에 없는 id 는 null, 이름 조회는 한 번")
    void list_includesResolvedPersonNames_oncePerPage() throws Exception {
        long namedClientId = 810L;
        long namedConsultantId = 820L;
        long missingClientId = 830L;
        ConsultationRecord named = record(901L, namedClientId, namedConsultantId, "요약 첫 줄");
        ConsultationRecord missing = record(902L, missingClientId, namedConsultantId, "본문은목록에없다");
        when(consultationRecordRepository
                .findByTenantIdAndIsDeletedFalseOrderBySessionDateDesc(eq(TEST_TENANT_ID), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(named, missing)));
        when(consultationRecordPersonNameResolver.resolveForRecords(eq(TEST_TENANT_ID), any()))
                .thenReturn(Map.of(namedClientId, "김내담", namedConsultantId, "이상담"));

        mockMvc.perform(get("/api/v1/admin/consultation-records")
                        .param("size", "20")
                        .sessionAttr(SessionConstants.USER_OBJECT, adminUser)
                        .sessionAttr(SessionConstants.TENANT_ID, TEST_TENANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].clientName").value("김내담"))
                .andExpect(jsonPath("$.data[0].consultantName").value("이상담"))
                .andExpect(jsonPath("$.data[0].clientId").value(namedClientId))
                .andExpect(jsonPath("$.data[1].clientName").value(nullValue()))
                .andExpect(jsonPath("$.data[1].consultantName").value("이상담"))
                .andExpect(jsonPath("$.data[0].summaryPreview").value("요약 첫 줄"))
                .andExpect(jsonPath("$.data[0].mainIssues").doesNotExist());

        verify(consultationRecordPersonNameResolver, times(1))
                .resolveForRecords(eq(TEST_TENANT_ID), any());
    }

    private static ConsultationRecord record(Long id, Long clientId, Long consultantId, String mainIssues) {
        ConsultationRecord record = new ConsultationRecord();
        record.setId(id);
        record.setClientId(clientId);
        record.setConsultantId(consultantId);
        record.setSessionDate(LocalDate.of(2026, 10, 1));
        record.setSessionNumber(1);
        record.setIsSessionCompleted(Boolean.TRUE);
        record.setMainIssues(mainIssues);
        return record;
    }
}
