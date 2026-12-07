-- =============================================================================
-- role_permissions: tenant_id 스코프 + tenant_scope_key 유니크
-- =============================================================================
-- baseline  = tenant_id IS NULL (전역 시드)
-- override  = tenant_id non-null (테넌트별 부여/회수)
--
-- D-1 sync: 본 마이그레이션은 권한 카탈로그/핫패스 테넌트 격리의 전제다.
-- money-domain(PR1) 어노테이션 전환 전에 운영에 먼저(또는 함께) 배포해야 한다.
-- 시드 데이터는 삭제하지 않는다.
-- =============================================================================

SET @dbname = DATABASE();

-- 1) tenant_id VARCHAR(100) NULL (멱등)
SET @preparedStatement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname
       AND TABLE_NAME = 'role_permissions'
       AND COLUMN_NAME = 'tenant_id') > 0,
    'SELECT 1',
    'ALTER TABLE role_permissions ADD COLUMN tenant_id VARCHAR(100) NULL COMMENT ''테넌트 ID (NULL=baseline, non-null=override)'' AFTER id'
));
PREPARE stmt FROM @preparedStatement;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) tenant_scope_key = IFNULL(tenant_id,'') STORED (멱등)
SET @preparedStatement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
     WHERE TABLE_SCHEMA = @dbname
       AND TABLE_NAME = 'role_permissions'
       AND COLUMN_NAME = 'tenant_scope_key') > 0,
    'SELECT 1',
    CONCAT(
        'ALTER TABLE role_permissions ADD COLUMN tenant_scope_key VARCHAR(100) ',
        'GENERATED ALWAYS AS (IFNULL(tenant_id, '''')) STORED ',
        'COMMENT ''유니크용 스코프 키 (baseline=빈문자)'''
    )
));
PREPARE stmt FROM @preparedStatement;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3) 레거시 (role_name, permission_code) 단독 유니크가 있으면 제거 (시드 유지)
--    Hibernate/수동으로 생성된 이름을 INFORMATION_SCHEMA 에서 탐색
SET @oldUk = (
    SELECT INDEX_NAME FROM INFORMATION_SCHEMA.STATISTICS
    WHERE TABLE_SCHEMA = @dbname
      AND TABLE_NAME = 'role_permissions'
      AND INDEX_NAME <> 'PRIMARY'
      AND NON_UNIQUE = 0
      AND INDEX_NAME <> 'uk_role_permissions_tenant_scope'
      AND COLUMN_NAME IN ('role_name', 'permission_code')
    GROUP BY INDEX_NAME
    HAVING COUNT(*) = 2
       AND SUM(COLUMN_NAME = 'role_name') = 1
       AND SUM(COLUMN_NAME = 'permission_code') = 1
       AND SUM(COLUMN_NAME IN ('role_name', 'permission_code')) = 2
    LIMIT 1
);

SET @preparedStatement = (SELECT IF(
    @oldUk IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE role_permissions DROP INDEX `', @oldUk, '`')
));
PREPARE stmt FROM @preparedStatement;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 4) UNIQUE (tenant_scope_key, role_name, permission_code) (멱등)
SET @preparedStatement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
     WHERE TABLE_SCHEMA = @dbname
       AND TABLE_NAME = 'role_permissions'
       AND INDEX_NAME = 'uk_role_permissions_tenant_scope') > 0,
    'SELECT 1',
    'CREATE UNIQUE INDEX uk_role_permissions_tenant_scope ON role_permissions (tenant_scope_key, role_name, permission_code)'
));
PREPARE stmt FROM @preparedStatement;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 조회 보조 인덱스 (멱등)
SET @preparedStatement = (SELECT IF(
    (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
     WHERE TABLE_SCHEMA = @dbname
       AND TABLE_NAME = 'role_permissions'
       AND INDEX_NAME = 'idx_role_permissions_tenant_role') > 0,
    'SELECT 1',
    'CREATE INDEX idx_role_permissions_tenant_role ON role_permissions (tenant_id, role_name)'
));
PREPARE stmt FROM @preparedStatement;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
