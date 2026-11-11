package com.socialmedia.social.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

/** Per-user social counts for the admin user list/detail. Guarded by InternalServiceAuthFilter (X-Internal-Secret). */
@RestController
@RequestMapping("/internal/admin/users")
public class InternalAdminUserSummaryController {
    private final JdbcTemplate jdbc;
    public InternalAdminUserSummaryController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @PostMapping("/summaries")
    public Map<Long, Map<String, Object>> summaries(@RequestBody List<Long> ids) {
        Map<Long, Map<String, Object>> out = new LinkedHashMap<>();
        if (ids == null || ids.isEmpty() || ids.size() > 200) return out;
        String in = String.join(",", Collections.nCopies(ids.size(), "?"));
        Object[] args = ids.toArray();
        for (Long id : ids) out.put(id, new LinkedHashMap<>(Map.of("followers", 0L, "following", 0L, "posts", 0L, "verified", false)));
        count(out, "followers", "select following_id, count(*) from followers where following_id in (" + in + ") group by following_id", args);
        count(out, "following", "select follower_id, count(*) from followers where follower_id in (" + in + ") group by follower_id", args);
        count(out, "posts", "select user_id, count(*) from posts where user_id in (" + in + ") group by user_id", args);
        jdbc.query("select id, is_verified, last_seen_at from user_profiles where id in (" + in + ")", rs -> {
            Map<String, Object> m = out.get(rs.getLong(1));
            if (m != null) { m.put("verified", rs.getBoolean(2)); m.put("lastSeenAt", rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toLocalDateTime().toString()); }
        }, args);
        return out;
    }

    private void count(Map<Long, Map<String, Object>> out, String key, String sql, Object[] args) {
        jdbc.query(sql, rs -> { Map<String, Object> m = out.get(rs.getLong(1)); if (m != null) m.put(key, rs.getLong(2)); }, args);
    }
}
