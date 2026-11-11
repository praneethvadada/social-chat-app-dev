package com.socialmedia.admin.usernotify;

import com.socialmedia.admin.users.DownstreamClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sends queued notices. A temporary failure (service down, timeout) is retried with growing delays up to MAX_ATTEMPTS; a permanent one
 * (the user has no email on file, the user no longer exists) is marked SKIPPED and not retried. Safe to run on every instance: a row
 * is claimed with a conditional update before it is sent.
 */
@Service
public class UserNotificationDeliverer {
    private static final Logger log = LoggerFactory.getLogger(UserNotificationDeliverer.class);
    static final int MAX_ATTEMPTS = 8, BATCH = 50;
    private final JdbcTemplate jdbc;
    private final DownstreamClient downstream;
    private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "user-notice-delivery"); t.setDaemon(true); return t; });
    private final AtomicBoolean running = new AtomicBoolean();

    public UserNotificationDeliverer(JdbcTemplate jdbc, DownstreamClient downstream) { this.jdbc = jdbc; this.downstream = downstream; }

    /** 30 s, 60 s, 2 min, 4 min ... capped at 1 hour. */
    static long backoffSeconds(int attemptsSoFar) { return Math.min(30L * (1L << Math.max(0, Math.min(attemptsSoFar - 1, 10))), 3600L); }

    public void triggerAsync() { pool.submit(this::sweep); }

    @Scheduled(fixedDelay = 20_000, initialDelay = 15_000)
    public void sweep() {
        if (!running.compareAndSet(false, true)) return; // one sweep at a time per instance
        try {
            Timestamp now = Timestamp.from(Instant.now());
            List<Map<String, Object>> due = jdbc.queryForList("select id, user_id, channel, title, body, ref_id, attempts from user_notification_outbox where (status = 'PENDING' and next_attempt_at <= ?) or (status = 'SENDING' and claimed_at < ?) order by id limit " + BATCH,
                    now, Timestamp.from(Instant.now().minusSeconds(300)));
            for (Map<String, Object> r : due) deliver(r);
        } catch (Exception e) { log.warn("User notice sweep failed: {}", e.getMessage()); }
        finally { running.set(false); }
    }

    private void deliver(Map<String, Object> r) {
        long id = ((Number) r.get("id")).longValue();
        int attempts = ((Number) r.get("attempts")).intValue() + 1;
        if (jdbc.update("update user_notification_outbox set status = 'SENDING', claimed_at = ?, attempts = ? where id = ? and (status = 'PENDING' or status = 'SENDING')", Timestamp.from(Instant.now()), attempts, id) != 1) return;
        long userId = ((Number) r.get("user_id")).longValue();
        String title = (String) r.get("title"), body = (String) r.get("body");
        try {
            if ("EMAIL".equals(r.get("channel"))) downstream.emailUserNotice(userId, title, body);
            else downstream.pushUserNotice(userId, title, body, ((Number) r.get("ref_id")).longValue(), id);
            jdbc.update("update user_notification_outbox set status = 'SENT', sent_at = ?, last_error = null where id = ?", Timestamp.from(Instant.now()), id);
        } catch (HttpClientErrorException e) { // 4xx: retrying cannot help (no such user, no email address, ...)
            jdbc.update("update user_notification_outbox set status = 'SKIPPED', last_error = ? where id = ?", clip("HTTP " + e.getStatusCode().value() + ": " + e.getResponseBodyAsString()), id);
        } catch (Exception e) {
            if (attempts >= MAX_ATTEMPTS) jdbc.update("update user_notification_outbox set status = 'FAILED', last_error = ? where id = ?", clip(e.getMessage()), id);
            else jdbc.update("update user_notification_outbox set status = 'PENDING', last_error = ?, next_attempt_at = ? where id = ?", clip(e.getMessage()), Timestamp.from(Instant.now().plusSeconds(backoffSeconds(attempts))), id);
        }
    }

    private static String clip(String s) { String t = String.valueOf(s); return t.length() > 240 ? t.substring(0, 240) : t; }
}
