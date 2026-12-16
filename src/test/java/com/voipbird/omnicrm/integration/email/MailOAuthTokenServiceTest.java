package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.config.CryptoProperties;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.model.IntegrationConfig;
import com.voipbird.omnicrm.repository.IntegrationConfigRepository;
import com.voipbird.omnicrm.util.CredentialCipher;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class MailOAuthTokenServiceTest {
    @Test
    void encryptedRefreshRotationAndCache() throws Exception {
        var repo = mock(IntegrationConfigRepository.class);
        var http = mock(ProviderHttpClient.class);
        var cipher = new CredentialCipher(new CryptoProperties(Base64.getEncoder().encodeToString(new byte[32]), "test"));
        var entity = spy(new IntegrationConfig());
        UUID id = UUID.randomUUID();
        when(entity.getId()).thenReturn(id);
        entity.setProvider(IntegrationProvider.EMAIL_SMTP_IMAP);
        entity.getSettings().putAll(MailAccountPolicyTest.account("GMAIL", "OAUTH2_REFRESH_TOKEN"));
        entity.getCredentials().put("clientSecret", cipher.encrypt("secret", id + ":clientSecret"));
        entity.getCredentials().put("refreshToken", cipher.encrypt("old-refresh", id + ":refreshToken"));
        when(repo.findLockedById(id)).thenReturn(Optional.of(entity));
        when(http.postForm(any(), anyMap())).thenReturn(JsonMapper.builder().build().readTree("{\"access_token\":\"token\",\"token_type\":\"Bearer\",\"expires_in\":3600,\"refresh_token\":\"rotated\"}"));
        var service = new MailOAuthTokenService(repo, cipher, http, Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC));
        var config = new Config(id, IntegrationProvider.EMAIL_SMTP_IMAP, UUID.randomUUID(), Map.copyOf(entity.getSettings()), Map.of("clientSecret", "secret", "refreshToken", "old-refresh"));
        assertEquals("token", service.token(config));
        assertEquals("rotated", cipher.decrypt(entity.getCredentials().get("refreshToken"), id + ":refreshToken"));
        assertEquals("token", service.token(config));
        verify(http, times(1)).postForm(any(), anyMap());
    }
}
