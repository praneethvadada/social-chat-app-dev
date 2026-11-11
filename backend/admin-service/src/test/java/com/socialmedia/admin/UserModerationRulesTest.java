package com.socialmedia.admin;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.reports.ReportRepositories;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.users.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserModerationRulesTest {
    DownstreamClient downstream = mock(DownstreamClient.class);
    UserRepositories.Actions actions = mock(UserRepositories.Actions.class);
    UserModerationService svc = new UserModerationService(downstream, actions, mock(UserRepositories.Notes.class),
            mock(ReportRepositories.Reports.class), mock(EnforcementService.class), mock(AuditService.class), mock(JdbcTemplate.class), settings(), mock(com.socialmedia.admin.usernotify.UserNotifier.class));
    static com.socialmedia.admin.settings.SettingsService settings() {
        var s = mock(com.socialmedia.admin.settings.SettingsService.class);
        when(s.getInt(com.socialmedia.admin.settings.SettingsService.MAX_SUSPENSION_DAYS)).thenReturn(365);
        return s;
    }
    AdminPrincipal senior = new AdminPrincipal(5L, "Sen", "SENIOR_MODERATOR", 60, Set.of("users.enforce"), 1L);
    AdminPrincipal admin = new AdminPrincipal(6L, "Adm", "ADMIN", 80, Set.of("users.enforce"), 1L);
    UserModerationService.Common common = new UserModerationService.Common("because", null, null, null, null);

    @BeforeEach void setUp() {
        when(downstream.getUser(104L)).thenReturn(new java.util.HashMap<>(Map.of("id", 104L, "username", "dave")));
        when(actions.findByUserIdAndStatus(anyLong(), anyString())).thenReturn(List.of());
        when(actions.save(any())).thenAnswer(i -> { ModerationAction a = i.getArgument(0); a.setId(1L); return a; });
        when(actions.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    }

    @Test void seniorModeratorCannotBan() {
        assertEquals(403, assertThrows(ApiException.class, () -> svc.ban(104L, "dave", "RPT-1", common, senior)).status().value());
    }
    @Test void banNeedsExactUsernameConfirmation() {
        assertEquals(400, assertThrows(ApiException.class, () -> svc.ban(104L, "Dav", "RPT-1", common, admin)).status().value());
    }
    @Test void banNeedsEvidenceReference() {
        assertThrows(ApiException.class, () -> svc.ban(104L, "dave", " ", common, admin));
    }
    @Test void banSucceedsWithConfirmationAndEvidence() {
        assertEquals(List.of(1L), svc.ban(104L, "DAVE", "RPT-1", common, admin));
    }
    @Test void suspensionRejectsPastAndOverlongDates() {
        assertThrows(ApiException.class, () -> svc.suspend(104L, Instant.now().minusSeconds(5), common, admin));
        assertThrows(ApiException.class, () -> svc.suspend(104L, Instant.now().plus(java.time.Duration.ofDays(400)), common, admin));
    }
    @Test void unknownUserIs404() {
        when(downstream.getUser(999L)).thenReturn(null);
        assertEquals(404, assertThrows(ApiException.class, () -> svc.warn(999L, common, admin)).status().value());
    }
    @Test void liftingABanNeedsAdmin() {
        ModerationAction ban = new ModerationAction();
        ban.setId(9L); ban.setActionType("BAN"); ban.setStartAt(Instant.now()); ban.setStatus("ACTIVE");
        when(actions.findByUserIdAndStatus(104L, "ACTIVE")).thenReturn(List.of(ban));
        assertEquals(403, assertThrows(ApiException.class, () -> svc.restore(104L, null, "oops", senior)).status().value());
        assertEquals(List.of(9L), svc.restore(104L, null, "mistake", admin));
        assertEquals("REVERSED", ban.getStatus());
    }
    @Test void restrictionTypeMapping() {
        ModerationAction a = new ModerationAction();
        a.setActionType("SUSPENSION"); assertEquals("SUSPENDED", a.restrictionType());
        a.setActionType("WARNING"); assertNull(a.restrictionType());
        a.setActionType("COMMENT_RESTRICTION"); assertEquals("COMMENTING", a.restrictionType());
    }
}
