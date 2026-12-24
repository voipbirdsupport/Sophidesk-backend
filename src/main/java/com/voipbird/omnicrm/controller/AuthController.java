package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.AuthDtos.*;
import com.voipbird.omnicrm.dto.EncryptedLoginRequest;
import com.voipbird.omnicrm.security.*;
import com.voipbird.omnicrm.service.AuthService;
import com.voipbird.omnicrm.service.impl.AuthRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import static com.voipbird.omnicrm.security.SessionCookies.*;

@RestController @RequestMapping("/api/v1/auth") @RequiredArgsConstructor
public class AuthController {
    private final AuthService service;
    private final AuthRateLimiter limits;
    private final LoginEncryptionService encryption;

    public record SessionInfo(UUID sessionId, long expiresIn) {}

    @GetMapping("/login-key")
    public ResponseEntity<LoginEncryptionService.Challenge> key() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(encryption.challenge());
    }

    // This custom header is deliberately absent from the cross-origin allowlist.
    @PostMapping(value="/login", headers="X-Sophidesk-Login=1", consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SessionInfo> login(@Valid @RequestBody EncryptedLoginRequest request, HttpServletRequest req) {
        limits.loginIp(req.getRemoteAddr());
        Login login = encryption.decrypt(request);
        limits.loginUser(login.username());
        return session(service.login(login));
    }

    @PostMapping("/refresh")
    public ResponseEntity<SessionInfo> refresh(HttpServletRequest req) {
        limits.refresh(req.getRemoteAddr());
        String raw = read(req, REFRESH);
        String id = req.getHeader(SESSION_HEADER);
        if (raw == null || !raw.matches("[A-Za-z0-9_-]{43}") || id == null)
            throw new BadCredentialsException("Invalid session");
        UUID sessionId;
        try { sessionId = UUID.fromString(id); }
        catch (IllegalArgumentException e) { throw new BadCredentialsException("Invalid session"); }
        return session(service.refresh(new Refresh(raw), sessionId));
    }

    private ResponseEntity<SessionInfo> session(Tokens tokens) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, build(ACCESS,tokens.accessToken()), build(REFRESH,tokens.refreshToken()))
                .body(new SessionInfo(tokens.sessionId(),tokens.expiresIn()));
    }

    private ResponseEntity<Void> clear() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, build(ACCESS,""), build(REFRESH,"")).build();
    }

    @PostMapping("/logout") public ResponseEntity<Void> logout() {
        service.logout();
        return clear();
    }

    @PostMapping("/change-password") public ResponseEntity<Void> change(@Valid @RequestBody ChangePassword r) {
        limits.changePassword(CurrentUser.require().id());
        service.changePassword(r);
        return clear();
    }

    @GetMapping("/me") public Me me(){return service.me();}
}
