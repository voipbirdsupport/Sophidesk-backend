package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.AuthDtos.*;
import com.voipbird.omnicrm.service.AuthService;
import com.voipbird.omnicrm.service.impl.AuthRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService service;
    private final AuthRateLimiter limits;

    @PostMapping("/login")
    public ResponseEntity<Tokens> login(@Valid @RequestBody Login r, HttpServletRequest req) {
        limits.login(req.getRemoteAddr(), r.username());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.login(r));
    }

    @PostMapping("/refresh")
    public ResponseEntity<Tokens> refresh(@Valid @RequestBody Refresh r, HttpServletRequest req) {
        limits.refresh(req.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.refresh(r));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() {
        service.logout();
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@Valid @RequestBody ChangePassword r) {
        limits.changePassword(com.voipbird.omnicrm.security.CurrentUser.require().id());
        service.changePassword(r);
    }

    @GetMapping("/me")
    public Me me() {
        return service.me();
    }
}
