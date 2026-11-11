package com.socialmedia.admin.appeals;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Called only by auth-service (after it has verified the user's credentials). Guarded by InternalSecretFilter; never routed by the gateway. */
@RestController
@RequestMapping("/internal/appeals")
public class InternalAppealController {
    private final AppealService service;
    public InternalAppealController(AppealService service) { this.service = service; }

    public record Submit(@NotNull Long userId, @NotNull Long actionId, @NotBlank @Size(max = 100) String reason, @Size(max = 2000) String description) {}
    public record Respond(@NotNull Long userId, @NotBlank @Size(min = 3, max = 2000) String text) {}

    @PostMapping
    public Map<String, Object> submit(@Valid @RequestBody Submit b) { return Map.of("id", service.submit(b.userId(), b.actionId(), b.reason(), b.description())); }

    @PostMapping("/{id}/respond")
    public Map<String, Object> respond(@PathVariable Long id, @Valid @RequestBody Respond b) { service.respond(b.userId(), id, b.text()); return Map.of("ok", true); }

    @GetMapping("/user/{userId}")
    public List<Map<String, Object>> forUser(@PathVariable Long userId) { return service.forUser(userId); }
}
