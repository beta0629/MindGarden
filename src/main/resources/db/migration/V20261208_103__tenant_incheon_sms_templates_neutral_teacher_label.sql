-- =============================================================================
-- 인천 테넌트 SMS_TEMPLATE — 「선생님」라벨·잔여 호칭 → 중립/직함 자동 표시 (103)
--
-- 범위:
--   • tenant_id = tenant-incheon-counseling-001, code_group = SMS_TEMPLATE 만.
--   • UPDATE only (INSERT 없음). 글로벌 baseline 행은 대상 아님.
--   • code_label 본문 exact literal REPLACE — extra_data 미변경.
--
-- 배경 (102 이후 103이 필요한 이유):
--   • V20261208_102 는 괄호 안 `/원장` 등 접미사만 {{consultantSlashDisplay}} 로 치환했다.
--   • 라벨 접두 `상담선생님:` 과 SESSION_ENDING_SOON 의 잔여
--     `{{consultantName}} 선생님` 은 102 범위 밖이라 남아 있다.
--   • 오너 결정: 「선생님 문구도 직함 자동 표시로」
--     - `상담선생님:` → `담당:` (괄호·{{consultantSlashDisplay}} 유지)
--     - `{{consultantName}} 선생님` → `{{consultantSlashDisplay}}`
--       (괄호 안 형태 `({{consultantName}} 선생님)` 도 동일 부분문자열 REPLACE 로 처리)
--
-- 멱등:
--   • 구 literal 이 남아 있는 행만 LIKE 로 갱신 (재실행 시 no-op).
-- =============================================================================

-- ---------------------------------------------------------------------------
-- Group A — 라벨 `상담선생님:` → `담당:` (5키)
-- ---------------------------------------------------------------------------

-- A1) CONSULTATION_CONFIRMED
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '상담선생님:',
        '담당:'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CONSULTATION_CONFIRMED'
  AND code_label LIKE '%상담선생님:%';

-- A2) RESERVATION_REMINDER_D2
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '상담선생님:',
        '담당:'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_REMINDER_D2'
  AND code_label LIKE '%상담선생님:%';

-- A3) RESERVATION_IMMEDIATE_SINGLE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '상담선생님:',
        '담당:'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_IMMEDIATE_SINGLE'
  AND code_label LIKE '%상담선생님:%';

-- A4) RESERVATION_IMMEDIATE_LATE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '상담선생님:',
        '담당:'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_IMMEDIATE_LATE'
  AND code_label LIKE '%상담선생님:%';

-- A5) INITIAL_GUIDE_OFFLINE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '상담선생님:',
        '담당:'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'INITIAL_GUIDE_OFFLINE'
  AND code_label LIKE '%상담선생님:%';

-- ---------------------------------------------------------------------------
-- Group B — SESSION_ENDING_SOON 잔여 `{{consultantName}} 선생님`
--   → `{{consultantSlashDisplay}}`
--   (괄호형 `({{consultantName}} 선생님)` 도 동일 REPLACE 로 `({{consultantSlashDisplay}})` 가 됨)
-- ---------------------------------------------------------------------------

UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 선생님',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON'
  AND code_label LIKE '%{{consultantName}} 선생님%';
