package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coresolution.consultation.constant.PackageSessionAllocationConstants;
import com.coresolution.consultation.dto.PackageSessionAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationSaveRequest;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.service.PackageSessionAllocationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * 회기 배분 API: 소수 회기 수 400(자르지 않음), 없는 매핑 404, 기존 검증 400 유지.
 *
 * @author CoreSolution
 * @since 2026-12-17
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminPackageSessionAllocationController MVC")
class AdminPackageSessionAllocationControllerMvcTest {

    private static final String URL = "/api/v1/admin/mappings/{id}/session-allocations";
    private static final long MAPPING_ID = 77L;

    @Mock
    private PackageSessionAllocationService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminPackageSessionAllocationController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("PUT 소수 회기 수(20.5) → 400, 서비스 미호출")
    void put_fractionalSessions_400() throws Exception {
        mockMvc.perform(put(URL, MAPPING_ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allocations\":[{\"consultantId\":3,\"assignedSessions\":20.5},"
                                + "{\"consultantId\":4,\"assignedSessions\":9.5}]}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).saveAllocations(anyLong(), any());
    }

    @Test
    @DisplayName("PUT 문자열 회기 수(\"20\") → 400")
    void put_stringSessions_400() throws Exception {
        mockMvc.perform(put(URL, MAPPING_ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allocations\":[{\"consultantId\":3,\"assignedSessions\":\"20\"}]}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).saveAllocations(anyLong(), any());
    }

    @Test
    @DisplayName("PUT 정수 회기 수 → 200, 값 그대로 전달")
    void put_integerSessions_200() throws Exception {
        when(service.saveAllocations(eq(MAPPING_ID), any())).thenReturn(new PackageSessionAllocationResponse());
        mockMvc.perform(put(URL, MAPPING_ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allocations\":[{\"consultantId\":3,\"assignedSessions\":20},"
                                + "{\"consultantId\":4,\"assignedSessions\":10}]}"))
                .andExpect(status().isOk());
        ArgumentCaptor<PackageSessionAllocationSaveRequest> captor =
                ArgumentCaptor.forClass(PackageSessionAllocationSaveRequest.class);
        verify(service).saveAllocations(eq(MAPPING_ID), captor.capture());
        assertThat(captor.getValue().getAllocations()).extracting("assignedSessions").containsExactly(20, 10);
    }

    @Test
    @DisplayName("GET/PUT 없는 매핑 → 404")
    void missingMapping_404() throws Exception {
        when(service.getAllocations(MAPPING_ID))
                .thenThrow(new EntityNotFoundException(PackageSessionAllocationConstants.MSG_MAPPING_NOT_FOUND));
        when(service.saveAllocations(eq(MAPPING_ID), any()))
                .thenThrow(new EntityNotFoundException(PackageSessionAllocationConstants.MSG_MAPPING_NOT_FOUND));
        mockMvc.perform(get(URL, MAPPING_ID)).andExpect(status().isNotFound());
        mockMvc.perform(put(URL, MAPPING_ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allocations\":[{\"consultantId\":3,\"assignedSessions\":30}]}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("합계 불일치 등 기존 검증 → 400 유지")
    void validation_stays_400() throws Exception {
        when(service.saveAllocations(eq(MAPPING_ID), any()))
                .thenThrow(new IllegalArgumentException(PackageSessionAllocationConstants.MSG_DUPLICATE_CONSULTANT));
        mockMvc.perform(put(URL, MAPPING_ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"allocations\":[{\"consultantId\":3,\"assignedSessions\":15},"
                                + "{\"consultantId\":3,\"assignedSessions\":15}]}"))
                .andExpect(status().isBadRequest());
    }
}
