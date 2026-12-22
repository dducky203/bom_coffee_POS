CREATE TABLE qr_ordering_settings (
  id TINYINT PRIMARY KEY,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  auto_confirm BOOLEAN NOT NULL DEFAULT FALSE,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

INSERT INTO qr_ordering_settings(id, enabled, auto_confirm) VALUES (1, TRUE, FALSE);
