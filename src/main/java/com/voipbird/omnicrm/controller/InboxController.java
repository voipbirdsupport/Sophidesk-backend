package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.InboxDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.TicketStatus;
import com.voipbird.omnicrm.service.InboxService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inbox")
@RequiredArgsConstructor
public class InboxController {
    private final InboxService service;

    @GetMapping
    public PageResponse<Conversation> list(@RequestParam(required = false) Channel channel, @RequestParam(required = false) TicketStatus status, @RequestParam(required = false) @Size(max = 200) String search, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(channel, status, search, page, size);
    }

    @GetMapping("/contact")
    public PageResponse<Conversation> contact(@RequestParam @NotBlank @Size(max = 40) String phone, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.contact(phone, page, size);
    }

    @GetMapping("/tickets/{ticketId}/reply-targets")
    public List<ReplyTarget> targets(@PathVariable UUID ticketId) {
        return service.targets(ticketId);
    }

    @PostMapping("/tickets/{ticketId}/replies")
    public ResponseEntity<OutboundView> reply(@PathVariable UUID ticketId, @Valid @RequestBody Reply r) {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(service.reply(ticketId, r));
    }

    @GetMapping("/tickets/{ticketId}/outbound")
    public PageResponse<OutboundView> outbound(@PathVariable UUID ticketId, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.outbound(ticketId, page, size);
    }

    @GetMapping("/tickets/{ticketId}/outbound/{id}")
    public OutboundView outbound(@PathVariable UUID ticketId, @PathVariable UUID id) {
        return service.outbound(ticketId, id);
    }

    @GetMapping("/pending-emails")
    public PageResponse<PendingEmail> pendingEmails(@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.pendingEmail(page, size);
    }
}
