package com.socialmedia.auth.controller;

import com.socialmedia.auth.entity.User;
import com.socialmedia.auth.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * User-facing appeals. A suspended or banned user cannot log in, so identity is proven with the account's own
 * credentials per request (no token is issued). The appeal itself lives in admin-service; this only authenticates
 * the caller and forwards, so a user can only ever touch their own appeals.
 */
@RestController
@RequestMapping({"/appeals", "/api/auth/appeals"})
public class AppealController {
    private static final int MAX_FAILURES = 8;
    private static final long WINDOW_MS = 15 * 60 * 1000L;

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final RestTemplate http;
    private final String adminUrl;
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    public AppealController(UserRepository users, PasswordEncoder encoder, RestTemplate http,
                            @Value("${admin.service.url:http://localhost:8084/api/admin}") String adminUrl) {
        this.users = users; this.encoder = encoder; this.http = http; this.adminUrl = adminUrl;
    }

    public record Creds(String identifier, String password) {}
    public record Submit(String identifier, String password, Long actionId, String reason, String description) {}
    public record Respond(String identifier, String password, String text) {}

    @PostMapping
    public ResponseEntity<?> submit(@RequestBody Submit b, HttpServletRequest req) {
        User u = authenticate(b.identifier(), b.password(), req);
        if (b.actionId() == null || b.reason() == null || b.reason().isBlank()) return err(HttpStatus.BAD_REQUEST, "An action id and a reason are required");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", u.getId()); body.put("actionId", b.actionId()); body.put("reason", clip(b.reason().trim(), 100)); body.put("description", clip(b.description(), 2000));
        return forward(() -> http.postForObject(adminUrl + "/internal/appeals", body, Map.class));
    }

    @PostMapping("/list")
    public ResponseEntity<?> list(@RequestBody Creds b, HttpServletRequest req) {
        User u = authenticate(b.identifier(), b.password(), req);
        return forward(() -> http.getForObject(adminUrl + "/internal/appeals/user/" + u.getId(), List.class));
    }

    @PostMapping("/{id}/respond")
    public ResponseEntity<?> respond(@PathVariable Long id, @RequestBody Respond b, HttpServletRequest req) {
        User u = authenticate(b.identifier(), b.password(), req);
        if (b.text() == null || b.text().trim().length() < 3) return err(HttpStatus.BAD_REQUEST, "Please write a response");
        Map<String, Object> body = Map.of("userId", u.getId(), "text", clip(b.text().trim(), 2000));
        return forward(() -> http.postForObject(adminUrl + "/internal/appeals/" + id + "/respond", body, Map.class));
    }

    private User authenticate(String identifier, String password, HttpServletRequest req) {
        String id = identifier == null ? "" : identifier.trim();
        String key = req.getRemoteAddr() + "|" + id.toLowerCase();
        String ipKey = "ip|" + req.getRemoteAddr();
        if (blocked(key, MAX_FAILURES) || blocked(ipKey, MAX_FAILURES * 5)) throw new ResponseStatusExceptionLike(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
        User u = id.isEmpty() ? null : users.findByEmail(id).orElseGet(() -> users.findByUsername(id).orElse(null));
        // same generic failure for unknown user and wrong password: no account enumeration. Only FAILURES count toward the limit.
        if (u == null || password == null || !encoder.matches(password, u.getPassword())) {
            recordFailure(key); recordFailure(ipKey);
            throw new ResponseStatusExceptionLike(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        attempts.remove(key);
        return u;
    }

    private boolean blocked(String key, int max) {
        Deque<Long> q = attempts.get(key);
        if (q == null) return false;
        long now = System.currentTimeMillis();
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > WINDOW_MS) q.pollFirst();
            return q.size() >= max;
        }
    }

    private void recordFailure(String key) {
        Deque<Long> q = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) { q.addLast(System.currentTimeMillis()); }
    }

    private ResponseEntity<?> forward(java.util.function.Supplier<Object> call) {
        try { return ResponseEntity.ok(call.get()); }
        catch (HttpStatusCodeException e) { // surface admin-service's validation messages (window closed, already open, ...) verbatim
            return ResponseEntity.status(e.getStatusCode()).header("Content-Type", "application/json").body(e.getResponseBodyAsString());
        } catch (Exception e) { return err(HttpStatus.SERVICE_UNAVAILABLE, "Appeals are temporarily unavailable"); }
    }

    @ExceptionHandler(ResponseStatusExceptionLike.class)
    ResponseEntity<?> handle(ResponseStatusExceptionLike e) { return err(e.status, e.getMessage()); }

    private static ResponseEntity<?> err(HttpStatus s, String m) { return ResponseEntity.status(s).body(Map.of("error", m)); }
    private static String clip(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }

    static class ResponseStatusExceptionLike extends RuntimeException {
        final HttpStatus status;
        ResponseStatusExceptionLike(HttpStatus s, String m) { super(m); this.status = s; }
    }
}
