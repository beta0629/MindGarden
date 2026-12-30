-- 결제 전 매핑 없이 상담사만 보관 (nullable, idempotent)
-- @author MindGarden
-- @since 2026-12-30

SET @db := DATABASE();

SELECT IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = @db
       AND TABLE_NAME = 'shop_client_order_lines'
       AND COLUMN_NAME = 'consultant_user_id') = 0,
    'ALTER TABLE shop_client_order_lines
        ADD COLUMN consultant_user_id BIGINT NULL
            COMMENT ''결제 전 상담사 연결(매핑 미생성)''
            AFTER consultant_client_mapping_id',
    'SELECT 1'
) INTO @stmt;
PREPARE ps FROM @stmt;
EXECUTE ps;
DEALLOCATE PREPARE ps;
