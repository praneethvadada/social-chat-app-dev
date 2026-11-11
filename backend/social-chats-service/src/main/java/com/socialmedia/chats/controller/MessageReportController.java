package com.socialmedia.chats.controller;

import com.socialmedia.chats.service.MessageReportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class MessageReportController {
    private final MessageReportService service;
    private final com.socialmedia.chats.service.GroupReportService groupService;

    public record ReportBody(@NotBlank String reason, @Size(max = 500) String details) {}

    /** A participant reports a message. Reporting the same message twice returns the existing report (no error). */
    @PostMapping("/messages/{messageId}/report")
    public ResponseEntity<Map<String, Object>> report(@PathVariable Long messageId, @Valid @RequestBody ReportBody body, @RequestAttribute("userId") Long userId) {
        var r = service.report(userId, messageId, body.reason(), body.details());
        return ResponseEntity.ok(Map.of("id", r.id(), "alreadyReported", r.alreadyReported()));
    }

    /** A member reports a whole group. Snapshot is group metadata only (no messages). */
    @PostMapping("/conversations/{conversationId}/report")
    public ResponseEntity<Map<String, Object>> reportGroup(@PathVariable Long conversationId, @Valid @RequestBody ReportBody body, @RequestAttribute("userId") Long userId) {
        var r = groupService.report(userId, conversationId, body.reason(), body.details());
        return ResponseEntity.ok(Map.of("id", r.id(), "alreadyReported", r.alreadyReported()));
    }
}
