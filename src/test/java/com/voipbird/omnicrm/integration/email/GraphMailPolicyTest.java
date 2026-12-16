package com.voipbird.omnicrm.integration.email;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GraphMailPolicyTest {
    private Map<String, String> settings() {
        var s = MailAccountPolicyTest.account("MICROSOFT_365", MailAccountPolicy.GRAPH);
        for (String k : List.of("smtpHost", "smtpPort", "smtpTlsMode", "imapHost", "imapPort", "imapTlsMode"))
            s.remove(k);
        return s;
    }

    @Test
    void graphRequiresConsentAndNotTransportSettings() {
        var s = settings();
        assertThrows(IllegalArgumentException.class, () -> MailAccountPolicy.validateReady(s, Set.of("clientSecret")));
        MailAccountPolicy.validateReady(s, Set.of("clientSecret", "refreshToken"));
    }

    @Test
    void correctCodeFlow() {
        var url = URI.create(GraphMailPolicy.authorize(settings(), "http://localhost:8085" + GraphMailPolicy.CALLBACK, "state", "verifier"));
        assertEquals("login.microsoftonline.com", url.getHost());
        assertTrue(url.getQuery().contains("code_challenge_method=S256"));
        assertTrue(url.getQuery().contains("response_mode=form_post"));
        assertFalse(url.getQuery().contains("client_secret"));
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", GraphMailPolicy.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
    }

    @Test
    void restrictRedirectAndDeltaDestinations() {
        assertThrows(IllegalArgumentException.class, () -> GraphMailPolicy.redirect("http://192.168.0.95:8085" + GraphMailPolicy.CALLBACK));
        assertDoesNotThrow(() -> GraphMailPolicy.redirect("http://localhost:8085" + GraphMailPolicy.CALLBACK));
        assertThrows(IllegalArgumentException.class, () -> GraphMailPolicy.deltaUri("https://graph.microsoft.com.evil.test/v1.0/me/messages/delta"));
        assertThrows(IllegalArgumentException.class, () -> GraphMailPolicy.deltaUri("https://graph.microsoft.com/v1.0/me/sendMail"));
        assertDoesNotThrow(() -> GraphMailPolicy.deltaUri(GraphMailPolicy.INITIAL));
    }

    @Test
    void requireMailboxAndMailScopes() {
        assertTrue(GraphMailPolicy.mailboxMatches("SUPPORT@example.com", "support@example.com", "other@example.com"));
        assertFalse(GraphMailPolicy.mailboxMatches("other@example.com", "support@example.com", "other@example.com"));
        assertTrue(GraphMailPolicy.hasScopes("Mail.Read Mail.Send User.Read"));
        assertFalse(GraphMailPolicy.hasScopes("Mail.Read User.Read"));
    }

    @Test
    void refreshUsesGraphResource() {
        var form = MailAccountPolicy.tokenForm(settings(), Map.of("clientSecret", "secret", "refreshToken", "rt"));
        assertEquals("refresh_token", form.get("grant_type"));
        assertEquals(GraphMailPolicy.SCOPE, form.get("scope"));
    }
}
