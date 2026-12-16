package com.voipbird.omnicrm.integration.alisons;

import com.voipbird.omnicrm.enums.CustomerType;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderEndpointPolicy;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Configurable adapter. No assumed Ali & Sons URL, authentication or response schema.
 */
@Service
@RequiredArgsConstructor
public class HttpAliSonsClient implements AliSonsClient {
    private final ProviderConfigService configs;
    private final ProviderEndpointPolicy endpoints;
    private final ProviderHttpClient http;
    private final JsonMapper json = JsonMapper.builder().build();

    static ClassificationResult parse(JsonNode data, Config c, JsonMapper mapper) {
        return parseFields(data, c, mapper, "");
    }

    private static ClassificationResult parseFields(JsonNode data, Config c, JsonMapper mapper, String prefix) {
        String typeKey = prefix.isEmpty() ? "typePointer" : "emailTypePointer";
        String raw = value(data, c.setting(typeKey), true);
        String mapping = c.settings().get("typeMapping");
        if (mapping != null) {
            var mapped = mapper.readTree(mapping).get(raw);
            if (mapped == null || !mapped.isTextual()) throw invalid();
            raw = mapped.asText();
        }
        CustomerType type;
        try {
            String normalized = raw.strip().toUpperCase(Locale.ROOT).replaceAll("[ -]+", "_");
            if (normalized.equals("CLIENT")) normalized = "CUSTOMER";
            if (normalized.equals("NOTREGISTERED")) normalized = "NOT_REGISTERED";
            type = CustomerType.valueOf(normalized);
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
        if (type == CustomerType.PENDING) throw invalid();
        String id = value(data, c.settings().get(prefix.isEmpty() ? "idPointer" : "emailIdPointer"), false), name = value(data, c.settings().get(prefix.isEmpty() ? "namePointer" : "emailNamePointer"), false);
        String extension = value(data, c.settings().get(prefix.isEmpty() ? "ownerExtensionPointer" : "emailOwnerExtensionPointer"), false);
        if (extension != null && !extension.matches("[0-9]{3,8}")) throw invalid();
        if (id != null && id.length() > 150 || name != null && name.length() > 250) throw invalid();
        return new ClassificationResult(type, id, name, extension);
    }

    private static String value(JsonNode data, String pointer, boolean required) {
        if (pointer == null || pointer.isBlank()) {
            if (required) throw invalid();
            return null;
        }
        if (!pointer.startsWith("/")) throw invalid();
        var n = data.at(pointer);
        if (n.isMissingNode() || n.isNull()) {
            if (required) throw invalid();
            return null;
        }
        if (!n.isTextual() && !n.isNumber()) throw invalid();
        String v = n.asText().strip();
        if (v.isEmpty()) {
            if (required) throw invalid();
            return null;
        }
        return v;
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("Unrecognized or incomplete Ali & Sons configuration/response");
    }

    @Override
    public boolean available() {
        return configs.globalAliSons().isPresent();
    }

    @Override
    public ClassificationResult lookup(String e164Phone) {
        var c = configs.globalAliSons().orElseThrow(() -> new IllegalStateException("Ali & Sons integration disabled"));
        if (e164Phone == null || !e164Phone.matches("\\+[1-9][0-9]{6,14}"))
            throw new IllegalArgumentException("Invalid lookup number");
        String phone = switch (c.setting("phoneFormat")) {
            case "E164" -> e164Phone;
            case "DIGITS" -> e164Phone.substring(1);
            default -> throw invalid();
        };
        String field = c.setting("phoneField");
        if (!field.matches("[A-Za-z][A-Za-z0-9_]{0,63}")) throw invalid();
        return parse(request(c, c.setting("baseUrl"), c.setting("lookupPath"), c.setting("httpMethod"), field, phone, false), c, json);
    }

    @Override
    public boolean emailLookupAvailable() {
        return configs.globalAliSons().filter(c -> c.settings().containsKey("emailLookupPath")).isPresent();
    }

    @Override
    public Optional<String> lookupPhoneByEmail(String email) {
        return Optional.ofNullable(lookupEmail(email).phone());
    }

    @Override
    public EmailResult lookupEmail(String email) {
        var c = configs.globalAliSons().orElseThrow(() -> new IllegalStateException("Ali & Sons integration disabled"));
        if (email == null || email.length() > 254 || !email.contains("@")) throw invalid();
        var data = request(c, c.settings().getOrDefault("emailBaseUrl", c.setting("baseUrl")), c.setting("emailLookupPath"), c.setting("emailHttpMethod"), c.setting("emailField"), email, true);
        String noMatchPointer = c.settings().get("emailNoMatchPointer"), noMatchValue = c.settings().get("emailNoMatchValue");
        if (noMatchPointer != null && noMatchValue != null) {
            var marker = data.at(noMatchPointer);
            if (!marker.isMissingNode() && !marker.isNull() && marker.isValueNode() && noMatchValue.equals(marker.asText()))
                return new EmailResult(null, new ClassificationResult(CustomerType.NOT_REGISTERED, null, null));
        }
        // Missing, malformed or multiple numbers are not a confirmed no-match.
        String mode = c.settings().getOrDefault("emailResultMode", "PHONE");
        if ("CLASSIFICATION".equals(mode)) {
            String number = value(data, c.settings().get("emailPhonePointer"), false);
            String phone = number == null ? null : com.voipbird.omnicrm.util.PhoneNormalizer.normalize(number);
            return new EmailResult(phone, parseFields(data, c, json, "email"));
        }
        if (!"PHONE".equals(mode)) throw invalid();
        String number = value(data, c.setting("emailPhonePointer"), true);
        return new EmailResult(com.voipbird.omnicrm.util.PhoneNormalizer.normalize(number), null);
    }

    private JsonNode request(Config c, String base, String path, String method, String field, String input, boolean email) {
        if (!field.matches("[A-Za-z][A-Za-z0-9_]{0,63}")) throw invalid();
        URI uri = endpoints.aliUri(base, path);
        Map<String, String> headers = new HashMap<>();
        boolean separate = email && c.settings().containsKey("emailAuthType");
        String auth = separate ? c.setting("emailAuthType") : c.setting("authType");
        switch (auth) {
            case "NONE" -> {
            }
            case "BEARER" ->
                    headers.put("Authorization", "Bearer " + c.secret(separate ? "emailAccessToken" : "accessToken"));
            case "API_KEY" -> {
                String name = c.setting(separate ? "emailApiKeyHeader" : "apiKeyHeader");
                if (!name.matches("(?i)x-[a-z0-9-]{1,60}")) throw invalid();
                headers.put(name, c.secret(separate ? "emailApiKey" : "apiKey"));
            }
            case "BASIC" ->
                    headers.put("Authorization", "Basic " + Base64.getEncoder().encodeToString((c.secret(separate ? "emailUsername" : "username") + ":" + c.secret(separate ? "emailPassword" : "password")).getBytes(StandardCharsets.UTF_8)));
            default -> throw invalid();
        }
        Object body = null;
        if ("POST".equals(method)) body = Map.of(field, input);
        else if ("GET".equals(method))
            uri = URI.create(uri + "?" + field + "=" + URLEncoder.encode(input, StandardCharsets.UTF_8));
        else throw invalid();
        return http.request(method, uri, headers, body);
    }
}
