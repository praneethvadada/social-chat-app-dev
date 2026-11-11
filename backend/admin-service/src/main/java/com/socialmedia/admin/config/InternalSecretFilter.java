package com.socialmedia.admin.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Service-to-service guard for /internal/**: constant-time check of the shared secret; everything else on the path is rejected. */
@Component
public class InternalSecretFilter extends OncePerRequestFilter {
    private final byte[] secret;
    public InternalSecretFilter(@Value("${internal.service.secret}") String secret) { this.secret = secret.getBytes(StandardCharsets.UTF_8); }

    @Override protected boolean shouldNotFilter(HttpServletRequest r) { return !r.getRequestURI().startsWith(r.getContextPath() + "/internal/"); }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String h = req.getHeader("X-Internal-Secret");
        if (h == null || secret.length == 0 || !MessageDigest.isEqual(secret, h.getBytes(StandardCharsets.UTF_8))) {
            res.setStatus(HttpServletResponse.SC_FORBIDDEN); res.setContentType("application/json"); res.getWriter().write("{\"error\":\"Forbidden\"}"); return;
        }
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("internal-service", null, AuthorityUtils.createAuthorityList("INTERNAL")));
        chain.doFilter(req, res);
    }
}
