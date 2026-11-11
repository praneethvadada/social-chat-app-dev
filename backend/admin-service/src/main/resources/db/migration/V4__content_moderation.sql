-- Evidence copy taken immediately BEFORE any hide/remove/restrict, so the original content is preserved
-- independently of the mobile-facing database (subject to the retention policy).
CREATE TABLE content_evidence (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  target_type VARCHAR(20) NOT NULL,
  target_id BIGINT NOT NULL,
  action_id BIGINT NULL,
  snapshot MEDIUMTEXT NOT NULL,
  captured_by BIGINT NOT NULL,
  captured_at DATETIME(6) NOT NULL,
  KEY idx_ce_target (target_type, target_id),
  KEY idx_ce_captured (captured_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE content_reviews (
  target_type VARCHAR(20) NOT NULL,
  target_id BIGINT NOT NULL,
  reviewed_by BIGINT NOT NULL,
  reviewed_by_name VARCHAR(100) NOT NULL,
  note VARCHAR(1000) NULL,
  reviewed_at DATETIME(6) NOT NULL,
  PRIMARY KEY (target_type, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Content whose desired moderation state still has to be pushed to social-service.
CREATE TABLE content_dirty (
  target_type VARCHAR(20) NOT NULL,
  target_id BIGINT NOT NULL,
  since DATETIME(6) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  last_error VARCHAR(255) NULL,
  PRIMARY KEY (target_type, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
