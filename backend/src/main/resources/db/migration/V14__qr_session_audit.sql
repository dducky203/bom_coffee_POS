ALTER TABLE table_sessions
  ADD COLUMN opened_by BIGINT NULL,
  ADD COLUMN closed_by BIGINT NULL,
  ADD KEY idx_table_sessions_opened_by (opened_by),
  ADD CONSTRAINT fk_table_sessions_opened_by FOREIGN KEY (opened_by) REFERENCES users(id),
  ADD CONSTRAINT fk_table_sessions_closed_by FOREIGN KEY (closed_by) REFERENCES users(id);
