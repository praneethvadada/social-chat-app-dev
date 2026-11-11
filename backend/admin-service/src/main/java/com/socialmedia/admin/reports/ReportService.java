package com.socialmedia.admin.reports;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.persistence.criteria.*;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class ReportService {
    /** Moderators and below only see unassigned + their own reports and may only act on their own. */
    static final int SENIOR_RANK = 60;

    static final Map<String, Set<String>> TRANSITIONS = Map.of(
        "PENDING", Set.of("ASSIGNED", "UNDER_REVIEW", "INVESTIGATING", "ESCALATED", "RESOLVED", "REJECTED"),
        "ASSIGNED", Set.of("UNDER_REVIEW", "INVESTIGATING", "ESCALATED", "ACTION_REQUIRED", "RESOLVED", "REJECTED"),
        "UNDER_REVIEW", Set.of("INVESTIGATING", "ESCALATED", "ACTION_REQUIRED", "RESOLVED", "REJECTED"),
        "INVESTIGATING", Set.of("UNDER_REVIEW", "ESCALATED", "ACTION_REQUIRED", "RESOLVED", "REJECTED"),
        "ESCALATED", Set.of("INVESTIGATING", "ACTION_REQUIRED", "RESOLVED", "REJECTED"),
        "ACTION_REQUIRED", Set.of("INVESTIGATING", "RESOLVED", "REJECTED"),
        "RESOLVED", Set.of("CLOSED"), "REJECTED", Set.of("CLOSED"), "CLOSED", Set.of());
    /** Statuses a plain "change status" call may set; the rest have dedicated endpoints with extra required data. */
    static final Set<String> MANUAL_STATUSES = Set.of("UNDER_REVIEW", "INVESTIGATING", "ACTION_REQUIRED", "CLOSED");
    static final Set<String> TERMINAL = Set.of("RESOLVED", "REJECTED", "CLOSED");

    /** decision -> permission needed to record it. No decision is enforced on the target yet (see docs). */
    static final Map<String, String> DECISIONS = Map.ofEntries(
        Map.entry("NO_VIOLATION_FOUND", "reports.manage"), Map.entry("WARNING_ISSUED", "users.enforce"),
        Map.entry("CONTENT_REMOVED", "posts.moderate"), Map.entry("CONTENT_RESTRICTED", "posts.moderate"),
        Map.entry("COMMENT_REMOVED", "comments.moderate"), Map.entry("STORY_REMOVED", "stories.moderate"),
        Map.entry("USER_SUSPENDED", "users.enforce"), Map.entry("USER_BANNED", "users.enforce"),
        Map.entry("MESSAGING_RESTRICTED", "users.enforce"), Map.entry("GROUP_RESTRICTED", "groups.moderate"),
        Map.entry("GROUP_SUSPENDED", "groups.moderate"), Map.entry("GROUP_DELETED", "groups.moderate"),
        Map.entry("MESSAGE_REMOVED", "chats.evidence.view"));

    private final ReportRepositories.Reports reports;
    private final ReportRepositories.Events events;
    private final Repos.AdminAccounts admins;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final com.socialmedia.admin.notifications.NotificationService notifications;

    public ReportService(ReportRepositories.Reports reports, ReportRepositories.Events events, Repos.AdminAccounts admins,
                         AuditService audit, JdbcTemplate jdbc, ObjectMapper mapper, com.socialmedia.admin.notifications.NotificationService notifications) {
        this.notifications = notifications;
        this.reports = reports; this.events = events; this.admins = admins; this.audit = audit; this.jdbc = jdbc; this.mapper = mapper;
    }

    public record Filter(String q, String targetType, String category, String priority, String severity, List<String> status,
                         String assignedTo, Long reportedUserId, Long reporterId, Instant from, Instant to, boolean multipleOnly) {}

    // ---------------------------------------------------------------- queries
    @Transactional(readOnly = true)
    public Page<Report> list(Filter f, AdminPrincipal actor, String sort, boolean asc, int page, int size) {
        Sort s = switch (sort == null ? "" : sort) {
            case "priority" -> Sort.by(asc ? Sort.Direction.ASC : Sort.Direction.DESC, "priorityRank").and(Sort.by(Sort.Direction.DESC, "createdAt"));
            case "updatedAt" -> Sort.by(asc ? Sort.Direction.ASC : Sort.Direction.DESC, "updatedAt");
            case "status" -> Sort.by(asc ? Sort.Direction.ASC : Sort.Direction.DESC, "status");
            default -> Sort.by(asc ? Sort.Direction.ASC : Sort.Direction.DESC, "createdAt");
        };
        return reports.findAll(spec(f, actor), PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), s));
    }

    private Specification<Report> spec(Filter f, AdminPrincipal actor) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (restricted(actor)) p.add(cb.or(cb.isNull(root.get("assignedModeratorId")), cb.equal(root.get("assignedModeratorId"), actor.id())));
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase().replace("%", "") + "%";
                List<Predicate> or = new ArrayList<>(List.of(cb.like(cb.lower(root.get("reportNumber")), like),
                        cb.like(cb.lower(root.get("reporterUsername")), like), cb.like(cb.lower(root.get("reportedUsername")), like)));
                try { long n = Long.parseLong(f.q().trim()); or.add(cb.equal(root.get("targetId"), n)); or.add(cb.equal(root.get("reportedUserId"), n)); or.add(cb.equal(root.get("reporterId"), n)); } catch (NumberFormatException ignored) { }
                p.add(cb.or(or.toArray(new Predicate[0])));
            }
            eq(p, cb, root, "targetType", f.targetType()); eq(p, cb, root, "category", f.category());
            eq(p, cb, root, "priority", f.priority()); eq(p, cb, root, "severity", f.severity());
            if (f.status() != null && !f.status().isEmpty()) p.add(root.get("status").in(f.status()));
            if ("unassigned".equals(f.assignedTo())) p.add(cb.isNull(root.get("assignedModeratorId")));
            else if (f.assignedTo() != null && !f.assignedTo().isBlank()) p.add(cb.equal(root.get("assignedModeratorId"), Long.parseLong(f.assignedTo())));
            if (f.reportedUserId() != null) p.add(cb.equal(root.get("reportedUserId"), f.reportedUserId()));
            if (f.reporterId() != null) p.add(cb.equal(root.get("reporterId"), f.reporterId()));
            if (f.from() != null) p.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.from()));
            if (f.to() != null) p.add(cb.lessThan(root.get("createdAt"), f.to()));
            if (f.multipleOnly()) {
                Subquery<Long> sq = query.subquery(Long.class);
                Root<Report> o = sq.from(Report.class);
                sq.select(cb.count(o)).where(cb.equal(o.get("targetType"), root.get("targetType")), cb.equal(o.get("targetId"), root.get("targetId")));
                p.add(cb.greaterThan(sq, 1L));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
    }

    private static void eq(List<Predicate> p, CriteriaBuilder cb, Root<Report> r, String field, String v) {
        if (v != null && !v.isBlank()) p.add(cb.equal(r.get(field), v));
    }

    public Map<String, Long> targetCounts(Collection<Report> page) {
        Map<String, Long> m = new HashMap<>();
        if (page.isEmpty()) return m;
        for (Object[] row : reports.countByTargets(page.stream().map(Report::getTargetId).distinct().toList()))
            m.put(row[0] + ":" + row[1], (Long) row[2]);
        return m;
    }

    public record Detail(Report report, Map<String, Object> evidence, List<ReportEvent> events, List<Report> related,
                         long reporterSubmitted, long reportedReceived, long previousActions, long onTarget, Map<String, Object> chat) {}

    @Transactional
    public Detail detail(Long id, AdminPrincipal actor) {
        Report r = load(id, actor);
        audit.record(new Entry("REPORT_VIEWED", "REPORT", String.valueOf(id), id, null, null, null));
        Map<String, Object> evidence = Map.of();
        if (r.getEvidenceSnapshot() != null) {
            try { evidence = mapper.readValue(r.getEvidenceSnapshot(), new TypeReference<>() {}); } catch (Exception ignored) { }
        }
        long prior = jdbc.queryForObject("select count(*) from moderation_actions where user_id = ?", Long.class, r.getReportedUserId());
        List<Report> related = reports.findTop20ByTargetTypeAndTargetIdOrderByCreatedAtDesc(r.getTargetType(), r.getTargetId())
                .stream().filter(o -> !o.getId().equals(id)).toList();
        return new Detail(r, evidence, events.findByReportIdOrderByCreatedAtAsc(id), related,
                reports.countByReporterId(r.getReporterId()), reports.countByReportedUserId(r.getReportedUserId()), prior,
                reports.countByTargetTypeAndTargetId(r.getTargetType(), r.getTargetId()), chatMeta(r));
    }

    /** Metadata only (ids, conversation type/name): never message content. */
    private Map<String, Object> chatMeta(Report r) {
        if (!"MESSAGE".equals(r.getTargetType())) return null;
        var rows = jdbc.queryForList("select conversation_id as conversationId, conversation_type as conversationType, conversation_name as conversationName, message_id as messageId, sender_id as senderId, recipient_id as recipientId from chat_report_meta where report_id = ?", r.getId());
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<AdminAccount> assignees(AdminPrincipal actor) {
        if (restricted(actor)) return admins.findById(actor.id()).stream().toList();
        return admins.findAll().stream().filter(a -> AdminAccount.ACTIVE.equals(a.getStatus()) &&
                a.getRole().getPermissions().stream().anyMatch(p -> p.getPermissionKey().equals("reports.manage"))).toList();
    }

    // ---------------------------------------------------------------- commands
    @Transactional
    public Report assign(Long id, Long assigneeId, String reason, Long version, AdminPrincipal actor) {
        Report r = loadForUpdate(id, version, actor, true);
        if (TERMINAL.contains(r.getStatus())) throw conflict("Report is already " + r.getStatus());
        AdminAccount to = admins.findById(assigneeId).filter(a -> AdminAccount.ACTIVE.equals(a.getStatus())).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Assignee not found"));
        if (to.getRole().getPermissions().stream().noneMatch(p -> p.getPermissionKey().equals("reports.manage"))) throw new ApiException(HttpStatus.BAD_REQUEST, "Assignee cannot manage reports");
        if (restricted(actor)) { // moderators may only claim an unassigned report for themselves
            if (!assigneeId.equals(actor.id()) || (r.getAssignedModeratorId() != null && !r.getAssignedModeratorId().equals(actor.id())))
                throw new ApiException(HttpStatus.FORBIDDEN, "You can only claim unassigned reports for yourself");
        } else if (to.getRole().getRankLevel() >= actor.rank() && !assigneeId.equals(actor.id())) {
            // assigning to a more senior colleague is an escalation, which has its own endpoint
            throw new ApiException(HttpStatus.FORBIDDEN, "Use escalate to hand a report to someone more senior");
        }
        String prev = r.getAssignedModeratorId() == null ? null : String.valueOf(r.getAssignedModeratorId());
        r.setAssignedModeratorId(assigneeId);
        if ("PENDING".equals(r.getStatus())) r.setStatus("ASSIGNED");
        Report out = finish(r, actor, "ASSIGNMENT", "REPORT_ASSIGNED", prev, to.getDisplayName(), reason, "assignee=" + assigneeId);
        notifications.notifyAdmin(assigneeId, actor.id(), "REPORT_ASSIGNED", "Report " + r.getReportNumber() + " assigned to you", null, "/reports/" + r.getId());
        return out;
    }

    @Transactional
    public Report setPriority(Long id, String priority, String reason, Long version, AdminPrincipal actor) {
        if (!Report.PRIORITIES.contains(priority)) throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid priority");
        Report r = loadForUpdate(id, version, actor, false);
        requireOpen(r);
        String prev = r.getPriority();
        r.applyPriority(priority);
        return finish(r, actor, "PRIORITY_CHANGE", "REPORT_PRIORITY_CHANGED", prev, priority, reason, "priority=" + priority);
    }

    @Transactional
    public Report setStatus(Long id, String status, String reason, Long version, AdminPrincipal actor) {
        if (!MANUAL_STATUSES.contains(status)) throw new ApiException(HttpStatus.BAD_REQUEST, "Use the dedicated action for status " + status);
        Report r = loadForUpdate(id, version, actor, false);
        String prev = r.getStatus();
        transition(r, status);
        return finish(r, actor, "STATUS_CHANGE", "REPORT_STATUS_CHANGED", prev, status, reason, "status=" + status);
    }

    @Transactional
    public Report escalate(Long id, String reason, Long version, AdminPrincipal actor) {
        Report r = loadForUpdate(id, version, actor, false);
        String prev = r.getStatus();
        transition(r, "ESCALATED");
        r.setAssignedModeratorId(null); // returns to the senior queue
        if (r.getPriorityRank() > 1) r.applyPriority("HIGH");
        Report out = finish(r, actor, "ESCALATION", "REPORT_ESCALATED", prev, "ESCALATED", reason, "status=ESCALATED");
        notifications.notifyHolders("REPORT_ESCALATED", "reports.manage", 60, actor.id(), "Report " + r.getReportNumber() + " escalated", null, "/reports/" + r.getId());
        return out;
    }

    @Transactional
    public Report resolve(Long id, String decision, String reason, Long version, AdminPrincipal actor) {
        String perm = DECISIONS.get(decision);
        if (perm == null) throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown decision");
        if (!actor.has(perm)) throw new ApiException(HttpStatus.FORBIDDEN, "Your role cannot record this decision. Escalate the report instead.");
        Report r = loadForUpdate(id, version, actor, false);
        String prev = r.getStatus();
        transition(r, "RESOLVED");
        r.setResolutionDecision(decision); r.setResolutionReason(reason); r.setResolvedAt(Instant.now());
        return finish(r, actor, "RESOLUTION", "REPORT_RESOLVED", prev, decision, reason, "decision=" + decision);
    }

    @Transactional
    public Report reject(Long id, String reason, Long version, AdminPrincipal actor) {
        Report r = loadForUpdate(id, version, actor, false);
        String prev = r.getStatus();
        transition(r, "REJECTED");
        r.setResolutionDecision("REPORT_REJECTED"); r.setResolutionReason(reason); r.setResolvedAt(Instant.now());
        return finish(r, actor, "REJECTION", "REPORT_REJECTED", prev, "REJECTED", reason, "status=REJECTED");
    }

    @Transactional
    public ReportEvent addNote(Long id, String note, AdminPrincipal actor) {
        Report r = load(id, actor);
        if (restricted(actor) && !actor.id().equals(r.getAssignedModeratorId())) throw new ApiException(HttpStatus.FORBIDDEN, "Claim this report before annotating it");
        ReportEvent e = event(r, actor, "NOTE", null, null, note);
        audit.record(new Entry("REPORT_NOTE_ADDED", "REPORT", String.valueOf(id), id, null, null, note));
        return e;
    }

    // ---------------------------------------------------------------- helpers
    private static boolean restricted(AdminPrincipal a) { return a.has("reports.manage") && a.rank() < SENIOR_RANK; }

    /** Same visibility rules as detail(): restricted staff cannot see (or probe) other moderators' cases. */
    public Report accessible(Long id, AdminPrincipal actor) { return load(id, actor); }

    /** Evidence access is stricter than viewing: restricted staff must be the assignee. */
    public boolean isAssignedTo(Report r, AdminPrincipal actor) { return actor.id().equals(r.getAssignedModeratorId()); }
    public boolean isRestricted(AdminPrincipal actor) { return restricted(actor); }

    private Report load(Long id, AdminPrincipal actor) {
        Report r = reports.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Report not found"));
        // 404 (not 403) so restricted staff can't probe for the existence of other people's cases
        if (restricted(actor) && r.getAssignedModeratorId() != null && !r.getAssignedModeratorId().equals(actor.id()))
            throw new ApiException(HttpStatus.NOT_FOUND, "Report not found");
        return r;
    }

    /** Loads for a write: enforces ownership for restricted staff and optimistic concurrency against the client's version. */
    private Report loadForUpdate(Long id, Long version, AdminPrincipal actor, boolean claiming) {
        Report r = load(id, actor);
        if (!Objects.equals(r.getVersion(), version)) throw conflict("This report was changed by someone else. Reload and try again.");
        if (!claiming && restricted(actor) && !actor.id().equals(r.getAssignedModeratorId()))
            throw new ApiException(HttpStatus.FORBIDDEN, "Claim this report before acting on it");
        return r;
    }

    private void requireOpen(Report r) { if (TERMINAL.contains(r.getStatus())) throw conflict("Report is already " + r.getStatus()); }

    private void transition(Report r, String to) {
        if (!TRANSITIONS.getOrDefault(r.getStatus(), Set.of()).contains(to))
            throw conflict("Cannot move a " + r.getStatus() + " report to " + to);
        r.setStatus(to);
    }

    private Report finish(Report r, AdminPrincipal actor, String eventType, String auditAction, String from, String to, String reason, String newState) {
        r.setUpdatedAt(Instant.now());
        try {
            Report saved = reports.saveAndFlush(r);
            event(saved, actor, eventType, from, to, reason);
            audit.record(new Entry(auditAction, "REPORT", String.valueOf(saved.getId()), saved.getId(), "from=" + from, newState, reason));
            return saved;
        } catch (OptimisticLockingFailureException e) {
            throw conflict("This report was changed by someone else. Reload and try again.");
        }
    }

    private ReportEvent event(Report r, AdminPrincipal actor, String type, String from, String to, String body) {
        ReportEvent e = new ReportEvent();
        e.setReportId(r.getId()); e.setAdminId(actor.id()); e.setAdminName(actor.name());
        e.setEventType(type); e.setFromValue(from); e.setToValue(to); e.setBody(body);
        return events.save(e);
    }

    private static ApiException conflict(String m) { return new ApiException(HttpStatus.CONFLICT, m); }
}
