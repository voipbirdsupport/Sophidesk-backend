package com.voipbird.omnicrm.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpBaseUrlPolicyTest {
    @Test
    void allowsExplicitHttpOnlyForPbxPortal() {
        assertTrue(HttpBaseUrlPolicy.isValid("http://192.168.0.95:5173", true));
        assertTrue(HttpBaseUrlPolicy.isValid("http://localhost:3001", true));
        assertTrue(HttpBaseUrlPolicy.isValid("https://crm.example.com", false));
        assertFalse(HttpBaseUrlPolicy.isValid("http://192.168.0.95:8085", false));
    }

    @Test
    void rejectsMalformedOrUnsafeBaseUrls() {
        for (String url : new String[]{"", "file:///tmp/a", "http://user:pass@localhost", "http://localhost?key=x", "http://localhost#x", "http://localhost:65536", "//localhost"}) {
            assertFalse(HttpBaseUrlPolicy.isValid(url, true), url);
        }
    }
}
