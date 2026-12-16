package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.IntegrationDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.service.IntegrationSettingsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/integrations")
@RequiredArgsConstructor
public class IntegrationSettingsController {
    private final IntegrationSettingsService service;
    private final com.voipbird.omnicrm.integration.email.MailConnectionTestService mailTest;

    @PostMapping("/{id}/test-email")
    public ResponseEntity<com.voipbird.omnicrm.integration.email.MailConnectionTestService.Result> testEmail(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(mailTest.test(id));
    }

    @PostMapping
    public ResponseEntity<Created> create(@Valid @RequestBody Create r) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(service.create(r));
    }

    @GetMapping("/{id}")
    public View get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public PageResponse<View> list(@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(page, size);
    }

    @PutMapping("/{id}")
    public View update(@PathVariable UUID id, @Valid @RequestBody Update r) {
        return service.update(id, r);
    }

    @PostMapping("/{id}/rotate-webhook-key")
    public ResponseEntity<Rotated> rotate(@PathVariable UUID id, @Valid @RequestBody Rotate r) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.rotate(id, r));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
