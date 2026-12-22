CREATE TABLE qr_order_request_items (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  request_id BIGINT NOT NULL,
  line_index INT NOT NULL,
  product_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  unit_price DECIMAL(12,2) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  UNIQUE KEY uk_qr_request_line (request_id, line_index),
  KEY idx_qr_request_item_product (product_id),
  FOREIGN KEY (request_id) REFERENCES qr_order_requests(id),
  FOREIGN KEY (product_id) REFERENCES products(id)
);
