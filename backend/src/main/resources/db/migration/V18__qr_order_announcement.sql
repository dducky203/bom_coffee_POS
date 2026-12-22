ALTER TABLE qr_order_requests
  ADD COLUMN announce_new_order BOOLEAN NOT NULL DEFAULT FALSE;
