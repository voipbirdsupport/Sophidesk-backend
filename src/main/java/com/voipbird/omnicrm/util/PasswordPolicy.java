package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.exception.ApiException;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {
    private PasswordPolicy() {
    }

    public static void validate(String password) {
        if (password == null || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72 || password.isBlank())
            throw ApiException.bad("Password must be at least 12 characters and at most 72 UTF-8 bytes");
    }

    public static boolean validForVerification(String p) {
        return p != null && p.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
