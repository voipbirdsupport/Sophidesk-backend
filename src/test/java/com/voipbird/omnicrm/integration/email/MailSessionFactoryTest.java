package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderEndpointPolicy;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class MailSessionFactoryTest {
    @Test
    void usesXoauth2ForBothTransports() {
        var oauth = mock(MailOAuthTokenService.class);
        var factory = new MailSessionFactory(new ProviderEndpointPolicy("", "smtp.office365.com,outlook.office365.com"), oauth);
        var c = new Config(UUID.randomUUID(), IntegrationProvider.EMAIL_SMTP_IMAP, UUID.randomUUID(), MailAccountPolicyTest.account("MICROSOFT_365", "OAUTH2_CLIENT_CREDENTIALS"), Map.of("clientSecret", "secret"));
        when(oauth.token(c)).thenReturn("access-token");
        var smtp = factory.connection(c, true);
        var imap = factory.connection(c, false);
        assertEquals("XOAUTH2", smtp.session().getProperty("mail.smtp.auth.mechanisms"));
        assertEquals("XOAUTH2", imap.session().getProperty("mail.imaps.auth.mechanisms"));
        assertEquals("true", smtp.session().getProperty("mail.smtp.starttls.required"));
        assertEquals("true", imap.session().getProperty("mail.imaps.ssl.checkserveridentity"));
        assertEquals("access-token", smtp.password());
        assertEquals("access-token", imap.password());
    }

    @Test
    void passwordNeverCallsOAuth() {
        var oauth = mock(MailOAuthTokenService.class);
        var factory = new MailSessionFactory(new ProviderEndpointPolicy("", "smtp.example.com,imap.example.com"), oauth);
        var c = new Config(UUID.randomUUID(), IntegrationProvider.EMAIL_SMTP_IMAP, UUID.randomUUID(), MailAccountPolicyTest.account("CUSTOM", "PASSWORD"), Map.of("password", "common", "imapPassword", "specific"));
        assertEquals("common", factory.connection(c, true).password());
        assertEquals("specific", factory.connection(c, false).password());
        verifyNoInteractions(oauth);
    }
}
