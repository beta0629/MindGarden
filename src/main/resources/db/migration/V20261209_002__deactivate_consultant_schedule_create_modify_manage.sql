-- =============================================================================
-- CONSULTANT role_permissions — CREATE/MODIFY_SCHEDULES·MANAGE_SCHEDULE 비활성
-- =============================================================================
-- 배경 (PR-F):
--   PermissionInitializationServiceImpl CONSULTANT 시드에서 CREATE_SCHEDULES·MODIFY_SCHEDULES 제거.
--   MANAGE_SCHEDULE 은 PermissionMatrix 시드에 있었으나 컨트롤러 @PreAuthorize 가드 참조 0.
--   원본 삭제 금지 — CONSULTANT 해당 3코드 행만 is_active=false.
--
-- 범위 WHERE:
--   role_name = 'CONSULTANT'
--   AND permission_code IN ('CREATE_SCHEDULES','MODIFY_SCHEDULES','MANAGE_SCHEDULE')
--   baseline 및 테넌트 override 모두.
-- =============================================================================

UPDATE role_permissions
SET is_active = FALSE,
    updated_at = NOW()
WHERE role_name = 'CONSULTANT'
  AND permission_code IN ('CREATE_SCHEDULES', 'MODIFY_SCHEDULES', 'MANAGE_SCHEDULE')
  AND (is_active IS NULL OR is_active = TRUE);
