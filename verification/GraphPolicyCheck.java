import com.voipbird.omnicrm.integration.email.*;

import java.util.*;
import java.net.URI;

public class GraphPolicyCheck {
    static int checks = 0;

    static void check(boolean x) {
        checks++;
        if (!x) throw new AssertionError("Check " + checks);
    }

    static void reject(Runnable f) {
        checks++;
        try {
            f.run();
            throw new AssertionError("Expected rejection " + checks);
        } catch (IllegalArgumentException expected) {
        }
    }

    public static void main(String[] args) {
        var s = new HashMap<String, String>(Map.of("mailProvider", "MICROSOFT_365", "mailAuthMode", "GRAPH_OAUTH2", "tenantId", "11111111-1111-4111-8111-111111111111", "clientId", "22222222-2222-4222-8222-222222222222", "mailbox", "support@example.com", "username", "support@example.com", "initialImport", "NEW_ONLY"));
        var redirect = "http://localhost:8085" + GraphMailPolicy.CALLBACK;
        check(MailAccountPolicy.oauth(s));
        check(MailAccountPolicy.graph(s));
        check(MailAccountPolicy.allowedSecrets(s).equals(Set.of("clientSecret", "refreshToken")));
        GraphMailPolicy.validateClient(s, Set.of("clientSecret"));
        check(true);
        reject(() -> MailAccountPolicy.validateReady(s, Set.of("clientSecret")));
        MailAccountPolicy.validateReady(s, Set.of("clientSecret", "refreshToken"));
        check(true);
        var url = URI.create(GraphMailPolicy.authorize(s, redirect, "teststate", "verifier"));
        check(url.getHost().equals("login.microsoftonline.com"));
        check(url.getPath().endsWith("/authorize"));
        check(url.getRawQuery().contains("response_mode=form_post"));
        check(url.getRawQuery().contains("code_challenge_method=S256"));
        check(url.getRawQuery().contains("state=teststate"));
        check(!url.getRawQuery().contains("client_secret"));
        check(GraphMailPolicy.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        var form = GraphMailPolicy.codeForm(s, "secret+&", redirect, "code", "verifier");
        check(form.get("client_secret").equals("secret+&"));
        check(form.get("grant_type").equals("authorization_code"));
        check(form.get("code_verifier").equals("verifier"));
        check(form.get("redirect_uri").equals(redirect));
        var refresh = MailAccountPolicy.tokenForm(s, Map.of("clientSecret", "secret", "refreshToken", "rt"));
        check(refresh.get("grant_type").equals("refresh_token"));
        check(refresh.get("scope").contains("graph.microsoft.com/Mail.Read"));
        check(!refresh.get("scope").contains("outlook.office365.com"));
        check(GraphMailPolicy.hasScopes("Mail.Send User.Read Mail.Read profile"));
        check(!GraphMailPolicy.hasScopes("Mail.Read User.Read"));
        check(GraphMailPolicy.mailboxMatches("SUPPORT@example.com", "support@example.com", "other@example.com"));
        check(!GraphMailPolicy.mailboxMatches("other@example.com", "support@example.com", "other@example.com"));
        check(GraphMailPolicy.redirect(redirect).equals(redirect));
        check(GraphMailPolicy.redirect("https://crm.example.com" + GraphMailPolicy.CALLBACK).startsWith("https:"));
        reject(() -> GraphMailPolicy.redirect("http://192.168.0.95:8085" + GraphMailPolicy.CALLBACK));
        reject(() -> GraphMailPolicy.redirect(redirect + "?x=1"));
        reject(() -> GraphMailPolicy.redirect("https://user@example.com" + GraphMailPolicy.CALLBACK));
        check(GraphMailPolicy.deltaUri(GraphMailPolicy.INITIAL).getHost().equals("graph.microsoft.com"));
        check(GraphMailPolicy.deltaUri("https://graph.microsoft.com/v1.0/users('test')/mailFolders('inbox')/messages/delta()?$skiptoken=abc").getHost().equals("graph.microsoft.com"));
        reject(() -> GraphMailPolicy.deltaUri("https://graph.microsoft.com.evil.test/v1.0/me/messages/delta"));
        reject(() -> GraphMailPolicy.deltaUri("https://graph.microsoft.com@evil.test/v1.0/me/messages/delta"));
        reject(() -> GraphMailPolicy.deltaUri("https://graph.microsoft.com/v1.0/me/sendMail"));
        reject(() -> GraphMailPolicy.deltaUri("http://graph.microsoft.com/v1.0/me/messages/delta"));
        check(GraphMailPolicy.messageUri("A+B/C=", false).getRawPath().endsWith("A%2BB%2FC%3D"));
        reject(() -> GraphMailPolicy.messageUri("../evil", false));
        var old = new HashMap<>(s);
        old.put("mailAuthMode", "OAUTH2_CLIENT_CREDENTIALS");
        check(MailAccountPolicy.authIdentityChanged(old, s));
        old.put("tenantId", "../common");
        reject(() -> MailAccountPolicy.tokenEndpoint(old));
        var outlook = new HashMap<>(s);
        outlook.put("mailProvider", "OUTLOOK_COM");
        outlook.put("tenantId", "consumers");
        MailAccountPolicy.validateReady(outlook, Set.of("clientSecret", "refreshToken"));
        check(true);
        System.out.println("Graph OAuth and mailbox policies: " + checks + " checks passed");
    }
}
