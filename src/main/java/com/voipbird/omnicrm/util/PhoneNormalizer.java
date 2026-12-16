package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.exception.ApiException;

public final class PhoneNormalizer {
    private PhoneNormalizer() {
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String p = raw.strip().replaceAll("[ ()-]", "");
        if (p.startsWith("00")) p = "+" + p.substring(2);
        else if (p.matches("05[0-9]{8}|0[234679][0-9]{7}")) p = "+971" + p.substring(1);
        else if (p.matches("971[0-9]{8,9}|91[6-9][0-9]{9}")) p = "+" + p;
        if (!p.matches("\\+[1-9][0-9]{6,14}"))
            throw ApiException.bad("Use a UAE local number or an international number with country code");
        return p;
    }
}
