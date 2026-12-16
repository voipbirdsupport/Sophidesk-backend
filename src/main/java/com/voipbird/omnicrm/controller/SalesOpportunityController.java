package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.OpportunityUpdate;
import com.voipbird.omnicrm.dto.TicketDtos.OpportunityView;
import com.voipbird.omnicrm.service.SalesOpportunityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sales-pipeline")
@RequiredArgsConstructor
public class SalesOpportunityController {
    private final SalesOpportunityService service;

    @GetMapping
    public PageResponse<OpportunityView> list(@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(page, size);
    }

    @GetMapping("/{id}")
    public OpportunityView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public OpportunityView update(@PathVariable UUID id, @Valid @RequestBody OpportunityUpdate r) {
        return service.update(id, r);
    }
}
