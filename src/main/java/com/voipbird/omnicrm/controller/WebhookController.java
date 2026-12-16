package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.TicketDtos.IngestResult;
import com.voipbird.omnicrm.dto.WebhookDtos.Call;
import com.voipbird.omnicrm.dto.WebhookDtos.Lookup;
import com.voipbird.omnicrm.dto.WebhookDtos.Message;
import com.voipbird.omnicrm.integration.common.NormalizedMessageService;
import com.voipbird.omnicrm.integration.threecx.ThreeCxContactService;
import com.voipbird.omnicrm.integration.threecx.ThreeCxJournalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/webhooks")
@RequiredArgsConstructor
public class WebhookController {
    private final ThreeCxJournalService threeCx;
    private final NormalizedMessageService messages;
    private final ThreeCxContactService contacts;

    @PostMapping("/3cx/{id}/lookup")
    public java.util.Map<String, Object> lookup(@PathVariable UUID id, @RequestHeader(value = "X-Integration-Key", required = false) String key, @Valid @RequestBody Lookup request) {
        return contacts.lookup(id, key, request.number());
    }

    @PostMapping("/3cx/{id}/calls")
    public ResponseEntity<IngestResult> call(@PathVariable UUID id, @RequestHeader(value = "X-Integration-Key", required = false) String key, @Valid @RequestBody Call r) {
        return ResponseEntity.ok(threeCx.report(id, key, r));
    }

    @PostMapping("/relay/{id}/messages")
    public ResponseEntity<IngestResult> message(@PathVariable UUID id, @RequestHeader(value = "X-Integration-Key", required = false) String key, @Valid @RequestBody Message r) {
        return ResponseEntity.ok(messages.receive(id, key, r));
    }
}
