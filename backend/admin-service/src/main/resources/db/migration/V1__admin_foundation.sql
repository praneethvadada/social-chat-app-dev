-- admin_db: owned exclusively by admin-service. Never shared with the mobile-facing services.

CREATE TABLE admin_roles (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  name VARCHAR(40) NOT NULL UNIQUE,
  description VARCHAR(255) NOT NULL,
  rank_level INT NOT NULL COMMENT 'higher = more privileged; an admin may only manage lower ranks'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE admin_permissions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  permission_key VARCHAR(60) NOT NULL UNIQUE,
  description VARCHAR(255) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE admin_role_permissions (
  role_id BIGINT NOT NULL,
  permission_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, permission_id),
  CONSTRAINT fk_arp_role FOREIGN KEY (role_id) REFERENCES admin_roles(id),
  CONSTRAINT fk_arp_perm FOREIGN KEY (permission_id) REFERENCES admin_permissions(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Admin credentials are deliberately separate from mobile-app users: a mobile account (or its JWT)
-- can never be an admin, and admin tokens are signed with a different secret + audience.
CREATE TABLE admin_accounts (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  email VARCHAR(150) NOT NULL UNIQUE,
  username VARCHAR(50) NOT NULL UNIQUE,
  display_name VARCHAR(100) NOT NULL,
  profile_picture VARCHAR(500) NULL,
  password_hash VARCHAR(100) NOT NULL,
  role_id BIGINT NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, DEACTIVATED',
  failed_logins INT NOT NULL DEFAULT 0,
  locked_until DATETIME(6) NULL,
  created_by BIGINT NULL,
  created_at DATETIME(6) NOT NULL,
  last_login_at DATETIME(6) NULL,
  CONSTRAINT fk_admin_role FOREIGN KEY (role_id) REFERENCES admin_roles(id),
  KEY idx_admin_role (role_id),
  KEY idx_admin_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One row per login. Doubles as login history and as the revocable refresh-token store.
CREATE TABLE admin_sessions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  admin_id BIGINT NOT NULL,
  refresh_hash VARCHAR(64) NOT NULL UNIQUE COMMENT 'SHA-256 of the opaque refresh token',
  ip_address VARCHAR(45) NULL,
  user_agent VARCHAR(255) NULL,
  created_at DATETIME(6) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  revoked_at DATETIME(6) NULL,
  CONSTRAINT fk_session_admin FOREIGN KEY (admin_id) REFERENCES admin_accounts(id),
  KEY idx_session_admin (admin_id, revoked_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE audit_logs (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  admin_id BIGINT NULL COMMENT 'NULL for failed logins by unknown identifiers',
  admin_name VARCHAR(100) NULL,
  admin_role VARCHAR(40) NULL,
  action VARCHAR(60) NOT NULL,
  target_type VARCHAR(40) NULL,
  target_id VARCHAR(64) NULL,
  related_report_id BIGINT NULL,
  previous_state TEXT NULL,
  new_state TEXT NULL,
  reason VARCHAR(1000) NULL,
  ip_address VARCHAR(45) NULL,
  request_id VARCHAR(64) NULL,
  created_at DATETIME(6) NOT NULL,
  KEY idx_audit_admin (admin_id, created_at),
  KEY idx_audit_target (target_type, target_id),
  KEY idx_audit_action (action, created_at),
  KEY idx_audit_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Immutability enforced by the database itself, not just by application code.
CREATE TRIGGER trg_audit_no_update BEFORE UPDATE ON audit_logs FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only';
CREATE TRIGGER trg_audit_no_delete BEFORE DELETE ON audit_logs FOR EACH ROW
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only';

CREATE TABLE moderation_actions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  target_type VARCHAR(20) NOT NULL,
  target_id VARCHAR(64) NOT NULL,
  user_id BIGINT NULL COMMENT 'affected mobile-app user',
  action_type VARCHAR(40) NOT NULL COMMENT 'WARNING, SUSPENSION, BAN, POSTING_RESTRICTION, COMMENT_RESTRICTION, MESSAGING_RESTRICTION, GROUP_CREATION_RESTRICTION, ACCOUNT_RESTRICTION, CONTENT_REMOVAL',
  reason VARCHAR(1000) NOT NULL,
  related_report_id BIGINT NULL,
  issued_by BIGINT NOT NULL,
  start_at DATETIME(6) NOT NULL,
  expires_at DATETIME(6) NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, EXPIRED, REVERSED',
  internal_notes VARCHAR(1000) NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_ma_admin FOREIGN KEY (issued_by) REFERENCES admin_accounts(id),
  KEY idx_ma_user_status (user_id, status),
  KEY idx_ma_target (target_type, target_id),
  KEY idx_ma_expiry (status, expires_at),
  KEY idx_ma_report (related_report_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE user_appeals (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  report_id BIGINT NULL,
  moderation_action_id BIGINT NOT NULL,
  reason VARCHAR(100) NOT NULL,
  description VARCHAR(2000) NULL,
  evidence_reference VARCHAR(500) NULL,
  status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
  assigned_to BIGINT NULL,
  reviewed_by BIGINT NULL,
  decision_reason VARCHAR(1000) NULL,
  created_at DATETIME(6) NOT NULL,
  reviewed_at DATETIME(6) NULL,
  CONSTRAINT fk_appeal_action FOREIGN KEY (moderation_action_id) REFERENCES moderation_actions(id),
  KEY idx_appeal_status (status, created_at),
  KEY idx_appeal_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---- seed: roles ----
INSERT INTO admin_roles (name, description, rank_level) VALUES
 ('SUPER_ADMIN','Full system access',100),
 ('ADMIN','Manage users, reports, content and appeals',80),
 ('SENIOR_MODERATOR','Escalations, decisions and moderator oversight',60),
 ('MODERATOR','Review assigned reports and act within permitted scope',40),
 ('SUPPORT_AGENT','Limited user information and support cases',20),
 ('READ_ONLY_AUDITOR','Read-only access to reports, history and audit logs',10);

INSERT INTO admin_permissions (permission_key, description) VALUES
 ('dashboard.view','View dashboard'),
 ('reports.view','View reports'),
 ('reports.manage','Assign, annotate, resolve, reject, escalate reports'),
 ('users.view','View user information'),
 ('users.pii.view','View email / phone of users'),
 ('users.enforce','Warn, suspend, ban, restrict users'),
 ('posts.moderate','Hide, remove, restore posts'),
 ('comments.moderate','Remove comments'),
 ('chats.evidence.view','Access report-linked private chat evidence'),
 ('groups.moderate','Restrict or suspend groups'),
 ('stories.moderate','Remove stories'),
 ('appeals.review','Review appeals'),
 ('policies.manage','Manage moderation policies'),
 ('admins.manage','Create and manage administrators'),
 ('audit.view','View audit logs'),
 ('settings.manage','Manage system settings');

-- ---- seed: role -> permission matrix ----
INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p WHERE r.name = 'SUPER_ADMIN';

INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p
 ON p.permission_key IN ('dashboard.view','reports.view','reports.manage','users.view','users.pii.view','users.enforce',
   'posts.moderate','comments.moderate','chats.evidence.view','groups.moderate','stories.moderate','appeals.review')
WHERE r.name = 'ADMIN';

INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p
 ON p.permission_key IN ('dashboard.view','reports.view','reports.manage','users.view','users.enforce',
   'posts.moderate','comments.moderate','chats.evidence.view','groups.moderate','stories.moderate','appeals.review')
WHERE r.name = 'SENIOR_MODERATOR';

INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p
 ON p.permission_key IN ('dashboard.view','reports.view','reports.manage','users.view','posts.moderate','comments.moderate','stories.moderate')
WHERE r.name = 'MODERATOR';

INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p
 ON p.permission_key IN ('dashboard.view','reports.view','users.view')
WHERE r.name = 'SUPPORT_AGENT';

INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p
 ON p.permission_key IN ('dashboard.view','reports.view','users.view','audit.view')
WHERE r.name = 'READ_ONLY_AUDITOR';
