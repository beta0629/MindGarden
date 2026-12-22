-- 상품 구성 항목별 할인율 (0~99). 기존 행은 DEFAULT 0으로 원본 유지.
-- @author MindGarden
-- @since 2026-12-22

ALTER TABLE shop_package_composition_items
    ADD COLUMN discount_rate INT NOT NULL DEFAULT 0 COMMENT '항목별 할인율 0~99' AFTER quantity,
    ADD CONSTRAINT chk_shop_pkg_comp_discount_rate CHECK (discount_rate >= 0 AND discount_rate <= 99);
