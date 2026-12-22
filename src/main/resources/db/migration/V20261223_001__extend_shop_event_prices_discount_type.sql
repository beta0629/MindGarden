-- SKU 이벤트 가격 할인 유형 확장 (FIXED 고정가 · RATE 할인율% · AMOUNT 할인금액원).
-- 기존 행은 DEFAULT 'FIXED' + discount_value NULL 로 event_price_minor 원본 유지.
-- RATE/AMOUNT 행의 event_price_minor 는 저장 시점 계산값(NOT NULL 충족), 런타임은 정상가 기준 재계산.
-- @author MindGarden
-- @since 2026-12-23

ALTER TABLE shop_catalog_sku_event_prices
    ADD COLUMN discount_type VARCHAR(16) NOT NULL DEFAULT 'FIXED' COMMENT 'FIXED | RATE | AMOUNT' AFTER event_price_minor,
    ADD COLUMN discount_value BIGINT NULL COMMENT 'RATE: 할인율 1~99(%) · AMOUNT: 할인금액(원) · FIXED: NULL' AFTER discount_type,
    ADD CONSTRAINT chk_shop_sku_event_discount_type CHECK (discount_type IN ('FIXED', 'RATE', 'AMOUNT')),
    ADD CONSTRAINT chk_shop_sku_event_discount_value CHECK (discount_value IS NULL OR discount_value >= 0);
