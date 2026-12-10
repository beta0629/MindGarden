-- =============================================================================
-- SESSION_ENDING_SOON — 「마지막 1회기」→「{{remainingSessions}}회기」 정합 (멱등)
-- =============================================================================
-- 글로벌 본문은 V20261207_001 에서 이미 {{remainingSessions}} 사용.
-- 인천 오버라이드(V20261209_004) 본문의 하드코딩 「1회기」만 치환하고
-- variables 에 remainingSessions 멱등 추가. 알림 키·실발송 변경 없음.
-- =============================================================================

-- 1) 인천 본문: 마지막 1회기 → 마지막 {{remainingSessions}}회기
UPDATE common_codes
SET code_label = REPLACE(code_label, '마지막 1회기', '마지막 {{remainingSessions}}회기'),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON'
  AND code_label IS NOT NULL
  AND code_label LIKE '%마지막 1회기%';

-- 2) 인천 variables: remainingSessions 멱등 추가
UPDATE common_codes
SET extra_data = JSON_SET(
        COALESCE(extra_data, JSON_OBJECT()),
        '$.variables',
        JSON_ARRAY_APPEND(
            COALESCE(JSON_EXTRACT(extra_data, '$.variables'), JSON_ARRAY()),
            '$',
            'remainingSessions'
        )
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON'
  AND (extra_data IS NULL OR JSON_VALID(extra_data))
  AND (
      JSON_EXTRACT(COALESCE(extra_data, JSON_OBJECT()), '$.variables') IS NULL
      OR (
          JSON_TYPE(JSON_EXTRACT(extra_data, '$.variables')) = 'ARRAY'
          AND NOT JSON_CONTAINS(
              JSON_EXTRACT(extra_data, '$.variables'),
              JSON_QUOTE('remainingSessions')
          )
      )
  );

-- 3) 글로벌 본문: 이미 {{remainingSessions}} 이면 스킵 (멱등 가드)
UPDATE common_codes
SET code_label = REPLACE(code_label, '마지막 1회기', '마지막 {{remainingSessions}}회기'),
    updated_at = NOW()
WHERE tenant_id IS NULL
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON'
  AND code_label IS NOT NULL
  AND code_label LIKE '%마지막 1회기%'
  AND code_label NOT LIKE '%{{remainingSessions}}%';
