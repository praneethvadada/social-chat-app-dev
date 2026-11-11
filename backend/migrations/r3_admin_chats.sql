-- r3 (social_chats_db): group moderation status, and the tables that hold report-time evidence snapshots.
-- Safe to run more than once. Run BEFORE deploying the new social-chats-service.

DROP PROCEDURE IF EXISTS r3_add_column;
DELIMITER //
CREATE PROCEDURE r3_add_column(IN tbl VARCHAR(64), IN col VARCHAR(64), IN ddl VARCHAR(255))
BEGIN
  IF (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = tbl AND column_name = col) = 0 THEN
    SET @s = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN `', col, '` ', ddl);
    PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
  END IF;
END//
DELIMITER ;

CALL r3_add_column('conversations', 'moderation_status', "VARCHAR(12) NOT NULL DEFAULT 'ACTIVE'");
CALL r3_add_column('messages',      'deleted_by',        'BIGINT NULL');  -- 0 = removed by moderation
DROP PROCEDURE r3_add_column;

CREATE TABLE IF NOT EXISTS message_reports (
  id BIGINT NOT NULL AUTO_INCREMENT,
  reporter_id BIGINT NOT NULL,
  message_id BIGINT NOT NULL,
  conversation_id BIGINT NULL,
  conversation_type VARCHAR(10) NOT NULL,
  sender_id BIGINT NOT NULL,
  recipient_id BIGINT NULL,
  reason VARCHAR(20) NOT NULL,
  details VARCHAR(500) NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  snapshot MEDIUMTEXT NOT NULL,           -- report-time evidence; the only chat text admin-service can ever read
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_mr_reporter_message (reporter_id, message_id),
  KEY idx_mr_message (message_id),
  KEY idx_mr_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS group_reports (
  id BIGINT NOT NULL AUTO_INCREMENT,
  reporter_id BIGINT NOT NULL,
  conversation_id BIGINT NOT NULL,
  owner_id BIGINT NOT NULL,
  reason VARCHAR(20) NOT NULL,
  details VARCHAR(500) NULL,
  snapshot MEDIUMTEXT NOT NULL,           -- group details and members only, never messages
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_gr_reporter_group (reporter_id, conversation_id),
  KEY idx_gr_conversation (conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
