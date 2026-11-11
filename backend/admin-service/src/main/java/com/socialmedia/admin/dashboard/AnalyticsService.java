package com.socialmedia.admin.dashboard;

import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.security.AdminPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Date-range analytics computed from admin-service's own tables (reports, moderation actions, appeals), so every number is
 * a real count for the chosen UTC days. Days with no activity are returned as zeros so charts have a continuous axis.
 */
@Service
public class AnalyticsService {
    static final int MAX_DAYS = 366, WORKLOAD_MIN_RANK = 60;
    private static final String OPEN = "('RESOLVED','REJECTED','CLOSED')";
    private final JdbcTemplate jdbc;
    public AnalyticsService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Range(LocalDate from, LocalDate to) {
        Timestamp start() { return Timestamp.from(from.atStartOfDay().toInstant(ZoneOffset.UTC)); }
        Timestamp endExclusive() { return Timestamp.from(to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)); }
        int days() { return (int) ChronoUnit.DAYS.between(from, to) + 1; }
    }

    public static Range range(String from, String to) {
        LocalDate t, f;
        try {
            t = to == null || to.isBlank() ? LocalDate.now(ZoneOffset.UTC) : LocalDate.parse(to);
            f = from == null || from.isBlank() ? t.minusDays(29) : LocalDate.parse(from);
        } catch (Exception e) { throw new ApiException(HttpStatus.BAD_REQUEST, "Dates must look like 2026-11-09"); }
        if (f.isAfter(t)) throw new ApiException(HttpStatus.BAD_REQUEST, "The start date must not be after the end date");
        if (ChronoUnit.DAYS.between(f, t) + 1 > MAX_DAYS) throw new ApiException(HttpStatus.BAD_REQUEST, "Choose a range of at most " + MAX_DAYS + " days");
        return new Range(f, t);
    }

    public Map<String, Object> analytics(Range r, AdminPrincipal actor) {
        Timestamp a = r.start(), b = r.endExclusive();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", r.from().toString()); out.put("to", r.to().toString()); out.put("days", r.days());

        Map<String, Long> created = perDay("select date(created_at) d, count(*) c from reports where created_at >= ? and created_at < ? group by d", a, b);
        Map<String, Long> resolved = perDay("select date(resolved_at) d, count(*) c from reports where resolved_at >= ? and resolved_at < ? group by d", a, b);
        Map<String, Long> actions = perDay("select date(created_at) d, count(*) c from moderation_actions where created_at >= ? and created_at < ? and action_type not in ('CONTENT_RESTORE','GROUP_RESTORE') group by d", a, b);
        Map<String, Long> appeals = perDay("select date(created_at) d, count(*) c from user_appeals where created_at >= ? and created_at < ? group by d", a, b);
        List<Map<String, Object>> series = new ArrayList<>();
        for (LocalDate d = r.from(); !d.isAfter(r.to()); d = d.plusDays(1)) {
            String k = d.toString();
            series.add(Map.of("date", k, "reportsCreated", created.getOrDefault(k, 0L), "reportsResolved", resolved.getOrDefault(k, 0L), "actions", actions.getOrDefault(k, 0L), "appeals", appeals.getOrDefault(k, 0L)));
        }
        out.put("daily", series);

        out.put("reportsByReason", breakdown("select reason k, count(*) c from reports where created_at >= ? and created_at < ? group by reason order by c desc, reason limit 8", a, b));
        out.put("reportsByTarget", breakdown("select target_type k, count(*) c from reports where created_at >= ? and created_at < ? group by target_type order by c desc", a, b));
        out.put("reportsByStatus", breakdown("select status k, count(*) c from reports where created_at >= ? and created_at < ? group by status order by c desc", a, b));
        out.put("actionsByType", breakdown("select action_type k, count(*) c from moderation_actions where created_at >= ? and created_at < ? and action_type not in ('CONTENT_RESTORE','GROUP_RESTORE') group by action_type order by c desc", a, b));

        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("reportsReceived", sum(created)); kpi.put("reportsResolved", sum(resolved)); kpi.put("actionsTaken", sum(actions)); kpi.put("appealsSubmitted", sum(appeals));
        kpi.put("avgReportResolutionHours", avgHours("select avg(timestampdiff(minute, created_at, resolved_at)) from reports where resolved_at >= ? and resolved_at < ?", a, b));
        kpi.put("avgAppealResolutionHours", avgHours("select avg(timestampdiff(minute, created_at, reviewed_at)) from user_appeals where reviewed_at >= ? and reviewed_at < ?", a, b));
        Long decided = jdbc.queryForObject("select count(*) from user_appeals where reviewed_at >= ? and reviewed_at < ?", Long.class, a, b);
        Long upheld = jdbc.queryForObject("select count(*) from user_appeals where reviewed_at >= ? and reviewed_at < ? and outcome = 'REJECTED'", Long.class, a, b);
        kpi.put("appealsDecided", decided); kpi.put("appealUpholdRatePct", decided == null || decided == 0 ? null : Math.round(100.0 * upheld / decided));
        out.put("kpi", kpi);

        // Backlog is "right now", not range-bound: what is waiting for someone.
        Map<String, Object> backlog = new LinkedHashMap<>();
        backlog.put("openReports", jdbc.queryForObject("select count(*) from reports where status not in " + OPEN, Long.class));
        backlog.put("highPriorityOpen", jdbc.queryForObject("select count(*) from reports where status not in " + OPEN + " and priority_rank <= 1", Long.class));
        backlog.put("unassignedOpen", jdbc.queryForObject("select count(*) from reports where status not in " + OPEN + " and assigned_moderator_id is null", Long.class));
        backlog.put("oldestOpenReportAt", jdbc.query("select min(created_at) from reports where status not in " + OPEN, rs -> rs.next() && rs.getTimestamp(1) != null ? rs.getTimestamp(1).toLocalDateTime().toInstant(ZoneOffset.UTC) : null));
        backlog.put("openAppeals", jdbc.queryForObject("select count(*) from user_appeals where status in ('PENDING','UNDER_REVIEW','INFO_REQUESTED','ESCALATED')", Long.class));
        out.put("backlog", backlog);

        // Per-person output is visible to senior reviewers only.
        if (actor.rank() >= WORKLOAD_MIN_RANK) {
            out.put("workload", jdbc.queryForList("""
                select ad.display_name as name, ad.id as adminId,
                  (select count(*) from reports x where x.assigned_moderator_id = ad.id and x.resolved_at >= ? and x.resolved_at < ?) as reportsResolved,
                  (select count(*) from moderation_actions m where m.issued_by = ad.id and m.created_at >= ? and m.created_at < ?) as actionsIssued,
                  (select count(*) from user_appeals p where p.reviewed_by = ad.id and p.reviewed_at >= ? and p.reviewed_at < ?) as appealsDecided
                from admin_accounts ad where ad.status = 'ACTIVE' order by reportsResolved + actionsIssued + appealsDecided desc, ad.display_name limit 10""", a, b, a, b, a, b));
        }
        return out;
    }

    /** Open high-priority reports; replaces the old hard-coded zero on the overview. */
    public long highPriorityOpen() { Long n = jdbc.queryForObject("select count(*) from reports where status not in " + OPEN + " and priority_rank <= 1", Long.class); return n == null ? 0 : n; }

    private Map<String, Long> perDay(String sql, Timestamp a, Timestamp b) {
        Map<String, Long> m = new HashMap<>();
        jdbc.query(sql, rs -> { m.put(rs.getDate(1).toLocalDate().toString(), rs.getLong(2)); }, a, b);
        return m;
    }
    private List<Map<String, Object>> breakdown(String sql, Timestamp a, Timestamp b) {
        List<Map<String, Object>> l = new ArrayList<>();
        jdbc.query(sql, rs -> { l.add(Map.of("key", rs.getString(1), "count", rs.getLong(2))); }, a, b);
        return l;
    }
    private Double avgHours(String sql, Timestamp a, Timestamp b) {
        Double min = jdbc.query(sql, rs -> rs.next() && rs.getObject(1) != null ? rs.getDouble(1) : null, a, b);
        return min == null ? null : Math.round(min / 60.0 * 10) / 10.0;
    }
    private static long sum(Map<String, Long> m) { return m.values().stream().mapToLong(Long::longValue).sum(); }
}
