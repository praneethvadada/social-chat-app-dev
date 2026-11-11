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
 * Members reporting a GROUP (as opposed to one message). The snapshot holds group metadata only - name, description, owner, member
 * ids and roles - and NO messages, so reviewing a group report never exposes conversation content.
 */
@Service
public class GroupReportService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public GroupReportService(JdbcTemplate jdbc, ObjectMapper mapper) { this.jdbc = jdbc; this.mapper = mapper; }

    @PostConstruct
    void ensureSchema() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS group_reports (
              id BIGINT PRIMARY KEY AUTO_INCREMENT,
              reporter_id BIGINT NOT NULL,
              conversation_id BIGINT NOT NULL,
              owner_id BIGINT NOT NULL,
              reason VARCHAR(20) NOT NULL,
              details VARCHAR(500) NULL,
              snapshot MEDIUMTEXT NOT NULL,
              created_at DATETIME(6) NOT NULL,
              UNIQUE KEY uk_gr_reporter_group (reporter_id, conversation_id),
              KEY idx_gr_conversation (conversation_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4""");
    }

    public record Result(Long id, boolean alreadyReported) {}

    @Transactional
    public Result report(Long reporterId, Long conversationId, String reason, String details) {
        String r = reason == null ? "" : reason.trim().toUpperCase(Locale.ROOT);
        if (!MessageReportService.REASONS.contains(r)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid reason");
        if (details != null && details.length() > 500) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Details must not exceed 500 characters");
        var c = jdbc.queryForList("select type, name, description, created_by, photo_url from conversations where id = ?", conversationId);
        if (c.isEmpty() || !"GROUP".equals(c.get(0).get("type"))) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Group not found");
        boolean member = jdbc.queryForObject("select count(*) from conversation_members where conversation_id = ? and user_id = ?", Long.class, conversationId, reporterId) > 0;
        if (!member) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only report groups you belong to");
        long owner = ((Number) c.get(0).get("created_by")).longValue();
        if (owner == reporterId) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can't report a group you own");

        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("group", Map.of("id", conversationId, "name", Objects.toString(c.get(0).get("name"), ""), "description", Objects.toString(c.get(0).get("description"), ""), "ownerId", owner));
        snap.put("members", jdbc.queryForList("select user_id as userId, role from conversation_members where conversation_id = ? order by id limit " + MessageReportService.MAX_MEMBERS, conversationId));
        String json;
        try { json = mapper.writeValueAsString(snap); } catch (Exception e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not capture evidence"); }
        try {
            jdbc.update("insert into group_reports (reporter_id, conversation_id, owner_id, reason, details, snapshot, created_at) values (?,?,?,?,?,?,?)",
                    reporterId, conversationId, owner, r, details == null || details.isBlank() ? null : details.trim(), json, Timestamp.from(Instant.now()));
            return new Result(jdbc.queryForObject("select id from group_reports where reporter_id = ? and conversation_id = ?", Long.class, reporterId, conversationId), false);
        } catch (DuplicateKeyException e) {
            return new Result(jdbc.queryForObject("select id from group_reports where reporter_id = ? and conversation_id = ?", Long.class, reporterId, conversationId), true);
        }
    }
}
