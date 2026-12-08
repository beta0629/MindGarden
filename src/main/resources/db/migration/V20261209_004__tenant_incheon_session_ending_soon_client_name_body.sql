-- =============================================================================
-- 인천 테넌트 SESSION_ENDING_SOON — 단일 본문 + clientName 변수
-- =============================================================================
-- 범위:
--   tenant_id = 'tenant-incheon-counseling-001'
--   AND code_group = 'SMS_TEMPLATE'
--   AND code_value = 'SESSION_ENDING_SOON'
-- 글로벌(tenant_id IS NULL) 불변. 실발송 없음.
--
-- 본문: REPLACE 연쇄 대신 단일 SET (구 단문+신 장문 꼬임 방지).
-- variables: clientName 멱등 추가(consultantSlashDisplay 유지).
-- =============================================================================

UPDATE common_codes
SET code_label = CONCAT(
        '안녕하세요 {{clientName}}님',
        CHAR(10), CHAR(10),
        '이번 패키지의 마지막 1회기가 남았습니다. ({{consultantSlashDisplay}})',
        CHAR(10),
        '남은 상담을 통해 좋은 마무리가 되시기를 바랍니다.',
        CHAR(10),
        '이후 상담이 필요하시면 {{consultantSlashDisplay}}님과 상의하여 주세요.'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON'
  AND (
      code_label IS NULL
      OR code_label NOT LIKE '안녕하세요 {{clientName}}님%'
      OR code_label NOT LIKE '%{{consultantSlashDisplay}}님과 상의하여 주세요.'
  );

-- extra_data.variables 에 clientName 멱등 추가
UPDATE common_codes
SET extra_data = JSON_SET(
        COALESCE(extra_data, JSON_OBJECT()),
        '$.variables',
        JSON_ARRAY_APPEND(
            COALESCE(JSON_EXTRACT(extra_data, '$.variables'), JSON_ARRAY()),
            '$',
            'clientName'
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
              JSON_QUOTE('clientName')
          )
      )
  );
