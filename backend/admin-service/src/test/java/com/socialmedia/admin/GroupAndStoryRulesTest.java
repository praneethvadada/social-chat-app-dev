package com.socialmedia.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.content.ContentModerationService;
import com.socialmedia.admin.groups.GroupModerationService;
import com.socialmedia.admin.reports.ReportRepositories;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.users.DownstreamClient;
import com.socialmedia.admin.users.ModerationAction;
import com.socialmedia.admin.users.UserRepositories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GroupAndStoryRulesTest {
    DownstreamClient downstream = mock(DownstreamClient.class);
    UserRepositories.Actions actions = mock(UserRepositories.Actions.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    ContentModerationService content = new ContentModerationService(downstream, actions, mock(ReportRepositories.Reports.class), mock(AuditService.class), jdbc, new ObjectMapper(), mock(com.socialmedia.admin.usernotify.UserNotifier.class));
    GroupModerationService groups = new GroupModerationService(downstream, actions, mock(ReportRepositories.Reports.class), mock(AuditService.class), jdbc, new ObjectMapper(), content, mock(com.socialmedia.admin.usernotify.UserNotifier.class));
    AdminPrincipal admin = new AdminPrincipal(9L, "Adm", "ADMIN", 80, Set.of("groups.moderate", "stories.moderate"), 1L);
    ContentModerationService.Input in = new ContentModerationService.Input("because", null, null, null);
    GroupModerationService.Input gin = new GroupModerationService.Input("because", null, null, null);

    Map<String, Object> group(String status) { return new HashMap<>(Map.of("id", 2L, "ownerId", 101L, "moderationStatus", status)); }
    Map<String, Object> story(String status) { return new HashMap<>(Map.of("id", 1L, "userId", 104L, "moderationStatus", status)); }
    private int status(Runnable r) { return assertThrows(ApiException.class, r::run).status().value(); }

    @BeforeEach void setUp() {
        when(actions.save(any())).thenAnswer(i -> { ModerationAction a = i.getArgument(0); a.setId(70L); return a; });
        when(actions.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    }

    @Test void storiesOnlySupportRemoveAndRestore() {
        assertEquals(400, status(() -> content.act("STORY", 1L, "HIDE", in, admin)));
        assertEquals(400, status(() -> content.act("STORY", 1L, "RESTRICT", in, admin)));
    }
    @Test void storyRemoveAndRestoreFollowTheStateMachine() {
        when(downstream.contentGet("stories", 1L)).thenReturn(story("VISIBLE"));
        assertEquals(70L, content.act("STORY", 1L, "REMOVE", in, admin));
        assertEquals(409, status(() -> content.act("STORY", 1L, "RESTORE", in, admin)));
        when(downstream.contentGet("stories", 1L)).thenReturn(story("REMOVED"));
        assertEquals(409, status(() -> content.act("STORY", 1L, "REMOVE", in, admin)));
    }
    @Test void groupRestrictOnlyFromActive() {
        when(downstream.groupGet(2L)).thenReturn(group("ACTIVE"));
        assertEquals(70L, groups.act(2L, "RESTRICT", gin, admin));
        when(downstream.groupGet(2L)).thenReturn(group("RESTRICTED"));
        assertEquals(409, status(() -> groups.act(2L, "RESTRICT", gin, admin)));
    }
    @Test void groupCanEscalateFromRestrictedToSuspended() {
        when(downstream.groupGet(2L)).thenReturn(group("RESTRICTED"));
        assertEquals(70L, groups.act(2L, "SUSPEND", gin, admin));
        when(downstream.groupGet(2L)).thenReturn(group("SUSPENDED"));
        assertEquals(409, status(() -> groups.act(2L, "SUSPEND", gin, admin)));
    }
    @Test void restoreActiveGroupIsRejected() {
        when(downstream.groupGet(2L)).thenReturn(group("ACTIVE"));
        assertEquals(409, status(() -> groups.act(2L, "RESTORE", gin, admin)));
    }
    @Test void unknownGroupAndOperation() {
        when(downstream.groupGet(9L)).thenReturn(null);
        assertEquals(404, status(() -> groups.act(9L, "SUSPEND", gin, admin)));
        assertEquals(400, status(() -> groups.act(2L, "DELETE", gin, admin)));
    }
    @Test void evidenceFailureCancelsGroupRestriction() {
        when(downstream.groupGet(2L)).thenReturn(group("ACTIVE"));
        when(jdbc.update(startsWith("insert into content_evidence"), any(), any(), any(), any(), any(), any())).thenThrow(new RuntimeException("db down"));
        assertEquals(500, status(() -> groups.act(2L, "SUSPEND", gin, admin)));
    }
    @Test void groupRestoreSkipsEvidenceAndReversesEarlierActions() {
        when(downstream.groupGet(2L)).thenReturn(group("SUSPENDED"));
        ModerationAction prev = new ModerationAction(); prev.setId(5L); prev.setActionType("GROUP_SUSPEND"); prev.setStatus("ACTIVE");
        when(actions.findByTargetTypeAndTargetIdAndStatus("GROUP", "2", "ACTIVE")).thenReturn(java.util.List.of(prev));
        groups.act(2L, "RESTORE", gin, admin);
        assertEquals("REVERSED", prev.getStatus());
        verify(jdbc, never()).update(startsWith("insert into content_evidence"), any(), any(), any(), any(), any(), any());
    }
}
