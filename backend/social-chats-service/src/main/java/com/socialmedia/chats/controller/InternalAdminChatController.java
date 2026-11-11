package com.socialmedia.chats.controller;

import com.socialmedia.chats.service.MessageService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.util.*;

/**
 * For admin-service only (X-Internal-Secret, never routed by the gateway).
 * The report FEED contains metadata only - no message text. Content is available solely through the per-report evidence
 * endpoint, which admin-service calls only after permission, assignment and audit checks.
 */
@RestController
@RequestMapping("/internal/admin")
public class InternalAdminChatController {
    private final JdbcTemplate jdbc;
    private final MessageService messageService;
    public InternalAdminChatController(JdbcTemplate jdbc, MessageService messageService) { this.jdbc = jdbc; this.messageService = messageService; }

    @GetMapping("/chat-reports")
    public List<Map<String, Object>> feed(@RequestParam(defaultValue = "0") long afterId, @RequestParam(defaultValue = "200") int limit) {
        return jdbc.query("""
            select r.id, r.reporter_id, r.message_id, r.conversation_id, r.conversation_type, c.name as conversation_name,
                   r.sender_id, r.recipient_id, r.reason, r.details, r.status, r.created_at
            from message_reports r left join conversations c on c.id = r.conversation_id
            where r.id > ? order by r.id asc limit ?""", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id")); m.put("reporterId", rs.getLong("reporter_id")); m.put("messageId", rs.getLong("message_id"));
            m.put("conversationId", rs.getObject("conversation_id")); m.put("conversationType", rs.getString("conversation_type"));
            m.put("conversationName", rs.getString("conversation_name")); m.put("senderId", rs.getLong("sender_id")); m.put("recipientId", rs.getObject("recipient_id"));
            m.put("reason", rs.getString("reason")); m.put("details", rs.getString("details")); m.put("status", rs.getString("status"));
            Timestamp t = rs.getTimestamp("created_at"); m.put("createdAt", t == null ? null : t.toLocalDateTime().toString());
            return m;
        }, afterId, Math.min(Math.max(limit, 1), 500));
    }

    /** The evidence snapshot captured when the message was reported (raw JSON string). */
    @GetMapping("/chat-reports/{id}/evidence")
    public ResponseEntity<Map<String, Object>> evidence(@PathVariable Long id) {
        List<String> rows = jdbc.queryForList("select snapshot from message_reports where id = ?", String.class, id);
        return rows.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("snapshot", rows.get(0)));
    }

    public record StatusBody(String status) {}

    /** REMOVED wipes and notifies like delete-for-everyone; VISIBLE restores from the report-time snapshot. Idempotent. */
    @PostMapping("/messages/{messageId}/moderation")
    public ResponseEntity<Map<String, Object>> moderate(@PathVariable Long messageId, @RequestBody StatusBody body) {
        try {
            if ("REMOVED".equals(body.status())) return ResponseEntity.ok(Map.of("changed", messageService.moderateRemove(messageId)));
            if ("VISIBLE".equals(body.status())) {
                List<String> snaps = jdbc.queryForList("select snapshot from message_reports where message_id = ? order by id asc limit 1", String.class, messageId);
                if (snaps.isEmpty()) return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "No evidence snapshot to restore from"));
                var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(snaps.get(0)).path("message");
                String media = node.path("mediaUrl").asText("");
                return ResponseEntity.ok(Map.of("changed", messageService.moderateRestore(messageId, node.path("content").asText(""), media.isEmpty() ? null : media)));
            }
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("error", "Moderation failed"));
        }
        return ResponseEntity.badRequest().body(Map.of("error", "Invalid status"));
    }
}
