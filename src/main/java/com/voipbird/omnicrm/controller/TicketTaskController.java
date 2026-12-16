package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.TaskCreate;
import com.voipbird.omnicrm.dto.TicketDtos.TaskUpdate;
import com.voipbird.omnicrm.dto.TicketDtos.TaskView;
import com.voipbird.omnicrm.service.TicketTaskService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets/{ticketId}/tasks")
@RequiredArgsConstructor
public class TicketTaskController {
    private final TicketTaskService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskView create(@PathVariable UUID ticketId, @Valid @RequestBody TaskCreate r) {
        return service.create(ticketId, r);
    }

    @GetMapping("/{taskId}")
    public TaskView get(@PathVariable UUID ticketId, @PathVariable UUID taskId) {
        return service.get(ticketId, taskId);
    }

    @GetMapping
    public PageResponse<TaskView> list(@PathVariable UUID ticketId, @RequestParam(required = false) String statusGroup, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(ticketId, statusGroup, page, size);
    }

    @PutMapping("/{taskId}")
    public TaskView update(@PathVariable UUID ticketId, @PathVariable UUID taskId, @Valid @RequestBody TaskUpdate r) {
        return service.update(ticketId, taskId, r);
    }

    @DeleteMapping("/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID ticketId, @PathVariable UUID taskId) {
        service.cancel(ticketId, taskId);
    }
}
