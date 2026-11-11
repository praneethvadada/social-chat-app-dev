package com.socialmedia.admin.users;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity @Table(name = "moderation_actions") @Getter @Setter
public class ModerationAction {
    public static final String ACTIVE = "ACTIVE", EXPIRED = "EXPIRED", REVERSED = "REVERSED";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "target_type", nullable = false) private String targetType = "USER";
    @Column(name = "target_id", nullable = false) private String targetId;
    @Column(name = "user_id") private Long userId;
    @Column(name = "action_type", nullable = false) private String actionType;
    @Column(nullable = false, length = 1000) private String reason;
    @Column(name = "related_report_id") private Long relatedReportId;
    @Column(name = "issued_by", nullable = false) private Long issuedBy;
    @Column(name = "start_at", nullable = false) private Instant startAt;
    @Column(name = "expires_at") private Instant expiresAt;
    @Column(nullable = false) private String status = ACTIVE;
    @Column(name = "internal_notes", length = 1000) private String internalNotes;
    @Column(name = "notification_message", length = 500) private String notificationMessage;
    @Column(name = "evidence_reference", length = 500) private String evidenceReference;
    @Column(name = "idempotency_key", length = 64) private String idempotencyKey;
    @Column(name = "reversed_by") private Long reversedBy;
    @Column(name = "reversed_at") private Instant reversedAt;
    @Column(name = "reversal_reason", length = 1000) private String reversalReason;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt = Instant.now();

    /** moderation action type -> restriction type understood by auth-service, or null if it carries no restriction (WARNING). */
    public String restrictionType() {
        return switch (actionType) {
            case "SUSPENSION" -> "SUSPENDED"; case "BAN" -> "BANNED"; case "ACCOUNT_RESTRICTION" -> "ACCOUNT_RESTRICTED";
            case "POSTING_RESTRICTION" -> "POSTING"; case "COMMENT_RESTRICTION" -> "COMMENTING";
            case "MESSAGING_RESTRICTION" -> "MESSAGING"; case "GROUP_CREATION_RESTRICTION" -> "GROUP_CREATION";
            default -> null;
        };
    }

    public boolean isInEffect(Instant now) { return ACTIVE.equals(status) && (expiresAt == null || expiresAt.isAfter(now)); }
}
