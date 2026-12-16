-- 패키지 회기 상담사 배분(추가 전용).
-- 기존 consultant_client_mappings·schedules 행은 바꾸지 않는다. 배분 행이 없는 패키지는 기존 동작 그대로.
-- 상담사별 사용 회기는 저장하지 않고 일정(mapping_id + consultant_id, updated_at 이후)에서 파생한다.
-- @author CoreSolution
-- @since 2026-12-16

CREATE TABLE IF NOT EXISTS package_session_allocations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(36) NOT NULL,
    mapping_id BIGINT NOT NULL COMMENT 'consultant_client_mappings.id (원 패키지)',
    consultant_id BIGINT NOT NULL COMMENT '배분받은 상담사 users.id',
    assigned_sessions INT NOT NULL DEFAULT 0 COMMENT '배분 저장 시점 잔여 기준 배정 회기',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '배분 저장 시각. 이후 일정만 상담사 사용 회기로 집계',
    is_deleted TINYINT(1) NOT NULL DEFAULT 0,
    UNIQUE KEY uk_psa_tenant_mapping_consultant (tenant_id, mapping_id, consultant_id),
    KEY idx_psa_tenant_consultant (tenant_id, consultant_id, is_deleted),
    KEY idx_psa_tenant_mapping (tenant_id, mapping_id, is_deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
COMMENT='패키지 회기 상담사별 배분. 정산은 schedules.consultant_id COMPLETED 기준(변경 없음)';
