ALTER TABLE restaurant_tables
    ADD COLUMN qr_token VARCHAR(64) NULL,
    ADD COLUMN qr_enabled BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE restaurant_tables
SET qr_token = LOWER(REPLACE(UUID(), '-', ''))
WHERE qr_token IS NULL;

ALTER TABLE restaurant_tables
    MODIFY COLUMN qr_token VARCHAR(64) NOT NULL,
    ADD CONSTRAINT uk_restaurant_tables_qr_token UNIQUE (qr_token);
