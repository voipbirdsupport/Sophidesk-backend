package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.email.MailAccountPolicy;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class IntegrationSettingsPolicy {
    private IntegrationSettingsPolicy() {
    }

    public static Set<String> publicKeys(IntegrationProvider p) {
        return switch (p) {
            case THREE_CX -> Set.of("pbxName", "pbxFqdn", "crmUiBaseUrl");
            case ALI_SONS ->
                    Set.of("baseUrl", "lookupPath", "authType", "httpMethod", "phoneField", "phoneFormat", "typePointer", "idPointer", "namePointer", "ownerExtensionPointer", "typeMapping", "apiKeyHeader", "emailBaseUrl", "emailLookupPath", "emailHttpMethod", "emailField", "emailPhonePointer", "emailResultMode", "emailTypePointer", "emailIdPointer", "emailNamePointer", "emailOwnerExtensionPointer", "emailNoMatchPointer", "emailNoMatchValue", "emailAuthType", "emailApiKeyHeader");
            case WHATSAPP_CLOUD -> Set.of("phoneNumberId", "businessAccountId", "appId", "apiVersion");
            case EMAIL_SMTP_IMAP ->
                    Set.of("smtpHost", "smtpPort", "imapHost", "imapPort", "mailbox", "username", "smtpTlsMode", "imapTlsMode", "folder", "initialImport", "mailProvider", "mailAuthMode", "tenantId", "clientId");
            case FACEBOOK_MESSENGER -> Set.of("pageId", "appId", "apiVersion");
            case INSTAGRAM -> Set.of("accountId", "appId", "apiVersion", "loginMode", "pageId");
            case GENERIC_SOCIAL -> Set.of("accountId", "baseUrl", "platform");
        };
    }

    public static Set<String> secretKeys(IntegrationProvider p) {
        return switch (p) {
            case THREE_CX -> Set.of();
            case ALI_SONS ->
                    Set.of("apiKey", "clientId", "clientSecret", "username", "password", "accessToken", "emailAccessToken", "emailApiKey", "emailUsername", "emailPassword");
            case WHATSAPP_CLOUD, FACEBOOK_MESSENGER, INSTAGRAM -> Set.of("accessToken", "appSecret", "verifyToken");
            case EMAIL_SMTP_IMAP ->
                    Set.of("password", "smtpPassword", "imapPassword", "clientSecret", "refreshToken", "accessToken");
            case GENERIC_SOCIAL ->
                    Set.of("apiKey", "accessToken", "appSecret", "verifyToken", "clientSecret", "refreshToken");
        };
    }

    public static void validate(IntegrationProvider p, Map<String, String> settings, Map<String, String> credentials, Set<String> remove) {
        if (!publicKeys(p).containsAll(settings.keySet()) || !secretKeys(p).containsAll(credentials.keySet()) || !secretKeys(p).containsAll(remove))
            throw ApiException.bad("Unknown setting or credential field for this provider");
        if (credentials.keySet().stream().anyMatch(remove::contains))
            throw ApiException.bad("Cannot update and remove the same credential");
        if (p == IntegrationProvider.EMAIL_SMTP_IMAP) {
            try {
                MailAccountPolicy.validateSelection(settings);
                if (MailAccountPolicy.graph(settings) && credentials.containsKey("refreshToken"))
                    throw new IllegalArgumentException("Use Connect with Microsoft to authorize this account");
                if (!MailAccountPolicy.allowedSecrets(settings).containsAll(credentials.keySet()))
                    throw new IllegalArgumentException("Credential does not match selected mail authentication method");
            } catch (IllegalArgumentException ex) {
                throw ApiException.bad(ex.getMessage());
            }
        }
        for (var e : settings.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            if (k.equals("baseUrl") || k.equals("crmUiBaseUrl") || k.equals("emailBaseUrl")) {
                boolean allowHttp = p == IntegrationProvider.THREE_CX && k.equals("crmUiBaseUrl");
                if (!HttpBaseUrlPolicy.isValid(v, allowHttp)) throw ApiException.bad(
                        (allowHttp ? "CRM portal URL must use HTTP or HTTPS" : "Base URL must use HTTPS") + " without credentials, query or fragment");
            }
            if ((k.equals("lookupPath") || k.equals("emailLookupPath")) && (!v.startsWith("/") || v.startsWith("//") || v.contains("?") || v.contains("#")))
                throw ApiException.bad("Lookup path must be a relative absolute path without query or fragment");
            if (k.equals("emailResultMode") && !Set.of("PHONE", "CLASSIFICATION").contains(v))
                throw ApiException.bad("Invalid email result mode");
            if (k.endsWith("Pointer") && !v.startsWith("/"))
                throw ApiException.bad("Response fields must use JSON pointers");
            if (k.endsWith("Port")) {
                try {
                    int n = Integer.parseInt(v);
                    if (n < 1 || n > 65535) throw new NumberFormatException();
                } catch (NumberFormatException ex) {
                    throw ApiException.bad("Invalid port");
                }
            }
            if (k.endsWith("TlsMode") && !Set.of("TLS", "STARTTLS").contains(v))
                throw ApiException.bad("TLS or STARTTLS is required");
        }
    }

    /**
     * Validate the complete merged configuration before activation; credentials remain write-only.
     */
    public static void validateReady(IntegrationProvider p, Map<String, String> settings, Set<String> credentials) {
        switch (p) {
            case WHATSAPP_CLOUD, FACEBOOK_MESSENGER, INSTAGRAM -> {
                String account = accountKey(p);
                for (String key : List.of(account, "appId"))
                    if (!required(settings, key).matches("[0-9]{1,30}"))
                        throw ApiException.bad("Invalid Meta account or app identifier: " + key);
                if (!required(settings, "apiVersion").matches("v[0-9]{1,3}\\.[0-9]{1,2}"))
                    throw ApiException.bad("Specify an approved Meta Graph API version (vN.N)");
                for (String key : List.of("accessToken", "appSecret", "verifyToken"))
                    if (!credentials.contains(key)) throw ApiException.bad("Missing encrypted credential: " + key);
                if (p == IntegrationProvider.WHATSAPP_CLOUD && !required(settings, "businessAccountId").matches("[0-9]{1,30}"))
                    throw ApiException.bad("Invalid WhatsApp business account ID");
                if (p == IntegrationProvider.INSTAGRAM && !Set.of("INSTAGRAM_LOGIN", "FACEBOOK_LOGIN").contains(required(settings, "loginMode")))
                    throw ApiException.bad("Select INSTAGRAM_LOGIN or FACEBOOK_LOGIN");
            }
            case EMAIL_SMTP_IMAP -> {
                String mailbox = required(settings, "mailbox");
                try {
                    var a = new jakarta.mail.internet.InternetAddress(mailbox, true);
                    a.validate();
                    if (a.isGroup() || !mailbox.equals(a.getAddress()) || !mailbox.contains("@") || mailbox.length() > 250)
                        throw new jakarta.mail.internet.AddressException("Invalid single mailbox");
                } catch (jakarta.mail.internet.AddressException e) {
                    throw ApiException.bad("Invalid mailbox address");
                }
                required(settings, "username");
                if (!Set.of("ALL", "NEW_ONLY").contains(required(settings, "initialImport")))
                    throw ApiException.bad("Select ALL or NEW_ONLY mailbox import");
                if (!MailAccountPolicy.graph(settings)) for (String prefix : List.of("imap", "smtp")) {
                    required(settings, prefix + "Host");
                    String port = required(settings, prefix + "Port"), tls = required(settings, prefix + "TlsMode");
                    boolean valid = prefix.equals("imap") ? (port.equals("993") && tls.equals("TLS") || port.equals("143") && tls.equals("STARTTLS")) : (port.equals("465") && tls.equals("TLS") || port.equals("587") && tls.equals("STARTTLS"));
                    if (!valid) throw ApiException.bad("Invalid port/TLS combination for " + prefix);
                }
                try {
                    MailAccountPolicy.validateReady(settings, credentials);
                } catch (IllegalArgumentException ex) {
                    throw ApiException.bad(ex.getMessage());
                }
            }
            default -> { /* Existing 3CX/A&S and generic-relay configurations are unchanged. */ }
        }
    }

    public static String accountKey(IntegrationProvider p) {
        return switch (p) {
            case WHATSAPP_CLOUD -> "phoneNumberId";
            case FACEBOOK_MESSENGER -> "pageId";
            case INSTAGRAM -> "accountId";
            case EMAIL_SMTP_IMAP -> "mailbox";
            default -> null;
        };
    }

    private static String required(Map<String, String> settings, String key) {
        String v = settings.get(key);
        if (v == null || v.isBlank()) throw ApiException.bad("Missing provider setting: " + key);
        return v;
    }
}
