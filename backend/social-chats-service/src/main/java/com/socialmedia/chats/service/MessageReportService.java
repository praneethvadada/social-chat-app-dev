package com.socialmedia.chats.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Users reporting a chat message. At report time the service captures an EVIDENCE SNAPSHOT: the reported message plus a few
 * messages before it (and group membership/roles). Moderators only ever see this snapshot, via admin-service's gated and
 * audited evidence endpoint - never the live conversation - and it survives later deletion of the message.
 */
@Service
public class MessageReportService {
    static final Set<String> REASONS = Set.of("SPAM", "HARASSMENT", "HATE_SPEECH", "NUDITY", "VIOLENCE", "SCAM", "IMPERSONATION", "CHILD_SAFETY", "OTHER");
    static final int CONTEXT_MESSAGES = 5;
    static final int MAX_MEMBERS = 50;

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public MessageReportService(JdbcTemplate jdbc, ObjectMapper mapper) { this.jdbc = jdbc; this.mapper = mapper; }

    @PostConstruct
    void ensureSchema() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS message_reports (
              id BIGINT PRIMARY KEY AUTO_INCREMENT,
              reporter_id BIGINT NOT NULL,
              message_id BIGINT NOT NULL,
              conversation_id BIGINT NULL,
              conversation_type VARCHAR(10) NOT NULL,
              sender_id BIGINT NOT NULL,
              recipient_id BIGINT NULL,
              reason VARCHAR(20) NOT NULL,
              details VARCHAR(500) NULL,
              status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
              snapshot MEDIUMTEXT NOT NULL,
              created_at DATETIME(6) NOT NULL,
              UNIQUE KEY uk_mr_reporter_message (reporter_id, message_id),
              KEY idx_mr_message (message_id),
              KEY idx_mr_status_created (status, created_at)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""");
    }

    public record Result(Long id, boolean alreadyReported) {}

    @Transactional
    public Result report(Long reporterId, Long messageId, String reason, String details) {
        String r = reason == null ? "" : reason.trim().toUpperCase(Locale.ROOT);
        if (!REASONS.contains(r)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid reason");
        if (details != null && details.length() > 500) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Details must not exceed 500 characters");

        var rows = jdbc.queryForList("select id, sender_id, receiver_id, conversation_id, content, media_url, media_type, media_name, message_type, created_at, is_deleted from messages where id = ?", messageId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found");
        Map<String, Object> m = rows.get(0);
        long sender = ((Number) m.get("sender_id")).longValue();
        Long convId = m.get("conversation_id") == null ? null : ((Number) m.get("conversation_id")).longValue();
        Long receiver = m.get("receiver_id") == null ? null : ((Number) m.get("receiver_id")).longValue();
        if (!"USER".equals(m.get("message_type"))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "System messages cannot be reported");
        if (Boolean.TRUE.equals(m.get("is_deleted")) || (m.get("is_deleted") instanceof Number n && n.intValue() != 0)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found");
        if (sender == reporterId) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can't report your own message");

        String type = "DIRECT";
        Map<String, Object> conversation = new LinkedHashMap<>();
        List<Map<String, Object>> members = List.of();
        if (convId != null) {
            var c = jdbc.queryForList("select type, name, description, created_by from conversations where id = ?", convId);
            if (!c.isEmpty()) {
                type = String.valueOf(c.get(0).get("type"));
                conversation.put("id", convId); conversation.put("type", type); conversation.put("name", c.get(0).get("name"));
                conversation.put("description", c.get(0).get("description")); conversation.put("createdBy", c.get(0).get("created_by"));
            }
        }
        boolean isMember = convId != null && jdbc.queryForObject("select count(*) from conversation_members where conversation_id = ? and user_id = ?", Long.class, convId, reporterId) > 0;
        boolean isPair = reporterId == sender || (receiver != null && reporterId == receiver);
        // Only participants can report; this is what stops report-spam from reaching into conversations people are not part of.
        if (!(isMember || ("DIRECT".equals(type) && isPair))) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only report messages from your own conversations");
        if ("GROUP".equals(type)) {
            members = jdbc.queryForList("select user_id as userId, role from conversation_members where conversation_id = ? order by id limit " + MAX_MEMBERS, convId);
        }
        conversation.putIfAbsent("type", type);

        List<Map<String, Object>> context;
        if (convId != null) {
            context = jdbc.queryForList("select id, sender_id as senderId, content, media_type as mediaType, created_at as createdAt from messages where conversation_id = ? and id < ? and message_type = 'USER' and is_deleted = 0 order by id desc limit " + CONTEXT_MESSAGES, convId, messageId);
        } else {
            context = jdbc.queryForList("select id, sender_id as senderId, content, media_type as mediaType, created_at as createdAt from messages where conversation_id is null and id < ? and message_type = 'USER' and is_deleted = 0 and ((sender_id = ? and receiver_id = ?) or (sender_id = ? and receiver_id = ?)) order by id desc limit " + CONTEXT_MESSAGES, messageId, sender, receiver, receiver, sender);
        }
        Collections.reverse(context);

        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("message", Map.of("id", messageId, "senderId", sender, "content", String.valueOf(m.get("content")), "mediaUrl", Objects.toString(m.get("media_url"), ""),
                "mediaType", Objects.toString(m.get("media_type"), ""), "mediaName", Objects.toString(m.get("media_name"), ""), "createdAt", String.valueOf(m.get("created_at"))));
        snap.put("context", context); snap.put("conversation", conversation); snap.put("members", members);
        String json;
        try { json = mapper.writeValueAsString(snap); } catch (Exception e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not capture evidence"); }

        try {
            jdbc.update("insert into message_reports (reporter_id, message_id, conversation_id, conversation_type, sender_id, recipient_id, reason, details, snapshot, created_at) values (?,?,?,?,?,?,?,?,?,?)",
                    reporterId, messageId, convId, type, sender, "DIRECT".equals(type) ? (receiver != null ? receiver : null) : null, r,
                    details == null || details.isBlank() ? null : details.trim(), json, Timestamp.from(Instant.now()));
        } catch (DuplicateKeyException e) {
            return new Result(jdbc.queryForObject("select id from message_reports where reporter_id = ? and message_id = ?", Long.class, reporterId, messageId), true);
        }
        return new Result(jdbc.queryForObject("select id from message_reports where reporter_id = ? and message_id = ?", Long.class, reporterId, messageId), false);
    }
}
