-- STAFF 매핑·통계 조회 권한(MAPPING_VIEW, STATISTICS_VIEW) baseline 시드
-- ClientPathAccessGuard.requireTenantManagerForRead 는 STAFF 허용이나,
-- PermissionCheckUtils(MAPPING_VIEW/STATISTICS_VIEW) 시드가 없으면 GET 403.
-- tenant_id NULL = baseline (V20261208_001 tenant_scope_key 정합)
-- 멱등: permissions/role_permissions 없으면 INSERT, 비활성이면 재활성화. 하드코딩 tenant id 없음.

INSERT INTO permissions (permission_code, permission_name, permission_description, category, is_active, created_at, updated_at)
SELECT 'MAPPING_VIEW', '매핑 조회', '매핑 조회 권한', 'MAPPING', TRUE, NOW(), NOW()
FROM (SELECT 1) t
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE permission_code = 'MAPPING_VIEW');

INSERT INTO permissions (permission_code, permission_name, permission_description, category, is_active, created_at, updated_at)
SELECT 'STATISTICS_VIEW', '통계 조회', '통계 조회 권한', 'STATISTICS', TRUE, NOW(), NOW()
FROM (SELECT 1) t
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE permission_code = 'STATISTICS_VIEW');

-- 기존 STAFF 행이 비활성이면 baseline만 재활성화 (tenant override는 의도적 비활성 유지)
UPDATE role_permissions
SET is_active = TRUE, updated_at = NOW()
WHERE role_name = 'STAFF'
  AND permission_code IN ('MAPPING_VIEW', 'STATISTICS_VIEW')
  AND (is_active = 0 OR is_active = FALSE)
  AND (tenant_id IS NULL OR tenant_id = '');

INSERT INTO role_permissions (role_name, permission_code, tenant_role_id, granted_by, granted_at, is_active, created_at, updated_at, tenant_id)
SELECT 'STAFF', 'MAPPING_VIEW', NULL, 'SYSTEM', NOW(), TRUE, NOW(), NOW(), NULL
FROM (SELECT 1) t
WHERE NOT EXISTS (
    SELECT 1 FROM role_permissions
    WHERE role_name = 'STAFF'
      AND permission_code = 'MAPPING_VIEW'
      AND (tenant_id IS NULL OR tenant_id = '')
);

INSERT INTO role_permissions (role_name, permission_code, tenant_role_id, granted_by, granted_at, is_active, created_at, updated_at, tenant_id)
SELECT 'STAFF', 'STATISTICS_VIEW', NULL, 'SYSTEM', NOW(), TRUE, NOW(), NOW(), NULL
FROM (SELECT 1) t
WHERE NOT EXISTS (
    SELECT 1 FROM role_permissions
    WHERE role_name = 'STAFF'
      AND permission_code = 'STATISTICS_VIEW'
      AND (tenant_id IS NULL OR tenant_id = '')
);
