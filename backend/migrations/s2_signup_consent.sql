-- Targets: auth_db (owned by auth-service)
-- Records which Terms of Service version a user accepted at signup.
-- Run BEFORE deploying the new auth-service if it runs with ddl-auto=validate.
USE auth_db;

ALTER TABLE users
    ADD COLUMN terms_version VARCHAR(20) NULL,
    ADD COLUMN terms_accepted_at DATETIME(6) NULL;
