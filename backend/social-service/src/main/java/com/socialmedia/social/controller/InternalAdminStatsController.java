package com.socialmedia.social.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Read-only aggregate counts for admin-service. Guarded by InternalServiceAuthFilter (X-Internal-Secret). */
@RestController
@RequestMapping("/internal/admin")
public class InternalAdminStatsController {
    private final JdbcTemplate jdbc;
    public InternalAdminStatsController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping("/stats")
    public Map<String, Long> stats() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("posts", count("select count(*) from posts"));
        m.put("comments", count("select count(*) from comments"));
        m.put("stories", count("select count(*) from statuses where is_deleted = false"));
        m.put("reportsTotal", count("select count(*) from reports"));
        m.put("reportsPending", count("select count(*) from reports where status = 'PENDING'"));
        m.put("reportsReviewed", count("select count(*) from reports where status = 'REVIEWED'"));
        m.put("reportsActionTaken", count("select count(*) from reports where status = 'ACTION_TAKEN'"));
        m.put("reportsDismissed", count("select count(*) from reports where status = 'DISMISSED'"));
        return m;
    }

    private long count(String sql) { Long v = jdbc.queryForObject(sql, Long.class); return v == null ? 0 : v; }
}
