ALTER TABLE orders ADD COLUMN staff_name_snapshot VARCHAR(150) NULL;
ALTER TABLE payments ADD COLUMN cashier_name_snapshot VARCHAR(150) NULL;
ALTER TABLE users ADD COLUMN require_bound_token BOOLEAN NULL;
