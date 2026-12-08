package com.socialmedia.admin.users;

import com.socialmedia.admin.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/** Internal-secret calls to auth-service (identity + enforcement state) and social-service (counts). */
@Component
public class DownstreamClient {
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<Long, Map<String, Object>>> SUMMARIES = new ParameterizedTypeReference<>() {};
    private final RestClient auth, social, chats;

    public DownstreamClient(@Value("${services.auth-url}") String authUrl, @Value("${services.social-url}") String socialUrl,
                            @Value("${services.chats-url}") String chatsUrl, @Value("${internal.service.secret}") String secret) {
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(3000); f.setReadTimeout(8000);
        this.auth = RestClient.builder().baseUrl(authUrl).requestFactory(f).defaultHeader("X-Internal-Secret", secret).build();
        this.social = RestClient.builder().baseUrl(socialUrl).requestFactory(f).defaultHeader("X-Internal-Secret", secret).build();
        this.chats = RestClient.builder().baseUrl(chatsUrl).requestFactory(f).defaultHeader("X-Internal-Secret", secret).build();
    }

    public Map<String, Object> listUsers(Map<String, ?> params) {
        try {
            return auth.get().uri(b -> { var u = b.path("/internal/admin/users"); params.forEach((k, v) -> { if (v != null) u.queryParam(k, v); }); return u.build(); })
                    .retrieve().body(MAP);
        } catch (Exception e) { throw down("auth-service"); }
    }

    /** @return null if the user does not exist */
    public Map<String, Object> getUser(Long id) {
        try { return auth.get().uri("/internal/admin/users/{id}", id).retrieve().body(MAP); }
        catch (HttpClientErrorException.NotFound e) { return null; }
        catch (Exception e) { throw down("auth-service"); }
    }

    public void putRestrictions(Long id, List<Map<String, Object>> desired) {
        auth.put().uri("/internal/admin/users/{id}/restrictions", id).body(desired).retrieve().toBodilessEntity();
    }

    public int revokeSessions(Long id) {
        try {
            Map<String, Object> r = auth.post().uri("/internal/admin/users/{id}/revoke-sessions", id).retrieve().body(MAP);
            return r != null && r.get("sessionsRevoked") instanceof Number n ? n.intValue() : 0;
        } catch (Exception e) { throw down("auth-service"); }
    }

    /** Lifts a wrong-password login lock. @return true if the account was locked. */
    public boolean unlockLogin(Long id) {
        try {
            Map<String, Object> r = auth.post().uri("/internal/admin/users/{id}/unlock-login", id).retrieve().body(MAP);
            return r != null && Boolean.TRUE.equals(r.get("wasLocked"));
        } catch (HttpClientErrorException.NotFound e) { throw new ApiException(HttpStatus.NOT_FOUND, "User not found"); }
        catch (Exception e) { throw down("auth-service"); }
    }

    // ---- content (social-service). kind is "posts" or "comments".
    public Map<String, Object> contentList(String kind, Map<String, ?> params) {
        try {
            return social.get().uri(b -> { var u = b.path("/internal/admin/" + kind); params.forEach((k, v) -> { if (v != null) u.queryParam(k, v); }); return u.build(); }).retrieve().body(MAP);
        } catch (Exception e) { throw down("social-service"); }
    }

    /** @return null if the content does not exist */
    public Map<String, Object> contentGet(String kind, Long id) {
        try { return social.get().uri("/internal/admin/" + kind + "/{id}", id).retrieve().body(MAP); }
        catch (HttpClientErrorException.NotFound e) { return null; }
        catch (Exception e) { throw down("social-service"); }
    }

    public List<Map<String, Object>> commentThread(Long id) {
        try { return social.get().uri("/internal/admin/comments/{id}/thread", id).retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {}); }
        catch (Exception e) { throw down("social-service"); }
    }

    /** Idempotent; throws on failure so the caller can queue a retry. */
    public void setContentStatus(String kind, Long id, String status) {
        social.post().uri("/internal/admin/" + kind + "/{id}/moderation", id).body(Map.of("status", status)).retrieve().toBodilessEntity();
    }

    // ---- user-facing notices. 4xx responses surface as HttpClientErrorException so the caller can tell "never going to work" from "try again".
    public void pushUserNotice(Long userId, String title, String body, Long refId, Long noticeId) {
        social.post().uri("/internal/admin/user-notifications").body(Map.of("userId", userId, "title", title, "body", body, "refId", refId, "noticeId", noticeId)).retrieve().toBodilessEntity();
    }

    public void emailUserNotice(Long userId, String title, String message) {
        auth.post().uri("/internal/admin/users/{id}/notify-email", userId).body(Map.of("title", title, "message", message)).retrieve().toBodilessEntity();
    }

    // ---- chats-service
    public List<Map<String, Object>> chatReportFeed(long afterId, int limit) {
        return chats.get().uri("/internal/admin/chat-reports?afterId={a}&limit={l}", afterId, limit).retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    }

    /** @return the report-time evidence snapshot as a JSON string, or null if unknown */
    public String chatEvidence(Long chatReportId) {
        try { Map<String, Object> m = chats.get().uri("/internal/admin/chat-reports/{id}/evidence", chatReportId).retrieve().body(MAP); return m == null ? null : (String) m.get("snapshot"); }
        catch (HttpClientErrorException.NotFound e) { return null; }
        catch (Exception e) { throw down("chats-service"); }
    }

    /** Idempotent; throws on failure so the caller can queue a retry. status: REMOVED or VISIBLE */
    public void setMessageStatus(Long messageId, String status) {
        chats.post().uri("/internal/admin/messages/{id}/moderation", messageId).body(Map.of("status", status)).retrieve().toBodilessEntity();
    }

    // ---- groups (chats-service): metadata only
    public Map<String, Object> groupList(Map<String, ?> params) {
        try {
            return chats.get().uri(b -> { var u = b.path("/internal/admin/groups"); params.forEach((k, v) -> { if (v != null) u.queryParam(k, v); }); return u.build(); }).retrieve().body(MAP);
        } catch (Exception e) { throw down("chats-service"); }
    }

    /** @return null if the group does not exist */
    public Map<String, Object> groupGet(Long id) {
        try { return chats.get().uri("/internal/admin/groups/{id}", id).retrieve().body(MAP); }
        catch (HttpClientErrorException.NotFound e) { return null; }
        catch (Exception e) { throw down("chats-service"); }
    }

    /** status: ACTIVE | RESTRICTED | SUSPENDED. Idempotent; throws on failure so the caller can queue a retry. */
    public void setGroupStatus(Long id, String status) {
        chats.post().uri("/internal/admin/groups/{id}/moderation", id).body(Map.of("status", status)).retrieve().toBodilessEntity();
    }

    public List<Map<String, Object>> groupReportFeed(long afterId, int limit) {
        return chats.get().uri("/internal/admin/group-reports?afterId={a}&limit={l}", afterId, limit).retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
    }

    /** Usernames for enrichment; empty on failure (ids are still shown). */
    public Map<Long, String> usernames(java.util.Collection<Long> ids) {
        try {
            List<Map<String, Object>> rows = auth.post().uri("/internal/admin/users/lookup").body(new java.util.ArrayList<>(ids)).retrieve().body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
            Map<Long, String> out = new java.util.HashMap<>();
            if (rows != null) rows.forEach(r -> out.put(((Number) r.get("id")).longValue(), (String) r.get("username")));
            return out;
        } catch (Exception e) { return Map.of(); }
    }

    /** Best-effort: social counts are enrichment; callers degrade gracefully (empty map) if social-service is down. */
    public Map<Long, Map<String, Object>> socialSummaries(List<Long> ids) {
        try {
            Map<Long, Map<String, Object>> m = social.post().uri("/internal/admin/users/summaries").body(ids).retrieve().body(SUMMARIES);
            return m == null ? Map.of() : m;
        } catch (Exception e) { return Map.of(); }
    }

    private static ApiException down(String name) { return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, name + " is unavailable"); }
}
