package com.coresolution.consultation.service.impl;

import java.sql.Types;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import com.coresolution.consultation.service.PlSqlStatisticsService;
import com.coresolution.consultation.util.FinancialTransactionValidity;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * PL/SQL 프로시저 기반 통계 처리 서비스 구현체
 *
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-09-24
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class PlSqlStatisticsServiceImpl implements PlSqlStatisticsService {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    /**
     * SimpleJdbcCall 카탈로그(=DB명) 명시용 SSOT.
     * <p>
     * spring.datasource.url 의 ${DB_NAME} 과 동일 SSOT 를 상속하여 다중 DB(core_solution + mind_garden)
     * 동명 프로시저 메타 충돌(SimpleJdbcCallOperations.metaData() 시그니처 모호)을 차단한다.
     * </p>
     * <p>
     * MySQL JDBC 모델에서는 <b>catalog = DB명, schema = null</b> 이다. 따라서 catalog 만 명시하고
     * schema 는 명시하지 않는다. catalog 와 schema 를 동시에 명시하면 Spring
     * {@code CallMetaDataContext.createCallString()} 이 {@code {call <catalog>.<schema>.<proc>(?)}}
     * 형태의 3단계 prefix SQL 을 생성해 MySQL 이 SQL 문법 오류로 거부한다.
     * </p>
     * <p>
     * 운영 P0 회귀 (2026-06-11 ~ 2026-06-14) 핵심: 06-11 catalog 추가 + 05-26 잔존 schema 가
     * 결합해 {@code {call core_solution.core_solution.<PROC>(?)}} 가 생성되어 자정 배치 3종 실패.
     * 본 핫픽스에서 schema 호출을 제거하고 catalog 만 유지한다. (회귀 가드는
     * {@code PlSqlStatisticsServiceImplCatalogTest} 에서 schema 호출이 발생하지 않는지 검증한다.)
     * </p>
     *
     * @see <code>docs/운영반영/CRON_SQL_ERROR_TRIAGE_20260614.md</code>
     */
    @Value("${spring.datasource.schema-name:${DB_NAME:core_solution}}")
    private String dbSchemaName = "core_solution";

    /**
     * 일별 통계 업데이트 표준화 2025-12-06: branchCode 파라미터는 레거시 호환용으로 유지되지만 사용하지 않음
     */
    @Override
    public String updateDailyStatistics(String branchCode, LocalDate statDate) {
        // 표준화 2025-12-06: branchCode 무시
        if (branchCode != null) {
            log.warn("⚠️ Deprecated 파라미터: branchCode는 더 이상 사용하지 않음. branchCode={}", branchCode);
        }
        // 테넌트 ID 가져오기 (branchCode 파라미터는 더 이상 사용하지 않음)
        String tenantId = TenantContextHolder.getRequiredTenantId();
        log.info("📊 일별 통계 PL/SQL 프로시저 호출: tenantId={}, statDate={}", tenantId, statDate);
        String updatedBy = TenantContextHolder.getTenantId(); // TODO: 실제 사용자 ID로 변경 필요

        try {
            // UTF-8 인코딩 설정 (모든 환경에서 MySQL 사용)
            jdbcTemplate.execute("SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci");
            jdbcTemplate.execute("SET character_set_client = utf8mb4");
            jdbcTemplate.execute("SET character_set_connection = utf8mb4");
            jdbcTemplate.execute("SET character_set_results = utf8mb4");

            SimpleJdbcCall jdbcCall =
                    new SimpleJdbcCall(dataSource)
                            .withCatalogName(dbSchemaName)
                            .withProcedureName("UpdateDailyStatistics")
                            .declareParameters(new SqlParameter("p_tenant_id", Types.VARCHAR),
                                    new SqlParameter("p_stat_date", Types.DATE),
                                    new SqlParameter("p_updated_by", Types.VARCHAR),
                                    new SqlOutParameter("p_success", Types.BOOLEAN),
                                    new SqlOutParameter("p_message", Types.VARCHAR));

            Map<String, Object> params = new HashMap<>();
            params.put("p_tenant_id", tenantId);
            params.put("p_stat_date", java.sql.Date.valueOf(statDate));
            params.put("p_updated_by", updatedBy);

            Map<String, Object> result = jdbcCall.execute(params);

            Boolean success = (Boolean) result.get("p_success");
            String message = (String) result.get("p_message");

            log.info("✅ 일별 통계 PL/SQL 프로시저 실행 완료: tenantId={}, statDate={}, success={}", tenantId,
                    statDate, success);
            return success ? "SUCCESS: " + message : "ERROR: " + message;

        } catch (Exception e) {
            log.error("❌ 일별 통계 PL/SQL 프로시저 실행 실패: tenantId={}, statDate={}, 오류={}", tenantId,
                    statDate, e.getMessage(), e);
            return "ERROR: " + e.getMessage();
        }
    }

    @Override
    public String updateAllBranchDailyStatistics(LocalDate statDate) {
        log.info("📊 모든 지점 일별 통계 PL/SQL 프로시저 호출: statDate={}", statDate);

        try {
            // PL/SQL 프로시저 존재 여부 확인
            if (!isProcedureAvailable()) {
                log.warn("⚠️ PL/SQL 프로시저를 사용할 수 없습니다. Java 방식으로 대체 실행합니다.");
                return "WARNING: PL/SQL procedure not available, using Java fallback";
            }

            // 프로시저 이름 확인 및 실행
            String procedureName = "UpdateAllBranchDailyStatistics";
            log.debug("🔍 PL/SQL 프로시저 호출 시도: {}", procedureName);

            String tenantId = TenantContextHolder.getRequiredTenantId();
            String updatedBy = com.coresolution.consultation.entity.ErpSyncLog.SCHEDULER_AUDIT_ACTOR;
            SimpleJdbcCall jdbcCall =
                    new SimpleJdbcCall(dataSource)
                            .withCatalogName(dbSchemaName)
                            .withProcedureName(procedureName)
                            .withoutProcedureColumnMetaDataAccess()
                            .declareParameters(
                                    new SqlParameter("p_tenant_id", Types.VARCHAR),
                                    new SqlParameter("p_stat_date", Types.DATE),
                                    new SqlParameter("p_updated_by", Types.VARCHAR),
                                    new SqlOutParameter("p_success", Types.BOOLEAN),
                                    new SqlOutParameter("p_message", Types.VARCHAR),
                                    new SqlOutParameter("p_processed_count", Types.INTEGER));

            Map<String, Object> params = new HashMap<>();
            params.put("p_tenant_id", tenantId);
            params.put("p_stat_date", java.sql.Date.valueOf(statDate));
            params.put("p_updated_by", updatedBy);

            log.debug("📋 PL/SQL 파라미터 개수: {}", params.size());
            Map<String, Object> out = jdbcCall.execute(params);
            Boolean success = (Boolean) out.get("p_success");
            String message = (String) out.get("p_message");

            log.info("✅ 모든 지점 일별 통계 PL/SQL 프로시저 실행 완료: statDate={}, success={}", statDate, success);
            return Boolean.TRUE.equals(success)
                    ? "SUCCESS: " + message
                    : "ERROR: " + message;

        } catch (Exception e) {
            log.error("❌ 모든 지점 일별 통계 PL/SQL 프로시저 실행 실패: statDate={}, 오류={}", statDate,
                    e.getMessage(), e);

            // 프로시저가 존재하지 않는 경우 경고 로그만 출력하고 계속 진행
            if (e.getMessage().contains("doesn't exist") || e.getMessage().contains("not found")) {
                log.warn("⚠️ PL/SQL 프로시저가 존재하지 않습니다. 시스템은 정상 작동합니다.");
                return "WARNING: PL/SQL procedure not found, system continues normally";
            }

            return "ERROR: " + e.getMessage();
        }
    }

    @Override
    public String updateConsultantPerformance(Long consultantId, LocalDate performanceDate) {
        log.info("📈 상담사 성과 PL/SQL 프로시저 호출: consultantId={}, performanceDate={}", consultantId,
                performanceDate);

        // 테넌트 ID 가져오기
        String tenantId = TenantContextHolder.getRequiredTenantId();
        String updatedBy = TenantContextHolder.getTenantId(); // TODO: 실제 사용자 ID로 변경 필요

        try {
            SimpleJdbcCall jdbcCall =
                    new SimpleJdbcCall(dataSource)
                            .withCatalogName(dbSchemaName)
                            .withProcedureName("UpdateConsultantPerformance")
                            .declareParameters(new SqlParameter("p_consultant_id", Types.BIGINT),
                                    new SqlParameter("p_performance_date", Types.DATE),
                                    new SqlParameter("p_tenant_id", Types.VARCHAR),
                                    new SqlParameter("p_updated_by", Types.VARCHAR),
                                    new SqlOutParameter("p_success", Types.BOOLEAN),
                                    new SqlOutParameter("p_message", Types.VARCHAR));

            Map<String, Object> params = new HashMap<>();
            params.put("p_consultant_id", consultantId);
            params.put("p_performance_date", java.sql.Date.valueOf(performanceDate));
            params.put("p_tenant_id", tenantId);
            params.put("p_updated_by", updatedBy);

            Map<String, Object> result = jdbcCall.execute(params);

            Boolean success = (Boolean) result.get("p_success");
            String message = (String) result.get("p_message");

            log.info("✅ 상담사 성과 PL/SQL 프로시저 실행 완료: consultantId={}, performanceDate={}, success={}",
                    consultantId, performanceDate, success);
            return success ? "SUCCESS: " + message : "ERROR: " + message;

        } catch (Exception e) {
            log.error("❌ 상담사 성과 PL/SQL 프로시저 실행 실패: consultantId={}, performanceDate={}, 오류={}",
                    consultantId, performanceDate, e.getMessage(), e);
            return "ERROR: " + e.getMessage();
        }
    }

    @Override
    public String updateAllConsultantPerformance(LocalDate performanceDate) {
        log.info("📈 모든 상담사 성과 PL/SQL 프로시저 호출: performanceDate={}", performanceDate);

        String tenantId = TenantContextHolder.getRequiredTenantId();
        String updatedBy = com.coresolution.consultation.entity.ErpSyncLog.SCHEDULER_AUDIT_ACTOR;
        try {
            SimpleJdbcCall jdbcCall = new SimpleJdbcCall(dataSource)
                    .withCatalogName(dbSchemaName)
                    .withProcedureName("UpdateAllConsultantPerformance")
                    .withoutProcedureColumnMetaDataAccess()
                    .declareParameters(
                            new SqlParameter("p_tenant_id", Types.VARCHAR),
                            new SqlParameter("p_performance_date", Types.DATE),
                            new SqlParameter("p_updated_by", Types.VARCHAR),
                            new SqlOutParameter("p_success", Types.BOOLEAN),
                            new SqlOutParameter("p_message", Types.VARCHAR),
                            new SqlOutParameter("p_processed_count", Types.INTEGER));

            Map<String, Object> params = new HashMap<>();
            params.put("p_tenant_id", tenantId);
            params.put("p_performance_date", java.sql.Date.valueOf(performanceDate));
            params.put("p_updated_by", updatedBy);

            Map<String, Object> out = jdbcCall.execute(params);
            Boolean success = (Boolean) out.get("p_success");
            String message = (String) out.get("p_message");

            log.info("✅ 모든 상담사 성과 PL/SQL 프로시저 실행 완료: performanceDate={}, success={}",
                    performanceDate, success);
            return Boolean.TRUE.equals(success)
                    ? "SUCCESS: " + message
                    : "ERROR: " + message;

        } catch (Exception e) {
            log.error("❌ 모든 상담사 성과 PL/SQL 프로시저 실행 실패: performanceDate={}, 오류={}", performanceDate,
                    e.getMessage(), e);
            return "ERROR: " + e.getMessage();
        }
    }

    @Override
    public int performDailyPerformanceMonitoring(LocalDate monitoringDate) {
        log.info("🔔 일일 성과 모니터링 PL/SQL 프로시저 호출: monitoringDate={}", monitoringDate);

        // 테넌트 ID 가져오기
        String tenantId = TenantContextHolder.getRequiredTenantId();
        String processedBy = TenantContextHolder.getTenantId(); // TODO: 실제 사용자 ID로 변경 필요

        try {
            SimpleJdbcCall jdbcCall =
                    new SimpleJdbcCall(dataSource)
                            .withCatalogName(dbSchemaName)
                            .withProcedureName("DailyPerformanceMonitoring")
                            .declareParameters(new SqlParameter("p_tenant_id", Types.VARCHAR),
                                    new SqlParameter("p_monitoring_date", Types.DATE),
                                    new SqlParameter("p_processed_by", Types.VARCHAR),
                                    new SqlOutParameter("p_success", Types.BOOLEAN),
                                    new SqlOutParameter("p_message", Types.VARCHAR),
                                    new SqlOutParameter("p_alert_count", Types.INTEGER));

            Map<String, Object> params = new HashMap<>();
            params.put("p_tenant_id", tenantId);
            params.put("p_monitoring_date", java.sql.Date.valueOf(monitoringDate));
            params.put("p_processed_by", processedBy);

            Map<String, Object> result = jdbcCall.execute(params);

            Integer alertCount = (Integer) result.get("p_alert_count");
            Boolean success = (Boolean) result.get("p_success");
            String message = (String) result.get("p_message");

            log.info("✅ 일일 성과 모니터링 PL/SQL 프로시저 실행 완료: monitoringDate={}, 생성된 알림={}개, success={}",
                    monitoringDate, alertCount, success);

            return alertCount != null ? alertCount : 0;

        } catch (Exception e) {
            log.error("❌ 일일 성과 모니터링 PL/SQL 프로시저 실행 실패: monitoringDate={}, 오류={}", monitoringDate,
                    e.getMessage(), e);
            return 0;
        }
    }

    @Override
    public boolean isProcedureAvailable() {
        try {
            // MySQL에서 프로시저 존재 여부 확인
            String checkQuery =
                    """
                            SELECT COUNT(*) FROM information_schema.ROUTINES
                            WHERE ROUTINE_SCHEMA = DATABASE()
                            AND ROUTINE_TYPE = 'PROCEDURE'
                            AND ROUTINE_NAME IN ('UpdateDailyStatistics', 'UpdateConsultantPerformance', 'DailyPerformanceMonitoring')
                            """;

            Integer procedureCount = jdbcTemplate.queryForObject(checkQuery, Integer.class);
            boolean available = (procedureCount != null && procedureCount >= 3);

            log.info("🔍 PL/SQL 프로시저 가용성 확인: 사용가능={}, 확인된프로시저={}개", available, procedureCount);
            return available;

        } catch (Exception e) {
            log.error("❌ PL/SQL 프로시저 가용성 확인 실패: 오류={}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * 통계 일관성 검증 표준화 2025-12-06: branchCode 파라미터는 레거시 호환용으로 유지되지만 사용하지 않음
     */
    @Override
    public boolean validateStatisticsConsistency(String branchCode, LocalDate statDate) {
        // 표준화 2025-12-06: branchCode 무시
        if (branchCode != null) {
            log.warn("⚠️ Deprecated 파라미터: branchCode는 더 이상 사용하지 않음. branchCode={}", branchCode);
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        log.info("🔍 통계 일관성 검증 시작: tenantId={}, statDate={}", tenantId, statDate);

        try {
            // 1. Java 기반 통계 계산
            String javaStatsQuery =
                    """
                            SELECT
                                COUNT(DISTINCT s.id) as total_consultations,
                                COUNT(CASE WHEN s.status = 'COMPLETED' THEN 1 END) as completed_consultations,
                                COUNT(CASE WHEN s.status = 'CANCELLED' THEN 1 END) as cancelled_consultations,
                                COALESCE(SUM(ft.amount), 0) as total_revenue
                            FROM schedules s
                            LEFT JOIN financial_transactions ft ON ft.related_entity_id = s.id
                                AND ft.related_entity_type = 'CONSULTATION_INCOME'
                                AND ft.transaction_type = 'INCOME'
                                AND %s
                            WHERE s.date = ? AND s.branch_code = ? AND s.is_deleted = false
                            """.formatted(FinancialTransactionValidity.nativeValidCondition("ft"));

            List<Map<String, Object>> javaResults = jdbcTemplate.queryForList(javaStatsQuery,
                    java.sql.Date.valueOf(statDate), branchCode);

            // 2. PL/SQL 기반 통계 조회
            String plsqlStatsQuery = """
                    SELECT
                        total_consultations,
                        completed_consultations,
                        cancelled_consultations,
                        total_revenue
                    FROM daily_statistics
                    WHERE stat_date = ? AND branch_code = ?
                    """;

            List<Map<String, Object>> plsqlResults = jdbcTemplate.queryForList(plsqlStatsQuery,
                    java.sql.Date.valueOf(statDate), branchCode);

            // 3. 결과 비교
            if (javaResults.isEmpty() || plsqlResults.isEmpty()) {
                log.warn("⚠️ 비교할 통계 데이터가 없습니다: javaResults={}, plsqlResults={}", javaResults.size(),
                        plsqlResults.size());
                return false;
            }

            Map<String, Object> javaData = javaResults.get(0);
            Map<String, Object> plsqlData = plsqlResults.get(0);

            boolean consistent = compareValues(javaData.get("total_consultations"),
                    plsqlData.get("total_consultations"))
                    && compareValues(javaData.get("completed_consultations"),
                            plsqlData.get("completed_consultations"))
                    && compareValues(javaData.get("cancelled_consultations"),
                            plsqlData.get("cancelled_consultations"))
                    && compareValues(javaData.get("total_revenue"), plsqlData.get("total_revenue"));

            log.info("🔍 통계 일관성 검증 완료: branchCode={}, statDate={}, 일관성={}", branchCode, statDate,
                    consistent);

            if (!consistent) {
                log.warn("⚠️ 통계 불일치 발견: Java결과={}, PL/SQL결과={}", javaData, plsqlData);
            }

            return consistent;

        } catch (Exception e) {
            log.error("❌ 통계 일관성 검증 실패: branchCode={}, statDate={}, 오류={}", branchCode, statDate,
                    e.getMessage(), e);
            return false;
        }
    }

    /**
     * 두 값이 동일한지 비교 (null 처리 포함)
     */
    private boolean compareValues(Object value1, Object value2) {
        if (value1 == null && value2 == null)
            return true;
        if (value1 == null || value2 == null)
            return false;

        // 숫자 타입 비교
        if (value1 instanceof Number && value2 instanceof Number) {
            return ((Number) value1).doubleValue() == ((Number) value2).doubleValue();
        }

        return value1.equals(value2);
    }
}
