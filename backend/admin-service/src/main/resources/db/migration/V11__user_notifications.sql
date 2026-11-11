-- Messages to app users about moderation decisions (outbox pattern: written in the same transaction as the decision,
-- delivered afterwards with retries, so a down service never loses a notice and never blocks a decision).
CREATE TABLE user_notification_outbox (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  channel VARCHAR(10) NOT NULL,              -- APP (in-app notification + push) or EMAIL
  event VARCHAR(40) NOT NULL,
  ref_type VARCHAR(20) NOT NULL,             -- ACTION or APPEAL
  ref_id BIGINT NOT NULL,
  title VARCHAR(150) NOT NULL,
  body VARCHAR(1000) NOT NULL,
  dedupe_key VARCHAR(120) NOT NULL,
  status VARCHAR(10) NOT NULL DEFAULT 'PENDING',   -- PENDING, SENDING, SENT, SKIPPED (permanent, e.g. no email on file), FAILED (gave up)
  attempts INT NOT NULL DEFAULT 0,
  next_attempt_at DATETIME(6) NOT NULL,
  claimed_at DATETIME(6) NULL,
  last_error VARCHAR(250) NULL,
  created_at DATETIME(6) NOT NULL,
  sent_at DATETIME(6) NULL,
  UNIQUE KEY uk_outbox_dedupe (dedupe_key),
  KEY idx_outbox_due (status, next_attempt_at),
  KEY idx_outbox_ref (ref_type, ref_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
