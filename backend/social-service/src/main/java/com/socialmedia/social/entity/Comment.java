package com.socialmedia.social.entity;

import java.time.LocalDateTime;
import java.time.ZoneId;

import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "comments")
// Moderation: hidden/removed content vanishes from EVERY JPA/JPQL query (feeds, profiles, comment lists, findById).
// Admin reads use native SQL (InternalAdminContentController) and are therefore unaffected.
@SQLRestriction("moderation_status NOT IN ('HIDDEN', 'REMOVED', 'DEL_PENDING')")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Comment {

    /** VISIBLE, HIDDEN, REMOVED or RESTRICTED. Set only through admin-service (InternalAdminContentController). */
    @Column(name = "moderation_status", nullable = false, length = 12, columnDefinition = "VARCHAR(12) NOT NULL DEFAULT 'VISIBLE'")
    private String moderationStatus = "VISIBLE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long postId;

    @Column(nullable = false)
    private Long userId;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String content;

    @Column
    private Long parentCommentId;

    @Column(nullable = false)
    private Integer likesCount = 0;

    // Timestamps are stored as UTC wall-clock, matching Post/CloseFriend and the
    // frontend's TimestampParser (which appends 'Z' to zone-less values).
    // NOTE: do NOT use @CreationTimestamp/@UpdateTimestamp here - Hibernate fills
    // those with JVM-local time (IST on this machine), which the client then
    // misreads as UTC and shows times ~5h30m in the future (negative "ago").
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now(ZoneId.of("UTC"));
    }
}
