-- =============================================================================
-- STAFF(및 비관리자) role_permissions — SYSTEM_NOTIFICATION_MANAGE is_active=false
-- =============================================================================
-- 배경 (PR-F):
--   SYSTEM_NOTIFICATION_MANAGE 는 AdminOnlyCatalogPermissions. 비관리자 시드/부여는
--   집행과 표시 모두 fail-closed. 원본 행 삭제 금지 — 테넌트 스코프 포함 is_active=false.
--
-- 범위 WHERE:
--   role_name IN ('STAFF','CONSULTANT','CLIENT')  -- 비관리자
--   AND permission_code = 'SYSTEM_NOTIFICATION_MANAGE'
--   baseline(tenant_id IS NULL) 및 테넌트 override 모두.
--
-- 멱등: 이미 is_active=false 이면 영향 없음(조건에 is_active=TRUE 포함).
-- =============================================================================

UPDATE role_permissions
SET is_active = FALSE,
    updated_at = NOW()
WHERE permission_code = 'SYSTEM_NOTIFICATION_MANAGE'
  AND role_name IN ('STAFF', 'CONSULTANT', 'CLIENT')
  AND (is_active IS NULL OR is_active = TRUE);
