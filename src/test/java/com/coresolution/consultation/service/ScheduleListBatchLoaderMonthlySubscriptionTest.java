package com.coresolution.consultation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.ScheduleMappingContextResolver.ScheduleMappingResponseContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 일정 목록의 잔여 회기 — 월 정액은 일정이 속한 매핑, 회기권은 기존처럼 현재 매핑.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ScheduleListBatchLoader 월 정액 잔여")
class ScheduleListBatchLoaderMonthlySubscriptionTest {

    private static final String TENANT_ID = "tenant-list-monthly";
    private static final Long CONSULTANT_ID = 3L;
    private static final Long CLIENT_ID = 14L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2027, 2, 20, 10, 0);

    @Mock private UserRepository userRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private ScheduleRepository scheduleRepository;
    @Mock private ClientRepository clientRepository;
    @InjectMocks private ScheduleListBatchLoader loader;

    @Test
    @DisplayName("같은 내담자의 월 정액 두 기간과 회기권 일정이 각자 맞는 잔여를 보여 준다")
    void eachScheduleShowsItsOwnRemaining() {
        ConsultantClientMapping march = mapping(71L, 1);
        monthly(march, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31));
        ConsultantClientMapping april = mapping(72L, 4);
        monthly(april, LocalDate.of(2027, 4, 1), LocalDate.of(2027, 4, 30));
        ConsultantClientMapping oldPass = mapping(60L, 0);
        ConsultantClientMapping pass = mapping(61L, 7);
        when(mappingRepository.findActiveOrExhaustedByTenantId(TENANT_ID)).thenReturn(List.of(march, pass, april));
        when(mappingRepository.findByTenantIdAndIdInAndIsDeletedFalse(eq(TENANT_ID), any()))
                .thenReturn(List.of(march, april, oldPass));
        when(clientRepository.findByTenantIdAndIdInAndIsDeletedFalse(eq(TENANT_ID), anyCollection()))
                .thenReturn(List.of());
        Map<String, ConsultantClientMapping> lookup =
                ScheduleMappingContextResolver.buildActiveOrExhaustedMappingLookup(TENANT_ID, mappingRepository);

        Map<Long, ScheduleMappingResponseContext> contexts = loader.buildMappingContextByScheduleId(TENANT_ID,
                List.of(schedule(1L, 71L, LocalDate.of(2027, 3, 8)),
                        schedule(2L, 72L, LocalDate.of(2027, 4, 5)),
                        schedule(3L, 60L, LocalDate.of(2027, 3, 9))), lookup);

        assertThat(contexts.get(1L).getRemainingSessions()).isEqualTo(1);
        assertThat(contexts.get(2L).getRemainingSessions()).isEqualTo(4);
        assertThat(contexts.get(3L).getRemainingSessions()).isEqualTo(7);
    }

    private static Schedule schedule(Long id, Long mappingId, LocalDate date) {
        Schedule schedule = new Schedule();
        schedule.setId(id);
        schedule.setTenantId(TENANT_ID);
        schedule.setConsultantId(CONSULTANT_ID);
        schedule.setClientId(CLIENT_ID);
        schedule.setMappingId(mappingId);
        schedule.setCreatedAt(CREATED_AT);
        schedule.setDate(date);
        return schedule;
    }

    private static void monthly(ConsultantClientMapping mapping, LocalDate start, LocalDate end) {
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        mapping.setUsagePeriodStart(start);
        mapping.setUsagePeriodEnd(end);
    }

    private static ConsultantClientMapping mapping(Long id, int remaining) {
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        User client = new User();
        client.setId(CLIENT_ID);
        ConsultantClientMapping mapping = new ConsultantClientMapping();
        mapping.setId(id);
        mapping.setTenantId(TENANT_ID);
        mapping.setConsultant(consultant);
        mapping.setClient(client);
        mapping.setStatus(MappingStatus.ACTIVE);
        mapping.setTotalSessions(10);
        mapping.setRemainingSessions(remaining);
        mapping.setCreatedAt(CREATED_AT);
        return mapping;
    }
}
