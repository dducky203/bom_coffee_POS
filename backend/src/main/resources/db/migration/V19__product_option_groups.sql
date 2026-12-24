ALTER TABLE products ADD COLUMN option_group JSON NULL;

ALTER TABLE order_items ADD COLUMN option_id VARCHAR(36) NULL;
ALTER TABLE order_items ADD COLUMN option_label VARCHAR(100) NULL;

ALTER TABLE qr_order_request_items ADD COLUMN option_label VARCHAR(100) NULL;
