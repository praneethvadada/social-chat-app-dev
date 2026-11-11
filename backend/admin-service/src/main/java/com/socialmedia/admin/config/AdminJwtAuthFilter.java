package com.socialmedia.admin.config;

import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.security.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.stream.Collectors;

/**
 * Authenticates a Bearer admin token, then re-checks against the DB on EVERY request that the session is not revoked
 * and the admin is still ACTIVE, and loads current permissions. Deactivation, role changes and session revocation
 * therefore take effect immediately instead of when the token expires.
 */
@Component
public class AdminJwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final Repos.AdminAccounts admins;
    private final Repos.AdminSessions sessions;
    private final com.socialmedia.admin.auth.MfaService mfa;
    private final com.socialmedia.admin.settings.SettingsService settings;

    public AdminJwtAuthFilter(JwtService jwt, Repos.AdminAccounts admins, Repos.AdminSessions sessions, com.socialmedia.admin.auth.MfaService mfa, com.socialmedia.admin.settings.SettingsService settings) {
        this.jwt = jwt; this.admins = admins; this.sessions = sessions; this.mfa = mfa; this.settings = settings;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            jwt.parse(header.substring(7)).ifPresent(ids -> {
                var session = sessions.findById(ids[1]).filter(s -> s.getAdminId() == ids[0] && s.isActive(Instant.now()));
                var admin = session.flatMap(s -> admins.findById(s.getAdminId())).filter(a -> AdminAccount.ACTIVE.equals(a.getStatus()));
                admin.ifPresent(a -> {
                    var perms = a.getRole().getPermissions().stream().map(p -> p.getPermissionKey()).collect(Collectors.toSet());
                    var principal = new AdminPrincipal(a.getId(), a.getDisplayName(), a.getRole().getName(), a.getRole().getRankLevel(), perms, ids[1]);
                    var authorities = perms.stream().map(p -> new SimpleGrantedAuthority("PERM_" + p)).toList();
                    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, authorities));
                });
            });
        }
        if (mustEnrolMfa(req)) { // the role requires two-factor and this person has not set it up: only /auth/** (incl. the setup endpoints) works
            res.setStatus(HttpServletResponse.SC_FORBIDDEN); res.setContentType("application/json");
            res.getWriter().write("{\"error\":\"Set up two-factor authentication to continue\",\"code\":\"MFA_SETUP_REQUIRED\"}");
            return;
        }
        chain.doFilter(req, res);
    }

    private boolean mustEnrolMfa(HttpServletRequest req) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AdminPrincipal p)) return false;
        if (req.getRequestURI().startsWith(req.getContextPath() + "/auth/")) return false;
        int min = settings.getInt(com.socialmedia.admin.settings.SettingsService.REQUIRE_MFA_MIN_RANK);
        return min > 0 && p.rank() >= min && !mfa.isEnabled(p.id());
    }
}
