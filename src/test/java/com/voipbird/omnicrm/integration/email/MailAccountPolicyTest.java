package com.voipbird.omnicrm.integration.email;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MailAccountPolicyTest {
    static final String TENANT = "11111111-1111-4111-8111-111111111111", CLIENT = "22222222-2222-4222-8222-222222222222";

    static Map<String, String> account(String provider, String mode) {
        var s = new HashMap<String, String>();
        s.put("mailProvider", provider);
        s.put("mailAuthMode", mode);
        s.put("mailbox", "support@example.com");
        s.put("username", "support@example.com");
        s.put("smtpHost", switch (provider) {
            case "GMAIL" -> "smtp.gmail.com";
            case "MICROSOFT_365" -> "smtp.office365.com";
            case "OUTLOOK_COM" -> "smtp-mail.outlook.com";
            default -> "smtp.example.com";
        });
        s.put("imapHost", provider.equals("GMAIL") ? "imap.gmail.com" : provider.equals("CUSTOM") ? "imap.example.com" : "outlook.office365.com");
        s.put("smtpPort", "587");
        s.put("smtpTlsMode", "STARTTLS");
        s.put("imapPort", "993");
        s.put("imapTlsMode", "TLS");
        s.put("initialImport", "NEW_ONLY");
        s.put("clientId", provider.equals("GMAIL") ? "sample.apps.googleusercontent.com" : CLIENT);
        s.put("tenantId", provider.equals("OUTLOOK_COM") ? "consumers" : TENANT);
        return s;
    }

    @Test
    void validProviders() {
        MailAccountPolicy.validateReady(account("GMAIL", "APP_PASSWORD"), Set.of("password"));
        MailAccountPolicy.validateReady(account("GMAIL", "OAUTH2_REFRESH_TOKEN"), Set.of("clientSecret", "refreshToken"));
        MailAccountPolicy.validateReady(account("MICROSOFT_365", "OAUTH2_CLIENT_CREDENTIALS"), Set.of("clientSecret"));
        MailAccountPolicy.validateReady(account("MICROSOFT_365", "OAUTH2_REFRESH_TOKEN"), Set.of("clientSecret", "refreshToken"));
        MailAccountPolicy.validateReady(account("OUTLOOK_COM", "OAUTH2_REFRESH_TOKEN"), Set.of("clientSecret", "refreshToken"));
        MailAccountPolicy.validateReady(account("CUSTOM", "PASSWORD"), Set.of("imapPassword", "smtpPassword"));
    }

    @Test
    void rejectsWrongModesAndMissingCredentials() {
        assertThrows(IllegalArgumentException.class, () -> MailAccountPolicy.validateReady(account("MICROSOFT_365", "PASSWORD"), Set.of("password")));
        assertThrows(IllegalArgumentException.class, () -> MailAccountPolicy.validateReady(account("GMAIL", "OAUTH2_CLIENT_CREDENTIALS"), Set.of("clientSecret")));
        assertThrows(IllegalArgumentException.class, () -> MailAccountPolicy.validateReady(account("GMAIL", "OAUTH2_REFRESH_TOKEN"), Set.of("clientSecret")));
    }

    @Test
    void oauthEndpointAndForm() {
        var s = account("MICROSOFT_365", "OAUTH2_CLIENT_CREDENTIALS");
        assertEquals("https://login.microsoftonline.com/" + TENANT + "/oauth2/v2.0/token", MailAccountPolicy.tokenEndpoint(s).toString());
        assertEquals(Map.of("client_id", CLIENT, "client_secret", "secret", "grant_type", "client_credentials", "scope", "https://outlook.office365.com/.default"), MailAccountPolicy.tokenForm(s, Map.of("clientSecret", "secret")));
        var g = account("GMAIL", "OAUTH2_REFRESH_TOKEN");
        assertEquals("https://oauth2.googleapis.com/token", MailAccountPolicy.tokenEndpoint(g).toString());
        assertEquals("refresh_token", MailAccountPolicy.tokenForm(g, Map.of("clientSecret", "secret", "refreshToken", "refresh")).get("grant_type"));
    }

    @Test
    void credentialBoundaryAndLegacy() {
        var s = account("MICROSOFT_365", "OAUTH2_CLIENT_CREDENTIALS");
        s.put("smtpHost", "attacker.example.com");
        assertThrows(IllegalArgumentException.class, () -> MailAccountPolicy.validateReady(s, Set.of("clientSecret")));
        s.put("tenantId", "../common");
        assertThrows(IllegalArgumentException.class, () -> MailAccountPolicy.tokenEndpoint(s));
        var legacy = account("CUSTOM", "PASSWORD");
        legacy.remove("mailProvider");
        legacy.remove("mailAuthMode");
        MailAccountPolicy.validateReady(legacy, Set.of("password"));
        var edit = new HashMap<>(legacy);
        edit.put("folder", "Other");
        assertFalse(MailAccountPolicy.authIdentityChanged(legacy, edit));
        edit.put("smtpHost", "different.example.com");
        assertTrue(MailAccountPolicy.authIdentityChanged(legacy, edit));
    }
}
