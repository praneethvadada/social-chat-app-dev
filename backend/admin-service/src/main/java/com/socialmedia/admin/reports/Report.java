package com.socialmedia.admin.reports;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity @Table(name = "reports") @Getter @Setter
public class Report {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "report_number", nullable = false, unique = true) private String reportNumber;
    @Column(nullable = false) private String source = "SOCIAL";
    @Column(name = "source_report_id", nullable = false) private Long sourceReportId;
    @Column(name = "reporter_id", nullable = false) private Long reporterId;
    @Column(name = "reporter_username") private String reporterUsername;
    @Column(name = "target_type", nullable = false) private String targetType;
    @Column(name = "target_id", nullable = false) private Long targetId;
    @Column(name = "reported_user_id", nullable = false) private Long reportedUserId;
    @Column(name = "reported_username") private String reportedUsername;
    @Column(nullable = false) private String category;
    @Column(nullable = false) private String reason;
    private String description;
    @Column(nullable = false) private String priority;
    @Column(name = "priority_rank", nullable = false) private int priorityRank;
    @Column(nullable = false) private String severity;
    @Column(nullable = false) private String status = "PENDING";
    @Column(name = "assigned_moderator_id") private Long assignedModeratorId;
    @Column(name = "resolution_decision") private String resolutionDecision;
    @Column(name = "resolution_reason", length = 1000) private String resolutionReason;
    @Column(name = "evidence_snapshot", columnDefinition = "MEDIUMTEXT") private String evidenceSnapshot;
    @Column(name = "evidence_captured_at") private Instant evidenceCapturedAt;
    @Version private Long version;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Column(name = "resolved_at") private Instant resolvedAt;

    public static final java.util.List<String> PRIORITIES = java.util.List.of("CRITICAL", "HIGH", "MEDIUM", "LOW");

    public void applyPriority(String p) { this.priority = p; this.priorityRank = PRIORITIES.indexOf(p); }
}
