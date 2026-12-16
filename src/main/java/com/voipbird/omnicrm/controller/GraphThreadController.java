package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.repository.GraphThreadRepository;
import com.voipbird.omnicrm.repository.TicketRepository;
import com.voipbird.omnicrm.security.TicketAccess;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets")
@RequiredArgsConstructor
public class GraphThreadController {
    private final TicketRepository tickets;
    private final TicketAccess access;
    private final GraphThreadRepository threads;

    @GetMapping("/{id}/email-thread")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('TICKETS:READ') and hasAuthority('INBOX:READ'))")
    @Transactional(readOnly = true)
    public PageResponse<GraphThreadRepository.View> history(@PathVariable UUID id, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        var t = tickets.findById(id).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(t);
        return threads.history(id, t.getDepartment().getId(), page, size);
    }
}
