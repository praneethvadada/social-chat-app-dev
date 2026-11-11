package com.socialmedia.admin.policies;

import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/policies")
public class PolicyController {
    private final PolicyService service;
    public PolicyController(PolicyService service) { this.service = service; }

    public record Content(String title, String category, String summary, String body, String defaultAction, String severity, @Size(max = 1000) String changeNote) {
        PolicyService.Draft draft() { return new PolicyService.Draft(title, category, summary, body, defaultAction, severity, changeNote); }
    }
    public record CreateBody(String key, @Valid Content content) {}
    public record EditBody(@NotNull Long version, @Valid Content content) {}
    public record VersionBody(@NotNull Long version) {}
    public record DecisionBody(@NotNull Long version, @NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record ReasonBody(@NotBlank @Size(min = 3, max = 1000) String reason) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> list(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return service.list(status, q, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    /** Reviewers need to read what is currently in force, even without the right to edit it. */
    @GetMapping("/active")
    @PreAuthorize("hasAnyAuthority('PERM_policies.manage','PERM_reports.view','PERM_appeals.review')")
    public List<Map<String, Object>> active() { return service.active(); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> get(@PathVariable Long id) { return service.detail(id); }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> create(@Valid @RequestBody CreateBody b, @AuthenticationPrincipal AdminPrincipal a) {
        return service.detail(service.create(b.key(), b.content() == null ? null : b.content().draft(), a));
    }

    @PostMapping("/{id}/revisions")
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> newRevision(@PathVariable Long id, @Valid @RequestBody Content c, @AuthenticationPrincipal AdminPrincipal a) { service.newRevision(id, c.draft(), a); return service.detail(id); }

    @PutMapping("/{id}/draft")
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> edit(@PathVariable Long id, @Valid @RequestBody EditBody b, @AuthenticationPrincipal AdminPrincipal a) { service.editDraft(id, b.version(), b.content() == null ? null : b.content().draft(), a); return service.detail(id); }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> submit(@PathVariable Long id, @Valid @RequestBody VersionBody b, @AuthenticationPrincipal AdminPrincipal a) { service.submit(id, b.version(), a); return service.detail(id); }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> withdraw(@PathVariable Long id, @Valid @RequestBody VersionBody b, @AuthenticationPrincipal AdminPrincipal a) { service.withdraw(id, b.version(), a); return service.detail(id); }

    @PostMapping("/{id}/discard")
    @PreAuthorize("hasAuthority('PERM_policies.manage')")
    public Map<String, Object> discard(@PathVariable Long id, @Valid @RequestBody VersionBody b, @AuthenticationPrincipal AdminPrincipal a) { service.discardDraft(id, b.version(), a); return service.detail(id); }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('PERM_policies.approve')")
    public Map<String, Object> approve(@PathVariable Long id, @Valid @RequestBody DecisionBody b, @AuthenticationPrincipal AdminPrincipal a) { service.approve(id, b.version(), b.reason(), a); return service.detail(id); }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('PERM_policies.approve')")
    public Map<String, Object> reject(@PathVariable Long id, @Valid @RequestBody DecisionBody b, @AuthenticationPrincipal AdminPrincipal a) { service.reject(id, b.version(), b.reason(), a); return service.detail(id); }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAuthority('PERM_policies.approve')")
    public Map<String, Object> archive(@PathVariable Long id, @Valid @RequestBody ReasonBody b, @AuthenticationPrincipal AdminPrincipal a) { service.archive(id, b.reason(), a); return service.detail(id); }
}
