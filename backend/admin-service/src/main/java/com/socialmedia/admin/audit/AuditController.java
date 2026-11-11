package com.socialmedia.admin.audit;

import com.socialmedia.admin.common.PageResponse;
import com.socialmedia.admin.entity.AuditLog;
import com.socialmedia.admin.repository.Repos;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

@RestController
@RequestMapping("/audit-logs")
public class AuditController {
    private final Repos.AuditLogs logs;
    public AuditController(Repos.AuditLogs logs) { this.logs = logs; }

    public record AuditView(Long id, Long adminId, String adminName, String adminRole, String action, String targetType,
                            String targetId, Long relatedReportId, String previousState, String newState, String reason,
                            String ipAddress, String requestId, Instant createdAt) {
        static AuditView of(AuditLog l) {
            return new AuditView(l.getId(), l.getAdminId(), l.getAdminName(), l.getAdminRole(), l.getAction(), l.getTargetType(),
                    l.getTargetId(), l.getRelatedReportId(), l.getPreviousState(), l.getNewState(), l.getReason(),
                    l.getIpAddress(), l.getRequestId(), l.getCreatedAt());
        }
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_audit.view')")
    public PageResponse<AuditView> list(@RequestParam(required = false) Long adminId, @RequestParam(required = false) String action,
                                        @RequestParam(required = false) String targetType, @RequestParam(required = false) String targetId,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        Instant f = from == null ? Instant.EPOCH : from.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant t = to == null ? Instant.parse("9999-01-01T00:00:00Z") : to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        var pr = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(logs.search(adminId, action, targetType, targetId, f, t, pr), AuditView::of);
    }
}
