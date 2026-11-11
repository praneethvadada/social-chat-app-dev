package com.socialmedia.admin.groups;

import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/groups")
@PreAuthorize("hasAuthority('PERM_groups.moderate')")
public class GroupController {
    private final GroupModerationService service;
    public GroupController(GroupModerationService service) { this.service = service; }

    public record ActionBody(@NotBlank @Size(min = 3, max = 1000) String reason, Long relatedReportId, @Size(max = 1000) String internalNotes) {}

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String q, @RequestParam(required = false) String moderationStatus, @RequestParam(required = false) Long ownerId,
                                    @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("q", q); p.put("moderationStatus", moderationStatus); p.put("ownerId", ownerId); p.put("sort", sort); p.put("dir", dir);
        p.put("page", Math.max(page, 0)); p.put("size", Math.min(Math.max(size, 1), 100));
        return service.list(p);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable Long id) { return service.detail(id); }

    @PostMapping("/{id}/{op}")
    public Map<String, Object> act(@PathVariable Long id, @PathVariable String op, @Valid @RequestBody ActionBody b,
                                   @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        Long actionId = service.act(id, op.toUpperCase(), new GroupModerationService.Input(b.reason(), b.relatedReportId(), b.internalNotes(), key), a);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("actionId", actionId); m.put("enforcement", service.trySync(id) ? "APPLIED" : "PENDING_RETRY");
        return m;
    }
}
