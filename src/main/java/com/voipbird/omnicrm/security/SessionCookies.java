package com.voipbird.omnicrm.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;

public final class SessionCookies {
    private SessionCookies() {}
    public static final String ACCESS = "__Host-sophidesk";
    public static final String REFRESH = "__Secure-sophidesk-refresh";
    public static final String SESSION_HEADER = "X-Sophidesk-Session";

    public static String read(HttpServletRequest request, String name) {
        if (request.getCookies() != null)
            for (var cookie : request.getCookies())
                if (name.equals(cookie.getName())) return cookie.getValue();
        return null;
    }

    public static String build(String name, String value) {
        return ResponseCookie.from(name, value).secure(true).httpOnly(true).sameSite("Strict")
                .path(ACCESS.equals(name) ? "/" : "/api/v1/auth/refresh")
                .maxAge(value.isEmpty() ? 0 : -1).build().toString();
    }
}
