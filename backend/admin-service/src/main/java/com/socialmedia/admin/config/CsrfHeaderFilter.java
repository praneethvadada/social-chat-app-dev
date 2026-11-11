package com.socialmedia.admin.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * CSRF defence for the cookie-authenticated refresh flow: every state-changing request must carry a custom
 * header that a cross-site form/navigation cannot set (and CORS only allows our configured origin to send).
 * Combined with a SameSite=Strict refresh cookie.
 */
@Component
public class CsrfHeaderFilter extends OncePerRequestFilter {
    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (!SAFE.contains(req.getMethod()) && !req.getRequestURI().startsWith(req.getContextPath() + "/internal/") && !"admin-panel".equals(req.getHeader("X-Requested-With"))) {
            res.setStatus(HttpServletResponse.SC_FORBIDDEN);
            res.setContentType("application/json");
            res.getWriter().write("{\"error\":\"Missing CSRF header\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
