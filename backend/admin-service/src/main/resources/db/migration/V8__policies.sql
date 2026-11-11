-- Moderation policies with a maker/checker approval workflow.
CREATE TABLE policies (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  policy_key VARCHAR(60) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',        -- DRAFT (never approved), ACTIVE, ARCHIVED
  active_revision_id BIGINT NULL,
  created_by BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  UNIQUE KEY uk_policy_key (policy_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE policy_revisions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  policy_id BIGINT NOT NULL,
  revision_no INT NOT NULL,
  title VARCHAR(150) NOT NULL,
  category VARCHAR(40) NOT NULL,
  summary VARCHAR(500) NOT NULL,
  body TEXT NOT NULL,
  default_action VARCHAR(30) NOT NULL,                -- recommended action: NONE, WARN, RESTRICT, SUSPEND, REMOVE_CONTENT, BAN
  severity VARCHAR(10) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',        -- DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, SUPERSEDED, WITHDRAWN
  change_note VARCHAR(1000) NULL,
  created_by BIGINT NOT NULL,
  created_by_name VARCHAR(100) NOT NULL,
  submitted_at DATETIME(6) NULL,
  decided_by BIGINT NULL,
  decided_by_name VARCHAR(100) NULL,
  decision_reason VARCHAR(1000) NULL,
  decided_at DATETIME(6) NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  version INT NOT NULL DEFAULT 0,
  CONSTRAINT fk_rev_policy FOREIGN KEY (policy_id) REFERENCES policies(id),
  UNIQUE KEY uk_rev_no (policy_id, revision_no),
  KEY idx_rev_status (status, submitted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO admin_permissions (permission_key, description) VALUES ('policies.approve', 'Approve, reject and archive moderation policies');
-- Proposing: Admin and Senior Moderator. Approving: Admin and Super Admin only.
INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p ON p.permission_key IN ('policies.manage')
WHERE r.name IN ('ADMIN','SENIOR_MODERATOR') AND NOT EXISTS (SELECT 1 FROM admin_role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);
INSERT INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM admin_roles r JOIN admin_permissions p ON p.permission_key = 'policies.approve' WHERE r.name IN ('ADMIN','SUPER_ADMIN');
