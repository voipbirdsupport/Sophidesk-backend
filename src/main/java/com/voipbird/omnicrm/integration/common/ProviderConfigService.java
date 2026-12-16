package com.voipbird.omnicrm.integration.common;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.model.IntegrationConfig;
import com.voipbird.omnicrm.repository.IntegrationConfigRepository;
import com.voipbird.omnicrm.util.CredentialCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class ProviderConfigService {
    private final IntegrationConfigRepository repository;
    private final CredentialCipher cipher;

    private static boolean usable(IntegrationConfig c) {
        return c.isActive() && (c.getProvider() == IntegrationProvider.ALI_SONS || c.getDepartment() != null && c.getDepartment().isActive());
    }

    private static BadCredentialsException invalid() {
        return new BadCredentialsException("Invalid or inactive integration");
    }

    @Transactional(readOnly = true)
    public Config require(UUID id, IntegrationProvider... allowed) {
        var c = repository.findById(id).orElseThrow(ProviderConfigService::invalid);
        if (!usable(c) || !Arrays.asList(allowed).contains(c.getProvider())) throw invalid();
        return snapshot(c);
    }

    /**
     * For Super Admin connection tests only. Allows testing a saved disabled mailbox.
     */
    @Transactional(readOnly = true)
    public Config emailForTest(UUID id) {
        var c = repository.findById(id).orElseThrow(ProviderConfigService::invalid);
        if (c.getProvider() != IntegrationProvider.EMAIL_SMTP_IMAP) throw invalid();
        return snapshot(c);
    }

    @Transactional(readOnly = true)
    public List<UUID> activeIds(IntegrationProvider provider) {
        return repository.findByProviderAndActiveTrue(provider).stream().filter(ProviderConfigService::usable).map(IntegrationConfig::getId).toList();
    }

    @Transactional(readOnly = true)
    public Optional<Config> globalAliSons() {
        var configs = repository.findByProviderAndActiveTrue(IntegrationProvider.ALI_SONS);
        if (configs.size() > 1) throw new IllegalStateException("Multiple active Ali & Sons configurations");
        return configs.stream().findFirst().map(this::snapshot);
    }

    private Config snapshot(IntegrationConfig c) {
        Map<String, String> secrets = new HashMap<>();
        c.getCredentials().forEach((k, v) -> secrets.put(k, cipher.decrypt(v, c.getId() + ":" + k)));
        return new Config(c.getId(), c.getProvider(), c.getDepartment() == null ? null : c.getDepartment().getId(), Map.copyOf(c.getSettings()), Map.copyOf(secrets));
    }

    public record Config(UUID id, IntegrationProvider provider, UUID departmentId,
                         Map<String, String> settings, Map<String, String> secrets) {
        private static String required(Map<String, String> map, String key) {
            String value = map.get(key);
            if (value == null || value.isBlank())
                throw new IllegalStateException("Required provider configuration missing: " + key);
            return value;
        }

        public String setting(String key) {
            return required(settings, key);
        }

        public String secret(String key) {
            return required(secrets, key);
        }

        @Override
        public String toString() {
            return "ProviderConfig[redacted]";
        }
    }
}
