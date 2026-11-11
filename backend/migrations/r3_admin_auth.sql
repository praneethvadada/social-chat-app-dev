-- r3 (auth_db): enforcement table used by admin-service moderation. Safe to run more than once.
-- Run against auth_db BEFORE deploying the new auth-service (it also creates this at startup, but production
-- should not depend on application startup to change its schema).
CREATE TABLE IF NOT EXISTS user_restrictions (
  user_id BIGINT NOT NULL,
  restriction_type VARCHAR(30) NOT NULL,
  expires_at DATETIME(6) NULL,
  action_id BIGINT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (user_id, restriction_type),
  KEY idx_ur_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
