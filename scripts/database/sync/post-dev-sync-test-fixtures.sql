-- DEV ONLY — 운영→.dev D-1 복원 후 로그인 검증용 테스트 픽스처
-- 운영 DB WRITE 금지. prod-to-dev-daily.sh 후처리에서만 실행.
-- password 플레이스홀더는 스크립트가 env 해시로 치환한다(값 로그 금지).
-- 로그인 ID: admin@test.invalid / staff@test.invalid / consultant@test.invalid / client@test.invalid
-- 소유권: user_id LIKE 'devtest-%' AND email LIKE '%@test.invalid' (name '[TEST]%' 권장).
-- 숫자 id 키·INSERT id 컬럼 금지. 비픽스처 충돌 시 WARN SELECT 후 skip(UPDATE 없음).
-- @author MindGarden
-- @since 2026-12-08

-- 운영 스키마명이면 존재하지 않는 테이블 SELECT 로 강제 실패.
-- MySQL 은 SIGNAL 을 prepared statement 로 실행할 수 없고,
-- IF(cond, (SELECT … missing), 1) 는 양 갈래를 평가해 DEV 에서도 깨지므로
-- 분기 문자열만 PREPARE 한 뒤 EXECUTE 한다.
SET @mg_dev_fixture_guard_sql := IF(
    DATABASE() IN ('mind_garden')
        OR DATABASE() LIKE 'mind_garden_legacy_%',
    'SELECT 1 FROM `__mg_refuse_prod_fixture_on_this_database__`',
    'SELECT ''post-dev-sync-test-fixtures: database guard ok'' AS msg'
);
PREPARE mg_dev_fixture_guard_stmt FROM @mg_dev_fixture_guard_sql;
EXECUTE mg_dev_fixture_guard_stmt;
DEALLOCATE PREPARE mg_dev_fixture_guard_stmt;

-- ERROR 1267 방지: MySQL 8 기본 collation_connection(utf8mb4_0900_ai_ci) 와
-- users 컬럼(utf8mb4_unicode_ci 등) 혼용을 막기 위해, information_schema 에서
-- 실제 컬럼 collation 을 조회한 뒤 SET NAMES 로 세션을 맞춘다.
-- (하드코딩 utf8mb4_unicode_ci 금지 — 스키마 실측 값만 사용)
SELECT COLLATION_NAME INTO @mg_fx_col_collation
  FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME = 'users'
   AND COLUMN_NAME = 'tenant_id'
 LIMIT 1;

SET @mg_fx_set_names_sql := IF(
  @mg_fx_col_collation IS NULL OR @mg_fx_col_collation = '',
  'SELECT ''WARN: users.tenant_id collation missing — SET NAMES skipped'' AS msg',
  CONCAT('SET NAMES utf8mb4 COLLATE ', @mg_fx_col_collation)
);
PREPARE mg_fx_set_names_stmt FROM @mg_fx_set_names_sql;
EXECUTE mg_fx_set_names_stmt;
DEALLOCATE PREPARE mg_fx_set_names_stmt;

-- 테넌트 없으면 no-op (경고용 SELECT 만)
SELECT CASE
    WHEN EXISTS (
        SELECT 1 FROM tenants
         WHERE tenant_id = 'tenant-incheon-counseling-001'
           AND IFNULL(is_deleted, 0) = 0
    ) THEN 'tenant-incheon-counseling-001 present — upsert test fixtures'
    ELSE 'WARN: tenant-incheon-counseling-001 absent — test fixtures no-op'
END AS mg_dev_fixture_tenant_status;

-- ---------------------------------------------------------------------------
-- ADMIN (devtest-admin-001)
-- ---------------------------------------------------------------------------
SET @fx_tenant := 'tenant-incheon-counseling-001';
SET @fx_user_id := 'devtest-admin-001';
SET @fx_existing_id := NULL;
SET @fx_existing_user_id := NULL;
SET @fx_existing_email := NULL;
SET @fx_existing_name := NULL;

SELECT u.id, u.user_id, u.email, u.name
  INTO @fx_existing_id, @fx_existing_user_id, @fx_existing_email, @fx_existing_name
  FROM users u
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = @fx_user_id
 LIMIT 1;

SELECT CASE
    WHEN @fx_existing_id IS NOT NULL
     AND NOT (
         @fx_existing_user_id LIKE 'devtest-%'
         AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
     )
    THEN CONCAT('WARN: skip fixture update — non-fixture collision for user_id=', @fx_user_id)
    ELSE CONCAT('fixture ownership check ok: ', @fx_user_id)
END AS mg_dev_fixture_ownership_admin;

INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    @fx_tenant,
    @fx_user_id,
    'admin@test.invalid',
    '[TEST] Admin',
    NULL,
    '__DEV_TEST_ADMIN_PW_HASH__',
    'ADMIN',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE @fx_existing_id IS NULL
  AND EXISTS (
      SELECT 1 FROM tenants
       WHERE tenant_id = @fx_tenant
         AND IFNULL(is_deleted, 0) = 0
  );

UPDATE users
   SET email = 'admin@test.invalid',
       name = '[TEST] Admin',
       phone = NULL,
       password = '__DEV_TEST_ADMIN_PW_HASH__',
       role = 'ADMIN',
       is_active = 1,
       is_email_verified = 1,
       is_social_account = 0,
       lifecycle_state = 'ACTIVE',
       is_deleted = 0,
       counseling_enabled = 0,
       updated_at = NOW()
 WHERE id = @fx_existing_id
   AND @fx_existing_id IS NOT NULL
   AND @fx_existing_user_id LIKE 'devtest-%'
   AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
   AND IFNULL(@fx_existing_name, '') LIKE '[TEST]%';

-- ---------------------------------------------------------------------------
-- STAFF (devtest-staff-001)
-- ---------------------------------------------------------------------------
SET @fx_user_id := 'devtest-staff-001';
SET @fx_existing_id := NULL;
SET @fx_existing_user_id := NULL;
SET @fx_existing_email := NULL;
SET @fx_existing_name := NULL;

SELECT u.id, u.user_id, u.email, u.name
  INTO @fx_existing_id, @fx_existing_user_id, @fx_existing_email, @fx_existing_name
  FROM users u
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = @fx_user_id
 LIMIT 1;

SELECT CASE
    WHEN @fx_existing_id IS NOT NULL
     AND NOT (
         @fx_existing_user_id LIKE 'devtest-%'
         AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
     )
    THEN CONCAT('WARN: skip fixture update — non-fixture collision for user_id=', @fx_user_id)
    ELSE CONCAT('fixture ownership check ok: ', @fx_user_id)
END AS mg_dev_fixture_ownership_staff;

INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    @fx_tenant,
    @fx_user_id,
    'staff@test.invalid',
    '[TEST] Staff',
    NULL,
    '__DEV_TEST_STAFF_PW_HASH__',
    'STAFF',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE @fx_existing_id IS NULL
  AND EXISTS (
      SELECT 1 FROM tenants
       WHERE tenant_id = @fx_tenant
         AND IFNULL(is_deleted, 0) = 0
  );

UPDATE users
   SET email = 'staff@test.invalid',
       name = '[TEST] Staff',
       phone = NULL,
       password = '__DEV_TEST_STAFF_PW_HASH__',
       role = 'STAFF',
       is_active = 1,
       is_email_verified = 1,
       is_social_account = 0,
       lifecycle_state = 'ACTIVE',
       is_deleted = 0,
       counseling_enabled = 0,
       updated_at = NOW()
 WHERE id = @fx_existing_id
   AND @fx_existing_id IS NOT NULL
   AND @fx_existing_user_id LIKE 'devtest-%'
   AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
   AND IFNULL(@fx_existing_name, '') LIKE '[TEST]%';

-- ---------------------------------------------------------------------------
-- CONSULTANT (devtest-consultant-001) + consultants child
-- ---------------------------------------------------------------------------
SET @fx_user_id := 'devtest-consultant-001';
SET @fx_existing_id := NULL;
SET @fx_existing_user_id := NULL;
SET @fx_existing_email := NULL;
SET @fx_existing_name := NULL;

SELECT u.id, u.user_id, u.email, u.name
  INTO @fx_existing_id, @fx_existing_user_id, @fx_existing_email, @fx_existing_name
  FROM users u
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = @fx_user_id
 LIMIT 1;

SELECT CASE
    WHEN @fx_existing_id IS NOT NULL
     AND NOT (
         @fx_existing_user_id LIKE 'devtest-%'
         AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
     )
    THEN CONCAT('WARN: skip fixture update — non-fixture collision for user_id=', @fx_user_id)
    ELSE CONCAT('fixture ownership check ok: ', @fx_user_id)
END AS mg_dev_fixture_ownership_consultant;

INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    @fx_tenant,
    @fx_user_id,
    'consultant@test.invalid',
    '[TEST] Consultant',
    NULL,
    '__DEV_TEST_CONSULTANT_PW_HASH__',
    'CONSULTANT',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE @fx_existing_id IS NULL
  AND EXISTS (
      SELECT 1 FROM tenants
       WHERE tenant_id = @fx_tenant
         AND IFNULL(is_deleted, 0) = 0
  );

UPDATE users
   SET email = 'consultant@test.invalid',
       name = '[TEST] Consultant',
       phone = NULL,
       password = '__DEV_TEST_CONSULTANT_PW_HASH__',
       role = 'CONSULTANT',
       is_active = 1,
       is_email_verified = 1,
       is_social_account = 0,
       lifecycle_state = 'ACTIVE',
       is_deleted = 0,
       counseling_enabled = 0,
       updated_at = NOW()
 WHERE id = @fx_existing_id
   AND @fx_existing_id IS NOT NULL
   AND @fx_existing_user_id LIKE 'devtest-%'
   AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
   AND IFNULL(@fx_existing_name, '') LIKE '[TEST]%';

-- 자식: 부모 픽스처 소유일 때만 (JOINED PK = users.id, 하드코딩 id 금지)
INSERT INTO consultants (id, specialty)
SELECT u.id, 'DEV_TEST'
  FROM users u
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = 'devtest-consultant-001'
   AND u.user_id LIKE 'devtest-%'
   AND IFNULL(u.email, '') LIKE '%@test.invalid'
   AND IFNULL(u.name, '') LIKE '[TEST]%'
   AND EXISTS (
       SELECT 1 FROM tenants
        WHERE tenant_id = @fx_tenant
          AND IFNULL(is_deleted, 0) = 0
   )
   AND NOT EXISTS (
       SELECT 1 FROM consultants c WHERE c.id = u.id
   );

UPDATE consultants c
  INNER JOIN users u ON u.id = c.id
   SET c.specialty = 'DEV_TEST'
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = 'devtest-consultant-001'
   AND u.user_id LIKE 'devtest-%'
   AND IFNULL(u.email, '') LIKE '%@test.invalid'
   AND IFNULL(u.name, '') LIKE '[TEST]%';

-- ---------------------------------------------------------------------------
-- CLIENT (devtest-client-001) + clients child
-- ---------------------------------------------------------------------------
SET @fx_user_id := 'devtest-client-001';
SET @fx_existing_id := NULL;
SET @fx_existing_user_id := NULL;
SET @fx_existing_email := NULL;
SET @fx_existing_name := NULL;

SELECT u.id, u.user_id, u.email, u.name
  INTO @fx_existing_id, @fx_existing_user_id, @fx_existing_email, @fx_existing_name
  FROM users u
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = @fx_user_id
 LIMIT 1;

SELECT CASE
    WHEN @fx_existing_id IS NOT NULL
     AND NOT (
         @fx_existing_user_id LIKE 'devtest-%'
         AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
     )
    THEN CONCAT('WARN: skip fixture update — non-fixture collision for user_id=', @fx_user_id)
    ELSE CONCAT('fixture ownership check ok: ', @fx_user_id)
END AS mg_dev_fixture_ownership_client;

INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    @fx_tenant,
    @fx_user_id,
    'client@test.invalid',
    '[TEST] Client',
    NULL,
    '__DEV_TEST_CLIENT_PW_HASH__',
    'CLIENT',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE @fx_existing_id IS NULL
  AND EXISTS (
      SELECT 1 FROM tenants
       WHERE tenant_id = @fx_tenant
         AND IFNULL(is_deleted, 0) = 0
  );

UPDATE users
   SET email = 'client@test.invalid',
       name = '[TEST] Client',
       phone = NULL,
       password = '__DEV_TEST_CLIENT_PW_HASH__',
       role = 'CLIENT',
       is_active = 1,
       is_email_verified = 1,
       is_social_account = 0,
       lifecycle_state = 'ACTIVE',
       is_deleted = 0,
       counseling_enabled = 0,
       updated_at = NOW()
 WHERE id = @fx_existing_id
   AND @fx_existing_id IS NOT NULL
   AND @fx_existing_user_id LIKE 'devtest-%'
   AND IFNULL(@fx_existing_email, '') LIKE '%@test.invalid'
   AND IFNULL(@fx_existing_name, '') LIKE '[TEST]%';

INSERT INTO clients (
    id, tenant_id, name, email, phone,
    engagement_type, is_deleted, version, created_at, updated_at
)
SELECT
    u.id,
    u.tenant_id,
    u.name,
    u.email,
    NULL,
    'SESSION_TICKET',
    0,
    0,
    NOW(),
    NOW()
  FROM users u
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = 'devtest-client-001'
   AND u.user_id LIKE 'devtest-%'
   AND IFNULL(u.email, '') LIKE '%@test.invalid'
   AND IFNULL(u.name, '') LIKE '[TEST]%'
   AND EXISTS (
       SELECT 1 FROM tenants
        WHERE tenant_id = @fx_tenant
          AND IFNULL(is_deleted, 0) = 0
   )
   AND NOT EXISTS (
       SELECT 1 FROM clients c WHERE c.id = u.id
   );

UPDATE clients c
  INNER JOIN users u ON u.id = c.id
   SET c.name = u.name,
       c.email = u.email,
       c.phone = NULL,
       c.engagement_type = 'SESSION_TICKET',
       c.is_deleted = 0,
       c.updated_at = NOW()
 WHERE u.tenant_id = @fx_tenant
   AND u.user_id = 'devtest-client-001'
   AND u.user_id LIKE 'devtest-%'
   AND IFNULL(u.email, '') LIKE '%@test.invalid'
   AND IFNULL(u.name, '') LIKE '[TEST]%';
