package com.socialmedia.admin.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.reports.ReportRepositories;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.security.TokenHasher;
import com.socialmedia.admin.users.DownstreamClient;
import com.socialmedia.admin.users.ModerationAction;
import com.socialmedia.admin.users.UserRepositories;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Hide / remove / restrict / restore for posts and comments. Same shape as user enforcement: the decision and its history
 * live in admin_db; the resulting state is pushed (idempotently, with retry) to social-service, which owns the content and
 * filters it out of every feed/query. Evidence is copied BEFORE any change.
 */
@Service
public class ContentModerationService {
    private static final Logger log = LoggerFactory.getLogger(ContentModerationService.class);
    static final Map<String, String> OP_TO_ACTION = Map.of("HIDE", "CONTENT_HIDE", "REMOVE", "CONTENT_REMOVE", "RESTRICT", "CONTENT_RESTRICT", "RESTORE", "CONTENT_RESTORE");
    static final Map<String, String> ACTION_TO_STATUS = Map.of("CONTENT_HIDE", "HIDDEN", "CONTENT_REMOVE", "REMOVED", "CONTENT_RESTRICT", "RESTRICTED", "CONTENT_RESTORE", "VISIBLE");
    public static final Map<String, String> GROUP_ACTION_TO_STATUS = Map.of("GROUP_RESTRICT", "RESTRICTED", "GROUP_SUSPEND", "SUSPENDED", "GROUP_RESTORE", "ACTIVE");
    static final Map<String, String> AUDIT = Map.of("HIDE", "CONTENT_HIDDEN", "REMOVE", "CONTENT_REMOVED", "RESTRICT", "CONTENT_RESTRICTED", "RESTORE", "CONTENT_RESTORED");

    private final DownstreamClient downstream;
    private final UserRepositories.Actions actions;
    private final ReportRepositories.Reports reports;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    private final com.socialmedia.admin.usernotify.UserNotifier notifier;

    public ContentModerationService(DownstreamClient downstream, UserRepositories.Actions actions, ReportRepositories.Reports reports,
                                    AuditService audit, JdbcTemplate jdbc, ObjectMapper mapper, com.socialmedia.admin.usernotify.UserNotifier notifier) {
        this.notifier = notifier; this.downstream = downstream; this.actions = actions; this.reports = reports; this.audit = audit; this.jdbc = jdbc; this.mapper = mapper;
    }

    private static String path(String type) { return switch (type) { case "POST" -> "posts"; case "STORY" -> "stories"; default -> "comments"; }; }

    // ------------------------------------------------------------------ reads
    @SuppressWarnings("unchecked")
    public Map<String, Object> list(String type, Map<String, Object> params) {
        Map<String, Object> res = downstream.contentList(path(type), params);
        List<Map<String, Object>> items = (List<Map<String, Object>>) res.get("items");
        Set<Long> reviewed = reviewedIds(type, items.stream().map(i -> ((Number) i.get("id")).longValue()).toList());
        items.forEach(i -> i.put("reviewed", reviewed.contains(((Number) i.get("id")).longValue())));
        int size = ((Number) params.get("size")).intValue();
        long total = ((Number) res.get("totalItems")).longValue();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items); out.put("page", params.get("page")); out.put("size", size);
        out.put("totalItems", total); out.put("totalPages", (int) Math.ceil(total / (double) size));
        return out;
    }

    private Set<Long> reviewedIds(String type, List<Long> ids) {
        if (ids.isEmpty()) return Set.of();
        String in = String.join(",", Collections.nCopies(ids.size(), "?"));
        List<Object> args = new ArrayList<>(); args.add(type); args.addAll(ids);
        return new HashSet<>(jdbc.queryForList("select target_id from content_reviews where target_type = ? and target_id in (" + in + ")", Long.class, args.toArray()));
    }

    public Map<String, Object> detail(String type, Long id) {
        Map<String, Object> c = downstream.contentGet(path(type), id);
        if (c == null) throw new ApiException(HttpStatus.NOT_FOUND, type.equals("POST") ? "Post not found" : "Comment not found");
        c.put("history", actions.findByTargetTypeAndTargetIdOrderByCreatedAtDesc(type, String.valueOf(id)).stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId()); m.put("type", a.getActionType()); m.put("reason", a.getReason()); m.put("status", a.getStatus());
            m.put("issuedBy", a.getIssuedBy()); m.put("relatedReportId", a.getRelatedReportId()); m.put("createdAt", a.getCreatedAt());
            return m;
        }).toList());
        c.put("reports", reports.findTop20ByTargetTypeAndTargetIdOrderByCreatedAtDesc(type, id).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId()); m.put("reportNumber", r.getReportNumber()); m.put("reason", r.getReason()); m.put("status", r.getStatus()); m.put("createdAt", r.getCreatedAt());
            return m;
        }).toList());
        c.put("review", jdbc.queryForList("select reviewed_by_name as reviewedBy, note, reviewed_at as reviewedAt from content_reviews where target_type = ? and target_id = ?", type, id).stream().findFirst().orElse(null));
        if ("COMMENT".equals(type)) c.put("thread", downstream.commentThread(id));
        return c;
    }

    // --------------------------------------------------------------- commands
    public record Input(String reason, Long relatedReportId, String internalNotes, String idempotencyKey) {}

    /** @return the new action id (or the existing one on an idempotent replay) */
    @Transactional
    public Long act(String type, Long id, String op, Input in, AdminPrincipal actor) {
        String actionType = OP_TO_ACTION.get(op);
        if (actionType == null || ("RESTRICT".equals(op) && !"POST".equals(type)) || ("STORY".equals(type) && !Set.of("REMOVE", "RESTORE").contains(op)))
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported action");
        String key = in.idempotencyKey() == null ? null : TokenHasher.sha256(in.idempotencyKey()).substring(0, 64);
        if (key != null) { var existing = actions.findByIdempotencyKey(key); if (existing.isPresent()) return existing.get().getId(); }

        Map<String, Object> content = downstream.contentGet(path(type), id);
        if (content == null) throw new ApiException(HttpStatus.NOT_FOUND, "Content not found");
        String cur = String.valueOf(content.get("moderationStatus"));
        switch (op) {
            case "HIDE" -> { if (!Set.of("VISIBLE", "RESTRICTED").contains(cur)) throw new ApiException(HttpStatus.CONFLICT, "Already " + cur.toLowerCase()); }
            case "REMOVE" -> { if ("REMOVED".equals(cur)) throw new ApiException(HttpStatus.CONFLICT, "Already removed"); }
            case "RESTRICT" -> { if (!"VISIBLE".equals(cur)) throw new ApiException(HttpStatus.CONFLICT, "Only visible posts can be restricted"); }
            case "RESTORE" -> { if ("VISIBLE".equals(cur)) throw new ApiException(HttpStatus.CONFLICT, "Already visible"); }
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported action");
        }
        Instant now = Instant.now();
        ModerationAction a = new ModerationAction();
        a.setTargetType(type); a.setTargetId(String.valueOf(id));
        a.setUserId(content.get("userId") instanceof Number n ? n.longValue() : null); // author, so it shows in their history
        a.setActionType(actionType); a.setReason(in.reason()); a.setRelatedReportId(in.relatedReportId()); a.setIssuedBy(actor.id());
        a.setStartAt(now); a.setInternalNotes(in.internalNotes()); a.setIdempotencyKey(key);
        a = actions.save(a);

        if (!"RESTORE".equals(op)) saveEvidence(type, id, a.getId(), content, actor, now);
        else for (ModerationAction prev : actions.findByTargetTypeAndTargetIdAndStatus(type, String.valueOf(id), ModerationAction.ACTIVE)) {
            if (ACTION_TO_STATUS.containsKey(prev.getActionType()) && !prev.getId().equals(a.getId()) && !"CONTENT_RESTORE".equals(prev.getActionType())) {
                prev.setStatus(ModerationAction.REVERSED); prev.setReversedBy(actor.id()); prev.setReversedAt(now); prev.setReversalReason(in.reason());
            }
        }
        markDirty(type, id);
        audit.record(new Entry(AUDIT.get(op), type, String.valueOf(id), in.relatedReportId(), "status=" + cur, "status=" + ACTION_TO_STATUS.get(actionType), in.reason()));
        notifier.notify(a.getUserId(), "CONTENT_" + switch (op) { case "HIDE" -> "HIDDEN"; case "REMOVE" -> "REMOVED"; case "RESTRICT" -> "RESTRICTED"; default -> "RESTORED"; }, "ACTION", a.getId(), null, type, null);
        return a.getId();
    }

    @Transactional
    public void markReviewed(String type, Long id, String note, AdminPrincipal actor) {
        if (downstream.contentGet(path(type), id) == null) throw new ApiException(HttpStatus.NOT_FOUND, "Content not found");
        jdbc.update("""
            insert into content_reviews (target_type, target_id, reviewed_by, reviewed_by_name, note, reviewed_at) values (?,?,?,?,?,?)
            on duplicate key update reviewed_by = values(reviewed_by), reviewed_by_name = values(reviewed_by_name), note = values(note), reviewed_at = values(reviewed_at)""",
            type, id, actor.id(), actor.name(), note, Timestamp.from(Instant.now()));
        audit.record(new Entry("CONTENT_REVIEWED", type, String.valueOf(id), null, null, null, note));
    }

    private void saveEvidence(String type, Long id, Long actionId, Map<String, Object> content, AdminPrincipal actor, Instant now) {
        try {
            jdbc.update("insert into content_evidence (target_type, target_id, action_id, snapshot, captured_by, captured_at) values (?,?,?,?,?,?)",
                    type, id, actionId, mapper.writeValueAsString(content), actor.id(), Timestamp.from(now));
        } catch (Exception e) {
            // Never proceed to remove content without having preserved it.
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not preserve evidence; action cancelled");
        }
    }

    // ------------------------------------------------------------ enforcement
    private void markDirty(String type, Long id) {
        jdbc.update("insert into content_dirty (target_type, target_id, since, attempts) values (?,?,?,0) on duplicate key update since = since", type, id, Timestamp.from(Instant.now()));
    }

    /** Pushes the latest decision's state to social-service. @return true if applied */
    public boolean trySync(String type, Long id) {
        try {
            if ("GROUP".equals(type)) {
                var g = actions.findFirstByTargetTypeAndTargetIdAndActionTypeInOrderByIdDesc("GROUP", String.valueOf(id), GROUP_ACTION_TO_STATUS.keySet());
                if (g.isPresent()) downstream.setGroupStatus(id, GROUP_ACTION_TO_STATUS.get(g.get().getActionType()));
                jdbc.update("delete from content_dirty where target_type = ? and target_id = ?", type, id);
                return true;
            }
            var latest = actions.findFirstByTargetTypeAndTargetIdAndActionTypeInOrderByIdDesc(type, String.valueOf(id), ACTION_TO_STATUS.keySet());
            if (latest.isPresent()) {
                String st = ACTION_TO_STATUS.get(latest.get().getActionType());
                if ("MESSAGE".equals(type)) downstream.setMessageStatus(id, "VISIBLE".equals(st) ? "VISIBLE" : "REMOVED");
                else downstream.setContentStatus(path(type), id, st);
            }
            jdbc.update("delete from content_dirty where target_type = ? and target_id = ?", type, id);
            return true;
        } catch (Exception e) {
            String msg = String.valueOf(e.getMessage());
            jdbc.update("update content_dirty set attempts = attempts + 1, last_error = ? where target_type = ? and target_id = ?", msg.substring(0, Math.min(250, msg.length())), type, id);
            log.warn("Content sync failed for {} {}: {}", type, id, msg);
            return false;
        }
    }

    public void retryDirty() {
        jdbc.query("select target_type, target_id from content_dirty order by since limit 100", rs -> { trySync(rs.getString(1), rs.getLong(2)); });
    }
}
