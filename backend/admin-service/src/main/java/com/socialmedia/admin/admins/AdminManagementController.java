package com.socialmedia.admin.admins;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.auth.AuthController.AdminProfile;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.common.PageResponse;
import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.entity.AdminRole;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

/**
 * Hierarchy rules (business rule 18: nobody grants themselves elevated privileges):
 *  - you can only create/modify/deactivate admins whose rank is strictly LOWER than yours;
 *  - you can only assign roles strictly lower than yours;
 *  - you can never modify or deactivate your own account here.
 */
@RestController
@RequestMapping("/administrators")
@PreAuthorize("hasAuthority('PERM_admins.manage')")
public class AdminManagementController {
    private final Repos.AdminAccounts admins;
    private final Repos.AdminRoles roles;
    private final Repos.AdminSessions sessions;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final com.socialmedia.admin.auth.MfaService mfa;

    public AdminManagementController(Repos.AdminAccounts admins, Repos.AdminRoles roles, Repos.AdminSessions sessions, PasswordEncoder encoder, AuditService audit, com.socialmedia.admin.auth.MfaService mfa) {
        this.admins = admins; this.roles = roles; this.sessions = sessions; this.encoder = encoder; this.audit = audit; this.mfa = mfa;
    }

    public record AdminView(Long id, String username, String name, String email, String role, String status, Instant lastLoginAt, Instant createdAt) {
        static AdminView of(AdminAccount a) {
            return new AdminView(a.getId(), a.getUsername(), a.getDisplayName(), a.getEmail(), a.getRole().getName(), a.getStatus(), a.getLastLoginAt(), a.getCreatedAt());
        }
    }
    public record CreateRequest(@NotBlank @Email @Size(max = 150) String email, @NotBlank @Pattern(regexp = "[A-Za-z0-9_.-]{3,50}") String username,
                                @NotBlank @Size(max = 100) String name, @NotBlank @Size(min = 12, max = 128, message = "Password must be 12-128 characters") String password,
                                @NotBlank String role, @NotBlank @Size(max = 500) String reason) {}
    public record UpdateRequest(@Size(max = 100) String name, String role, @Pattern(regexp = "ACTIVE|DEACTIVATED") String status,
                                @NotBlank @Size(max = 500) String reason) {}

    @GetMapping
    public PageResponse<AdminView> list(@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        String like = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase().replace("%", "") + "%";
        return PageResponse.of(admins.search(like, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("id"))), AdminView::of);
    }

    @PostMapping @Transactional
    public AdminView create(@Valid @RequestBody CreateRequest r, @AuthenticationPrincipal AdminPrincipal actor) {
        AdminRole role = requireAssignable(r.role(), actor);
        if (admins.existsByEmailIgnoreCase(r.email()) || admins.existsByUsernameIgnoreCase(r.username()))
            throw new ApiException(HttpStatus.CONFLICT, "Email or username already in use");
        AdminAccount a = new AdminAccount();
        a.setEmail(r.email().toLowerCase()); a.setUsername(r.username()); a.setDisplayName(r.name());
        a.setPasswordHash(encoder.encode(r.password())); a.setRole(role); a.setCreatedBy(actor.id());
        a = admins.save(a);
        audit.record(new Entry("ADMIN_CREATED", "ADMIN", String.valueOf(a.getId()), null, null, "role=" + role.getName(), r.reason()));
        return AdminView.of(a);
    }

    @PatchMapping("/{id}") @Transactional
    public AdminView update(@PathVariable Long id, @Valid @RequestBody UpdateRequest r, @AuthenticationPrincipal AdminPrincipal actor) {
        AdminAccount a = admins.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Administrator not found"));
        if (a.getId().equals(actor.id())) throw new ApiException(HttpStatus.FORBIDDEN, "You cannot modify your own account");
        if (a.getRole().getRankLevel() >= actor.rank()) throw new ApiException(HttpStatus.FORBIDDEN, "You cannot manage an administrator of equal or higher rank");
        String before = "role=" + a.getRole().getName() + ",status=" + a.getStatus();
        if (r.name() != null && !r.name().isBlank()) a.setDisplayName(r.name());
        if (r.role() != null) a.setRole(requireAssignable(r.role(), actor));
        if (r.status() != null) {
            a.setStatus(r.status());
            if (AdminAccount.DEACTIVATED.equals(r.status())) sessions.revokeAllFor(a.getId(), Instant.now());
        }
        audit.record(new Entry("ADMIN_UPDATED", "ADMIN", String.valueOf(a.getId()), null, before,
                "role=" + a.getRole().getName() + ",status=" + a.getStatus(), r.reason()));
        return AdminView.of(a);
    }

    public record ReasonRequest(@NotBlank @Size(min = 3, max = 500) String reason) {}

    /** For a lost phone with no recovery codes left. Same hierarchy rule as every other change: you can only reset someone ranked below you. */
    @PostMapping("/{id}/reset-mfa") @Transactional
    public void resetMfa(@PathVariable Long id, @Valid @RequestBody ReasonRequest r, @AuthenticationPrincipal AdminPrincipal actor) {
        AdminAccount a = admins.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Administrator not found"));
        if (a.getId().equals(actor.id())) throw new ApiException(HttpStatus.FORBIDDEN, "You cannot reset your own two-factor here");
        if (a.getRole().getRankLevel() >= actor.rank()) throw new ApiException(HttpStatus.FORBIDDEN, "You cannot manage an administrator of equal or higher rank");
        mfa.reset(id, r.reason());
    }

    /** DELETE deactivates (and revokes sessions); accounts are never hard-deleted, so audit history keeps its referent. */
    @DeleteMapping("/{id}") @Transactional
    public void deactivate(@PathVariable Long id, @RequestParam @NotBlank @Size(max = 500) String reason, @AuthenticationPrincipal AdminPrincipal actor) {
        update(id, new UpdateRequest(null, null, AdminAccount.DEACTIVATED, reason), actor);
    }

    private AdminRole requireAssignable(String roleName, AdminPrincipal actor) {
        AdminRole role = roles.findByName(roleName).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Unknown role"));
        if (role.getRankLevel() >= actor.rank()) throw new ApiException(HttpStatus.FORBIDDEN, "You cannot assign a role equal to or above your own");
        return role;
    }
}
