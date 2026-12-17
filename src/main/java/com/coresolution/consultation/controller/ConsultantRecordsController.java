package com.coresolution.consultation.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.ClientStatsService;
import com.coresolution.consultation.service.ConsultationRecordPersonNameResolver;
import com.coresolution.consultation.service.ConsultationRecordService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.service.support.ConsultationRecordAccessGuard;
import com.coresolution.consultation.util.ClientMessageSanitizer;
import com.coresolution.consultation.util.ConsultationLogListFilters;
import com.coresolution.consultation.util.PermissionCheckUtils;
import com.coresolution.consultation.utils.SessionUtils;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 상담사 상담 기록 관리 컨트롤러
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/consultant-records") // 표준화 2025-12-05: 레거시 경로 제거
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ConsultantRecordsController {

    private final ConsultationRecordService consultationRecordService;
    private final ConsultationRecordAccessGuard consultationRecordAccessGuard;
    private final DynamicPermissionService dynamicPermissionService;
    private final ScheduleService scheduleService;
    private final ClientStatsService clientStatsService;
    private final ConsultationRecordPersonNameResolver consultationRecordPersonNameResolver;
    private final ClientPathAccessGuard clientPathAccessGuard;
    private final ConsultantClientMappingRepository consultantClientMappingRepository;

    /**
     * 상담사 본인에게 배정된 내담자 목록 (id·이름만).
     *
     * <p>상담일지 관리 화면의 내담자 필터·이름 매핑용이다. 기존에는 이 화면이
     * {@code GET /api/v1/admin/clients/with-stats} (관리자 전용) 를 호출해 상담사 로그인에서
     * 403 이 났다. 여기서는 {@link ClientPathAccessGuard#requireConsultantAccess} 로
     * <strong>본인 consultantId 만</strong> 허용하고(관리자는 통과), 활성 매칭에 있는 내담자만
     * 돌려준다 — 다른 상담사의 내담자나 테넌트 전체 목록은 노출되지 않는다.</p>
     *
     * @param consultantId 조회 대상 상담사 ID (본인 또는 관리자만)
     * @param session HTTP 세션
     * @return {@code { success, data: [{ id, name }] }}
     */
    @GetMapping("/{consultantId}/clients")
    public ResponseEntity<Map<String, Object>> getAssignedClients(
            @PathVariable Long consultantId,
            HttpSession session) {

        User caller = clientPathAccessGuard.requireConsultantAccess(session, consultantId);
        String tenantId = clientPathAccessGuard.requireCallerTenantId(caller);
        com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);

        List<ConsultantClientMapping> mappings = consultantClientMappingRepository
                .findByConsultantIdAndStatusNot(tenantId, consultantId,
                        ConsultantClientMapping.MappingStatus.TERMINATED);

        Map<Long, String> clientNameById = new java.util.LinkedHashMap<>();
        for (ConsultantClientMapping mapping : mappings) {
            User client = mapping.getClient();
            if (client == null || client.getId() == null) {
                continue;
            }
            clientNameById.putIfAbsent(client.getId(), client.getName());
        }

        List<Map<String, Object>> clients = new ArrayList<>();
        for (Map.Entry<Long, String> entry : clientNameById.entrySet()) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", entry.getKey());
            item.put("name", entry.getValue());
            clients.add(item);
        }

        log.info("상담사 담당 내담자 목록 조회: consultantId={}, 건수={}", consultantId, clients.size());

        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", clients);
        return ResponseEntity.ok(response);
    }

    
    /**
     * 상담사별 상담 기록 목록 조회
     * - 관리자: 모든 상담사의 기록 조회 가능
     * - 상담사: 본인(consultantId = 로그인 사용자 ID) 기록만 조회 가능
     * GET /api/v1/admin/consultant-records/{consultantId}/consultation-records
     * <p>page/size/clientId/startDate/endDate 생략 시 page=0, size=20, clientId=null, 기간 미적용.
     * 관리자 상담일지 조회와 동일하게 기간·내담자 필터를 서버에서 적용한다.
     */
    @GetMapping("/{consultantId}/consultation-records")
    public ResponseEntity<Map<String, Object>> getConsultationRecords(
            @PathVariable Long consultantId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) Long clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Boolean sessionCompleted,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String matchedClientIds,
            HttpSession session) {
        
        log.info("상담사 상담 기록 조회: consultantId={}, page={}, size={}, clientId={}, period={}~{}",
                consultantId, page, size, clientId, startDate, endDate);
        
        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("success", false, "message", "로그인이 필요합니다."));
        }
        if (!SessionUtils.isAdmin(session) && !consultantId.equals(currentUser.getId())) {
            return ResponseEntity.status(403)
                    .body(Map.of("success", false, "message",
                            nonOwnerReadDenial(currentUser, "본인의 상담일지만 조회할 수 있습니다.")));
        }
        String tenantId = currentUser.getTenantId();
        if (tenantId == null || tenantId.trim().isEmpty()) {
            return ResponseEntity.status(403)
                    .body(Map.of("success", false, "message", "테넌트 정보가 없습니다."));
        }
        final String scopedTenantId = tenantId.trim();
        
        try {
            int pageIndex = page != null && page >= 0 ? page : 0;
            int pageSize = size != null && size > 0 ? Math.min(size, 100) : 20;
            Pageable pageable = PageRequest.of(pageIndex, pageSize);
            var consultationRecords = consultationRecordService.getConsultationRecordsForLogView(
                    consultantId, clientId, startDate, endDate, sessionCompleted, keyword, matchedClientIds,
                    pageable);

            Map<Long, String> resolvedNames = consultationRecordPersonNameResolver
                    .resolveForRecords(scopedTenantId, consultationRecords.getContent());
            Map<Long, String> displayNames = resolvedNames != null ? resolvedNames : Map.of();

            // 상담일지를 상담 기록 형태로 변환 (모든 상담일지 포함)
            List<Map<String, Object>> records = consultationRecords.getContent().stream()
                    .map(record -> {
                        Map<String, Object> recordMap = new HashMap<>();
                        recordMap.put("id", record.getId());
                        recordMap.put("title", "상담일지 #" + record.getSessionNumber());
                        recordMap.put("clientName",
                                ConsultationRecordPersonNameResolver.nameOrNull(displayNames, record.getClientId()));
                        recordMap.put("consultantName",
                                ConsultationRecordPersonNameResolver.nameOrNull(displayNames,
                                        record.getConsultantId()));
                        String sessionDateStr = record.getSessionDate().toString();
                        recordMap.put("sessionDate", sessionDateStr);
                        recordMap.put("consultationDate", sessionDateStr);
                        recordMap.put("consultationId", record.getConsultationId());
                        recordMap.put("clientId", record.getClientId());
                        recordMap.put("consultantId", record.getConsultantId());
                        
                        // 상담 시간 설정 (완료 시간이 있으면 사용, 없으면 기본 상담 시간 사용)
                        int sessionDuration = record.getSessionDurationMinutes() != null ? record.getSessionDurationMinutes() : 60; // 기본 60분
                        String startTimeStr = record.getSessionDate().atStartOfDay().plusHours(9).toString(); // 오전 9시 시작
                        String endTimeStr = record.getSessionDate().atStartOfDay().plusHours(9).plusMinutes(sessionDuration).toString();
                        
                        // 완료 시간이 있으면 실제 완료 시간 사용
                        if (record.getCompletionTime() != null) {
                            endTimeStr = record.getCompletionTime().toString();
                        }
                        
                        recordMap.put("startTime", startTimeStr);
                        recordMap.put("endTime", endTimeStr);
                        recordMap.put("status", Boolean.TRUE.equals(record.getIsSessionCompleted()) ? "COMPLETED" : "PENDING");
                        // 목록 요약은 주요 이슈 첫 줄만. 관찰·의료·위험 본문은 단건 조회에서만.
                        recordMap.put("summaryPreview",
                                ConsultationLogListFilters.preview(record.getMainIssues()));
                        recordMap.put("consultationType", "INDIVIDUAL"); // 기본값
                        recordMap.put("isSessionCompleted", record.getIsSessionCompleted());
                        recordMap.put("sessionNumber", record.getSessionNumber());
                        recordMap.put("sessionDuration", record.getSessionDurationMinutes());
                        return recordMap;
                    })
                    .toList();
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", records);
            response.put("totalCount", consultationRecords.getTotalElements());
            response.put("totalElements", consultationRecords.getTotalElements());
            response.put("totalPages", consultationRecords.getTotalPages());
            response.put("currentPage", consultationRecords.getNumber());
            response.put("size", consultationRecords.getSize());
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("상담 기록 조회 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "상담 기록 조회에 실패했습니다.");
            
            return ResponseEntity.badRequest().body(response);
        }
    }
    
    /**
     * 상담기록 삭제 (소프트 삭제).
     * DELETE /api/v1/admin/consultant-records/{consultantId}/consultation-records/{recordId}
     * ?consultationId=&amp;sessionNumber=
     *
     * <p>회기수({@code sessionNumber})와 대상 일정({@code consultationId})은 쿼리 파라미터 필수.</p>
     *
     * <p>존재 여부를 보기 전에 공용 가드 {@link ConsultationRecordAccessGuard#requireDeleteAccess} 로 판정한다.
     * 권한이 없으면 일지가 없어도 있어도 같은 403 이다.</p>
     *
     * @param consultantId 상담사 ID
     * @param recordId 삭제 대상 상담일지 ID
     * @param consultationId 의도한 Schedule.id
     * @param sessionNumber 의도한 회기수
     * @param session HTTP 세션
     * @return 삭제 결과
     */
    @DeleteMapping("/{consultantId}/consultation-records/{recordId}")
    public ResponseEntity<Map<String, Object>> deleteConsultationRecord(
            @PathVariable Long consultantId,
            @PathVariable Long recordId,
            @RequestParam Long consultationId,
            @RequestParam Integer sessionNumber,
            HttpSession session) {
        
        log.info("상담기록 삭제 요청: consultantId={}, recordId={}, consultationId={}, sessionNumber={}",
                consultantId, recordId, consultationId, sessionNumber);
        consultationRecordAccessGuard.requireDeleteAccess(session, recordId);
        
        try {
            consultationRecordService.deleteConsultationRecord(recordId, consultationId, sessionNumber);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("message", "상담기록이 삭제되었습니다.");
            
            return ResponseEntity.ok(response);
        } catch (com.coresolution.consultation.exception.ValidationException
                | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("상담기록 삭제 실패: consultantId={}, recordId={}, error={}", consultantId, recordId, e.getMessage(), e);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "상담기록 삭제에 실패했습니다.");
            
            return ResponseEntity.badRequest().body(response);
        }
    }

    /**
     * 상담사 본인(또는 관리자)이 매칭된 내담자의 통계·연락처 등을 조회.
     * 상담일지 모달은 ADMIN이 아닐 때 이 경로를 사용한다 (admin with-stats는 CONSULTANT에게 403).
     * GET /api/v1/admin/consultant-records/{consultantId}/clients/{clientId}/with-stats
     */
    @GetMapping("/{consultantId}/clients/{clientId}/with-stats")
    public ResponseEntity<Map<String, Object>> getClientWithStatsForConsultant(
            @PathVariable Long consultantId,
            @PathVariable Long clientId,
            HttpSession session) {

        log.info("상담사용 내담자 with-stats: consultantId={}, clientId={}", consultantId, clientId);

        User currentUser = SessionUtils.getCurrentUser(session);
        if (currentUser == null) {
            return ResponseEntity.status(401)
                    .body(Map.of("success", false, "message", "로그인이 필요합니다."));
        }
        if (!SessionUtils.isAdmin(session) && !consultantId.equals(currentUser.getId())) {
            return ResponseEntity.status(403)
                    .body(Map.of("success", false, "message",
                            nonOwnerReadDenial(currentUser, "본인 담당 내담자만 조회할 수 있습니다.")));
        }
        String tenantId = currentUser.getTenantId();
        if (tenantId == null || tenantId.trim().isEmpty()) {
            return ResponseEntity.status(403)
                    .body(Map.of("success", false, "message", "테넌트 정보가 없습니다."));
        }
        tenantId = tenantId.trim();

        try {
            com.coresolution.core.context.TenantContextHolder.setTenantId(tenantId);
            Map<String, Object> stats = clientStatsService.getClientContextProfile(
                    tenantId, clientId, currentUser);
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", stats);
            return ResponseEntity.ok(response);
        } catch (AccessDeniedException e) {
            log.warn("내담자 with-stats 접근 거부: {}", e.getMessage());
            return ResponseEntity.status(403)
                    .body(Map.of("success", false, "message",
                            ClientMessageSanitizer.toClientMessage(e.getMessage(), "접근 권한이 없습니다.")));
        } catch (EntityNotFoundException e) {
            log.warn("내담자 with-stats 조회 불가(리소스 없음·접근 불가)");
            return ResponseEntity.status(403)
                    .body(Map.of("success", false, "message", "해당 내담자 정보를 조회할 수 없습니다."));
        } catch (Exception e) {
            log.error("내담자 with-stats 조회 실패: clientId={}, error={}", clientId, e.getMessage(), e);
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", "내담자 정보 조회에 실패했습니다."));
        }
    }

    /**
     * 상담기록 상세 조회
     * GET /api/consultant/{consultantId}/consultation-records/{recordId}
     */
    @GetMapping("/{consultantId}/consultation-records/{recordId}")
    public ResponseEntity<Map<String, Object>> getConsultationRecord(
            @PathVariable Long consultantId,
            @PathVariable Long recordId,
            HttpSession session) {
        
        log.info("상담기록 상세 조회: consultantId={}, recordId={}", consultantId, recordId);
        
        try {
            // 동적 권한 체크
            ResponseEntity<?> permissionResponse = PermissionCheckUtils.checkPermission(session, "ACCESS_CONSULTATION_RECORDS", dynamicPermissionService);
            if (permissionResponse != null) {
                User deniedUser = SessionUtils.getCurrentUser(session);
                if (deniedUser != null && deniedUser.getRole() != null && deniedUser.getRole().isStaff()
                        && permissionResponse.getStatusCode().value() == 403) {
                    return ResponseEntity.status(403).body(Map.of("success", false, "message",
                            ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY));
                }
                return (ResponseEntity<Map<String, Object>>) permissionResponse;
            }
            User sessionUser = SessionUtils.getCurrentUser(session);
            if (sessionUser == null) {
                return ResponseEntity.status(401)
                        .body(Map.of("success", false, "message", "로그인이 필요합니다."));
            }
            String tenantId = sessionUser.getTenantId();
            if (tenantId == null || tenantId.trim().isEmpty()) {
                return ResponseEntity.status(403)
                        .body(Map.of("success", false, "message", "테넌트 정보가 없습니다."));
            }
            tenantId = tenantId.trim();
            // 공용 가드: 작성 상담사 본인 또는 같은 테넌트 관리자 계열. 테넌트 내 기록이 없으면 403.
            var record = consultationRecordAccessGuard.requireReadAccess(session, recordId);

            // 경로 상담사 id 와 기록의 작성 상담사가 다르면 거부 (경로-자원 불일치).
            if (!record.getConsultantId().equals(consultantId)) {
                Map<String, Object> response = new HashMap<>();
                response.put("success", false);
                response.put("message", "접근 권한이 없습니다.");
                return ResponseEntity.status(403).body(response);
            }
            
            Set<Long> personIds = new LinkedHashSet<>();
            if (record.getClientId() != null) {
                personIds.add(record.getClientId());
            }
            if (record.getConsultantId() != null) {
                personIds.add(record.getConsultantId());
            }
            Map<Long, String> resolvedNames = consultationRecordPersonNameResolver
                    .resolveDisplayNames(tenantId, personIds);
            Map<Long, String> displayNames = resolvedNames != null ? resolvedNames : Map.of();

            // 상담기록을 상세 조회 형태로 변환
            Map<String, Object> recordMap = new HashMap<>();
            recordMap.put("id", record.getId());
            recordMap.put("title", "상담일지 #" + record.getSessionNumber());
            recordMap.put("clientName",
                    ConsultationRecordPersonNameResolver.nameOrNull(displayNames, record.getClientId()));
            recordMap.put("consultantName",
                    ConsultationRecordPersonNameResolver.nameOrNull(displayNames, record.getConsultantId()));
            recordMap.put("clientId", record.getClientId());
            recordMap.put("consultantId", record.getConsultantId());
            recordMap.put("consultationId", record.getConsultationId());
            recordMap.put("consultationDate", record.getSessionDate().toString());
            recordMap.put("sessionDate", record.getSessionDate().toString());
            
            // 상담 시간 설정
            int sessionDuration = record.getSessionDurationMinutes() != null ? record.getSessionDurationMinutes() : 60;
            String startTimeStr = record.getSessionDate().atStartOfDay().plusHours(9).toString();
            String endTimeStr = record.getSessionDate().atStartOfDay().plusHours(9).plusMinutes(sessionDuration).toString();
            
            if (record.getCompletionTime() != null) {
                endTimeStr = record.getCompletionTime().toString();
            }
            
            recordMap.put("startTime", startTimeStr);
            recordMap.put("endTime", endTimeStr);
            recordMap.put("status", Boolean.TRUE.equals(record.getIsSessionCompleted()) ? "COMPLETED" : "PENDING");
            recordMap.put("notes", record.getConsultantObservations());
            recordMap.put("consultationType", "INDIVIDUAL");
            recordMap.put("isSessionCompleted", record.getIsSessionCompleted());
            recordMap.put("sessionNumber", record.getSessionNumber());
            recordMap.put("sessionDuration", record.getSessionDurationMinutes());
            // 서버 초안이 확정본보다 오래되었는지 판단하는 기준 시각 (초안 복구 프롬프트 억제용)
            recordMap.put("updatedAt", record.getUpdatedAt());
            
            // 상담일지 전체 필드 추가
            recordMap.put("clientCondition", record.getClientCondition());
            recordMap.put("mainIssues", record.getMainIssues());
            recordMap.put("interventionMethods", record.getInterventionMethods());
            recordMap.put("clientResponse", record.getClientResponse());
            recordMap.put("nextSessionPlan", record.getNextSessionPlan());
            recordMap.put("homeworkAssigned", record.getHomeworkAssigned());
            recordMap.put("homeworkDueDate", record.getHomeworkDueDate());
            recordMap.put("riskAssessment", record.getRiskAssessment());
            recordMap.put("riskFactors", record.getRiskFactors());
            recordMap.put("emergencyResponsePlan", record.getEmergencyResponsePlan());
            recordMap.put("progressEvaluation", record.getProgressEvaluation());
            recordMap.put("progressScore", record.getProgressScore());
            recordMap.put("goalAchievement", record.getGoalAchievement());
            recordMap.put("goalAchievementDetails", record.getGoalAchievementDetails());
            recordMap.put("consultantObservations", record.getConsultantObservations());
            recordMap.put("consultantAssessment", record.getConsultantAssessment());
            recordMap.put("specialConsiderations", record.getSpecialConsiderations());
            recordMap.put("medicalInformation", record.getMedicalInformation());
            recordMap.put("medicationInfo", record.getMedicationInfo());
            recordMap.put("familyRelationships", record.getFamilyRelationships());
            recordMap.put("socialSupport", record.getSocialSupport());
            recordMap.put("environmentalFactors", record.getEnvironmentalFactors());
            recordMap.put("incompletionReason", record.getIncompletionReason());
            recordMap.put("nextSessionDate", record.getNextSessionDate());
            recordMap.put("followUpActions", record.getFollowUpActions());
            recordMap.put("followUpDueDate", record.getFollowUpDueDate());
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("data", recordMap);
            
            return ResponseEntity.ok(response);
        } catch (AccessDeniedException | com.coresolution.consultation.exception.UnauthorizedException e) {
            // 가드 거부는 그대로 GlobalExceptionHandler(403/401)에 위임 — 400 으로 삼키지 않는다.
            throw e;
        } catch (Exception e) {
            log.error("상담기록 상세 조회 실패: consultantId={}, recordId={}, error={}", consultantId, recordId, e.getMessage(), e);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "상담기록 조회에 실패했습니다.");
            
            return ResponseEntity.badRequest().body(response);
        }
    }
    
    /**
     * 스케줄과 상담기록 데이터 일관성 검증
     * GET /api/consultant/{consultantId}/data-consistency-check
     *
     * <p>같은 테넌트 관리자·사무원만. 내담자·상담사 토큰은 서비스 호출 전에 403.</p>
     */
    @GetMapping("/{consultantId}/data-consistency-check")
    public ResponseEntity<Map<String, Object>> checkDataConsistency(@PathVariable Long consultantId,
            HttpSession session) {
        User caller = clientPathAccessGuard.requireTenantManagerForRead(session);
        clientPathAccessGuard.assertCanAccessConsultant(caller, consultantId);
        
        log.info("데이터 일관성 검증: consultantId={}", consultantId);
        
        try {
            Map<String, Object> result = new HashMap<>();
            
            // 1. 스케줄 데이터 조회 (기존 메서드 사용)
            List<Schedule> schedules = scheduleService.findSchedulesByUserRole(consultantId, UserRole.CONSULTANT.name());
            
            // 2. 상담기록 데이터 조회
            Pageable pageable = PageRequest.of(0, 100);
            var consultationRecords = consultationRecordService.getConsultationRecords(consultantId, null, pageable);
            
            // 3. 불일치 데이터 찾기
            List<Map<String, Object>> inconsistencies = new ArrayList<>();
            
            for (var record : consultationRecords.getContent()) {
                if (record.getIsSessionCompleted() == null || !record.getIsSessionCompleted()) {
                    // 실제 스케줄 존재 여부 확인
                    boolean hasSchedule = hasScheduleForRecord(record, schedules);
                    if (!hasSchedule) {
                        // 대기 중인 상담기록이지만 실제 스케줄이 없는 경우
                        inconsistencies.add(Map.of(
                            "type", "PENDING_RECORD_WITHOUT_SCHEDULE",
                            "recordId", record.getId(),
                            "sessionDate", record.getSessionDate(),
                            "description", "대기 중인 상담기록이지만 해당 날짜에 예약된 스케줄이 없습니다."
                        ));
                    }
                }
            }
            
            result.put("success", true);
            result.put("consultantId", consultantId);
            result.put("totalRecords", consultationRecords.getContent().size());
            result.put("inconsistencies", inconsistencies);
            result.put("inconsistencyCount", inconsistencies.size());
            
            return ResponseEntity.ok(result);
            
        } catch (Exception e) {
            log.error("데이터 일관성 검증 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "데이터 일관성 검증에 실패했습니다.");
            
            return ResponseEntity.badRequest().body(response);
        }
    }
    
    /**
     * 불일치 데이터 정리 및 복구
     * POST /api/consultant/{consultantId}/cleanup-inconsistent-data
     *
     * <p>같은 테넌트 관리자·사무원만. 내담자·상담사 토큰은 서비스 호출 전에 403.</p>
     */
    @PostMapping("/{consultantId}/cleanup-inconsistent-data")
    public ResponseEntity<Map<String, Object>> cleanupInconsistentData(@PathVariable Long consultantId,
            HttpSession session) {
        User caller = clientPathAccessGuard.requireTenantManager(session);
        clientPathAccessGuard.assertCanAccessConsultant(caller, consultantId);
        
        log.info("🧹 불일치 데이터 정리 시작: consultantId={}", consultantId);
        
        try {
            Map<String, Object> result = new HashMap<>();
            List<Map<String, Object>> cleanedRecords = new ArrayList<>();
            
            // 1. 스케줄 데이터 조회 (기존 메서드 사용)
            List<Schedule> schedules = scheduleService.findSchedulesByUserRole(consultantId, UserRole.CONSULTANT.name());
            
            // 2. 불일치 데이터 조회
            Pageable pageable = PageRequest.of(0, 100);
            var consultationRecords = consultationRecordService.getConsultationRecords(consultantId, null, pageable);
            
            // 3. 대기 중인 상담기록 중 실제 상담 예약이 없는 것들 찾기
            for (var record : consultationRecords.getContent()) {
                if (record.getIsSessionCompleted() == null || !record.getIsSessionCompleted()) {
                    // 실제 상담 예약 존재 여부 확인
                    boolean hasSchedule = hasScheduleForRecord(record, schedules);
                    if (!hasSchedule) {
                        // 상담 예약이 없는 경우에만 완료 상태로 변경
                        Map<String, Object> updateData = new HashMap<>();
                        updateData.put("consultationId", record.getConsultationId());
                        updateData.put("sessionNumber", record.getSessionNumber());
                        updateData.put("isSessionCompleted", true);
                        updateData.put("consultantObservations", 
                            (record.getConsultantObservations() != null ? record.getConsultantObservations() : "") + 
                            "\n[시스템 정리] 불일치 데이터 복구 - " + java.time.LocalDateTime.now()
                        );
                        consultationRecordService.updateConsultationRecord(record.getId(), updateData);
                        
                        cleanedRecords.add(Map.of(
                            "recordId", record.getId(),
                            "sessionDate", record.getSessionDate(),
                            "action", "COMPLETED"
                        ));
                    }
                }
            }
            
            result.put("success", true);
            result.put("consultantId", consultantId);
            result.put("cleanedRecords", cleanedRecords);
            result.put("cleanedCount", cleanedRecords.size());
            result.put("message", "불일치 데이터 정리가 완료되었습니다.");
            
            log.info("✅ 불일치 데이터 정리 완료: {}건 처리", cleanedRecords.size());
            return ResponseEntity.ok(result);
            
        } catch (Exception e) {
            log.error("❌ 불일치 데이터 정리 실패: consultantId={}, error={}", consultantId, e.getMessage(), e);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", false);
            response.put("message", "불일치 데이터 정리에 실패했습니다.");
            
            return ResponseEntity.badRequest().body(response);
        }
    }
    
    /**
     * 본인 범위 조회 거부 문구. 사무원(STAFF)에게는 관리자 전용 조회 문구를, 그 외에는 본인 범위 문구를 쓴다.
     *
     * @param currentUser 세션 사용자
     * @param ownerOnlyMessage 본인 범위 거부 문구
     * @return 거부 문구
     */
    private static String nonOwnerReadDenial(User currentUser, String ownerOnlyMessage) {
        if (currentUser.getRole() != null && currentUser.getRole().isStaff()) {
            return ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY;
        }
        return ownerOnlyMessage;
    }

    /**
     * 상담 기록에 해당하는 스케줄 존재 여부 확인 헬퍼 메서드
     */
    private boolean hasScheduleForRecord(com.coresolution.consultation.entity.ConsultationRecord record, List<Schedule> schedules) {
        if (schedules == null || schedules.isEmpty()) {
            return false;
        }
        
        return schedules.stream()
            .anyMatch(schedule -> 
                schedule.getConsultantId() != null && 
                schedule.getConsultantId().equals(record.getConsultantId()) &&
                schedule.getDate() != null &&
                schedule.getDate().equals(record.getSessionDate())
            );
    }
}
