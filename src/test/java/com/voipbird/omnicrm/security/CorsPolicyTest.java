package com.voipbird.omnicrm.security;

import com.voipbird.omnicrm.config.SecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CorsPolicyTest {
    @Test
    void wildcardIsAllowedOnlyWithoutCookieCredentials() {
        var p = new SecurityProperties("unused", "test", 15, 14, List.of("*"));
        var cors = new SecurityConfig().corsConfigurationSource(p);
        var request = new MockHttpServletRequest("OPTIONS", "/api/v1/auth/login");
        request.setServletPath("/api/v1/auth/login");
        var config = cors.getCorsConfiguration(request);
        assertNotNull(config);
        assertEquals("*", config.checkOrigin("http://192.168.0.95:5173"));
        assertEquals(Boolean.FALSE, config.getAllowCredentials());
        assertNotNull(config.checkHeaders(List.of("Authorization", "Content-Type")));
    }

    @Test
    void graphFormPostCallbackDoesNotDependOnFrontendCorsOrigins() {
        var p = new SecurityProperties("unused", "test", 15, 14, List.of("https://crm.example.com"));
        var request = new MockHttpServletRequest("POST", "/api/v1/integrations/microsoft-graph/callback");
        request.setServletPath("/api/v1/integrations/microsoft-graph/callback");
        request.addHeader("Origin", "https://login.microsoftonline.com");
        assertNull(new SecurityConfig().corsConfigurationSource(p).getCorsConfiguration(request));
    }
}
