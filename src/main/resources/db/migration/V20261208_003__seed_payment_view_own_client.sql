-- 내담자 본인 결제 조회 권한(PAYMENT_VIEW_OWN) baseline 시드
-- ErpRestricted 아님 — CLIENT 에만 baseline 부여. ADMIN 은 DynamicPermissionService 단락으로 통과.
-- tenant_id NULL = baseline (V20261208_001 tenant_scope_key 정합)
--
-- prod-first: 운영 반영 시 본 시드가 CLIENT role_permissions 에 없으면 내담자 결제 조회·검증이 403 이 된다.
-- 배포 전 운영 DB에서 permissions/role_permissions 존재 여부를 확인한다.

INSERT INTO permissions (permission_code, permission_name, permission_description, category, is_active, created_at, updated_at)
SELECT 'PAYMENT_VIEW_OWN', '본인 결제 조회', '내담자 본인 결제 단건·목록·검증 권한', 'PAYMENT', TRUE, NOW(), NOW()
FROM (SELECT 1) t
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE permission_code = 'PAYMENT_VIEW_OWN');

INSERT INTO role_permissions (role_name, permission_code, tenant_role_id, granted_by, granted_at, is_active, created_at, updated_at, tenant_id)
SELECT 'CLIENT', 'PAYMENT_VIEW_OWN', NULL, 'SYSTEM', NOW(), TRUE, NOW(), NOW(), NULL
FROM (SELECT 1) t
WHERE NOT EXISTS (
    SELECT 1 FROM role_permissions
    WHERE role_name = 'CLIENT'
      AND permission_code = 'PAYMENT_VIEW_OWN'
      AND (tenant_id IS NULL OR tenant_id = '')
);
