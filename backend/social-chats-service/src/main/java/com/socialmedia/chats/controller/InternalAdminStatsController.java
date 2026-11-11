package com.socialmedia.chats.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Aggregate counts only - never message content. Guarded by InternalServiceAuthFilter (X-Internal-Secret). */
@RestController
@RequestMapping("/internal/admin")
public class InternalAdminStatsController {
    private final JdbcTemplate jdbc;
    public InternalAdminStatsController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping("/stats")
    public Map<String, Long> stats() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("directConversations", count("select count(*) from conversations where type = 'DIRECT'"));
        m.put("groupConversations", count("select count(*) from conversations where type = 'GROUP'"));
        return m;
    }

    private long count(String sql) { Long v = jdbc.queryForObject(sql, Long.class); return v == null ? 0 : v; }
}
