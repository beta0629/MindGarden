package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.core.context.TenantContextHolder;
import java.util.Map;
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

/**
 * ADMIN/STAFF admin/statistics — startDate/endDate null 경로의 enum 바인딩 회귀.
 *
 * <p>FE 는 날짜 없이 호출하며 테넌트 전체 합계를 기대한다. countByStatus 에
 * {@code ScheduleStatus.name()}(String) 을 넘기면 JPQL 타입 불일치로 500 이 난다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleServiceImpl.getScheduleStatisticsForAdmin — no-date enum bind")
class ScheduleServiceImplAdminStatisticsNoDateTest {

    private static final String TENANT_ID = "tenant-admin-stats-nodate";

    @Mock
    private ScheduleRepository scheduleRepository;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);

        when(scheduleRepository.countByTenantId(TENANT_ID)).thenReturn(10L);
        when(scheduleRepository.countByStatus(TENANT_ID, ScheduleStatus.BOOKED)).thenReturn(4L);
        when(scheduleRepository.countByStatus(TENANT_ID, ScheduleStatus.COMPLETED)).thenReturn(3L);
        when(scheduleRepository.countByStatus(TENANT_ID, ScheduleStatus.CANCELLED)).thenReturn(2L);
        when(scheduleRepository.countByStatus(TENANT_ID, ScheduleStatus.IN_PROGRESS)).thenReturn(1L);

        when(scheduleRepository.countByDate(eq(TENANT_ID), any())).thenReturn(0L);
        when(scheduleRepository.countByDateAndStatus(eq(TENANT_ID), any(), any())).thenReturn(0L);
        when(scheduleRepository.countDistinctClientsByDateBetween(eq(TENANT_ID), any(), any())).thenReturn(0L);
        when(scheduleRepository.countDistinctConsultantsByDateBetween(eq(TENANT_ID), any(), any())).thenReturn(0L);
        when(scheduleRepository.countByDateBetween(eq(TENANT_ID), any(), any())).thenReturn(0L);
        when(scheduleRepository.countByStatusAndDateBetween(eq(TENANT_ID), any(), any(), any())).thenReturn(0L);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("null/null 날짜 → countByStatus(ScheduleStatus enum) 호출 · 맵 반환 · 예외 없음")
    void getScheduleStatisticsForAdmin_nullDates_callsCountByStatusWithEnums() {
        Map<String, Object> statistics = scheduleService.getScheduleStatisticsForAdmin(null, null);

        assertThat(statistics).isNotNull();
        assertThat(statistics.get("totalSchedules")).isEqualTo(10L);
        assertThat(statistics.get("bookedSchedules")).isEqualTo(4L);
        assertThat(statistics.get("completedSchedules")).isEqualTo(3L);
        assertThat(statistics.get("cancelledSchedules")).isEqualTo(2L);
        assertThat(statistics.get("inProgressSchedules")).isEqualTo(1L);

        verify(scheduleRepository).countByTenantId(TENANT_ID);
        verify(scheduleRepository).countByStatus(TENANT_ID, ScheduleStatus.BOOKED);
        verify(scheduleRepository).countByStatus(TENANT_ID, ScheduleStatus.COMPLETED);
        verify(scheduleRepository).countByStatus(TENANT_ID, ScheduleStatus.CANCELLED);
        verify(scheduleRepository).countByStatus(TENANT_ID, ScheduleStatus.IN_PROGRESS);
    }
}
