package com.socialmedia.admin.search;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.users.DownstreamClient;
import com.socialmedia.admin.users.UserModerationService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * One box, many modules. Each group is only searched if the caller holds that module's permission, and a group whose
 * source is down reports "unavailable" instead of pretending to have found nothing. Private chat content is never
 * searched; users come back through the same PII masking as the Users module.
 */
@Service
public class SearchService {
    static final int MIN_LEN = 2, MAX_LEN = 100, PER_GROUP = 5, SENIOR_RANK = 60;
    static final Pattern ID = Pattern.compile("^#?(\\d{1,18})$"), REPORT_NO = Pattern.compile("^(?i)(RPT|CRP|GRP)-\\d{1,10}$");

    private final JdbcTemplate jdbc;
    private final UserModerationService users;
    private final DownstreamClient downstream;
    private final AuditService audit;

    public SearchService(JdbcTemplate jdbc, UserModerationService users, DownstreamClient downstream, AuditService audit) {
        this.jdbc = jdbc; this.users = users; this.downstream = downstream; this.audit = audit;
    }

    public record Hit(String id, String title, String subtitle, String status, String link) {}
    public record Group(String key, String label, long total, List<Hit> items, String error) {}

    public static String normalise(String q) {
        String t = q == null ? "" : q.trim();
        if (t.length() < MIN_LEN && !t.matches("\\d+")) throw new ApiException(HttpStatus.BAD_REQUEST, "Type at least " + MIN_LEN + " characters to search");
        if (t.length() > MAX_LEN) throw new ApiException(HttpStatus.BAD_REQUEST, "Search text is too long");
        return t;
    }

    public Map<String, Object> search(String raw, AdminPrincipal a) {
        String q = normalise(raw);
        Long num = idOf(q);
        String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        List<Group> groups = new ArrayList<>();

        if (a.has("users.view")) groups.add(guard("users", "Users", () -> usersGroup(q, a)));
        if (a.has("reports.view")) {
            groups.add(guard("reports", "Reports", () -> reports(q, num, like, a)));
            groups.add(guard("actions", "Moderation actions", () -> actions(num, like)));
        }
        if (a.has("appeals.review")) groups.add(guard("appeals", "Appeals", () -> appeals(num, like)));
        if (num == null && a.has("policies.manage")) groups.add(guard("policies", "Policies", () -> policies(like)));
        if (num == null && a.has("admins.manage")) groups.add(guard("admins", "Administrators", () -> admins(like)));
        if (num != null) { // content is looked up by id only; there is no free-text search over user content here
            if (a.has("posts.moderate")) groups.add(guard("posts", "Posts", () -> content("posts", num, "/posts/")));
            if (a.has("comments.moderate")) groups.add(guard("comments", "Comments", () -> content("comments", num, "/comments/")));
            if (a.has("stories.moderate")) groups.add(guard("stories", "Stories", () -> content("stories", num, "/stories/")));
            if (a.has("groups.moderate")) groups.add(guard("groups", "Groups", () -> group(num)));
        }
        long hits = groups.stream().mapToLong(Group::total).sum();
        // The audit entry says that a search happened and how big it was; free text is not stored because it may be an email or phone.
        audit.record(new Entry("SEARCH_PERFORMED", "SEARCH", "global", null, null, "hits=" + hits, num != null || REPORT_NO.matcher(q).matches() ? q : "(text query, " + q.length() + " chars)"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", q); out.put("groups", groups); out.put("totalHits", hits);
        return out;
    }

    // ------------------------------------------------------------------ groups
    @SuppressWarnings("unchecked")
    private Group usersGroup(String q, AdminPrincipal a) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("q", q); p.put("status", null); p.put("sort", "createdAt"); p.put("dir", "desc"); p.put("page", 0); p.put("size", PER_GROUP);
        Map<String, Object> res = users.list(p, a); // same masking and enrichment as the Users module
        List<Hit> hits = new ArrayList<>();
        for (Map<String, Object> u : (List<Map<String, Object>>) res.get("items")) {
            String name = u.get("username") == null ? "#" + u.get("id") : "@" + u.get("username");
            hits.add(new Hit(String.valueOf(u.get("id")), name, join(u.get("email"), u.get("fullName")), String.valueOf(u.get("status")), "/users/" + u.get("id")));
        }
        return new Group("users", "Users", ((Number) res.get("totalItems")).longValue(), hits, null);
    }

    private Group reports(String q, Long num, String like, AdminPrincipal a) {
        StringBuilder w = new StringBuilder(" where (report_number = ? or reported_username like ? or reporter_username like ? or reason like ?");
        List<Object> args = new ArrayList<>(List.of(q.toUpperCase(), like, like, like));
        if (num != null) { w.append(" or id = ? or reported_user_id = ? or reporter_id = ?"); args.add(num); args.add(num); args.add(num); }
        w.append(")");
        if (a.has("reports.manage") && a.rank() < SENIOR_RANK) { w.append(" and (assigned_moderator_id is null or assigned_moderator_id = ?)"); args.add(a.id()); } // same scoping as the Reports module
        Long total = jdbc.queryForObject("select count(*) from reports" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(PER_GROUP);
        List<Hit> hits = jdbc.query("select id, report_number, target_type, reason, status, reported_username from reports" + w + " order by created_at desc limit ?",
                (rs, i) -> new Hit(rs.getString(1), rs.getString(2), label(rs.getString(3)) + " · " + label(rs.getString(4)) + (rs.getString(6) == null ? "" : " · @" + rs.getString(6)), rs.getString(5), "/reports/" + rs.getLong(1)), pa.toArray());
        return new Group("reports", "Reports", total == null ? 0 : total, hits, null);
    }

    private Group actions(Long num, String like) {
        StringBuilder w = new StringBuilder(" where (reason like ?"); List<Object> args = new ArrayList<>(List.of(like));
        if (num != null) { w.append(" or id = ? or user_id = ? or target_id = ? or related_report_id = ?"); args.add(num); args.add(num); args.add(String.valueOf(num)); args.add(num); }
        w.append(")");
        Long total = jdbc.queryForObject("select count(*) from moderation_actions" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(PER_GROUP);
        List<Hit> hits = jdbc.query("select id, action_type, target_type, target_id, status, reason from moderation_actions" + w + " order by created_at desc, id desc limit ?",
                (rs, i) -> new Hit(rs.getString(1), "#" + rs.getString(1) + " " + label(rs.getString(2)), label(rs.getString(3)) + " " + rs.getString(4) + " · " + cut(rs.getString(6)), rs.getString(5), "/moderation/" + rs.getLong(1)), pa.toArray());
        return new Group("actions", "Moderation actions", total == null ? 0 : total, hits, null);
    }

    private Group appeals(Long num, String like) {
        StringBuilder w = new StringBuilder(" where (reason like ?"); List<Object> args = new ArrayList<>(List.of(like));
        if (num != null) { w.append(" or id = ? or user_id = ? or moderation_action_id = ?"); args.add(num); args.add(num); args.add(num); }
        w.append(")");
        Long total = jdbc.queryForObject("select count(*) from user_appeals" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(PER_GROUP);
        List<Hit> hits = jdbc.query("select id, user_id, moderation_action_id, status, reason from user_appeals" + w + " order by created_at desc limit ?",
                (rs, i) -> new Hit(rs.getString(1), "Appeal #" + rs.getString(1), "User " + rs.getString(2) + " · action " + rs.getString(3) + " · " + cut(rs.getString(5)), rs.getString(4), "/appeals/" + rs.getLong(1)), pa.toArray());
        return new Group("appeals", "Appeals", total == null ? 0 : total, hits, null);
    }

    private Group policies(String like) {
        String from = " from policies p left join policy_revisions r on r.id = coalesce(p.active_revision_id, (select max(id) from policy_revisions where policy_id = p.id)) where p.policy_key like ? or r.title like ?";
        Long total = jdbc.queryForObject("select count(*)" + from, Long.class, like, like);
        List<Hit> hits = jdbc.query("select p.id, p.policy_key, r.title, p.status" + from + " order by p.updated_at desc limit ?", (rs, i) -> new Hit(rs.getString(1), rs.getString(3), rs.getString(2), rs.getString(4), "/policies/" + rs.getLong(1)), like, like, PER_GROUP);
        return new Group("policies", "Policies", total == null ? 0 : total, hits, null);
    }

    private Group admins(String like) {
        String from = " from admin_accounts a join admin_roles r on r.id = a.role_id where a.display_name like ? or a.email like ? or a.username like ?";
        Long total = jdbc.queryForObject("select count(*)" + from, Long.class, like, like, like);
        List<Hit> hits = jdbc.query("select a.id, a.display_name, a.email, r.name, a.status" + from + " order by a.display_name limit ?", (rs, i) -> new Hit(rs.getString(1), rs.getString(2), rs.getString(3) + " · " + label(rs.getString(4)), rs.getString(5), "/administrators"), like, like, like, PER_GROUP);
        return new Group("admins", "Administrators", total == null ? 0 : total, hits, null);
    }

    private Group content(String kind, long id, String link) {
        Map<String, Object> c = downstream.contentGet(kind, id);
        String lbl = kind.substring(0, 1).toUpperCase() + kind.substring(1);
        String one = switch (kind) { case "posts" -> "Post"; case "comments" -> "Comment"; default -> "Story"; };
        if (c == null) return new Group(kind, lbl, 0, List.of(), null);
        Object text = c.get("content") != null ? c.get("content") : c.get("caption");
        return new Group(kind, lbl, 1, List.of(new Hit(String.valueOf(id), one + " #" + id, join(c.get("username") == null ? null : "@" + c.get("username"), text == null ? null : cut(String.valueOf(text))), String.valueOf(c.get("moderationStatus")), link + id)), null);
    }

    private Group group(long id) {
        Map<String, Object> g = downstream.groupGet(id);
        if (g == null) return new Group("groups", "Groups", 0, List.of(), null);
        return new Group("groups", "Groups", 1, List.of(new Hit(String.valueOf(id), String.valueOf(g.get("name")), "Group #" + id, String.valueOf(g.get("moderationStatus")), "/groups/" + id)), null);
    }

    // ---------------------------------------------------------------- helpers
    private Group guard(String key, String lbl, Supplier<Group> s) {
        try { return s.get(); }
        catch (ApiException e) { return new Group(key, lbl, 0, List.of(), e.getMessage()); }   // e.g. "auth-service is unavailable"
        catch (Exception e) { return new Group(key, lbl, 0, List.of(), "Unavailable right now"); }
    }
    static Long idOf(String q) { var m = ID.matcher(q); return m.matches() ? Long.parseLong(m.group(1)) : null; }
    private static String label(String v) { return v == null ? "" : v.replace('_', ' ').toLowerCase().replaceFirst("^\\w", v.substring(0, 1)); }
    private static String cut(String s) { return s == null ? "" : s.length() > 80 ? s.substring(0, 80) + "…" : s; }
    private static String join(Object a, Object b) {
        String x = a == null ? "" : String.valueOf(a), y = b == null ? "" : String.valueOf(b);
        return x.isBlank() ? y : y.isBlank() ? x : x + " · " + y;
    }
}
