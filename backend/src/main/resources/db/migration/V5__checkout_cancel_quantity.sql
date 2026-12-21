-- Only for deployments already managed by Flyway. Do not run after Hibernate ddl-auto=update adds this column.
ALTER TABLE order_items ADD COLUMN cancelled_quantity INT NULL;
