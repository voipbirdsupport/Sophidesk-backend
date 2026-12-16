package com.voipbird.omnicrm.config;

import com.voipbird.omnicrm.model.AppUser;
import com.voipbird.omnicrm.repository.UserRepository;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.util.PasswordPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Component
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {
    private final BootstrapProperties props;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        jdbc.execute("select pg_advisory_xact_lock(740212001)");
        if (users.existsBySystemAdminTrueAndDeletedAtIsNull()) return;
        String username = props.username() == null ? "" : props.username().trim().toLowerCase(Locale.ROOT);
        String email = props.email() == null ? "" : props.email().trim().toLowerCase(Locale.ROOT);
        if (!username.matches("[a-z0-9][a-z0-9._-]{2,79}") || email.length() > 254 || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))
            throw new IllegalStateException("Set a valid BOOTSTRAP_ADMIN_USERNAME and BOOTSTRAP_ADMIN_EMAIL for the first start");
        PasswordPolicy.validate(props.password());
        if (props.password().startsWith("REPLACE_WITH_"))
            throw new IllegalStateException("Replace the bootstrap password");
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setEmail(email);
        u.setDisplayName("System Administrator");
        u.setPasswordHash(encoder.encode(props.password()));
        u.setSystemAdmin(true);
        users.saveAndFlush(u);
        audit.recordAs(u.getId(), "BOOTSTRAP", "USER", u.getId());
    }
}
