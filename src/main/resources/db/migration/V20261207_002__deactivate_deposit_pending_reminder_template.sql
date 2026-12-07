-- =============================================================================
-- V20261207_002 — DEPOSIT_PENDING_REMINDER 템플릿 비활성화
-- ---------------------------------------------------------------------------
-- 배경: NotificationService.sendDepositPendingReminder(호출처 0)와 NotificationType.DEPOSIT_PENDING_REMINDER
--       를 코드에서 삭제했다. 더 이상 발송 경로가 없으므로 SMS_TEMPLATE / ALIMTALK_BIZ_TEMPLATE_CODE 행을
--       비활성화한다. 행 삭제는 하지 않는다(이력·롤백 용이). 기존 Flyway 파일은 수정하지 않는다.
-- 멱등성: 같은 값 재실행 시 NO-OP. 글로벌·테넌트 override 모두 대상(코드 값 기준).
-- @author MindGarden
-- @since 2026-12-07
-- =============================================================================

UPDATE common_codes
SET is_active = FALSE,
    updated_at = NOW()
WHERE code_group IN ('SMS_TEMPLATE', 'ALIMTALK_BIZ_TEMPLATE_CODE')
  AND code_value = 'DEPOSIT_PENDING_REMINDER'
  AND is_active = TRUE;
