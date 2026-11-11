package com.socialmedia.admin;

import com.socialmedia.admin.config.AdminProperties;
import com.socialmedia.admin.security.JwtService;
import com.socialmedia.admin.security.LoginRateLimiter;
import com.socialmedia.admin.security.TokenHasher;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

class SecurityPrimitivesTest {
    private static AdminProperties props(String secret) {
        return new AdminProperties(new AdminProperties.Jwt(secret, 900, 3600), new AdminProperties.Cookie(true), java.util.List.of(), null);
    }

    @Test void rejectsShortSecret() {
        assertThrows(IllegalStateException.class, () -> new JwtService(props("short")));
    }

    @Test void roundTripsAdminToken() {
        JwtService jwt = new JwtService(props("0123456789-0123456789-0123456789-ab"));
        var ids = jwt.parse(jwt.issue(7L, 42L)).orElseThrow();
        assertEquals(7L, ids[0]);
        assertEquals(42L, ids[1]);
    }

    @Test void rejectsTokenSignedWithDifferentSecret() {
        JwtService a = new JwtService(props("0123456789-0123456789-0123456789-ab"));
        JwtService b = new JwtService(props("another-secret-another-secret-123456"));
        assertTrue(a.parse(b.issue(1L, 1L)).isEmpty());
    }

    @Test void rejectsMobileStyleTokenWithoutAdminAudience() {
        String secret = "0123456789-0123456789-0123456789-ab";
        String mobile = Jwts.builder().subject("5").claim("userId", 5).expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
        assertTrue(new JwtService(props(secret)).parse(mobile).isEmpty(), "same secret but no aud=admin-panel must fail");
    }

    @Test void rateLimiterBlocksAfterTenAttempts() {
        LoginRateLimiter l = new LoginRateLimiter();
        for (int i = 0; i < 10; i++) assertTrue(l.tryAcquire("k"));
        assertFalse(l.tryAcquire("k"));
        assertTrue(l.tryAcquire("other"));
    }

    @Test void opaqueTokensAreUniqueAndHashStable() {
        String a = TokenHasher.newOpaqueToken();
        assertNotEquals(a, TokenHasher.newOpaqueToken());
        assertEquals(64, TokenHasher.sha256(a).length());
        assertEquals(TokenHasher.sha256(a), TokenHasher.sha256(a));
    }
}
