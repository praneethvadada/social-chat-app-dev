package com.socialmedia.admin.dashboard;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.socialmedia.admin.security.AdminPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

@RestController
@RequestMapping("/dashboard")
public class DashboardController {
    private final DashboardService service;
    private final AnalyticsService analytics;
    public DashboardController(DashboardService service, AnalyticsService analytics) { this.service = service; this.analytics = analytics; }

    /** Totals are all-time (current state). Use /analytics for anything date-range based. */
    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('PERM_dashboard.view')")
    public Map<String, Object> overview() { return service.overview(); }

    /** Trends, breakdowns and KPIs for [from, to] (UTC days, inclusive, max 366). Defaults to the last 30 days. */
    @GetMapping("/analytics")
    @PreAuthorize("hasAuthority('PERM_dashboard.view')")
    public Map<String, Object> analytics(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @AuthenticationPrincipal AdminPrincipal actor) {
        return analytics.analytics(AnalyticsService.range(from, to), actor);
    }
}
