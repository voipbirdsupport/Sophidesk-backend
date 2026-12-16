package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderHttpClient;
import com.voipbird.omnicrm.integration.email.GraphOAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/integrations")
@RequiredArgsConstructor
public class GraphMailController {
    private final GraphOAuthService oauth;

    @GetMapping("/{id}/graph-setup")
    public ResponseEntity<GraphOAuthService.Setup> setup(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(oauth.setup(id));
    }

    @PostMapping("/{id}/graph-authorize")
    public ResponseEntity<GraphOAuthService.Start> authorize(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(oauth.start(id));
    }

    @PostMapping(value = "/microsoft-graph/callback", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> callback(@RequestParam(required = false) String state, @RequestParam(required = false) String code, @RequestParam(required = false) String error) {
        boolean success = false;
        String message;
        try {
            oauth.finish(state, code, error);
            success = true;
            message = "Microsoft account authorized. Return to Sophidesk, refresh the setup window, test the connection and enable the mailbox.";
        } catch (ProviderHttpClient.ProviderFailure e) {
            String c = e.getMessage();
            message = "Microsoft authorization failed (" + (c != null && c.matches("[A-Z0-9_]{1,80}") ? c : "PROVIDER_ERROR") + "). Return to Sophidesk and try again.";
        } catch (ApiException e) {
            message = "Authorization failed. Confirm mailbox identity, consent and configuration; start a new connection from Sophidesk.";
        } catch (RuntimeException e) {
            message = "Authorization failed. Return to Sophidesk and start again.";
        }
        // All strings above are fixed or tightly allowlisted. No provider payloads, codes or tokens are rendered.
        String html = "<!doctype html><html lang='en'><meta charset='utf-8'><title>Sophidesk Microsoft connection</title><main><h1>" + (success ? "Microsoft connected" : "Microsoft connection failed") + "</h1><p>" + message + "</p><p>You may close this tab.</p></main></html>";
        return ResponseEntity.status(success ? HttpStatus.OK : HttpStatus.BAD_REQUEST).contentType(MediaType.TEXT_HTML).cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer").header("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'; base-uri 'none'").header("X-Content-Type-Options", "nosniff").body(html);
    }
}
