package com.socialmedia.admin.groups;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.content.ContentModerationService;
import com.socialmedia.admin.reports.ReportRepositories;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.security.TokenHasher;
import com.socialmedia.admin.users.DownstreamClient;
import com.socialmedia.admin.users.ModerationAction;
import com.socialmedia.admin.users.UserRepositories;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Group moderation. Metadata only: this service never reads group messages. A restriction limits sending to group admins; a
 * suspension makes the group read-only and blocks adding members. Both are enforced in chats-service and are fully reversible.
 */
@Service
public class GroupModerationService {
    static final Map<String, String> OP_TO_ACTION = Map.of("RESTRICT", "GROUP_RESTRICT", "SUSPEND", "GROUP_SUSPEND", "RESTORE", "GROUP_RESTORE");
    static final Map<String, String> AUDIT = Map.of("RESTRICT", "GROUP_RESTRICTED", "SUSPEND", "GROUP_SUSPENDED", "RESTORE", "GROUP_RESTORED");

    private final DownstreamClient downstream;
    private final UserRepositories.Actions actions;
    private final ReportRepositories.Reports reports;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final ContentModerationService content;

    private final com.socialmedia.admin.usernotify.UserNotifier notifier;

    public GroupModerationService(DownstreamClient downstream, UserRepositories.Actions actions, ReportRepositories.Reports reports, AuditService audit,
                                  JdbcTemplate jdbc, ObjectMapper mapper, ContentModerationService content, com.socialmedia.admin.usernotify.UserNotifier notifier) {
        this.notifier = notifier; this.downstream = downstream; this.actions = actions; this.reports = reports; this.audit = audit; this.jdbc = jdbc; this.mapper = mapper; this.content = content;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> list(Map<String, Object> params) {
        Map<String, Object> res = downstream.groupList(params);
        List<Map<String, Object>> items = (List<Map<String, Object>>) res.get("items");
        List<Long> ids = items.stream().map(i -> ((Number) i.get("id")).longValue()).toList();
        Map<Long, Long> counts = new HashMap<>();
        Map<Long, String> owners = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] r : reports.countByTargets(ids)) if ("GROUP".equals(r[0])) counts.put((Long) r[1], (Long) r[2]);
            owners = downstream.usernames(items.stream().map(i -> ((Number) i.get("ownerId")).longValue()).collect(java.util.stream.Collectors.toSet()));
        }
        for (Map<String, Object> i : items) {
            i.put("reportCount", counts.getOrDefault(((Number) i.get("id")).longValue(), 0L));
            i.put("ownerUsername", owners.get(((Number) i.get("ownerId")).longValue()));
        }
        int size = ((Number) params.get("size")).intValue();
        long total = ((Number) res.get("totalItems")).longValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items); out.put("page", params.get("page")); out.put("size", size);
        out.put("totalItems", total); out.put("totalPages", (int) Math.ceil(total / (double) size));
        return out;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> detail(Long id) {
        Map<String, Object> g = downstream.groupGet(id);
        if (g == null) throw new ApiException(HttpStatus.NOT_FOUND, "Group not found");
        Set<Long> uids = new HashSet<>();
        uids.add(((Number) g.get("ownerId")).longValue());
        ((List<Map<String, Object>>) g.get("members")).forEach(m -> uids.add(((Number) m.get("userId")).longValue()));
        ((List<Map<String, Object>>) g.get("bannedMembers")).forEach(m -> uids.add(((Number) m.get("userId")).longValue()));
        Map<Long, String> names = downstream.usernames(uids);
        g.put("ownerUsername", names.get(((Number) g.get("ownerId")).longValue()));
        for (String k : List.of("members", "bannedMembers")) ((List<Map<String, Object>>) g.get(k)).forEach(m -> m.put("username", names.get(((Number) m.get("userId")).longValue())));
        g.put("history", actions.findByTargetTypeAndTargetIdOrderByCreatedAtDesc("GROUP", String.valueOf(id)).stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId()); m.put("type", a.getActionType()); m.put("reason", a.getReason()); m.put("status", a.getStatus()); m.put("issuedBy", a.getIssuedBy()); m.put("createdAt", a.getCreatedAt());
            return m;
        }).toList());
        g.put("reports", reports.findTop20ByTargetTypeAndTargetIdOrderByCreatedAtDesc("GROUP", id).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId()); m.put("reportNumber", r.getReportNumber()); m.put("reason", r.getReason()); m.put("status", r.getStatus()); m.put("createdAt", r.getCreatedAt());
            return m;
        }).toList());
        // Reports about individual messages in this group: ids and numbers only, never content.
        g.put("messageReports", jdbc.queryForList("select r.id, r.report_number as reportNumber, r.reason, r.status from chat_report_meta m join reports r on r.id = m.report_id where m.conversation_id = ? order by r.id desc limit 20", id));
        return g;
    }

    public record Input(String reason, Long relatedReportId, String internalNotes, String idempotencyKey) {}

    @Transactional
    public Long act(Long id, String op, Input in, AdminPrincipal actor) {
        String actionType = OP_TO_ACTION.get(op);
        if (actionType == null) throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported action");
        String key = in.idempotencyKey() == null ? null : TokenHasher.sha256(in.idempotencyKey()).substring(0, 64);
        if (key != null) { var e = actions.findByIdempotencyKey(key); if (e.isPresent()) return e.get().getId(); }
        Map<String, Object> g = downstream.groupGet(id);
        if (g == null) throw new ApiException(HttpStatus.NOT_FOUND, "Group not found");
        String cur = String.valueOf(g.get("moderationStatus"));
        switch (op) {
            case "RESTRICT" -> { if (!"ACTIVE".equals(cur)) throw new ApiException(HttpStatus.CONFLICT, "Group is already " + cur.toLowerCase()); }
            case "SUSPEND" -> { if ("SUSPENDED".equals(cur)) throw new ApiException(HttpStatus.CONFLICT, "Group is already suspended"); }
            default -> { if ("ACTIVE".equals(cur)) throw new ApiException(HttpStatus.CONFLICT, "Group is already active"); }
        }
        Instant now = Instant.now();
        ModerationAction a = new ModerationAction();
        a.setTargetType("GROUP"); a.setTargetId(String.valueOf(id)); a.setUserId(((Number) g.get("ownerId")).longValue()); // owner, so it appears in their history
        a.setActionType(actionType); a.setReason(in.reason()); a.setRelatedReportId(in.relatedReportId()); a.setIssuedBy(actor.id());
        a.setStartAt(now); a.setInternalNotes(in.internalNotes()); a.setIdempotencyKey(key);
        a = actions.save(a);
        if (!"RESTORE".equals(op)) {
            try { jdbc.update("insert into content_evidence (target_type, target_id, action_id, snapshot, captured_by, captured_at) values (?,?,?,?,?,?)", "GROUP", id, a.getId(), mapper.writeValueAsString(g), actor.id(), Timestamp.from(now)); }
            catch (Exception e) { throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not preserve evidence; action cancelled"); }
        } else {
            for (ModerationAction prev : actions.findByTargetTypeAndTargetIdAndStatus("GROUP", String.valueOf(id), ModerationAction.ACTIVE)) {
                if (!"GROUP_RESTORE".equals(prev.getActionType()) && !prev.getId().equals(a.getId())) { prev.setStatus(ModerationAction.REVERSED); prev.setReversedBy(actor.id()); prev.setReversedAt(now); prev.setReversalReason(in.reason()); }
            }
        }
        jdbc.update("insert into content_dirty (target_type, target_id, since, attempts) values ('GROUP', ?, ?, 0) on duplicate key update since = since", id, Timestamp.from(now));
        audit.record(new Entry(AUDIT.get(op), "GROUP", String.valueOf(id), in.relatedReportId(), "status=" + cur, "status=" + ContentModerationService.GROUP_ACTION_TO_STATUS.get(actionType), in.reason()));
        notifier.notify(a.getUserId(), "GROUP_" + switch (op) { case "RESTRICT" -> "RESTRICTED"; case "SUSPEND" -> "SUSPENDED"; default -> "RESTORED"; }, "ACTION", a.getId(), null, String.valueOf(g.get("name")), null);
        return a.getId();
    }

    public boolean trySync(Long id) { return content.trySync("GROUP", id); }
}
