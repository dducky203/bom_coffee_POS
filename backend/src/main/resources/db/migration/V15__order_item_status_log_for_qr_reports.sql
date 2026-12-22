CREATE TABLE IF NOT EXISTS order_item_status_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_item_id BIGINT NOT NULL,
  from_status VARCHAR(50) NOT NULL,
  to_status VARCHAR(50) NOT NULL,
  changed_by VARCHAR(100) NULL,
  changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  note VARCHAR(500) NULL,
  KEY idx_order_item_status_log_item_time (order_item_id, changed_at),
  FOREIGN KEY (order_item_id) REFERENCES order_items(id)
);
