package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultationRecord;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.ValidationException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.repository.ConsultationRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.ConsultationLogExistenceSsot;
import com.coresolution.consultation.service.PlSqlConsultationRecordAlertService;
import com.coresolution.consultation.service.SalaryLateSessionAutoSyncService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.context.TenantContextHolder;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 원본유지: 일정 선취소로 sessionSequence 가 해제된 뒤에도 그 일정의 일지는 삭제할 수 있어야 한다.
 * sessionNumber 필수·일지 행(consultationId == schedule.id, sessionNumber) 일치 검증은 유지한다.
 *
 * @author CoreSolution
 * @since 2026-12-17
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConsultationRecordServiceImpl — 취소 일정 일지 삭제")
class ConsultationRecordServiceImplCancelledScheduleDeleteTest {

    private static final String TENANT_ID = "tenant-record-cancel-del-1";
    private static final Long RECORD_ID = 4100L;
    private static final Long SCHEDULE_ID = 893L;

    @Mock private ConsultationRecordRepository consultationRecordRepository;
    @Mock private ConsultationRepository consultationRepository;
    @Mock private PlSqlConsultationRecordAlertService consultationRecordAlertService;
    @Mock private ScheduleRepository scheduleRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private ConsultationLogExistenceSsot consultationLogExistenceSsot;
    @Mock private ScheduleService scheduleService;
    @Mock private SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService;

    @InjectMocks
    private ConsultationRecordServiceImpl service;

    private User admin;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        admin = new User();
        admin.setId(1L);
        admin.setRole(UserRole.ADMIN);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private ConsultationRecord record(int sessionNumber) {
        ConsultationRecord r = new ConsultationRecord();
        r.setId(RECORD_ID);
        r.setTenantId(TENANT_ID);
        r.setConsultationId(SCHEDULE_ID);
        r.setConsultantId(10L);
        r.setClientId(20L);
        r.setSessionNumber(sessionNumber);
        r.setIsDeleted(false);
        return r;
    }

    private Schedule schedule(ScheduleStatus status, Integer sessionSequence) {
        Schedule s = new Schedule();
        s.setId(SCHEDULE_ID);
        s.setTenantId(TENANT_ID);
        s.setConsultantId(10L);
        s.setClientId(20L);
        s.setStatus(status);
        s.setIsDeleted(false);
        s.setSessionSequence(sessionSequence);
        return s;
    }

    private void stub(ConsultationRecord r, Schedule s) {
        when(consultationRecordRepository.findByTenantIdAndId(TENANT_ID, RECORD_ID)).thenReturn(Optional.of(r));
        when(scheduleRepository.findByTenantIdAndId(TENANT_ID, SCHEDULE_ID)).thenReturn(Optional.of(s));
    }

    @Test
    @DisplayName("정상 일정: 요청·일지 sessionNumber 가 sessionSequence 와 불일치 → 400, 미삭제")
    void activeSchedule_mismatch_rejected() {
        ConsultationRecord r = record(2);
        stub(r, schedule(ScheduleStatus.BOOKED, 3));
        try (MockedStatic<SessionUtils> session = mockStatic(SessionUtils.class)) {
            session.when(() -> SessionUtils.getCurrentUser(null)).thenReturn(admin);
            assertThatThrownBy(() -> service.deleteConsultationRecord(RECORD_ID, SCHEDULE_ID, 2))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("sessionSequence");
        }
        assertThat(r.getIsDeleted()).isFalse();
        verify(consultationRecordRepository, never()).save(any());
    }

    @Test
    @DisplayName("sessionNumber 누락 → 400 (기본값 1 금지)")
    void missingSessionNumber_rejected() {
        assertThatThrownBy(() -> service.deleteConsultationRecord(RECORD_ID, SCHEDULE_ID, null))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("sessionNumber");
        verify(consultationRecordRepository, never()).save(any());
    }

    @Test
    @DisplayName("취소 일정(sessionSequence=null) + 일지 sessionNumber 일치 → 삭제 성공")
    void cancelledSchedule_matchingRecord_deleted() {
        ConsultationRecord r = record(4);
        stub(r, schedule(ScheduleStatus.CANCELLED, null));
        try (MockedStatic<SessionUtils> session = mockStatic(SessionUtils.class)) {
            session.when(() -> SessionUtils.getCurrentUser(null)).thenReturn(admin);
            service.deleteConsultationRecord(RECORD_ID, SCHEDULE_ID, 4);
        }
        assertThat(r.getIsDeleted()).isTrue();
        verify(consultationRecordRepository).save(r);
    }

    @Test
    @DisplayName("취소 일정 + 요청 sessionNumber 가 일지와 불일치 → 400, 미삭제")
    void cancelledSchedule_mismatch_rejected() {
        ConsultationRecord r = record(4);
        when(consultationRecordRepository.findByTenantIdAndId(TENANT_ID, RECORD_ID)).thenReturn(Optional.of(r));
        try (MockedStatic<SessionUtils> session = mockStatic(SessionUtils.class)) {
            session.when(() -> SessionUtils.getCurrentUser(null)).thenReturn(admin);
            assertThatThrownBy(() -> service.deleteConsultationRecord(RECORD_ID, SCHEDULE_ID, 3))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("sessionNumber");
        }
        assertThat(r.getIsDeleted()).isFalse();
        verify(consultationRecordRepository, never()).save(any());
    }

    @Test
    @DisplayName("취소 아닌 일정 + sessionSequence=null → 기존처럼 400 (fail-closed 유지)")
    void nonCancelledSchedule_nullSequence_rejected() {
        ConsultationRecord r = record(4);
        stub(r, schedule(ScheduleStatus.BOOKED, null));
        try (MockedStatic<SessionUtils> session = mockStatic(SessionUtils.class)) {
            session.when(() -> SessionUtils.getCurrentUser(null)).thenReturn(admin);
            assertThatThrownBy(() -> service.deleteConsultationRecord(RECORD_ID, SCHEDULE_ID, 4))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("sessionSequence");
        }
        assertThat(r.getIsDeleted()).isFalse();
        verify(consultationRecordRepository, never()).save(any());
    }
}
