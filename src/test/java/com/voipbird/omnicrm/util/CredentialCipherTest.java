package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.config.CryptoProperties;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class CredentialCipherTest {
    @Test
    void bindsCiphertextToItsContextAndUsesRandomNonce() {
        var c = new CredentialCipher(new CryptoProperties(Base64.getEncoder().encodeToString(new byte[32]), "test"));
        String encrypted = c.encrypt("secret", "config-a:token");
        assertEquals("secret", c.decrypt(encrypted, "config-a:token"));
        assertNotEquals(encrypted, c.encrypt("secret", "config-a:token"));
        assertThrows(IllegalStateException.class, () -> c.decrypt(encrypted, "config-b:token"));
    }
}
