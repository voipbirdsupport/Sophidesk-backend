package com.voipbird.omnicrm.integration.alisons;

import com.voipbird.omnicrm.enums.CustomerType;
import com.voipbird.omnicrm.enums.IntegrationProvider;
import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AliSonsClassificationTest {
    private final JsonMapper json = JsonMapper.builder().build();

    private Config config() {
        return new Config(UUID.randomUUID(), IntegrationProvider.ALI_SONS, null, Map.of("typePointer", "/type", "idPointer", "/id", "namePointer", "/name", "ownerExtensionPointer", "/owner"), Map.of());
    }

    @Test
    void clientAliasAndOwnerExtension() {
        var result = HttpAliSonsClient.parse(json.readTree("{\"type\":\"CLIENT\",\"id\":\"C1\",\"name\":\"Test\",\"owner\":\"0100\"}"), config(), json);
        assertEquals(CustomerType.CUSTOMER, result.type());
        assertEquals("0100", result.ownerExtension());
    }

    @Test
    void explicitNotRegistered() {
        assertEquals(CustomerType.NOT_REGISTERED, HttpAliSonsClient.parse(json.readTree("{\"type\":\"NOT_REGISTERED\"}"), config(), json).type());
    }

    @Test
    void invalidClassificationIsNotUnregistered() {
        assertThrows(IllegalStateException.class, () -> HttpAliSonsClient.parse(json.readTree("{\"type\":\"unknown\"}"), config(), json));
    }
}
