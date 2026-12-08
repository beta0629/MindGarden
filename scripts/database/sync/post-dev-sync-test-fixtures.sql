-- DEV ONLY — 운영→.dev D-1 복원 후 로그인 검증용 테스트 픽스처
-- 운영 DB WRITE 금지. prod-to-dev-daily.sh 후처리에서만 실행.
-- password 플레이스홀더는 스크립트가 env 해시로 치환한다(값 로그 금지).
-- 로그인 ID: admin@test.invalid / staff@test.invalid / consultant@test.invalid / client@test.invalid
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

-- 테넌트 없으면 no-op (경고용 SELECT 만)
SELECT CASE
    WHEN EXISTS (
        SELECT 1 FROM tenants
         WHERE tenant_id = 'tenant-incheon-counseling-001'
           AND IFNULL(is_deleted, 0) = 0
    ) THEN 'tenant-incheon-counseling-001 present — upsert test fixtures'
    ELSE 'WARN: tenant-incheon-counseling-001 absent — test fixtures no-op'
END AS mg_dev_fixture_tenant_status;

-- ADMIN
INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    'tenant-incheon-counseling-001',
    'devtest-admin-001',
    'admin@test.invalid',
    '[TEST] Admin',
    NULL,
    '__DEV_TEST_ADMIN_PW_HASH__',
    'ADMIN',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE EXISTS (
    SELECT 1 FROM tenants
     WHERE tenant_id = 'tenant-incheon-counseling-001'
       AND IFNULL(is_deleted, 0) = 0
)
ON DUPLICATE KEY UPDATE
    email = VALUES(email),
    name = VALUES(name),
    phone = VALUES(phone),
    password = VALUES(password),
    role = VALUES(role),
    is_active = VALUES(is_active),
    is_email_verified = VALUES(is_email_verified),
    is_social_account = VALUES(is_social_account),
    lifecycle_state = VALUES(lifecycle_state),
    is_deleted = VALUES(is_deleted),
    counseling_enabled = VALUES(counseling_enabled),
    updated_at = NOW();

-- STAFF
INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    'tenant-incheon-counseling-001',
    'devtest-staff-001',
    'staff@test.invalid',
    '[TEST] Staff',
    NULL,
    '__DEV_TEST_STAFF_PW_HASH__',
    'STAFF',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE EXISTS (
    SELECT 1 FROM tenants
     WHERE tenant_id = 'tenant-incheon-counseling-001'
       AND IFNULL(is_deleted, 0) = 0
)
ON DUPLICATE KEY UPDATE
    email = VALUES(email),
    name = VALUES(name),
    phone = VALUES(phone),
    password = VALUES(password),
    role = VALUES(role),
    is_active = VALUES(is_active),
    is_email_verified = VALUES(is_email_verified),
    is_social_account = VALUES(is_social_account),
    lifecycle_state = VALUES(lifecycle_state),
    is_deleted = VALUES(is_deleted),
    counseling_enabled = VALUES(counseling_enabled),
    updated_at = NOW();

-- CONSULTANT (users + consultants JOINED 자식)
INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    'tenant-incheon-counseling-001',
    'devtest-consultant-001',
    'consultant@test.invalid',
    '[TEST] Consultant',
    NULL,
    '__DEV_TEST_CONSULTANT_PW_HASH__',
    'CONSULTANT',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE EXISTS (
    SELECT 1 FROM tenants
     WHERE tenant_id = 'tenant-incheon-counseling-001'
       AND IFNULL(is_deleted, 0) = 0
)
ON DUPLICATE KEY UPDATE
    email = VALUES(email),
    name = VALUES(name),
    phone = VALUES(phone),
    password = VALUES(password),
    role = VALUES(role),
    is_active = VALUES(is_active),
    is_email_verified = VALUES(is_email_verified),
    is_social_account = VALUES(is_social_account),
    lifecycle_state = VALUES(lifecycle_state),
    is_deleted = VALUES(is_deleted),
    counseling_enabled = VALUES(counseling_enabled),
    updated_at = NOW();

INSERT INTO consultants (id, specialty)
SELECT u.id, 'DEV_TEST'
FROM users u
WHERE u.tenant_id = 'tenant-incheon-counseling-001'
  AND u.user_id = 'devtest-consultant-001'
  AND EXISTS (
      SELECT 1 FROM tenants
       WHERE tenant_id = 'tenant-incheon-counseling-001'
         AND IFNULL(is_deleted, 0) = 0
  )
ON DUPLICATE KEY UPDATE
    specialty = VALUES(specialty);

-- CLIENT (users + clients, PK=users.id)
INSERT INTO users (
    tenant_id, user_id, email, name, phone, password, role,
    is_active, is_email_verified, is_social_account, lifecycle_state,
    is_deleted, version, counseling_enabled, created_at, updated_at
)
SELECT
    'tenant-incheon-counseling-001',
    'devtest-client-001',
    'client@test.invalid',
    '[TEST] Client',
    NULL,
    '__DEV_TEST_CLIENT_PW_HASH__',
    'CLIENT',
    1, 1, 0, 'ACTIVE',
    0, 0, 0, NOW(), NOW()
FROM DUAL
WHERE EXISTS (
    SELECT 1 FROM tenants
     WHERE tenant_id = 'tenant-incheon-counseling-001'
       AND IFNULL(is_deleted, 0) = 0
)
ON DUPLICATE KEY UPDATE
    email = VALUES(email),
    name = VALUES(name),
    phone = VALUES(phone),
    password = VALUES(password),
    role = VALUES(role),
    is_active = VALUES(is_active),
    is_email_verified = VALUES(is_email_verified),
    is_social_account = VALUES(is_social_account),
    lifecycle_state = VALUES(lifecycle_state),
    is_deleted = VALUES(is_deleted),
    counseling_enabled = VALUES(counseling_enabled),
    updated_at = NOW();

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
WHERE u.tenant_id = 'tenant-incheon-counseling-001'
  AND u.user_id = 'devtest-client-001'
  AND EXISTS (
      SELECT 1 FROM tenants
       WHERE tenant_id = 'tenant-incheon-counseling-001'
         AND IFNULL(is_deleted, 0) = 0
  )
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    email = VALUES(email),
    phone = VALUES(phone),
    engagement_type = VALUES(engagement_type),
    is_deleted = VALUES(is_deleted),
    updated_at = NOW();
