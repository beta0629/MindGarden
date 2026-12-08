-- =============================================================================
-- 인천 테넌트 SMS_TEMPLATE — SESSION_ENDING_SOON extra_data.variables 에
-- consultantSlashDisplay 멱등 추가 (105)
--
-- 범위:
--   • tenant_id = tenant-incheon-counseling-001
--   • code_group = SMS_TEMPLATE
--   • code_value = SESSION_ENDING_SOON 만.
--   • UPDATE only (INSERT 없음). 글로벌 baseline 행은 대상 아님.
--
-- 배경 (#2016 V104):
--   • V104 는 code_label 치환과 11키 variables 병합을 수행했으나,
--     SmsTemplateServiceImpl.toAdminItem 이 글로벌 extra_data.variables 만 읽어
--     테넌트 오버라이드 variables 가 GET /admin/sms-templates 에 보이지 않았다.
--   • 본 마이그레이션은 SESSION_ENDING_SOON 테넌트 행 variables 를 재보장하고,
--     서비스 계층은 테넌트 variables 를 우선 반영하도록 수정한다.
--
-- 멱등:
--   • consultantSlashDisplay 미포함(또는 variables 없음) 행만 갱신.
-- =============================================================================

UPDATE common_codes
SET extra_data = JSON_SET(
        COALESCE(extra_data, JSON_OBJECT()),
        '$.variables',
        JSON_ARRAY_APPEND(
            COALESCE(JSON_EXTRACT(extra_data, '$.variables'), JSON_ARRAY()),
            '$',
            'consultantSlashDisplay'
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
              JSON_QUOTE('consultantSlashDisplay')
          )
      )
  );
