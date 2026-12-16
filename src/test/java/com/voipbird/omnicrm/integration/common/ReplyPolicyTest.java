package com.voipbird.omnicrm.integration.common;

import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.ReplyRoute;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReplyPolicyTest {
    private final Instant now = Instant.parse("2026-12-14T12:00:00Z");
    private final UUID integration = UUID.randomUUID(), department = UUID.randomUUID(), ticket = UUID.randomUUID(), event = UUID.randomUUID();

    @Test
    void standardWindow() {
        assertTrue(ReplyPolicy.windowOpen(IntegrationProvider.WHATSAPP_CLOUD, now.minusSeconds(86399), now));
        assertFalse(ReplyPolicy.windowOpen(IntegrationProvider.WHATSAPP_CLOUD, now.minusSeconds(86400), now));
        assertFalse(ReplyPolicy.windowOpen(IntegrationProvider.INSTAGRAM, now.plusSeconds(1), now));
        assertTrue(ReplyPolicy.windowOpen(IntegrationProvider.EMAIL_SMTP_IMAP, now.minus(Duration.ofDays(20)), now));
    }

    @Test
    void sameBusinessAccountAndChannelRequired() {
        var c = new ProviderConfigService.Config(integration, IntegrationProvider.WHATSAPP_CLOUD, department, Map.of("phoneNumberId", "12345"), Map.of());
        var good = new ReplyRoute(event, ticket, department, integration, IntegrationProvider.WHATSAPP_CLOUD, Channel.WHATSAPP, "12345", "971501234567", "Enquiry", null, now.minusSeconds(60));
        assertDoesNotThrow(() -> ReplyPolicy.validate(good, c, "Hello", now));
        var wrong = new ReplyRoute(event, ticket, department, integration, IntegrationProvider.WHATSAPP_CLOUD, Channel.WHATSAPP, "98765", "971501234567", "Enquiry", null, now.minusSeconds(60));
        assertThrows(ApiException.class, () -> ReplyPolicy.validate(wrong, c, "Hello", now));
        assertThrows(ApiException.class, () -> ReplyPolicy.validate(good, c, "x".repeat(4097), now));
        assertThrows(ApiException.class, () -> ReplyPolicy.validate(good, c, "   ", now));
    }
}
