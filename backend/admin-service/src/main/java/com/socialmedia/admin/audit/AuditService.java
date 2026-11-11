package com.socialmedia.admin.audit;

import com.socialmedia.admin.config.RequestIdFilter;
import com.socialmedia.admin.entity.AuditLog;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
public class AuditService {
    private final Repos.AuditLogs logs;

    public AuditService(Repos.AuditLogs logs) { this.logs = logs; }

    public record Entry(String action, String targetType, String targetId, Long relatedReportId,
                        String previousState, String newState, String reason) {
        public static Entry of(String action, String targetType, String targetId, String reason) {
            return new Entry(action, targetType, targetId, null, null, null, reason);
        }
    }

    /** Joins the caller's transaction so the audit row commits/rolls back together with the action it describes. */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(Entry e) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        AdminPrincipal p = auth != null && auth.getPrincipal() instanceof AdminPrincipal ap ? ap : null;
        write(e, p == null ? null : p.id(), p == null ? null : p.name(), p == null ? null : p.role());
    }

    /** For events with no authenticated principal (failed/successful logins). Own transaction so failures are kept. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAs(Entry e, Long adminId, String adminName, String adminRole) {
        write(e, adminId, adminName, adminRole);
    }

    private void write(Entry e, Long adminId, String name, String role) {
        AuditLog l = new AuditLog();
        l.setAdminId(adminId); l.setAdminName(name); l.setAdminRole(role);
        l.setAction(e.action()); l.setTargetType(e.targetType()); l.setTargetId(e.targetId());
        l.setRelatedReportId(e.relatedReportId()); l.setPreviousState(e.previousState()); l.setNewState(e.newState());
        l.setReason(e.reason() == null ? null : e.reason().substring(0, Math.min(1000, e.reason().length())));
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra) {
            HttpServletRequest r = sra.getRequest();
            l.setIpAddress(r.getRemoteAddr()); // trust X-Forwarded-For only behind a configured proxy
            l.setRequestId((String) r.getAttribute(RequestIdFilter.ATTR));
        }
        logs.save(l);
    }
}
