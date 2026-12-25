-- Lets users report posts, comments, stories and people for CHILD_SAFETY.
-- If Hibernate created `reports`, `reason` may be a fixed ENUM that rejects new values. Safe to run more than once.
USE social_posts_db;
ALTER TABLE reports MODIFY COLUMN reason VARCHAR(20) NOT NULL;
