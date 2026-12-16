package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.repository.AuthSessionRepository;
import com.voipbird.omnicrm.repository.IntegrationConfigRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.security.CustomUserDetailsService;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.util.CredentialCipher;
import com.voipbird.omnicrm.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Single-instance OAuth flow. State and PKCE verifier are short-lived and never logged or returned as credentials.
 */
@Service
@RequiredArgsConstructor
public class GraphOAuthService {
    private final IntegrationConfigRepository configs;
    private final AuthSessionRepository sessions;
    private final CustomUserDetailsService users;
    private final CredentialCipher cipher;
    private final ProviderHttpClient http;
    private final AuditService audit;
    private final Clock clock;
    private final Map<String, Flow> pending = new HashMap<>();
    @Value("${app.email.graph.redirect-uri}")
    private String redirectUri;

    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional(readOnly = true)
    public Setup setup(UUID id) {
        var c = configs.findById(id).orElseThrow(() -> ApiException.notFound("Integration"));
        if (c.getProvider() != IntegrationProvider.EMAIL_SMTP_IMAP || !MailAccountPolicy.graph(c.getSettings()))
            throw ApiException.bad("Select Microsoft Graph OAuth2");
        return new Setup(GraphMailPolicy.redirect(redirectUri), c.getCredentials().containsKey("refreshToken"));
    }

    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Transactional
    public Start start(UUID id) {
        var admin = CurrentUser.require();
        var c = configs.findById(id).orElseThrow(() -> ApiException.notFound("Integration"));
        if (c.getProvider() != IntegrationProvider.EMAIL_SMTP_IMAP || !MailAccountPolicy.graph(c.getSettings()))
            throw ApiException.bad("Select Microsoft Graph OAuth2");
        if (c.isActive()) throw ApiException.bad("Disable the mailbox before authorizing it");
        if (c.getDepartment() == null || !c.getDepartment().isActive())
            throw ApiException.bad("Select an active department");
        try {
            GraphMailPolicy.validateClient(c.getSettings(), c.getCredentials().keySet());
            GraphMailPolicy.redirect(redirectUri);
        } catch (IllegalArgumentException ex) {
            throw ApiException.bad(ex.getMessage());
        }
        String state = Hashing.randomToken(), verifier = Hashing.randomToken();
        Instant now = clock.instant();
        synchronized (pending) {
            pending.values().removeIf(f -> !now.isBefore(f.expires()) || f.integration().equals(id));
            if (pending.size() >= 256) throw ApiException.conflict("Too many pending Microsoft authorizations");
            pending.put(Hashing.sha256(state), new Flow(id, admin.id(), admin.sessionId(), admin.tokenVersion(), c.getVersion(), verifier, now.plusSeconds(600)));
        }
        audit.record("START_GRAPH_AUTH", "INTEGRATION", id);
        return new Start(GraphMailPolicy.authorize(c.getSettings(), redirectUri, state, verifier));
    }

    /**
     * Public callback only accepts a one-use state from an authenticated administrator with an active session.
     */
    @Transactional(timeout = 40)
    public void finish(String state, String code, String error) {
        if (state == null || !state.matches("[A-Za-z0-9_-]{43}"))
            throw ApiException.bad("Invalid or expired authorization; start again");
        Flow f;
        synchronized (pending) {
            f = pending.remove(Hashing.sha256(state));
        }
        if (f == null || !clock.instant().isBefore(f.expires()))
            throw ApiException.bad("Invalid or expired authorization; start again");
        if (error != null || code == null || code.isBlank() || code.length() > 16384)
            throw ApiException.bad("Microsoft authorization was not completed");
        var admin = users.loadById(f.admin());
        if (!admin.isEnabled() || !CurrentUser.isSuperAdmin(admin) || admin.tokenVersion() != f.tokenVersion() || sessions.countValid(f.session(), f.admin(), f.tokenVersion(), clock.instant()) != 1)
            throw ApiException.forbidden();
        var c = configs.findLockedById(f.integration()).orElseThrow(() -> ApiException.notFound("Integration"));
        if (c.isActive() || c.getProvider() != IntegrationProvider.EMAIL_SMTP_IMAP || !MailAccountPolicy.graph(c.getSettings()) || c.getVersion() != f.configVersion() || c.getDepartment() == null || !c.getDepartment().isActive())
            throw ApiException.conflict("Integration changed; start again");
        GraphMailPolicy.validateClient(c.getSettings(), c.getCredentials().keySet());
        String secret = cipher.decrypt(c.getCredentials().get("clientSecret"), c.getId() + ":clientSecret");
        var token = http.postForm(MailAccountPolicy.tokenEndpoint(c.getSettings()), GraphMailPolicy.codeForm(c.getSettings(), secret, redirectUri, code, f.verifier()));
        String access = token.path("access_token").asText(""), refresh = token.path("refresh_token").asText("");
        if (access.isBlank() || access.length() > 65536 || refresh.isBlank() || refresh.length() > 8192 || !"Bearer".equalsIgnoreCase(token.path("token_type").asText("")) || !GraphMailPolicy.hasScopes(token.path("scope").asText("")))
            throw ApiException.bad("Microsoft did not grant the required delegated mail permissions and offline access");
        var me = http.request("GET", URI.create(GraphMailPolicy.ROOT + "/me?$select=id,mail,userPrincipalName"), Map.of("Authorization", "Bearer " + access), null);
        if (!GraphMailPolicy.mailboxMatches(c.getSettings().get("mailbox"), me.path("mail").asText(""), me.path("userPrincipalName").asText("")))
            throw ApiException.bad("Sign in with the configured mailbox account");
        // Recheck the initiating session before committing the new credential.
        if (sessions.countValid(f.session(), f.admin(), f.tokenVersion(), clock.instant()) != 1)
            throw ApiException.forbidden();
        c.getCredentials().put("refreshToken", cipher.encrypt(refresh, c.getId() + ":refreshToken"));
        c.touch();
        configs.flush();
        audit.recordAs(f.admin(), "AUTHORIZE_GRAPH_MAIL", "INTEGRATION", c.getId());
    }

    private record Flow(UUID integration, UUID admin, UUID session, long tokenVersion, long configVersion,
                        String verifier, Instant expires) {
        @Override
        public String toString() {
            return "GraphOAuthFlow[redacted]";
        }
    }

    public record Setup(String redirectUri, boolean authorized) {
    }

    public record Start(String authorizationUrl) {
        @Override
        public String toString() {
            return "GraphOAuthStart[redacted]";
        }
    }
}
