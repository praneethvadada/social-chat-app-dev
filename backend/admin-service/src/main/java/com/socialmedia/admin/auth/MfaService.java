package com.socialmedia.admin.auth;

import com.socialmedia.admin.audit.AuditService;
import com.socialmedia.admin.audit.AuditService.Entry;
import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.LoginRateLimiter;
import com.socialmedia.admin.security.MfaCrypto;
import com.socialmedia.admin.security.TokenHasher;
import com.socialmedia.admin.security.Totp;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * TOTP two-factor for admin accounts. Secrets are encrypted at rest; recovery codes are stored only as hashes and work once.
 * Every verification is rate limited per admin, and a TOTP code can never be accepted twice (replay protection).
 */
@Service
public class MfaService {
    static final String ISSUER = "Trust & Safety Admin";
    static final int RECOVERY_CODES = 8;
    private static final String RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O/1/I
    private final SecureRandom rng = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final MfaCrypto crypto;
    private final LoginRateLimiter limiter;
    private final AuditService audit;
    private final Repos.AdminAccounts admins;
    private final Repos.AdminSessions sessions;
    private final PasswordEncoder encoder;

    public MfaService(JdbcTemplate jdbc, MfaCrypto crypto, LoginRateLimiter limiter, AuditService audit, Repos.AdminAccounts admins, Repos.AdminSessions sessions, PasswordEncoder encoder) {
        this.jdbc = jdbc; this.crypto = crypto; this.limiter = limiter; this.audit = audit; this.admins = admins; this.sessions = sessions; this.encoder = encoder;
    }

    public boolean isEnabled(Long adminId) {
        Integer n = jdbc.queryForObject("select count(*) from admin_mfa where admin_id = ? and enabled = 1", Integer.class, adminId);
        return n != null && n > 0;
    }

    public Map<String, Object> status(Long adminId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", isEnabled(adminId));
        Integer left = jdbc.queryForObject("select count(*) from admin_mfa_recovery where admin_id = ? and used_at is null", Integer.class, adminId);
        m.put("recoveryCodesLeft", isEnabled(adminId) ? left : 0);
        return m;
    }

    /** Starts (or restarts) enrolment. Nothing is enforced until the user proves they can produce a code via enable(). */
    @Transactional
    public Map<String, Object> beginSetup(Long adminId) {
        if (isEnabled(adminId)) throw new ApiException(HttpStatus.CONFLICT, "Two-factor is already on. Turn it off first to set it up again.");
        AdminAccount a = admin(adminId);
        String secret = Totp.newSecret();
        jdbc.update("insert into admin_mfa (admin_id, secret_enc, enabled, last_step, created_at) values (?,?,0,0,?) on duplicate key update secret_enc = values(secret_enc), enabled = 0, last_step = 0, created_at = values(created_at)",
                adminId, crypto.encrypt(secret), Timestamp.from(Instant.now()));
        return Map.of("secret", secret, "otpauthUri", Totp.otpauthUri(ISSUER, a.getEmail(), secret));
    }

    @Transactional
    public List<String> enable(Long adminId, String code) {
        throttle("mfa-setup:" + adminId);
        List<Map<String, Object>> r = jdbc.queryForList("select secret_enc, enabled from admin_mfa where admin_id = ? for update", adminId);
        if (r.isEmpty() || truthy(r.get(0).get("enabled"))) throw new ApiException(HttpStatus.CONFLICT, "Start setup first");
        long step = Totp.verify(crypto.decrypt((String) r.get(0).get("secret_enc")), code, Totp.stepAt(Instant.now().getEpochSecond()), 0);
        if (step < 0) throw new ApiException(HttpStatus.BAD_REQUEST, "That code is not right. Check your phone's clock and try the newest code.");
        jdbc.update("update admin_mfa set enabled = 1, last_step = ?, enabled_at = ? where admin_id = ?", step, Timestamp.from(Instant.now()), adminId);
        List<String> codes = newRecoveryCodes(adminId);
        audit.record(Entry.of("MFA_ENABLED", "ADMIN", String.valueOf(adminId), null));
        return codes;
    }

    @Transactional
    public void disable(Long adminId, String password, String code) {
        AdminAccount a = admin(adminId);
        throttle("mfa-disable:" + adminId);
        if (!encoder.matches(password == null ? "" : password, a.getPasswordHash())) throw new ApiException(HttpStatus.UNAUTHORIZED, "Password is not correct");
        if (!verifyLogin(adminId, code)) throw new ApiException(HttpStatus.UNAUTHORIZED, "That code is not right");
        wipe(adminId);
        audit.record(Entry.of("MFA_DISABLED", "ADMIN", String.valueOf(adminId), "disabled by the account owner"));
    }

    @Transactional
    public List<String> regenerateRecoveryCodes(Long adminId, String code) {
        throttle("mfa-regen:" + adminId);
        if (!isEnabled(adminId)) throw new ApiException(HttpStatus.CONFLICT, "Two-factor is not on");
        if (!verifyLogin(adminId, code)) throw new ApiException(HttpStatus.UNAUTHORIZED, "That code is not right");
        List<String> codes = newRecoveryCodes(adminId);
        audit.record(Entry.of("MFA_RECOVERY_CODES_REGENERATED", "ADMIN", String.valueOf(adminId), null));
        return codes;
    }

    /** Lost phone and no recovery codes: a more senior admin resets two-factor; the person must enrol again and all their sessions end. */
    @Transactional
    public void reset(Long targetId, String reason) {
        wipe(targetId);
        sessions.revokeAllFor(targetId, Instant.now());
        audit.record(new Entry("MFA_RESET", "ADMIN", String.valueOf(targetId), null, "mfa=on", "mfa=off", reason));
    }

    /** True if {@code code} is a valid current TOTP code (consumed) or an unused recovery code (consumed). Rate limited per admin. */
    @Transactional
    public boolean verifyLogin(Long adminId, String code) {
        if (code == null || code.isBlank()) return false;
        List<Map<String, Object>> r = jdbc.queryForList("select secret_enc, last_step from admin_mfa where admin_id = ? and enabled = 1", adminId);
        if (r.isEmpty()) return false;
        String c = code.trim();
        if (c.matches("\\d{6}")) {
            long last = ((Number) r.get(0).get("last_step")).longValue();
            long step = Totp.verify(crypto.decrypt((String) r.get(0).get("secret_enc")), c, Totp.stepAt(Instant.now().getEpochSecond()), last);
            // atomic: two simultaneous submissions of the same code cannot both pass
            return step >= 0 && jdbc.update("update admin_mfa set last_step = ? where admin_id = ? and last_step < ?", step, adminId, step) == 1;
        }
        String norm = normaliseRecovery(c);
        if (norm.length() != 8) return false;
        boolean used = jdbc.update("update admin_mfa_recovery set used_at = ? where admin_id = ? and code_hash = ? and used_at is null", Timestamp.from(Instant.now()), adminId, TokenHasher.sha256(norm)) == 1;
        if (used) audit.recordAs(Entry.of("MFA_RECOVERY_CODE_USED", "ADMIN", String.valueOf(adminId), null), adminId, null, null);
        return used;
    }

    public void throttle(String key) {
        if (!limiter.tryAcquire(key)) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later.");
    }

    // ---------------------------------------------------------------- helpers
    private List<String> newRecoveryCodes(Long adminId) {
        jdbc.update("delete from admin_mfa_recovery where admin_id = ?", adminId);
        List<String> shown = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < 8; j++) sb.append(RECOVERY_ALPHABET.charAt(rng.nextInt(RECOVERY_ALPHABET.length())));
            jdbc.update("insert into admin_mfa_recovery (admin_id, code_hash) values (?,?) on duplicate key update code_hash = code_hash", adminId, TokenHasher.sha256(sb.toString()));
            shown.add(sb.substring(0, 4) + "-" + sb.substring(4));
        }
        return shown;
    }
    private void wipe(Long adminId) { jdbc.update("delete from admin_mfa_recovery where admin_id = ?", adminId); jdbc.update("delete from admin_mfa where admin_id = ?", adminId); }
    /** MySQL tinyint(1) arrives as Boolean with Connector/J but as a Number elsewhere. */
    static boolean truthy(Object v) { return v instanceof Boolean b ? b : v instanceof Number n && n.intValue() == 1; }
    static String normaliseRecovery(String s) { return s.replace("-", "").replace(" ", "").toUpperCase(); }
    private AdminAccount admin(Long id) { return admins.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Administrator not found")); }
}
