package com.socialmedia.admin.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity @Table(name = "admin_sessions") @Getter @Setter
public class AdminSession {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "admin_id", nullable = false) private Long adminId;
    @Column(name = "refresh_hash", nullable = false, unique = true, length = 64) private String refreshHash;
    @Column(name = "ip_address") private String ipAddress;
    @Column(name = "user_agent") private String userAgent;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(name = "revoked_at") private Instant revokedAt;

    public boolean isActive(Instant now) { return revokedAt == null && expiresAt.isAfter(now); }
}
