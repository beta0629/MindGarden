package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import com.coresolution.consultation.entity.ConsultationRecord;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.ConsultationRecordPersonNameResolver;
import com.coresolution.consultation.service.ConsultationRecordService;
import com.coresolution.consultation.service.support.ConsultationRecordAccessGuard;
import com.coresolution.consultation.util.PermissionCheckUtils;
import com.coresolution.consultation.utils.SessionUtils;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;

/**
 * F2 P3 — isSessionCompleted 가 null 이어도 NPE 없이 응답하고, 예외 시 Java 예외 원문이 응답에 실리지 않는다.
 */
@DisplayName("ConsultantRecordsController — isSessionCompleted null 안전·예외 문구 비노출")
class ConsultantRecordsControllerSessionCompletedNullTest {

    private static final Long CONSULTANT_ID = 41L;
    private static final Long RECORD_ID = 7L;
    private static final String TENANT_ID = "tenant-null-completed";
    private static final String NPE_TEXT =
        "Cannot invoke \"java.lang.Boolean.booleanValue()\" because the return value of "
            + "\"com.coresolution.consultation.entity.ConsultationRecord.getIsSessionCompleted()\" is null";

    private ConsultationRecordService recordService;
    private ConsultationRecordAccessGuard accessGuard;
    private ConsultationRecordPersonNameResolver nameResolver;
    private ConsultantRecordsController controller;
    private HttpSession session;
    private User caller;

    @BeforeEach
    void setUp() {
        recordService = mock(ConsultationRecordService.class);
        accessGuard = mock(ConsultationRecordAccessGuard.class);
        nameResolver = mock(ConsultationRecordPersonNameResolver.class);
        session = mock(HttpSession.class);
        controller = new ConsultantRecordsController(
            recordService, accessGuard, null, null, null, nameResolver, null, null);
        caller = new User();
        caller.setId(CONSULTANT_ID);
        caller.setTenantId(TENANT_ID);
    }

    private static ConsultationRecord record(Boolean completed) {
        ConsultationRecord record = new ConsultationRecord();
        record.setId(RECORD_ID);
        record.setClientId(500L);
        record.setConsultantId(CONSULTANT_ID);
        record.setSessionDate(LocalDate.of(2026, 12, 1));
        record.setSessionNumber(2);
        record.setIsSessionCompleted(completed);
        return record;
    }

    private ResponseEntity<Map<String, Object>> list(ConsultationRecord record) {
        when(recordService.getConsultationRecordsForLogView(any(), any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(new PageImpl<>(List.of(record)));
        try (MockedStatic<SessionUtils> su = mockStatic(SessionUtils.class)) {
            su.when(() -> SessionUtils.getCurrentUser(session)).thenReturn(caller);
            su.when(() -> SessionUtils.isAdmin(session)).thenReturn(false);
            return controller.getConsultationRecords(
                CONSULTANT_ID, 0, 20, null, null, null, null, null, null, session);
        }
    }

    private ResponseEntity<Map<String, Object>> detail(ConsultationRecord record) {
        when(accessGuard.requireReadAccess(session, RECORD_ID)).thenReturn(record);
        try (MockedStatic<SessionUtils> su = mockStatic(SessionUtils.class);
             MockedStatic<PermissionCheckUtils> pc = mockStatic(PermissionCheckUtils.class)) {
            su.when(() -> SessionUtils.getCurrentUser(session)).thenReturn(caller);
            pc.when(() -> PermissionCheckUtils.checkPermission(any(), any(), any())).thenReturn(null);
            return controller.getConsultationRecord(CONSULTANT_ID, RECORD_ID, session);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstRow(ResponseEntity<Map<String, Object>> response) {
        return ((List<Map<String, Object>>) response.getBody().get("data")).get(0);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(ResponseEntity<Map<String, Object>> response) {
        return (Map<String, Object>) response.getBody().get("data");
    }

    @Test
    @DisplayName("목록 — isSessionCompleted null 이면 200, status PENDING")
    void list_nullCompleted_pending() {
        var response = list(record(null));
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(firstRow(response)).containsEntry("status", "PENDING").containsEntry("isSessionCompleted", null);
    }

    @Test
    @DisplayName("목록 — true 는 COMPLETED, false 는 PENDING (기존 동작 유지)")
    void list_booleanCompleted_unchanged() {
        assertThat(firstRow(list(record(Boolean.TRUE)))).containsEntry("status", "COMPLETED");
        assertThat(firstRow(list(record(Boolean.FALSE)))).containsEntry("status", "PENDING");
    }

    @Test
    @DisplayName("상세 — isSessionCompleted null 이면 200, status PENDING")
    void detail_nullCompleted_pending() {
        var response = detail(record(null));
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(data(response)).containsEntry("status", "PENDING").containsEntry("isSessionCompleted", null);
    }

    @Test
    @DisplayName("상세 — true 는 COMPLETED, false 는 PENDING (기존 동작 유지)")
    void detail_booleanCompleted_unchanged() {
        assertThat(data(detail(record(Boolean.TRUE)))).containsEntry("status", "COMPLETED");
        assertThat(data(detail(record(Boolean.FALSE)))).containsEntry("status", "PENDING");
    }

    @Test
    @DisplayName("목록 예외 — NPE 원문이 응답에 없고 한국어 문구만 있다")
    void list_exception_hidesJavaMessage() {
        when(recordService.getConsultationRecordsForLogView(any(), any(), any(), any(), any(), any(), any(), any()))
            .thenThrow(new NullPointerException(NPE_TEXT));
        ResponseEntity<Map<String, Object>> response;
        try (MockedStatic<SessionUtils> su = mockStatic(SessionUtils.class)) {
            su.when(() -> SessionUtils.getCurrentUser(session)).thenReturn(caller);
            su.when(() -> SessionUtils.isAdmin(session)).thenReturn(false);
            response = controller.getConsultationRecords(
                CONSULTANT_ID, 0, 20, null, null, null, null, null, null, session);
        }
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertSafe(response, "상담 기록 조회에 실패했습니다.");
    }

    @Test
    @DisplayName("상세 예외 — NPE 원문이 응답에 없고 한국어 문구만 있다")
    void detail_exception_hidesJavaMessage() {
        when(accessGuard.requireReadAccess(session, RECORD_ID)).thenThrow(new NullPointerException(NPE_TEXT));
        ResponseEntity<Map<String, Object>> response;
        try (MockedStatic<SessionUtils> su = mockStatic(SessionUtils.class);
             MockedStatic<PermissionCheckUtils> pc = mockStatic(PermissionCheckUtils.class)) {
            su.when(() -> SessionUtils.getCurrentUser(session)).thenReturn(caller);
            pc.when(() -> PermissionCheckUtils.checkPermission(any(), any(), any())).thenReturn(null);
            response = controller.getConsultationRecord(CONSULTANT_ID, RECORD_ID, session);
        }
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertSafe(response, "상담기록 조회에 실패했습니다.");
    }

    @Test
    @DisplayName("삭제 예외 — Java 예외 원문이 응답에 없다")
    void delete_exception_hidesJavaMessage() {
        org.mockito.Mockito.doThrow(new RuntimeException("java.sql.SQLException: Duplicate entry 'x'"))
            .when(recordService).deleteConsultationRecord(anyLong(), anyLong(), any());
        var response = controller.deleteConsultationRecord(CONSULTANT_ID, RECORD_ID, 900L, 2, session);
        assertSafe(response, "상담기록 삭제에 실패했습니다.");
        assertThat(String.valueOf(response.getBody().get("message"))).doesNotContain("SQLException");
    }

    private static void assertSafe(ResponseEntity<Map<String, Object>> response, String expected) {
        String message = String.valueOf(response.getBody().get("message"));
        assertThat(message).isEqualTo(expected);
        assertThat(message).doesNotContain("Cannot invoke").doesNotContain("java.lang").doesNotContain("booleanValue");
        assertThat(response.getBody()).containsEntry("success", false);
    }
}
