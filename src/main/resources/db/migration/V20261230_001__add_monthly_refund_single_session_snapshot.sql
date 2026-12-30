-- 월 정액 환불 시 사용할 1회기 기준 상품 코드·가격 스냅샷 (배정 시점 고정)
ALTER TABLE consultant_client_mappings
    ADD COLUMN refund_single_session_code VARCHAR(64) NULL,
    ADD COLUMN refund_single_session_price BIGINT NULL;