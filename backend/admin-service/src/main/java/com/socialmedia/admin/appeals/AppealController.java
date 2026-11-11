package com.socialmedia.admin.appeals;

import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/appeals")
@PreAuthorize("hasAuthority('PERM_appeals.review')")
public class AppealController {
    private final AppealService service;
    public AppealController(AppealService service) { this.service = service; }

    public record VersionBody(@NotNull Long version) {}
    public record MessageBody(@NotNull Long version, @NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record DecisionBody(@NotNull Long version, @NotBlank String decision, @NotBlank @Size(min = 3, max = 1000) String reason, Instant newExpiresAt) {}

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String status, @RequestParam(required = false) String q, @RequestParam(required = false) String mine,
                                    @RequestParam(required = false) String unassigned, @RequestParam(required = false) String escalated,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, @AuthenticationPrincipal AdminPrincipal actor) {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("status", status); f.put("q", q); f.put("mine", mine); f.put("unassigned", unassigned); f.put("escalated", escalated);
        return service.list(f, Math.max(page, 0), Math.min(Math.max(size, 1), 100), actor);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable Long id) { return service.detail(id); }

    @PostMapping("/{id}/claim")
    public Map<String, Object> claim(@PathVariable Long id, @Valid @RequestBody VersionBody b, @AuthenticationPrincipal AdminPrincipal a) { service.claim(id, b.version(), a); return service.detail(id); }

    @PostMapping("/{id}/request-info")
    public Map<String, Object> requestInfo(@PathVariable Long id, @Valid @RequestBody MessageBody b, @AuthenticationPrincipal AdminPrincipal a) { service.requestInfo(id, b.version(), b.reason(), a); return service.detail(id); }

    @PostMapping("/{id}/escalate")
    public Map<String, Object> escalate(@PathVariable Long id, @Valid @RequestBody MessageBody b, @AuthenticationPrincipal AdminPrincipal a) { service.escalate(id, b.version(), b.reason(), a); return service.detail(id); }

    @PostMapping("/{id}/decide")
    public Map<String, Object> decide(@PathVariable Long id, @Valid @RequestBody DecisionBody b, @AuthenticationPrincipal AdminPrincipal a) {
        service.decide(id, b.version(), b.decision(), b.reason(), b.newExpiresAt(), a);
        String enforcement = "REJECT".equals(b.decision()) ? "NOT_REQUIRED" : service.syncAfterDecision(id); // after commit, so the owning service sees the new state
        Map<String, Object> out = new LinkedHashMap<>(service.detail(id));
        out.put("enforcement", enforcement);
        return out;
    }
}
