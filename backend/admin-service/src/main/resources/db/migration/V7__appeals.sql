-- Appeals workflow: extends the V1 user_appeals table and adds an immutable-by-convention event trail.
ALTER TABLE user_appeals
  ADD COLUMN version INT NOT NULL DEFAULT 0,
  ADD COLUMN outcome VARCHAR(30) NULL,
  ADD COLUMN info_request VARCHAR(1000) NULL,
  ADD COLUMN user_response VARCHAR(2000) NULL,
  ADD COLUMN escalated TINYINT(1) NOT NULL DEFAULT 0,
  ADD COLUMN updated_at DATETIME(6) NULL,
  ADD COLUMN new_expires_at DATETIME(6) NULL,
  ADD KEY idx_appeal_action (moderation_action_id, status);

CREATE TABLE appeal_events (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  appeal_id BIGINT NOT NULL,
  event_type VARCHAR(40) NOT NULL,
  admin_id BIGINT NULL,
  admin_name VARCHAR(100) NULL,
  from_status VARCHAR(30) NULL,
  to_status VARCHAR(30) NULL,
  note VARCHAR(1000) NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_appeal_event FOREIGN KEY (appeal_id) REFERENCES user_appeals(id),
  KEY idx_appeal_event (appeal_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
