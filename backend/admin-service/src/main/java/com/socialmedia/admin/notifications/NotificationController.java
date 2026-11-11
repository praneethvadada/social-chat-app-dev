package com.socialmedia.admin.notifications;

import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Every endpoint is scoped to the signed-in admin's own notifications; there is no way to name another admin. */
@RestController
@RequestMapping("/notifications")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service) { this.service = service; }

    public record Pref(@NotNull Boolean enabled) {}

    @GetMapping
    public Map<String, Object> list(@RequestParam(defaultValue = "false") boolean unread, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, @AuthenticationPrincipal AdminPrincipal a) {
        return service.list(a.id(), unread, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread(@AuthenticationPrincipal AdminPrincipal a) { return Map.of("count", service.unreadCount(a.id())); }

    @PostMapping("/{id}/read")
    public Map<String, Boolean> read(@PathVariable Long id, @AuthenticationPrincipal AdminPrincipal a) { service.markRead(a.id(), id); return Map.of("ok", true); }

    @PostMapping("/read-all")
    public Map<String, Integer> readAll(@AuthenticationPrincipal AdminPrincipal a) { return Map.of("updated", service.markAllRead(a.id())); }

    @GetMapping("/preferences")
    public List<Map<String, Object>> prefs(@AuthenticationPrincipal AdminPrincipal a) { return service.preferences(a.id()); }

    @PutMapping("/preferences/{type}")
    public List<Map<String, Object>> setPref(@PathVariable String type, @Valid @RequestBody Pref p, @AuthenticationPrincipal AdminPrincipal a) { service.setPreference(a.id(), type, p.enabled()); return service.preferences(a.id()); }
}
