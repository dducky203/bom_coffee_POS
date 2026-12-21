-- For installations managed by Flyway. Existing ddl-auto=update installations
-- get these additive columns from Hibernate and do not run this migration.
ALTER TABLE order_items
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN started_quantity INT NULL,
    ADD COLUMN completed_quantity INT NULL,
    ADD COLUMN served_quantity INT NULL,
    ADD COLUMN size VARCHAR(50) NULL,
    ADD COLUMN temperature VARCHAR(20) NULL,
    ADD COLUMN topping_key VARCHAR(1000) NULL;
ALTER TABLE orders ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
-- Null progress counters retain the meaning of legacy status values in the application.
