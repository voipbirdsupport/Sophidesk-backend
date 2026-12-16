package com.voipbird.omnicrm.integration.threecx;

import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.WebhookAuthenticator;
import com.voipbird.omnicrm.util.Hashing;
import com.voipbird.omnicrm.util.HttpBaseUrlPolicy;
import com.voipbird.omnicrm.util.PhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Read-only CRM screen-pop lookup. ReportCall owns all call ingestion.
 */
@Service
@RequiredArgsConstructor
public class ThreeCxContactService {
    private final WebhookAuthenticator auth;
    private final ProviderConfigService configs;

    public Map<String, Object> lookup(UUID id, String key, String raw) {
        var route = auth.verify(id, key);
        if (route.provider() != IntegrationProvider.THREE_CX) {
            throw new BadCredentialsException("Invalid integration");
        }
        var config = configs.require(id, IntegrationProvider.THREE_CX);
        String phone;
        try {
            phone = PhoneNormalizer.normalize(raw);
        } catch (RuntimeException e) {
            return Map.of("found", false);
        }
        if (phone == null) {
            return Map.of("found", false);
        }

        String base = config.settings().get("crmUiBaseUrl");
        if (!HttpBaseUrlPolicy.isValid(base, true)) {
            return Map.of("found", false);
        }

        // No authenticated agent context exists in this PBX lookup. Return only a
        // phone-based placeholder, not the private customer name/ID from a ticket.
        // All customer identification and ticket routing happen after ReportCall.
        String name = "Unverified " + phone;
        String contactId = Hashing.sha256("omnicrm-phone:" + phone);
        String contactUrl = base.replaceAll("/+$", "") + "/contacts?phone="
                + URLEncoder.encode(phone, StandardCharsets.UTF_8);

        return Map.of(
                "found", true,
                "knownCustomer", false,
                "contactId", contactId,
                "name", name,
                "phone", phone,
                "contactUrl", contactUrl
        );
    }
}
