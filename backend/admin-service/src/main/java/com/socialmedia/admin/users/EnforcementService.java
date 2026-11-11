package com.socialmedia.admin.users;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Pushes a user's FULL desired restriction set to auth-service. Idempotent, so retries and races are harmless.
 * A user stays in enforcement_dirty until a push succeeds; the scheduler keeps retrying.
 */
@Service
public class EnforcementService {
    private static final Logger log = LoggerFactory.getLogger(EnforcementService.class);
    private final UserRepositories.Actions actions;
    private final DownstreamClient downstream;
    private final JdbcTemplate jdbc;
    private final com.socialmedia.admin.usernotify.UserNotifier notifier;

    public EnforcementService(UserRepositories.Actions actions, DownstreamClient downstream, JdbcTemplate jdbc, com.socialmedia.admin.usernotify.UserNotifier notifier) {
        this.actions = actions; this.downstream = downstream; this.jdbc = jdbc; this.notifier = notifier;
    }

    /** Call inside the same transaction as the change so the "needs sync" marker commits atomically with it. */
    public void markDirty(Long userId) {
        jdbc.update("insert into enforcement_dirty (user_id, since, attempts) values (?, ?, 0) on duplicate key update since = since", userId, Timestamp.from(Instant.now()));
    }

    /** @return true if auth-service now reflects the desired state */
    public boolean trySync(Long userId) {
        try {
            Instant now = Instant.now();
            List<Map<String, Object>> desired = new ArrayList<>();
            for (ModerationAction a : actions.findByUserIdAndStatus(userId, ModerationAction.ACTIVE)) {
                String type = a.restrictionType();
                if (type == null || !a.isInEffect(now)) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("type", type); m.put("expiresAt", a.getExpiresAt()); m.put("actionId", a.getId());
                desired.add(m);
            }
            downstream.putRestrictions(userId, desired);
            jdbc.update("delete from enforcement_dirty where user_id = ?", userId);
            return true;
        } catch (Exception e) {
            String msg = String.valueOf(e.getMessage());
            jdbc.update("update enforcement_dirty set attempts = attempts + 1, last_error = ? where user_id = ?", msg.substring(0, Math.min(250, msg.length())), userId);
            log.warn("Enforcement sync failed for user {}: {}", userId, msg);
            return false;
        }
    }

    /** Marks expired actions EXPIRED (history) and re-syncs affected users, then retries every dirty user. */
    @Transactional
    public void sweep() {
        Instant now = Instant.now();
        for (ModerationAction a : actions.expired(now)) {
            a.setStatus(ModerationAction.EXPIRED);
            if (a.getUserId() != null) {
                markDirty(a.getUserId());
                if (a.restrictionType() != null) notifier.notify(a.getUserId(), "SUSPENSION".equals(a.getActionType()) ? "SUSPENSION_ENDED" : "RESTRICTION_ENDED", "ACTION", a.getId(), null, null, null);
            }
        }
        actions.flush();
        for (Long uid : jdbc.queryForList("select user_id from enforcement_dirty order by since limit 100", Long.class)) trySync(uid);
    }
}
