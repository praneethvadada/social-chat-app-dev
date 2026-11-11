package com.socialmedia.admin.policies;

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
import java.util.regex.Pattern;

/**
 * Maker/checker policy management. Content only becomes the ACTIVE policy through an approved revision; the author of a
 * revision cannot approve it (rank 100 may, audited). Every transition is audited in the same transaction.
 */
@Service
public class PolicyService {
    public static final Set<String> ACTIONS = Set.of("NONE", "WARN", "RESTRICT", "SUSPEND", "REMOVE_CONTENT", "BAN");
    public static final Set<String> SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    static final Pattern KEY = Pattern.compile("^[a-z0-9][a-z0-9-]{2,58}[a-z0-9]$");
    static final int SELF_APPROVE_OVERRIDE_RANK = 100, EDIT_ANY_DRAFT_RANK = 80;

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final com.socialmedia.admin.notifications.NotificationService notifications;
    public PolicyService(JdbcTemplate jdbc, AuditService audit, com.socialmedia.admin.notifications.NotificationService notifications) { this.jdbc = jdbc; this.audit = audit; this.notifications = notifications; }

    public record Draft(String title, String category, String summary, String body, String defaultAction, String severity, String changeNote) {}

    // ------------------------------------------------------------------ reads
    public Map<String, Object> list(String status, String q, int page, int size) {
        StringBuilder w = new StringBuilder(" where 1=1"); List<Object> a = new ArrayList<>();
        if ("PENDING".equals(status)) w.append(" and exists (select 1 from policy_revisions r where r.policy_id = p.id and r.status = 'PENDING_APPROVAL')");
        else if (status != null && !status.isBlank()) { w.append(" and p.status = ?"); a.add(status); }
        if (q != null && !q.isBlank()) { w.append(" and (p.policy_key like ? or coalesce(ar.title, lr.title) like ?)"); a.add("%" + q.trim() + "%"); a.add("%" + q.trim() + "%"); }
        String from = " from policies p left join policy_revisions ar on ar.id = p.active_revision_id left join policy_revisions lr on lr.id = (select max(id) from policy_revisions where policy_id = p.id)";
        Long total = jdbc.queryForObject("select count(*)" + from + w, Long.class, a.toArray());
        List<Object> pa = new ArrayList<>(a); pa.add(size); pa.add((long) page * size);
        List<Map<String, Object>> items = utc(jdbc.queryForList("""
            select p.id, p.policy_key as policyKey, p.status, coalesce(ar.title, lr.title) as title, coalesce(ar.category, lr.category) as category,
                   ar.revision_no as activeRevision, ar.severity as severity, ar.default_action as defaultAction, p.updated_at as updatedAt,
                   (select r.status from policy_revisions r where r.policy_id = p.id and r.status in ('DRAFT','PENDING_APPROVAL') limit 1) as openRevisionStatus""" + from + w + " order by p.updated_at desc limit ? offset ?", pa.toArray()));
        long t = total == null ? 0 : total;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items); out.put("page", page); out.put("size", size); out.put("totalItems", t); out.put("totalPages", (int) Math.ceil(t / (double) size));
        return out;
    }

    /** Active policies only: what reviewers should apply. */
    public List<Map<String, Object>> active() {
        return utc(jdbc.queryForList("select p.id, p.policy_key as policyKey, r.title, r.category, r.summary, r.body, r.default_action as defaultAction, r.severity, r.revision_no as revisionNo from policies p join policy_revisions r on r.id = p.active_revision_id where p.status = 'ACTIVE' order by r.category, r.title"));
    }

    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = utc(jdbc.queryForList("select id, policy_key as policyKey, status, active_revision_id as activeRevisionId, created_by as createdBy, created_at as createdAt, updated_at as updatedAt from policies where id = ?", id));
        if (rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "Policy not found");
        Map<String, Object> out = new LinkedHashMap<>(rows.get(0));
        out.put("revisions", utc(jdbc.queryForList("select id, revision_no as revisionNo, title, category, summary, body, default_action as defaultAction, severity, status, change_note as changeNote, created_by as createdBy, created_by_name as createdByName, submitted_at as submittedAt, decided_by_name as decidedByName, decision_reason as decisionReason, decided_at as decidedAt, created_at as createdAt, version from policy_revisions where policy_id = ? order by revision_no desc", id)));
        return out;
    }

    // ---------------------------------------------------------------- commands
    @Transactional
    public Long create(String key, Draft d, AdminPrincipal actor) {
        if (key == null || !KEY.matcher(key).matches()) throw new ApiException(HttpStatus.BAD_REQUEST, "Key must be 4-60 characters: lowercase letters, digits and hyphens");
        validate(d);
        Integer dup = jdbc.queryForObject("select count(*) from policies where policy_key = ?", Integer.class, key);
        if (dup != null && dup > 0) throw new ApiException(HttpStatus.CONFLICT, "A policy with this key already exists");
        Timestamp now = now();
        jdbc.update("insert into policies (policy_key, status, created_by, created_at, updated_at) values (?, 'DRAFT', ?, ?, ?)", key, actor.id(), now, now);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        insertRevision(id, 1, d, actor, now);
        audit.record(new Entry("POLICY_CREATED", "POLICY", String.valueOf(id), null, null, "DRAFT", key));
        return id;
    }

    /** Starts a new revision of an existing policy, seeded from its active text. */
    @Transactional
    public void newRevision(Long id, Draft d, AdminPrincipal actor) {
        lockPolicy(id, true);
        if (openRevision(id) != null) throw new ApiException(HttpStatus.CONFLICT, "This policy already has a revision in progress");
        validate(d);
        Integer next = jdbc.queryForObject("select coalesce(max(revision_no),0)+1 from policy_revisions where policy_id = ?", Integer.class, id);
        insertRevision(id, next, d, actor, now());
        touch(id);
        audit.record(new Entry("POLICY_REVISION_STARTED", "POLICY", String.valueOf(id), null, null, "DRAFT rev " + next, d.changeNote()));
    }

    @Transactional
    public void editDraft(Long id, long version, Draft d, AdminPrincipal actor) {
        lockPolicy(id, true);
        Map<String, Object> r = requireOpen(id, "DRAFT");
        requireOwnerOrSenior(r, actor);
        checkVersion(r, version);
        validate(d);
        jdbc.update("update policy_revisions set title=?, category=?, summary=?, body=?, default_action=?, severity=?, change_note=?, updated_at=?, version=version+1 where id=?",
                d.title().trim(), d.category().trim(), d.summary().trim(), d.body(), d.defaultAction(), d.severity(), d.changeNote(), now(), r.get("id"));
        touch(id);
        audit.record(new Entry("POLICY_DRAFT_EDITED", "POLICY", String.valueOf(id), null, null, "rev " + r.get("revision_no"), d.changeNote()));
    }

    @Transactional
    public void submit(Long id, long version, AdminPrincipal actor) {
        lockPolicy(id, true);
        Map<String, Object> r = requireOpen(id, "DRAFT");
        requireOwnerOrSenior(r, actor);
        checkVersion(r, version);
        if (r.get("change_note") == null || String.valueOf(r.get("change_note")).trim().length() < 3) throw new ApiException(HttpStatus.BAD_REQUEST, "Describe the change before submitting for approval");
        jdbc.update("update policy_revisions set status='PENDING_APPROVAL', submitted_at=?, updated_at=?, version=version+1 where id=?", now(), now(), r.get("id"));
        touch(id);
        audit.record(new Entry("POLICY_SUBMITTED", "POLICY", String.valueOf(id), null, "DRAFT", "PENDING_APPROVAL", "rev " + r.get("revision_no")));
        notifications.notifyHolders("POLICY_PENDING_APPROVAL", "policies.approve", 0, actor.id(), "Policy awaiting approval", r.get("title") + " (revision " + r.get("revision_no") + ")", "/policies/" + id);
    }

    @Transactional
    public void withdraw(Long id, long version, AdminPrincipal actor) {
        lockPolicy(id, true);
        Map<String, Object> r = requireOpen(id, "PENDING_APPROVAL");
        requireOwnerOrSenior(r, actor);
        checkVersion(r, version);
        jdbc.update("update policy_revisions set status='DRAFT', submitted_at=null, updated_at=?, version=version+1 where id=?", now(), r.get("id"));
        touch(id);
        audit.record(new Entry("POLICY_WITHDRAWN", "POLICY", String.valueOf(id), null, "PENDING_APPROVAL", "DRAFT", null));
    }

    @Transactional
    public void discardDraft(Long id, long version, AdminPrincipal actor) {
        lockPolicy(id, true);
        Map<String, Object> r = requireOpen(id, "DRAFT");
        requireOwnerOrSenior(r, actor);
        checkVersion(r, version);
        jdbc.update("update policy_revisions set status='WITHDRAWN', decided_at=?, updated_at=?, version=version+1 where id=?", now(), now(), r.get("id"));
        touch(id);
        audit.record(new Entry("POLICY_DRAFT_DISCARDED", "POLICY", String.valueOf(id), null, "DRAFT", "WITHDRAWN", "rev " + r.get("revision_no")));
    }

    @Transactional
    public void approve(Long id, long version, String reason, AdminPrincipal actor) {
        Map<String, Object> p = lockPolicy(id, true);
        Map<String, Object> r = requireOpen(id, "PENDING_APPROVAL");
        checkVersion(r, version);
        requireNotAuthor(r, actor);
        if ("ARCHIVED".equals(p.get("status"))) throw new ApiException(HttpStatus.CONFLICT, "Archived policies cannot be changed");
        Timestamp now = now();
        if (p.get("active_revision_id") != null) jdbc.update("update policy_revisions set status='SUPERSEDED', updated_at=? where id=?", now, p.get("active_revision_id"));
        jdbc.update("update policy_revisions set status='APPROVED', decided_by=?, decided_by_name=?, decision_reason=?, decided_at=?, updated_at=?, version=version+1 where id=?", actor.id(), actor.name(), clip(reason), now, now, r.get("id"));
        jdbc.update("update policies set status='ACTIVE', active_revision_id=?, updated_at=? where id=?", r.get("id"), now, id);
        audit.record(new Entry("POLICY_APPROVED", "POLICY", String.valueOf(id), null, "PENDING_APPROVAL", "ACTIVE rev " + r.get("revision_no"), reason));
        notifications.notifyAdmin(((Number) r.get("created_by")).longValue(), actor.id(), "POLICY_DECIDED", "Your policy revision was approved", r.get("title") + ": " + reason, "/policies/" + id);
    }

    @Transactional
    public void reject(Long id, long version, String reason, AdminPrincipal actor) {
        lockPolicy(id, true);
        Map<String, Object> r = requireOpen(id, "PENDING_APPROVAL");
        checkVersion(r, version);
        requireNotAuthor(r, actor);
        Timestamp now = now();
        jdbc.update("update policy_revisions set status='REJECTED', decided_by=?, decided_by_name=?, decision_reason=?, decided_at=?, updated_at=?, version=version+1 where id=?", actor.id(), actor.name(), clip(reason), now, now, r.get("id"));
        touch(id);
        audit.record(new Entry("POLICY_REJECTED", "POLICY", String.valueOf(id), null, "PENDING_APPROVAL", "REJECTED", reason));
        notifications.notifyAdmin(((Number) r.get("created_by")).longValue(), actor.id(), "POLICY_DECIDED", "Your policy revision was rejected", r.get("title") + ": " + reason, "/policies/" + id);
    }

    @Transactional
    public void archive(Long id, String reason, AdminPrincipal actor) {
        Map<String, Object> p = lockPolicy(id, true);
        if ("ARCHIVED".equals(p.get("status"))) throw new ApiException(HttpStatus.CONFLICT, "Already archived");
        if (openRevision(id) != null) throw new ApiException(HttpStatus.CONFLICT, "Resolve the revision in progress first");
        jdbc.update("update policies set status='ARCHIVED', updated_at=? where id=?", now(), id);
        audit.record(new Entry("POLICY_ARCHIVED", "POLICY", String.valueOf(id), null, String.valueOf(p.get("status")), "ARCHIVED", reason));
    }

    // ------------------------------------------------------------------ rules
    static void validate(Draft d) {
        if (d == null) throw new ApiException(HttpStatus.BAD_REQUEST, "Missing policy content");
        if (blank(d.title()) || d.title().trim().length() < 3 || d.title().length() > 150) throw new ApiException(HttpStatus.BAD_REQUEST, "Title must be 3-150 characters");
        if (blank(d.category()) || d.category().length() > 40) throw new ApiException(HttpStatus.BAD_REQUEST, "Category is required (max 40 characters)");
        if (blank(d.summary()) || d.summary().length() > 500) throw new ApiException(HttpStatus.BAD_REQUEST, "Summary is required (max 500 characters)");
        if (blank(d.body()) || d.body().trim().length() < 20 || d.body().length() > 20000) throw new ApiException(HttpStatus.BAD_REQUEST, "Policy text must be 20-20000 characters");
        if (!ACTIONS.contains(d.defaultAction())) throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown default action");
        if (!SEVERITIES.contains(d.severity())) throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown severity");
        if (d.changeNote() != null && d.changeNote().length() > 1000) throw new ApiException(HttpStatus.BAD_REQUEST, "Change note is too long");
    }

    /** Four-eyes: whoever wrote a revision cannot approve or reject it (rank 100 may). */
    static void checkNotAuthor(Long authorId, AdminPrincipal actor) {
        if (actor.id().equals(authorId) && actor.rank() < SELF_APPROVE_OVERRIDE_RANK)
            throw new ApiException(HttpStatus.FORBIDDEN, "You wrote this revision, so someone else must approve it");
    }
    private void requireNotAuthor(Map<String, Object> r, AdminPrincipal actor) { checkNotAuthor(((Number) r.get("created_by")).longValue(), actor); }

    private void requireOwnerOrSenior(Map<String, Object> r, AdminPrincipal actor) {
        if (!actor.id().equals(((Number) r.get("created_by")).longValue()) && actor.rank() < EDIT_ANY_DRAFT_RANK)
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the author or an Admin can change this revision");
    }

    // ---------------------------------------------------------------- helpers
    private Map<String, Object> lockPolicy(Long id, boolean lock) {
        List<Map<String, Object>> r = jdbc.queryForList("select * from policies where id = ?" + (lock ? " for update" : ""), id);
        if (r.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "Policy not found");
        return r.get(0);
    }
    private Map<String, Object> openRevision(Long id) {
        List<Map<String, Object>> r = jdbc.queryForList("select * from policy_revisions where policy_id = ? and status in ('DRAFT','PENDING_APPROVAL') order by id desc limit 1", id);
        return r.isEmpty() ? null : r.get(0);
    }
    private Map<String, Object> requireOpen(Long id, String status) {
        Map<String, Object> r = openRevision(id);
        if (r == null) throw new ApiException(HttpStatus.CONFLICT, "There is no revision in progress");
        if (!status.equals(r.get("status"))) throw new ApiException(HttpStatus.CONFLICT, "The revision is " + String.valueOf(r.get("status")).toLowerCase().replace('_', ' ') + ", not " + status.toLowerCase().replace('_', ' '));
        return r;
    }
    private static void checkVersion(Map<String, Object> r, long version) {
        if (((Number) r.get("version")).longValue() != version) throw new ApiException(HttpStatus.CONFLICT, "This policy was changed by someone else. Reload and try again.");
    }
    private void insertRevision(Long policyId, int no, Draft d, AdminPrincipal actor, Timestamp now) {
        jdbc.update("insert into policy_revisions (policy_id, revision_no, title, category, summary, body, default_action, severity, status, change_note, created_by, created_by_name, created_at, updated_at) values (?,?,?,?,?,?,?,?, 'DRAFT', ?,?,?,?,?)",
                policyId, no, d.title().trim(), d.category().trim(), d.summary().trim(), d.body(), d.defaultAction(), d.severity(), d.changeNote(), actor.id(), actor.name(), now, now);
    }
    private void touch(Long id) { jdbc.update("update policies set updated_at = ? where id = ?", now(), id); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static String clip(String s) { return s == null ? null : s.length() > 1000 ? s.substring(0, 1000) : s; }
    private static Timestamp now() { return Timestamp.from(Instant.now()); }
    static List<Map<String, Object>> utc(List<Map<String, Object>> rows) {
        for (Map<String, Object> r : rows) r.replaceAll((k, v) -> v instanceof LocalDateTime t ? t.toInstant(ZoneOffset.UTC) : v instanceof Timestamp ts ? ts.toLocalDateTime().toInstant(ZoneOffset.UTC) : v);
        return rows;
    }
}
