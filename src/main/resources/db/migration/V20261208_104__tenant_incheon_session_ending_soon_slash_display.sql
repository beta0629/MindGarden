-- =============================================================================
-- 인천 테넌트 SMS_TEMPLATE — SESSION_ENDING_SOON 「담당 선생님과 상의하여」 등
-- 잔여 「선생님」 리터럴 → {{consultantSlashDisplay}} (104)
--
-- 범위:
--   • tenant_id = tenant-incheon-counseling-001, code_group = SMS_TEMPLATE 만.
--   • UPDATE only (INSERT 없음). 글로벌 baseline 행은 대상 아님.
--   • 마인드가든(인천) 오버라이드 11키 전체(102·103 과 동일 목록).
--
-- 배경 (103 이후 104가 필요한 이유):
--   • 102·103 은 `{{consultantName}} 선생님`·`상담선생님:` 등 이름 결합형만 치환했다.
--   • SESSION_ENDING_SOON 본문의 「담당 선생님과 상의하여 …」처럼 이름 없이 쓰인
--     「선생님」 호칭은 범위 밖이라 남아 있다.
--
-- 치환 규칙:
--   • ConsultantTitleFormatter.formatSlashDisplay 는 `이름/직함`(예: 홍길동/원장)만 반환하고
--     조사를 붙이지 않는다. 102 와 동일하게 와/과 회피를 위해 `님과` 고정 사용.
--       `담당 선생님과 상의하여` → `{{consultantSlashDisplay}}님과 상의하여`
--   • 이름 결합형은 102·103 규칙과 같게 `{{consultantSlashDisplay}}` (님 없이) 로 정리.
--     단, 바로 뒤에 과/께 가 오면 `{{consultantSlashDisplay}}님과`/`님께` (조사 직결 금지).
--     먼저 이름 결합형을 `{{consultantSlashDisplay}} 선생님` 으로 정규화한 뒤 조사별로 치환한다.
--   • 라벨 `상담선생님:` 은 103 과 같게 `담당:`.
--   • 나머지 단독 「선생님」 은 `{{consultantSlashDisplay}}님` 으로 정리해 11키 전체
--     「선생님」 리터럴 0 을 보장한다.
--   • extra_data.variables 에 consultantSlashDisplay 가 없으면 배열 끝에 추가(JSON 병합).
--
-- 멱등:
--   • 본문은 `LIKE '%선생님%'` 행만 갱신 → 1회 실행 후 재실행 시 no-op.
--   • variables 는 consultantSlashDisplay 미포함 행만 갱신.
-- =============================================================================

-- ---------------------------------------------------------------------------
-- Step 1 — SESSION_ENDING_SOON: 「담당 선생님과/께/이/의」 → `{{consultantSlashDisplay}}님…`
-- ---------------------------------------------------------------------------

UPDATE common_codes
SET code_label = REPLACE(
        REPLACE(
            REPLACE(
                code_label,
                '담당 선생님과 상의하여',
                '{{consultantSlashDisplay}}님과 상의하여'
            ),
            '담당 선생님과',
            '{{consultantSlashDisplay}}님과'
        ),
        '담당선생님과',
        '{{consultantSlashDisplay}}님과'
    ),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value = 'SESSION_ENDING_SOON'
  AND code_label LIKE '%선생님%';

-- ---------------------------------------------------------------------------
-- Step 2 — 11키 잔여 「선생님」 일괄 정리 (안쪽 REPLACE 부터 적용: 긴 패턴 우선)
-- ---------------------------------------------------------------------------

UPDATE common_codes
SET code_label =
    REPLACE(                                                           -- 13) 단독 선생님
    REPLACE(                                                           -- 12) 상담선생님
    REPLACE(                                                           -- 11) 상담 선생님
    REPLACE(                                                           -- 10) 담당선생님
    REPLACE(                                                           --  9) 담당 선생님
    REPLACE(                                                           --  8) 라벨 상담선생님:
    REPLACE(                                                           --  7) slash 선생님 → slash
    REPLACE(                                                           --  6) slash 선생님께 → 님께
    REPLACE(                                                           --  5) slash 선생님과 → 님과
    REPLACE(                                                           --  4) 정규화: slash선생님
    REPLACE(                                                           --  3) 정규화: 이름선생님
    REPLACE(                                                           --  2) 정규화: 이름 선생님
    REPLACE(                                                           --  1) 정규화: 이름 상담선생님
        code_label,
        '{{consultantName}} 상담선생님', '{{consultantSlashDisplay}} 선생님'),
        '{{consultantName}} 선생님', '{{consultantSlashDisplay}} 선생님'),
        '{{consultantName}}선생님', '{{consultantSlashDisplay}} 선생님'),
        '{{consultantSlashDisplay}}선생님', '{{consultantSlashDisplay}} 선생님'),
        '{{consultantSlashDisplay}} 선생님과', '{{consultantSlashDisplay}}님과'),
        '{{consultantSlashDisplay}} 선생님께', '{{consultantSlashDisplay}}님께'),
        '{{consultantSlashDisplay}} 선생님', '{{consultantSlashDisplay}}'),
        '상담선생님:', '담당:'),
        '담당 선생님', '{{consultantSlashDisplay}}님'),
        '담당선생님', '{{consultantSlashDisplay}}님'),
        '상담 선생님', '{{consultantSlashDisplay}}님'),
        '상담선생님', '{{consultantSlashDisplay}}님'),
        '선생님', '{{consultantSlashDisplay}}님'),
    updated_at = NOW()
WHERE tenant_id = 'tenant-incheon-counseling-001'
  AND code_group = 'SMS_TEMPLATE'
  AND code_value IN (
      'CONSULTATION_CONFIRMED',
      'RESERVATION_REMINDER_D2',
      'RESERVATION_IMMEDIATE_SINGLE',
      'RESERVATION_IMMEDIATE_LATE',
      'INITIAL_GUIDE_OFFLINE',
      'PAYMENT_COMPLETED',
      'INITIAL_GUIDE_ONLINE',
      'CONSULTATION_REMINDER',
      'SCHEDULE_CHANGED',
      'SESSION_ENDING_SOON',
      'CONSULTATION_CANCELLED'
  )
  AND code_label LIKE '%선생님%';

-- ---------------------------------------------------------------------------
-- Step 3 — extra_data.variables 에 consultantSlashDisplay 멱등 추가
--   • variables 미존재 → ["consultantSlashDisplay"] 생성, 배열이면 끝에 추가.
--   • 배열이 아닌 variables·비정상 JSON 은 건드리지 않는다.
-- ---------------------------------------------------------------------------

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
  AND code_value IN (
      'CONSULTATION_CONFIRMED',
      'RESERVATION_REMINDER_D2',
      'RESERVATION_IMMEDIATE_SINGLE',
      'RESERVATION_IMMEDIATE_LATE',
      'INITIAL_GUIDE_OFFLINE',
      'PAYMENT_COMPLETED',
      'INITIAL_GUIDE_ONLINE',
      'CONSULTATION_REMINDER',
      'SCHEDULE_CHANGED',
      'SESSION_ENDING_SOON',
      'CONSULTATION_CANCELLED'
  )
  AND code_label LIKE '%{{consultantSlashDisplay}}%'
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
