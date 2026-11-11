package com.socialmedia.chats.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.util.*;

/**
 * Group management for admin-service (X-Internal-Secret only). Group METADATA - info, owner, member ids and roles, bans, request
 * counts, permissions - and counts of messages. Never message content: there is no endpoint here that reads messages.
 */
@RestController
@RequestMapping("/internal/admin")
public class InternalAdminGroupController {
    private static final Set<String> STATUSES = Set.of("ACTIVE", "RESTRICTED", "SUSPENDED");
    private static final Map<String, String> SORTS = Map.of("createdAt", "c.created_at", "members", "member_count", "messages", "message_count", "name", "c.name");
    private final JdbcTemplate jdbc;
    public InternalAdminGroupController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String ts(Timestamp t) { return t == null ? null : t.toLocalDateTime().toString(); }

    private static final String SELECT = """
        select c.id, c.name, c.description, c.photo_url, c.created_by, c.created_at, c.moderation_status,
               (select count(*) from conversation_members m where m.conversation_id = c.id) as member_count,
               (select count(*) from messages g where g.conversation_id = c.id and g.message_type = 'USER') as message_count
        from conversations c where c.type = 'GROUP'""";

    private Map<String, Object> row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id")); m.put("name", rs.getString("name")); m.put("description", rs.getString("description")); m.put("photoUrl", rs.getString("photo_url"));
        m.put("ownerId", rs.getLong("created_by")); m.put("createdAt", ts(rs.getTimestamp("created_at"))); m.put("moderationStatus", rs.getString("moderation_status"));
        m.put("memberCount", rs.getLong("member_count")); m.put("messageCount", rs.getLong("message_count"));
        return m;
    }

    @GetMapping("/groups")
    public Map<String, Object> list(@RequestParam(required = false) String q, @RequestParam(required = false) String moderationStatus, @RequestParam(required = false) Long ownerId,
                                    @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        int sz = Math.min(Math.max(size, 1), 100), off = Math.max(page, 0) * sz;
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder();
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase().replace("%", "") + "%";
            w.append(" and (lower(c.name) like ? or lower(c.description) like ?"); args.add(like); args.add(like);
            try { long id = Long.parseLong(q.trim()); w.append(" or c.id = ? or c.created_by = ?"); args.add(id); args.add(id); } catch (NumberFormatException ignored) { }
            w.append(")");
        }
        if (moderationStatus != null && STATUSES.contains(moderationStatus)) { w.append(" and c.moderation_status = ?"); args.add(moderationStatus); }
        if (ownerId != null) { w.append(" and c.created_by = ?"); args.add(ownerId); }
        Long total = jdbc.queryForObject("select count(*) from conversations c where c.type = 'GROUP'" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(sz); pa.add(off);
        String order = SORTS.getOrDefault(sort, "c.created_at") + ("asc".equalsIgnoreCase(dir) ? " asc" : " desc") + ", c.id desc";
        return Map.of("items", jdbc.query(SELECT + w + " order by " + order + " limit ? offset ?", (rs, i) -> row(rs), pa.toArray()), "totalItems", total == null ? 0 : total);
    }

    @GetMapping("/groups/{id}")
    public ResponseEntity<Map<String, Object>> detail(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbc.query(SELECT + " and c.id = ?", (rs, i) -> row(rs), id);
        if (rows.isEmpty()) return ResponseEntity.notFound().build();
        Map<String, Object> g = rows.get(0);
        g.put("members", jdbc.queryForList("select user_id as userId, role, joined_at as joinedAt from conversation_members where conversation_id = ? order by case role when 'OWNER' then 0 when 'ADMIN' then 1 else 2 end, id limit 200", id));
        g.put("bannedMembers", jdbc.queryForList("select user_id as userId, reason, created_at as createdAt, expires_at as expiresAt from group_bans where conversation_id = ? and status = 'ACTIVE' order by created_at desc limit 100", id));
        g.put("joinRequestCount", jdbc.queryForObject("select count(*) from group_join_requests where conversation_id = ? and status = 'PENDING'", Long.class, id));
        g.put("activeInviteLinks", jdbc.queryForObject("select count(*) from group_invites where conversation_id = ?", Long.class, id));
        g.put("permissions", jdbc.queryForList("select who_can_send as send, who_can_edit_info as editInfo, who_can_add_members as addMembers, who_can_pin as pin, approve_new_members as approveNewMembers from conversations where id = ?", id).get(0));
        return ResponseEntity.ok(g);
    }

    public record StatusBody(String status) {}

    /** ACTIVE | RESTRICTED | SUSPENDED. Idempotent. Enforced in ConversationService.requirePermission. */
    @PostMapping("/groups/{id}/moderation")
    @Transactional
    public ResponseEntity<Map<String, Object>> moderate(@PathVariable Long id, @RequestBody StatusBody body) {
        if (body.status() == null || !STATUSES.contains(body.status())) return ResponseEntity.badRequest().body(Map.of("error", "Invalid status"));
        List<String> cur = jdbc.queryForList("select moderation_status from conversations where id = ? and type = 'GROUP' for update", String.class, id);
        if (cur.isEmpty()) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Group not found"));
        jdbc.update("update conversations set moderation_status = ? where id = ?", body.status(), id);
        return ResponseEntity.ok(Map.of("previousStatus", cur.get(0), "status", body.status()));
    }

    /** Metadata-only feed of group reports (the snapshot contains no messages). */
    @GetMapping("/group-reports")
    public List<Map<String, Object>> reports(@RequestParam(defaultValue = "0") long afterId, @RequestParam(defaultValue = "200") int limit) {
        return jdbc.query("select id, reporter_id, conversation_id, owner_id, reason, details, snapshot, created_at from group_reports where id > ? order by id asc limit ?", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id")); m.put("reporterId", rs.getLong("reporter_id")); m.put("conversationId", rs.getLong("conversation_id")); m.put("ownerId", rs.getLong("owner_id"));
            m.put("reason", rs.getString("reason")); m.put("details", rs.getString("details")); m.put("snapshot", rs.getString("snapshot")); m.put("createdAt", ts(rs.getTimestamp("created_at")));
            return m;
        }, afterId, Math.min(Math.max(limit, 1), 500));
    }
}
