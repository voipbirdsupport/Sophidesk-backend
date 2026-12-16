package com.voipbird.omnicrm.integration.common;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.ReplyRoute;

import java.time.Duration;
import java.time.Instant;

public final class ReplyPolicy {
    private ReplyPolicy() {
    }

    // Conservative standard window; special ads, approved templates and message tags are not implemented here.
    public static boolean windowOpen(IntegrationProvider provider, Instant receivedAt, Instant now) {
        return provider == IntegrationProvider.EMAIL_SMTP_IMAP || !receivedAt.isAfter(now) && receivedAt.isAfter(now.minus(Duration.ofHours(24)));
    }

    public static void validate(ReplyRoute route, ProviderConfigService.Config config, String body, Instant now) {
        if (!route.integrationId().equals(config.id()) || route.provider() != config.provider() || !route.departmentId().equals(config.departmentId()) || route.channel() != config.provider().channel())
            throw ApiException.conflict("Integration routing changed");
        String account = switch (config.provider()) {
            case WHATSAPP_CLOUD -> config.setting("phoneNumberId");
            case FACEBOOK_MESSENGER -> config.setting("pageId");
            case INSTAGRAM -> config.setting("accountId");
            case EMAIL_SMTP_IMAP -> config.setting("mailbox");
            default -> throw ApiException.bad("Outbound replies are not supported for this provider");
        };
        if (!account.equals(route.sender()))
            throw ApiException.conflict("Business account changed; reply from the original account only");
        if (!windowOpen(config.provider(), route.receivedAt(), now))
            throw ApiException.conflict("Standard reply window expired; template or policy-specific messaging is not enabled");
        int max = switch (config.provider()) {
            case WHATSAPP_CLOUD -> 4096;
            case EMAIL_SMTP_IMAP -> 16000;
            default -> 1000;
        };
        if (body.isBlank() || body.length() > max)
            throw ApiException.bad("Message exceeds this channel's text limit or is empty");
        if (config.provider() != IntegrationProvider.EMAIL_SMTP_IMAP && !route.recipient().matches("[0-9]{1,30}"))
            throw ApiException.bad("Invalid provider recipient");
        if (config.provider() == IntegrationProvider.WHATSAPP_CLOUD && !route.recipient().matches("[1-9][0-9]{6,14}"))
            throw ApiException.bad("Invalid WhatsApp phone number");
        if (config.provider() == IntegrationProvider.EMAIL_SMTP_IMAP && (!route.recipient().contains("@") || route.recipient().contains("\r") || route.recipient().contains("\n")))
            throw ApiException.bad("Invalid email recipient");
    }
}
