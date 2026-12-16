package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.CustomerDtos.Update;
import com.voipbird.omnicrm.model.CustomerProfile;
import com.voipbird.omnicrm.service.CustomerProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets/{ticketId}/customer-profile")
@RequiredArgsConstructor
public class CustomerProfileController {
    private final CustomerProfileService service;

    @GetMapping("/tickets")
    public com.voipbird.omnicrm.dto.PageResponse<com.voipbird.omnicrm.dto.CustomerDtos.RelatedTicket> history(@PathVariable UUID ticketId, @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page, @RequestParam(defaultValue = "25") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int size) {
        return service.history(ticketId, page, size);
    }

    @PutMapping
    public CustomerProfile update(@PathVariable UUID ticketId, @Valid @RequestBody Update r) {
        return service.update(ticketId, r);
    }
}
