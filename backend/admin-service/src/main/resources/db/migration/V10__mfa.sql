-- Admin two-factor authentication (TOTP). The shared secret is stored encrypted (AES-GCM); recovery codes only as hashes.
CREATE TABLE admin_mfa (
  admin_id BIGINT PRIMARY KEY,
  secret_enc VARCHAR(255) NOT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 0,
  last_step BIGINT NOT NULL DEFAULT 0,          -- last accepted 30-second time step: a code can never be used twice
  created_at DATETIME(6) NOT NULL,
  enabled_at DATETIME(6) NULL,
  CONSTRAINT fk_mfa_admin FOREIGN KEY (admin_id) REFERENCES admin_accounts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE admin_mfa_recovery (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  admin_id BIGINT NOT NULL,
  code_hash CHAR(64) NOT NULL,
  used_at DATETIME(6) NULL,
  CONSTRAINT fk_mfarec_admin FOREIGN KEY (admin_id) REFERENCES admin_accounts(id),
  UNIQUE KEY uk_mfarec (admin_id, code_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
