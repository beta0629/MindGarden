-- =============================================================================
-- SMS_TEMPLATE — 상담사 직함 하드코딩(` 상담사`) → {{consultantSlashDisplay}}
--
-- 배경:
--   • 예약/생애주기 SMS 본문에 `{{consultantName}} 상담사` 고정 접미사가 박혀 있었다.
--   • 직함은 users.professional_provider_type_code → 테넌트 PROFESSIONAL_PROVIDER_TYPE
--     공통코드 라벨에서 해석하고, 없으면 이름만 표시(trailing `/`·빈 괄호 금지).
--
-- 정책:
--   • 글로벌(tenant_id IS NULL) SMS_TEMPLATE 행만 UPDATE.
--   • SESSION_ENDING_SOON 본문은 운영 오버라이드 유지 — 변경하지 않는다.
--   • CLIENT_WELCOME_FIRST 는 와/과를 slash-display 뒤에 붙이지 않고 `{{consultantName}}님과` 사용.
--   • 멱등: 구 패턴(` 상담사` / welcome 중간 `{{consultantSlashDisplay}}와`)이 남아 있는 행만 갱신.
-- =============================================================================

-- B1) RESERVATION_REMINDER_D2
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '({{consultantName}} 상담사)',
        '({{consultantSlashDisplay}})'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'scheduleDate', 'scheduleTime'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_REMINDER_D2'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- B2) RESERVATION_IMMEDIATE_SINGLE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '({{consultantName}} 상담사)',
        '({{consultantSlashDisplay}})'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'scheduleDate', 'scheduleTime'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_IMMEDIATE_SINGLE'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- B3) RESERVATION_IMMEDIATE_LATE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '({{consultantName}} 상담사)',
        '({{consultantSlashDisplay}})'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'scheduleDate', 'scheduleTime'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'RESERVATION_IMMEDIATE_LATE'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- B6) CLIENT_WELCOME_FIRST — 조사(와/과)는 직함·slash 뒤에 붙이지 않음.
--     seed: `{{consultantName}} 상담사와` / 중간: `{{consultantSlashDisplay}}와`
--     → `{{consultantName}}님과` (님+과 고정). title vars 는 extra_data 에 유지.
UPDATE common_codes
SET code_label = CASE
        WHEN code_label LIKE '%{{consultantName}} 상담사와%' THEN REPLACE(
            code_label,
            '{{consultantName}} 상담사와',
            '{{consultantName}}님과'
        )
        WHEN code_label LIKE '%{{consultantSlashDisplay}}와%' THEN REPLACE(
            code_label,
            '{{consultantSlashDisplay}}와',
            '{{consultantName}}님과'
        )
        ELSE code_label
    END,
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'clientName', 'consultantName', 'consultantTitle',
                'consultantSlashDisplay', 'contactPhone'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CLIENT_WELCOME_FIRST'
  AND (
      code_label LIKE '%{{consultantName}} 상담사와%'
      OR code_label LIKE '%{{consultantSlashDisplay}}와%'
  );

-- B7) INITIAL_GUIDE_OFFLINE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '({{consultantName}} 상담사)',
        '({{consultantSlashDisplay}})'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'scheduleDate', 'scheduleTime', 'branchAddress'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'INITIAL_GUIDE_OFFLINE'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- B8) INITIAL_GUIDE_ONLINE
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '({{consultantName}} 상담사)',
        '({{consultantSlashDisplay}})'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'scheduleDate', 'scheduleTime', 'onlineLink'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'INITIAL_GUIDE_ONLINE'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- A1) CONSULTATION_CONFIRMED — `{{consultantName}} 상담사` → `{{consultantSlashDisplay}}`
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담사',
        '{{consultantSlashDisplay}}'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'consultationDate', 'consultationTime'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CONSULTATION_CONFIRMED'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- A2) CONSULTATION_REMINDER
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담사',
        '{{consultantSlashDisplay}}'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'consultationTime'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CONSULTATION_REMINDER'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- A3) CONSULTATION_CANCELLED
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담사',
        '{{consultantSlashDisplay}}'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'cancelledDateTime'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'CONSULTATION_CANCELLED'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- A5) SCHEDULE_CHANGED
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담사',
        '{{consultantSlashDisplay}}'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'consultantName', 'consultantTitle', 'consultantSlashDisplay',
                'oldDateTime', 'newDateTime'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SCHEDULE_CHANGED'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- A6) PAYMENT_COMPLETED — `/ {{consultantName}} 상담사.` → `/ {{consultantSlashDisplay}}.`
UPDATE common_codes
SET code_label = REPLACE(
        code_label,
        '{{consultantName}} 상담사',
        '{{consultantSlashDisplay}}'
    ),
    extra_data = JSON_MERGE_PATCH(
        COALESCE(extra_data, JSON_OBJECT()),
        JSON_OBJECT(
            'variables', JSON_ARRAY(
                'paymentAmount', 'packageName',
                'consultantName', 'consultantTitle', 'consultantSlashDisplay'
            )
        )
    ),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'PAYMENT_COMPLETED'
  AND code_label LIKE '%{{consultantName}} 상담사%';

-- SESSION_ENDING_SOON: 의도적으로 미변경 (운영 오버라이드 유지).
