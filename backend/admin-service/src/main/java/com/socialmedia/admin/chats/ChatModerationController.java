package com.socialmedia.admin.chats;

import com.socialmedia.admin.common.PageResponse;
import com.socialmedia.admin.reports.Report;
import com.socialmedia.admin.reports.ReportController;
import com.socialmedia.admin.reports.ReportService;
import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/chats")
public class ChatModerationController {
    private final ChatModerationService service;
    private final ReportService reportService;
    private final JdbcTemplate jdbc;

    public ChatModerationController(ChatModerationService service, ReportService reportService, JdbcTemplate jdbc) {
        this.service = service; this.reportService = reportService; this.jdbc = jdbc;
    }

    public record ModerateBody(@NotNull Long reportId, @NotBlank @Size(min = 3, max = 1000) String reason) {}

    /** Metadata of reported chat messages only (no text). This is a view over reports, not over conversations. */
    @GetMapping("/reported-messages")
    @PreAuthorize("hasAuthority('PERM_reports.view')")
    public PageResponse<Map<String, Object>> reported(@RequestParam(required = false) String q, @RequestParam(required = false) List<String> status,
                                                      @RequestParam(required = false) String priority, @RequestParam(defaultValue = "createdAt") String sort,
                                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
                                                      @AuthenticationPrincipal AdminPrincipal actor) {
        var f = new ReportService.Filter(q, "MESSAGE", null, priority, null, status, null, null, null, null, null, false);
        var result = reportService.list(f, actor, sort, false, page, size);
        List<Long> ids = result.getContent().stream().map(Report::getId).toList();
        Map<Long, Map<String, Object>> meta = new HashMap<>();
        if (!ids.isEmpty()) {
            String in = String.join(",", Collections.nCopies(ids.size(), "?"));
            jdbc.queryForList("select report_id as reportId, conversation_id as conversationId, conversation_type as conversationType, conversation_name as conversationName, message_id as messageId, sender_id as senderId, recipient_id as recipientId from chat_report_meta where report_id in (" + in + ")", ids.toArray())
                    .forEach(m -> meta.put(((Number) m.get("reportId")).longValue(), m));
        }
        return PageResponse.of(result, r -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("report", ReportController.Row.of(r, 1));
            row.put("chat", meta.get(r.getId()));
            return row;
        });
    }

    /** The ONLY route to message text. Access reason header is mandatory; the access is audited before content is returned. */
    @GetMapping("/reports/{reportId}/evidence")
    @PreAuthorize("hasAuthority('PERM_chats.evidence.view')")
    public ResponseEntity<Map<String, Object>> evidence(@PathVariable Long reportId, @RequestHeader(value = "X-Access-Reason", required = false) String reason,
                                                        @AuthenticationPrincipal AdminPrincipal actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.evidence(reportId, reason, actor));
    }

    @PostMapping("/messages/{messageId}/remove")
    @PreAuthorize("hasAuthority('PERM_chats.evidence.view')")
    public Map<String, Object> remove(@PathVariable Long messageId, @Valid @RequestBody ModerateBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                      @AuthenticationPrincipal AdminPrincipal actor) {
        return run("REMOVE", messageId, b, key, actor);
    }

    @PostMapping("/messages/{messageId}/restore")
    @PreAuthorize("hasAuthority('PERM_chats.evidence.view')")
    public Map<String, Object> restore(@PathVariable Long messageId, @Valid @RequestBody ModerateBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                       @AuthenticationPrincipal AdminPrincipal actor) {
        return run("RESTORE", messageId, b, key, actor);
    }

    private Map<String, Object> run(String op, Long messageId, ModerateBody b, String key, AdminPrincipal actor) {
        Long actionId = service.moderate(op, messageId, b.reportId(), b.reason(), key, actor);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("actionId", actionId); m.put("enforcement", service.trySync(messageId) ? "APPLIED" : "PENDING_RETRY");
        return m;
    }
}
