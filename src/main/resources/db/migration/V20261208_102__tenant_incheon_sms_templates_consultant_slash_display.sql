-- =============================================================================
-- 인천 테넌트 SMS_TEMPLATE — 하드코딩 접미사 → {{consultantSlashDisplay}} (11키 전체)
--
-- 배경:
--   • tenant_id = tenant-incheon-counseling-001 오버라이드 본문에
--     `{{consultantName}}/원장`, `{{consultantName}} 상담사`,
--     `{{consultantName}} 선생님`, `({{consultantName}} 선생님)`,
--     `{{consultantName}} 상담선생님과` 고정 접미사가 남아 있다.
--   • 글로벌 baseline(V20261208_101)과 동일하게 slash-display 자리표시자로 치환한다.
--
-- 정책 (오너 룰):
--   • 대상 테넌트·SMS_TEMPLATE·명시 code_value 11키 전부 UPDATE (INSERT 없음).
--   • code_label 본문의 exact literal 만 REPLACE — extra_data 미변경.
--   • CONSULTATION_CANCELLED 는 `{{consultantName}} 상담선생님과`
--     → `{{consultantSlashDisplay}}님과` (와/과 조사 회피, welcome #2010 과 동일 접근).
--   • 멱등: 구 literal 이 남아 있는 행만 LIKE 로 갱신 (재실행 시 no-op).
-- =============================================================================

-- ---------------------------------------------------------------------------
-- Group A — exact `{{consultantName}}/원장` → `{{consultantSlashDisplay}}`
-- ---------------------------------------------------------------------------

-- A1) CONSULTATION_CONFIRMED
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}}/원장',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CONSULTATION_CONFIRMED'
  AND code_label LIKE '%{{consultantName}}/원장%';

-- A2) RESERVATION_REMINDER_D2
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}}/원장',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_REMINDER_D2'
  AND code_label LIKE '%{{consultantName}}/원장%';

-- A3) RESERVATION_IMMEDIATE_SINGLE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}}/원장',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_IMMEDIATE_SINGLE'
  AND code_label LIKE '%{{consultantName}}/원장%';

-- A4) RESERVATION_IMMEDIATE_LATE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}}/원장',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_IMMEDIATE_LATE'
  AND code_label LIKE '%{{consultantName}}/원장%';

-- A5) INITIAL_GUIDE_OFFLINE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}}/원장',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'INITIAL_GUIDE_OFFLINE'
  AND code_label LIKE '%{{consultantName}}/원장%';

-- ---------------------------------------------------------------------------
-- Group B — exact `{{consultantName}} 상담사` → `{{consultantSlashDisplay}}`
-- ---------------------------------------------------------------------------

-- B1) PAYMENT_COMPLETED
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담사',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'PAYMENT_COMPLETED'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- B2) INITIAL_GUIDE_ONLINE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담사',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'INITIAL_GUIDE_ONLINE'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- ---------------------------------------------------------------------------
-- Group C — honorific / particle forms → {{consultantSlashDisplay}}
-- ---------------------------------------------------------------------------

-- C1) CONSULTATION_REMINDER — `{{consultantName}} 선생님` → `{{consultantSlashDisplay}}`
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 선생님',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CONSULTATION_REMINDER'
  AND code_label LIKE '%{{consultantName}} 선생님%';

-- C2) SCHEDULE_CHANGED — `{{consultantName}} 선생님` → `{{consultantSlashDisplay}}`
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 선생님',
        '{{consultantSlashDisplay}}'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SCHEDULE_CHANGED'
  AND code_label LIKE '%{{consultantName}} 선생님%';

-- C3) SESSION_ENDING_SOON — `({{consultantName}} 선생님)` → `({{consultantSlashDisplay}})`
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '({{consultantName}} 선생님)',
        '({{consultantSlashDisplay}})'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON'
  AND code_label LIKE '%({{consultantName}} 선생님)%';

-- C4) CONSULTATION_CANCELLED — `{{consultantName}} 상담선생님과` → `{{consultantSlashDisplay}}님과`
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담선생님과',
        '{{consultantSlashDisplay}}님과'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CONSULTATION_CANCELLED'
  AND code_label LIKE '%{{consultantName}} 상담선생님과%';
