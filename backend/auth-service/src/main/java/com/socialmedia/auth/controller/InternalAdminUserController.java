package com.socialmedia.auth.controller;

import com.socialmedia.auth.service.UserRestrictionService;
import com.socialmedia.auth.service.UserRestrictionService.Restriction;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Admin-facing user lookup and enforcement for admin-service. Reachable only with X-Internal-Secret (see
 * InternalServiceAuthFilter) and never routed by the gateway. Returns raw PII; admin-service decides who may see it.
 */
@RestController
@RequestMapping("/internal/admin/users")
public class InternalAdminUserController {
    private static final String STATUS_SQL = """
        case when exists (select 1 from user_restrictions r where r.user_id = u.id and r.restriction_type = 'BANNED' and (r.expires_at is null or r.expires_at > now(6))) then 'BANNED'
             when exists (select 1 from user_restrictions r where r.user_id = u.id and r.restriction_type = 'SUSPENDED' and (r.expires_at is null or r.expires_at > now(6))) then 'SUSPENDED'
             when u.enabled = false then 'DEACTIVATED'
             when exists (select 1 from user_restrictions r where r.user_id = u.id and (r.expires_at is null or r.expires_at > now(6))) then 'RESTRICTED'
             else 'ACTIVE' end""";
    private static final Map<String, String> SORTS = Map.of("createdAt", "u.created_at", "lastLogin", "u.last_login", "username", "u.username");

    private final JdbcTemplate jdbc;
    private final UserRestrictionService restrictions;
    private final RedisTemplate<String, Object> redis;
    private final com.socialmedia.auth.service.EmailService emailService;

    public InternalAdminUserController(JdbcTemplate jdbc, UserRestrictionService restrictions, RedisTemplate<String, Object> redis, com.socialmedia.auth.service.EmailService emailService) {
        this.jdbc = jdbc; this.restrictions = restrictions; this.redis = redis; this.emailService = emailService;
    }

    private Map<String, Object> userRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id")); m.put("username", rs.getString("username")); m.put("fullName", rs.getString("full_name"));
        m.put("email", rs.getString("email")); m.put("phoneNumber", rs.getString("phone_number"));
        m.put("profilePicture", rs.getString("profile_picture"));
        m.put("emailVerified", rs.getBoolean("email_verified")); m.put("phoneVerified", rs.getBoolean("phone_verified"));
        m.put("twoFactorEnabled", rs.getBoolean("two_factor_enabled"));
        m.put("status", rs.getString("mod_status"));
        m.put("lastLogin", ts(rs.getTimestamp("last_login"))); m.put("createdAt", ts(rs.getTimestamp("created_at")));
        // Wrong-password lock (separate from moderation bans/suspensions). Old locks kept the lock time in last_login.
        boolean nonLocked = rs.getBoolean("account_non_locked");
        Timestamp lu = rs.getTimestamp("locked_until"), ll = rs.getTimestamp("last_login");
        java.time.LocalDateTime until = nonLocked ? null : lu != null ? lu.toLocalDateTime() : ll != null ? ll.toLocalDateTime().plusMinutes(15) : null;
        boolean locked = until != null && until.isAfter(java.time.LocalDateTime.now());
        m.put("loginLocked", locked);
        m.put("loginLockedUntil", locked ? until.toString() : null);
        m.put("loginLockedSeconds", locked ? java.time.Duration.between(java.time.LocalDateTime.now(), until).getSeconds() : 0);
        m.put("failedLoginAttempts", rs.getInt("failed_login_attempts"));
        return m;
    }
    private static String ts(Timestamp t) { return t == null ? null : t.toLocalDateTime().toString(); }

    private static final String COLS = "u.id, u.username, u.full_name, u.email, u.phone_number, u.profile_picture, u.email_verified, u.phone_verified, u.two_factor_enabled, u.last_login, u.created_at, u.account_non_locked, u.locked_until, u.failed_login_attempts";

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                    @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        int sz = Math.min(Math.max(size, 1), 100), off = Math.max(page, 0) * sz;
        String order = SORTS.getOrDefault(sort, "u.created_at") + ("asc".equalsIgnoreCase(dir) ? " asc" : " desc") + ", u.id desc";
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where 1=1");
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase().replace("%", "") + "%";
            where.append(" and (lower(u.username) like ? or lower(u.email) like ? or lower(u.full_name) like ? or u.phone_number like ?");
            args.addAll(List.of(like, like, like, like));
            try { long id = Long.parseLong(q.trim()); where.append(" or u.id = ?"); args.add(id); } catch (NumberFormatException ignored) { }
            where.append(")");
        }
        if (status != null && !status.isBlank()) { where.append(" and (").append(STATUS_SQL).append(") = ?"); args.add(status); }
        Long total = jdbc.queryForObject("select count(*) from users u" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args); pageArgs.add(sz); pageArgs.add(off);
        List<Map<String, Object>> items = jdbc.query("select " + COLS + ", (" + STATUS_SQL + ") as mod_status from users u" + where + " order by " + order + " limit ? offset ?",
                (rs, i) -> userRow(rs), pageArgs.toArray());
        return Map.of("items", items, "totalItems", total == null ? 0 : total);
    }

    /** Batch lookup so admin-service can enrich other lists (reports, audit) without N calls. */
    @PostMapping("/lookup")
    public List<Map<String, Object>> lookup(@RequestBody List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 200) return List.of();
        String in = String.join(",", Collections.nCopies(ids.size(), "?"));
        return jdbc.query("select " + COLS + ", (" + STATUS_SQL + ") as mod_status from users u where u.id in (" + in + ")", (rs, i) -> userRow(rs), ids.toArray());
    }

    @GetMapping("/{id}")
    public org.springframework.http.ResponseEntity<Map<String, Object>> get(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbc.query("select " + COLS + ", (" + STATUS_SQL + ") as mod_status from users u where u.id = ?", (rs, i) -> userRow(rs), id);
        if (rows.isEmpty()) return org.springframework.http.ResponseEntity.notFound().build();
        Map<String, Object> u = rows.get(0);
        u.put("restrictions", restrictions.activeRestrictions(id));
        u.put("sessions", jdbc.query("""
            select s.id, s.status, s.ip_address, s.created_at, s.last_active_at, d.platform, d.os_name, d.app_version
            from user_sessions s left join devices d on d.id = s.device_id where s.user_id = ? order by s.created_at desc limit 10""",
            (rs, i) -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", rs.getLong("id")); m.put("status", rs.getString("status")); m.put("ipAddress", rs.getString("ip_address"));
                m.put("createdAt", ts(rs.getTimestamp("created_at"))); m.put("lastActiveAt", ts(rs.getTimestamp("last_active_at")));
                m.put("platform", rs.getString("platform")); m.put("os", rs.getString("os_name")); m.put("appVersion", rs.getString("app_version"));
                return m;
            }, id));
        u.put("activeSessions", jdbc.queryForObject("select count(*) from user_sessions where user_id = ? and status = 'ACTIVE'", Long.class, id));
        return org.springframework.http.ResponseEntity.ok(u);
    }

    public record RestrictionDto(String type, Instant expiresAt, Long actionId) {}

    /** Idempotent full replacement of this user's restrictions. A ban/suspension also revokes every live session. */
    @PutMapping("/{id}/restrictions")
    @Transactional
    public Map<String, Object> replace(@PathVariable Long id, @RequestBody List<RestrictionDto> desired) {
        List<Restriction> list = desired.stream().map(d -> new Restriction(d.type(), d.expiresAt(), d.actionId())).toList();
        restrictions.replace(id, list);
        boolean blocking = list.stream().anyMatch(r -> UserRestrictionService.LOGIN_BLOCKING.contains(r.type()) && (r.expiresAt() == null || r.expiresAt().isAfter(Instant.now())));
        int revoked = blocking ? revokeSessions(id) : 0;
        return Map.of("applied", list.size(), "sessionsRevoked", revoked);
    }

    /**
     * Emails a moderation notice (suspension, ban, appeal outcome...) because these users often cannot open the app. 404 when the account has no
     * email, so admin-service records "skipped" instead of retrying forever. The send itself is asynchronous: success means handed to the mail sender.
     */
    @PostMapping("/{id}/notify-email")
    public org.springframework.http.ResponseEntity<Map<String, Object>> notifyEmail(@PathVariable Long id, @RequestBody Map<String, String> body) {
        String title = body.get("title"), message = body.get("message");
        if (title == null || title.isBlank() || message == null || message.isBlank()) return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", "title and message are required"));
        List<Map<String, Object>> rows = jdbc.queryForList("select email, username from users where id = ?", id);
        if (rows.isEmpty() || rows.get(0).get("email") == null || String.valueOf(rows.get(0).get("email")).isBlank())
            return org.springframework.http.ResponseEntity.status(404).body(Map.of("error", "No email address on file"));
        emailService.sendSecurityAlertEmail(String.valueOf(rows.get(0).get("email")), String.valueOf(rows.get(0).get("username")), title, message, Map.of());
        return org.springframework.http.ResponseEntity.ok(Map.of("queued", true));
    }

    /** Lifts a wrong-password lock and resets the failed-attempt counter. */
    @PostMapping("/{id}/unlock-login")
    public org.springframework.http.ResponseEntity<Map<String, Object>> unlockLogin(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("select account_non_locked, failed_login_attempts from users where id = ?", id);
        if (rows.isEmpty()) return org.springframework.http.ResponseEntity.notFound().build();
        Object nl = rows.get(0).get("account_non_locked");
        boolean wasLocked = !(Boolean.TRUE.equals(nl) || (nl instanceof Number n && n.intValue() == 1));
        jdbc.update("update users set account_non_locked = true, failed_login_attempts = 0, locked_until = null where id = ?", id);
        return org.springframework.http.ResponseEntity.ok(Map.of("unlocked", true, "wasLocked", wasLocked));
    }

    @PostMapping("/{id}/revoke-sessions")
    @Transactional
    public Map<String, Object> revoke(@PathVariable Long id) { return Map.of("sessionsRevoked", revokeSessions(id)); }

    private int revokeSessions(Long userId) {
        int n = jdbc.update("update user_sessions set status = 'REVOKED', revoked_at = now(6), revoked_reason = 'ADMIN' where user_id = ? and status = 'ACTIVE'", userId);
        try { redis.delete("refresh_token:" + userId); } catch (Exception ignored) { /* redis optional in dev */ }
        return n;
    }

    @GetMapping("/{id}/restrictions")
    public List<Restriction> current(@PathVariable Long id) { return restrictions.activeRestrictions(id); }
}
