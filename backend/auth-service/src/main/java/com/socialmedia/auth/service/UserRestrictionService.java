package com.socialmedia.auth.service;

import com.socialmedia.auth.exception.AuthApiException;
import jakarta.annotation.PostConstruct;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Enforcement state pushed by admin-service (moderation). auth-service owns identity, so it owns "may this account log
 * in / act". Each row is a restriction with its own expiry, so enforcement self-expires even if admin-service is down.
 * Types: SUSPENDED, BANNED (no login), ACCOUNT_RESTRICTED (no posting/commenting/messaging/groups), POSTING,
 * COMMENTING, MESSAGING, GROUP_CREATION.
 */
@Service
public class UserRestrictionService {
    public static final Set<String> LOGIN_BLOCKING = Set.of("SUSPENDED", "BANNED");
    public static final Set<String> ALL_TYPES = Set.of("SUSPENDED", "BANNED", "ACCOUNT_RESTRICTED", "POSTING", "COMMENTING", "MESSAGING", "GROUP_CREATION");

    private final JdbcTemplate jdbc;
    public UserRestrictionService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Restriction(String type, Instant expiresAt, Long actionId) {}

    @PostConstruct
    void ensureSchema() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS user_restrictions (
              user_id BIGINT NOT NULL,
              restriction_type VARCHAR(30) NOT NULL,
              expires_at DATETIME(6) NULL,
              action_id BIGINT NULL,
              updated_at DATETIME(6) NOT NULL,
              PRIMARY KEY (user_id, restriction_type),
              KEY idx_ur_expiry (expires_at)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""");
    }

    /** Currently-effective restriction types (unexpired rows only). */
    public List<String> activeTypes(Long userId) {
        return jdbc.queryForList("select restriction_type from user_restrictions where user_id = ? and (expires_at is null or expires_at > ?)",
                String.class, userId, Timestamp.from(Instant.now()));
    }

    public List<Restriction> activeRestrictions(Long userId) {
        return jdbc.query("select restriction_type, expires_at, action_id from user_restrictions where user_id = ? and (expires_at is null or expires_at > ?)",
                (rs, i) -> new Restriction(rs.getString(1), rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), (Long) rs.getObject(3)),
                userId, Timestamp.from(Instant.now()));
    }

    /** Idempotent full replacement: the desired state is always recomputed by admin-service, so retries are safe. */
    @Transactional
    public void replace(Long userId, List<Restriction> desired) {
        jdbc.update("delete from user_restrictions where user_id = ?", userId);
        Timestamp now = Timestamp.from(Instant.now());
        for (Restriction r : desired) {
            if (!ALL_TYPES.contains(r.type())) throw new IllegalArgumentException("Unknown restriction type: " + r.type());
            jdbc.update("insert into user_restrictions (user_id, restriction_type, expires_at, action_id, updated_at) values (?,?,?,?,?)",
                    userId, r.type(), r.expiresAt() == null ? null : Timestamp.from(r.expiresAt()), r.actionId(), now);
        }
    }

    /** Throws 403 ACCOUNT_DISABLED if a suspension or ban is in effect. Called from every login path and token refresh. */
    public void assertCanLogin(Long userId) {
        List<String> active = activeTypes(userId);
        if (active.contains("BANNED")) throw new AuthApiException(AuthApiException.ErrorCode.ACCOUNT_DISABLED,
                "This account has been permanently banned for violating our policies.", HttpStatus.FORBIDDEN);
        if (active.contains("SUSPENDED")) throw new AuthApiException(AuthApiException.ErrorCode.ACCOUNT_DISABLED,
                "This account is temporarily suspended.", HttpStatus.FORBIDDEN);
    }
}
