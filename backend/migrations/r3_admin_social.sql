-- r3 (social_posts_db): moderation columns read by social-service and written through admin-service.
-- Safe to run more than once: every change checks information_schema first. Run r1/r2 first if not yet applied.
-- Run BEFORE deploying the new social-service. Existing rows become VISIBLE (nothing is hidden by the migration).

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

CALL r3_add_column('posts',    'moderation_status',          "VARCHAR(12) NOT NULL DEFAULT 'VISIBLE'");
CALL r3_add_column('posts',    'moderation_prev_visibility', 'VARCHAR(20) NULL');
CALL r3_add_column('posts',    'moderation_prev_public',     'BIT(1) NULL');
CALL r3_add_column('comments', 'moderation_status',          "VARCHAR(12) NOT NULL DEFAULT 'VISIBLE'");
CALL r3_add_column('statuses', 'moderation_status',          "VARCHAR(12) NOT NULL DEFAULT 'VISIBLE'");

DROP PROCEDURE r3_add_column;

-- Reports about stories need a wider target_type than the original ENUM('USER','POST','COMMENT'). Only alters if still an ENUM.
SET @is_enum = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'reports' AND column_name = 'target_type' AND data_type = 'enum');
SET @s = IF(@is_enum > 0, 'ALTER TABLE reports MODIFY COLUMN target_type VARCHAR(20) NOT NULL', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
