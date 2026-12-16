package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.CallFollowupDtos.Acknowledgment;
import com.voipbird.omnicrm.dto.CallFollowupDtos.Followup;
import com.voipbird.omnicrm.service.CallFollowupService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/call-followups")
@RequiredArgsConstructor
public class CallFollowupController {
    private final CallFollowupService service;

    @GetMapping
    public List<Followup> pending() {
        return service.pending();
    }

    @PostMapping("/{eventId}/acknowledge")
    public Acknowledgment acknowledge(@PathVariable UUID eventId) {
        return service.acknowledge(eventId);
    }
}
