package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.repository.IntegrationConfigRepository;
import com.voipbird.omnicrm.util.CredentialCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

/**
 * Fixed provider token endpoints, bounded in-memory access-token cache, encrypted refresh-token rotation.
 */
@Service
@RequiredArgsConstructor
public class MailOAuthTokenService {
    private final IntegrationConfigRepository repository;
    private final CredentialCipher cipher;
    private final ProviderHttpClient http;
    private final Clock clock;
    private final Map<UUID, Cached> cache = Collections.synchronizedMap(new LinkedHashMap<UUID, Cached>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Cached> e) {
            return size() > 256;
        }
    });

    // The row lock also serializes SMTP and IMAP refresh for this mailbox, including multiple app instances.
    @Transactional(timeout = 25)
    public String token(Config requested) {
        var c = repository.findLockedById(requested.id()).orElseThrow(() -> new IllegalStateException("Mail account missing"));
        if (c.getProvider() != IntegrationProvider.EMAIL_SMTP_IMAP || !c.getSettings().equals(requested.settings()))
            throw new IllegalStateException("Mail configuration changed; retry");
        var settings = Map.copyOf(c.getSettings());
        var encrypted = Map.copyOf(c.getCredentials());
        MailAccountPolicy.validateReady(settings, encrypted.keySet());
        if (!MailAccountPolicy.oauth(settings)) throw new IllegalStateException("OAuth is not configured");
        var current = cache.get(c.getId());
        var now = clock.instant();
        if (current != null && current.settings().equals(settings) && current.ciphertext().equals(encrypted) && now.isBefore(current.refreshAt()))
            return current.token();
        cache.remove(c.getId());
        var secrets = new HashMap<String, String>();
        for (String key : MailAccountPolicy.allowedSecrets(settings))
            if (encrypted.containsKey(key)) secrets.put(key, cipher.decrypt(encrypted.get(key), c.getId() + ":" + key));
        var response = http.postForm(MailAccountPolicy.tokenEndpoint(settings), MailAccountPolicy.tokenForm(settings, secrets));
        String token = response.path("access_token").asText("");
        long expires = response.path("expires_in").asLong(0);
        if (token.isBlank() || token.length() > 65536 || expires <= 0 || !"Bearer".equalsIgnoreCase(response.path("token_type").asText("")))
            throw new IllegalStateException("Invalid OAuth token response");
        String scope = response.path("scope").asText("");
        if (MailAccountPolicy.graph(settings) && !scope.isBlank() && !GraphMailPolicy.hasScopes(scope))
            throw new ProviderHttpClient.ProviderFailure("GRAPH_MAIL_PERMISSIONS_MISSING");
        if (MailAccountPolicy.REFRESH.equals(MailAccountPolicy.mode(settings)) || MailAccountPolicy.graph(settings)) {
            String refresh = response.path("refresh_token").asText("");
            if (!refresh.isBlank() && !refresh.equals(secrets.get("refreshToken"))) {
                if (refresh.length() > 8192)
                    throw new IllegalStateException("Provider refresh token exceeds supported size");
                c.getCredentials().put("refreshToken", cipher.encrypt(refresh, c.getId() + ":refreshToken"));
                c.touch();
                repository.flush();
            }
        }
        long ttl = Math.min(expires, 3600);
        long margin = Math.min(60, Math.max(1, ttl / 10));
        cache.put(c.getId(), new Cached(settings, Map.copyOf(c.getCredentials()), token, now.plusSeconds(Math.max(0, ttl - margin))));
        return token;
    }

    private record Cached(Map<String, String> settings, Map<String, String> ciphertext, String token,
                          Instant refreshAt) {
        @Override
        public String toString() {
            return "MailOAuthCache[redacted]";
        }
    }
}
