package com.voipbird.omnicrm.util;

import java.net.URI;

/**
 * HTTP is explicitly permitted only for a configured PBX CRM portal on a trusted LAN.
 */
public final class HttpBaseUrlPolicy {
    private HttpBaseUrlPolicy() {
    }

    public static boolean isValid(String base, boolean allowHttp) {
        if (base == null || base.isBlank()) return false;
        try {
            URI u = URI.create(base);
            boolean scheme = "https".equalsIgnoreCase(u.getScheme())
                    || (allowHttp && "http".equalsIgnoreCase(u.getScheme()));
            return scheme && u.getHost() != null && u.getUserInfo() == null
                    && u.getRawQuery() == null && u.getRawFragment() == null
                    && (u.getPort() == -1 || (u.getPort() > 0 && u.getPort() <= 65535));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
