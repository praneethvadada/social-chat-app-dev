-- R2: allow reports of STORIES (admin moderation panel).
-- Lives in social_posts_db. Safe to run more than once.
--
-- Databases created by running r1_reports.sql already have VARCHAR(20) and this is a no-op.
-- Databases whose `reports` table was created by Hibernate (ddl-auto=update) got a native ENUM('USER','POST','COMMENT')
-- column, which Hibernate will never widen - without this, reporting a story fails with "Data truncated for column 'target_type'".
USE social_posts_db;
ALTER TABLE reports MODIFY COLUMN target_type VARCHAR(20) NOT NULL;

-- Moderation state columns are created by Hibernate (ddl-auto=update) on service start; listed here for manual deployments:
-- ALTER TABLE posts     ADD COLUMN moderation_status VARCHAR(12) NOT NULL DEFAULT 'VISIBLE', ADD COLUMN moderation_prev_visibility VARCHAR(20) NULL, ADD COLUMN moderation_prev_public TINYINT(1) NULL;
-- ALTER TABLE comments  ADD COLUMN moderation_status VARCHAR(12) NOT NULL DEFAULT 'VISIBLE';
-- ALTER TABLE statuses  ADD COLUMN moderation_status VARCHAR(12) NOT NULL DEFAULT 'VISIBLE';
-- (social_chats_db)  ALTER TABLE conversations ADD COLUMN moderation_status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE';
