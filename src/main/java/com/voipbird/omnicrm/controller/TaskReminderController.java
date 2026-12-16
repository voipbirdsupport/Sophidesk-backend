package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TaskReminderDtos.Acknowledge;
import com.voipbird.omnicrm.dto.TaskReminderDtos.Reminder;
import com.voipbird.omnicrm.service.TaskReminderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TaskReminderController {
    private final TaskReminderService service;

    @GetMapping("/task-reminders")
    public PageResponse<Reminder> list(@RequestParam(defaultValue = "true") boolean dueOnly,
                                       @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(dueOnly, page, size);
    }

    @PatchMapping("/tickets/{ticketId}/tasks/{taskId}/reminder/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acknowledge(@PathVariable UUID ticketId, @PathVariable UUID taskId, @Valid @RequestBody Acknowledge request) {
        service.acknowledge(ticketId, taskId, request);
    }
}
