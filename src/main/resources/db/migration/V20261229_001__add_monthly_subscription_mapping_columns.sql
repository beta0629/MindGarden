-- =============================================================================
-- 월 정액 패키지 (Phase A) — 매핑 이용 기간·소멸 회기·이전 매핑, 일정 취소 구분·보충 대상 컬럼 추가
--
-- 호환성:
--   - 모두 ADD COLUMN NULL. 기존 행은 NULL 그대로이며 데이터 UPDATE/DELETE·백필 없음.
--   - usage_type NULL = 기존 회기권(SESSION_PASS 와 동등), cancellation_category NULL = 구분 미기록.
--     기존 취소 사유 문자열로 구분을 추정해 채우지 않는다.
--   - transferred_from_mapping_id 도 기존 행은 NULL 이다. notes 문자열에서 옮겨 채우지 않는다.
-- 멱등 패턴: INFORMATION_SCHEMA 가드. 재실행 NO-OP.
-- 롤백: 컬럼 미인지 구버전 코드는 영향 없음 (컬럼·인덱스를 남겨 두어도 된다).
-- =============================================================================

DROP PROCEDURE IF EXISTS AddColumnIfNotExists;
DROP PROCEDURE IF EXISTS CreateIndexIfNotExists;

DELIMITER $$

CREATE PROCEDURE AddColumnIfNotExists(
    IN tableName VARCHAR(255),
    IN columnName VARCHAR(255),
    IN columnDefinition VARCHAR(1000)
)
BEGIN
    DECLARE columnExists INT DEFAULT 0;

    SELECT COUNT(*) INTO columnExists
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = tableName
      AND column_name = columnName;

    IF columnExists = 0 THEN
        SET @sql = CONCAT('ALTER TABLE ', tableName, ' ADD COLUMN ', columnName, ' ', columnDefinition);
        PREPARE stmt FROM @sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$

CREATE PROCEDURE CreateIndexIfNotExists(
    IN tableName VARCHAR(255),
    IN indexName VARCHAR(255),
    IN indexColumns VARCHAR(500)
)
BEGIN
    DECLARE indexExists INT DEFAULT 0;

    SELECT COUNT(*) INTO indexExists
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = tableName
      AND index_name = indexName;

    IF indexExists = 0 THEN
        SET @sql = CONCAT('CREATE INDEX ', indexName, ' ON ', tableName, '(', indexColumns, ')');
        PREPARE stmt FROM @sql;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$

DELIMITER ;

-- 1. consultant_client_mappings
CALL AddColumnIfNotExists('consultant_client_mappings', 'usage_type',
    'VARCHAR(32) NULL COMMENT ''이용 방식: SESSION_PASS / MONTHLY_SUBSCRIPTION. NULL=기존 회기권''');
CALL AddColumnIfNotExists('consultant_client_mappings', 'usage_period_start',
    'DATE NULL COMMENT ''월 정액 이용 시작일''');
CALL AddColumnIfNotExists('consultant_client_mappings', 'usage_period_end',
    'DATE NULL COMMENT ''월 정액 이용 종료일(포함)''');
CALL AddColumnIfNotExists('consultant_client_mappings', 'usage_period_anchor_day',
    'INT NULL COMMENT ''최초 이용 시작일의 일(1~31). 다음 기간에도 유지''');
CALL AddColumnIfNotExists('consultant_client_mappings', 'consultation_weekday',
    'INT NULL COMMENT ''상담 요일 ISO 1=월 .. 7=일''');
CALL AddColumnIfNotExists('consultant_client_mappings', 'expired_sessions',
    'INT NULL DEFAULT NULL COMMENT ''기간 만료로 소멸한 회기 수(사용 회기와 구분). NULL=소멸 처리 없음''');
CALL AddColumnIfNotExists('consultant_client_mappings', 'transferred_from_mapping_id',
    'BIGINT NULL COMMENT ''상담사 변경으로 이어받은 이전 매핑 ID. NULL=이전 없음 또는 미기록''');

-- 2. schedules
CALL AddColumnIfNotExists('schedules', 'cancellation_category',
    'VARCHAR(32) NULL COMMENT ''취소 구분: CENTER / CLIENT / OTHER. NULL=미기록''');
CALL AddColumnIfNotExists('schedules', 'replacement_for_schedule_id',
    'BIGINT NULL COMMENT ''월 정액 보충 예약이 대신하는 센터 사정 취소 일정 ID. NULL=일반 예약''');

-- 3. 기간 만료 배치 조회용
CALL CreateIndexIfNotExists('consultant_client_mappings', 'idx_mapping_tenant_usage_period_status',
    'tenant_id, usage_type, usage_period_end, status');

-- 4. 상담사 변경 뒤 이어진 매핑 조회용
CALL CreateIndexIfNotExists('consultant_client_mappings', 'idx_mapping_tenant_transferred_from',
    'tenant_id, transferred_from_mapping_id');

DROP PROCEDURE IF EXISTS AddColumnIfNotExists;
DROP PROCEDURE IF EXISTS CreateIndexIfNotExists;
