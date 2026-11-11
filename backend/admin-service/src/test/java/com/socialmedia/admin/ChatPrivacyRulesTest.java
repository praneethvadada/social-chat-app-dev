package com.socialmedia.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.chats.ChatModerationService;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.content.ContentModerationService;
import com.socialmedia.admin.reports.Report;
import com.socialmedia.admin.reports.ReportService;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.users.DownstreamClient;
import com.socialmedia.admin.users.UserRepositories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

class ChatPrivacyRulesTest {
    ReportService reportService = mock(ReportService.class);
    DownstreamClient downstream = mock(DownstreamClient.class);
    AuditService audit = mock(AuditService.class);
    UserRepositories.Actions actions = mock(UserRepositories.Actions.class);
    ChatModerationService svc = new ChatModerationService(reportService, downstream, audit, actions, mock(ContentModerationService.class), mock(JdbcTemplate.class), new ObjectMapper());
    AdminPrincipal admin = new AdminPrincipal(9L, "Adm", "ADMIN", 80, Set.of("chats.evidence.view"), 1L);
    AdminPrincipal junior = new AdminPrincipal(3L, "Jr", "MODERATOR", 40, Set.of("chats.evidence.view"), 1L);
    Report report = new Report();

    @BeforeEach void setUp() {
        report.setId(6L); report.setSource("CHAT"); report.setTargetType("MESSAGE"); report.setTargetId(4L); report.setSourceReportId(1L); report.setReportedUserId(104L);
        when(reportService.accessible(anyLong(), any())).thenReturn(report);
        when(downstream.chatEvidence(1L)).thenReturn("{\"message\":{\"content\":\"hello\"},\"context\":[]}");
        when(actions.findFirstByTargetTypeAndTargetIdAndActionTypeInOrderByIdDesc(any(), any(), any())).thenReturn(Optional.empty());
    }
    private int status(Runnable r) { return assertThrows(ApiException.class, r::run).status().value(); }

    @Test void accessReasonIsMandatory() {
        assertEquals(400, status(() -> svc.evidence(6L, null, admin)));
        assertEquals(400, status(() -> svc.evidence(6L, " x ", admin)));
        verifyNoInteractions(downstream);
    }
    @Test void auditIsWrittenBeforeContentIsFetched() {
        var out = svc.evidence(6L, "Investigating threat", admin);
        assertEquals(false, out.get("removedByModeration"));
        InOrder order = inOrder(audit, downstream);
        order.verify(audit).record(argThat(e -> "CHAT_EVIDENCE_ACCESSED".equals(e.action()) && e.relatedReportId() == 6L));
        order.verify(downstream).chatEvidence(1L);
    }
    @Test void noContentIsReturnedIfAuditFails() {
        doThrow(new RuntimeException("audit db down")).when(audit).record(any());
        assertThrows(RuntimeException.class, () -> svc.evidence(6L, "Investigating threat", admin));
        verify(downstream, never()).chatEvidence(anyLong());
    }
    @Test void auditNeverContainsMessageText() {
        svc.evidence(6L, "Investigating threat", admin);
        verify(audit).record(argThat(e -> !String.valueOf(e.newState()).contains("hello") && !String.valueOf(e.reason()).contains("hello")));
    }
    @Test void unassignedJuniorCannotOpenEvidence() {
        when(reportService.isRestricted(junior)).thenReturn(true);
        when(reportService.isAssignedTo(report, junior)).thenReturn(false);
        assertEquals(403, status(() -> svc.evidence(6L, "Investigating threat", junior)));
        verify(audit, never()).record(any());
        verify(downstream, never()).chatEvidence(anyLong());
    }
    @Test void assignedJuniorMayOpenEvidence() {
        when(reportService.isRestricted(junior)).thenReturn(true);
        when(reportService.isAssignedTo(report, junior)).thenReturn(true);
        assertNotNull(svc.evidence(6L, "Investigating threat", junior));
    }
    @Test void nonChatReportIsRejected() {
        report.setSource("SOCIAL"); report.setTargetType("POST");
        assertEquals(400, status(() -> svc.evidence(6L, "Investigating threat", admin)));
    }
    @Test void removalMustMatchTheReportedMessage() {
        assertEquals(400, status(() -> svc.moderate("REMOVE", 999L, 6L, "reason here", null, admin)));
    }
    @Test void cannotRemoveTwiceOrRestoreUnremoved() {
        assertEquals(409, status(() -> svc.moderate("RESTORE", 4L, 6L, "reason here", null, admin)));
        var removed = new com.socialmedia.admin.users.ModerationAction(); removed.setActionType("CONTENT_REMOVE");
        when(actions.findFirstByTargetTypeAndTargetIdAndActionTypeInOrderByIdDesc(any(), any(), any())).thenReturn(Optional.of(removed));
        assertEquals(409, status(() -> svc.moderate("REMOVE", 4L, 6L, "reason here", null, admin)));
    }
}
