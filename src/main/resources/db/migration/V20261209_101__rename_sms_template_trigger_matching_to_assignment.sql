-- =============================================================================
-- SMS_TEMPLATE extra_data.trigger — 「매칭」→「배정」 카피 정렬 (멱등)
-- =============================================================================
-- 원본 시드: V20260607_005 (수정 금지). 동일 옛 문자열 WHERE 매칭 시에만 UPDATE.
-- 범위: code_group = SMS_TEMPLATE, tenant_id 조건 없음(전 테넌트·글로벌).
-- =============================================================================

UPDATE common_codes
SET extra_data = JSON_SET(extra_data, '$.trigger', '배정 승인 직후 (계정 영구 1회)'),
    updated_at = NOW()
WHERE code_group = 'SMS_TEMPLATE'
  AND extra_data IS NOT NULL
  AND JSON_VALID(extra_data)
  AND JSON_UNQUOTE(JSON_EXTRACT(extra_data, '$.trigger')) = '매칭 승인 직후 (계정 영구 1회)';

UPDATE common_codes
SET extra_data = JSON_SET(
        extra_data,
        '$.trigger',
        '첫 상담 일정이 등록될 때 (오프라인 배정)'
    ),
    updated_at = NOW()
WHERE code_group = 'SMS_TEMPLATE'
  AND extra_data IS NOT NULL
  AND JSON_VALID(extra_data)
  AND JSON_UNQUOTE(JSON_EXTRACT(extra_data, '$.trigger')) =
      '첫 상담 일정이 등록될 때 (오프라인 매칭)';

UPDATE common_codes
SET extra_data = JSON_SET(
        extra_data,
        '$.trigger',
        '첫 상담 일정이 등록될 때 (온라인 배정 — 화상 링크 포함)'
    ),
    updated_at = NOW()
WHERE code_group = 'SMS_TEMPLATE'
  AND extra_data IS NOT NULL
  AND JSON_VALID(extra_data)
  AND JSON_UNQUOTE(JSON_EXTRACT(extra_data, '$.trigger')) =
      '첫 상담 일정이 등록될 때 (온라인 매칭 — 화상 링크 포함)';

UPDATE common_codes
SET extra_data = JSON_SET(
        extra_data,
        '$.trigger',
        '단회기 배정이 즉시 예약 확정될 때'
    ),
    updated_at = NOW()
WHERE code_group = 'SMS_TEMPLATE'
  AND extra_data IS NOT NULL
  AND JSON_VALID(extra_data)
  AND JSON_UNQUOTE(JSON_EXTRACT(extra_data, '$.trigger')) =
      '단회기 매칭이 즉시 예약 확정될 때';

UPDATE common_codes
SET extra_data = JSON_SET(
        extra_data,
        '$.trigger',
        '결제 대기 배정의 입금이 일정 시간 동안 미확인일 때 (관리자 대상)'
    ),
    updated_at = NOW()
WHERE code_group = 'SMS_TEMPLATE'
  AND extra_data IS NOT NULL
  AND JSON_VALID(extra_data)
  AND JSON_UNQUOTE(JSON_EXTRACT(extra_data, '$.trigger')) =
      '결제 대기 매칭의 입금이 일정 시간 동안 미확인일 때 (관리자 대상)';
