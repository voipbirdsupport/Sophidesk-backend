package com.voipbird.omnicrm.integration.common;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.repository.IntegrationConfigRepository;
import com.voipbird.omnicrm.util.Hashing;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class WebhookAuthenticator {
    private final IntegrationConfigRepository configs;

    private static BadCredentialsException invalid() {
        return new BadCredentialsException("Invalid integration credentials");
    }

    @Transactional(readOnly = true)
    public Route verify(UUID id, String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{43}")) throw invalid();
        var c = configs.findById(id).orElseThrow(WebhookAuthenticator::invalid);
        if (!c.isActive() || c.getProvider().channel() == null || c.getDepartment() == null || !c.getDepartment().isActive() || !Hashing.constantTimeHashEquals(c.getWebhookKeyHash(), Hashing.sha256(key)))
            throw invalid();
        return new Route(c.getId(), c.getProvider(), c.getDepartment().getId());
    }

    public record Route(UUID id, IntegrationProvider provider, UUID departmentId) {
    }
}
