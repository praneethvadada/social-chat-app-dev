-- Chat message reports are ingested into the same `reports` table as other reports (same workflow: assign, notes, escalate,
-- resolve, reject) but carry NO message content here. Content lives only in chats-service's report-time evidence snapshot and
-- is fetched on demand through a permission-gated, audited endpoint.
ALTER TABLE reports ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'SOCIAL' AFTER report_number;
ALTER TABLE reports DROP INDEX source_report_id;
ALTER TABLE reports ADD UNIQUE KEY uk_report_source (source, source_report_id);

CREATE TABLE chat_report_meta (
  report_id BIGINT PRIMARY KEY,
  conversation_id BIGINT NULL,
  conversation_type VARCHAR(10) NOT NULL,
  conversation_name VARCHAR(100) NULL,
  message_id BIGINT NOT NULL,
  sender_id BIGINT NOT NULL,
  recipient_id BIGINT NULL,
  CONSTRAINT fk_crm_report FOREIGN KEY (report_id) REFERENCES reports(id),
  KEY idx_crm_message (message_id),
  KEY idx_crm_conversation (conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO report_ingest_cursor (id, last_source_id) VALUES (2, 0);
