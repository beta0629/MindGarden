package com.coresolution.consultation.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.coresolution.consultation.constant.ConsultationPackageCodeConstants;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.MonthlySubscriptionDeferredStartService;
import com.coresolution.consultation.service.MonthlySubscriptionPreviewService;
import com.coresolution.consultation.service.MonthlySubscriptionRefundPreviewService;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 월 정액 미리보기 API — 서버 계산 결과와 테넌트 범위.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AdminMonthlySubscriptionController 미리보기")
class AdminMonthlySubscriptionControllerMvcTest {

    private static final String URL = "/api/v1/admin/mappings/monthly-subscription/preview";
    private static final String TENANT = "tenant-preview";
    private static final String MONTHLY_CODE = "PACKAGE_010";
    private static final String PASS_CODE = "PACKAGE_001";

    @Mock
    private CommonCodeRepository commonCodeRepository;
    @Mock
    private ConsultantClientMappingRepository mappingRepository;
    @Mock
    private MonthlySubscriptionRefundPreviewService refundPreviewService;
    @Mock
    private ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT);
        givenPackage(MONTHLY_CODE, "{\"sessions\":0,\"price\":320000,\"usageType\":\"MONTHLY_SUBSCRIPTION\"}");
        givenPackage(PASS_CODE, "{\"sessions\":10,\"price\":700000}");
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminMonthlySubscriptionController(
                        new MonthlySubscriptionPreviewService(commonCodeRepository, mappingRepository),
                        refundPreviewService, resourceOwnerAccessGuard))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(
                        Jackson2ObjectMapperBuilder.json()
                                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build()))
                .build();
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @ParameterizedTest
    @CsvSource({
            // 시작일, 요일(빈 값=시작일 요일), 종료일, 적용 요일, 회기 수
            "2027-03-01, 1, 2027-03-31, 1, 5",
            "2027-03-01, 4, 2027-03-31, 4, 4",
            "2027-03-01,  , 2027-03-31, 1, 5",
            "2027-01-31, 7, 2027-02-27, 7, 4"
    })
    @DisplayName("종료일과 회기 수는 배정 생성과 같은 서버 산식으로 계산한다")
    void previewReturnsServerPlan(
            String start, Integer weekday, String end, int appliedWeekday, int sessions) throws Exception {
        preview(MONTHLY_CODE, start, weekday)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.usagePeriodStart").value(start))
                .andExpect(jsonPath("$.data.usagePeriodEnd").value(end))
                .andExpect(jsonPath("$.data.consultationWeekday").value(appliedWeekday))
                .andExpect(jsonPath("$.data.totalSessions").value(sessions));
    }

    @Test
    @DisplayName("상담사·내담자를 보내면 이어지는 직전 기간의 기준일과 요일을 쓴다")
    void continuingPeriodUsesPreviousAnchor() throws Exception {
        ConsultantClientMapping previous = new ConsultantClientMapping();
        previous.setUsagePeriodStart(LocalDate.of(2027, 1, 31));
        previous.setUsagePeriodEnd(LocalDate.of(2027, 2, 27));
        previous.setUsagePeriodAnchorDay(31);
        previous.setConsultationWeekday(3);
        when(mappingRepository.findByUsagePeriodEnd(TENANT, 11L, 22L,
                ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, LocalDate.of(2027, 2, 27)))
                .thenReturn(List.of(previous));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(
                        "{\"packageCode\":\"" + MONTHLY_CODE + "\",\"usagePeriodStart\":\"2027-02-28\","
                                + "\"consultantId\":11,\"clientId\":22}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.usagePeriodEnd").value("2027-03-30"))
                .andExpect(jsonPath("$.data.consultationWeekday").value(3));
    }

    @Test
    @DisplayName("회기권이 남은 내담자는 시작일 없이 대기 미리보기를 받고, 없으면 시작일을 요구한다")
    void deferredPreviewWithoutStart() throws Exception {
        MonthlySubscriptionPreviewService service =
                new MonthlySubscriptionPreviewService(commonCodeRepository, mappingRepository);
        ReflectionTestUtils.setField(service, "deferredStartService",
                new MonthlySubscriptionDeferredStartService(mappingRepository, null));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AdminMonthlySubscriptionController(
                service, refundPreviewService, resourceOwnerAccessGuard))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        ConsultantClientMapping pass = new ConsultantClientMapping();
        pass.setStatus(ConsultantClientMapping.MappingStatus.ACTIVE);
        pass.setRemainingSessions(2);
        when(mappingRepository.findAllByTenantIdAndClientIdWithDetails(TENANT, 22L)).thenReturn(List.of(pass));
        String body = "{\"packageCode\":\"" + MONTHLY_CODE + "\",\"consultantId\":11,\"clientId\":%d}";

        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(String.format(body, 22)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deferredStart").value(true))
                .andExpect(jsonPath("$.data.remainingSessionPassSessions").value(2));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(String.format(body, 23)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(MonthlySubscriptionMessages.MSG_PERIOD_START_REQUIRED));
        preview(MONTHLY_CODE, "2027-03-01", 1).andExpect(jsonPath("$.data.deferredStart").doesNotExist());
    }

    @Test
    @DisplayName("회기권 패키지는 400")
    void sessionPass_400() throws Exception {
        preview(PASS_CODE, "2027-03-01", 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(MonthlySubscriptionMessages.MSG_PREVIEW_PACKAGE_REQUIRED));
    }

    @Test
    @DisplayName("다른 테넌트의 패키지 코드는 찾지 못해 400")
    void otherTenantPackage_400() throws Exception {
        TenantContextHolder.setTenantId("tenant-other");
        preview(MONTHLY_CODE, "2027-03-01", 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(MonthlySubscriptionMessages.MSG_PACKAGE_NOT_FOUND));
    }

    @Test
    @DisplayName("요일 범위를 벗어나거나 시작일이 없으면 조회 전에 400")
    void invalidInput_400() throws Exception {
        preview(MONTHLY_CODE, "2027-03-01", 8).andExpect(status().isBadRequest());
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content("{\"packageCode\":\"" + MONTHLY_CODE + "\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(commonCodeRepository);
    }

    private ResultActions preview(String code, String start, Integer weekday) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(String.format(
                "{\"packageCode\":\"%s\",\"usagePeriodStart\":\"%s\",\"consultationWeekday\":%s}",
                code, start, weekday)));
    }

    private void givenPackage(String code, String extraData) {
        CommonCode row = new CommonCode();
        row.setCodeValue(code);
        row.setExtraData(extraData);
        row.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                eq(TENANT), eq(ConsultationPackageCodeConstants.CODE_GROUP), eq(code)))
                .thenReturn(Optional.of(row));
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                eq("tenant-other"), any(), any())).thenReturn(Optional.empty());
    }
}
