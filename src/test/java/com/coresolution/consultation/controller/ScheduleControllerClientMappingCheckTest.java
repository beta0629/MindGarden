package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * POST /schedules/client/mapping/check — 월 정액은 상담일이 드는 기간의 잔여, 회기권은 기존 값.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleController — 매칭 확인")
class ScheduleControllerClientMappingCheckTest {

    private static final String TENANT_ID = "tenant-mapping-check";
    private static final Long CONSULTANT_ID = 11L;
    private static final Long CLIENT_ID = 22L;

    @Mock private AdminService adminService;
    @InjectMocks private ScheduleController controller;

    private LocalDate today;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("월 정액 두 기간이 있으면 상담일(없으면 오늘)이 드는 기간의 잔여를 준다")
    void monthlyUsesPeriodCoveringDate() {
        ConsultantClientMapping current = monthly(1L, 1, today.minusDays(10), today.plusDays(10));
        ConsultantClientMapping next = monthly(2L, 4, today.plusDays(11), today.plusDays(40));
        when(adminService.getMappingsByClient(CLIENT_ID)).thenReturn(List.of(next, current));

        assertThat(check(null)).containsEntry("remainingSessions", 1);
        assertThat(check(today.plusDays(20))).containsEntry("remainingSessions", 4);
        assertThat(check(today.plusDays(99))).containsEntry("hasMapping", true);
    }

    @Test
    @DisplayName("회기권만 있으면 날짜와 관계없이 기존처럼 첫 ACTIVE 매핑의 잔여를 준다")
    void sessionPassIsUnchanged() {
        when(adminService.getMappingsByClient(CLIENT_ID)).thenReturn(List.of(mapping(1L, 0), mapping(2L, 5)));

        assertThat(check(null)).containsEntry("remainingSessions", 0);
        assertThat(check(today.plusDays(20))).containsEntry("remainingSessions", 0);
    }

    private Map<String, Object> check(LocalDate date) {
        Map<String, Object> request = new HashMap<>(Map.of("clientId", CLIENT_ID, "consultantId", CONSULTANT_ID));
        if (date != null) {
            request.put("date", date.toString());
        }
        return controller.checkClientMapping(request).getBody().getData();
    }

    private static ConsultantClientMapping monthly(Long id, int remaining, LocalDate start, LocalDate end) {
        ConsultantClientMapping mapping = mapping(id, remaining);
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(start);
        mapping.setUsagePeriodEnd(end);
        return mapping;
    }

    private static ConsultantClientMapping mapping(Long id, int remaining) {
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTenantId(TENANT_ID);
        mapping.setConsultant(consultant);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setTotalSessions(5);
        mapping.setUsedSessions(5 - remaining);
        mapping.setRemainingSessions(remaining);
        return mapping;
    }
}
