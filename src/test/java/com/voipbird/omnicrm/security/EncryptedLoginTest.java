package com.voipbird.omnicrm.security;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSAEncrypter;
import com.voipbird.omnicrm.controller.AuthController;
import com.voipbird.omnicrm.dto.AuthDtos.*;
import com.voipbird.omnicrm.dto.EncryptedLoginRequest;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.service.AuthService;
import com.voipbird.omnicrm.service.impl.AuthRateLimiter;
import jakarta.servlet.http.Cookie;
import jakarta.validation.Validation;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.BadCredentialsException;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EncryptedLoginTest {
    static Clock clock = mock(Clock.class);
    static LoginEncryptionService encryption;
    @BeforeAll static void init() throws Exception {
        encryption = new LoginEncryptionService(clock,Validation.buildDefaultValidatorFactory().getValidator());
    }

    private EncryptedLoginRequest encrypt(String name) throws Exception {
        var c = encryption.challenge();
        var spec = new X509EncodedKeySpec(Base64.getDecoder().decode(c.publicKey()));
        var key = (RSAPublicKey)KeyFactory.getInstance("RSA").generatePublic(spec);
        var header = new JWEHeader.Builder(JWEAlgorithm.RSA_OAEP_256,EncryptionMethod.A256GCM).keyID(c.nonce()).build();
        var jwe = new JWEObject(header,new Payload(Map.of("username",name,"password","example password")));
        jwe.encrypt(new RSAEncrypter(key));
        return new EncryptedLoginRequest(jwe.serialize());
    }

    @Test void onlyFreshValidCredentialsAreAccepted() throws Exception {
        var request = encrypt("test");
        assertEquals(new Login("test","example password"),encryption.decrypt(request));
        assertThrows(ApiException.class,()->encryption.decrypt(request));
        assertThrows(ApiException.class,()->encryption.decrypt(encrypt(" ")));
        assertThrows(ApiException.class,()->encryption.decrypt(new EncryptedLoginRequest("plaintext")));
        var expired = encrypt("test");
        when(clock.millis()).thenReturn(1000000L);
        assertThrows(ApiException.class,()->encryption.decrypt(expired));
    }

    @Test void browserCookieRequiresMatchingSessionHeader() throws Exception {
        var jwt = mock(com.voipbird.omnicrm.security.jwt.JwtService.class);
        var users = mock(CustomUserDetailsService.class);
        var sessions = mock(com.voipbird.omnicrm.repository.AuthSessionRepository.class);
        var filter = new com.voipbird.omnicrm.security.jwt.JwtAuthenticationFilter(jwt,users,sessions,
                Clock.systemUTC(),new SecurityConfig().authenticationEntryPoint());
        var id = UUID.randomUUID();
        var uid = UUID.randomUUID();
        when(jwt.parse("test")).thenReturn(new com.voipbird.omnicrm.security.jwt.JwtService.AccessClaims(uid,id,1));
        when(users.loadById(uid)).thenReturn(new CustomUserDetails(uid,null,"test","Tester",null,true,1,Set.of(),Set.of()));
        when(sessions.countValid(eq(id),eq(uid),eq(1L),any())).thenReturn(1L);
        for (String header : List.of("",UUID.randomUUID().toString(),id.toString())) {
            var req = new MockHttpServletRequest("POST","/api/v1/tickets");
            req.setServletPath(req.getRequestURI());
            req.setCookies(new Cookie(SessionCookies.ACCESS,"test"));
            if (!header.isEmpty()) req.addHeader(SessionCookies.SESSION_HEADER,header);
            var response = new org.springframework.mock.web.MockHttpServletResponse();
            var chain = new org.springframework.mock.web.MockFilterChain();
            try {
                filter.doFilter(req,response,chain);
                assertEquals(header.equals(id.toString()),chain.getRequest()!=null);
                assertEquals(header.equals(id.toString())?200:401,response.getStatus());
            } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
        }
    }

    @Test void cookieLifecycle() throws Exception {
        var service = mock(AuthService.class);
        var controller = new AuthController(service,mock(AuthRateLimiter.class),encryption);
        var id = UUID.randomUUID();
        var raw = "r".repeat(43);
        var tokens = new Tokens(id,"test-access",900,raw);
        when(service.login(new Login("test","example password"))).thenReturn(tokens);
        var req = new MockHttpServletRequest();
        var result = controller.login(encrypt("test"),req);
        assertEquals(new AuthController.SessionInfo(id,900),result.getBody());
        var cookies = result.getHeaders().get("Set-Cookie");
        assertEquals(2,cookies.size());
        for(String c:cookies) assertTrue(c.contains("HttpOnly") && c.contains("Secure") && c.contains("SameSite=Strict"));
        req.setCookies(new Cookie(SessionCookies.REFRESH,raw));
        assertThrows(BadCredentialsException.class,()->controller.refresh(req));
        req.addHeader(SessionCookies.SESSION_HEADER,id.toString());
        when(service.refresh(new Refresh(raw),id)).thenReturn(tokens);
        assertEquals(result.getBody(),controller.refresh(req).getBody());
        var cleared = controller.logout().getHeaders().get("Set-Cookie");
        assertEquals(2,cleared.size());
        assertTrue(cleared.stream().allMatch(c->c.contains("Max-Age=0")));
        verify(service).logout();
    }
}
