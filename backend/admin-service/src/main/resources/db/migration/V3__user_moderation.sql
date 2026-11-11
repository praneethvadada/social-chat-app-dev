ALTER TABLE moderation_actions
  ADD COLUMN notification_message VARCHAR(500) NULL,
  ADD COLUMN evidence_reference VARCHAR(500) NULL,
  ADD COLUMN idempotency_key VARCHAR(64) NULL,
  ADD COLUMN reversed_by BIGINT NULL,
  ADD COLUMN reversed_at DATETIME(6) NULL,
  ADD COLUMN reversal_reason VARCHAR(1000) NULL,
  ADD UNIQUE KEY uk_ma_idem (idempotency_key);

-- Users whose enforcement state in auth-service must be (re)pushed. Rows survive until a push succeeds.
CREATE TABLE enforcement_dirty (
  user_id BIGINT PRIMARY KEY,
  since DATETIME(6) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  last_error VARCHAR(255) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE user_notes (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  admin_id BIGINT NOT NULL,
  admin_name VARCHAR(100) NOT NULL,
  note VARCHAR(2000) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  KEY idx_note_user (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
