package com.socialmedia.social.controller;

import com.socialmedia.social.repository.NotificationRepository;
import com.socialmedia.social.service.FCMService;
import com.socialmedia.social.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Receives "your account/content/appeal was moderated" notices from admin-service and shows them in the user's normal notification list
 * (type MODERATION, no actor) plus a push. Reachable only with X-Internal-Secret (InternalServiceAuthFilter) and never routed by the gateway.
 * Retrying the same notice is harmless: an identical, recent notice for the same user is not created twice.
 */
@RestController
@RequestMapping("/internal/admin/user-notifications")
public class InternalAdminUserNotificationController {
    public static final String TYPE = "MODERATION";
    private final NotificationService notifications;
    private final NotificationRepository repo;
    private final FCMService fcm;

    public InternalAdminUserNotificationController(NotificationService notifications, NotificationRepository repo, FCMService fcm) {
        this.notifications = notifications; this.repo = repo; this.fcm = fcm;
    }

    public record Notice(Long userId, String title, String body, Long refId, Long noticeId) {}

    @PostMapping
    public ResponseEntity<Map<String, Object>> receive(@RequestBody Notice n) {
        if (n.userId() == null || n.title() == null || n.title().isBlank() || n.body() == null || n.body().isBlank())
            return ResponseEntity.badRequest().body(Map.of("error", "userId, title and body are required"));
        String content = (n.title().trim() + ": " + n.body().trim());
        if (content.length() > 1000) content = content.substring(0, 999) + "…";
        Map<String, Object> out = new LinkedHashMap<>();
        boolean duplicate = repo.existsByUserIdAndTypeAndTargetIdAndContentAndCreatedAtAfter(n.userId(), TYPE, n.refId(), content, LocalDateTime.now().minusDays(1));
        out.put("created", !duplicate);
        if (!duplicate) {
            notifications.createNotification(n.userId(), TYPE, null, n.refId(), content);
            try { // push is best effort: the in-app notification above is the record; a user with no device token simply has no push
                boolean pushed = fcm.sendNotificationToUser(n.userId(), n.title().trim(), n.body().trim(), Map.of("type", "moderation", "refId", String.valueOf(n.refId())));
                out.put("pushed", pushed);
            } catch (Exception e) { out.put("pushed", false); }
        }
        return ResponseEntity.ok(out);
    }
}
