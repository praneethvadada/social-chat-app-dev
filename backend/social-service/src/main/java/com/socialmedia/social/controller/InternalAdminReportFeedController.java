package com.socialmedia.social.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only feed of user-filed reports for admin-service, with a snapshot of the reported public content so evidence is
 * preserved even if the content is later deleted. Never includes private chat content. Guarded by InternalServiceAuthFilter.
 */
@RestController
@RequestMapping("/internal/admin")
public class InternalAdminReportFeedController {
    private final JdbcTemplate jdbc;
    public InternalAdminReportFeedController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping("/reports")
    public List<Map<String, Object>> feed(@RequestParam(defaultValue = "0") long afterId, @RequestParam(defaultValue = "200") int limit) {
        int cap = Math.min(Math.max(limit, 1), 500);
        return jdbc.query("""
                select r.id, r.reporter_id, rp.username as reporter_username, r.target_type, r.target_id, r.reported_user_id,
                       up.username as reported_username, r.reason, r.details, r.status, r.created_at
                from reports r
                left join user_profiles rp on rp.id = r.reporter_id
                left join user_profiles up on up.id = r.reported_user_id
                where r.id > ? order by r.id asc limit ?""",
            (rs, i) -> {
                Map<String, Object> m = new LinkedHashMap<>();
                String type = rs.getString("target_type");
                long targetId = rs.getLong("target_id");
                m.put("id", rs.getLong("id"));
                m.put("reporterId", rs.getLong("reporter_id"));
                m.put("reporterUsername", rs.getString("reporter_username"));
                m.put("targetType", type);
                m.put("targetId", targetId);
                m.put("reportedUserId", rs.getLong("reported_user_id"));
                m.put("reportedUsername", rs.getString("reported_username"));
                m.put("reason", rs.getString("reason"));
                m.put("details", rs.getString("details"));
                m.put("status", rs.getString("status"));
                Timestamp t = rs.getTimestamp("created_at");
                m.put("createdAt", t == null ? null : t.toLocalDateTime().toString());
                m.put("snapshot", snapshot(type, targetId));
                return m;
            }, afterId, cap);
    }

    private Map<String, Object> snapshot(String type, long targetId) {
        Map<String, Object> s = new LinkedHashMap<>();
        switch (type) {
            case "POST" -> jdbc.query("select content, visibility, created_at, likes_count, comments_count from posts where id = ?", rs -> {
                s.put("content", rs.getString("content")); s.put("visibility", rs.getString("visibility"));
                s.put("createdAt", String.valueOf(rs.getTimestamp("created_at").toLocalDateTime()));
                s.put("likes", rs.getInt("likes_count")); s.put("comments", rs.getInt("comments_count"));
            }, targetId);
            case "COMMENT" -> jdbc.query("select content, post_id, parent_comment_id, created_at from comments where id = ?", rs -> {
                s.put("content", rs.getString("content")); s.put("postId", rs.getLong("post_id"));
                s.put("createdAt", String.valueOf(rs.getTimestamp("created_at").toLocalDateTime()));
            }, targetId);
            case "USER" -> jdbc.query("select username, full_name, bio, profile_picture, is_verified from user_profiles where id = ?", rs -> {
                s.put("username", rs.getString("username")); s.put("fullName", rs.getString("full_name"));
                s.put("bio", rs.getString("bio")); s.put("profilePicture", rs.getString("profile_picture"));
                s.put("verified", rs.getBoolean("is_verified"));
            }, targetId);
            case "STORY" -> jdbc.query("select content, type, media_url, thumbnail_url, created_at, expires_at from statuses where id = ?", rs -> {
                s.put("content", rs.getString("content")); s.put("storyType", rs.getString("type")); s.put("mediaUrl", rs.getString("media_url"));
                s.put("thumbnailUrl", rs.getString("thumbnail_url"));
                s.put("createdAt", String.valueOf(rs.getTimestamp("created_at").toLocalDateTime()));
                s.put("expiresAt", String.valueOf(rs.getTimestamp("expires_at").toLocalDateTime()));
            }, targetId);
            default -> { }
        }
        if ("POST".equals(type)) {
            s.put("images", jdbc.queryForList("select image_url from post_images where post_id = ?", String.class, targetId));
        }
        s.put("targetExists", !s.isEmpty());
        return s;
    }
}
