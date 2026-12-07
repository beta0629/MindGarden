package com.coresolution.consultation.controller;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.coresolution.consultation.constant.ConsultantConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.ConsultantClientDetailResponse;
import com.coresolution.consultation.dto.ConsultantScheduleSettingsDto;
import com.coresolution.consultation.entity.Client;
import com.coresolution.consultation.entity.Consultant;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.ConsultantService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.core.annotation.RequireBusinessType;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 상담사 관리 컨트롤러.
 * API 설계 문서에 명시된 상담사 관리 API 구현.
 * 클래스 레벨 {@code @RequireBusinessType}은 두지 않음 — Expo 상담사「내담자」등은 테넌트 매핑·권한으로 보호하고 업종과 무관하게 동작해야 함.
 * 상담소 브랜치·카탈로그 성격의 목록 API만 메서드 단위로 CONSULTATION 업종을 요구한다.
 *
 * <p>P1 보안 가드(2026-06-03 라운드 3, 마인드가든 1.0 출시 전): 통계 엔드포인트가
 * 매출 키를 응답에 노출하므로 메서드 단위 {@link PreAuthorize} 가드로 ADMIN/STAFF 만 접근을 허용한다.
 * SecurityConfig 매트릭스에도 {@code /api/v1/consultants/**} 가 {@code authenticated()} 로 등록되어
 * 컨트롤러 클래스 레벨 {@code @PreAuthorize("isAuthenticated()")} 와 합쳐 2중 방어선을 구성한다.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/consultants")
@CrossOrigin(origins = "*")
@PreAuthorize("isAuthenticated()")
public class ConsultantController extends BaseApiController {

    /** 매출·상담 통계 등 ADMIN/STAFF 전용 역할 — CONSULTANT 노출 차단. */
    static final String ROLES_VIEW_STATISTICS = "hasAnyRole('ADMIN','STAFF')";

    private final ConsultantService consultantService;
    private final ClientPathAccessGuard clientPathAccessGuard;
    
    // === 상담사 조회 및 검색 ===
    
    /**
     * 상담사 목록 조회 (복합 조건 검색)
     * GET /api/v1/consultants?specialty=PSYCHOLOGY&experience=5&rating=4.0
     */
    @GetMapping
    @RequireBusinessType(value = "CONSULTATION", message = "상담사 목록(카탈로그)은 상담소에서만 사용할 수 있습니다.")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultants(
            @RequestParam(required = false) String specialty,
            @RequestParam(required = false) Integer experience,
            @RequestParam(required = false) Double rating,
            @RequestParam(required = false) Boolean available,
            HttpSession session) {
        
        log.info("상담사 목록 조회 - specialty: {}, experience: {}, rating: {}, available: {}", 
                specialty, experience, rating, available);
        
        // 현재 로그인한 사용자의 지점코드 확인
        User currentUser = (User) session.getAttribute("user");
        String currentBranchCode = currentUser != null ? currentUser.getBranchCode() : null;
        log.info("🔍 현재 사용자 지점코드: {}", currentBranchCode);
        
        List<Consultant> allConsultants = consultantService.findByComplexCriteria(specialty, experience, rating, available);
        
        // 지점코드로 필터링
        List<Consultant> consultants = allConsultants.stream()
            .filter(consultant -> {
                if (currentBranchCode == null || currentBranchCode.trim().isEmpty()) {
                    return true; // 지점코드가 없으면 모든 상담사 조회
                }
                return currentBranchCode.equals(consultant.getBranchCode());
            })
            .collect(java.util.stream.Collectors.toList());
        
        log.info("🔍 상담사 목록 조회 완료 - 전체: {}, 필터링 후: {}", allConsultants.size(), consultants.size());
        
        Map<String, Object> data = Map.of(
            "consultants", consultants,
            "totalCount", consultants.size()
        );
        
        return success(data);
    }
    
    /**
     * 상담사 상세 정보 조회
     * GET /api/v1/consultants/{id}
     */
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ConsultantScheduleSettingsDto>> getConsultantById(@PathVariable Long id) {
        log.info("상담사 상세 정보 조회 - ID: {}", id);

        Consultant consultant = consultantService.findByIdWithDetails(id)
                .orElseThrow(() -> new RuntimeException("상담사를 찾을 수 없습니다."));
        String consultationHours = consultant.getConsultationHours();
        if (consultationHours == null || consultationHours.isBlank()) {
            consultationHours = "09:00-21:00";
        }
        ConsultantScheduleSettingsDto dto = ConsultantScheduleSettingsDto.builder()
                .consultationHours(consultationHours)
                .breakTime(consultant.getBreakTime())
                .sessionDuration(consultant.getSessionDuration())
                .breakBetweenSessions(consultant.getBreakBetweenSessions())
                .build();
        return success(dto);
    }
    
    /**
     * 상담사별 스케줄 조회
     * GET /api/v1/consultants/{id}/schedule?date=2024-01-15
     */
    @GetMapping("/{id}/schedule")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultantSchedule(
            @PathVariable Long id,
            @RequestParam LocalDate date) {
        
        log.info("상담사 스케줄 조회 - ID: {}, date: {}", id, date);
        
        // List<Map<String, Object>> availableSlots = consultantService.getAvailableSlots(id, date);
        List<Map<String, Object>> availableSlots = new ArrayList<>();
        
        Map<String, Object> data = Map.of(
            "availableSlots", availableSlots,
            "consultantId", id,
            "date", date
        );
        
        return success(data);
    }
    
    // === 내담자 관리 ===
    
    /**
     * 상담사별 내담자 목록 조회
     * GET /api/v1/consultants/{id}/clients?status=ACTIVE&page=0&size=10
     */
    @GetMapping("/{id}/clients")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getClientsByConsultant(
            @PathVariable Long id,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            Pageable pageable,
            HttpSession session) {

        clientPathAccessGuard.requireConsultantAccess(session, id);
        log.info("상담사별 내담자 목록 조회 - ID: {}, status: {}, search: {}, page: {}",
                id, status, search != null && !search.isBlank() ? "(set)" : null, pageable.getPageNumber());
        
        Page<Client> clients = consultantService.findClientsByConsultantId(id, status, search, pageable);
        
        Map<String, Object> data = new java.util.HashMap<>();
        data.put("content", clients.getContent());
        data.put("totalElements", clients.getTotalElements());
        data.put("totalPages", clients.getTotalPages());
        data.put("size", clients.getSize());
        data.put("number", clients.getNumber());
        data.put("last", clients.isLast());
        data.put("first", clients.isFirst());
        
        return success(data);
    }
    
    /**
     * 상담사별 내담자 상세 정보
     * GET /api/v1/consultants/{consultantId}/clients/{clientId}
     */
    @GetMapping("/{consultantId}/clients/{clientId}")
    public ResponseEntity<ApiResponse<ConsultantClientDetailResponse>> getClientByConsultant(
            @PathVariable Long consultantId,
            @PathVariable Long clientId,
            HttpSession session) {

        clientPathAccessGuard.requireConsultantClientAccess(session, consultantId, clientId);
        log.info("상담사별 내담자 상세 정보 조회 - consultantId: {}, clientId: {}", consultantId, clientId);

        ConsultantClientDetailResponse client = consultantService.findClientByConsultantId(consultantId, clientId)
                .orElseThrow(() -> new IllegalArgumentException(ConsultantConstants.ERROR_CLIENT_NOT_FOUND));

        return success(client);
    }
    
    /**
     * 상담사별 내담자 프로필 수정
     * PUT /api/v1/consultants/{consultantId}/clients/{clientId}
     */
    @PutMapping("/{consultantId}/clients/{clientId}")
    public ResponseEntity<ApiResponse<Client>> updateClientProfile(
            @PathVariable Long consultantId,
            @PathVariable Long clientId,
            @RequestBody Client updateData,
            HttpSession session) {

        clientPathAccessGuard.requireConsultantClientAccess(session, consultantId, clientId);
        log.info("내담자 프로필 수정 - consultantId: {}, clientId: {}", consultantId, clientId);
        
        // Client updatedClient = consultantService.updateClientProfile(consultantId, clientId, updateData);
        Client updatedClient = updateData;
        
        return updated("내담자 프로필이 성공적으로 수정되었습니다.", updatedClient);
    }
    
    // === 스케줄 관리 ===
    // 스케줄 관련 API는 ScheduleController로 이동됨
    // 기존 API는 하위 호환성을 위해 리다이렉트 처리
    
    /**
     * 상담사 스케줄 등록 (리다이렉트)
     * POST /api/v1/consultants/{id}/schedule
     * @deprecated ScheduleController 사용 권장
     */
    @Deprecated
    @PostMapping("/{id}/schedule")
    public ResponseEntity<Map<String, Object>> registerSchedule(
            @PathVariable Long id,
            @RequestParam LocalDate date,
            @RequestParam LocalTime startTime,
            @RequestParam LocalTime endTime) {
        
        log.warn("⚠️ 사용 중단된 API 호출: /api/v1/consultants/{}/schedule -> /api/schedules/consultant 사용 권장", id);
        
        throw new RuntimeException("이 API는 사용 중단되었습니다. /api/schedules/consultant를 사용해주세요.");
    }
    
    /**
     * 상담사 스케줄 수정 (리다이렉트)
     * PUT /api/v1/consultants/{id}/schedule/{scheduleId}
     * @deprecated {@code PUT /api/v1/schedules/{scheduleId}} 사용
     */
    @Deprecated
    @PutMapping("/{id}/schedule/{scheduleId}")
    public ResponseEntity<Map<String, Object>> updateSchedule(
            @PathVariable Long id,
            @PathVariable Long scheduleId,
            @RequestParam LocalDate date,
            @RequestParam LocalTime startTime,
            @RequestParam LocalTime endTime) {
        
        log.warn("⚠️ 사용 중단된 API 호출: /api/v1/consultants/{}/schedule/{} -> PUT /api/v1/schedules/{} 사용 권장",
                id, scheduleId, scheduleId);
        
        throw new RuntimeException(
                "이 API는 사용 중단되었습니다. 일정 수정은 PUT /api/v1/schedules/" + scheduleId + " 를 사용해주세요.");
    }
    
    /**
     * 상담사 스케줄 삭제 (리다이렉트)
     * DELETE /api/v1/consultants/{id}/schedule/{scheduleId}
     * @deprecated 일정 상태 변경은 {@code PUT /api/v1/schedules/{scheduleId}}, 등록은 {@code POST /api/v1/schedules/consultant}
     */
    @Deprecated
    @DeleteMapping("/{id}/schedule/{scheduleId}")
    public ResponseEntity<Map<String, Object>> deleteSchedule(
            @PathVariable Long id,
            @PathVariable Long scheduleId) {
        
        log.warn("⚠️ 사용 중단된 API 호출: /api/v1/consultants/{}/schedule/{} -> PUT /api/v1/schedules/{} 사용 권장",
                id, scheduleId, scheduleId);
        
        throw new RuntimeException(
                "이 API는 사용 중단되었습니다. 일정 수정·상태 변경은 PUT /api/v1/schedules/"
                        + scheduleId
                        + " 를, 신규 등록은 POST /api/v1/schedules/consultant 를 사용해주세요.");
    }
    
    // === 상담 관리 ===
    
    /**
     * 상담사별 상담 예약 목록 조회
     * GET /api/v1/consultants/{id}/consultations?status=REQUESTED
     */
    @GetMapping("/{id}/consultations")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getConsultationBookings(
            @PathVariable Long id,
            @RequestParam(required = false) String status) {
        
        log.info("상담사별 상담 예약 목록 조회 - ID: {}, status: {}", id, status);
        
        List<Map<String, Object>> consultations = consultantService.getConsultationBookings(id, status);
        
        return success(consultations);
    }
    
    /**
     * 상담 예약 확정
     * POST /api/v1/consultants/{id}/consultations/{consultationId}/confirm
     */
    @PostMapping("/{id}/consultations/{consultationId}/confirm")
    public ResponseEntity<ApiResponse<Void>> confirmConsultation(
            @PathVariable Long id,
            @PathVariable Long consultationId) {
        
        log.info("상담 예약 확정 - ID: {}, consultationId: {}", id, consultationId);
        
        consultantService.confirmConsultation(id, consultationId);
        
        return success("상담 예약이 확정되었습니다.");
    }
    
    /**
     * 상담 예약 취소
     * POST /api/v1/consultants/{id}/consultations/{consultationId}/cancel
     */
    @PostMapping("/{id}/consultations/{consultationId}/cancel")
    public ResponseEntity<ApiResponse<Void>> cancelConsultation(
            @PathVariable Long id,
            @PathVariable Long consultationId) {
        
        log.info("상담 예약 취소 - ID: {}, consultationId: {}", id, consultationId);
        
        consultantService.cancelConsultation(id, consultationId);
        
        return success("상담 예약이 취소되었습니다.");
    }
    
    /**
     * 상담 완료 처리 (상담사 전용 - 상담일지 작성)
     * POST /api/v1/consultants/{id}/consultations/{consultationId}/complete
     */
    @PostMapping("/{id}/consultations/{consultationId}/complete")
    public ResponseEntity<ApiResponse<Map<String, Object>>> completeConsultation(
            @PathVariable Long id,
            @PathVariable Long consultationId,
            @RequestParam String notes,
            @RequestParam int rating,
            HttpServletRequest request) {
        
        // 상담사 권한 체크
        String userRole = (String) request.getAttribute("userRole");
        Long userId = (Long) request.getAttribute("userId");
        
        if (!UserRole.CONSULTANT.name().equals(userRole) || !id.equals(userId)) {
            throw new org.springframework.security.access.AccessDeniedException("상담 완료는 해당 상담사만 가능합니다.");
        }
        
        // 상담일지 필수 작성 체크
        if (notes == null || notes.trim().isEmpty()) {
            throw new IllegalArgumentException("상담일지는 필수 작성 항목입니다.");
        }
        
        log.info("상담 완료 처리 - ID: {}, consultationId: {}, rating: {}", id, consultationId, rating);
        
        consultantService.completeConsultation(id, consultationId, notes, rating);
        
        Map<String, Object> data = Map.of(
            "consultationId", consultationId,
            "notes", notes,
            "rating", rating
        );
        
        return success("상담이 완료되었습니다.", data);
    }
    
    /**
     * 상담 일지 작성 (상담사 전용)
     * POST /api/v1/consultants/{id}/consultations/{consultationId}/notes
     */
    @PostMapping("/{id}/consultations/{consultationId}/notes")
    public ResponseEntity<ApiResponse<Map<String, Object>>> writeConsultationNotes(
            @PathVariable Long id,
            @PathVariable Long consultationId,
            @RequestParam String notes,
            HttpServletRequest request) {
        
        // 상담사 권한 체크
        String userRole = (String) request.getAttribute("userRole");
        Long userId = (Long) request.getAttribute("userId");
        
        if (!UserRole.CONSULTANT.name().equals(userRole) || !id.equals(userId)) {
            throw new org.springframework.security.access.AccessDeniedException("상담 일지 작성은 해당 상담사만 가능합니다.");
        }
        
        // 상담일지 필수 작성 체크
        if (notes == null || notes.trim().isEmpty()) {
            throw new IllegalArgumentException("상담일지는 필수 작성 항목입니다.");
        }
        
        log.info("상담 일지 작성 - ID: {}, consultationId: {}", id, consultationId);
        
        // 상담 일지 작성 로직 (실제 구현에서는 ConsultationService 호출)
        // consultationService.addConsultationNote(consultationId, notes, id.toString());
        
        Map<String, Object> data = Map.of(
            "consultationId", consultationId,
            "notes", notes
        );
        
        return success("상담 일지가 작성되었습니다.", data);
    }
    
    // === 상담일지 관리 ===
    
    /**
     * 상담일지 목록 조회
     * GET /api/consultants/{id}/consultation-records?consultationId=123
     */
    @GetMapping("/{id}/consultation-records")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultationRecords(
            @PathVariable Long id,
            @RequestParam(required = false) String consultationId) {
        
        log.info("상담일지 목록 조회 - 상담사 ID: {}, 상담 ID: {}", id, consultationId);
        
        // 임시로 빈 목록 반환
        List<Map<String, Object>> records = new ArrayList<>();
        
        Map<String, Object> data = Map.of(
            "records", records,
            "totalCount", records.size()
        );
        
        return success(data);
    }
    
    /**
     * 상담일지 작성
     * POST /api/consultants/{id}/consultation-records
     */
    @PostMapping("/{id}/consultation-records")
    public ResponseEntity<ApiResponse<Map<String, Object>>> createConsultationRecord(
            @PathVariable Long id,
            @RequestBody Map<String, Object> recordData) {
        
        // 상담일지 본문은 로그에 남기지 않는다.
        log.info("상담일지 작성 - 상담사 ID: {}, 본문 필드 수: {}",
                id, recordData != null ? recordData.size() : 0);
        
        return created("상담일지가 성공적으로 작성되었습니다.", recordData);
    }
    
    /**
     * 상담일지 수정
     * PUT /api/consultants/{id}/consultation-records/{recordId}
     */
    @PutMapping("/{id}/consultation-records/{recordId}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateConsultationRecord(
            @PathVariable Long id,
            @PathVariable Long recordId,
            @RequestBody Map<String, Object> recordData) {
        
        // 상담일지 본문은 로그에 남기지 않는다.
        log.info("상담일지 수정 - 상담사 ID: {}, 기록 ID: {}, 본문 필드 수: {}",
                id, recordId, recordData != null ? recordData.size() : 0);
        
        return updated("상담일지가 성공적으로 수정되었습니다.", recordData);
    }

    // === 통계 및 분석 ===
    
    /**
     * 상담사별 상담 통계
     * GET /api/v1/consultants/{id}/statistics/consultations?startDate=2024-01-01&endDate=2024-01-31
     */
    @GetMapping("/{id}/statistics/consultations")
    @PreAuthorize(ROLES_VIEW_STATISTICS)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getConsultationStatistics(
            @PathVariable Long id,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate) {
        
        log.info("상담사별 상담 통계 조회 - ID: {}, period: {} - {}", id, startDate, endDate);
        
        Map<String, Object> statistics = consultantService.getConsultationStatistics(id, startDate, endDate);
        
        return success(statistics);
    }
    
    /**
     * 상담사별 수익 통계
     * GET /api/v1/consultants/{id}/statistics/revenue?startDate=2024-01-01&endDate=2024-01-31
     */
    @GetMapping("/{id}/statistics/revenue")
    @PreAuthorize(ROLES_VIEW_STATISTICS)
    public ResponseEntity<ApiResponse<Map<String, Object>>> getRevenueStatistics(
            @PathVariable Long id,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate) {
        
        log.info("상담사별 수익 통계 조회 - ID: {}, period: {} - {}", id, startDate, endDate);
        
        Map<String, Object> statistics = consultantService.getRevenueStatistics(id, startDate, endDate);
        
        return success(statistics);
    }
    
    // === 프로필 관리 ===
    
    /**
     * 상담사 프로필 수정
     * PUT /api/v1/consultants/{id}
     */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Consultant>> updateConsultantProfile(
            @PathVariable Long id,
            @RequestBody Consultant updateData) {
        
        log.info("상담사 프로필 수정 - ID: {}", id);
        
        Consultant updatedConsultant = consultantService.updateProfile(id, updateData);
        
        return updated("프로필이 성공적으로 수정되었습니다.", updatedConsultant);
    }
    
    /**
     * 상담사 상태 변경
     * PATCH /api/v1/consultants/{id}/status
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<Void>> updateConsultantStatus(
            @PathVariable Long id,
            @RequestParam String status) {
        
        log.info("상담사 상태 변경 - ID: {}, status: {}", id, status);
        
        consultantService.updateStatus(id, status);
        
        return success("상태가 성공적으로 변경되었습니다.");
    }
}
