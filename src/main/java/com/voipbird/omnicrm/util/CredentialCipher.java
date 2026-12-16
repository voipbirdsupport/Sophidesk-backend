package com.voipbird.omnicrm.util;

import com.voipbird.omnicrm.config.CryptoProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

@Component
public class CredentialCipher {
    private final SecretKey key;
    private final String keyId;
    private final SecureRandom random = new SecureRandom();

    public CredentialCipher(CryptoProperties p) {
        byte[] bytes = Base64.getDecoder().decode(p.key());
        if (bytes.length != 32) throw new IllegalStateException("Integration encryption key must decode to 32 bytes");
        key = new SecretKeySpec(bytes, "AES");
        keyId = p.keyId();
        Arrays.fill(bytes, (byte) 0);
    }

    public String encrypt(String plaintext, String context) {
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce));
            c.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return keyId + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(nonce) + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Credential encryption failed", e);
        }
    }

    public String decrypt(String value, String context) {
        try {
            String[] parts = value.split("\\.", -1);
            if (parts.length != 3 || !keyId.equals(parts[0]))
                throw new IllegalStateException("Unknown encryption key version");
            byte[] nonce = Base64.getUrlDecoder().decode(parts[1]);
            if (nonce.length != 12) throw new IllegalStateException("Invalid credential nonce");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, nonce));
            c.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return new String(c.doFinal(Base64.getUrlDecoder().decode(parts[2])), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Credential decryption failed", e);
        }
    }
}
