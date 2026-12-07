-- =============================================================================
-- V20261207_001 — 회기 라이프사이클 알림 임계값 공통코드 + SESSION_ENDING_SOON SMS 변수화
-- ---------------------------------------------------------------------------
-- tip 기준: V20261202_001.
-- 배경:
--   SESSION_ENDING_SOON / SESSION_RENEW_PROMPT 가 예약(BOOKED) 차감 시점의
--   mapping.remainingSessions 로 조기 발송되던 문제. 이제 일정 COMPLETED afterCommit 에서
--   발송 직전 DB 실측(실제 남은 회기 = totalSessions - COMPLETED 일정 수)으로 판정한다.
-- 정책:
--   • 임계값은 공통코드 NOTIFICATION_BATCH_THRESHOLD (tenant_id NULL=코어, 테넌트 override 가능).
--     값은 extra_data.value 우선, 없으면 code_label. 코드에 기본값 없음(행 없으면 발송 skip).
--   • SMS_TEMPLATE SESSION_ENDING_SOON 본문의 「1회기」 하드코딩 제거 → {{remainingSessions}}.
-- 멱등성:
--   • INSERT 는 WHERE NOT EXISTS, UPDATE 는 동일 값 재실행 시 NO-OP, JSON_MERGE_PATCH 멱등.
--   • 기존 Flyway 파일은 수정하지 않는다.
-- @author MindGarden
-- @since 2026-12-07
-- =============================================================================

-- ---------------------------------------------------------------------------
-- 1) NOTIFICATION_BATCH_THRESHOLD 그룹 메타데이터
-- ---------------------------------------------------------------------------
INSERT INTO code_group_metadata (
    group_name, korean_name, code_type, category, description, icon, is_active, display_order
)
VALUES (
    'NOTIFICATION_BATCH_THRESHOLD',
    '알림 배치 임계값',
    'SYSTEM',
    'NOTIFICATION',
    '회기 라이프사이클 알림(SESSION_ENDING_SOON / SESSION_RENEW_PROMPT) 발송 임계값. extra_data.value 또는 code_label 정수',
    'bell',
    1,
    170
)
ON DUPLICATE KEY UPDATE
    korean_name = VALUES(korean_name),
    code_type = VALUES(code_type),
    description = VALUES(description),
    is_active = TRUE;

-- ---------------------------------------------------------------------------
-- 2) 임계값 코어 시드 (멱등)
-- ---------------------------------------------------------------------------
INSERT INTO common_codes (
    tenant_id, code_group, code_value, code_label, korean_name, code_description,
    extra_data, sort_order, is_active, created_at, updated_at, is_deleted, version
)
SELECT NULL, 'NOTIFICATION_BATCH_THRESHOLD', 'ENDING_SOON_REMAINING', '1', '회기 종료 예고 잔여 임계',
       'SESSION_ENDING_SOON 발송 조건: 실제 남은 회기(총 회기 - 완료 일정 수)가 이 값과 같을 때',
       '{"value":1}', 1, TRUE, NOW(), NOW(), FALSE, 0
WHERE NOT EXISTS (
    SELECT 1 FROM common_codes c
    WHERE c.tenant_id IS NULL
      AND c.code_group = 'NOTIFICATION_BATCH_THRESHOLD'
      AND c.code_value = 'ENDING_SOON_REMAINING'
);

INSERT INTO common_codes (
    tenant_id, code_group, code_value, code_label, korean_name, code_description,
    extra_data, sort_order, is_active, created_at, updated_at, is_deleted, version
)
SELECT NULL, 'NOTIFICATION_BATCH_THRESHOLD', 'ENDING_SOON_MIN_TOTAL', '3', '회기 종료 예고 최소 총 회기',
       'SESSION_ENDING_SOON 발송 조건: 패키지 총 회기가 이 값 이상일 때',
       '{"value":3}', 2, TRUE, NOW(), NOW(), FALSE, 0
WHERE NOT EXISTS (
    SELECT 1 FROM common_codes c
    WHERE c.tenant_id IS NULL
      AND c.code_group = 'NOTIFICATION_BATCH_THRESHOLD'
      AND c.code_value = 'ENDING_SOON_MIN_TOTAL'
);

INSERT INTO common_codes (
    tenant_id, code_group, code_value, code_label, korean_name, code_description,
    extra_data, sort_order, is_active, created_at, updated_at, is_deleted, version
)
SELECT NULL, 'NOTIFICATION_BATCH_THRESHOLD', 'RENEW_PROMPT_REMAINING', '0', '회기 갱신 유도 잔여 임계',
       'SESSION_RENEW_PROMPT 발송 조건: 실제 남은 회기(총 회기 - 완료 일정 수)가 이 값과 같을 때',
       '{"value":0}', 3, TRUE, NOW(), NOW(), FALSE, 0
WHERE NOT EXISTS (
    SELECT 1 FROM common_codes c
    WHERE c.tenant_id IS NULL
      AND c.code_group = 'NOTIFICATION_BATCH_THRESHOLD'
      AND c.code_value = 'RENEW_PROMPT_REMAINING'
);

-- ---------------------------------------------------------------------------
-- 3) SMS_TEMPLATE SESSION_ENDING_SOON — 본문 변수화 + variables/trigger (글로벌 행만)
-- ---------------------------------------------------------------------------
UPDATE common_codes
SET code_label = '패키지 마지막 {{remainingSessions}}회기가 남았습니다. ({{consultantName}} 상담사) 좋은 마무리 되시길 바랍니다.',
    code_description = 'BatchNotification SESSION_ENDING_SOON SMS 폴백 본문. remainingSessions 는 발송 직전 실측값(총 회기 - 완료 수).',
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY('remainingSessions', 'consultantName'),
            'trigger', '일정 완료(COMPLETED) 직후, 실제 남은 회기(총 회기 - 완료 수)가 임계값(NOTIFICATION_BATCH_THRESHOLD)과 같을 때'
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON';

-- ---------------------------------------------------------------------------
-- 4) ALIMTALK_BIZ_TEMPLATE_CODE SESSION_ENDING_SOON — trigger/variables 정합 (templateId=code_label 은 미변경)
-- ---------------------------------------------------------------------------
UPDATE common_codes
SET extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY('clientName', 'consultantName', 'remainingSessions'),
            'trigger', 'schedule completion event (actual remaining = NOTIFICATION_BATCH_THRESHOLD.ENDING_SOON_REMAINING)'
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'ALIMTALK_BIZ_TEMPLATE_CODE'
  AND code_value = 'SESSION_ENDING_SOON';
