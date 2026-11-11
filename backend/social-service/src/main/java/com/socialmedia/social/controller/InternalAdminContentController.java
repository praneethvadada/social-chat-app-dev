package com.socialmedia.social.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.*;

/**
 * Admin-only content lookup and moderation for admin-service. Uses native SQL on purpose: the Post/Comment entities carry
 * an @SQLRestriction that hides HIDDEN/REMOVED rows from every JPA query, and moderators must still see them.
 * Guarded by InternalServiceAuthFilter (X-Internal-Secret); never routed by the gateway.
 */
@RestController
@RequestMapping("/internal/admin")
public class InternalAdminContentController {
    private static final Set<String> STATUSES = Set.of("VISIBLE", "HIDDEN", "REMOVED", "RESTRICTED");
    private static final Map<String, String> POST_SORT = Map.of("createdAt", "p.created_at", "likes", "p.likes_count", "comments", "p.comments_count", "reports", "report_count");
    private static final Map<String, String> COMMENT_SORT = Map.of("createdAt", "c.created_at", "reports", "report_count");

    private final JdbcTemplate jdbc;
    public InternalAdminContentController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String ts(Timestamp t) { return t == null ? null : t.toLocalDateTime().toString(); }
    private static String like(String q) { return "%" + q.trim().toLowerCase().replace("%", "") + "%"; }
    private static Long idOrNull(String q) { try { return Long.parseLong(q.trim()); } catch (NumberFormatException e) { return null; } }

    // ------------------------------------------------------------------ posts
    private static final String POST_SELECT = """
        select p.id, p.user_id, up.username, p.content, p.post_type, p.visibility, p.likes_count, p.comments_count, p.shares_count,
               p.created_at, p.moderation_status,
               (select count(*) from post_images i where i.post_id = p.id) as image_count,
               (select count(*) from reports r where r.target_type = 'POST' and r.target_id = p.id) as report_count
        from posts p left join user_profiles up on up.id = p.user_id""";

    private Map<String, Object> postRow(ResultSet rs) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id")); m.put("userId", rs.getLong("user_id")); m.put("username", rs.getString("username"));
        m.put("content", rs.getString("content")); m.put("postType", rs.getString("post_type")); m.put("visibility", rs.getString("visibility"));
        m.put("likes", rs.getInt("likes_count")); m.put("comments", rs.getInt("comments_count")); m.put("shares", rs.getInt("shares_count"));
        int images = rs.getInt("image_count");
        m.put("mediaType", images > 0 ? "IMAGE" : "NONE"); m.put("imageCount", images);
        m.put("reportCount", rs.getLong("report_count")); m.put("moderationStatus", rs.getString("moderation_status"));
        m.put("createdAt", ts(rs.getTimestamp("created_at")));
        return m;
    }

    @GetMapping("/posts")
    public Map<String, Object> posts(@RequestParam(required = false) String q, @RequestParam(required = false) Long userId,
                                     @RequestParam(required = false) String moderationStatus, @RequestParam(required = false) String visibility,
                                     @RequestParam(required = false) String mediaType, @RequestParam(defaultValue = "false") boolean reported,
                                     @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                     @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        int sz = Math.min(Math.max(size, 1), 100), off = Math.max(page, 0) * sz;
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder(" where 1=1");
        if (q != null && !q.isBlank()) {
            w.append(" and (lower(p.content) like ? or lower(up.username) like ?"); args.add(like(q)); args.add(like(q));
            Long id = idOrNull(q); if (id != null) { w.append(" or p.id = ? or p.user_id = ?"); args.add(id); args.add(id); }
            w.append(")");
        }
        if (userId != null) { w.append(" and p.user_id = ?"); args.add(userId); }
        if (moderationStatus != null && STATUSES.contains(moderationStatus)) { w.append(" and p.moderation_status = ?"); args.add(moderationStatus); }
        if (visibility != null && !visibility.isBlank()) { w.append(" and p.visibility = ?"); args.add(visibility); }
        if ("IMAGE".equals(mediaType)) w.append(" and exists (select 1 from post_images i where i.post_id = p.id)");
        if ("NONE".equals(mediaType)) w.append(" and not exists (select 1 from post_images i where i.post_id = p.id)");
        if (reported) w.append(" and exists (select 1 from reports r where r.target_type = 'POST' and r.target_id = p.id)");
        Long total = jdbc.queryForObject("select count(*) from posts p left join user_profiles up on up.id = p.user_id" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(sz); pa.add(off);
        String order = POST_SORT.getOrDefault(sort, "p.created_at") + ("asc".equalsIgnoreCase(dir) ? " asc" : " desc") + ", p.id desc";
        List<Map<String, Object>> items = jdbc.query(POST_SELECT + w + " order by " + order + " limit ? offset ?", (rs, i) -> postRow(rs), pa.toArray());
        return Map.of("items", items, "totalItems", total == null ? 0 : total);
    }

    @GetMapping("/posts/{id}")
    public ResponseEntity<Map<String, Object>> post(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbc.query(POST_SELECT + " where p.id = ?", (rs, i) -> postRow(rs), id);
        if (rows.isEmpty()) return ResponseEntity.notFound().build();
        Map<String, Object> m = rows.get(0);
        m.put("images", jdbc.queryForList("select image_url from post_images where post_id = ?", String.class, id)); // presigned by S3UrlPresigningAdvice
        return ResponseEntity.ok(m);
    }

    // --------------------------------------------------------------- comments
    private static final String COMMENT_SELECT = """
        select c.id, c.post_id, c.user_id, cu.username as author, p.user_id as post_owner_id, pu.username as post_owner,
               c.content, c.parent_comment_id, c.created_at, c.moderation_status,
               (select count(*) from comments r where r.parent_comment_id = c.id) as reply_count,
               (select count(*) from reports rp where rp.target_type = 'COMMENT' and rp.target_id = c.id) as report_count
        from comments c left join user_profiles cu on cu.id = c.user_id
                        left join posts p on p.id = c.post_id left join user_profiles pu on pu.id = p.user_id""";

    private Map<String, Object> commentRow(ResultSet rs) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id")); m.put("postId", rs.getLong("post_id")); m.put("userId", rs.getLong("user_id")); m.put("username", rs.getString("author"));
        m.put("postOwnerId", rs.getObject("post_owner_id")); m.put("postOwner", rs.getString("post_owner"));
        m.put("content", rs.getString("content")); m.put("parentCommentId", rs.getObject("parent_comment_id"));
        m.put("replyCount", rs.getLong("reply_count")); m.put("reportCount", rs.getLong("report_count"));
        m.put("moderationStatus", rs.getString("moderation_status")); m.put("createdAt", ts(rs.getTimestamp("created_at")));
        return m;
    }

    @GetMapping("/comments")
    public Map<String, Object> comments(@RequestParam(required = false) String q, @RequestParam(required = false) Long userId,
                                        @RequestParam(required = false) Long postId, @RequestParam(required = false) String moderationStatus,
                                        @RequestParam(defaultValue = "false") boolean reported,
                                        @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        int sz = Math.min(Math.max(size, 1), 100), off = Math.max(page, 0) * sz;
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder(" where 1=1");
        if (q != null && !q.isBlank()) {
            w.append(" and (lower(c.content) like ? or lower(cu.username) like ?"); args.add(like(q)); args.add(like(q));
            Long id = idOrNull(q); if (id != null) { w.append(" or c.id = ? or c.user_id = ? or c.post_id = ?"); args.add(id); args.add(id); args.add(id); }
            w.append(")");
        }
        if (userId != null) { w.append(" and c.user_id = ?"); args.add(userId); }
        if (postId != null) { w.append(" and c.post_id = ?"); args.add(postId); }
        if (moderationStatus != null && STATUSES.contains(moderationStatus)) { w.append(" and c.moderation_status = ?"); args.add(moderationStatus); }
        if (reported) w.append(" and exists (select 1 from reports rp where rp.target_type = 'COMMENT' and rp.target_id = c.id)");
        Long total = jdbc.queryForObject("select count(*) from comments c left join user_profiles cu on cu.id = c.user_id" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(sz); pa.add(off);
        String order = COMMENT_SORT.getOrDefault(sort, "c.created_at") + ("asc".equalsIgnoreCase(dir) ? " asc" : " desc") + ", c.id desc";
        List<Map<String, Object>> items = jdbc.query(COMMENT_SELECT + w + " order by " + order + " limit ? offset ?", (rs, i) -> commentRow(rs), pa.toArray());
        return Map.of("items", items, "totalItems", total == null ? 0 : total);
    }

    @GetMapping("/comments/{id}")
    public ResponseEntity<Map<String, Object>> comment(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbc.query(COMMENT_SELECT + " where c.id = ?", (rs, i) -> commentRow(rs), id);
        if (rows.isEmpty()) return ResponseEntity.notFound().build();
        Map<String, Object> m = rows.get(0);
        List<String> parent = jdbc.queryForList("select content from posts where id = ?", String.class, m.get("postId"));
        m.put("postContent", parent.isEmpty() ? null : parent.get(0));
        return ResponseEntity.ok(m);
    }

    /** The comment's top-level root plus its direct replies, oldest first. */
    @GetMapping("/comments/{id}/thread")
    public List<Map<String, Object>> thread(@PathVariable Long id) {
        Long root = id;
        for (int depth = 0; depth < 10; depth++) { // walk to the top-level comment; bounded in case of bad data
            List<Long> parent = jdbc.queryForList("select parent_comment_id from comments where id = ? and parent_comment_id is not null", Long.class, root);
            if (parent.isEmpty()) break;
            root = parent.get(0);
        }
        return jdbc.query(COMMENT_SELECT + " where c.id = ? or c.parent_comment_id = ? order by c.created_at asc", (rs, i) -> commentRow(rs), root, root);
    }


    // ---------------------------------------------------------------- stories
    private static final String STORY_SELECT = """
        select s.id, s.user_id, up.username, s.type, s.content, s.media_url, s.thumbnail_url, s.created_at, s.expires_at, s.is_deleted, s.moderation_status,
               (select count(*) from status_views v where v.status_id = s.id) as view_count,
               (select count(*) from reports r where r.target_type = 'STORY' and r.target_id = s.id) as report_count
        from statuses s left join user_profiles up on up.id = s.user_id""";

    private Map<String, Object> storyRow(ResultSet rs) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id")); m.put("userId", rs.getLong("user_id")); m.put("username", rs.getString("username"));
        m.put("storyType", rs.getString("type")); m.put("content", rs.getString("content")); m.put("mediaUrl", rs.getString("media_url")); m.put("thumbnailUrl", rs.getString("thumbnail_url"));
        m.put("createdAt", ts(rs.getTimestamp("created_at"))); m.put("expiresAt", ts(rs.getTimestamp("expires_at")));
        m.put("expired", rs.getTimestamp("expires_at") != null && rs.getTimestamp("expires_at").toLocalDateTime().isBefore(java.time.LocalDateTime.now(java.time.ZoneId.of("UTC"))));
        m.put("deletedByOwner", rs.getBoolean("is_deleted")); m.put("viewCount", rs.getLong("view_count")); m.put("reportCount", rs.getLong("report_count"));
        m.put("moderationStatus", rs.getString("moderation_status"));
        return m;
    }

    @GetMapping("/stories")
    public Map<String, Object> stories(@RequestParam(required = false) String q, @RequestParam(required = false) Long userId, @RequestParam(required = false) String moderationStatus,
                                       @RequestParam(required = false) String storyType, @RequestParam(defaultValue = "false") boolean reported,
                                       @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        int sz = Math.min(Math.max(size, 1), 100), off = Math.max(page, 0) * sz;
        List<Object> args = new ArrayList<>();
        StringBuilder w = new StringBuilder(" where 1=1");
        if (q != null && !q.isBlank()) {
            w.append(" and (lower(s.content) like ? or lower(up.username) like ?"); args.add(like(q)); args.add(like(q));
            Long id = idOrNull(q); if (id != null) { w.append(" or s.id = ? or s.user_id = ?"); args.add(id); args.add(id); }
            w.append(")");
        }
        if (userId != null) { w.append(" and s.user_id = ?"); args.add(userId); }
        if (moderationStatus != null && STATUSES.contains(moderationStatus)) { w.append(" and s.moderation_status = ?"); args.add(moderationStatus); }
        if (storyType != null && !storyType.isBlank()) { w.append(" and s.type = ?"); args.add(storyType); }
        if (reported) w.append(" and exists (select 1 from reports r where r.target_type = 'STORY' and r.target_id = s.id)");
        Long total = jdbc.queryForObject("select count(*) from statuses s left join user_profiles up on up.id = s.user_id" + w, Long.class, args.toArray());
        List<Object> pa = new ArrayList<>(args); pa.add(sz); pa.add(off);
        String order = ("reports".equals(sort) ? "report_count" : "s.created_at") + ("asc".equalsIgnoreCase(dir) ? " asc" : " desc") + ", s.id desc";
        List<Map<String, Object>> items = jdbc.query(STORY_SELECT + w + " order by " + order + " limit ? offset ?", (rs, i) -> storyRow(rs), pa.toArray());
        return Map.of("items", items, "totalItems", total == null ? 0 : total);
    }

    @GetMapping("/stories/{id}")
    public ResponseEntity<Map<String, Object>> story(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbc.query(STORY_SELECT + " where s.id = ?", (rs, i) -> storyRow(rs), id);
        return rows.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(rows.get(0));
    }

    /** VISIBLE or REMOVED only. Idempotent. The owner's own deletion flag (is_deleted) is left untouched. */
    @PostMapping("/stories/{id}/moderation")
    @Transactional
    public ResponseEntity<Map<String, Object>> moderateStory(@PathVariable Long id, @RequestBody ModerationRequest req) {
        if (!"VISIBLE".equals(req.status()) && !"REMOVED".equals(req.status())) return ResponseEntity.badRequest().body(Map.of("error", "Invalid status"));
        List<String> cur = jdbc.queryForList("select moderation_status from statuses where id = ? for update", String.class, id);
        if (cur.isEmpty()) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Story not found"));
        jdbc.update("update statuses set moderation_status = ? where id = ?", req.status(), id);
        return ResponseEntity.ok(Map.of("previousStatus", cur.get(0), "status", req.status()));
    }

    // ------------------------------------------------------------ moderation
    public record ModerationRequest(String status) {}

    /** Idempotent: setting the state a row is already in changes nothing. RESTRICTED remembers the prior visibility for exact restore. */
    @PostMapping("/posts/{id}/moderation")
    @Transactional
    public ResponseEntity<Map<String, Object>> moderatePost(@PathVariable Long id, @RequestBody ModerationRequest req) {
        if (req.status() == null || !STATUSES.contains(req.status())) return ResponseEntity.badRequest().body(Map.of("error", "Invalid status"));
        List<Map<String, Object>> cur = jdbc.queryForList("select moderation_status, visibility, is_public, moderation_prev_visibility, moderation_prev_public from posts where id = ? for update", id);
        if (cur.isEmpty()) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Post not found"));
        Map<String, Object> r = cur.get(0);
        String previous = (String) r.get("moderation_status");
        switch (req.status()) {
            case "RESTRICTED" -> {
                if (r.get("moderation_prev_visibility") == null)
                    jdbc.update("update posts set moderation_prev_visibility = visibility, moderation_prev_public = is_public where id = ?", id);
                jdbc.update("update posts set visibility = 'CLOSE_FRIENDS', is_public = 0 where id = ?", id);
            }
            case "VISIBLE" -> {
                if (r.get("moderation_prev_visibility") != null) {
                    jdbc.update("update posts set visibility = moderation_prev_visibility, is_public = coalesce(moderation_prev_public, is_public), moderation_prev_visibility = null, moderation_prev_public = null where id = ?", id);
                }
            }
            default -> { /* HIDDEN / REMOVED keep any saved prior visibility so a later restore still recovers it */ }
        }
        jdbc.update("update posts set moderation_status = ? where id = ?", req.status(), id);
        return ResponseEntity.ok(Map.of("previousStatus", previous, "status", req.status()));
    }

    @PostMapping("/comments/{id}/moderation")
    @Transactional
    public ResponseEntity<Map<String, Object>> moderateComment(@PathVariable Long id, @RequestBody ModerationRequest req) {
        if (req.status() == null || !STATUSES.contains(req.status())) return ResponseEntity.badRequest().body(Map.of("error", "Invalid status"));
        List<Map<String, Object>> cur = jdbc.queryForList("select moderation_status, post_id from comments where id = ? for update", id);
        if (cur.isEmpty()) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Comment not found"));
        String previous = (String) cur.get(0).get("moderation_status");
        boolean wasShown = !Set.of("HIDDEN", "REMOVED").contains(previous), willShow = !Set.of("HIDDEN", "REMOVED").contains(req.status());
        jdbc.update("update comments set moderation_status = ? where id = ?", req.status(), id);
        // keep the post's visible comment counter honest (never below zero)
        if (wasShown && !willShow) jdbc.update("update posts set comments_count = greatest(comments_count - 1, 0) where id = ?", cur.get(0).get("post_id"));
        if (!wasShown && willShow) jdbc.update("update posts set comments_count = comments_count + 1 where id = ?", cur.get(0).get("post_id"));
        return ResponseEntity.ok(Map.of("previousStatus", previous, "status", req.status()));
    }
}
