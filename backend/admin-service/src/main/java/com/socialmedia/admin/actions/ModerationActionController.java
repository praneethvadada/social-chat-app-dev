package com.socialmedia.admin.actions;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.security.AdminPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/** Read-only, central view of every moderation action (users, content, groups). Changes are made in the owning module, never here. */
@RestController
@RequestMapping("/moderation-actions")
@PreAuthorize("hasAuthority('PERM_reports.view')")
public class ModerationActionController {
    static final int NOTES_MIN_RANK = 60;
    static final Set<String> STATUSES = Set.of("ACTIVE", "EXPIRED", "REVERSED");
    private static final String SELECT = """
        select m.id, m.target_type as targetType, m.target_id as targetId, m.user_id as userId, m.action_type as actionType, m.reason, m.status,
               m.related_report_id as relatedReportId, rp.report_number as reportNumber, m.issued_by as issuedBy, ad.display_name as issuedByName,
               m.start_at as startAt, m.expires_at as expiresAt, m.evidence_reference as evidenceReference, m.notification_message as notificationMessage,
               m.internal_notes as internalNotes, m.reversed_by as reversedBy, rv.display_name as reversedByName, m.reversed_at as reversedAt,
               m.reversal_reason as reversalReason, m.created_at as createdAt
        from moderation_actions m join admin_accounts ad on ad.id = m.issued_by left join admin_accounts rv on rv.id = m.reversed_by
        left join reports rp on rp.id = m.related_report_id""";

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    public ModerationActionController(JdbcTemplate jdbc, AuditService audit) { this.jdbc = jdbc; this.audit = audit; }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String q, @RequestParam(required = false) String status, @RequestParam(required = false) String actionType,
                                    @RequestParam(required = false) String targetType, @RequestParam(required = false) Long issuedBy,
                                    @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, @AuthenticationPrincipal AdminPrincipal actor) {
        int sz = Math.min(Math.max(size, 1), 100), pg = Math.max(page, 0);
        StringBuilder w = new StringBuilder(" where 1=1"); List<Object> a = new ArrayList<>();
        if (status != null && !status.isBlank()) { if (!STATUSES.contains(status)) throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown status"); w.append(" and m.status = ?"); a.add(status); }
        if (actionType != null && !actionType.isBlank()) { w.append(" and m.action_type = ?"); a.add(actionType); }
        if (targetType != null && !targetType.isBlank()) { w.append(" and m.target_type = ?"); a.add(targetType); }
        if (issuedBy != null) { w.append(" and m.issued_by = ?"); a.add(issuedBy); }
        if (from != null && !from.isBlank()) { w.append(" and m.created_at >= ?"); a.add(Timestamp.from(parse(from, false))); }
        if (to != null && !to.isBlank()) { w.append(" and m.created_at < ?"); a.add(Timestamp.from(parse(to, true))); }
        if (q != null && !q.isBlank()) {
            String t = q.trim().replaceFirst("^#", "");
            if (t.matches("\\d{1,18}")) { w.append(" and (m.id = ? or m.user_id = ? or m.related_report_id = ? or m.target_id = ?)"); long n = Long.parseLong(t); a.add(n); a.add(n); a.add(n); a.add(t); }
            else { w.append(" and (m.reason like ? or rp.report_number = ?)"); a.add("%" + t + "%"); a.add(t.toUpperCase()); }
        }
        Long total = jdbc.queryForObject("select count(*) from moderation_actions m left join reports rp on rp.id = m.related_report_id" + w, Long.class, a.toArray());
        List<Object> pa = new ArrayList<>(a); pa.add(sz); pa.add((long) pg * sz);
        List<Map<String, Object>> items = utc(jdbc.queryForList(SELECT + w + " order by m.created_at desc, m.id desc limit ? offset ?", pa.toArray()));
        items.forEach(i -> redact(i, actor));
        long t = total == null ? 0 : total;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items); out.put("page", pg); out.put("size", sz); out.put("totalItems", t); out.put("totalPages", (int) Math.ceil(t / (double) sz));
        return out;
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable Long id, @AuthenticationPrincipal AdminPrincipal actor) {
        List<Map<String, Object>> rows = utc(jdbc.queryForList(SELECT + " where m.id = ?", id));
        if (rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "Moderation action not found");
        Map<String, Object> out = new LinkedHashMap<>(rows.get(0));
        redact(out, actor);
        out.put("appeals", utc(jdbc.queryForList("select id, status, outcome, reason, created_at as createdAt, reviewed_at as reviewedAt from user_appeals where moderation_action_id = ? order by created_at desc", id)));
        out.put("related", utc(jdbc.queryForList("select id, action_type as actionType, status, created_at as createdAt from moderation_actions where target_type = ? and target_id = ? and id <> ? order by created_at desc limit 10", out.get("targetType"), out.get("targetId"), id)));
        out.put("notices", utc(jdbc.queryForList("select channel, event, status, attempts, last_error as lastError, created_at as createdAt, sent_at as sentAt from user_notification_outbox where ref_type = 'ACTION' and ref_id = ? order by id", id)));
        audit.record(new Entry("MODERATION_ACTION_VIEWED", "MODERATION_ACTION", String.valueOf(id), null, null, null, null));
        return out;
    }

    /** Internal notes are for senior reviewers; everyone with reports.view sees the rest. */
    static void redact(Map<String, Object> m, AdminPrincipal actor) { if (actor.rank() < NOTES_MIN_RANK) m.put("internalNotes", null); }

    private static Instant parse(String s, boolean endOfDay) {
        try {
            if (s.length() == 10) { java.time.LocalDate d = java.time.LocalDate.parse(s); return (endOfDay ? d.plusDays(1) : d).atStartOfDay().toInstant(ZoneOffset.UTC); }
            return Instant.parse(s);
        } catch (Exception e) { throw new ApiException(HttpStatus.BAD_REQUEST, "Dates must look like 2026-11-09"); }
    }

    static List<Map<String, Object>> utc(List<Map<String, Object>> rows) {
        for (Map<String, Object> r : rows) r.replaceAll((k, v) -> v instanceof LocalDateTime t ? t.toInstant(ZoneOffset.UTC) : v instanceof Timestamp ts ? ts.toLocalDateTime().toInstant(ZoneOffset.UTC) : v);
        return rows;
    }
}
