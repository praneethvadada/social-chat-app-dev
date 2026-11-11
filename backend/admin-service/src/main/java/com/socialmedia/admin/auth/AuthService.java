package com.socialmedia.admin.auth;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.config.AdminProperties;
import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.entity.AdminSession;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.JwtService;
import com.socialmedia.admin.security.LoginRateLimiter;
import com.socialmedia.admin.security.TokenHasher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

@Service
public class AuthService {
    private static final int MAX_FAILED = 5;
    private static final Duration LOCK = Duration.ofMinutes(15);
    // Verified against when the identifier is unknown so response time doesn't reveal which accounts exist.
    private final String dummyHash;

    private final Repos.AdminAccounts admins;
    private final Repos.AdminSessions sessions;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AdminProperties props;
    private final AuditService audit;
    private final LoginRateLimiter limiter;
    private final MfaService mfa;

    public AuthService(Repos.AdminAccounts admins, Repos.AdminSessions sessions, PasswordEncoder encoder, JwtService jwt,
                       AdminProperties props, AuditService audit, LoginRateLimiter limiter, MfaService mfa) {
        this.mfa = mfa;
        this.admins = admins; this.sessions = sessions; this.encoder = encoder; this.jwt = jwt;
        this.props = props; this.audit = audit; this.limiter = limiter;
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    public record Issued(String accessToken, long expiresInSeconds, AdminAccount admin, String refreshToken) {}
    /** Either a full session, or (second factor still needed) just a short-lived challenge token. */
    public record Outcome(Issued issued, String mfaChallengeToken) {}

    @Transactional(noRollbackFor = ApiException.class)
    public Outcome login(String identifier, String password, String ip, String userAgent) {
        String id = identifier.trim();
        if (!limiter.tryAcquire("ip:" + ip) || !limiter.tryAcquire("id:" + id.toLowerCase())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
        }
        AdminAccount a = admins.findByIdentifier(id).orElse(null);
        boolean usable = a != null && AdminAccount.ACTIVE.equals(a.getStatus())
                && (a.getLockedUntil() == null || a.getLockedUntil().isBefore(Instant.now()));
        boolean ok = encoder.matches(password, a != null ? a.getPasswordHash() : dummyHash) && usable;
        if (!ok) {
            if (a != null && usable) {
                a.setFailedLogins(a.getFailedLogins() + 1);
                if (a.getFailedLogins() >= MAX_FAILED) { a.setLockedUntil(Instant.now().plus(LOCK)); a.setFailedLogins(0); }
            }
            audit.recordAs(Entry.of("LOGIN_FAILED", "ADMIN", a == null ? null : String.valueOf(a.getId()), "identifier=" + safe(id)),
                    a == null ? null : a.getId(), a == null ? null : a.getDisplayName(), a == null ? null : a.getRole().getName());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        a.setFailedLogins(0); a.setLockedUntil(null);
        if (mfa.isEnabled(a.getId())) { // password alone never creates a session for an account with two-factor
            audit.recordAs(Entry.of("LOGIN_MFA_REQUIRED", "ADMIN", String.valueOf(a.getId()), null), a.getId(), a.getDisplayName(), a.getRole().getName());
            return new Outcome(null, jwt.issueChallenge(a.getId()));
        }
        a.setLastLoginAt(Instant.now());
        Issued issued = newSession(a, ip, userAgent);
        audit.recordAs(Entry.of("LOGIN_SUCCESS", "ADMIN", String.valueOf(a.getId()), null), a.getId(), a.getDisplayName(), a.getRole().getName());
        return new Outcome(issued, null);
    }

    /** Second step of sign-in: a valid challenge token plus a current code (or a recovery code). */
    @Transactional(noRollbackFor = ApiException.class)
    public Issued verifyMfa(String challengeToken, String code, String ip, String userAgent) {
        Long adminId = jwt.parseChallenge(challengeToken == null ? "" : challengeToken).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Your sign-in expired. Start again."));
        mfa.throttle("mfa-verify:" + adminId);
        mfa.throttle("mfa-verify-ip:" + ip);
        AdminAccount a = admins.findById(adminId).filter(x -> AdminAccount.ACTIVE.equals(x.getStatus())).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));
        if (!mfa.verifyLogin(adminId, code)) {
            audit.recordAs(Entry.of("MFA_VERIFY_FAILED", "ADMIN", String.valueOf(adminId), null), adminId, a.getDisplayName(), a.getRole().getName());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "That code is not right");
        }
        a.setLastLoginAt(Instant.now());
        Issued issued = newSession(a, ip, userAgent);
        audit.recordAs(Entry.of("LOGIN_SUCCESS", "ADMIN", String.valueOf(adminId), "second factor verified"), adminId, a.getDisplayName(), a.getRole().getName());
        return issued;
    }

    /** Rotating refresh: each token is single-use. Presenting an already-used token means theft → kill all sessions. */
    @Transactional(noRollbackFor = ApiException.class)
    public Issued refresh(String refreshToken, String ip, String userAgent) {
        if (refreshToken == null || refreshToken.isBlank()) throw new ApiException(HttpStatus.UNAUTHORIZED, "No session");
        AdminSession s = sessions.findByRefreshHash(TokenHasher.sha256(refreshToken))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid session"));
        if (s.getRevokedAt() != null) {
            sessions.revokeAllFor(s.getAdminId(), Instant.now());
            audit.recordAs(Entry.of("REFRESH_TOKEN_REUSE", "ADMIN", String.valueOf(s.getAdminId()), "All sessions revoked"), s.getAdminId(), null, null);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid session");
        }
        AdminAccount a = admins.findById(s.getAdminId()).filter(x -> AdminAccount.ACTIVE.equals(x.getStatus())).orElse(null);
        if (!s.isActive(Instant.now()) || a == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "Session expired");
        s.setRevokedAt(Instant.now());
        return newSession(a, ip, userAgent);
    }

    @Transactional
    public void logout(Long sessionId, Long adminId) {
        sessions.findById(sessionId).filter(s -> s.getAdminId().equals(adminId)).ifPresent(s -> {
            if (s.getRevokedAt() == null) s.setRevokedAt(Instant.now());
        });
        audit.record(Entry.of("LOGOUT", "ADMIN", String.valueOf(adminId), null));
    }

    private Issued newSession(AdminAccount a, String ip, String ua) {
        String refresh = TokenHasher.newOpaqueToken();
        AdminSession s = new AdminSession();
        s.setAdminId(a.getId()); s.setRefreshHash(TokenHasher.sha256(refresh));
        s.setIpAddress(ip); s.setUserAgent(ua == null ? null : ua.substring(0, Math.min(255, ua.length())));
        s.setExpiresAt(Instant.now().plusSeconds(props.jwt().refreshTtlSeconds()));
        s = sessions.save(s);
        return new Issued(jwt.issue(a.getId(), s.getId()), jwt.accessTtlSeconds(), a, refresh);
    }

    private static String safe(String s) { return s.substring(0, Math.min(100, s.length())).replaceAll("[\\r\\n]", " "); }
}
