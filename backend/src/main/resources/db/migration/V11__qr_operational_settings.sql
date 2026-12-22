ALTER TABLE qr_ordering_settings
  ADD COLUMN sound_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN allow_reorder BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN show_total BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN allow_staff_call BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN allow_payment_request BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN max_lines INT NOT NULL DEFAULT 30,
  ADD COLUMN max_quantity INT NOT NULL DEFAULT 20,
  ADD COLUMN max_request_amount DECIMAL(12,2) NOT NULL DEFAULT 3000000,
  ADD COLUMN min_seconds_between_requests INT NOT NULL DEFAULT 0,
  ADD COLUMN session_token_hours INT NOT NULL DEFAULT 12;

ALTER TABLE table_sessions
  ADD COLUMN token_issued_at DATETIME(6) NULL;

UPDATE table_sessions SET token_issued_at = COALESCE(opened_at, NOW(6)) WHERE token_issued_at IS NULL;

ALTER TABLE table_sessions
  MODIFY COLUMN token_issued_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6);
