package com.socialmedia.admin.dashboard;

import com.socialmedia.admin.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Aggregates counts from the three mobile-facing services (internal-secret protected endpoints) plus admin-service's own
 * tables. If a downstream is unreachable the call fails with 503 naming it - zeros are never substituted.
 */
@Service
public class DashboardService {
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() {};
    private final RestClient auth, social, chats;
    private final JdbcTemplate jdbc;
    private final AnalyticsService analytics;

    public DashboardService(@Value("${services.auth-url}") String authUrl, @Value("${services.social-url}") String socialUrl,
                            @Value("${services.chats-url}") String chatsUrl, @Value("${internal.service.secret}") String secret, JdbcTemplate jdbc, AnalyticsService analytics) {
        this.analytics = analytics;
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(3000); f.setReadTimeout(5000);
        this.auth = client(authUrl, secret, f); this.social = client(socialUrl, secret, f); this.chats = client(chatsUrl, secret, f);
        this.jdbc = jdbc;
    }

    private static RestClient client(String base, String secret, SimpleClientHttpRequestFactory f) {
        return RestClient.builder().baseUrl(base).requestFactory(f).defaultHeader("X-Internal-Secret", secret).build();
    }

    private Map<String, Object> fetch(RestClient c, String name) {
        try {
            Map<String, Object> m = c.get().uri("/internal/admin/stats").retrieve().body(MAP);
            if (m == null) throw new IllegalStateException("empty");
            return m;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, name + " is unavailable");
        }
    }

    private static long n(Map<String, Object> m, String k) { return m.get(k) instanceof Number x ? x.longValue() : 0L; }

    public Map<String, Object> overview() {
        var u = fetch(auth, "auth-service"); var s = fetch(social, "social-service"); var c = fetch(chats, "chats-service");
        long suspended = count("SUSPENSION"), banned = count("BAN");
        long appeals = jdbc.queryForObject("select count(*) from user_appeals where status in ('PENDING','UNDER_REVIEW')", Long.class);
        long total = n(u, "totalUsers");
        return Map.of(
            "users", Map.of("total", total, "active", Math.max(0, n(u, "enabledUsers") - suspended - banned), "suspended", suspended, "banned", banned),
            "content", Map.of("posts", n(s, "posts"), "comments", n(s, "comments"), "stories", n(s, "stories"),
                    "directConversations", n(c, "directConversations"), "groupConversations", n(c, "groupConversations")),
            "reports", Map.of("total", n(s, "reportsTotal"), "pending", n(s, "reportsPending"), "investigating", n(s, "reportsReviewed"),
                    "resolved", n(s, "reportsActionTaken"), "rejected", n(s, "reportsDismissed"),
                    "highPriority", analytics.highPriorityOpen()),
            "appealsPending", appeals);
    }

    private long count(String type) {
        return jdbc.queryForObject("select count(distinct user_id) from moderation_actions where action_type = ? and status = 'ACTIVE' and (expires_at is null or expires_at > now(6))", Long.class, type);
    }
}
