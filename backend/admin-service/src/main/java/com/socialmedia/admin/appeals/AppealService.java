package com.socialmedia.admin.appeals;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.content.ContentModerationService;
import com.socialmedia.admin.notifications.NotificationService;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.settings.SettingsService;
import com.socialmedia.admin.users.EnforcementService;
import com.socialmedia.admin.users.ModerationAction;
import com.socialmedia.admin.users.UserModerationService;
import com.socialmedia.admin.users.UserRepositories;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Appeals against moderation actions. Server-side state machine + rules; every transition writes an appeal event and
 * an audit row in the same transaction as the change. Approving an appeal really reverses the action (and re-syncs
 * enforcement), it is never just a label.
 */
@Service
public class AppealService {
    public static final int ESCALATED_MIN_RANK = 80, SELF_REVIEW_OVERRIDE_RANK = 100, REVIEW_MIN_RANK = 60;
    static final Set<String> OPEN = Set.of("PENDING", "UNDER_REVIEW", "INFO_REQUESTED", "ESCALATED");
    static final Set<String> CONTENT_TYPES = Set.of("POST", "COMMENT", "STORY");

    private final JdbcTemplate jdbc;
    private final UserRepositories.Actions actions;
    private final UserModerationService users;
    private final ContentModerationService content;
    private final EnforcementService enforcement;
    private final AuditService audit;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final com.socialmedia.admin.usernotify.UserNotifier userNotifier;

    public AppealService(JdbcTemplate jdbc, UserRepositories.Actions actions, UserModerationService users, ContentModerationService content,
                         EnforcementService enforcement, AuditService audit, SettingsService settings, NotificationService notifications, com.socialmedia.admin.usernotify.UserNotifier userNotifier) {
        this.userNotifier = userNotifier; this.settings = settings; this.notifications = notifications;
        this.jdbc = jdbc; this.actions = actions; this.users = users; this.content = content; this.enforcement = enforcement; this.audit = audit;
    }

    // ---------------------------------------------------------------- intake (called by auth-service after verifying the user)
    @Transactional
    public Long submit(Long userId, Long actionId, String reason, String description) {
        ModerationAction a = actions.findById(actionId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Moderation action not found"));
        if (!userId.equals(a.getUserId())) throw new ApiException(HttpStatus.NOT_FOUND, "Moderation action not found"); // never reveal other users' actions
        validateAppealable(a, Instant.now(), Duration.ofDays(settings.getInt(SettingsService.APPEAL_WINDOW_DAYS)));
        Long open = jdbc.queryForObject("select count(*) from user_appeals where moderation_action_id = ? and status in ('PENDING','UNDER_REVIEW','INFO_REQUESTED','ESCALATED')", Long.class, actionId);
        if (open != null && open > 0) throw new ApiException(HttpStatus.CONFLICT, "An appeal for this action is already open");
        Long total = jdbc.queryForObject("select count(*) from user_appeals where moderation_action_id = ?", Long.class, actionId);
        if (total != null && total >= settings.getInt(SettingsService.APPEAL_MAX_PER_ACTION)) throw new ApiException(HttpStatus.CONFLICT, "The maximum number of appeals for this action has been reached");
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("insert into user_appeals (user_id, report_id, moderation_action_id, reason, description, status, created_at, updated_at) values (?,?,?,?,?, 'PENDING', ?, ?)",
                userId, a.getRelatedReportId(), actionId, clip(reason, 100), clip(description, 2000), now, now);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        userEvent(id, "SUBMITTED", "user:" + userId, null, "PENDING", null);
        audit.recordAs(new Entry("APPEAL_SUBMITTED", "APPEAL", String.valueOf(id), a.getRelatedReportId(), null, "PENDING", "action=" + actionId), null, "user:" + userId, "USER");
        notifications.notifyHolders("APPEAL_SUBMITTED", "appeals.review", REVIEW_MIN_RANK, null, "New appeal #" + id, "Against action #" + actionId + " (" + a.getActionType().toLowerCase().replace('_', ' ') + ")", "/appeals/" + id);
        return id;
    }

    /** Rules shared by intake and tests. */
    static void validateAppealable(ModerationAction a, Instant now, Duration window) {
        if ("CONTENT_RESTORE".equals(a.getActionType()) || "GROUP_RESTORE".equals(a.getActionType())) throw new ApiException(HttpStatus.BAD_REQUEST, "This action cannot be appealed");
        if (ModerationAction.REVERSED.equals(a.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "This action has already been reversed");
        if (a.getCreatedAt().isBefore(now.minus(window))) throw new ApiException(HttpStatus.CONFLICT, "The " + window.toDays() + "-day appeal window for this action has closed");
    }

    @Transactional
    public void respond(Long userId, Long appealId, String text) {
        Map<String, Object> ap = lock(appealId);
        if (!userId.equals(((Number) ap.get("user_id")).longValue())) throw new ApiException(HttpStatus.NOT_FOUND, "Appeal not found");
        if (!"INFO_REQUESTED".equals(ap.get("status"))) throw new ApiException(HttpStatus.CONFLICT, "No information has been requested for this appeal");
        jdbc.update("update user_appeals set status = 'UNDER_REVIEW', user_response = ?, version = version + 1, updated_at = ? where id = ?", clip(text, 2000), now(), appealId);
        userEvent(appealId, "USER_RESPONDED", "user:" + userId, "INFO_REQUESTED", "UNDER_REVIEW", null);
        audit.recordAs(new Entry("APPEAL_USER_RESPONDED", "APPEAL", String.valueOf(appealId), null, "INFO_REQUESTED", "UNDER_REVIEW", null), null, "user:" + userId, "USER");
    }

    public List<Map<String, Object>> forUser(Long userId) {
        return utc(jdbc.queryForList("select id, moderation_action_id as actionId, status, outcome, reason, info_request as infoRequest, decision_reason as decisionReason, created_at as createdAt, reviewed_at as reviewedAt from user_appeals where user_id = ? order by created_at desc limit 50", userId));
    }

    // ------------------------------------------------------------------ reads
    public Map<String, Object> list(Map<String, String> f, int page, int size, AdminPrincipal actor) {
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder(" where 1=1");
        String st = f.get("status");
        if ("OPEN".equals(st)) w.append(" and a.status in ('PENDING','UNDER_REVIEW','INFO_REQUESTED','ESCALATED')");
        else if (st != null && !st.isBlank()) { w.append(" and a.status = ?"); args.add(st); }
        if ("true".equals(f.get("mine"))) { w.append(" and a.assigned_to = ?"); args.add(actor.id()); }
        if ("true".equals(f.get("unassigned"))) w.append(" and a.assigned_to is null");
        if ("true".equals(f.get("escalated"))) w.append(" and a.escalated = 1");
        String q = f.get("q");
        if (q != null && !q.isBlank()) {
            String t = q.trim().replaceFirst("^#", "");
            if (t.matches("\\d{1,18}")) { w.append(" and (a.id = ? or a.user_id = ? or a.moderation_action_id = ?)"); long n = Long.parseLong(t); args.add(n); args.add(n); args.add(n); }
            else { w.append(" and a.reason like ?"); args.add("%" + t + "%"); }
        }
        Long total = jdbc.queryForObject("select count(*) from user_appeals a" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(size); pa.add((long) page * size);
        List<Map<String, Object>> items = utc(jdbc.queryForList("""
                select a.id, a.user_id as userId, a.moderation_action_id as actionId, m.action_type as actionType, m.target_type as targetType,
                       a.reason, a.status, a.outcome, a.escalated, a.assigned_to as assignedTo, ad.display_name as assignedName, a.created_at as createdAt, a.reviewed_at as reviewedAt
                from user_appeals a join moderation_actions m on m.id = a.moderation_action_id left join admin_accounts ad on ad.id = a.assigned_to""" + w +
                " order by field(a.status,'ESCALATED','PENDING','INFO_REQUESTED','UNDER_REVIEW') = 0, a.created_at asc limit ? offset ?", pa.toArray()));
        long t = total == null ? 0 : total;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items); out.put("page", page); out.put("size", size); out.put("totalItems", t); out.put("totalPages", (int) Math.ceil(t / (double) size));
        return out;
    }

    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = utc(jdbc.queryForList("""
                select a.id, a.user_id as userId, a.report_id as reportId, a.moderation_action_id as actionId, a.reason, a.description, a.status, a.outcome,
                       a.escalated, a.assigned_to as assignedTo, ad.display_name as assignedName, a.reviewed_by as reviewedBy, a.decision_reason as decisionReason,
                       a.info_request as infoRequest, a.user_response as userResponse, a.new_expires_at as newExpiresAt, a.version, a.created_at as createdAt, a.reviewed_at as reviewedAt
                from user_appeals a left join admin_accounts ad on ad.id = a.assigned_to where a.id = ?""", id));
        if (rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "Appeal not found");
        Map<String, Object> out = new LinkedHashMap<>(rows.get(0));
        ModerationAction m = actions.findById(((Number) out.get("actionId")).longValue()).orElse(null);
        if (m != null) {
            Map<String, Object> av = new LinkedHashMap<>();
            av.put("id", m.getId()); av.put("type", m.getActionType()); av.put("targetType", m.getTargetType()); av.put("targetId", m.getTargetId());
            av.put("reason", m.getReason()); av.put("status", m.getStatus()); av.put("issuedBy", m.getIssuedBy()); av.put("startAt", m.getStartAt());
            av.put("expiresAt", m.getExpiresAt()); av.put("evidenceReference", m.getEvidenceReference()); av.put("relatedReportId", m.getRelatedReportId()); av.put("createdAt", m.getCreatedAt());
            out.put("action", av);
        }
        out.put("events", utc(jdbc.queryForList("select id, event_type as type, admin_name as adminName, from_status as fromStatus, to_status as toStatus, note, created_at as createdAt from appeal_events where appeal_id = ? order by id", id)));
        out.put("notices", utc(jdbc.queryForList("select channel, event, status, attempts, last_error as lastError, created_at as createdAt, sent_at as sentAt from user_notification_outbox where ref_type = 'APPEAL' and ref_id = ? order by id", id)));
        out.put("otherAppeals", utc(jdbc.queryForList("select id, status, outcome, created_at as createdAt from user_appeals where user_id = ? and id <> ? order by created_at desc limit 10", out.get("userId"), id)));
        return out;
    }

    // ---------------------------------------------------------------- commands
    @Transactional
    public void claim(Long id, long version, AdminPrincipal actor) {
        Map<String, Object> ap = lockChecked(id, version);
        String from = (String) ap.get("status");
        if (!Set.of("PENDING", "UNDER_REVIEW", "ESCALATED").contains(from)) throw new ApiException(HttpStatus.CONFLICT, "This appeal cannot be claimed in its current state");
        requireEscalationRank(ap, actor);
        Long assignee = ap.get("assigned_to") == null ? null : ((Number) ap.get("assigned_to")).longValue();
        if (assignee != null && !assignee.equals(actor.id()) && actor.rank() < REVIEW_MIN_RANK) throw new ApiException(HttpStatus.CONFLICT, "Already assigned to another reviewer");
        String to = "PENDING".equals(from) ? "UNDER_REVIEW" : from;
        jdbc.update("update user_appeals set assigned_to = ?, status = ?, version = version + 1, updated_at = ? where id = ?", actor.id(), to, now(), id);
        event(id, "CLAIMED", actor, from, to, null);
        audit.record(new Entry("APPEAL_CLAIMED", "APPEAL", String.valueOf(id), null, from, to, null));
    }

    @Transactional
    public void requestInfo(Long id, long version, String message, AdminPrincipal actor) {
        Map<String, Object> ap = lockChecked(id, version);
        requireAssignedOrSenior(ap, actor);
        String from = (String) ap.get("status");
        if (!Set.of("PENDING", "UNDER_REVIEW").contains(from)) throw new ApiException(HttpStatus.CONFLICT, "Information can only be requested while the appeal is in review");
        jdbc.update("update user_appeals set status = 'INFO_REQUESTED', info_request = ?, assigned_to = coalesce(assigned_to, ?), version = version + 1, updated_at = ? where id = ?", clip(message, 1000), actor.id(), now(), id);
        event(id, "INFO_REQUESTED", actor, from, "INFO_REQUESTED", message);
        audit.record(new Entry("APPEAL_INFO_REQUESTED", "APPEAL", String.valueOf(id), null, from, "INFO_REQUESTED", message));
        userNotifier.notify(((Number) ap.get("user_id")).longValue(), "APPEAL_INFO_REQUESTED", "APPEAL", id, String.valueOf(version + 1), null, message, null);
    }

    @Transactional
    public void escalate(Long id, long version, String reason, AdminPrincipal actor) {
        Map<String, Object> ap = lockChecked(id, version);
        requireAssignedOrSenior(ap, actor);
        String from = (String) ap.get("status");
        if (!Set.of("PENDING", "UNDER_REVIEW").contains(from)) throw new ApiException(HttpStatus.CONFLICT, "This appeal cannot be escalated in its current state");
        jdbc.update("update user_appeals set status = 'ESCALATED', escalated = 1, assigned_to = null, version = version + 1, updated_at = ? where id = ?", now(), id);
        event(id, "ESCALATED", actor, from, "ESCALATED", reason);
        audit.record(new Entry("APPEAL_ESCALATED", "APPEAL", String.valueOf(id), null, from, "ESCALATED", reason));
        notifications.notifyHolders("APPEAL_ESCALATED", "appeals.review", ESCALATED_MIN_RANK, actor.id(), "Appeal #" + id + " escalated", "Needs an Admin decision", "/appeals/" + id);
    }

    /** decision = APPROVE | REDUCE | REJECT */
    @Transactional
    public void decide(Long id, long version, String decision, String reason, Instant newExpiresAt, AdminPrincipal actor) {
        Map<String, Object> ap = lockChecked(id, version);
        String from = (String) ap.get("status");
        if (!Set.of("PENDING", "UNDER_REVIEW", "ESCALATED").contains(from)) throw new ApiException(HttpStatus.CONFLICT, "This appeal cannot be decided in its current state (" + from + ")");
        requireAssignedOrSenior(ap, actor);
        requireEscalationRank(ap, actor);
        ModerationAction m = actions.findById(((Number) ap.get("moderation_action_id")).longValue()).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Moderation action not found"));
        requireNoConflictOfInterest(m, actor);
        Instant now = Instant.now();
        String outcome;
        switch (decision) {
            case "APPROVE" -> { reverse(m, reason, actor); outcome = "APPROVED"; }
            case "REDUCE" -> { reduce(m, newExpiresAt, now); outcome = "REDUCED"; }
            case "REJECT" -> outcome = "REJECTED";
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown decision");
        }
        String status = "REJECT".equals(decision) ? "REJECTED" : "APPROVE".equals(decision) ? "APPROVED" : "PARTIALLY_APPROVED";
        jdbc.update("update user_appeals set status = ?, outcome = ?, reviewed_by = ?, decision_reason = ?, reviewed_at = ?, new_expires_at = ?, assigned_to = coalesce(assigned_to, ?), version = version + 1, updated_at = ? where id = ?",
                status, outcome, actor.id(), clip(reason, 1000), Timestamp.from(now), newExpiresAt == null ? null : Timestamp.from(newExpiresAt), actor.id(), Timestamp.from(now), id);
        event(id, "DECIDED_" + outcome, actor, from, status, reason);
        audit.record(new Entry("APPEAL_" + outcome, "APPEAL", String.valueOf(id), m.getRelatedReportId(), from, status + ",action=" + m.getId(), reason));
        userNotifier.notify(((Number) ap.get("user_id")).longValue(), "APPEAL_" + outcome, "APPEAL", id, null, reason, newExpiresAt);
    }

    /** Call AFTER decide() has committed: pushes the new state to the owning service now instead of waiting for the retry sweep. */
    public String syncAfterDecision(Long appealId) {
        Long actionId = jdbc.queryForObject("select moderation_action_id from user_appeals where id = ?", Long.class, appealId);
        ModerationAction m = actions.findById(actionId).orElse(null);
        if (m == null) return "NOT_REQUIRED";
        boolean ok = true;
        if (m.getUserId() != null && (m.restrictionType() != null || "WARNING".equals(m.getActionType()))) ok = enforcement.trySync(m.getUserId());
        if (CONTENT_TYPES.contains(m.getTargetType()) && m.getActionType().startsWith("CONTENT_")) ok = content.trySync(m.getTargetType(), Long.valueOf(m.getTargetId())) && ok;
        return ok ? "APPLIED" : "PENDING_RETRY";
    }

    // ---------------------------------------------------------------- effects
    private void reverse(ModerationAction m, String reason, AdminPrincipal actor) {
        Instant now = Instant.now();
        if (m.restrictionType() != null && m.isInEffect(now)) { users.restore(m.getUserId(), List.of(m.getId()), "Appeal approved: " + reason, actor); return; } // enforces the ban-rank rule too
        if (CONTENT_TYPES.contains(m.getTargetType()) && m.getActionType().startsWith("CONTENT_") && ModerationAction.ACTIVE.equals(m.getStatus())) {
            content.act(m.getTargetType(), Long.valueOf(m.getTargetId()), "RESTORE", new ContentModerationService.Input("Appeal approved: " + reason, m.getRelatedReportId(), null, null), actor);
            return;
        }
        if (ModerationAction.ACTIVE.equals(m.getStatus()) && ("WARNING".equals(m.getActionType()) || m.restrictionType() != null)) { // warning, or a restriction that already ended
            m.setStatus(ModerationAction.REVERSED); m.setReversedBy(actor.id()); m.setReversedAt(now); m.setReversalReason("Appeal approved: " + reason);
            if (m.getUserId() != null) enforcement.markDirty(m.getUserId());
            return;
        }
        if (ModerationAction.EXPIRED.equals(m.getStatus())) { // already over: record the vindication so it stops counting as a violation
            m.setStatus(ModerationAction.REVERSED); m.setReversedBy(actor.id()); m.setReversedAt(now); m.setReversalReason("Appeal approved: " + reason);
            return;
        }
        throw new ApiException(HttpStatus.CONFLICT, "This kind of action must be reversed from its own module (" + m.getTargetType() + ")");
    }

    private void reduce(ModerationAction m, Instant newExpiresAt, Instant now) {
        if (m.getExpiresAt() == null || !ModerationAction.ACTIVE.equals(m.getStatus()) || !m.isInEffect(now))
            throw new ApiException(HttpStatus.CONFLICT, "Only an active, time-limited restriction can be shortened; approve the appeal instead");
        if (m.restrictionType() == null) throw new ApiException(HttpStatus.BAD_REQUEST, "This action has no duration to reduce");
        if (newExpiresAt == null || !newExpiresAt.isAfter(now.plusSeconds(60)) || !newExpiresAt.isBefore(m.getExpiresAt()))
            throw new ApiException(HttpStatus.BAD_REQUEST, "The new end date must be in the future and earlier than the current end date");
        m.setExpiresAt(newExpiresAt);
        enforcement.markDirty(m.getUserId());
    }

    // ------------------------------------------------------------------ rules
    private void requireNoConflictOfInterest(ModerationAction m, AdminPrincipal actor) {
        if (actor.id().equals(m.getIssuedBy()) && actor.rank() < SELF_REVIEW_OVERRIDE_RANK)
            throw new ApiException(HttpStatus.FORBIDDEN, "You issued this action, so another reviewer must decide the appeal. Escalate it instead.");
    }

    private void requireEscalationRank(Map<String, Object> ap, AdminPrincipal actor) {
        if ((isEscalated(ap.get("escalated")) || "ESCALATED".equals(ap.get("status"))) && actor.rank() < ESCALATED_MIN_RANK)
            throw new ApiException(HttpStatus.FORBIDDEN, "Escalated appeals are handled by an Admin or Super Admin");
    }

    /** tinyint(1) comes back as Boolean from MySQL Connector/J, but as a Number from other drivers/configs. */
    static boolean isEscalated(Object v) { return v instanceof Boolean b ? b : v instanceof Number n && n.intValue() == 1; }

    private void requireAssignedOrSenior(Map<String, Object> ap, AdminPrincipal actor) {
        Long assignee = ap.get("assigned_to") == null ? null : ((Number) ap.get("assigned_to")).longValue();
        if (assignee != null && !assignee.equals(actor.id()) && actor.rank() < REVIEW_MIN_RANK) throw new ApiException(HttpStatus.FORBIDDEN, "This appeal is assigned to another reviewer");
        if (assignee == null && actor.rank() < REVIEW_MIN_RANK && !"PENDING".equals(ap.get("status")) && !"UNDER_REVIEW".equals(ap.get("status")))
            throw new ApiException(HttpStatus.FORBIDDEN, "Claim this appeal first");
    }

    // ---------------------------------------------------------------- helpers
    private Map<String, Object> lock(Long id) {
        List<Map<String, Object>> r = jdbc.queryForList("select * from user_appeals where id = ? for update", id);
        if (r.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "Appeal not found");
        return r.get(0);
    }

    private Map<String, Object> lockChecked(Long id, long version) {
        Map<String, Object> ap = lock(id);
        if (((Number) ap.get("version")).longValue() != version) throw new ApiException(HttpStatus.CONFLICT, "This appeal was changed by someone else. Reload and try again.");
        return ap;
    }

    private void event(Long id, String type, AdminPrincipal actor, String from, String to, String note) {
        jdbc.update("insert into appeal_events (appeal_id, event_type, admin_id, admin_name, from_status, to_status, note, created_at) values (?,?,?,?,?,?,?,?)",
                id, type, actor == null ? null : actor.id(), actor == null ? null : actor.name(), from, to, clip(note, 1000), now());
    }
    private void userEvent(Long id, String type, String adminName, String from, String to, String note) { // user-originated
        jdbc.update("insert into appeal_events (appeal_id, event_type, admin_name, from_status, to_status, note, created_at) values (?,?,?,?,?,?,?)", id, type, adminName, from, to, clip(note, 1000), now());
    }
    /** MySQL DATETIME comes back zone-less (stored as UTC); tag it so JSON carries a "Z" and browsers show the right local time. */
    static List<Map<String, Object>> utc(List<Map<String, Object>> rows) {
        for (Map<String, Object> r : rows) r.replaceAll((k, v) -> v instanceof java.time.LocalDateTime t ? t.toInstant(java.time.ZoneOffset.UTC) : v instanceof Timestamp ts ? ts.toLocalDateTime().toInstant(java.time.ZoneOffset.UTC) : v);
        return rows;
    }
    private static Timestamp now() { return Timestamp.from(Instant.now()); }
    private static String clip(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }
}
