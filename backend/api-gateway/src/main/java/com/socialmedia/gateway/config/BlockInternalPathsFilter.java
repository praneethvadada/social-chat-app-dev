package com.socialmedia.gateway.config;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Service-to-service endpoints live under "/internal/...". The gateway strips prefixes like /api/auth, /api/social and
 * /api/admin and forwards the rest, so "/api/auth/internal/admin/users" would reach auth-service's internal API from the
 * internet. Every internal endpoint is also protected by the shared secret, but the secret is the only thing standing
 * between the internet and unmasked user data, so the gateway refuses these paths outright (404, no hint they exist).
 */
@Component
public class BlockInternalPathsFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (isInternal(exchange.getRequest().getURI().getRawPath())) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    /** True if any path segment is "internal" after decoding (handles %2F, %69nternal, double slashes, dot segments and case). */
    public static boolean isInternal(String rawPath) {
        if (rawPath == null) return false;
        String p = rawPath;
        for (int i = 0; i < 3; i++) { // decode repeatedly so double-encoding cannot hide a segment
            String d;
            try { d = URLDecoder.decode(p.replace("+", "%2B"), StandardCharsets.UTF_8); } catch (IllegalArgumentException e) { return true; } // malformed escapes: refuse
            if (d.equals(p)) break;
            p = d;
        }
        for (String seg : p.replace('\\', '/').toLowerCase(Locale.ROOT).split("/")) {
            if (seg.equals("internal") || seg.equals("internal;") || seg.startsWith("internal;")) return true; // ;params are stripped by some servers
        }
        return false;
    }

    @Override
    public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }
}
