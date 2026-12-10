-- =============================================================================
-- CLIENT_WELCOME_FIRST korean_name 라벨 정정
-- =============================================================================
-- 시드: V20260529_004 B6 — korean_name = '신규 매칭 환영 SMS' (표시 라벨 소스).
-- code_label 은 SMS 본문이므로 변경하지 않는다.
--
-- 멱등 WHERE: 구 라벨인 행만 갱신.
-- =============================================================================

UPDATE common_codes
SET korean_name = '신규 배정 환영 문자',
    updated_at = NOW()
WHERE code_group = 'SMS_TEMPLATE'
  AND code_value = 'CLIENT_WELCOME_FIRST'
  AND korean_name = '신규 매칭 환영 SMS';
