package com.socialmedia.admin.auth;

import com.socialmedia.admin.common.ApiException;
import com.socialmedia.admin.config.AdminProperties;
import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.repository.Repos;
import com.socialmedia.admin.security.AdminPrincipal;
import com.socialmedia.admin.settings.SettingsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/auth")
public class AuthController {
    static final String COOKIE = "admin_refresh";
    private final AuthService auth;
    private final Repos.AdminAccounts admins;
    private final AdminProperties props;
    private final MfaService mfa;
    private final SettingsService settings;

    public AuthController(AuthService auth, Repos.AdminAccounts admins, AdminProperties props, MfaService mfa, SettingsService settings) {
        this.auth = auth; this.admins = admins; this.props = props; this.mfa = mfa; this.settings = settings;
    }

    public record LoginRequest(@NotBlank @Size(max = 150) String identifier, @NotBlank @Size(max = 200) String password) {}
    public record AdminProfile(Long id, String username, String name, String email, String role, List<String> permissions, String profilePicture,
                               boolean mfaEnabled, boolean mfaSetupRequired) {
        static AdminProfile of(AdminAccount a, boolean mfaEnabled, boolean setupRequired) {
            return new AdminProfile(a.getId(), a.getUsername(), a.getDisplayName(), a.getEmail(), a.getRole().getName(),
                    a.getRole().getPermissions().stream().map(p -> p.getPermissionKey()).sorted().toList(), a.getProfilePicture(), mfaEnabled, setupRequired);
        }
    }
    public record LoginResult(String accessToken, long expiresInSeconds, AdminProfile admin, Boolean mfaRequired, String mfaChallengeToken) {}
    public record MfaVerifyRequest(@NotBlank @Size(max = 2000) String token, @NotBlank @Size(max = 30) String code) {}
    public record CodeRequest(@NotBlank @Size(max = 30) String code) {}
    public record DisableRequest(@NotBlank @Size(max = 200) String password, @NotBlank @Size(max = 30) String code) {}

    @PostMapping("/login")
    public LoginResult login(@Valid @RequestBody LoginRequest req, HttpServletRequest http, HttpServletResponse res) {
        AuthService.Outcome o = auth.login(req.identifier(), req.password(), http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT));
        if (o.issued() == null) { // second factor still required: no session, no cookie
            res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return new LoginResult(null, 0, null, true, o.mfaChallengeToken());
        }
        return respond(o.issued(), res);
    }

    @PostMapping("/mfa/verify")
    public LoginResult mfaVerify(@Valid @RequestBody MfaVerifyRequest req, HttpServletRequest http, HttpServletResponse res) {
        return respond(auth.verifyMfa(req.token(), req.code(), http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT)), res);
    }

    @GetMapping("/mfa/status")
    public java.util.Map<String, Object> mfaStatus(@AuthenticationPrincipal AdminPrincipal p) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>(mfa.status(p.id()));
        m.put("requiredForYou", requiredFor(p.rank())); m.put("requiredFromRank", settings.getInt(SettingsService.REQUIRE_MFA_MIN_RANK));
        return m;
    }

    @PostMapping("/mfa/setup")
    public java.util.Map<String, Object> mfaSetup(@AuthenticationPrincipal AdminPrincipal p, HttpServletResponse res) {
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return mfa.beginSetup(p.id());
    }

    @PostMapping("/mfa/enable")
    public java.util.Map<String, Object> mfaEnable(@Valid @RequestBody CodeRequest r, @AuthenticationPrincipal AdminPrincipal p, HttpServletResponse res) {
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return java.util.Map.of("recoveryCodes", mfa.enable(p.id(), r.code()));
    }

    @PostMapping("/mfa/recovery-codes")
    public java.util.Map<String, Object> mfaRecovery(@Valid @RequestBody CodeRequest r, @AuthenticationPrincipal AdminPrincipal p, HttpServletResponse res) {
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return java.util.Map.of("recoveryCodes", mfa.regenerateRecoveryCodes(p.id(), r.code()));
    }

    @PostMapping("/mfa/disable")
    public java.util.Map<String, Boolean> mfaDisable(@Valid @RequestBody DisableRequest r, @AuthenticationPrincipal AdminPrincipal p) {
        if (requiredFor(p.rank())) throw new ApiException(HttpStatus.FORBIDDEN, "Your role is required to use two-factor, so it cannot be turned off");
        mfa.disable(p.id(), r.password(), r.code());
        return java.util.Map.of("ok", true);
    }

    private boolean requiredFor(int rank) { int min = settings.getInt(SettingsService.REQUIRE_MFA_MIN_RANK); return min > 0 && rank >= min; }

    @PostMapping("/refresh")
    public LoginResult refresh(HttpServletRequest http, HttpServletResponse res) {
        String token = http.getCookies() == null ? null : Arrays.stream(http.getCookies()).filter(c -> COOKIE.equals(c.getName()))
                .map(c -> c.getValue()).findFirst().orElse(null);
        return respond(auth.refresh(token, http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT)), res);
    }

    @GetMapping("/me")
    public AdminProfile me(@AuthenticationPrincipal AdminPrincipal p) {
        return profile(admins.findById(p.id()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Unknown admin")));
    }

    @PostMapping("/logout")
    public void logout(@AuthenticationPrincipal AdminPrincipal p, HttpServletResponse res) {
        if (p != null) auth.logout(p.sessionId(), p.id());
        res.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
    }

    private LoginResult respond(AuthService.Issued i, HttpServletResponse res) {
        res.addHeader(HttpHeaders.SET_COOKIE, cookie(i.refreshToken(), Duration.ofSeconds(props.jwt().refreshTtlSeconds())).toString());
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return new LoginResult(i.accessToken(), i.expiresInSeconds(), profile(i.admin()), null, null);
    }

    private AdminProfile profile(AdminAccount a) {
        boolean on = mfa.isEnabled(a.getId());
        return AdminProfile.of(a, on, !on && requiredFor(a.getRole().getRankLevel()));
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(props.cookie().secure()).sameSite("Strict")
                .path("/api/admin/auth").maxAge(maxAge).build();
    }
}
