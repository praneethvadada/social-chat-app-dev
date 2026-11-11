package com.socialmedia.admin.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** Append-only. The DB also rejects UPDATE/DELETE via triggers (see V1 migration). */
@Entity @Table(name = "audit_logs") @Getter @Setter
public class AuditLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "admin_id", updatable = false) private Long adminId;
    @Column(name = "admin_name", updatable = false) private String adminName;
    @Column(name = "admin_role", updatable = false) private String adminRole;
    @Column(nullable = false, updatable = false) private String action;
    @Column(name = "target_type", updatable = false) private String targetType;
    @Column(name = "target_id", updatable = false) private String targetId;
    @Column(name = "related_report_id", updatable = false) private Long relatedReportId;
    @Column(name = "previous_state", updatable = false, columnDefinition = "TEXT") private String previousState;
    @Column(name = "new_state", updatable = false, columnDefinition = "TEXT") private String newState;
    @Column(updatable = false, length = 1000) private String reason;
    @Column(name = "ip_address", updatable = false) private String ipAddress;
    @Column(name = "request_id", updatable = false) private String requestId;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();
}
