package com.voipbird.omnicrm.integration.email;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Fixed public-cloud Graph endpoints; no token is sent to a configurable API host.
 */
public final class GraphMailPolicy {
    public static final String CALLBACK = "/api/v1/integrations/microsoft-graph/callback";
    public static final String ROOT = "https://graph.microsoft.com/v1.0";
    public static final String SCOPE = "https://graph.microsoft.com/User.Read https://graph.microsoft.com/Mail.Read https://graph.microsoft.com/Mail.Send offline_access";
    public static final String INITIAL = ROOT + "/me/mailFolders/inbox/messages/delta?$select=id,receivedDateTime,isDraft&$top=25";

    private GraphMailPolicy() {
    }

    public static void validateClient(Map<String, String> s, Set<String> secrets) {
        if (!MailAccountPolicy.graph(s)) throw new IllegalArgumentException("Select Microsoft Graph OAuth2");
        MailAccountPolicy.validateSelection(s);
        String tenant = s.getOrDefault("tenantId", ""), client = s.getOrDefault("clientId", ""), mailbox = s.getOrDefault("mailbox", "");
        if (!guid(client)) throw new IllegalArgumentException("Microsoft client ID must be a UUID");
        if (!guid(tenant) && !Set.of("common", "organizations", "consumers").contains(tenant))
            throw new IllegalArgumentException("Invalid Microsoft tenant ID");
        if (MailAccountPolicy.OUTLOOK.equals(MailAccountPolicy.provider(s)) && !Set.of("common", "consumers").contains(tenant))
            throw new IllegalArgumentException("Outlook.com requires consumers or common tenant");
        if (mailbox.length() > 250 || !mailbox.matches("[^\\s<>@]+@[^\\s<>@]+") || !mailbox.equalsIgnoreCase(s.getOrDefault("username", "")))
            throw new IllegalArgumentException("OAuth username must match the mailbox address");
        if (!Set.of("ALL", "NEW_ONLY").contains(s.getOrDefault("initialImport", "")))
            throw new IllegalArgumentException("Choose initial import mode");
        if (!secrets.contains("clientSecret"))
            throw new IllegalArgumentException("Save the encrypted client secret first");
    }

    private static boolean guid(String s) {
        return s.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    public static String redirect(String raw) {
        URI u = URI.create(raw);
        String host = u.getHost();
        if (host == null || u.getUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null || !CALLBACK.equals(u.getRawPath()) ||
                !("https".equalsIgnoreCase(u.getScheme()) || "http".equalsIgnoreCase(u.getScheme()) && "localhost".equalsIgnoreCase(host)))
            throw new IllegalArgumentException("Graph redirect must use HTTPS or http://localhost and the documented callback path");
        return u.toASCIIString();
    }

    public static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String authorize(Map<String, String> s, String redirect, String state, String verifier) {
        var q = new LinkedHashMap<String, String>();
        q.put("client_id", s.get("clientId"));
        q.put("response_type", "code");
        q.put("redirect_uri", redirect(redirect));
        q.put("response_mode", "form_post");
        q.put("scope", SCOPE);
        q.put("state", state);
        q.put("code_challenge", challenge(verifier));
        q.put("code_challenge_method", "S256");
        q.put("login_hint", s.get("mailbox"));
        q.put("prompt", "select_account");
        String query = q.entrySet().stream().map(e -> encode(e.getKey()) + "=" + encode(e.getValue())).collect(java.util.stream.Collectors.joining("&"));
        return MailAccountPolicy.tokenEndpoint(s).toString().replaceFirst("/token$", "/authorize") + "?" + query;
    }

    public static Map<String, String> codeForm(Map<String, String> s, String secret, String redirect, String code, String verifier) {
        return Map.of("client_id", s.get("clientId"), "client_secret", secret, "grant_type", "authorization_code", "code", code, "redirect_uri", redirect(redirect), "code_verifier", verifier, "scope", SCOPE);
    }

    public static boolean hasScopes(String value) {
        Set<String> scopes = new HashSet<>();
        for (String item : value.toLowerCase(Locale.ROOT).split("\\s+"))
            scopes.add(item.replace("https://graph.microsoft.com/", ""));
        return scopes.containsAll(Set.of("user.read", "mail.read", "mail.send"));
    }

    public static URI deltaUri(String raw) {
        if (raw == null || raw.length() > 24000) throw new IllegalArgumentException("Invalid Graph sync cursor");
        URI u = URI.create(raw);
        String path = u.getRawPath();
        if (!"https".equalsIgnoreCase(u.getScheme()) || !"graph.microsoft.com".equalsIgnoreCase(u.getHost()) || u.getPort() != -1 || u.getUserInfo() != null || u.getFragment() != null || path == null || !path.startsWith("/v1.0/") || !path.toLowerCase(Locale.ROOT).matches(".*?/messages/delta(?:\\(\\))?"))
            throw new IllegalArgumentException("Invalid Graph sync cursor");
        return u;
    }

    public static URI messageUri(String id, boolean preview) {
        if (id == null || id.isBlank() || id.length() > 2048 || !id.matches("[A-Za-z0-9_+=/\\-]+"))
            throw new IllegalArgumentException("Invalid Graph message ID");
        return URI.create(ROOT + "/me/messages/" + encode(id) + "?$select=id,from,sender,toRecipients,ccRecipients,subject,receivedDateTime,sentDateTime,conversationId,internetMessageId,hasAttachments,isDraft,internetMessageHeaders," + (preview ? "bodyPreview" : "body,uniqueBody,bodyPreview"));
    }

    public static boolean mailboxMatches(String configured, String mail, String upn) {
        return configured.equalsIgnoreCase(mail == null || mail.isBlank() ? upn : mail);
    }

    public static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
