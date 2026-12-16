package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class GraphMailClient {
    private final MailOAuthTokenService oauth;
    private final ProviderHttpClient http;

    public String token(Config c) {
        if (!MailAccountPolicy.graph(c.settings())) throw new IllegalArgumentException("Graph not selected");
        return oauth.token(c);
    }

    public JsonNode get(String token, URI url, String prefer) {
        if (!"https".equalsIgnoreCase(url.getScheme()) || !"graph.microsoft.com".equalsIgnoreCase(url.getHost()) || url.getPort() != -1 || url.getUserInfo() != null || url.getFragment() != null || !url.getRawPath().startsWith("/v1.0/"))
            throw new IllegalArgumentException("Invalid Graph destination");
        return http.request("GET", url, Map.of("Authorization", "Bearer " + token, "Prefer", prefer), null);
    }

    public void verifyMailbox(Config c, String token) {
        var me = get(token, URI.create(GraphMailPolicy.ROOT + "/me?$select=mail,userPrincipalName"), "IdType=\"ImmutableId\"");
        if (!GraphMailPolicy.mailboxMatches(c.setting("mailbox"), me.path("mail").asText(""), me.path("userPrincipalName").asText("")))
            throw new ProviderHttpClient.ProviderFailure("GRAPH_MAILBOX_MISMATCH");
    }

    public void test(Config c) {
        String token = token(c);
        verifyMailbox(c, token);
        get(token, URI.create(GraphMailPolicy.ROOT + "/me/mailFolders/inbox/messages?$top=1&$select=id"), "IdType=\"ImmutableId\"");
    }

    public void send(String token, String base64) {
        http.graphSendMail(token, base64);
    }
}
