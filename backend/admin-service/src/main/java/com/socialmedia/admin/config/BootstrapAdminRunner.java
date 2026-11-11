package com.socialmedia.admin.config;

import com.socialmedia.admin.entity.AdminAccount;
import com.socialmedia.admin.repository.Repos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** First-run convenience: creates the initial SUPER_ADMIN from env vars only if no admin exists. No default password. */
@Component
public class BootstrapAdminRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);
    private final Repos.AdminAccounts admins;
    private final Repos.AdminRoles roles;
    private final PasswordEncoder encoder;
    private final AdminProperties props;

    public BootstrapAdminRunner(Repos.AdminAccounts admins, Repos.AdminRoles roles, PasswordEncoder encoder, AdminProperties props) {
        this.admins = admins; this.roles = roles; this.encoder = encoder; this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        var b = props.bootstrap();
        if (admins.count() > 0 || b == null || b.email() == null || b.email().isBlank()) return;
        if (b.password() == null || b.password().length() < 12) {
            log.error("ADMIN_BOOTSTRAP_PASSWORD must be at least 12 characters; no admin created");
            return;
        }
        AdminAccount a = new AdminAccount();
        a.setEmail(b.email().toLowerCase()); a.setUsername("superadmin"); a.setDisplayName("Super Admin");
        a.setPasswordHash(encoder.encode(b.password()));
        a.setRole(roles.findByName("SUPER_ADMIN").orElseThrow());
        admins.save(a);
        log.warn("Bootstrap SUPER_ADMIN created for {}. Unset ADMIN_BOOTSTRAP_* and change the password.", a.getEmail());
    }
}
