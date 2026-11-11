-- Admin-side case record for each user-filed report. Source reports stay in social_posts_db; they are ingested here
-- (idempotently, by source_report_id) so listing/filtering/paging is a single local query.
CREATE TABLE reports (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  report_number VARCHAR(20) NOT NULL UNIQUE,
  source_report_id BIGINT NOT NULL UNIQUE,
  reporter_id BIGINT NOT NULL,
  reporter_username VARCHAR(50) NULL,
  target_type VARCHAR(20) NOT NULL,
  target_id BIGINT NOT NULL,
  reported_user_id BIGINT NOT NULL,
  reported_username VARCHAR(50) NULL,
  category VARCHAR(30) NOT NULL,
  reason VARCHAR(40) NOT NULL,
  description VARCHAR(500) NULL,
  priority VARCHAR(10) NOT NULL,
  priority_rank INT NOT NULL COMMENT '0=CRITICAL..3=LOW, for correct sorting',
  severity VARCHAR(10) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  assigned_moderator_id BIGINT NULL,
  resolution_decision VARCHAR(40) NULL,
  resolution_reason VARCHAR(1000) NULL,
  evidence_snapshot MEDIUMTEXT NULL COMMENT 'JSON captured at ingestion time',
  evidence_captured_at DATETIME(6) NULL,
  version BIGINT NOT NULL DEFAULT 0,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  resolved_at DATETIME(6) NULL,
  CONSTRAINT fk_report_assignee FOREIGN KEY (assigned_moderator_id) REFERENCES admin_accounts(id),
  KEY idx_rep_status_created (status, created_at),
  KEY idx_rep_target (target_type, target_id),
  KEY idx_rep_reporter (reporter_id),
  KEY idx_rep_reported_user (reported_user_id),
  KEY idx_rep_assignee (assigned_moderator_id, status),
  KEY idx_rep_priority (priority, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE report_events (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  report_id BIGINT NOT NULL,
  admin_id BIGINT NULL,
  admin_name VARCHAR(100) NULL,
  event_type VARCHAR(30) NOT NULL COMMENT 'NOTE, STATUS_CHANGE, ASSIGNMENT, PRIORITY_CHANGE, ESCALATION, RESOLUTION, REJECTION',
  from_value VARCHAR(60) NULL,
  to_value VARCHAR(60) NULL,
  body VARCHAR(2000) NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_event_report FOREIGN KEY (report_id) REFERENCES reports(id),
  KEY idx_event_report (report_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE report_ingest_cursor (
  id TINYINT PRIMARY KEY,
  last_source_id BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO report_ingest_cursor (id, last_source_id) VALUES (1, 0);
