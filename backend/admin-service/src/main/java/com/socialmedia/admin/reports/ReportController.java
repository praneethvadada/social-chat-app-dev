package com.socialmedia.admin.reports;

import com.socialmedia.admin.common.PageResponse;
import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/reports")
public class ReportController {
    private final ReportService service;
    private final ReportIngestService ingest;
    private final com.socialmedia.admin.chats.ChatReportIngestService chatIngest;
    private final com.socialmedia.admin.groups.GroupReportIngestService groupIngest;

    public ReportController(ReportService service, ReportIngestService ingest, com.socialmedia.admin.chats.ChatReportIngestService chatIngest, com.socialmedia.admin.groups.GroupReportIngestService groupIngest) { this.service = service; this.ingest = ingest; this.chatIngest = chatIngest; this.groupIngest = groupIngest; }

    public record Row(Long id, String reportNumber, String targetType, Long targetId, Long reporterId, String reporterUsername,
                      Long reportedUserId, String reportedUsername, String category, String reason, String description,
                      String priority, String severity, String status, Long assignedModeratorId, long reportsOnTarget,
                      String resolutionDecision, String resolutionReason, Long version, Instant createdAt, Instant updatedAt) {
        public static Row of(Report r, long onTarget) {
            return new Row(r.getId(), r.getReportNumber(), r.getTargetType(), r.getTargetId(), r.getReporterId(), r.getReporterUsername(),
                    r.getReportedUserId(), r.getReportedUsername(), r.getCategory(), r.getReason(), r.getDescription(), r.getPriority(),
                    r.getSeverity(), r.getStatus(), r.getAssignedModeratorId(), onTarget, r.getResolutionDecision(), r.getResolutionReason(),
                    r.getVersion(), r.getCreatedAt(), r.getUpdatedAt());
        }
    }
    public record EventView(Long id, String adminName, String type, String from, String to, String body, Instant createdAt) {
        static EventView of(ReportEvent e) { return new EventView(e.getId(), e.getAdminName(), e.getEventType(), e.getFromValue(), e.getToValue(), e.getBody(), e.getCreatedAt()); }
    }
    public record RelatedView(Long id, String reportNumber, String reporterUsername, String reason, String status, Instant createdAt) {}
    public record DetailView(Row report, Map<String, Object> evidence, Instant evidenceCapturedAt, List<EventView> events, List<RelatedView> related,
                             long reporterSubmitted, long reportedReceived, long previousModerationActions, Map<String, Object> chat) {}
    public record Assignee(Long id, String name, String role) {}

    public record Reason(@NotNull Long version, @NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record AssignBody(@NotNull Long version, @NotNull Long assigneeId, @NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record PriorityBody(@NotNull Long version, @NotBlank String priority, @NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record StatusBody(@NotNull Long version, @NotBlank String status, @NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record ResolveBody(@NotNull Long version, @NotBlank String decision, @NotBlank @Size(min = 3, max = 1000) String reason) {}
    public record NoteBody(@NotBlank @Size(min = 1, max = 2000) String note) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_reports.view')")
    public PageResponse<Row> list(@RequestParam(required = false) String q, @RequestParam(required = false) String targetType,
                                  @RequestParam(required = false) String category, @RequestParam(required = false) String priority,
                                  @RequestParam(required = false) String severity, @RequestParam(required = false) List<String> status,
                                  @RequestParam(required = false) String assignedTo, @RequestParam(required = false) Long reportedUserId,
                                  @RequestParam(required = false) Long reporterId, @RequestParam(defaultValue = "false") boolean multipleOnly,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                  @RequestParam(defaultValue = "createdAt") String sort, @RequestParam(defaultValue = "desc") String dir,
                                  @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
                                  @AuthenticationPrincipal AdminPrincipal actor) {
        var f = new ReportService.Filter(q, targetType, category, priority, severity, status, assignedTo, reportedUserId, reporterId,
                from == null ? null : from.atStartOfDay().toInstant(ZoneOffset.UTC),
                to == null ? null : to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC), multipleOnly);
        var result = service.list(f, actor, sort, "asc".equalsIgnoreCase(dir), page, size);
        var counts = service.targetCounts(result.getContent());
        return PageResponse.of(result, r -> Row.of(r, counts.getOrDefault(r.getTargetType() + ":" + r.getTargetId(), 1L)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_reports.view')")
    public DetailView get(@PathVariable Long id, @AuthenticationPrincipal AdminPrincipal actor) {
        var d = service.detail(id, actor);
        return new DetailView(Row.of(d.report(), d.onTarget()), d.evidence(), d.report().getEvidenceCapturedAt(),
                d.events().stream().map(EventView::of).toList(),
                d.related().stream().map(o -> new RelatedView(o.getId(), o.getReportNumber(), o.getReporterUsername(), o.getReason(), o.getStatus(), o.getCreatedAt())).toList(),
                d.reporterSubmitted(), d.reportedReceived(), d.previousActions(), d.chat());
    }

    @GetMapping("/assignees")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public List<Assignee> assignees(@AuthenticationPrincipal AdminPrincipal actor) {
        return service.assignees(actor).stream().map((AdminAccount a) -> new Assignee(a.getId(), a.getDisplayName(), a.getRole().getName())).toList();
    }

    @PostMapping("/sync")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public Map<String, Integer> sync() { return Map.of("ingested", ingest.sync() + chatIngest.sync() + groupIngest.sync()); }

    @PatchMapping("/{id}/assign")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public Row assign(@PathVariable Long id, @Valid @RequestBody AssignBody b, @AuthenticationPrincipal AdminPrincipal a) {
        return row(service.assign(id, b.assigneeId(), b.reason(), b.version(), a));
    }

    @PatchMapping("/{id}/priority")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public Row priority(@PathVariable Long id, @Valid @RequestBody PriorityBody b, @AuthenticationPrincipal AdminPrincipal a) {
        return row(service.setPriority(id, b.priority(), b.reason(), b.version(), a));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public Row status(@PathVariable Long id, @Valid @RequestBody StatusBody b, @AuthenticationPrincipal AdminPrincipal a) {
        return row(service.setStatus(id, b.status(), b.reason(), b.version(), a));
    }

    @PostMapping("/{id}/escalate")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public Row escalate(@PathVariable Long id, @Valid @RequestBody Reason b, @AuthenticationPrincipal AdminPrincipal a) {
        return row(service.escalate(id, b.reason(), b.version(), a));
    }

    @PostMapping("/{id}/resolve")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public Row resolve(@PathVariable Long id, @Valid @RequestBody ResolveBody b, @AuthenticationPrincipal AdminPrincipal a) {
        return row(service.resolve(id, b.decision(), b.reason(), b.version(), a));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public Row reject(@PathVariable Long id, @Valid @RequestBody Reason b, @AuthenticationPrincipal AdminPrincipal a) {
        return row(service.reject(id, b.reason(), b.version(), a));
    }

    @PostMapping("/{id}/notes")
    @PreAuthorize("hasAuthority('PERM_reports.manage')")
    public EventView note(@PathVariable Long id, @Valid @RequestBody NoteBody b, @AuthenticationPrincipal AdminPrincipal a) {
        return EventView.of(service.addNote(id, b.note(), a));
    }

    private static Row row(Report r) { return Row.of(r, 0); }
}
