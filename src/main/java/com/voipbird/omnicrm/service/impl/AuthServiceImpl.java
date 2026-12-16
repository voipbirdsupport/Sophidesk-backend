package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.config.SecurityProperties;
import com.voipbird.omnicrm.dto.AuthDtos.*;
import com.voipbird.omnicrm.model.AuthSession;
import com.voipbird.omnicrm.model.RefreshToken;
import com.voipbird.omnicrm.repository.AuthSessionRepository;
import com.voipbird.omnicrm.repository.RefreshTokenRepository;
import com.voipbird.omnicrm.repository.UserRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.security.CustomUserDetails;
import com.voipbird.omnicrm.security.jwt.JwtService;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.AuthService;
import com.voipbird.omnicrm.util.Hashing;
import com.voipbird.omnicrm.util.PasswordPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {
    private final AuthenticationManager authenticationManager;
    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final RefreshTokenRepository tokens;
    private final SecurityProperties config;
    private final Clock clock;
    private final JwtService jwt;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private static BadCredentialsException invalid() {
        return new BadCredentialsException("Invalid credentials or session");
    }

    @Transactional
    public Tokens login(Login r) {
        if (!PasswordPolicy.validForVerification(r.password())) throw invalid();
        var auth = authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(r.username().trim().toLowerCase(Locale.ROOT), r.password()));
        var principal = (CustomUserDetails) auth.getPrincipal();
        var user = users.lockById(principal.id()).orElseThrow(AuthServiceImpl::invalid);
        entityManager.refresh(user, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (!user.isActive() || user.getDeletedAt() != null || user.getTokenVersion() != principal.tokenVersion())
            throw invalid();
        var session = new AuthSession();
        session.setUser(user);
        session.setTokenVersion(user.getTokenVersion());
        session.setExpiresAt(clock.instant().plus(Duration.ofDays(config.refreshDays())));
        sessions.save(session);
        audit.recordAs(user.getId(), "LOGIN", "AUTH_SESSION", session.getId());
        return issue(session);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public Tokens refresh(Refresh r) {
        var t = tokens.lockByHash(Hashing.sha256(r.refreshToken())).orElseThrow(AuthServiceImpl::invalid);
        var s = sessions.lockById(t.getSession().getId()).orElseThrow(AuthServiceImpl::invalid);
        var now = clock.instant();
        var u = s.getUser();
        if (s.getRevokedAt() != null || !s.getExpiresAt().isAfter(now) || !u.isActive() || u.getDeletedAt() != null || u.getTokenVersion() != s.getTokenVersion())
            throw invalid();
        if (t.getUsedAt() != null) {
            s.setRevokedAt(now);
            audit.recordAs(u.getId(), "REFRESH_REUSE", "AUTH_SESSION", s.getId());
            throw invalid();
        }
        t.setUsedAt(now);
        return issue(s);
    }

    private Tokens issue(AuthSession s) {
        String raw = Hashing.randomToken();
        var t = new RefreshToken();
        t.setSession(s);
        t.setTokenHash(Hashing.sha256(raw));
        tokens.save(t);
        return new Tokens("Bearer", jwt.generate(s.getUser().getId(), s.getId(), s.getTokenVersion()), jwt.expiresIn(), raw);
    }

    @Transactional
    public void logout() {
        var p = CurrentUser.require();
        var s = sessions.lockById(p.sessionId()).orElseThrow(AuthServiceImpl::invalid);
        if (!s.getUser().getId().equals(p.id())) throw invalid();
        s.setRevokedAt(clock.instant());
        audit.record("LOGOUT", "AUTH_SESSION", s.getId());
    }

    @Transactional
    public void changePassword(ChangePassword r) {
        var p = CurrentUser.require();
        var u = users.lockById(p.id()).orElseThrow(AuthServiceImpl::invalid);
        if (!PasswordPolicy.validForVerification(r.currentPassword()) || !encoder.matches(r.currentPassword(), u.getPasswordHash()))
            throw invalid();
        PasswordPolicy.validate(r.newPassword());
        u.setPasswordHash(encoder.encode(r.newPassword()));
        u.setTokenVersion(u.getTokenVersion() + 1);
        audit.record("CHANGE_PASSWORD", "USER", u.getId());
    }

    @Transactional(readOnly = true)
    public Me me() {
        var p = CurrentUser.require();
        var user = users.findByIdAndDeletedAtIsNull(p.id()).orElseThrow(AuthServiceImpl::invalid);
        return new Me(p.id(), p.getUsername(), p.displayName(), user.getExtension(), p.getAuthorities().stream().map(a -> a.getAuthority()).collect(Collectors.toSet()), p.departmentIds());
    }
}
