package com.coresolution.consultation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.Schedule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link ScheduleRepository#countByStatus(String, ScheduleStatus)} enum 바인딩 회귀.
 *
 * <p>날짜 없는 admin/statistics 경로가 String status 로 바인딩되면 JPQL 타입 불일치로 500 이 난다.
 * ScheduleStatus enum 으로 바인딩·테넌트 격리가 되는지 실제 쿼리로 검증한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
@SpringBootTest(classes = com.coresolution.consultation.ConsultationManagementApplication.class)
@Transactional
@ActiveProfiles("test")
@DisplayName("ScheduleRepository.countByStatus enum 바인딩")
class ScheduleRepositoryCountByStatusTest {

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Test
    @DisplayName("countByStatus(tenantId, ScheduleStatus.BOOKED) — enum 바인딩으로 카운트한다")
    void countByStatus_booked_bindsEnumAndCounts() {
        String tenantId = UUID.randomUUID().toString();
        LocalDate date = LocalDate.of(2026, 12, 10);

        saveSchedule(tenantId, date, LocalTime.of(10, 0), ScheduleStatus.BOOKED);
        saveSchedule(tenantId, date, LocalTime.of(11, 0), ScheduleStatus.BOOKED);
        saveSchedule(tenantId, date, LocalTime.of(12, 0), ScheduleStatus.COMPLETED);
        saveSchedule(tenantId, date, LocalTime.of(13, 0), ScheduleStatus.CANCELLED);

        long booked = scheduleRepository.countByStatus(tenantId, ScheduleStatus.BOOKED);
        long completed = scheduleRepository.countByStatus(tenantId, ScheduleStatus.COMPLETED);
        long cancelled = scheduleRepository.countByStatus(tenantId, ScheduleStatus.CANCELLED);
        long inProgress = scheduleRepository.countByStatus(tenantId, ScheduleStatus.IN_PROGRESS);

        assertThat(booked).isEqualTo(2L);
        assertThat(completed).isEqualTo(1L);
        assertThat(cancelled).isEqualTo(1L);
        assertThat(inProgress).isZero();
    }

    @Test
    @DisplayName("다른 tenantId 의 스케줄은 countByStatus 에 포함되지 않는다")
    void countByStatus_isolatesByTenant() {
        String tenantId = UUID.randomUUID().toString();
        String otherTenantId = UUID.randomUUID().toString();
        LocalDate date = LocalDate.of(2026, 12, 10);

        saveSchedule(tenantId, date, LocalTime.of(10, 0), ScheduleStatus.BOOKED);
        saveSchedule(otherTenantId, date, LocalTime.of(10, 0), ScheduleStatus.BOOKED);
        saveSchedule(otherTenantId, date, LocalTime.of(11, 0), ScheduleStatus.BOOKED);

        long booked = scheduleRepository.countByStatus(tenantId, ScheduleStatus.BOOKED);

        assertThat(booked).isEqualTo(1L);
    }

    @Test
    @DisplayName("isDeleted=true 스케줄은 countByStatus 에서 제외된다")
    void countByStatus_excludesDeleted() {
        String tenantId = UUID.randomUUID().toString();
        LocalDate date = LocalDate.of(2026, 12, 10);

        saveSchedule(tenantId, date, LocalTime.of(10, 0), ScheduleStatus.BOOKED);
        Schedule deleted = saveSchedule(tenantId, date, LocalTime.of(11, 0), ScheduleStatus.BOOKED);
        deleted.setIsDeleted(true);
        scheduleRepository.save(deleted);

        long booked = scheduleRepository.countByStatus(tenantId, ScheduleStatus.BOOKED);

        assertThat(booked).isEqualTo(1L);
    }

    private Schedule saveSchedule(
            String tenantId,
            LocalDate date,
            LocalTime startTime,
            ScheduleStatus status) {
        Schedule schedule = new Schedule();
        schedule.setTenantId(tenantId);
        schedule.setClientId(randomId());
        schedule.setConsultantId(randomId());
        schedule.setDate(date);
        schedule.setStartTime(startTime);
        schedule.setEndTime(startTime.plusHours(1));
        schedule.setStatus(status);
        schedule.setIsDeleted(false);
        return scheduleRepository.save(schedule);
    }

    private Long randomId() {
        return Math.abs(ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE));
    }
}
