package com.coresolution.consultation.controller;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import com.coresolution.consultation.constant.ProcedureUserFacingMessages;
import com.coresolution.consultation.service.PlSqlStatisticsService;
import com.coresolution.consultation.service.StatisticsSchedulerService;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.consultation.util.ProcedureResults;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 통계 관리 컨트롤러
 * PL/SQL 프로시저 수동 실행 및 상태 관리
 *
 * <p>ADMIN 전용. STAFF·CONSULTANT·CLIENT 는 403.</p>
 *
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-09-24
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/statistics-management") // 표준화 2025-12-05: 레거시 경로 제거
@RequiredArgsConstructor
public class StatisticsManagementController {

    private final PlSqlStatisticsService plSqlStatisticsService;
    private final StatisticsSchedulerService statisticsSchedulerService;
    private final ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    /**
     * PL/SQL 프로시저 상태 확인
     *
     * @param session HTTP 세션
     * @return 상태
     */
    @GetMapping("/plsql/status")
    public ResponseEntity<Map<String, Object>> checkPlSqlStatus(HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        log.info("🔍 PL/SQL 프로시저 상태 확인 요청");
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            boolean isAvailable = plSqlStatisticsService.isProcedureAvailable();
            
            response.put("success", true);
            response.put("plsqlAvailable", isAvailable);
            response.put("message", isAvailable ? "PL/SQL 프로시저가 정상적으로 사용 가능합니다." : "PL/SQL 프로시저를 사용할 수 없습니다.");
            
            log.info("✅ PL/SQL 프로시저 상태 확인 완료: 사용가능={}", isAvailable);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ PL/SQL 프로시저 상태 확인 실패: 오류={}", e.getMessage(), e);
            response.put("success", false);
            response.put("message", "상태 확인 중 오류가 발생했습니다: " + e.getMessage());
            return ResponseEntity.ok(response);
        }
    }
    
    /**
     * 일별 통계 수동 업데이트
     * 표준화 2025-12-06: branchCode 파라미터는 레거시 호환용으로 유지되지만 사용하지 않음
     */
    @PostMapping("/daily-stats/update")
    public ResponseEntity<Map<String, Object>> updateDailyStats(
            @RequestParam(required = false) String branchCode,
            @RequestParam(required = false) String date,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminAccess(session);

        log.info("📊 일별 통계 수동 업데이트 요청: branchCode={} (무시됨), date={}", branchCode, date);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 표준화 2025-12-06: branchCode 무시, tenantId 기반으로만 동작
            String tenantId = com.coresolution.core.context.TenantContextHolder.getTenantId();
            if (tenantId == null) {
                response.put("success", false);
                response.put("message", "테넌트 정보를 찾을 수 없습니다.");
                return ResponseEntity.badRequest().body(response);
            }
            
            // 날짜 파라미터 처리 (없으면 오늘)
            LocalDate targetDate = (date != null && !date.isEmpty()) ? 
                LocalDate.parse(date) : LocalDate.now();
            
            // 표준화 2025-12-06: branchCode 무시, tenantId 기반으로 통계 업데이트
            // 모든 지점 통계 업데이트 (tenantId 기반)
            String result = ProcedureResults.requireSuccessText(
                    ProcedureUserFacingMessages.PROC_UPDATE_ALL_BRANCH_DAILY_STATISTICS,
                    plSqlStatisticsService.updateAllBranchDailyStatistics(targetDate),
                    ProcedureUserFacingMessages.DAILY_STATISTICS_FAILED);
            
            response.put("success", true);
            response.put("message", "일별 통계 업데이트가 완료되었습니다.");
            response.put("result", result);
            response.put("tenantId", tenantId);
            response.put("date", targetDate.toString());
            
            log.info("✅ 일별 통계 수동 업데이트 완료: tenantId={}, date={}", tenantId, targetDate);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            throw ProcedureResults.failure(ProcedureUserFacingMessages.PROC_UPDATE_ALL_BRANCH_DAILY_STATISTICS,
                    ProcedureUserFacingMessages.DAILY_STATISTICS_FAILED, e);
        }
    }
    
    /**
     * 상담사 성과 수동 업데이트
     */
    @PostMapping("/consultant-performance/update")
    public ResponseEntity<Map<String, Object>> updateConsultantPerformance(
            @RequestParam(required = false) Long consultantId,
            @RequestParam(required = false) String date,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminAccess(session);

        log.info("📈 상담사 성과 수동 업데이트 요청: consultantId={}, date={}", consultantId, date);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 날짜 파라미터 처리 (없으면 오늘)
            LocalDate targetDate = (date != null && !date.isEmpty()) ? 
                LocalDate.parse(date) : LocalDate.now();
            
            String result;
            if (consultantId != null) {
                result = ProcedureResults.requireSuccessText(
                        ProcedureUserFacingMessages.PROC_UPDATE_CONSULTANT_PERFORMANCE,
                        plSqlStatisticsService.updateConsultantPerformance(consultantId, targetDate),
                        ProcedureUserFacingMessages.CONSULTANT_PERFORMANCE_FAILED);
            } else {
                result = ProcedureResults.requireSuccessText(
                        ProcedureUserFacingMessages.PROC_UPDATE_ALL_CONSULTANT_PERFORMANCE,
                        plSqlStatisticsService.updateAllConsultantPerformance(targetDate),
                        ProcedureUserFacingMessages.CONSULTANT_PERFORMANCE_FAILED);
            }
            
            response.put("success", true);
            response.put("message", "상담사 성과 업데이트가 완료되었습니다.");
            response.put("result", result);
            response.put("consultantId", consultantId);
            response.put("date", targetDate.toString());
            
            log.info("✅ 상담사 성과 수동 업데이트 완료: consultantId={}, date={}", consultantId, targetDate);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            throw ProcedureResults.failure(ProcedureUserFacingMessages.PROC_UPDATE_ALL_CONSULTANT_PERFORMANCE,
                    ProcedureUserFacingMessages.CONSULTANT_PERFORMANCE_FAILED, e);
        }
    }
    
    /**
     * 성과 모니터링 수동 실행
     */
    @PostMapping("/performance-monitoring/run")
    public ResponseEntity<Map<String, Object>> runPerformanceMonitoring(
            @RequestParam(required = false) String date,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminAccess(session);

        log.info("🔔 성과 모니터링 수동 실행 요청: date={}", date);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 날짜 파라미터 처리 (없으면 오늘)
            LocalDate targetDate = (date != null && !date.isEmpty()) ? 
                LocalDate.parse(date) : LocalDate.now();
            
            int alertCount = plSqlStatisticsService.performDailyPerformanceMonitoring(targetDate);
            
            response.put("success", true);
            response.put("message", "성과 모니터링이 완료되었습니다.");
            response.put("alertCount", alertCount);
            response.put("date", targetDate.toString());
            
            log.info("✅ 성과 모니터링 수동 실행 완료: date={}, 생성된 알림={}개", targetDate, alertCount);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            throw ProcedureResults.failure(ProcedureUserFacingMessages.PROC_DAILY_PERFORMANCE_MONITORING,
                    ProcedureUserFacingMessages.PERFORMANCE_MONITORING_FAILED, e);
        }
    }
    
    /**
     * 통계 일관성 검증
     */
    @PostMapping("/validate-consistency")
    public ResponseEntity<Map<String, Object>> validateConsistency(
            @RequestParam(required = false) String branchCode,
            @RequestParam(required = false) String date,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminAccess(session);

        log.info("🔍 통계 일관성 검증 요청: branchCode={}, date={}", branchCode, date);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 날짜 파라미터 처리 (없으면 오늘)
            LocalDate targetDate = (date != null && !date.isEmpty()) ? 
                LocalDate.parse(date) : LocalDate.now();
            
            // 지점 코드 처리 (없으면 세션에서 가져오기)
            if (branchCode == null || branchCode.isEmpty()) {
                branchCode = (String) session.getAttribute("currentBranchCode");
            }
            
            if (branchCode == null || branchCode.isEmpty()) {
                response.put("success", false);
                response.put("message", "지점 코드가 필요합니다.");
                return ResponseEntity.ok(response);
            }
            
            boolean isConsistent = plSqlStatisticsService.validateStatisticsConsistency(branchCode, targetDate);
            
            response.put("success", true);
            response.put("consistent", isConsistent);
            response.put("message", isConsistent ? 
                "Java와 PL/SQL 통계 결과가 일치합니다." : 
                "Java와 PL/SQL 통계 결과가 일치하지 않습니다.");
            response.put("branchCode", branchCode);
            response.put("date", targetDate.toString());
            
            log.info("✅ 통계 일관성 검증 완료: branchCode={}, date={}, 일관성={}", 
                     branchCode, targetDate, isConsistent);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 통계 일관성 검증 실패: branchCode={}, date={}, 오류={}", 
                     branchCode, date, e.getMessage(), e);
            response.put("success", false);
            response.put("message", "일관성 검증 중 오류가 발생했습니다: " + e.getMessage());
            return ResponseEntity.ok(response);
        }
    }
    
    /**
     * 스케줄러 상태 확인
     */
    @GetMapping("/scheduler/status")
    public ResponseEntity<Map<String, Object>> getSchedulerStatus(HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminForRead(session);
        log.info("🔍 스케줄러 상태 확인 요청");
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            String status = statisticsSchedulerService.getSchedulerStatus();
            
            response.put("success", true);
            response.put("status", status);
            response.put("message", "스케줄러 상태 확인 완료");
            
            log.info("✅ 스케줄러 상태 확인 완료: status={}", status);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 스케줄러 상태 확인 실패: 오류={}", e.getMessage(), e);
            response.put("success", false);
            response.put("message", "스케줄러 상태 확인 중 오류가 발생했습니다: " + e.getMessage());
            return ResponseEntity.ok(response);
        }
    }
    
    /**
     * 어제 통계 수동 업데이트
     */
    @PostMapping("/scheduler/update-yesterday")
    public ResponseEntity<Map<String, Object>> updateYesterdayStatistics(HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminAccess(session);
        log.info("📊 어제 통계 수동 업데이트 요청");
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            String result = statisticsSchedulerService.updateYesterdayStatistics();
            
            response.put("success", true);
            response.put("message", "어제 통계 업데이트가 완료되었습니다.");
            response.put("result", result);
            response.put("date", LocalDate.now().minusDays(1).toString());
            
            log.info("✅ 어제 통계 수동 업데이트 완료: result={}", result);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 어제 통계 수동 업데이트 실패: 오류={}", e.getMessage(), e);
            response.put("success", false);
            response.put("message", "어제 통계 업데이트 중 오류가 발생했습니다: " + e.getMessage());
            return ResponseEntity.ok(response);
        }
    }
    
    /**
     * 특정 날짜 통계 수동 업데이트
     */
    @PostMapping("/scheduler/update-date")
    public ResponseEntity<Map<String, Object>> updateStatisticsForDate(
            @RequestParam String date,
            HttpSession session) {
        resourceOwnerAccessGuard.requireTenantAdminAccess(session);
        log.info("📊 특정 날짜 통계 수동 업데이트 요청: date={}", date);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            LocalDate targetDate = LocalDate.parse(date);
            String result = statisticsSchedulerService.updateStatisticsForDate(targetDate);
            
            response.put("success", true);
            response.put("message", "특정 날짜 통계 업데이트가 완료되었습니다.");
            response.put("result", result);
            response.put("date", targetDate.toString());
            
            log.info("✅ 특정 날짜 통계 수동 업데이트 완료: date={}, result={}", targetDate, result);
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("❌ 특정 날짜 통계 수동 업데이트 실패: date={}, 오류={}", date, e.getMessage(), e);
            response.put("success", false);
            response.put("message", "특정 날짜 통계 업데이트 중 오류가 발생했습니다: " + e.getMessage());
            return ResponseEntity.ok(response);
        }
    }
}
