CREATE TABLE table_sessions (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  table_id BIGINT NOT NULL,
  order_id BIGINT NULL,
  access_token VARCHAR(64) NOT NULL UNIQUE,
  status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
  active_table_id BIGINT GENERATED ALWAYS AS (CASE WHEN status IN ('ACTIVE','PAYMENT_REQUESTED') THEN table_id ELSE NULL END) STORED,
  opened_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  closed_at DATETIME(6) NULL,
  UNIQUE KEY uk_table_sessions_active_table (active_table_id),
  KEY idx_table_sessions_table (table_id, status),
  FOREIGN KEY (table_id) REFERENCES restaurant_tables(id),
  FOREIGN KEY (order_id) REFERENCES orders(id)
);

CREATE TABLE qr_order_requests (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id BIGINT NOT NULL,
  order_id BIGINT NULL,
  idempotency_key VARCHAR(80) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  items_json JSON NOT NULL,
  estimated_total DECIMAL(12,2) NOT NULL DEFAULT 0,
  rejection_reason VARCHAR(500) NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  reviewed_at DATETIME(6) NULL,
  reviewed_by BIGINT NULL,
  UNIQUE KEY uk_qr_order_request_idempotency (session_id, idempotency_key),
  KEY idx_qr_order_requests_status (status, created_at),
  FOREIGN KEY (session_id) REFERENCES table_sessions(id),
  FOREIGN KEY (order_id) REFERENCES orders(id),
  FOREIGN KEY (reviewed_by) REFERENCES users(id)
);

CREATE TABLE qr_service_requests (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id BIGINT NOT NULL,
  type VARCHAR(32) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  note VARCHAR(500) NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  handled_at DATETIME(6) NULL,
  KEY idx_qr_service_requests_status (status, created_at),
  FOREIGN KEY (session_id) REFERENCES table_sessions(id)
);

ALTER TABLE order_items ADD COLUMN source VARCHAR(24) NOT NULL DEFAULT 'STAFF';
