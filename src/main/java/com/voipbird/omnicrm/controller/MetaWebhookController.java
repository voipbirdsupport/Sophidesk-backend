package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.meta.MetaWebhookService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/webhooks/meta/{id}")
public class MetaWebhookController {
    private static final int MAX_BODY = 1024 * 1024;
    private final MetaWebhookService service;

    @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
    public String verify(@PathVariable UUID id, @RequestParam("hub.mode") String mode, @RequestParam("hub.verify_token") String token, @RequestParam("hub.challenge") String challenge) {
        return service.challenge(id, mode, token, challenge);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> receive(@PathVariable UUID id, @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature, HttpServletRequest request) throws IOException {
        byte[] raw = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (raw.length > MAX_BODY)
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "Webhook payload too large");
        service.receive(id, signature, raw);
        return ResponseEntity.ok().build();
    }
}
