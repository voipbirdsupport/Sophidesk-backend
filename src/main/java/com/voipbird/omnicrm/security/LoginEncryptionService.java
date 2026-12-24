package com.voipbird.omnicrm.security;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSADecrypter;
import com.voipbird.omnicrm.dto.AuthDtos.Login;
import com.voipbird.omnicrm.dto.EncryptedLoginRequest;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.util.Hashing;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;

import java.security.*;
import java.time.Clock;
import java.util.*;

@Service
public class LoginEncryptionService {
    public record Challenge(String publicKey, String nonce) {}
    private final Clock clock;
    private final Validator validator;
    private final KeyPair keys;
    // Challenges and the ephemeral key share the lifetime of this API instance.
    private final Map<String,Long> pending = new LinkedHashMap<>();

    public LoginEncryptionService(Clock clock, Validator validator) throws GeneralSecurityException {
        this.clock = clock;
        this.validator = validator;
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        keys = generator.generateKeyPair();
    }

    public synchronized Challenge challenge() {
        long now = clock.millis();
        pending.values().removeIf(expiry -> expiry <= now);
        if (pending.size() >= 4096) throw new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                "LOGIN_BUSY", "Please retry sign-in shortly");
        String nonce = Hashing.randomToken();
        pending.put(nonce, now + 90000);
        return new Challenge(Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()), nonce);
    }

    private synchronized boolean consume(String nonce) {
        Long expiry = pending.remove(nonce);
        return expiry != null && expiry > clock.millis();
    }

    public Login decrypt(EncryptedLoginRequest request) {
        try {
            var jwe = JWEObject.parse(request.encryptedPayload());
            var h = jwe.getHeader();
            if (!JWEAlgorithm.RSA_OAEP_256.equals(h.getAlgorithm())
                    || !EncryptionMethod.A256GCM.equals(h.getEncryptionMethod())
                    || !h.getIncludedParams().equals(Set.of("alg","enc","kid"))
                    || h.getKeyID() == null) throw invalid();
            jwe.decrypt(new RSADecrypter(keys.getPrivate()));
            if (!consume(h.getKeyID())) throw invalid();
            var data = jwe.getPayload().toJSONObject();
            if (data == null || !(data.get("username") instanceof String user)
                    || !(data.get("password") instanceof String password)) throw invalid();
            var login = new Login(user, password);
            if (!validator.validate(login).isEmpty()) throw invalid();
            return login;
        } catch (java.text.ParseException | JOSEException | IllegalArgumentException ex) {
            throw invalid();
        }
    }

    private static ApiException invalid() {
        return ApiException.bad("Invalid or expired login request. Please sign in again.");
    }
}
