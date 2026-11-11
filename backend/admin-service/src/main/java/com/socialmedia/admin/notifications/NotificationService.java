package com.socialmedia.admin.notifications;

import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.settings.SettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/** In-app notifications for admins. Never carries private message content; only ids, counts and links. */
@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    public static final List<String> TYPES = List.of("REPORT_ASSIGNED", "REPORT_ESCALATED", "APPEAL_SUBMITTED", "APPEAL_ESCALATED", "POLICY_PENDING_APPROVAL", "POLICY_DECIDED");

    private final JdbcTemplate jdbc;
    private final SettingsService settings;
    public NotificationService(JdbcTemplate jdbc, SettingsService settings) { this.jdbc = jdbc; this.settings = settings; }

    /** Fan out to every ACTIVE admin holding {@code permission} with rank >= minRank, minus the actor and anyone who muted this type. Never throws into the caller's transaction. */
    public void notifyHolders(String type, String permission, int minRank, Long excludeAdminId, String title, String body, String link) {
        try {
            List<Long> ids = jdbc.queryForList("""
                select distinct a.id from admin_accounts a join admin_roles r on r.id = a.role_id
                join admin_role_permissions rp on rp.role_id = r.id join admin_permissions p on p.id = rp.permission_id
                where a.status = 'ACTIVE' and p.permission_key = ? and r.rank_level >= ?""", Long.class, permission, minRank);
            for (Long id : ids) if (!id.equals(excludeAdminId)) insert(id, type, title, body, link);
        } catch (Exception e) { log.warn("Notification fan-out failed for {}: {}", type, e.getMessage()); }
    }

    public void notifyAdmin(Long adminId, Long excludeAdminId, String type, String title, String body, String link) {
        if (adminId == null || adminId.equals(excludeAdminId)) return;
        try { insert(adminId, type, title, body, link); } catch (Exception e) { log.warn("Notification failed for {}: {}", type, e.getMessage()); }
    }

    private void insert(Long adminId, String type, String title, String body, String link) {
        Integer muted = jdbc.queryForObject("select count(*) from admin_notification_prefs where admin_id = ? and type = ? and enabled = 0", Integer.class, adminId, type);
        if (muted != null && muted > 0) return;
        jdbc.update("insert into admin_notifications (admin_id, type, title, body, link, created_at) values (?,?,?,?,?,?)", adminId, type, clip(title, 150), clip(body, 500), link, Timestamp.from(Instant.now()));
    }

    // ---------------------------------------------------------------- reads/commands for the signed-in admin only
    public Map<String, Object> list(Long adminId, boolean unreadOnly, int page, int size) {
        String w = " where admin_id = ?" + (unreadOnly ? " and read_at is null" : "");
        Long total = jdbc.queryForObject("select count(*) from admin_notifications" + w, Long.class, adminId);
        List<Map<String, Object>> items = jdbc.queryForList("select id, type, title, body, link, created_at as createdAt, read_at as readAt from admin_notifications" + w + " order by created_at desc, id desc limit ? offset ?", adminId, size, (long) page * size);
        items.forEach(r -> r.replaceAll((k, v) -> v instanceof LocalDateTime t ? t.toInstant(ZoneOffset.UTC) : v));
        long t = total == null ? 0 : total;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items); out.put("page", page); out.put("size", size); out.put("totalItems", t); out.put("totalPages", (int) Math.ceil(t / (double) size));
        return out;
    }

    public long unreadCount(Long adminId) { Long n = jdbc.queryForObject("select count(*) from admin_notifications where admin_id = ? and read_at is null", Long.class, adminId); return n == null ? 0 : n; }

    public void markRead(Long adminId, Long id) {
        int n = jdbc.update("update admin_notifications set read_at = ? where id = ? and admin_id = ? and read_at is null", Timestamp.from(Instant.now()), id, adminId);
        if (n == 0 && jdbc.queryForObject("select count(*) from admin_notifications where id = ? and admin_id = ?", Integer.class, id, adminId) == 0) throw new ApiException(HttpStatus.NOT_FOUND, "Notification not found");
    }

    public int markAllRead(Long adminId) { return jdbc.update("update admin_notifications set read_at = ? where admin_id = ? and read_at is null", Timestamp.from(Instant.now()), adminId); }

    public List<Map<String, Object>> preferences(Long adminId) {
        Set<String> muted = new HashSet<>(jdbc.queryForList("select type from admin_notification_prefs where admin_id = ? and enabled = 0", String.class, adminId));
        List<Map<String, Object>> out = new ArrayList<>();
        for (String t : TYPES) out.add(Map.of("type", t, "enabled", !muted.contains(t)));
        return out;
    }

    public void setPreference(Long adminId, String type, boolean enabled) {
        if (!TYPES.contains(type)) throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown notification type");
        jdbc.update("insert into admin_notification_prefs (admin_id, type, enabled) values (?,?,?) on duplicate key update enabled = values(enabled)", adminId, type, enabled ? 1 : 0);
    }

    /** Deletes read notifications past the retention setting; unread ones are always kept. */
    @Scheduled(fixedDelay = 6 * 60 * 60 * 1000L, initialDelay = 60_000L)
    public void purge() {
        try {
            Instant cutoff = Instant.now().minus(Duration.ofDays(settings.getInt(SettingsService.NOTIFICATION_RETENTION_DAYS)));
            int n = jdbc.update("delete from admin_notifications where read_at is not null and read_at < ?", Timestamp.from(cutoff));
            if (n > 0) log.info("Purged {} old read notifications", n);
        } catch (Exception e) { log.warn("Notification purge failed: {}", e.getMessage()); }
    }

    private static String clip(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }
}
