package com.voipbird.omnicrm.integration.common;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.util.IntegrationSettingsPolicy;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IntegrationActivationTest {
    @Test
    void incompleteMetaCannotActivate() {
        var fields = Map.of("phoneNumberId", "12345", "businessAccountId", "23456", "appId", "34567", "apiVersion", "v27.0");
        assertThrows(ApiException.class, () -> IntegrationSettingsPolicy.validateReady(IntegrationProvider.WHATSAPP_CLOUD, fields, Set.of("accessToken")));
        assertDoesNotThrow(() -> IntegrationSettingsPolicy.validateReady(IntegrationProvider.WHATSAPP_CLOUD, fields, Set.of("accessToken", "verifyToken", "appSecret")));
    }

    @Test
    void emailRequiresEncryptedTransport() {
        var fields = new HashMap<>(Map.of("mailbox", "support@example.com", "username", "support@example.com", "smtpHost", "smtp.example.com", "imapHost", "imap.example.com", "smtpPort", "587", "imapPort", "993", "smtpTlsMode", "STARTTLS", "imapTlsMode", "TLS", "initialImport", "NEW_ONLY"));
        assertDoesNotThrow(() -> IntegrationSettingsPolicy.validateReady(IntegrationProvider.EMAIL_SMTP_IMAP, fields, Set.of("password")));
        fields.put("smtpPort", "25");
        assertThrows(ApiException.class, () -> IntegrationSettingsPolicy.validateReady(IntegrationProvider.EMAIL_SMTP_IMAP, fields, Set.of("password")));
    }
}
