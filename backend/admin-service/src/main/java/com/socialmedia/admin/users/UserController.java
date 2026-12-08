package com.socialmedia.admin.users;

import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/users")
public class UserController {
    private final UserModerationService service;
    private final EnforcementService enforcement;

    public UserController(UserModerationService service, EnforcementService enforcement) { this.service = service; this.enforcement = enforcement; }

    public record Base(@NotBlank @Size(min = 3, max = 1000) String reason, Long relatedReportId, @Size(max = 1000) String internalNotes, @Size(max = 500) String notificationMessage) {
        UserModerationService.Common common(String key) { return new UserModerationService.Common(reason, relatedReportId, internalNotes, notificationMessage, key); }
    }
    public record SuspendBody(@NotBlank @Size(min = 3, max = 1000) String reason, Instant endAt, Long relatedReportId, @Size(max = 1000) String internalNotes, @Size(max = 500) String notificationMessage) {}
    public record BanBody(@NotBlank @Size(min = 3, max = 1000) String reason, @NotBlank String evidenceReference, @NotBlank String confirmUsername, Long relatedReportId, @Size(max = 1000) String internalNotes) {}
    public record RestrictBody(@NotBlank @Size(min = 3, max = 1000) String reason, List<String> types, Instant expiresAt, Long relatedReportId, @Size(max = 1000) String internalNotes, @Size(max = 500) String notificationMessage) {}
    public record RestoreBody(@NotBlank @Size(min = 3, max = 1000) String reason, List<Long> actionIds) {}
    public record ReasonBody(@NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record NoteBody(@NotBlank @Size(max = 2000) String note) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_users.view')")
    public Map<String, Object> list(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                    @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
                                    @AuthenticationPrincipal AdminPrincipal actor) {
        int sz = Math.min(Math.max(size, 1), 100);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("q", q); p.put("status", status); p.put("sort", sort); p.put("dir", dir); p.put("page", Math.max(page, 0)); p.put("size", sz);
        return service.list(p, actor);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_users.view')")
    public Map<String, Object> get(@PathVariable Long id, @AuthenticationPrincipal AdminPrincipal actor) { return service.detail(id, actor); }

    @PostMapping("/{id}/warn")
    @PreAuthorize("hasAuthority('PERM_users.enforce')")
    public Map<String, Object> warn(@PathVariable Long id, @Valid @RequestBody Base b, @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        return result(id, service.warn(id, b.common(key), a), false);
    }

    @PostMapping("/{id}/suspend")
    @PreAuthorize("hasAuthority('PERM_users.enforce')")
    public Map<String, Object> suspend(@PathVariable Long id, @Valid @RequestBody SuspendBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        return result(id, service.suspend(id, b.endAt(), new Base(b.reason(), b.relatedReportId(), b.internalNotes(), b.notificationMessage()).common(key), a), true);
    }

    @PostMapping("/{id}/ban")
    @PreAuthorize("hasAuthority('PERM_users.enforce')")
    public Map<String, Object> ban(@PathVariable Long id, @Valid @RequestBody BanBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        return result(id, service.ban(id, b.confirmUsername(), b.evidenceReference(), new Base(b.reason(), b.relatedReportId(), b.internalNotes(), null).common(key), a), true);
    }

    @PostMapping("/{id}/restrict")
    @PreAuthorize("hasAuthority('PERM_users.enforce')")
    public Map<String, Object> restrict(@PathVariable Long id, @Valid @RequestBody RestrictBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key, @AuthenticationPrincipal AdminPrincipal a) {
        return result(id, service.restrict(id, b.types(), b.expiresAt(), new Base(b.reason(), b.relatedReportId(), b.internalNotes(), b.notificationMessage()).common(key), a), true);
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasAuthority('PERM_users.enforce')")
    public Map<String, Object> restore(@PathVariable Long id, @Valid @RequestBody RestoreBody b, @AuthenticationPrincipal AdminPrincipal a) {
        return result(id, service.restore(id, b.actionIds(), b.reason(), a), true);
    }

    @PostMapping("/{id}/revoke-sessions")
    @PreAuthorize("hasAuthority('PERM_users.enforce')")
    public Map<String, Object> revoke(@PathVariable Long id, @Valid @RequestBody ReasonBody b) { return Map.of("sessionsRevoked", service.revokeSessions(id, b.reason())); }

    public record UnlockBody(@Size(max = 1000) String reason) {}

    /** Lifts the automatic lock that 5 wrong passwords put on an account. */
    @PostMapping("/{id}/unlock-login")
    @PreAuthorize("hasAuthority('PERM_users.enforce')")
    public Map<String, Object> unlockLogin(@PathVariable Long id, @Valid @RequestBody(required = false) UnlockBody b) {
        return Map.of("unlocked", true, "wasLocked", service.unlockLogin(id, b == null ? null : b.reason()));
    }

    @PostMapping("/{id}/notes")
    @PreAuthorize("hasAnyAuthority('PERM_users.enforce','PERM_reports.manage')")
    public Map<String, Object> note(@PathVariable Long id, @Valid @RequestBody NoteBody b, @AuthenticationPrincipal AdminPrincipal a) {
        UserNote n = service.addNote(id, b.note(), a);
        return Map.of("id", n.getId(), "adminName", n.getAdminName(), "note", n.getNote(), "createdAt", n.getCreatedAt());
    }

    /** The action is already committed; enforcement is pushed right after and reported honestly (APPLIED vs PENDING_RETRY). */
    private Map<String, Object> result(Long userId, List<Long> actionIds, boolean enforce) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("actionIds", actionIds);
        m.put("enforcement", !enforce ? "NOT_REQUIRED" : enforcement.trySync(userId) ? "APPLIED" : "PENDING_RETRY");
        return m;
    }
}
