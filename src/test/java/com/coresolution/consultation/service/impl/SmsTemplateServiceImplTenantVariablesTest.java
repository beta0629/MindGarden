package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import com.coresolution.consultation.dto.SmsTemplateAdminItem;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.service.SystemConfigService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * toAdminItem — 테넌트 override extra_data.variables 우선 반영.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SmsTemplateServiceImpl — tenant variables preference")
class SmsTemplateServiceImplTenantVariablesTest {

    private static final String TENANT = "tenant-incheon-counseling-001";
    private static final String KEY = "SESSION_ENDING_SOON";
    private static final String GROUP = "SMS_TEMPLATE";

    @Mock
    private CommonCodeRepository commonCodeRepository;

    @Mock
    private SystemConfigService systemConfigService;

    private SmsTemplateServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SmsTemplateServiceImpl(commonCodeRepository, new ObjectMapper(),
                systemConfigService);
    }

    @Test
    @DisplayName("테넌트 variables 에 consultantSlashDisplay 있으면 DTO 에 반영")
    void listForAdmin_prefersTenantVariables() {
        CommonCode global = CommonCode.builder()
                .codeGroup(GROUP)
                .codeValue(KEY)
                .koreanName("회기 종료 임박")
                .codeLabel("글로벌 {{clientName}}")
                .extraData("{\"variables\":[\"clientName\"],\"category\":\"SCHEDULE\"}")
                .isActive(true)
                .build();
        CommonCode tenant = CommonCode.builder()
                .tenantId(TENANT)
                .codeGroup(GROUP)
                .codeValue(KEY)
                .codeLabel("테넌트 {{consultantSlashDisplay}}님과")
                .extraData("{\"variables\":[\"consultantSlashDisplay\",\"clientName\"]}")
                .isActive(true)
                .isDeleted(false)
                .build();

        when(commonCodeRepository.findCoreCodesByGroup(eq(GROUP))).thenReturn(List.of(global));
        when(commonCodeRepository.findTenantCodesByGroup(eq(TENANT), eq(GROUP)))
                .thenReturn(List.of(tenant));

        List<SmsTemplateAdminItem> items = service.listForAdmin(TENANT);
        assertThat(items).hasSize(1);
        assertThat(items.get(0).getVariables())
                .contains("consultantSlashDisplay")
                .contains("clientName");
        assertThat(items.get(0).isTenantOverride()).isTrue();
    }
}
