package com.socialmedia.admin.settings;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.security.AdminPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Runtime settings. Only keys declared here exist, each with a type range, so a bad value can never reach the code that
 * reads it. Values are read from the DB on every use (a tiny table), so a change applies immediately and across instances.
 */
@Service
public class SettingsService {
    public record Def(String key, String label, String description, int defaultValue, int min, int max, String unit) {}

    public static final String APPEAL_WINDOW_DAYS = "appeals.window_days", APPEAL_MAX_PER_ACTION = "appeals.max_per_action",
            MAX_SUSPENSION_DAYS = "users.max_suspension_days", NOTIFICATION_RETENTION_DAYS = "notifications.retention_days", REQUIRE_MFA_MIN_RANK = "security.require_mfa_min_rank";

    static final List<Def> DEFS = List.of(
            new Def(APPEAL_WINDOW_DAYS, "Appeal window", "How long after an action a user may appeal it.", 30, 1, 365, "days"),
            new Def(APPEAL_MAX_PER_ACTION, "Appeals per action", "How many times one moderation action can be appealed.", 2, 1, 10, "appeals"),
            new Def(MAX_SUSPENSION_DAYS, "Longest suspension", "Upper limit for a timed suspension; anything longer must be a ban.", 365, 1, 3650, "days"),
            new Def(NOTIFICATION_RETENTION_DAYS, "Keep read notifications", "Read admin notifications are deleted after this long.", 90, 7, 730, "days"),
            new Def(REQUIRE_MFA_MIN_RANK, "Require two-factor from rank", "0 = optional. 60 = Senior Moderator and above, 80 = Admin and above, 100 = Super Admin only. Affected people must set up two-factor before they can use the panel.", 0, 0, 100, "rank"));
    static final Map<String, Def> BY_KEY = new LinkedHashMap<>();
    static { DEFS.forEach(d -> BY_KEY.put(d.key(), d)); }

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    public SettingsService(JdbcTemplate jdbc, AuditService audit) { this.jdbc = jdbc; this.audit = audit; }

    /** Current value, or the default if never changed (or if a stored value is somehow unusable). */
    public int getInt(String key) {
        Def d = def(key);
        List<String> v = jdbc.queryForList("select setting_value from system_settings where setting_key = ?", String.class, key);
        if (v.isEmpty()) return d.defaultValue();
        try { int n = Integer.parseInt(v.get(0)); return n < d.min() || n > d.max() ? d.defaultValue() : n; } catch (NumberFormatException e) { return d.defaultValue(); }
    }

    public List<Map<String, Object>> list() {
        Map<String, Map<String, Object>> stored = new HashMap<>();
        for (Map<String, Object> r : jdbc.queryForList("select s.setting_key as k, s.setting_value as v, s.updated_at as updatedAt, a.display_name as updatedBy from system_settings s left join admin_accounts a on a.id = s.updated_by")) stored.put((String) r.get("k"), r);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Def d : DEFS) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", d.key()); m.put("label", d.label()); m.put("description", d.description()); m.put("unit", d.unit());
            m.put("defaultValue", d.defaultValue()); m.put("min", d.min()); m.put("max", d.max()); m.put("value", getInt(d.key()));
            Map<String, Object> s = stored.get(d.key());
            m.put("updatedAt", s == null ? null : toInstant(s.get("updatedAt"))); m.put("updatedBy", s == null ? null : s.get("updatedBy"));
            out.add(m);
        }
        return out;
    }

    @Transactional
    public void set(String key, int value, String reason, AdminPrincipal actor) {
        Def d = def(key);
        validate(d, value);
        int old = getInt(key);
        if (old == value) throw new ApiException(HttpStatus.CONFLICT, "That is already the current value");
        jdbc.update("insert into system_settings (setting_key, setting_value, updated_by, updated_at) values (?,?,?,?) on duplicate key update setting_value = values(setting_value), updated_by = values(updated_by), updated_at = values(updated_at)",
                key, String.valueOf(value), actor.id(), Timestamp.from(Instant.now()));
        audit.record(new Entry("SETTING_CHANGED", "SETTING", key, null, String.valueOf(old), String.valueOf(value), reason));
    }

    static void validate(Def d, int value) {
        if (value < d.min() || value > d.max()) throw new ApiException(HttpStatus.BAD_REQUEST, d.label() + " must be between " + d.min() + " and " + d.max() + " " + d.unit());
    }
    static Def def(String key) {
        Def d = BY_KEY.get(key);
        if (d == null) throw new ApiException(HttpStatus.NOT_FOUND, "Unknown setting");
        return d;
    }
    private static Object toInstant(Object v) { return v instanceof LocalDateTime t ? t.toInstant(ZoneOffset.UTC) : v instanceof Timestamp ts ? ts.toLocalDateTime().toInstant(ZoneOffset.UTC) : v; }
}
