package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhoneNormalizerTest {
    @Test
    void uaeAndExplicitInternational() {
        assertEquals("+971501234567", PhoneNormalizer.normalize("050 123 4567"));
        assertEquals("+919876543210", PhoneNormalizer.normalize("00919876543210"));
        assertNull(PhoneNormalizer.normalize(null));
        assertThrows(ApiException.class, () -> PhoneNormalizer.normalize("9876543210"));
    }
}
