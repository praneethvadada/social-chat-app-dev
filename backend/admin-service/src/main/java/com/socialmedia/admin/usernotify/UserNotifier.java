package com.socialmedia.admin.usernotify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * Called from the decision code, inside its transaction. It only writes outbox rows: nothing here can fail a moderation decision,
 * and nothing is sent unless the decision actually commits. Delivery (with retries) is {@link UserNotificationDeliverer}.
 */
@Service
public class UserNotifier {
    private static final Logger log = LoggerFactory.getLogger(UserNotifier.class);
    private final JdbcTemplate jdbc;
    private final UserNotificationDeliverer deliverer;

    public UserNotifier(JdbcTemplate jdbc, UserNotificationDeliverer deliverer) { this.jdbc = jdbc; this.deliverer = deliverer; }

    /** @param refType ACTION or APPEAL. The pair (event, refType, refId) is unique, so repeating a call never double-notifies. */
    public void notify(Long userId, String event, String refType, long refId, String message, String extra, Instant until) { notify(userId, event, refType, refId, null, message, extra, until); }

    /** {@code suffix} distinguishes repeats of the same event on the same record that should each be delivered (e.g. a second request for information). */
    public void notify(Long userId, String event, String refType, long refId, String suffix, String message, String extra, Instant until) {
        if (userId == null) return;
        try {
            UserNotice.Notice n = UserNotice.build(event, message, extra, until, refId);
            enqueue(userId, "APP", event, refType, refId, suffix, n);
            if (n.email()) enqueue(userId, "EMAIL", event, refType, refId, suffix, n);
            Runnable kick = deliverer::triggerAsync;
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { @Override public void afterCommit() { kick.run(); } });
            } else kick.run();
        } catch (Exception e) { // a notice problem must never break the decision that caused it
            log.warn("Could not queue user notice {} for user {}: {}", event, userId, e.getMessage());
        }
    }

    private void enqueue(Long userId, String channel, String event, String refType, long refId, String suffix, UserNotice.Notice n) {
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("insert ignore into user_notification_outbox (user_id, channel, event, ref_type, ref_id, title, body, dedupe_key, next_attempt_at, created_at) values (?,?,?,?,?,?,?,?,?,?)",
                userId, channel, event, refType, refId, n.title(), n.body(), event + ":" + refType + ":" + refId + (suffix == null ? "" : ":" + suffix) + ":" + channel, now, now);
    }
}
