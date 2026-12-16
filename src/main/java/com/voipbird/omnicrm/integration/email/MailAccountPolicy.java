package com.voipbird.omnicrm.integration.email;

import java.net.URI;
import java.util.*;

/**
 * Mail provider/authentication combinations. OAuth tokens are sent only to the selected provider's fixed hosts.
 */
public final class MailAccountPolicy {
    public static final String CUSTOM = "CUSTOM", GMAIL = "GMAIL", MICROSOFT = "MICROSOFT_365", OUTLOOK = "OUTLOOK_COM";
    public static final String PASSWORD = "PASSWORD", APP_PASSWORD = "APP_PASSWORD", CLIENT = "OAUTH2_CLIENT_CREDENTIALS", REFRESH = "OAUTH2_REFRESH_TOKEN", GRAPH = "GRAPH_OAUTH2";
    private MailAccountPolicy() {
    }

    public static String provider(Map<String, String> s) {
        return s.getOrDefault("mailProvider", CUSTOM);
    }

    public static String mode(Map<String, String> s) {
        return s.getOrDefault("mailAuthMode", PASSWORD);
    }

    public static boolean oauth(Map<String, String> s) {
        return Set.of(CLIENT, REFRESH, GRAPH).contains(mode(s));
    }

    public static Set<String> allowedModes(String provider) {
        return switch (provider) {
            case CUSTOM -> Set.of(PASSWORD);
            case GMAIL -> Set.of(APP_PASSWORD, REFRESH);
            case MICROSOFT -> Set.of(CLIENT, REFRESH, GRAPH);
            case OUTLOOK -> Set.of(REFRESH, GRAPH);
            default -> throw new IllegalArgumentException("Unknown email provider");
        };
    }

    public static Set<String> allowedSecrets(Map<String, String> s) {
        return switch (mode(s)) {
            case PASSWORD, APP_PASSWORD -> Set.of("password", "smtpPassword", "imapPassword");
            case CLIENT -> Set.of("clientSecret");
            case REFRESH, GRAPH -> Set.of("clientSecret", "refreshToken");
            default -> throw new IllegalArgumentException("Unknown email authentication method");
        };
    }

    public static boolean graph(Map<String, String> s) {
        return GRAPH.equals(mode(s));
    }

    public static boolean authIdentityChanged(Map<String, String> a, Map<String, String> b) {
        if (!provider(a).equals(provider(b)) || !mode(a).equals(mode(b))) return true;
        for (String k : List.of("mailbox", "username", "smtpHost", "smtpPort", "smtpTlsMode", "imapHost", "imapPort", "imapTlsMode", "tenantId", "clientId"))
            if (!Objects.equals(a.get(k), b.get(k))) return true;
        return false;
    }

    public static void validateSelection(Map<String, String> s) {
        String provider = provider(s), mode = mode(s);
        if (!allowedModes(provider).contains(mode))
            throw new IllegalArgumentException("Authentication method is not supported by this email provider");
    }

    public static void validateReady(Map<String, String> s, Set<String> secrets) {
        validateSelection(s);
        String provider = provider(s), mode = mode(s);
        if (graph(s)) {
            GraphMailPolicy.validateClient(s, secrets);
            if (!secrets.contains("refreshToken"))
                throw new IllegalArgumentException("Connect with Microsoft before enabling this mailbox");
            return;
        }
        if (!CUSTOM.equals(provider)) {
            String smtp = switch (provider) {
                case GMAIL -> "smtp.gmail.com";
                case MICROSOFT -> "smtp.office365.com";
                case OUTLOOK -> "smtp-mail.outlook.com";
                default -> throw new IllegalArgumentException("Unknown provider");
            };
            String imap = GMAIL.equals(provider) ? "imap.gmail.com" : "outlook.office365.com";
            if (!smtp.equalsIgnoreCase(s.get("smtpHost")) || !imap.equalsIgnoreCase(s.get("imapHost")))
                throw new IllegalArgumentException("Use the official SMTP and IMAP hosts for the selected provider");
        } else if (s.containsKey("mailProvider")) {
            // The explicit custom option must not masquerade as a major provider's legacy login.
            for (String key : List.of("smtpHost", "imapHost")) {
                String host = s.getOrDefault(key, "").toLowerCase(Locale.ROOT);
                if (Set.of("smtp.gmail.com", "imap.gmail.com", "smtp.office365.com", "outlook.office365.com", "smtp-mail.outlook.com", "imap-mail.outlook.com").contains(host))
                    throw new IllegalArgumentException("Select Gmail, Microsoft 365 or Outlook instead of Custom for this host");
            }
        }
        if (oauth(s)) {
            if (!s.getOrDefault("username", "").equalsIgnoreCase(s.getOrDefault("mailbox", "")))
                throw new IllegalArgumentException("OAuth username must match the mailbox address");
            String client = required(s, "clientId");
            if (GMAIL.equals(provider)) {
                if (!client.matches("[A-Za-z0-9._-]{1,240}"))
                    throw new IllegalArgumentException("Invalid Google OAuth client ID");
            } else {
                if (!guid(client)) throw new IllegalArgumentException("Microsoft client ID must be a UUID");
                String tenant = required(s, "tenantId");
                if (!guid(tenant) && !(REFRESH.equals(mode) && Set.of("common", "organizations", "consumers").contains(tenant)))
                    throw new IllegalArgumentException("Invalid Microsoft tenant ID");
                if (OUTLOOK.equals(provider) && !Set.of("common", "consumers").contains(tenant))
                    throw new IllegalArgumentException("Outlook.com requires consumers or common tenant");
            }
            if (!secrets.contains("clientSecret"))
                throw new IllegalArgumentException("Missing encrypted OAuth client secret");
            if (REFRESH.equals(mode) && !secrets.contains("refreshToken"))
                throw new IllegalArgumentException("Missing encrypted OAuth refresh token");
        } else for (String prefix : List.of("smtp", "imap"))
            if (!secrets.contains("password") && !secrets.contains(prefix + "Password"))
                throw new IllegalArgumentException("Missing encrypted " + prefix + " password");
    }

    public static URI tokenEndpoint(Map<String, String> s) {
        if (!oauth(s)) throw new IllegalArgumentException("OAuth is not selected");
        validateSelection(s);
        if (GMAIL.equals(provider(s))) return URI.create("https://oauth2.googleapis.com/token");
        String tenant = required(s, "tenantId");
        if (!guid(tenant) && !((REFRESH.equals(mode(s)) || graph(s)) && Set.of("common", "organizations", "consumers").contains(tenant)))
            throw new IllegalArgumentException("Invalid Microsoft tenant ID");
        return URI.create("https://login.microsoftonline.com/" + tenant + "/oauth2/v2.0/token");
    }

    public static Map<String, String> tokenForm(Map<String, String> s, Map<String, String> secrets) {
        var form = new LinkedHashMap<String, String>();
        form.put("client_id", required(s, "clientId"));
        form.put("client_secret", required(secrets, "clientSecret"));
        if (CLIENT.equals(mode(s))) {
            form.put("grant_type", "client_credentials");
            form.put("scope", "https://outlook.office365.com/.default");
        } else if (REFRESH.equals(mode(s)) || graph(s)) {
            form.put("grant_type", "refresh_token");
            form.put("refresh_token", required(secrets, "refreshToken"));
            if (graph(s)) form.put("scope", GraphMailPolicy.SCOPE);
        } else throw new IllegalArgumentException("OAuth is not selected");
        return form;
    }

    private static boolean guid(String s) {
        return s.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    private static String required(Map<String, String> m, String k) {
        String v = m.get(k);
        if (v == null || v.isBlank()) throw new IllegalArgumentException("Missing email configuration: " + k);
        return v;
    }
}
