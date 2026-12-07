-- 상담사 본인 급여 조회 권한(SALARY_VIEW_OWN) baseline 시드
-- ErpRestricted 아님 — CONSULTANT 에만 baseline 부여. ADMIN 은 DynamicPermissionService 단락으로 통과.
-- tenant_id NULL = baseline (V20261208_001 tenant_scope_key 정합)

INSERT INTO permissions (permission_code, permission_name, permission_description, category, is_active, created_at, updated_at)
SELECT 'SALARY_VIEW_OWN', '본인 급여 조회', '상담사 본인 급여 정산 조회 권한', 'SALARY', TRUE, NOW(), NOW()
FROM (SELECT 1) t
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE permission_code = 'SALARY_VIEW_OWN');

INSERT INTO role_permissions (role_name, permission_code, tenant_role_id, granted_by, granted_at, is_active, created_at, updated_at, tenant_id)
SELECT 'CONSULTANT', 'SALARY_VIEW_OWN', NULL, 'SYSTEM', NOW(), TRUE, NOW(), NOW(), NULL
FROM (SELECT 1) t
WHERE NOT EXISTS (
    SELECT 1 FROM role_permissions
    WHERE role_name = 'CONSULTANT'
      AND permission_code = 'SALARY_VIEW_OWN'
      AND (tenant_id IS NULL OR tenant_id = '')
);
