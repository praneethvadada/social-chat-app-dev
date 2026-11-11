package com.socialmedia.admin;

import com.socialmedia.admin.admins.AdminManagementController;
import com.socialmedia.admin.admins.AdminManagementController.CreateRequest;
import com.socialmedia.admin.admins.AdminManagementController.UpdateRequest;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.entity.AdminRole;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.AdminPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminHierarchyTest {
    Repos.AdminAccounts admins = mock(Repos.AdminAccounts.class);
    Repos.AdminRoles roles = mock(Repos.AdminRoles.class);
    AdminManagementController c = new AdminManagementController(admins, roles, mock(Repos.AdminSessions.class), mock(PasswordEncoder.class), mock(AuditService.class), mock(com.socialmedia.admin.auth.MfaService.class));
    // ADMIN (rank 80), id 1
    AdminPrincipal admin = new AdminPrincipal(1L, "A", "ADMIN", 80, Set.of("admins.manage"), 1L);

    static AdminRole role(String n, int rank) { AdminRole r = new AdminRole(); r.setName(n); r.setRankLevel(rank); return r; }
    static AdminAccount acct(long id, AdminRole r) { AdminAccount a = new AdminAccount(); a.setId(id); a.setRole(r); a.setStatus("ACTIVE"); a.setDisplayName("x"); return a; }

    @BeforeEach void setUp() {
        when(roles.findByName("SUPER_ADMIN")).thenReturn(Optional.of(role("SUPER_ADMIN", 100)));
        when(roles.findByName("ADMIN")).thenReturn(Optional.of(role("ADMIN", 80)));
        when(roles.findByName("MODERATOR")).thenReturn(Optional.of(role("MODERATOR", 40)));
    }

    @Test void cannotCreateEqualOrHigherRole() {
        for (String r : new String[]{"SUPER_ADMIN", "ADMIN"}) {
            var req = new CreateRequest("a@b.co", "newadmin", "N", "password-12345", r, "why");
            assertEquals(403, assertThrows(ApiException.class, () -> c.create(req, admin)).status().value());
        }
    }

    @Test void cannotModifySelf() {
        when(admins.findById(1L)).thenReturn(Optional.of(acct(1L, role("ADMIN", 80))));
        assertThrows(ApiException.class, () -> c.update(1L, new UpdateRequest("n", null, null, "r"), admin));
    }

    @Test void cannotModifyEqualOrHigherRank() {
        when(admins.findById(2L)).thenReturn(Optional.of(acct(2L, role("SUPER_ADMIN", 100))));
        assertThrows(ApiException.class, () -> c.update(2L, new UpdateRequest(null, "MODERATOR", null, "r"), admin));
    }

    @Test void cannotPromoteModeratorToAdmin() {
        when(admins.findById(3L)).thenReturn(Optional.of(acct(3L, role("MODERATOR", 40))));
        assertThrows(ApiException.class, () -> c.update(3L, new UpdateRequest(null, "ADMIN", null, "r"), admin));
    }

    @Test void canCreateLowerRole() {
        when(admins.save(any())).thenAnswer(i -> { AdminAccount a = i.getArgument(0); a.setId(9L); return a; });
        var v = c.create(new CreateRequest("m@b.co", "mod1", "M", "password-12345", "MODERATOR", "new hire"), admin);
        assertEquals("MODERATOR", v.role());
    }
}
