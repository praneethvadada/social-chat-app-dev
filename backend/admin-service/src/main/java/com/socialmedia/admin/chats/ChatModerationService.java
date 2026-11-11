package com.socialmedia.admin.chats;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.reports.Report;
import com.socialmedia.admin.reports.ReportService;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.security.TokenHasher;
import com.socialmedia.admin.users.DownstreamClient;
import com.socialmedia.admin.users.ModerationAction;
import com.socialmedia.admin.users.UserRepositories;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Privacy model for chat moderation:
 *  1. No endpoint lists or searches conversations or messages. The only way to see message text is the evidence of ONE
 *     report, which is the snapshot chats-service captured when the participant reported it (reported message + a few prior
 *     messages), not the live conversation.
 *  2. Evidence needs the chats.evidence.view permission, a stated access reason, and - for staff below senior rank - being the
 *     report's assignee.
 *  3. Every access is audited BEFORE any content is returned. If the audit write fails, no content is returned.
 *  4. Audit rows reference ids only; message text is never written to audit logs.
 *  5. Removal must be linked to a report about that exact message.
 */
@Service
public class ChatModerationService {
    private final ReportService reportService;
    private final DownstreamClient downstream;
    private final AuditService audit;
    private final UserRepositories.Actions actions;
    private final com.socialmedia.admin.content.ContentModerationService content;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public ChatModerationService(ReportService reportService, DownstreamClient downstream, AuditService audit, UserRepositories.Actions actions,
                                 com.socialmedia.admin.content.ContentModerationService content, JdbcTemplate jdbc, ObjectMapper mapper) {
        this.reportService = reportService; this.downstream = downstream; this.audit = audit; this.actions = actions; this.content = content; this.jdbc = jdbc; this.mapper = mapper;
    }

    private Report chatReport(Long reportId, AdminPrincipal actor) {
        Report r = reportService.accessible(reportId, actor); // same visibility as the report itself (404 for others' cases)
        if (!"MESSAGE".equals(r.getTargetType()) || !"CHAT".equals(r.getSource())) throw new ApiException(HttpStatus.BAD_REQUEST, "Not a chat report");
        return r;
    }

    @Transactional
    public Map<String, Object> evidence(Long reportId, String accessReason, AdminPrincipal actor) {
        Report r = chatReport(reportId, actor);
        if (accessReason == null || accessReason.trim().length() < 3) throw new ApiException(HttpStatus.BAD_REQUEST, "State why you are accessing this evidence (X-Access-Reason)");
        if (reportService.isRestricted(actor) && !reportService.isAssignedTo(r, actor))
            throw new ApiException(HttpStatus.FORBIDDEN, "Claim this report before opening its private evidence");
        // Audit FIRST. Same transaction: if this insert fails the exception propagates and nothing is returned.
        audit.record(new Entry("CHAT_EVIDENCE_ACCESSED", "REPORT", String.valueOf(reportId), reportId, null,
                "chatReport=" + r.getSourceReportId() + ",message=" + r.getTargetId(), accessReason.trim()));
        String json = downstream.chatEvidence(r.getSourceReportId());
        if (json == null) throw new ApiException(HttpStatus.NOT_FOUND, "Evidence snapshot not found");
        Map<String, Object> out;
        try { out = mapper.readValue(json, new TypeReference<>() {}); } catch (Exception e) { throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Evidence unreadable"); }
        var latest = actions.findFirstByTargetTypeAndTargetIdAndActionTypeInOrderByIdDesc("MESSAGE", String.valueOf(r.getTargetId()), Set.of("CONTENT_REMOVE", "CONTENT_RESTORE"));
        out.put("removedByModeration", latest.isPresent() && "CONTENT_REMOVE".equals(latest.get().getActionType()));
        out.put("reportId", reportId);
        return out;
    }

    /** op = REMOVE or RESTORE. Linked to the report; decision + evidence copy already exist (snapshot at report time). */
    @Transactional
    public Long moderate(String op, Long messageId, Long reportId, String reason, String idempotencyKey, AdminPrincipal actor) {
        Report r = chatReport(reportId, actor);
        if (!r.getTargetId().equals(messageId)) throw new ApiException(HttpStatus.BAD_REQUEST, "That report is not about this message");
        if (reportService.isRestricted(actor) && !reportService.isAssignedTo(r, actor)) throw new ApiException(HttpStatus.FORBIDDEN, "Claim this report before acting on it");
        String key = idempotencyKey == null ? null : TokenHasher.sha256(idempotencyKey).substring(0, 64);
        if (key != null) { var e = actions.findByIdempotencyKey(key); if (e.isPresent()) return e.get().getId(); }

        var latest = actions.findFirstByTargetTypeAndTargetIdAndActionTypeInOrderByIdDesc("MESSAGE", String.valueOf(messageId), Set.of("CONTENT_REMOVE", "CONTENT_RESTORE"));
        boolean removed = latest.isPresent() && "CONTENT_REMOVE".equals(latest.get().getActionType());
        if ("REMOVE".equals(op) && removed) throw new ApiException(HttpStatus.CONFLICT, "Message already removed");
        if ("RESTORE".equals(op) && !removed) throw new ApiException(HttpStatus.CONFLICT, "Message is not removed");

        Instant now = Instant.now();
        ModerationAction a = new ModerationAction();
        a.setTargetType("MESSAGE"); a.setTargetId(String.valueOf(messageId)); a.setUserId(r.getReportedUserId());
        a.setActionType("REMOVE".equals(op) ? "CONTENT_REMOVE" : "CONTENT_RESTORE"); a.setReason(reason); a.setRelatedReportId(reportId);
        a.setIssuedBy(actor.id()); a.setStartAt(now); a.setIdempotencyKey(key);
        a = actions.save(a);
        if ("RESTORE".equals(op)) {
            for (ModerationAction prev : actions.findByTargetTypeAndTargetIdAndStatus("MESSAGE", String.valueOf(messageId), ModerationAction.ACTIVE)) {
                if ("CONTENT_REMOVE".equals(prev.getActionType())) { prev.setStatus(ModerationAction.REVERSED); prev.setReversedBy(actor.id()); prev.setReversedAt(now); prev.setReversalReason(reason); }
            }
        }
        jdbc.update("insert into content_dirty (target_type, target_id, since, attempts) values ('MESSAGE', ?, ?, 0) on duplicate key update since = since", messageId, java.sql.Timestamp.from(now));
        audit.record(new Entry("REMOVE".equals(op) ? "CHAT_MESSAGE_REMOVED" : "CHAT_MESSAGE_RESTORED", "MESSAGE", String.valueOf(messageId), reportId, null, "report=" + reportId, reason));
        return a.getId();
    }

    public boolean trySync(Long messageId) { return content.trySync("MESSAGE", messageId); }
}
