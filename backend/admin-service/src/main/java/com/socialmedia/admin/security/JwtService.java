package com.socialmedia.admin.security;

import com.socialmedia.admin.config.AdminProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

/**
 * Admin access tokens. Signed with a secret that is separate from the mobile-app JWT secret and tagged
 * aud=admin-panel, so a mobile token can never validate here and an admin token can never validate there.
 */
@Component
public class JwtService {
    static final String AUDIENCE = "admin-panel";
    private final SecretKey key;
    private final long accessTtl;

    public JwtService(AdminProperties props) {
        String secret = props.jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("ADMIN_JWT_SECRET must be set and at least 32 bytes long");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTtl = props.jwt().accessTtlSeconds();
    }

    public long accessTtlSeconds() { return accessTtl; }

    public String issue(Long adminId, Long sessionId) {
        Instant now = Instant.now();
        return Jwts.builder().subject(String.valueOf(adminId)).audience().add(AUDIENCE).and()
                .claim("sid", sessionId).issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(accessTtl)))
                .signWith(key).compact();
    }

    /** Proves the password step passed; carries no session and is rejected everywhere except MFA verification. */
    public String issueChallenge(Long adminId) {
        Instant now = Instant.now();
        return Jwts.builder().subject(String.valueOf(adminId)).audience().add(AUDIENCE).and().claim("typ", "mfa-challenge")
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(300))).signWith(key).compact();
    }

    public Optional<Long> parseChallenge(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).requireAudience(AUDIENCE).build().parseSignedClaims(token).getPayload();
            return "mfa-challenge".equals(c.get("typ", String.class)) ? Optional.of(Long.parseLong(c.getSubject())) : Optional.empty();
        } catch (JwtException | IllegalArgumentException | NullPointerException e) { return Optional.empty(); }
    }

    /** Subject + session id, or empty if the token is invalid, expired or for another audience. */
    public Optional<long[]> parse(String token) {
        try {
            Claims c = Jwts.parser().verifyWith(key).requireAudience(AUDIENCE).build().parseSignedClaims(token).getPayload();
            if (c.get("typ") != null) return Optional.empty(); // a challenge token is never an access token
            return Optional.of(new long[]{Long.parseLong(c.getSubject()), c.get("sid", Number.class).longValue()});
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
