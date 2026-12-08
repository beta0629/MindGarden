-- OPS_SYSTEM_CONFIG: Domain-2 PG test-mode / webhook-secret / portone-client-config
-- ADMIN 전용 (CatalogPermissionEvaluator AdminOnly 단락). STAFF/CONSULTANT/CLIENT role_permissions 시드 없음.
-- ADMIN 은 isAdmin 단락으로 통과하므로 role_permissions 시드 불필요.

INSERT INTO permissions (permission_code, permission_name, permission_description, category, is_active, created_at, updated_at)
SELECT 'OPS_SYSTEM_CONFIG', 'OPS 시스템 설정', 'PG 테스트모드·웹훅 시크릿·포트원 클라이언트 설정 등 ADMIN 전용 OPS 시스템 설정', 'SYSTEM', TRUE, NOW(), NOW()
FROM (SELECT 1) t
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE permission_code = 'OPS_SYSTEM_CONFIG');
