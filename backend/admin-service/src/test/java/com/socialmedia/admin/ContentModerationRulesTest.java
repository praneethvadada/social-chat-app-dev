package com.socialmedia.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.content.ContentModerationService;
import com.socialmedia.admin.content.ContentModerationService.Input;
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

class ContentModerationRulesTest {
    DownstreamClient downstream = mock(DownstreamClient.class);
    UserRepositories.Actions actions = mock(UserRepositories.Actions.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    ContentModerationService svc = new ContentModerationService(downstream, actions, mock(ReportRepositories.Reports.class), mock(AuditService.class), jdbc, new ObjectMapper(), mock(com.socialmedia.admin.usernotify.UserNotifier.class));
    AdminPrincipal mod = new AdminPrincipal(2L, "Mod", "MODERATOR", 40, Set.of("posts.moderate"), 1L);
    Input in = new Input("because", null, null, null);

    Map<String, Object> content(String status) { return new HashMap<>(Map.of("id", 7L, "userId", 104L, "moderationStatus", status)); }

    @BeforeEach void setUp() {
        when(actions.save(any())).thenAnswer(i -> { ModerationAction a = i.getArgument(0); a.setId(50L); return a; });
        when(actions.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    }
    private int status(Runnable r) { return assertThrows(ApiException.class, r::run).status().value(); }

    @Test void hideVisiblePostSavesActionAndEvidence() {
        when(downstream.contentGet("posts", 7L)).thenReturn(content("VISIBLE"));
        assertEquals(50L, svc.act("POST", 7L, "HIDE", in, mod));
        verify(jdbc).update(startsWith("insert into content_evidence"), any(), any(), any(), any(), any(), any());
    }
    @Test void cannotHideTwiceOrRestoreVisible() {
        when(downstream.contentGet("posts", 7L)).thenReturn(content("HIDDEN"));
        assertEquals(409, status(() -> svc.act("POST", 7L, "HIDE", in, mod)));
        when(downstream.contentGet("posts", 7L)).thenReturn(content("VISIBLE"));
        assertEquals(409, status(() -> svc.act("POST", 7L, "RESTORE", in, mod)));
    }
    @Test void restrictOnlyForVisiblePosts() {
        when(downstream.contentGet("posts", 7L)).thenReturn(content("HIDDEN"));
        assertEquals(409, status(() -> svc.act("POST", 7L, "RESTRICT", in, mod)));
        assertEquals(400, status(() -> svc.act("COMMENT", 7L, "RESTRICT", in, mod)));
    }
    @Test void missingContentIs404() {
        when(downstream.contentGet("posts", 7L)).thenReturn(null);
        assertEquals(404, status(() -> svc.act("POST", 7L, "REMOVE", in, mod)));
    }
    @Test void evidenceFailureCancelsRemoval() {
        when(downstream.contentGet("posts", 7L)).thenReturn(content("VISIBLE"));
        when(jdbc.update(startsWith("insert into content_evidence"), any(), any(), any(), any(), any(), any())).thenThrow(new RuntimeException("db down"));
        assertEquals(500, status(() -> svc.act("POST", 7L, "REMOVE", in, mod)));
    }
    @Test void unknownOperationRejected() {
        assertEquals(400, status(() -> svc.act("POST", 7L, "NUKE", in, mod)));
    }
    @Test void idempotentReplayReturnsExistingAndDoesNotTouchContent() {
        ModerationAction existing = new ModerationAction(); existing.setId(33L);
        when(actions.findByIdempotencyKey(any())).thenReturn(Optional.of(existing));
        assertEquals(33L, svc.act("POST", 7L, "HIDE", new Input("because", null, null, "key-1"), mod));
        verifyNoInteractions(downstream);
    }
}
