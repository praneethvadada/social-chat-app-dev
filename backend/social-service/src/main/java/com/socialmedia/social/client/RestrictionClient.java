package com.socialmedia.social.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Moderation enforcement: asks auth-service (owner of restriction state) whether a user may perform an action.
 * Short cache (so a new restriction bites within ~10 s) and FAIL-OPEN on auth-service errors, matching SessionStatusClient:
 * an auth-service outage must not stop every user from posting/chatting. Suspended/banned users are additionally cut off
 * by session revocation.
 */
@Component
public class RestrictionClient {
    private static final Logger log = LoggerFactory.getLogger(RestrictionClient.class);
    private static final long TTL_MS = 10_000;
    private static final Set<String> ALWAYS_BLOCKING = Set.of("ACCOUNT_RESTRICTED", "SUSPENDED", "BANNED");

    private final RestTemplate restTemplate;
    private final String authServiceUrl;
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();

    public RestrictionClient(RestTemplate restTemplate, @Value("${auth.service.url:http://localhost:8081}") String authServiceUrl) {
        this.restTemplate = restTemplate;
        this.authServiceUrl = authServiceUrl;
    }

    /** @param type one of POSTING, COMMENTING, MESSAGING, GROUP_CREATION */
    public void assertAllowed(Long userId, String type, String what) {
        if (userId == null) return;
        Set<String> active = active(userId);
        if (active.contains(type) || active.stream().anyMatch(ALWAYS_BLOCKING::contains)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your account is restricted from " + what + ". Contact support if you believe this is a mistake.");
        }
    }

    @SuppressWarnings("unchecked")
    private Set<String> active(Long userId) {
        Cached c = cache.get(userId);
        if (c != null && c.expiry > System.currentTimeMillis()) return c.types;
        try {
            List<Map<String, Object>> rows = restTemplate.getForObject(authServiceUrl + "/internal/admin/users/" + userId + "/restrictions", List.class);
            Set<String> types = rows == null ? Set.of() : rows.stream().map(r -> String.valueOf(r.get("type"))).collect(java.util.stream.Collectors.toSet());
            cache.put(userId, new Cached(types, System.currentTimeMillis() + TTL_MS));
            return types;
        } catch (Exception e) {
            log.warn("[Restrictions] lookup failed for user {}: {}", userId, e.getMessage());
            return Set.of();
        }
    }

    private record Cached(Set<String> types, long expiry) {}
}
